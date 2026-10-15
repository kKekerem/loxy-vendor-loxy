/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.view.Choreographer;

/**
 * Minimal frame-driven damped harmonic oscillator m x'' + c x' + k (x - t) = 0
 * for Loxy custom views. Interruptible: retargeting keeps the current velocity
 * (v0 handoff, constitution Madde 23). No durations anywhere.
 */
public final class LoxySpringValue implements Choreographer.FrameCallback {
    public interface Listener {
        void onSpringUpdate(float value, float velocity, boolean settled);
    }

    private float mValue;
    private float mVelocity;
    private float mTarget;
    private float mStiffness;
    private float mDamping;
    private final float mMass;
    private long mLastFrameNanos;
    private boolean mRunning;
    private final Listener mListener;

    public LoxySpringValue(float initial, float[] spring, Listener listener) {
        mValue = initial;
        mTarget = initial;
        mStiffness = spring[0];
        mDamping = spring[1];
        mMass = 1f;
        mListener = listener;
    }

    public void setSpring(float[] spring) {
        mStiffness = spring[0];
        mDamping = spring[1];
    }

    public float value() {
        return mValue;
    }

    /** Animate to {@code target} keeping the current velocity. */
    public void animateTo(float target) {
        mTarget = target;
        start();
    }

    /** Add an impulse (e.g. fling / tap) and animate back to the target. */
    public void kick(float velocity) {
        mVelocity += velocity;
        start();
    }

    public void snapTo(float value) {
        stop();
        mValue = value;
        mTarget = value;
        mVelocity = 0;
        mListener.onSpringUpdate(mValue, 0, true);
    }

    private void start() {
        if (mRunning) return;
        mRunning = true;
        mLastFrameNanos = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    public void stop() {
        if (!mRunning) return;
        mRunning = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!mRunning) return;
        float dt = mLastFrameNanos == 0 ? 1f / 60f
                : Math.min(1f / 30f, (frameTimeNanos - mLastFrameNanos) / 1e9f);
        mLastFrameNanos = frameTimeNanos;
        float c = 2f * mDamping * (float) Math.sqrt(mStiffness * mMass);
        // Sub-step for stability at high stiffness.
        int steps = 4;
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            float a = (-mStiffness * (mValue - mTarget) - c * mVelocity) / mMass;
            mVelocity += a * h;
            mValue += mVelocity * h;
        }
        boolean settled = Math.abs(mVelocity) < 0.01f && Math.abs(mValue - mTarget) < 0.001f;
        if (settled) {
            mValue = mTarget;
            mVelocity = 0;
            mRunning = false;
        }
        mListener.onSpringUpdate(mValue, mVelocity, settled);
        if (mRunning) Choreographer.getInstance().postFrameCallback(this);
    }
}
