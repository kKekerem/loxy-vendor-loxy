/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Refreshes the minute driven styles (dot matrix, word clock, rings, solar arc). TextClock and
 * AnalogClock based styles update themselves; this tick only exists while a minute driven
 * widget is placed.
 */
public class TickReceiver extends BroadcastReceiver {

    private static final String TAG = "LoxyWidgetsTick";
    static final String ACTION_TICK = "com.loxy.widgets.action.MINUTE_TICK";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        // Time / zone / locale changes affect every style (labels, sunrise), ticks only the
        // minute driven ones.
        ClockRenderer.updateAll(context, ACTION_TICK.equals(action));
        schedule(context);
    }

    /** Schedules the next minute boundary, or cancels when no minute driven widget exists. */
    static void schedule(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        PendingIntent pi = tickIntent(context);
        if (!ClockRenderer.hasTimeDrivenWidget(context)) {
            am.cancel(pi);
            return;
        }
        long now = System.currentTimeMillis();
        long next = (now / 60_000L + 1) * 60_000L;
        try {
            if (am.canScheduleExactAlarms()) {
                am.setExact(AlarmManager.RTC, next, pi);
            } else {
                am.setWindow(AlarmManager.RTC, next, 10_000L, pi);
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm denied, using a window", e);
            am.setWindow(AlarmManager.RTC, next, 10_000L, pi);
        }
    }

    private static PendingIntent tickIntent(Context context) {
        Intent intent = new Intent(context, TickReceiver.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
