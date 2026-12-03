/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

/**
 * Loxy motion system (item 153, foundation of every control): spring presets tuned to feel like the system this
 * design follows, physics helpers for gestures (rubber banding, fling projection, detent choice), a velocity
 * tracker wrapper and a small multi-dimensional spring for 2D motion. Everything is a spring or a physical
 * projection; nothing here runs on a fixed duration (the constitution forbids duration animators).
 *
 * <p>Spring arrays are {stiffness, dampingRatio} for {@link LoxySpringValue} (unit mass). The presets are the
 * response / damping pairs of the reference system converted to stiffness: k = (2 pi / response)^2.
 */
public final class LoxyMotion {

    private LoxyMotion() { }

    // ------------------------------------------------------------------ spring presets

    /** response 0.55 s, damping 1.0: smooth, no overshoot (default for most UI). */
    public static final float[] SMOOTH = spring(0.55f, 1.0f);
    /** response 0.50 s, damping 0.70: a visible bounce (playful elements, island, sheets on release). */
    public static final float[] BOUNCY = spring(0.50f, 0.70f);
    /** response 0.35 s, damping 0.85: quick and tight (toggles, selection thumbs). */
    public static final float[] SNAPPY = spring(0.35f, 0.85f);
    /** response 0.15 s, damping 0.86: follows a finger with a hint of lag (interactive drags). */
    public static final float[] INTERACTIVE = spring(0.15f, 0.86f);
    /** response 0.25 s, damping 0.90: press-down feedback. */
    public static final float[] PRESS_DOWN = spring(0.25f, 0.90f);
    /** response 0.40 s, damping 0.60: press release (springs back with a little overshoot). */
    public static final float[] PRESS_UP = spring(0.40f, 0.60f);
    /** response 0.42 s, damping 0.82: sheets and panels settling into a detent. */
    public static final float[] SHEET = spring(0.42f, 0.82f);
    /** response 0.38 s, damping 0.78: menus growing out of their source. */
    public static final float[] MENU = spring(0.38f, 0.78f);
    /** response 0.60 s, damping 0.92: large surfaces (full-screen transitions). */
    public static final float[] LARGE = spring(0.60f, 0.92f);

    /** {stiffness, damping} from a response time in seconds and a damping ratio. */
    public static float[] spring(float responseSeconds, float dampingRatio) {
        float w = (float) (2.0 * Math.PI / Math.max(0.02f, responseSeconds));
        return new float[] {w * w, dampingRatio};
    }

    /**
     * Same preset scaled by the user's motion speed (Loxy UI > Hareket hızı, 100 = as designed, larger is
     * faster): stiffness grows with the square of the speed factor so the response time scales linearly.
     */
    public static float[] scaled(float[] spring, int speedPercent) {
        float k = Math.max(0.25f, Math.min(4f, speedPercent / 100f));
        return new float[] {spring[0] * k * k, spring[1]};
    }

    // ------------------------------------------------------------------ gesture physics

    /**
     * Rubber band: maps an overshoot [offset] past a limit to the displayed offset. [dimension] is the size of the
     * dragged element; the result never exceeds about half of it, approaching it ever more slowly.
     * Classic formula: (1 - 1 / (offset * c / d + 1)) * d with c = 0.55.
     */
    public static float rubberBand(float offset, float dimension) {
        if (dimension <= 0f) return 0f;
        float c = 0.55f;
        float sign = Math.signum(offset);
        float x = Math.abs(offset);
        return sign * (1f - 1f / (x * c / dimension + 1f)) * dimension;
    }

    /** Clamps [value] into [min, max] with a rubber band past both ends (dimension = size of the element). */
    public static float rubberClamp(float value, float min, float max, float dimension) {
        if (value < min) return min + rubberBand(value - min, dimension);
        if (value > max) return max + rubberBand(value - max, dimension);
        return value;
    }

    /**
     * Where a fling with [velocity] (px/s) would come to rest under the given deceleration rate (per millisecond,
     * 0.998 = normal scroll, 0.99 = fast stop). Used to pick detents and pages the way a scroll view decides.
     */
    public static float project(float velocity, float decelerationRate) {
        float d = Math.max(0.9f, Math.min(0.9999f, decelerationRate));
        return (velocity / 1000f) * d / (1f - d);
    }

    /** {@link #project} with the normal deceleration rate. */
    public static float project(float velocity) {
        return project(velocity, 0.998f);
    }

