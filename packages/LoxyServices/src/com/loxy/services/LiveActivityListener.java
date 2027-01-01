/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import java.util.ArrayList;
import java.util.List;

/**
 * Watches every notification for the live capsule and the Good Lock rules:
 *  - live activities of any app (LiveActivity): Live Updates, ongoing / foreground service
 *    notifications, progress, chronometers, calls, navigation, recording, alarms;
 *  - loxy_island_apps per app: show, compact only, or hide from the capsule;
 *  - NotiStar keyword filters (loxy_notif_filters): "hide" removes the notification for the
 *    user (cancel, or a long snooze for ongoing ones) and logs it; "highlight" always shows it
 *    in the capsule and asks SystemUI's edge lighting to flash;
 *  - the Nice Catch activity log (ActivityLog) of posted and removed notifications.
 * Parsed entries are kept in a process-wide map that {@link IslandController} reads.
 * Callbacks arrive on the main thread, like the capsule itself, so no locking is needed.
 */
public final class LiveActivityListener extends NotificationListenerService {
    private static final String TAG = "LoxyLiveActivities";

    /**
     * Sent to SystemUI (package com.android.systemui, receivers need STATUS_BAR_SERVICE) when a
     * "highlight" filter matches a new notification. Extras: "pkg" (String), "color" (int ARGB,
     * 0 = app default), "key" (String). SystemUI's LoxyEdgeLightController may flash for it.
     */
    static final String ACTION_EDGE_HIGHLIGHT = "com.loxy.services.action.EDGE_LIGHT_HIGHLIGHT";
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String STATUS_BAR_SERVICE = "android.permission.STATUS_BAR_SERVICE";
    /** "hide" for notifications that cannot be dismissed: snoozed for a day, then re-filtered. */
    private static final long HIDE_SNOOZE_MS = 24L * 60 * 60 * 1000;

    interface Callback {
        void onLiveActivitiesChanged();

        /**
         * A new notification for the "Adadan" style (loxy_notif_anim = island): the island shows
         * it itself; SystemUI suppresses its heads-up (PeekLoxyIslandSuppressor).
         */
        void onIslandNotification(LiveActivity notification);

        /** Cove (item 185) just connected to the PC: a short alert with the PC's name and battery (-1: none). */
        void onCoveConnected(CharSequence pcName, int pcBattery);
    }

    /** loxy_notif_anim value: new notifications appear from the dynamic island. */
    static final String STYLE_ISLAND = "island";

    private static final ArrayMap<String, LiveActivity> sActive = new ArrayMap<>();
    private static Callback sCallback;

    /** Keys this listener removed through a "hide" filter (their removal is logged already). */
    private final ArraySet<String> mHidden = new ArraySet<>();
    /** Keys whose highlight already flashed the edges. */
    private final ArraySet<String> mFlashed = new ArraySet<>();
    private IslandRules mRules;
    private final Runnable mRulesChanged = this::reapplyAll;
    private boolean mConnected;

    static void setCallback(Callback callback) {
        sCallback = callback;
    }

    /** Every live activity, highest priority first (newest first on ties). */
    static List<LiveActivity> activities() {
        List<LiveActivity> list = new ArrayList<>(sActive.size());
        for (int i = 0; i < sActive.size(); i++) list.add(sActive.valueAt(i));
        list.sort((a, b) -> {
            int p = Integer.compare(b.priority(), a.priority());
            return p != 0 ? p : Long.compare(b.postTime, a.postTime);
        });
        return list;
    }

    /** The live activity with this notification key, or null. */
    static LiveActivity get(String key) {
        return key == null ? null : sActive.get(key);
    }

    /** The newest call notification (Notification.CallStyle or category "call"), or null. */
    static LiveActivity topCall() {
        LiveActivity best = null;
        for (int i = 0; i < sActive.size(); i++) {
            LiveActivity a = sActive.valueAt(i);
            if (a.kind != IslandController.KIND_CALL) continue;
            if (best == null || a.postTime > best.postTime) best = a;
        }
        return best;
    }

    /**
     * Grants this listener to LoxyServices itself for the system user. Uses userSet=false so
     * a user who revoked the access in Settings keeps that choice. LoxyServices runs as the
     * system uid, which NotificationManagerService accepts for this call
     * (MANAGE_NOTIFICATION_LISTENERS is declared too).
     */
    static void ensureGranted(Context context) {
        try {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm == null) return;
            ComponentName cn = new ComponentName(context, LiveActivityListener.class);
            if (!nm.isNotificationListenerAccessGranted(cn)) {
                nm.setNotificationListenerAccessGranted(cn, true, false /* userSet */);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to enable the live activity listener", e);
        }
        ensureCoveGranted(context);
    }

