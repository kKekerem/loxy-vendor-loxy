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
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.Process;
import android.os.UserHandle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Back tap ("Arkaya dokunma"): knock twice or three times on the back of the phone to run an
 * action. loxy_back_tap = JSON {"double": action, "triple": action} with the gesture actions
 * of {@link LoxyActions} (including "shortcut:&lt;id&gt;"); loxy_back_tap_sensitivity 0..100.
 *
 * <p>The accelerometer (100 Hz) and, when present, the gyroscope (50 Hz) are listened to only
 * while the screen is on and at least one action is set; everything else costs nothing.
 * {@link KnockDetector} does the work on the "loxy-backtap" thread.
 *
 * <p>Emulator: Extended controls do not offer a "knock", but the emulator console sets the
 * accelerometer directly (tools/backtap_emulator.sh in this package sends two or three short
 * +z pulses: "adb emu sensor set acceleration 0:9.77:12" then back to "0:9.77:0").
 */
final class BackTapController {
    private static final String TAG = "LoxyBackTap";

    static final String DOUBLE = "double";
    static final String TRIPLE = "triple";

    private static final int ACCEL_PERIOD_US = 5_000; // 200 Hz: a knock lasts 10-20 ms (item 53, 16 Dec)
    private static final int GYRO_PERIOD_US = 20_000;

    private final Context mContext;
    private final Handler mMain;
    private final ContentResolver mResolver;
    private final SensorManager mSensors;
    private final PowerManager mPower;
    private final Vibrator mVibrator;
    private final LoxyActions mActions;
    private final KnockDetector mDetector = new KnockDetector();
    private Sensor mAccel;
    private Sensor mGyro;
    private Handler mSensorHandler;

    private volatile String mDouble;
    private volatile String mTriple;
    private boolean mListening;

