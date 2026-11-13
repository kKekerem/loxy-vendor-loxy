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
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import java.util.Calendar;

/**
 * Akıllı AOD (user decision 10 Nov): the always-on display follows how the phone is really used.
 *
 * <ul>
 *   <li>Pocket: with the screen on, proximity covered and a dark sensor for 2.5 s (not in a call)
 *       the screen goes off. (Covered while dozing, SystemUI's DozeTriggers already pauses the
 *       AOD, so face down on a table or in a pocket it is fully off.)
 *   <li>Learning: for each hour of the week it keeps how long the AOD was on and how often the
 *       phone was woken from it (a glance or a pick-up). Hours with plenty of AOD time and no
 *       glances at all over the last two weeks (night, usually) turn the AOD off for that hour;
 *       the user's own AOD choice comes back as soon as the hour changes or they look.
 *   <li>Face down (user, 12 Nov: not only proximity): lying face down and still while the screen
 *       is off turns the AOD off; a dark table may never cover the proximity sensor. Turned over
 *       or picked up, the user's AOD comes back.
 * </ul>
 * Settings: {@link LoxyKeys#SMART_AOD}, {@link LoxyKeys#POCKET_SCREEN_OFF} (both on by default).
 */
final class SmartAodController {
    private static final String PREFS = "smart_aod";
    /** Minutes of AOD per hour slot needed before the slot can be judged (about 6 nights). */
    private static final float MIN_AOD_MINUTES = 6 * 60f;
    /** Exponential forgetting per day: about two weeks of memory. */
    private static final float DAILY_DECAY = 0.93f;
    private static final long POCKET_DELAY_MS = 2500;
    private static final float POCKET_LUX = 15f;
    /** Our own temporary "AOD off" (the user's choice is restored from here). */
    private static final String SUPPRESSED = "loxy_smart_aod_suppressed";
    /** The same, while the phone lies face down. */
    private static final String FACE_DOWN = "loxy_smart_aod_facedown";
    /** Face down: z below this (m/s^2, gravity is -9.8 lying on the screen) and nearly flat. */
    private static final float FACE_DOWN_Z = -8.0f;
    private static final float FACE_DOWN_TILT = 3.0f;
    /** Back up again (hysteresis). */
    private static final float FACE_UP_Z = -5.0f;
    private static final long FACE_DOWN_DELAY_MS = 1500;
    /** How long the processor is kept awake after the screen goes off to see it laid down. */
    private static final long TILT_WATCH_MS = 8_000;

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final SensorManager mSensors;
    private final PowerManager mPower;
    private final SharedPreferences mPrefs;

    private boolean mScreenOn = true;
    private long mScreenOffAt;
    private boolean mNear;
    private float mLux = Float.MAX_VALUE;
    private boolean mListening;
    /** DOZE_ALWAYS_ON values we wrote and whose change notices have not come back yet. */
    private final java.util.ArrayDeque<Integer> mOwnWrites = new java.util.ArrayDeque<>();
    private boolean mTiltListening;
    private boolean mFaceDown;
    private PowerManager.WakeLock mTiltLock;

    private final Runnable mPocketOff = this::pocketOff;

    private void pocketOff() {
        if (mScreenOn && mNear && mLux < POCKET_LUX && !inCall()) {
            Log.i(LoxyApp.TAG, "Smart AOD: in a pocket, screen off");
            try {
                mPower.goToSleep(SystemClock.uptimeMillis());
            } catch (RuntimeException e) {
                Log.w(LoxyApp.TAG, "goToSleep failed", e);
            }
        }
    }

    private final Runnable mFaceDownCheck = () -> {
        if (mFaceDown && !mScreenOn) faceDownStart();
    };