    /**
     * Cove (item 185, embedded in the system image as a privileged app) mirrors the phone's notifications to the PC
     * through its own listener: granted here like ours, userSet=false, so a user who turned it off keeps that.
     */
    private static void ensureCoveGranted(Context context) {
        try {
            context.getPackageManager().getPackageInfo("com.cove.bridge", 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return;
        }
        try {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm == null) return;
            ComponentName cn = new ComponentName("com.cove.bridge",
                    "com.cove.bridge.service.CoveNotificationListener");
            if (nm.isNotificationListenerAccessGranted(cn)) return;
            nm.setNotificationListenerAccessGranted(cn, true, false /* userSet */);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to enable Cove's listener", e);
        }
    }

    @Override
    public void onListenerConnected() {
        mConnected = true;
        mRules = IslandRules.get(this);
        mRules.addListener(mRulesChanged);
        reapplyAll();
    }

    @Override
    public void onListenerDisconnected() {
        mConnected = false;
        if (mRules != null) mRules.removeListener(mRulesChanged);
        mHidden.clear();
        mFlashed.clear();
        if (!sActive.isEmpty()) {
            sActive.clear();
            changed();
        }
    }

    @Override
    public void onDestroy() {
        if (mRules != null) mRules.removeListener(mRulesChanged);
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankingMap) {
        if (sbn == null) return;
        coveLink(sbn);
        if (!mHidden.contains(sbn.getKey())) ActivityLog.get(this).posted(sbn);
        if (apply(sbn, rankingMap, true)) changed();
        if (!mHidden.contains(sbn.getKey())) islandNotification(sbn, rankingMap);
    }

    /** Cove's last link state (null until its first post since this listener started). */
    private String mCoveLink;
    /** Item 220: Cove's link and PC name for the island's drop target (null: no Cove notification). */
    private static volatile String sCoveLink;
    private static volatile String sCovePc;

    /** True while Cove is connected to the PC (its own notification says so). */
    static boolean coveConnected() {
        return "Connected".equals(sCoveLink);
    }

    /** The connected PC's name. */
    static String covePc() {
        String pc = sCovePc;
        return pc != null ? pc : "PC";
    }

    private void coveLink(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle ex = n != null ? n.extras : null;
        if (ex == null || !LiveActivity.COVE.equals(ex.getString(LiveActivity.COVE_TUR))) return;
        String link = ex.getString(LiveActivity.COVE_BAGLANTI, "");
        String old = mCoveLink;
        mCoveLink = link;
        sCoveLink = link;
        sCovePc = ex.getString(LiveActivity.COVE_PC, "PC");
        // only a real change: a re-post while connected, or the first post after a restart, is no news
        if (!"Connected".equals(link) || old == null || "Connected".equals(old)) return;
        Callback cb = sCallback;
        if (cb == null) return;
        int pil = ex.getBoolean(LiveActivity.COVE_PC_PILLI, false) ? ex.getInt(LiveActivity.COVE_PC_PIL, -1) : -1;
        cb.onCoveConnected(ex.getString(LiveActivity.COVE_PC, "PC"), pil);
    }

    /** The "Adadan" style: what would have been a heads-up goes to the island. */
    private void islandNotification(StatusBarNotification sbn, RankingMap rankingMap) {
        Callback cb = sCallback;
        if (cb == null || sActive.containsKey(sbn.getKey())) return; // a live activity already
        if (!STYLE_ISLAND.equals(LoxyKeys.getString(getContentResolver(), LoxyKeys.NOTIF_ANIM, ""))) {
            return;
        }
        Notification n = sbn.getNotification();
        if (n == null || n.fullScreenIntent != null) return; // calls and alarms keep their UI
        if (com.android.internal.loxy.LoxyQuiet.mutes(this, sbn.getPackageName(), sbn.getUserId(), n)) {
            return; // 403.15: "1 saat sustur"
        }
        int importance = importance(rankingMap, sbn.getKey());
        if (importance < NotificationManager.IMPORTANCE_HIGH) return;
        LiveActivity a;
        try {
            a = LiveActivity.from(this, sbn, null, importance, true, false);
        } catch (RuntimeException e) {
            return;
        }
        if (a != null) cb.onIslandNotification(a);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap,
            int reason) {
        if (sbn == null) return;
        String key = sbn.getKey();
        if (CoveDropProvider.COVE.equals(sbn.getPackageName())) {
            Notification n = sbn.getNotification();
            Bundle ex = n != null ? n.extras : null;
            if (ex != null && LiveActivity.COVE.equals(ex.getString(LiveActivity.COVE_TUR))) {
                // Cove's link notification is gone (Cove stopped): no drop target any more
                sCoveLink = null;
                mCoveLink = null;
            }
        }
        if (!mHidden.remove(key)) ActivityLog.get(this).removed(sbn, reason);
        mFlashed.remove(key);
        if (sActive.remove(key) != null) changed();
    }

