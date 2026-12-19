/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kestirme;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Back tap from the accelerometer, the way the phone feels a knock on its back: a short, sharp jolt along the
 * screen's axis (z) that stands out from the movement just before it. A knock must
 * <ul>
 *   <li>rise above the threshold (set by the sensitivity) on z, measured against a slow running mean,</li>
 *   <li>be mostly z (a bump from the side, or a step while walking, moves x and y as much),</li>
 *   <li>come out of calm: the jolt energy of the last 300 ms before it stays low (walking, shaking: no knocks),</li>
 *   <li>be short: the jolt falls back under half its threshold within 60 ms.</li>
 * </ul>
 * Two knocks 90–480 ms apart are a double tap, three a triple. A touch on the screen in the last 400 ms cancels
 * (a finger on the glass jolts the phone too). The last two seconds of jolts are kept for a little meter.
 */
public final class ArkaDokunma implements SensorEventListener {

    public interface Dinleyici {
        void vuruldu(int kez);
    }

    private final SensorManager mSm;
    private final Sensor mA;
    private final Dinleyici mD;
    private final Handler mH = new Handler(Looper.getMainLooper());
    private final Runnable mBitir = this::bitir;
    private float mOrtX = Float.NaN;
    private float mOrtY;
    private float mOrtZ;
    private final long[] mVurus = new long[3];
    private int mSay;
    private long mTepeBas;
    private boolean mTepede;
    private float mTepeMax;
    private long mSonVurus;
    private long mSonDokunma;
    /** Jolt energy, exponentially averaged over ~300 ms. */
    private float mEnerji;
    private float mEsik = 1.2f;
    /** The last 128 z jolts (for the meter). */
    public final float[] iz = new float[128];
    public int izYer;
    private boolean mDinliyor;

    public ArkaDokunma(Context c, Dinleyici d) {
        mSm = c.getSystemService(SensorManager.class);
        mA = mSm == null ? null : mSm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        mD = d;
    }

    /** Whether this phone can feel taps at all. */
    public boolean var() {
        return mA != null;
    }

    /** 0 = soft taps count, 1 = only firm ones. */
    public void setDuyarlilik(float d) {
        float k = Math.max(0f, Math.min(1f, d));
        mEsik = 0.75f + 1.1f * k;
    }

    /** The current threshold (m/s²), for the meter. */
    public float esik() {
        return mEsik;
    }

    public void ac() {
        if (mA == null || mDinliyor) return;
        mDinliyor = mSm.registerListener(this, mA, SensorManager.SENSOR_DELAY_FASTEST, mH);
    }

    public void kapat() {
        if (mSm != null && mDinliyor) mSm.unregisterListener(this);
        mDinliyor = false;
        mH.removeCallbacks(mBitir);
        mSay = 0;
    }

    /** The host saw a touch on the screen now. */
    public void dokunuldu() {
        mSonDokunma = SystemClock.uptimeMillis();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float x = e.values[0];
        float y = e.values[1];
        float z = e.values[2];
        if (Float.isNaN(mOrtX)) {
            mOrtX = x;
            mOrtY = y;
            mOrtZ = z;
        }
        // slow means follow gravity and the hand's slow turns
        mOrtX += (x - mOrtX) * 0.04f;
        mOrtY += (y - mOrtY) * 0.04f;
        mOrtZ += (z - mOrtZ) * 0.04f;
        float jx = Math.abs(x - mOrtX);
        float jy = Math.abs(y - mOrtY);
        float jz = Math.abs(z - mOrtZ);
        iz[izYer] = jz;
        izYer = (izYer + 1) % iz.length;
        long t = SystemClock.uptimeMillis();
        float onceki = mEnerji;
        mEnerji += ((jx * jx + jy * jy + jz * jz) - mEnerji) * 0.06f;
        if (!mTepede) {
            if (jz > mEsik && jz > 1.4f * Math.max(jx, jy) && onceki < mEsik * mEsik * 0.35f && t - mSonVurus > 70) {
                mTepede = true;
                mTepeBas = t;
                mTepeMax = jz;
            }
            return;
        }
        mTepeMax = Math.max(mTepeMax, jz);
        if (jz < mEsik * 0.5f) {
            mTepede = false;
            long sure = t - mTepeBas;
            if (sure <= 60) vurus(t);
        } else if (t - mTepeBas > 120) {
            // a long push, not a knock
            mTepede = false;
            mSay = 0;
        }
    }

    private void vurus(long t) {
        mSonVurus = t;
        if (t - mSonDokunma < 400) {
            mSay = 0;
            return;
        }
        if (mSay > 0) {
            long ara = t - mVurus[mSay - 1];
            if (ara > 480) mSay = 0;
            else if (ara < 90) return;
        }
        if (mSay < 3) mVurus[mSay++] = t;
        mH.removeCallbacks(mBitir);
        mH.postDelayed(mBitir, mSay >= 3 ? 10 : 500);
    }

    private void bitir() {
        int n = mSay;
        mSay = 0;
        if (n >= 2) mD.vuruldu(n);
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {
    }
}
