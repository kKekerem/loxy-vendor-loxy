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
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.hardware.display.AmbientDisplayConfiguration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

/**
 * Wake gestures.
 *
 * <p>The switches are the system's own (Ayarlar, Ekran): Settings.Secure.wake_gesture_enabled,
 * double_tap_to_wake and double_tap_to_sleep. Until 23 Dec this class kept loxy_ copies nobody could
 * switch and wrote them over the user's choice at every start (item 299).
 *
 * <p><b>Lift to wake</b> (loxy_lift_sensitivity): with the screen off, picking
 * the phone up turns the screen on (PowerManager.wakeUp, WAKE_REASON_LIFT), never in a pocket
 * (proximity near). The cheapest source the device has is used:
 * <ol>
 * <li>a wake gesture sensor (TYPE_WAKE_GESTURE): AOSP's own path, PhoneWindowManager wakes the
 * device when Settings.Secure.wake_gesture_enabled is 1, nothing to do here;</li>
 * <li>a pick-up gesture sensor (TYPE_PICK_UP_GESTURE, one-shot, in the sensor hub);</li>
 * <li>the accelerometer at 10 Hz: the wake-up variant when the device has one (batched), else
 * the normal one. A normal accelerometer only reports while the CPU is awake, so on hardware
 * that suspends with the screen off this last fallback can miss pick-ups; no wake lock is held
 * for it (battery).</li>
 * </ol>
 *
 * <p><b>Double tap to wake</b>: with the screen off only where the hardware does it
 * (config_supportDoubleTapWake, touch controller); on the always-on display through the touch
 * screen (DisplayManagerService#takesTouches, SystemUI PulsingGestureListener) or, where the phone
 * has them, the doze tap sensors, whose switches follow the one of the user here. What
 * exists is written to {@link #DOUBLE_TAP_SUPPORT}: native | doze | none. The emulator has
 * neither (no tap sensor, config false): "none", nothing is faked.
 */
final class WakeGestureController {
    private static final String TAG = "LoxyWakeGestures";

    /** native | doze | none; written here, read by Settings to show or explain the switch. */
    static final String DOUBLE_TAP_SUPPORT = "loxy_double_tap_wake_hw";
    private static final String TAP_TO_SLEEP_SET = "loxy_tap_to_sleep_set";
    static final String SUPPORT_NATIVE = "native";
    static final String SUPPORT_DOZE = "doze";
    static final String SUPPORT_NONE = "none";

    private static final int ACCEL_PERIOD_US = 100_000;
    private static final int ACCEL_BATCH_US = 400_000;
    private static final long PROXIMITY_TIMEOUT_MS = 300;
    /** A one-shot sensor that fired while the phone was in a pocket is re-armed after this. */
    private static final long REARM_MS = 1500;

    private final Context mContext;
    private final Handler mMain;
    private final ContentResolver mResolver;
    private final SensorManager mSensors;
    private final PowerManager mPower;
    private Handler mSensorHandler;

    private Sensor mWakeGesture;
    private Sensor mPickup;
    /**
     * Vendor wake-up pick-up sensor (begonia: "pickup Wakeup", type 33171036, on-change), used
     * when there is no standard one-shot TYPE_PICK_UP_GESTURE. Without it the lift fallback was
     * the accelerometer, which reports nothing while the CPU sleeps (user, 11 Nov: lift to
     * wake rarely works).
     */
    private Sensor mVendorPickup;
    private Sensor mAccel;
    private Sensor mProximity;

    private boolean mLiftEnabled;
    private boolean mArmed;
    private boolean mChecking;
    private final PickupDetector mDetector = new PickupDetector();

