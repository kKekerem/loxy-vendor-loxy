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
import android.util.ArrayMap;
import android.util.Log;

/**
 * Watches ongoing notifications for the live capsule: screen recording, timers / stopwatches
 * (and other ongoing chronometers) and navigation. Parsed entries are kept in a process-wide
 * map that {@link IslandController} reads. Callbacks arrive on the main thread, like the
 * capsule itself, so no locking is needed.
 */
public final class LiveActivityListener extends NotificationListenerService {
    private static final String TAG = "LoxyLiveActivities";

    interface Callback {
        void onLiveActivitiesChanged();
    }

    private static final ArrayMap<String, LiveActivity> sActive = new ArrayMap<>();
    private static Callback sCallback;

    static void setCallback(Callback callback) {
        sCallback = callback;
    }

    /**
     * The live activity the capsule should show apart from calls: recording > timer >
     * navigation (the kind values are ordered that way), the newest one on ties.
     */
    static LiveActivity top() {
        LiveActivity best = null;
        for (int i = 0; i < sActive.size(); i++) {
            LiveActivity a = sActive.valueAt(i);
            if (a.kind == IslandController.KIND_CALL) continue;
            if (best == null || a.kind > best.kind
                    || (a.kind == best.kind && a.postTime > best.postTime)) {
                best = a;
            }
        }
        return best;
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
            if (nm.isNotificationListenerAccessGranted(cn)) return;
            nm.setNotificationListenerAccessGranted(cn, true, false /* userSet */);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to enable the live activity listener", e);
        }
    }

    @Override
    public void onListenerConnected() {
        sActive.clear();
        StatusBarNotification[] all = null;
        try {
            all = getActiveNotifications();
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to read active notifications", e);
        }
        if (all != null) {
            for (StatusBarNotification sbn : all) {
                LiveActivity a = parse(sbn, null);
                if (a != null) sActive.put(sbn.getKey(), a);
            }
        }
        changed();
    }

    @Override
    public void onListenerDisconnected() {
        if (!sActive.isEmpty()) {
            sActive.clear();
            changed();
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String key = sbn.getKey();
        LiveActivity old = sActive.get(key);
        LiveActivity a = parse(sbn, old);
        if (a == null) {
            if (sActive.remove(key) != null) changed();
            return;
        }
        sActive.put(key, a);
        changed();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && sActive.remove(sbn.getKey()) != null) changed();
    }

    private LiveActivity parse(StatusBarNotification sbn, LiveActivity old) {
        try {
            return LiveActivity.from(this, sbn, old);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to parse " + sbn.getKey(), e);
            return null;
        }
    }

    private static void changed() {
        Callback cb = sCallback;
        if (cb != null) cb.onLiveActivitiesChanged();
    }
}
