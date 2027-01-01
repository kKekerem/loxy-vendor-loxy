/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.media.AudioSystem;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.format.DateUtils;
import android.util.Log;

import com.loxy.common.LoxyKeys;

/**
 * Loxy Secure: a phone that stays locked for the chosen hours restarts by itself (item 290). Until the first unlock
 * after a restart the keys of the user's files are not in memory, so nothing can be read from them.
 */
final class LockRestart {
    private static final long BUSY_RETRY = 10 * DateUtils.MINUTE_IN_MILLIS;

    private final Context mContext;
    private final Handler mWorker;
    private final KeyguardManager mKeyguard;
    private final AlarmManager mAlarms;
    private final AlarmManager.OnAlarmListener mCheck = this::check;
    /** When the phone was locked, elapsedRealtime; -1 while it is open. */
    private long mLockedAt = -1;

    LockRestart(Context context, Handler worker) {
        mContext = context;
        mWorker = worker;
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mAlarms = context.getSystemService(AlarmManager.class);
    }

    void start() {
        mKeyguard.addDeviceLockedStateListener(mWorker::post, this::onLocked);
        mContext.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.SECURE_RESTART),
                false, new ContentObserver(mWorker) {
                    @Override
                    public void onChange(boolean self) {
                        check();
                    }
                });
        onLocked(mKeyguard.isDeviceLocked());
    }

    private void onLocked(boolean locked) {
        if (!locked) {
            mLockedAt = -1;
        } else if (mLockedAt < 0) {
            mLockedAt = SystemClock.elapsedRealtime();
        }
        check();
    }

    private void check() {
        mAlarms.cancel(mCheck);
        long wait = LoxyKeys.getInt(mContext.getContentResolver(), LoxyKeys.SECURE_RESTART, 0)
                * DateUtils.HOUR_IN_MILLIS;
        // not opened since the last start: its files are still closed, there is nothing to gain
        if (wait <= 0 || mLockedAt < 0 || !mContext.getSystemService(UserManager.class).isUserUnlocked()) return;
        long now = SystemClock.elapsedRealtime();
        if (now < mLockedAt + wait) {
            again(mLockedAt + wait);
        } else if (busy()) {
            again(now + BUSY_RETRY);
        } else {
            Log.i(LoxyApp.TAG, "Locked for " + (now - mLockedAt) / DateUtils.HOUR_IN_MILLIS + " h: restarting");
            mContext.getSystemService(PowerManager.class).reboot(null);
        }
    }

    private void again(long at) {
        mAlarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, "loxy:lock_restart",
                mWorker::post, null, mCheck);
    }

    /** A call, music or a ringing alarm is not cut off. */
    private boolean busy() {
        AudioManager audio = mContext.getSystemService(AudioManager.class);
        TelecomManager calls = mContext.getSystemService(TelecomManager.class);
        return audio.getMode() != AudioManager.MODE_NORMAL || audio.isMusicActive()
                || AudioSystem.isStreamActive(AudioManager.STREAM_ALARM, 0) || (calls != null && calls.isInCall());
    }
}
