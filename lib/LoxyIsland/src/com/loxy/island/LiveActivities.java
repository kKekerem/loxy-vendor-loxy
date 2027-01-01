/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.service.notification.StatusBarNotification;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;

import com.android.internal.loxy.LoxyQuiet;
import com.loxy.common.LoxyKeys;

import java.util.ArrayList;
import java.util.List;

/**
 * The notifications the island shows something of:
 *  - live activities of any app ({@link LiveActivity}): Live Updates, ongoing / foreground service notifications,
 *    progress, chronometers, calls, navigation, recording, alarms;
 *  - loxy_island_apps per app: show, compact only, or not at all;
 *  - loxy_notif_filters: a "highlight" word always shows its notification here and lights the edges. A "hide" word's
 *    notification is taken away by LoxyServices; here it is passed over, so that it is not seen even for a moment;
 *  - the "Adadan" style (loxy_notif_anim = island): what would have come down from the top comes out of the island;
 *  - Cove's link to the computer.
 * Told by SystemUI's own listener, on the main thread. Reading a notification means loading its pictures and finding
 * its colour, so that happens on one thread of its own, in the order the notifications came; only what was read comes
 * back to the main thread, and only when its notification is still there.
 */
final class LiveActivities {
    private static final String TAG = "LoxyLiveActivities";

    /** loxy_notif_anim value: new notifications appear from the island. */
    private static final String STYLE_ISLAND = "island";
    static final String COVE_PACKAGE = "com.cove.bridge";
    private static final String COVE_LINKED = "Connected";

    interface Listener {
        void onLiveActivitiesChanged();

        /** A new notification for the "Adadan" style: SystemUI holds its heads-up back (PeekLoxyIslandSuppressor). */
        void onIslandNotification(LiveActivity notification);

        /** Cove (item 185) just connected to the PC: a short alert with the PC's name and battery (-1: none). */
        void onCoveConnected(CharSequence pcName, int pcBattery);
    }

    /** A notification that is posted now. Taken away and posted again it is another one. */
    private static final class Post {
        StatusBarNotification sbn;
        int importance;
    }

    private final Context mContext;
    private final Handler mMain;
    private final Handler mReader;
    private final IslandHost mHost;
    private final Listener mListener;
    private final IslandRules mRules;

    private final ArrayMap<String, Post> mPosts = new ArrayMap<>();
    private final ArrayMap<String, LiveActivity> mActive = new ArrayMap<>();
    /** Keys whose highlight already flashed the edges. */
    private final ArraySet<String> mFlashed = new ArraySet<>();
    /** What was read last, for the pictures that stayed the same. The reader's own. */
    private final ArrayMap<String, LiveActivity> mRead = new ArrayMap<>();

    /** Cove's link as its own notification says it; null: it has said nothing since the start. */
    private String mCoveLink;
    private String mCovePc;

    LiveActivities(Context context, Handler main, Handler reader, IslandHost host, Listener listener) {
        mContext = context;
        mMain = main;
        mReader = reader;
        mHost = host;
        mListener = listener;
        mRules = IslandRules.get(context);
        mRules.addListener(this::again);
    }

    // ------------------------------------------------------------------ what there is

    /** Every live activity, highest priority first (newest first on ties). */
    List<LiveActivity> all() {
        List<LiveActivity> list = new ArrayList<>(mActive.size());
        for (int i = 0; i < mActive.size(); i++) list.add(mActive.valueAt(i));
        list.sort((a, b) -> {
            int p = Integer.compare(b.priority(), a.priority());
            return p != 0 ? p : Long.compare(b.postTime, a.postTime);
        });
        return list;
    }

    /** The newest call notification (Notification.CallStyle or category "call"), or null. */
    LiveActivity topCall() {
        LiveActivity best = null;
        for (int i = 0; i < mActive.size(); i++) {
            LiveActivity a = mActive.valueAt(i);
            if (a.kind != IslandController.KIND_CALL) continue;
            if (best == null || a.postTime > best.postTime) best = a;
        }
        return best;
    }

    /** True while Cove is connected to the PC (its own notification says so). */
    boolean coveConnected() {
        return COVE_LINKED.equals(mCoveLink);
    }

    /** The connected PC's name. */
    String covePc() {
        return mCovePc != null ? mCovePc : "PC";
    }

    // ------------------------------------------------------------------ what comes and goes

    /** {@code news}: it was posted just now; false for what was there before the island. */
    void posted(StatusBarNotification sbn, int importance, boolean news) {
        final String key = sbn.getKey();
        Post p = mPosts.get(key);
        if (p == null) {
            p = new Post();
            mPosts.put(key, p);
        }
        p.sbn = sbn;
        p.importance = importance;
        takeCove(sbn);
        read(p, news);
    }

