/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.JankReporter;
import com.loxy.common.LoxyKeys;

/**
 * Adaptive quality governor ("the OS figures it out by itself").
 * Tiers: 0 Ultra (liquid glass, shader wallpapers) -> 1 High (half blur) ->
 * 2 Balanced (glass becomes translucent) -> 3 Performance (opaque).
 * In "auto" mode it starts at Ultra and steps down one tier when the system
 * windows report sustained jank, notifying the user with an Undo action.
 */
final class QualityGovernor {
    private static final String[] SOURCES = {"sysui", "launcher"};
    private static final int JANK_STEP_DOWN_PCT = 8;
    private static final String ACTION_UNDO = "com.loxy.services.action.QUALITY_UNDO";
    private static final String CHANNEL = "loxy_quality";
    private static final int NOTIF_ID = 4201;

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private int mStrikes;
    private int mPinnedTier = -1;

    QualityGovernor(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mResolver = context.getContentResolver();
    }

    void start() {
        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                evaluate();
            }
        };
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.QUALITY_MODE), false, observer,
                UserHandle.USER_ALL);
        for (String s : SOURCES) {
            mResolver.registerContentObserver(Settings.Secure.getUriFor(JankReporter.KEY_PREFIX + s),
                    false, observer, UserHandle.USER_ALL);
        }
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                undo();
            }
        }, new IntentFilter(ACTION_UNDO), null, mHandler, Context.RECEIVER_NOT_EXPORTED);
        NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                mContext.getString(R.string.quality_channel), NotificationManager.IMPORTANCE_LOW));
        evaluate();
    }

    private void evaluate() {
        String mode = LoxyKeys.getString(mResolver, LoxyKeys.QUALITY_MODE, "auto");
        switch (mode) {
            case "ultra": setTier(0); return;
            case "high": setTier(1); return;
            case "balanced": setTier(2); return;
            case "performance": setTier(3); return;
            default: break;
        }
        int tier = LoxyKeys.getInt(mResolver, LoxyKeys.QUALITY_TIER, 0);
        int worst = 0;
        for (String s : SOURCES) {
            worst = Math.max(worst, Settings.Secure.getInt(mResolver, JankReporter.KEY_PREFIX + s, 0));
        }
        // Automatic steps stop at "balanced" (no blur, still see-through); only the user picks
        // "performance".
        if (worst >= JANK_STEP_DOWN_PCT && tier < 2 && (mPinnedTier < 0 || tier < mPinnedTier)) {
            // Two consecutive bad windows (~60 s) before stepping down.
            if (++mStrikes >= 2) {
                mStrikes = 0;
                setTier(tier + 1);
                notifyLowered(tier + 1);
            }
        } else {
            mStrikes = 0;
        }
    }

    private void setTier(int tier) {
        if (LoxyKeys.getInt(mResolver, LoxyKeys.QUALITY_TIER, 0) != tier) {
            Settings.Secure.putInt(mResolver, LoxyKeys.QUALITY_TIER, tier);
            Log.i(LoxyApp.TAG, "Quality tier -> " + tier);
        }
    }

    private void undo() {
        int tier = LoxyKeys.getInt(mResolver, LoxyKeys.QUALITY_TIER, 0);
        int prev = Math.max(0, tier - 1);
        mPinnedTier = prev; // do not step below this again during this session
        setTier(prev);
        mContext.getSystemService(NotificationManager.class).cancel(NOTIF_ID);
    }

    private void notifyLowered(int tier) {
        String[] names = {
            mContext.getString(R.string.tier_ultra), mContext.getString(R.string.tier_high),
            mContext.getString(R.string.tier_balanced), mContext.getString(R.string.tier_performance)
        };
        PendingIntent undo = PendingIntent.getBroadcast(mContext, 0,
                new Intent(ACTION_UNDO).setPackage(mContext.getPackageName()),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(mContext, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentTitle(mContext.getString(R.string.quality_lowered_title))
                .setContentText(mContext.getString(R.string.quality_lowered_text, names[tier]))
                .addAction(new Notification.Action.Builder(null,
                        mContext.getString(R.string.quality_undo), undo).build())
                .setAutoCancel(true)
                .build();
        mContext.getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
    }
}