    /**
     * Picks the index of the detent nearest to where the gesture would end: current position plus the projected
     * fling. [detents] must be sorted ascending.
     */
    public static int nearestDetent(float position, float velocity, float[] detents) {
        float target = position + project(velocity, 0.99f);
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < detents.length; i++) {
            float d = Math.abs(detents[i] - target);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Initial spring velocity (in "progress per second") when a gesture hands over to a spring. */
    public static float relativeVelocity(float pxPerSecond, float from, float to) {
        float span = to - from;
        return Math.abs(span) < 1e-3f ? 0f : pxPerSecond / span;
    }

    /** Linear interpolation. */
    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Maps [v] from [a, b] to 0..1, clamped. */
    public static float progress(float v, float a, float b) {
        if (a == b) return v >= b ? 1f : 0f;
        return Math.max(0f, Math.min(1f, (v - a) / (b - a)));
    }

    // ------------------------------------------------------------------ velocity

    /** Thin wrapper over {@link VelocityTracker} that also remembers the start of the gesture. */
    public static final class Tracker {
        private VelocityTracker mTracker;
        private float mStartX;
        private float mStartY;

        public void down(MotionEvent e) {
            if (mTracker == null) mTracker = VelocityTracker.obtain();
            else mTracker.clear();
            mTracker.addMovement(e);
            mStartX = e.getRawX();
            mStartY = e.getRawY();
        }

        public void move(MotionEvent e) {
            if (mTracker != null) mTracker.addMovement(e);
        }

        /** Velocity in px/s, [maxVelocity] clamps it (ViewConfiguration's maximum fling velocity). */
        public float[] velocity(float maxVelocity) {
            if (mTracker == null) return new float[] {0f, 0f};
            mTracker.computeCurrentVelocity(1000, maxVelocity);
            return new float[] {mTracker.getXVelocity(), mTracker.getYVelocity()};
        }

        public float dx(MotionEvent e) {
            return e.getRawX() - mStartX;
        }

        public float dy(MotionEvent e) {
            return e.getRawY() - mStartY;
        }

        public void recycle() {
            if (mTracker != null) {
                mTracker.recycle();
                mTracker = null;
            }
        }
    }

    // ------------------------------------------------------------------ 2D spring

    /**
     * Two springs sharing one preset for 2D motion (a dragged card flying back, a lens following a finger).
     * Calls [listener] on every frame with both values.
     */
    public static final class Spring2D {
        public interface Listener {
            void onUpdate(float x, float y, boolean settled);
        }

        private final LoxySpringValue mX;
        private final LoxySpringValue mY;
        private final Listener mListener;
        private boolean mXSettled = true;
        private boolean mYSettled = true;

        public Spring2D(float x, float y, float[] spring, Listener listener) {
            mListener = listener;
            mX = new LoxySpringValue(x, spring, (v, vel, settled) -> {
                mXSettled = settled;
                notifyListener();
            });
            mY = new LoxySpringValue(y, spring, (v, vel, settled) -> {
                mYSettled = settled;
                notifyListener();
            });
        }

        private void notifyListener() {
            if (mListener != null) mListener.onUpdate(mX.value(), mY.value(), mXSettled && mYSettled);
        }

        public void animateTo(float x, float y) {
            mXSettled = false;
            mYSettled = false;
            mX.animateTo(x);
            mY.animateTo(y);
        }

        /** Hands a gesture's velocity (px/s) to the springs, then animates to the target. */
        public void flingTo(float x, float y, float vx, float vy) {
            mX.kick(vx);
            mY.kick(vy);
            animateTo(x, y);
        }

        public void snapTo(float x, float y) {
            mX.snapTo(x);
            mY.snapTo(y);
            mXSettled = true;
            mYSettled = true;
        }

        public float x() {
            return mX.value();
        }

        public float y() {
            return mY.value();
        }

        public void stop() {
            mX.stop();
            mY.stop();
        }
    }

    // ------------------------------------------------------------------ press feedback

    /**
     * Press feedback for any view: sinks it to [pressedScale] with {@link #PRESS_DOWN}, releases with
     * {@link #PRESS_UP} (a small overshoot). Returns the spring so the caller can also read it for highlights.
     */
    public static LoxySpringValue pressScale(View view, float pressedScale) {
        final float k = 1f - pressedScale;
        LoxySpringValue s = new LoxySpringValue(0f, PRESS_DOWN, (v, vel, settled) -> {
            float scale = 1f - k * v;
            view.setScaleX(scale);
            view.setScaleY(scale);
        });
        return s;
    }

    /** Presses / releases a {@link #pressScale} spring with the matching preset. */
    public static void setPressed(LoxySpringValue pressSpring, boolean pressed) {
        pressSpring.setSpring(pressed ? PRESS_DOWN : PRESS_UP);
        pressSpring.animateTo(pressed ? 1f : 0f);
    }
}
