/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Handler;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

import com.loxy.common.LoxyKeys;

/**
 * Maps Loxy UI choices onto existing AOSP mechanisms so they take effect
 * system-wide:
 *  - lock screen notification view (list / compact) -> minimalism setting
 *  - haptic profile (mechanical / soft / off) -> haptic feedback intensity
 *  - audio-coupled haptics -> ramping ringer + a vibration that rises with the
 *    media volume when it is turned up.
 */
final class SystemMappings {
    private static final String MINIMALISM = "lock_screen_notification_minimalism";

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private long mLastRamp;
    private int mLastVolume = -1;

    SystemMappings(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mResolver = context.getContentResolver();
    }

    void start() {
        ContentObserver o = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                apply();
            }
        };
        for (String k : new String[] {LoxyKeys.HAPTIC_PROFILE,
                LoxyKeys.HAPTIC_AUDIO}) {
            mResolver.registerContentObserver(LoxyKeys.uri(k), false, o, UserHandle.USER_ALL);
        }
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onVolumeChanged(i);
            }
        }, new IntentFilter(AudioManager.VOLUME_CHANGED_ACTION), null, mHandler,
                Context.RECEIVER_EXPORTED);
        apply();
    }

    private void apply() {
        // item 285: SystemUI shows the four looks of the lock screen's notifications itself (LoxyLockNotifLook).
        // Android's own "compact" is another rule on top of them (the newest one stays a card until it was seen).
        Settings.Secure.putInt(mResolver, MINIMALISM, 0);
        String haptic = LoxyKeys.getString(mResolver, LoxyKeys.HAPTIC_PROFILE, "");
        switch (haptic) {
            case "mechanical":
                Settings.System.putInt(mResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1);
                Settings.System.putInt(mResolver, Settings.System.HAPTIC_FEEDBACK_INTENSITY,
                        Vibrator.VIBRATION_INTENSITY_HIGH);
                break;
            case "soft":
                Settings.System.putInt(mResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1);
                Settings.System.putInt(mResolver, Settings.System.HAPTIC_FEEDBACK_INTENSITY,
                        Vibrator.VIBRATION_INTENSITY_LOW);
                break;
            case "off":
                Settings.System.putInt(mResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0);
                break;
            default:
                break;
        }
        boolean audio = LoxyKeys.getBool(mResolver, LoxyKeys.HAPTIC_AUDIO, true);
        Settings.System.putInt(mResolver, Settings.System.APPLY_RAMPING_RINGER, audio ? 1 : 0);
    }

    /** Volume up -> a slow-rise haptic whose strength follows the new level. */
    private void onVolumeChanged(Intent i) {
        if (!LoxyKeys.getBool(mResolver, LoxyKeys.HAPTIC_AUDIO, true)) return;
        int stream = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
        if (stream != AudioManager.STREAM_MUSIC) return;
        int value = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1);
        int prev = mLastVolume;
        mLastVolume = value;
        if (prev < 0 || value <= prev) return;
        long now = SystemClock.uptimeMillis();
        if (now - mLastRamp < 70) return;
        mLastRamp = now;
        AudioManager am = mContext.getSystemService(AudioManager.class);
        int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        float scale = Math.max(0.15f, Math.min(1f, value / (float) max));
        Vibrator v = mContext.getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        VibrationEffect effect;
        if (v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE)) {
            effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, scale)
                    .compose();
        } else {
            effect = VibrationEffect.createOneShot(18, Math.max(1, Math.round(255 * scale)));
        }
        v.vibrate(effect);
    }
}
