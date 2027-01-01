/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.ArraySet;
import android.util.Log;

import com.loxy.island.IslandRules;

/**
 * Two things are done with every notification here:
 *  - a "hide" word of the user (loxy_notif_filters) takes it away: cancelled, or a long snooze for an ongoing one;
 *  - the activity log ({@link ActivityLog}) notes that it came and went.
 * The island reads notifications by itself, inside SystemUI (item 186). The name is from before that: the access is
 * given to this component, and a user who took it back keeps that only while the name stays.
 */
public final class LiveActivityListener extends NotificationListenerService {
    private static final String TAG = "LoxyLiveActivities";

    /** "hide" for notifications that cannot be dismissed: snoozed for a day, then re-filtered. */
    private static final long HIDE_SNOOZE_MS = 24L * 60 * 60 * 1000;

    /** Keys this listener removed through a "hide" filter (their removal is logged already). */
    private final ArraySet<String> mHidden = new ArraySet<>();
    private IslandRules mRules;
    private final Runnable mRulesChanged = this::filterAll;
    private boolean mConnected;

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
            Log.w(TAG, "Unable to enable the notification listener", e);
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
        filterAll();
    }

    @Override
    public void onListenerDisconnected() {
        mConnected = false;
        if (mRules != null) mRules.removeListener(mRulesChanged);
        mHidden.clear();
    }

    @Override
    public void onDestroy() {
        if (mRules != null) mRules.removeListener(mRulesChanged);
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankingMap) {
        if (sbn == null) return;
        if (!mHidden.contains(sbn.getKey())) ActivityLog.get(this).posted(sbn);
        filter(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap,
            int reason) {
        if (sbn == null) return;
        if (!mHidden.remove(sbn.getKey())) ActivityLog.get(this).removed(sbn, reason);
    }

    /** The words changed, or the listener has just connected: everything that is posted is looked at again. */
    private void filterAll() {
        if (!mConnected) return;
        StatusBarNotification[] all = null;
        try {
            all = getActiveNotifications();
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to read active notifications", e);
        }
        if (all == null) return;
        for (StatusBarNotification sbn : all) {
            if (sbn != null) filter(sbn);
        }
    }

    /** Dismisses for the user what one of their "hide" words matches; ongoing ones are snoozed (re-filtered on return). */
    private void filter(StatusBarNotification sbn) {
        if (getPackageName().equals(sbn.getPackageName())) return;
        final IslandRules rules = mRules != null ? mRules : IslandRules.get(this);
        final IslandRules.Filter filter = rules.match(sbn);
        if (filter == null || !filter.hides()) return;
        final String key = sbn.getKey();
        if (!mHidden.add(key)) return; // already on its way out
        try {
            if (sbn.isClearable()) {
                cancelNotification(key);
            } else {
                snoozeNotification(key, HIDE_SNOOZE_MS);
            }
            ActivityLog.get(this).filtered(sbn, filter.keyword);
            Log.i(TAG, "A filter hid a notification of " + sbn.getPackageName());
        } catch (RuntimeException e) {
            mHidden.remove(key);
            Log.w(TAG, "Unable to hide " + key, e);
        }
    }
}
