/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared light direction for glass (item 153). Liquid glass catches a light that moves when the phone tilts; every
 * glass surface in a process asks this one source instead of registering its own sensor listener.
 *
 * <ul>
 *   <li>One gravity sensor listener per process at the "UI" rate, only while somebody listens.</li>
 *   <li>The raw tilt is smoothed with a spring per axis, so the highlight glides instead of jittering.</li>
 *   <li>The output is the light direction in view space, each axis -1..1, (0, -1) = light from the top.</li>
 *   <li>Respects the user's tilt strength ({@link LoxyKeys#ICON_TILT}, 0 = off: the light stays at the top).</li>
 * </ul>
 */
public final class LoxyTilt implements SensorEventListener {

    public interface Listener {
        /** Light direction in view space; both -1..1. Called on the main thread. */
        void onLight(float x, float y);
    }

    private static LoxyTilt sInstance;

    public static synchronized LoxyTilt get(Context context) {
        if (sInstance == null) sInstance = new LoxyTilt(context.getApplicationContext());
        return sInstance;
    }

    private final SensorManager mSensors;
    private final Sensor mGravity;
    private final Context mContext;
    private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final LoxySpringValue mX;
    private final LoxySpringValue mY;
    private boolean mRegistered;
    private float mStrength = 1f;

    private LoxyTilt(Context context) {
        mContext = context;
        mSensors = context.getSystemService(SensorManager.class);
        mGravity = mSensors == null ? null : mSensors.getDefaultSensor(Sensor.TYPE_GRAVITY);
        float[] spring = LoxyMotion.spring(0.6f, 1.0f);
        mX = new LoxySpringValue(0f, spring, (v, vel, s) -> dispatch());
        mY = new LoxySpringValue(-1f, spring, (v, vel, s) -> dispatch());
    }

    public float lightX() {
        return mX.value();
    }

    public float lightY() {
        return mY.value();
    }

    public void addListener(Listener l) {
        mListeners.addIfAbsent(l);
        l.onLight(mX.value(), mY.value());
        updateRegistration();
    }

    public void removeListener(Listener l) {
        mListeners.remove(l);
        updateRegistration();
    }

    private void updateRegistration() {
        mStrength = LoxyKeys.getInt(mContext.getContentResolver(), LoxyKeys.ICON_TILT, 60) / 100f;
        boolean want = !mListeners.isEmpty() && mGravity != null && mStrength > 0f;
        if (want && !mRegistered) {
            mSensors.registerListener(this, mGravity, SensorManager.SENSOR_DELAY_UI, mMain);
            mRegistered = true;
        } else if (!want && mRegistered) {
            mSensors.unregisterListener(this);
            mRegistered = false;
            mX.animateTo(0f);
            mY.animateTo(-1f);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        // Gravity in device coordinates: x to the right, y up. Tilting the top away (y drops) moves the light down,
        // tilting to the right moves it to the left: the light stays fixed in the room while the glass turns.
        float gx = e.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = e.values[1] / SensorManager.GRAVITY_EARTH;
        float lx = clamp(-gx * 1.6f) * mStrength;
        float ly = -1f + clamp((1f - gy) * 0.9f) * mStrength;
        mX.animateTo(lx);
        mY.animateTo(Math.max(-1f, Math.min(0.6f, ly)));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void dispatch() {
        float x = mX.value();
        float y = mY.value();
        for (Listener l : mListeners) l.onLight(x, y);
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }
}