    void removed(StatusBarNotification sbn) {
        final String key = sbn.getKey();
        if (isCove(sbn)) mCoveLink = null; // Cove stopped: nothing can be dropped for it any more
        mPosts.remove(key);
        mFlashed.remove(key);
        mReader.post(() -> mRead.remove(key));
        if (mActive.remove(key) != null) mListener.onLiveActivitiesChanged();
    }

    /** The rules or the user changed: everything is looked at again. */
    void again() {
        for (int i = 0; i < mPosts.size(); i++) read(mPosts.valueAt(i), false);
    }

    private void read(Post p, boolean news) {
        final StatusBarNotification sbn = p.sbn;
        final String key = sbn.getKey();
        final String pkg = sbn.getPackageName();
        final int importance = p.importance;
        final IslandRules.Filter filter = LiveActivity.SERVICES_PACKAGE.equals(pkg) ? null : mRules.match(sbn);
        if (!mHost.concerns(sbn.getUserId()) || (filter != null && filter.hides())) {
            take(p, key, null, null, false);
            return;
        }
        final String mode = mRules.mode(pkg);
        final boolean live = !IslandRules.MODE_HIDE.equals(mode);
        final boolean compact = IslandRules.MODE_COMPACT.equals(mode);
        final boolean highlighted = filter != null && filter.highlights();
        final boolean tell = news && comesFromIsland(sbn, importance);
        if (!live && !tell) {
            take(p, key, null, null, false);
            return;
        }
        mReader.post(() -> {
            final LiveActivity a = live ? parse(sbn, mRead.get(key), importance, highlighted, compact) : null;
            if (a != null) mRead.put(key, a);
            else mRead.remove(key);
            final LiveActivity told = a == null && tell ? parse(sbn, null, importance, true, false) : null;
            mMain.post(() -> {
                if (mPosts.get(key) != p) return; // gone while it was read
                take(p, key, a, told, highlighted && news);
            });
        });
    }

    private LiveActivity parse(StatusBarNotification sbn, LiveActivity before, int importance, boolean highlighted,
            boolean compact) {
        try {
            return LiveActivity.from(mContext, sbn, before, importance, highlighted, compact);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to read a notification of " + sbn.getPackageName(), e);
            return null;
        }
    }

    private void take(Post p, String key, LiveActivity a, LiveActivity told, boolean flash) {
        final boolean had = a != null ? mActive.put(key, a) != null : mActive.remove(key) != null;
        if (a != null || had) mListener.onLiveActivitiesChanged();
        if (a != null && flash && mFlashed.add(key)) mHost.onHighlight(a.pkg, a.key, a.color);
        if (told != null) mListener.onIslandNotification(told);
    }

    /** The "Adadan" style: what would have been a heads-up goes to the island. */
    private boolean comesFromIsland(StatusBarNotification sbn, int importance) {
        if (importance < NotificationManager.IMPORTANCE_HIGH) return false;
        final Notification n = sbn.getNotification();
        if (n == null || n.fullScreenIntent != null) return false; // calls and alarms keep their own screen
        if (!STYLE_ISLAND.equals(LoxyKeys.getString(mContext.getContentResolver(), LoxyKeys.NOTIF_ANIM, ""))) {
            return false;
        }
        return !LoxyQuiet.mutes(mContext, sbn.getPackageName(), sbn.getUserId(), n); // 403.15: "1 saat sustur"
    }

    // ------------------------------------------------------------------ Cove

    private static boolean isCove(StatusBarNotification sbn) {
        if (!COVE_PACKAGE.equals(sbn.getPackageName())) return false;
        final Notification n = sbn.getNotification();
        final Bundle ex = n != null ? n.extras : null;
        return ex != null && LiveActivity.COVE.equals(ex.getString(LiveActivity.COVE_TUR));
    }

    private void takeCove(StatusBarNotification sbn) {
        if (!isCove(sbn)) return;
        final Bundle ex = sbn.getNotification().extras;
        final String before = mCoveLink;
        mCoveLink = ex.getString(LiveActivity.COVE_BAGLANTI, "");
        mCovePc = ex.getString(LiveActivity.COVE_PC, "PC");
        // only a real change: a re-post while connected, or the first post after a restart, is no news
        if (!coveConnected() || before == null || COVE_LINKED.equals(before)) return;
        final int battery =
                ex.getBoolean(LiveActivity.COVE_PC_PILLI, false) ? ex.getInt(LiveActivity.COVE_PC_PIL, -1) : -1;
        mListener.onCoveConnected(mCovePc, battery);
    }
}