    private final SensorEventListener mListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            int type = e.sensor.getType();
            if (type == Sensor.TYPE_ACCELEROMETER) {
                int n = mDetector.onAccel(e.timestamp, e.values[0], e.values[1], e.values[2]);
                if (n == 2) {
                    fire(DOUBLE);
                } else if (n == 3) {
                    fire(TRIPLE);
                }
            } else if (type == Sensor.TYPE_GYROSCOPE) {
                mDetector.onGyro(e.timestamp, e.values[0], e.values[1], e.values[2]);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    BackTapController(Context context, Handler mainHandler) {
        mContext = context;
        mMain = mainHandler;
        mResolver = context.getContentResolver();
        mSensors = context.getSystemService(SensorManager.class);
        mPower = context.getSystemService(PowerManager.class);
        mVibrator = context.getSystemService(Vibrator.class);
        mActions = LoxyActions.get(context);
    }

    void start() {
        if (mSensors != null) {
            mAccel = mSensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            mGyro = mSensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        }
        if (mAccel == null) {
            Log.i(TAG, "No accelerometer: back tap unavailable");
            return;
        }
        ContentObserver o = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                reload();
            }
        };
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.BACK_TAP), false, o,
                UserHandle.USER_ALL);
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.BACK_TAP_SENSITIVITY), false, o,
                UserHandle.USER_ALL);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_USER_SWITCHED.equals(i.getAction())) {
                    reload();
                } else {
                    updateListening();
                }
            }
        }, f, null, mMain, Context.RECEIVER_EXPORTED);
        reload();
    }

    private void reload() {
        String dbl = null;
        String tpl = null;
        String json = LoxyKeys.getString(mResolver, LoxyKeys.BACK_TAP, "");
        if (!json.isEmpty()) {
            try {
                JSONObject o = new JSONObject(json);
                String a = o.optString(DOUBLE, LoxyActions.NONE);
                if (LoxyActions.isAction(a)) dbl = a;
                a = o.optString(TRIPLE, LoxyActions.NONE);
                if (LoxyActions.isAction(a)) tpl = a;
            } catch (JSONException e) {
                Log.w(TAG, "Invalid " + LoxyKeys.BACK_TAP, e);
            }
        }
        mDouble = dbl;
        mTriple = tpl;
        int sensitivity = LoxyKeys.getInt(mResolver, LoxyKeys.BACK_TAP_SENSITIVITY, 50);
        final boolean wantDouble = dbl != null;
        final boolean wantTriple = tpl != null;
        Runnable apply = () -> mDetector.configure(sensitivity, wantDouble, wantTriple);
        if (mSensorHandler != null) {
            mSensorHandler.post(apply);
        } else {
            apply.run();
        }
        if (dbl != null) mActions.prepare(dbl);
        if (tpl != null) mActions.prepare(tpl);
        updateListening();
    }

    private void updateListening() {
        boolean want = (mDouble != null || mTriple != null) && mPower != null
                && mPower.isInteractive();
        if (want == mListening) return;
        if (want) {
            if (mSensorHandler == null) {
                HandlerThread t = new HandlerThread("loxy-backtap",
                        Process.THREAD_PRIORITY_DISPLAY);
                t.start();
                mSensorHandler = new Handler(t.getLooper());
            }
            mSensorHandler.post(mDetector::reset);
            boolean ok = mSensors.registerListener(mListener, mAccel, ACCEL_PERIOD_US,
                    mSensorHandler);
            if (mGyro != null) {
                mSensors.registerListener(mListener, mGyro, GYRO_PERIOD_US, mSensorHandler);
            }
            mListening = ok;
            if (!ok) Log.w(TAG, "Accelerometer registration failed");
        } else {
            mSensors.unregisterListener(mListener);
            mListening = false;
        }
    }

    /** Sensor thread. */
    private void fire(String slot) {
        String action = DOUBLE.equals(slot) ? mDouble : mTriple;
        if (action == null) return;
        if (mVibrator != null && mVibrator.hasVibrator()) {
            mVibrator.vibrate(VibrationEffect.createPredefined(DOUBLE.equals(slot)
                    ? VibrationEffect.EFFECT_DOUBLE_CLICK : VibrationEffect.EFFECT_HEAVY_CLICK));
        }
        Log.i(TAG, "Back tap " + slot + " -> " + action);
        mActions.perform(action, "backtap:" + slot);
    }

    /**
     * Finds knocks on the back of the phone in accelerometer samples (m/s², device axes: +z
     * comes out of the screen). A knock on the back pushes the phone toward the user, so its
     * first lobe is a short +z spike; a touch on the screen pushes it into the hand (-z first).
     *
     * <ul>
     * <li>Gravity is tracked with a slow low-pass and frozen while a pulse is measured; the
     * high-passed z axis is the knock signal.</li>
     * <li>A knock: +z above the threshold (sensitivity), z clearly stronger than x and y, back
     * below half the threshold within 160 ms, peak under 30 m/s² (drops and bumps are bigger),
     * the phone calm just before it (accelerometer activity and gyroscope rate low: rejects
     * walking, swinging and putting the phone down).</li>
     * <li>Knocks 90..500 ms apart form a gesture; 500 ms of quiet ends it. Two knocks = double,
     * three = triple (fired at once). When no triple action is set, the double fires on the
     * second knock without waiting.</li>
     * <li>A -z-first pulse resets the gesture (screen tap), except the rebound lobe that
     * follows a knock; long pulses (moving, turning the phone) reset it too.</li>
     * </ul>
     * The thresholds are first values chosen for a hand-held phone; they still need tuning on
     * real hardware. Sensor thread only.
     */
    static final class KnockDetector {
        private static final float GRAVITY_TAU = 0.20f;
        private static final float ENV_TAU = 0.60f;
        private static final float GYRO_TAU = 0.15f;
        private static final long MS = 1_000_000L;
        private static final long MAX_PULSE_NS = 160 * MS;
        private static final long REFRACTORY_NS = 70 * MS;
        private static final long REBOUND_NS = 160 * MS;
        private static final long MIN_GAP_NS = 90 * MS;
        private static final long MAX_GAP_NS = 500 * MS;
        private static final long COOLDOWN_NS = 700 * MS;
        private static final float MAX_PEAK = 30f;
        private static final float GYRO_MAX = 1.2f;
        private static final float DOMINANCE = 1.2f;

        private float mThreshold = 2.95f;
        private boolean mWantDouble = true;
        private boolean mWantTriple = true;

        private boolean mInit;
        private long mLastT;
        private float mGx;
        private float mGy;
        private float mGz;
        private float mEnv;
        private float mGyroEnv;
        private long mLastGyroT;

        /** 0 idle, +1 / -1 measuring a pulse of that sign. */
        private int mPulseSign;
        private boolean mPulseValid;
        private long mPulseStart;
        private float mPulsePeak;
        private long mLastPulseEnd;
        private long mLastKnockEnd = Long.MIN_VALUE / 2;

        private int mKnocks;
        private long mLastKnock;
        private long mCooldownUntil;

        void configure(int sensitivity, boolean wantDouble, boolean wantTriple) {
            float s = Math.max(0, Math.min(100, sensitivity)) / 100f;
            mThreshold = 4.5f - 3.1f * s; // 4.5 m/s² (firm knocks) .. 1.4 m/s² (light taps)
            mWantDouble = wantDouble;
            mWantTriple = wantTriple;
        }

        void reset() {
            mInit = false;
            mPulseSign = 0;
            mKnocks = 0;
            mEnv = 0f;
            mGyroEnv = 0f;
            mLastGyroT = 0;
        }

        void onGyro(long t, float x, float y, float z) {
            float mag = (float) Math.sqrt(x * x + y * y + z * z);
            if (mLastGyroT == 0) {
                mGyroEnv = mag;
            } else {
                float dt = clampDt(t - mLastGyroT);
                mGyroEnv += dt / (GYRO_TAU + dt) * (mag - mGyroEnv);
            }
            mLastGyroT = t;
        }

        /** Returns 2 or 3 when a double / triple knock (that has an action) just completed. */
        int onAccel(long t, float x, float y, float z) {
            if (!mInit) {
                mGx = x;
                mGy = y;
                mGz = z;
                mLastT = t;
                mLastPulseEnd = t;
                mInit = true;
                return 0;
            }
            float dt = clampDt(t - mLastT);
            mLastT = t;
            float hx = x - mGx;
            float hy = y - mGy;
            float hz = z - mGz;
            if (mPulseSign == 0 || !mPulseValid) {
                float k = dt / (GRAVITY_TAU + dt);
                mGx += k * (x - mGx);
                mGy += k * (y - mGy);
                mGz += k * (z - mGz);
            }
            int result = 0;
            if (mKnocks > 0 && t - mLastKnock > MAX_GAP_NS) result = finish(t);

            if (mPulseSign == 0) {
                float mag = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
                mEnv += dt / (ENV_TAU + dt) * (Math.min(mag, mThreshold) - mEnv);
                if (t - mLastPulseEnd < REFRACTORY_NS || t < mCooldownUntil) return result;
                float az = Math.abs(hz);
                if (az > mThreshold) {
                    mPulseSign = hz > 0 ? 1 : -1;
                    mPulseStart = t;
                    mPulsePeak = az;
                    float side = Math.max(Math.abs(hx), Math.abs(hy));
                    // Calm before the pulse, z dominant: otherwise it is motion, not a knock.
                    mPulseValid = az > DOMINANCE * side
                            && mEnv < 0.4f * mThreshold
                            && az > 2.5f * mEnv
                            && mGyroEnv < GYRO_MAX;
                }
                return result;
            }

            // Measuring a pulse.
            float az = Math.abs(hz);
            if (az > mPulsePeak) mPulsePeak = az;
            if (t - mPulseStart > MAX_PULSE_NS) mPulseValid = false;
            if (az >= 0.5f * mThreshold) return result;
            // The pulse ended.
            mLastPulseEnd = t;
            int sign = mPulseSign;
            mPulseSign = 0;
            if (sign < 0) {
                // The rebound lobe of a knock is expected; anything else is a screen tap.
                if (t - mLastKnockEnd > REBOUND_NS) mKnocks = 0;
                return result;
            }
            if (!mPulseValid || mPulsePeak > MAX_PEAK) {
                mKnocks = 0;
                return result;
            }
            mLastKnockEnd = t;
            int n = knock(mPulseStart);
            return n != 0 ? n : result;
        }

        private int knock(long start) {
            if (mKnocks > 0 && start - mLastKnock < MIN_GAP_NS) return 0;
            mKnocks++;
            mLastKnock = start;
            if (mKnocks >= 3) return fire(3, start);
            if (mKnocks == 2 && !mWantTriple) return fire(2, start);
            return 0;
        }

        private int finish(long t) {
            int n = mKnocks;
            mKnocks = 0;
            return n == 2 ? fire(2, t) : 0;
        }

        private int fire(int n, long t) {
            mKnocks = 0;
            mCooldownUntil = t + COOLDOWN_NS;
            if (n == 2 && mWantDouble) return 2;
            if (n == 3 && mWantTriple) return 3;
            return 0;
        }

        private static float clampDt(long ns) {
            float dt = ns * 1e-9f;
            return dt < 0.001f ? 0.001f : (dt > 0.1f ? 0.1f : dt);
        }
    }
}
