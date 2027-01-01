/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.view.animation.Interpolator;

/**
 * Item 400: the way a spring goes over what is left when the finger lets go, for code that plays an animator with a
 * duration and an interpolator. The finger's speed goes over into the spring, so nothing starts anew in the middle of a
 * movement; a page or a sheet never runs past its place: a faster finger only makes the spring stiffer (at that point it
 * is the plain slowing down of a thrown thing). The animator has to run for {@link #ms}.
 */
public final class LoxyWay implements Interpolator {
    /** {stiffness, damping ratio}. A page of icons, a card of the recent apps. */
    public static final float[] PAGE = {185f, 1f};
    /** The app drawer, a sheet, the recent apps leaving. */
    public static final float[] SHEET = {290f, 1f};
    /** What comes to stay and may swing a little: the recent apps coming, icons growing back. */
    public static final float[] ARRIVE = {300f, 0.82f};

    /** The part of the way nobody sees any more. */
    public static final float FINE = 0.002f;

    /** How long the way takes. */
    public long ms = 1;

    private double mW = 1;
    private double mZ = 1;
    private double mV;
    private double mSeconds = 0.001;
    private double mWhole = 1;

    /**
     * @param spring {stiffness, damping ratio}
     * @param quick the user's speed of all movements, 1 = as designed
     * @param speed how much of the way the finger did in a second when it let go; negative = it went the other way
     * @param fine the part of the way that is too small to be seen
     */
    public LoxyWay set(float[] spring, float quick, float speed, float fine) {
        mZ = Math.min(1f, spring[1]);
        mW = Math.sqrt(spring[0]) * Math.max(0.2f, quick);
        mV = Float.isNaN(speed) ? 0 : speed;
        if (mZ >= 1) {
            // past its place it would come back: a page does not do that
            mW = Math.max(mW, Math.min(mV, MOST));
            mV = Math.min(mV, mW);
        } else {
            // what may swing does not swing wildly after a hard throw
            mV = Math.min(mV, 1.2 * mW);
        }
        mV = Math.max(mV, -0.6 * mW);
        final double least = Math.max(1e-5, Math.min(0.2, fine));
        // the last moment at which more than that is left
        double t = 0;
        double last = 0;
        while (t < LONGEST) {
            t += STEP;
            if (Math.abs(left(t)) > least) last = t;
            else if (envelope(t) < least) break;
        }
        mSeconds = Math.min(LONGEST, last + STEP);
        mWhole = 1 - left(mSeconds);
        ms = Math.max(1, Math.round(mSeconds * 1000));
        return this;
    }

    /** From standing still. */
    public LoxyWay set(float[] spring, float quick) {
        return set(spring, quick, 0f, FINE);
    }

    /** What is left of the way after {@code t} seconds. */
    private double left(double t) {
        if (mZ >= 1) return (1 + (mW - mV) * t) * Math.exp(-mW * t);
        final double d = mW * Math.sqrt(1 - mZ * mZ);
        return Math.exp(-mZ * mW * t) * (Math.cos(d * t) + (mZ * mW - mV) / d * Math.sin(d * t));
    }

    private double envelope(double t) {
        if (mZ >= 1) return Math.abs(left(t));
        final double d = mW * Math.sqrt(1 - mZ * mZ);
        return Math.exp(-mZ * mW * t) * Math.hypot(1, (mZ * mW - mV) / d);
    }

    @Override
    public float getInterpolation(float x) {
        if (x <= 0f) return 0f;
        if (x >= 1f) return 1f;
        return (float) ((1 - left(x * mSeconds)) / mWhole);
    }

    /** What {@code then} makes of this way: for what follows the movement (a scrim, a scale). */
    public Interpolator then(Interpolator then) {
        return x -> then.getInterpolation(Math.max(0f, Math.min(1f, getInterpolation(x))));
    }

    /** This way in an animation that lasts {@code whole} ms because something else in it takes longer. */
    public Interpolator over(long whole) {
        return x -> getInterpolation(x * whole / ms);
    }

    private static final double MOST = 34;
    private static final double STEP = 1 / 480.0;
    private static final double LONGEST = 1.6;
}