    /** Island modes or filters changed: re-evaluate everything that is posted. */
    private void reapplyAll() {
        if (!mConnected) return;
        StatusBarNotification[] all = null;
        RankingMap ranking = null;
        try {
            all = getActiveNotifications();
            ranking = getCurrentRanking();
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to read active notifications", e);
        }
        ArrayMap<String, LiveActivity> old = new ArrayMap<>(sActive);
        sActive.clear();
        if (all != null) {
            for (StatusBarNotification sbn : all) {
                if (sbn == null) continue;
                LiveActivity prev = old.get(sbn.getKey());
                if (prev != null) sActive.put(sbn.getKey(), prev); // icon reuse in apply()
                coveLink(sbn); // item 220: Cove's link state after a restart (first post: no alert)
                // Notifications already in the shade do not flash the edges again.
                apply(sbn, ranking, false);
            }
        }
        changed();
    }

    /**
     * Applies the rules to {@code sbn} and updates the live activity map; true if it changed.
     * {@code posted}: a new post (a highlight may flash the edges), not a re-evaluation.
     */
    private boolean apply(StatusBarNotification sbn, RankingMap rankingMap, boolean posted) {
        String key = sbn.getKey();
        String pkg = sbn.getPackageName();
        IslandRules rules = mRules != null ? mRules : IslandRules.get(this);
        IslandRules.Filter filter = getPackageName().equals(pkg) ? null : rules.match(sbn);
        if (filter != null && filter.hides()) {
            hide(sbn, filter);
            return sActive.remove(key) != null;
        }
        String mode = rules.mode(pkg);
        if (IslandRules.MODE_HIDE.equals(mode)) return sActive.remove(key) != null;
        boolean highlighted = filter != null && filter.highlights();
        LiveActivity old = sActive.get(key);
        LiveActivity a;
        try {
            a = LiveActivity.from(this, sbn, old, importance(rankingMap, key), highlighted,
                    IslandRules.MODE_COMPACT.equals(mode));
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to parse " + key, e);
            a = null;
        }
        if (a == null) return sActive.remove(key) != null;
        sActive.put(key, a);
        if (highlighted && mFlashed.add(key) && posted) flashEdges(a);
        return true;
    }

    private static int importance(RankingMap map, String key) {
        if (map == null) return LiveActivity.IMPORTANCE_UNKNOWN;
        Ranking r = new Ranking();
        return map.getRanking(key, r) ? r.getImportance() : LiveActivity.IMPORTANCE_UNKNOWN;
    }

    /** NotiStar "hide": dismiss for the user; ongoing ones are snoozed (re-filtered on return). */
    private void hide(StatusBarNotification sbn, IslandRules.Filter filter) {
        String key = sbn.getKey();
        if (!mHidden.add(key)) return; // already on its way out
        try {
            if (sbn.isClearable()) {
                cancelNotification(key);
            } else {
                snoozeNotification(key, HIDE_SNOOZE_MS);
            }
            ActivityLog.get(this).filtered(sbn, filter.keyword);
            Log.i(TAG, "Filter \"" + filter.keyword + "\" hid a notification of "
                    + sbn.getPackageName());
        } catch (RuntimeException e) {
            mHidden.remove(key);
            Log.w(TAG, "Unable to hide " + key, e);
        }
    }

    /** NotiStar "highlight": SystemUI's edge lighting flashes in the app colour. */
    private void flashEdges(LiveActivity a) {
        try {
            Intent i = new Intent(ACTION_EDGE_HIGHLIGHT)
                    .setPackage(SYSTEMUI)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra("pkg", a.pkg)
                    .putExtra("key", a.key)
                    .putExtra("color", a.color);
            sendBroadcastAsUser(i, UserHandle.SYSTEM, STATUS_BAR_SERVICE);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to request edge lighting", e);
        }
    }

    private static void changed() {
        Callback cb = sCallback;
        if (cb != null) cb.onLiveActivitiesChanged();
    }
}