    private final TriggerEventListener mPickupTrigger = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            // One-shot: the sensor is disarmed now.
            mMain.post(() -> {
                if (!mArmed) return;
                mArmed = false;
                checkPocketThenWake();
            });
        }
    };

    /** Vendor pick-up events: 1 = picked up (MIUI), anything else is ignored. */
    private final SensorEventListener mVendorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            Log.i(TAG, "Vendor pick-up event " + (e.values.length > 0 ? e.values[0] : -1f));
            if (e.values.length == 0 || e.values[0] != 1f || !mArmed) return;
            disarm();
            checkPocketThenWake();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    /** A wake-up sensor whose type or name says pick up, null if the device has none. */
    private Sensor findVendorPickup() {
        for (Sensor s : mSensors.getSensorList(Sensor.TYPE_ALL)) {
            String id = (s.getStringType() + " " + s.getName()).toLowerCase(java.util.Locale.ROOT);
            if (s.isWakeUpSensor() && (id.contains("pickup") || id.contains("pick up")
                    || id.contains("pick_up"))) {
                return s;
            }
        }
        return null;
    }

    private final SensorEventListener mAccelListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            if (mDetector.onSample(e.timestamp, e.values[0], e.values[1], e.values[2])) {
                mMain.post(() -> {
                    if (mArmed && !mChecking) checkPocketThenWake();
                });
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    WakeGestureController(Context context, Handler mainHandler) {
        mContext = context;
        mMain = mainHandler;
        mResolver = context.getContentResolver();
        mSensors = context.getSystemService(SensorManager.class);
        mPower = context.getSystemService(PowerManager.class);
    }

    void start() {
        if (mSensors != null) {
            mWakeGesture = mSensors.getDefaultSensor(Sensor.TYPE_WAKE_GESTURE, true);
            mPickup = mSensors.getDefaultSensor(Sensor.TYPE_PICK_UP_GESTURE, true);
            if (mPickup == null) mPickup = mSensors.getDefaultSensor(Sensor.TYPE_PICK_UP_GESTURE);
            if (mPickup != null && mPickup.getReportingMode() != Sensor.REPORTING_MODE_ONE_SHOT) {
                mPickup = null;
            }
            if (mPickup == null) mVendorPickup = findVendorPickup();
            mAccel = mSensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true);
            if (mAccel == null) mAccel = mSensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            mProximity = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY, true);
            if (mProximity == null) mProximity = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        }
        Log.i(TAG, "Lift source: " + (mWakeGesture != null ? "wake gesture sensor"
                : mPickup != null ? "pick-up sensor"
                : mVendorPickup != null ? "vendor pick-up sensor " + mVendorPickup.getStringType()
                : mAccel != null ? (mAccel.isWakeUpSensor() ? "wake-up accelerometer"
                        : "accelerometer") : "none"));

        ContentObserver o = new ContentObserver(mMain) {
            @Override
            public void onChange(boolean selfChange) {
                reload();
            }
        };
        mResolver.registerContentObserver(Settings.Secure.getUriFor(
                Settings.Secure.WAKE_GESTURE_ENABLED), false, o, UserHandle.USER_ALL);
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.LIFT_SENSITIVITY), false, o,
                UserHandle.USER_ALL);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(
                Settings.Secure.DOUBLE_TAP_TO_WAKE), false, o, UserHandle.USER_ALL);
        firstRun();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_USER_SWITCHED.equals(i.getAction())) {
                    reload();
                } else {
                    updateArming();
                }
            }
        }, f, null, mMain, Context.RECEIVER_EXPORTED);
        reload();
    }

    /** Android ships "double tap to sleep" switched off and without a switch; Loxy turns it on, once. */
    private void firstRun() {
        if (Settings.Secure.getInt(mResolver, TAP_TO_SLEEP_SET, 0) == 1) return;
        Settings.Secure.putInt(mResolver, Settings.Secure.DOUBLE_TAP_TO_SLEEP, 1);
        Settings.Secure.putInt(mResolver, TAP_TO_SLEEP_SET, 1);
    }

    private void reload() {
        mLiftEnabled = Settings.Secure.getInt(mResolver, Settings.Secure.WAKE_GESTURE_ENABLED, 1) == 1;
        int sensitivity = LoxyKeys.getInt(mResolver, LoxyKeys.LIFT_SENSITIVITY, 50);
        Runnable apply = () -> mDetector.configure(sensitivity);
        if (mSensorHandler != null) {
            mSensorHandler.post(apply);
        } else {
            apply.run();
        }
        applyDoubleTap();
        if (mArmed) disarm();
        updateArming();
    }

    // ------------------------------------------------------------------ double tap

    private void applyDoubleTap() {
        boolean want = Settings.Secure.getInt(mResolver, Settings.Secure.DOUBLE_TAP_TO_WAKE, 0) == 1;
        boolean nativeTap = false;
        try {
            nativeTap = mContext.getResources().getBoolean(
                    com.android.internal.R.bool.config_supportDoubleTapWake);
        } catch (RuntimeException e) {
            Log.w(TAG, "config_supportDoubleTapWake unreadable", e);
        }
        boolean dozeDouble = false;
        boolean dozeTap = false;
        try {
            AmbientDisplayConfiguration adc = new AmbientDisplayConfiguration(mContext);
            dozeDouble = adc.doubleTapSensorAvailable();
            dozeTap = adc.tapSensorAvailable();
        } catch (RuntimeException e) {
            Log.w(TAG, "Ambient display configuration unreadable", e);
        }
        String support = nativeTap ? SUPPORT_NATIVE
                : (dozeDouble || dozeTap) ? SUPPORT_DOZE : SUPPORT_NONE;
        if (!support.equals(Settings.Secure.getString(mResolver, DOUBLE_TAP_SUPPORT))) {
            Settings.Secure.putString(mResolver, DOUBLE_TAP_SUPPORT, support);
            Log.i(TAG, "Double tap to wake support: " + support);
        }
        int v = want ? 1 : 0;
        if (dozeDouble) putIfChanged(Settings.Secure.DOZE_DOUBLE_TAP_GESTURE, v);
        if (dozeTap) putIfChanged(Settings.Secure.DOZE_TAP_SCREEN_GESTURE, v);
    }

    private void putIfChanged(String key, int value) {
        String cur = Settings.Secure.getString(mResolver, key);
        if (cur != null && cur.equals(Integer.toString(value))) return;
        Settings.Secure.putInt(mResolver, key, value);
    }

    // ------------------------------------------------------------------ lift to wake

    /** Main thread. Armed only while the screen is off and our own detection is used. */
    private void updateArming() {
        boolean want = mLiftEnabled && mWakeGesture == null
                && (mPickup != null || mVendorPickup != null || mAccel != null)
                && mPower != null && !mPower.isInteractive();
        if (want && !mArmed) {
            arm();
        } else if (!want && mArmed) {
            disarm();
        }
    }

    private void arm() {
        if (mPickup != null) {
            mArmed = mSensors.requestTriggerSensor(mPickupTrigger, mPickup);
            return;
        }
        if (mVendorPickup != null) {
            // A wake-up sensor: the hub wakes the CPU for its events, no wake lock needed.
            mArmed = mSensors.registerListener(mVendorListener, mVendorPickup,
                    SensorManager.SENSOR_DELAY_NORMAL, 0, mMain);
            return;
        }
        if (mSensorHandler == null) {
            HandlerThread t = new HandlerThread("loxy-wake", Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            mSensorHandler = new Handler(t.getLooper());
        }
        mSensorHandler.post(mDetector::reset);
        mArmed = mSensors.registerListener(mAccelListener, mAccel, ACCEL_PERIOD_US,
                mAccel.isWakeUpSensor() ? ACCEL_BATCH_US : 0, mSensorHandler);
    }

    private void disarm() {
        if (mPickup != null) {
            mSensors.cancelTriggerSensor(mPickupTrigger, mPickup);
        } else if (mVendorPickup != null) {
            mSensors.unregisterListener(mVendorListener);
        } else if (mAccel != null) {
            mSensors.unregisterListener(mAccelListener);
        }
        mArmed = false;
    }

    /** Main thread: reads the proximity sensor once, then wakes unless it is covered. */
    private void checkPocketThenWake() {
        if (mProximity == null) {
            wake();
            return;
        }
        mChecking = true;
        final boolean[] done = {false};
        final SensorEventListener[] holder = new SensorEventListener[1];
        final Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            mSensors.unregisterListener(holder[0]);
            mChecking = false;
            wake(); // no answer: do not block the gesture on a silent sensor
        };
        holder[0] = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                if (done[0]) return;
                done[0] = true;
                mMain.removeCallbacks(timeout);
                mSensors.unregisterListener(this);
                mChecking = false;
                float range = mProximity.getMaximumRange();
                boolean near = e.values[0] < Math.min(range, 5f);
                if (near) {
                    Log.i(TAG, "Pick-up ignored: proximity covered");
                    if (mPickup != null) mMain.postDelayed(() -> updateArming(), REARM_MS);
                } else {
                    wake();
                }
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int accuracy) {
            }
        };
        mSensors.registerListener(holder[0], mProximity, SensorManager.SENSOR_DELAY_NORMAL, mMain);
        mMain.postDelayed(timeout, PROXIMITY_TIMEOUT_MS);
    }

    private void wake() {
        if (mPower == null || mPower.isInteractive()) return;
        Log.i(TAG, "Lift to wake");
        mPower.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_LIFT, "loxy:lift");
    }

    /**
     * Pick-up from the accelerometer (10 Hz). The phone must first lie still for a second
     * (that pose is remembered), then move, and within 2.5 s end up tilted towards the user:
     * top raised (portrait) or a side raised (landscape), screen not facing down, and turned by
     * at least the sensitivity angle (40° at 0 .. 18° at 100) from the rest pose. A phone that
     * is only nudged on a table, or carried while it never rested, does not wake. Sensor thread.
     */
    static final class PickupDetector {
        private static final float G = SensorManager.GRAVITY_EARTH;
        private static final long MS = 1_000_000L;
        private static final long REST_NS = 1000 * MS;
        private static final long WINDOW_NS = 2500 * MS;
        private static final float STILL_DEV = 0.45f;   // m/s² off 1 g
        private static final float STILL_ANGLE = 6f;     // degrees between samples
        private static final float LP = 0.35f;           // gravity low-pass per 10 Hz sample

        private float mMinAngleCos = (float) Math.cos(Math.toRadians(29));

        private boolean mInit;
        private float mGx;
        private float mGy;
        private float mGz;
        private long mStillSince;
        private boolean mHasRest;
        private float mRx;
        private float mRy;
        private float mRz;
        private long mMotionStart;

        void configure(int sensitivity) {
            float s = Math.max(0, Math.min(100, sensitivity)) / 100f;
            mMinAngleCos = (float) Math.cos(Math.toRadians(40f - 22f * s));
        }

        void reset() {
            mInit = false;
            mHasRest = false;
            mMotionStart = 0;
        }

        /** True when a pick-up was recognised. */
        boolean onSample(long t, float x, float y, float z) {
            float mag = (float) Math.sqrt(x * x + y * y + z * z);
            if (mag < 1f) return false; // free fall or invalid
            float ux = x / mag;
            float uy = y / mag;
            float uz = z / mag;
            if (!mInit) {
                mGx = ux;
                mGy = uy;
                mGz = uz;
                mStillSince = t;
                mInit = true;
                return false;
            }
            float cosStep = ux * mGx + uy * mGy + uz * mGz;
            boolean still = Math.abs(mag - G) < STILL_DEV
                    && cosStep > (float) Math.cos(Math.toRadians(STILL_ANGLE));
            mGx += LP * (ux - mGx);
            mGy += LP * (uy - mGy);
            mGz += LP * (uz - mGz);
            float n = (float) Math.sqrt(mGx * mGx + mGy * mGy + mGz * mGz);
            float gx = mGx / n;
            float gy = mGy / n;
            float gz = mGz / n;

            if (still) {
                if (mMotionStart == 0 && t - mStillSince >= REST_NS) {
                    // Rested long enough: this is the pose to compare against.
                    mHasRest = true;
                    mRx = gx;
                    mRy = gy;
                    mRz = gz;
                }
            } else {
                mStillSince = t;
                if (mHasRest && mMotionStart == 0) mMotionStart = t;
            }
            if (mMotionStart == 0) return false;
            if (t - mMotionStart > WINDOW_NS) {
                // Moved but never ended up in a viewing pose: wait for the next rest.
                mMotionStart = 0;
                mHasRest = false;
                mStillSince = t;
                return false;
            }
            float cosFromRest = gx * mRx + gy * mRy + gz * mRz;
            boolean viewing = gz > -0.3f && (gy > 0.35f || Math.abs(gx) > 0.6f);
            if (viewing && cosFromRest < mMinAngleCos) {
                mMotionStart = 0;
                mHasRest = false;
                mStillSince = t;
                return true;
            }
            return false;
        }
    }
}