    private final SensorEventListener mTilt = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            float x = e.values[0], y = e.values[1], z = e.values[2];
            boolean down = z < FACE_DOWN_Z && Math.abs(x) < FACE_DOWN_TILT
                    && Math.abs(y) < FACE_DOWN_TILT;
            if (down) {
                if (!mFaceDown) {
                    mFaceDown = true;
                    mHandler.removeCallbacks(mFaceDownCheck);
                    mHandler.postDelayed(mFaceDownCheck, FACE_DOWN_DELAY_MS);
                }
            } else if (z > FACE_UP_Z) {
                mFaceDown = false;
                mHandler.removeCallbacks(mFaceDownCheck);
                faceDownEnd(); // nothing unless the AOD is off for lying face down
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final Runnable mHourly = new Runnable() {
        @Override
        public void run() {
            decide();
            Calendar c = Calendar.getInstance();
            long toNextHour = (60 - c.get(Calendar.MINUTE)) * 60_000L
                    - c.get(Calendar.SECOND) * 1000L + 1000L;
            mHandler.postDelayed(this, toNextHour);
        }
    };

    private final SensorEventListener mListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            if (e.sensor.getType() == Sensor.TYPE_PROXIMITY) {
                mNear = e.values[0] < Math.min(5f, e.sensor.getMaximumRange());
            } else if (e.sensor.getType() == Sensor.TYPE_LIGHT) {
                mLux = e.values[0];
            }
            mHandler.removeCallbacks(mPocketOff);
            if (mNear && mLux < POCKET_LUX) mHandler.postDelayed(mPocketOff, POCKET_DELAY_MS);
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    SmartAodController(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mResolver = context.getContentResolver();
        mSensors = context.getSystemService(SensorManager.class);
        mPower = context.getSystemService(PowerManager.class);
        mPrefs = context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    void start() {
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onScreen(Intent.ACTION_SCREEN_ON.equals(i.getAction()));
            }
        }, f, null, mHandler);
        // The user switching the AOD while we hold it off: their choice wins.
        mResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DOZE_ALWAYS_ON),
                false, new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        // The notice comes later than the write: our own writes are known by
                        // the value they set.
                        int v = Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON,
                                0);
                        Integer own = mOwnWrites.pollFirst();
                        if (own != null && own == v) return;
                        mOwnWrites.clear();
                        if (LoxyKeys.getInt(mResolver, SUPPRESSED, 0) != 0) {
                            Settings.Secure.putInt(mResolver, SUPPRESSED, 0);
                        }
                        if (LoxyKeys.getInt(mResolver, FACE_DOWN, 0) != 0) {
                            Settings.Secure.putInt(mResolver, FACE_DOWN, 0);
                        }
                    }
                }, UserHandle.USER_ALL);
        mScreenOn = mPower.isInteractive();
        if (!mScreenOn) mScreenOffAt = SystemClock.elapsedRealtime();
        // A face down mark left from before a restart: the screen being on, or the tilt
        // listener seeing the phone face up, clears it.
        if (mScreenOn) faceDownEnd();
        updateSensors();
        updateTilt();
        mHandler.post(mHourly);
    }

    private void onScreen(boolean on) {
        long now = SystemClock.elapsedRealtime();
        if (on && !mScreenOn) {
            // Woken from the screen-off / AOD state: that hour counts as one where the user looks.
            if (mScreenOffAt > 0 && aodUserOn()) {
                record(slot(), (now - mScreenOffAt) / 60_000f, 1);
            }
            faceDownEnd();
            restore(); // looking now: the user's own AOD choice
        } else if (!on && mScreenOn) {
            mScreenOffAt = now;
            decide();
        }
        mScreenOn = on;
        updateSensors();
        updateTilt();
    }

    /** The accelerometer while the screen is off (face down detection). */
    private void updateTilt() {
        // Only while there is an AOD to turn off (or one held off for lying face down).
        boolean want = !mScreenOn && mSensors != null
                && LoxyKeys.getInt(mResolver, LoxyKeys.POCKET_SCREEN_OFF, 1) != 0
                && (Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, 0) != 0
                        || LoxyKeys.getInt(mResolver, FACE_DOWN, 0) != 0);
        if (want == mTiltListening) return;
        if (want) {
            Sensor acc = mSensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (acc == null) return;
            mFaceDown = false;
            mSensors.registerListener(mTilt, acc, SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            mTiltListening = true;
            // Laid down right after the screen went off: keep the processor awake long enough
            // to see it. Later the events come whenever it wakes (the AOD's minute ticks).
            if (mTiltLock == null) {
                mTiltLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Loxy:SmartAodTilt");
                mTiltLock.setReferenceCounted(false);
            }
            mTiltLock.acquire(TILT_WATCH_MS);
        } else {
            mSensors.unregisterListener(mTilt);
            mHandler.removeCallbacks(mFaceDownCheck);
            mFaceDown = false;
            mTiltListening = false;
            if (mTiltLock != null && mTiltLock.isHeld()) mTiltLock.release();
        }
    }

    private void faceDownStart() {
        if (LoxyKeys.getInt(mResolver, FACE_DOWN, 0) != 0) return;
        if (Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, 0) == 0) return;
        Log.i(LoxyApp.TAG, "Smart AOD: face down, AOD off");
        Settings.Secure.putInt(mResolver, FACE_DOWN, 1);
        write(0);
    }

    private void faceDownEnd() {
        if (LoxyKeys.getInt(mResolver, FACE_DOWN, 0) == 0) return;
        Settings.Secure.putInt(mResolver, FACE_DOWN, 0);
        Log.i(LoxyApp.TAG, "Smart AOD: no longer face down");
        // Still held off for an unused hour: that one brings it back later.
        if (LoxyKeys.getInt(mResolver, SUPPRESSED, 0) == 0) write(1);
    }

    private void updateSensors() {
        boolean want = mScreenOn && LoxyKeys.getInt(mResolver, LoxyKeys.POCKET_SCREEN_OFF, 1) != 0;
        if (want == mListening || mSensors == null) return;
        if (want) {
            Sensor prox = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            Sensor light = mSensors.getDefaultSensor(Sensor.TYPE_LIGHT);
            if (prox == null) return;
            mSensors.registerListener(mListener, prox, SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            if (light != null) {
                mSensors.registerListener(mListener, light, SensorManager.SENSOR_DELAY_NORMAL,
                        mHandler);
            } else {
                mLux = 0f; // no light sensor: proximity alone decides
            }
            mListening = true;
        } else {
            mSensors.unregisterListener(mListener);
            mHandler.removeCallbacks(mPocketOff);
            mNear = false;
            mLux = Float.MAX_VALUE;
            mListening = false;
        }
    }

    /** Turns the AOD off for this hour when the user never looks at it then. */
    private void decide() {
        decayIfNewDay();
        if (LoxyKeys.getInt(mResolver, LoxyKeys.SMART_AOD, 1) == 0) {
            restore();
            return;
        }
        // Account the AOD time of the screen-off period so far.
        if (!mScreenOn && mScreenOffAt > 0 && aodUserOn()) {
            long now = SystemClock.elapsedRealtime();
            record(slot(), (now - mScreenOffAt) / 60_000f, 0);
            mScreenOffAt = now;
        }
        int s = slot();
        float minutes = mPrefs.getFloat("m" + s, 0f);
        float glances = mPrefs.getFloat("g" + s, 0f);
        boolean unused = minutes >= MIN_AOD_MINUTES && glances < 0.5f;
        if (unused && !mScreenOn) {
            suppress();
        } else {
            restore();
        }
    }

    private void suppress() {
        if (LoxyKeys.getInt(mResolver, SUPPRESSED, 0) != 0) return;
        if (LoxyKeys.getInt(mResolver, FACE_DOWN, 0) != 0) {
            // Already off for lying face down: just mark the hour, the AOD stays off.
            Settings.Secure.putInt(mResolver, SUPPRESSED, 1);
            return;
        }
        if (Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, 0) == 0) return;
        Log.i(LoxyApp.TAG, "Smart AOD: unused hour " + slot() + ", AOD off");
        Settings.Secure.putInt(mResolver, SUPPRESSED, 1);
        write(0);
    }

    private void restore() {
        if (LoxyKeys.getInt(mResolver, SUPPRESSED, 0) == 0) return;
        Settings.Secure.putInt(mResolver, SUPPRESSED, 0);
        // Still face down: that one brings it back when the phone is turned over.
        if (LoxyKeys.getInt(mResolver, FACE_DOWN, 0) == 0) write(1);
    }

    private void write(int aod) {
        if (Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, -1) == aod) return;
        mOwnWrites.addLast(aod);
        Settings.Secure.putInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, aod);
    }

    /** The user wants the AOD (on now, or held off by us). */
    private boolean aodUserOn() {
        return Settings.Secure.getInt(mResolver, Settings.Secure.DOZE_ALWAYS_ON, 0) != 0
                || LoxyKeys.getInt(mResolver, SUPPRESSED, 0) != 0
                || LoxyKeys.getInt(mResolver, FACE_DOWN, 0) != 0;
    }

    private void record(int slot, float minutes, int glances) {
        mPrefs.edit()
                .putFloat("m" + slot, mPrefs.getFloat("m" + slot, 0f) + Math.max(0f, minutes))
                .putFloat("g" + slot, mPrefs.getFloat("g" + slot, 0f) + glances)
                .apply();
    }

    private void decayIfNewDay() {
        int day = (int) (System.currentTimeMillis() / 86_400_000L);
        int last = mPrefs.getInt("day", day);
        if (day <= last) {
            if (!mPrefs.contains("day")) mPrefs.edit().putInt("day", day).apply();
            return;
        }
        float k = (float) Math.pow(DAILY_DECAY, day - last);
        SharedPreferences.Editor e = mPrefs.edit().putInt("day", day);
        for (int s = 0; s < 168; s++) {
            e.putFloat("m" + s, mPrefs.getFloat("m" + s, 0f) * k);
            e.putFloat("g" + s, mPrefs.getFloat("g" + s, 0f) * k);
        }
        e.apply();
    }

    /** Hour of the week, 0..167. */
    private static int slot() {
        Calendar c = Calendar.getInstance();
        return (c.get(Calendar.DAY_OF_WEEK) - 1) * 24 + c.get(Calendar.HOUR_OF_DAY);
    }

    private boolean inCall() {
        AudioManager am = mContext.getSystemService(AudioManager.class);
        if (am == null) return false;
        int mode = am.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE;
    }
}
