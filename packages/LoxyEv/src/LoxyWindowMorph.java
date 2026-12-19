/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.RectF;

/**
 * App open / close choreography (items 137 / 154: "uygulama açıp kapama çok iyi olacak"). The window is a rounded
 * rectangle travelling between the icon and the screen; this class owns its geometry and its springs so the
 * launcher's real transition and the gallery prototype move identically.
 *
 * <p>Model:
 * <ul>
 *   <li>Four independent springs: centre x, centre y, width, height. Opening uses {@link LoxyMotion#SMOOTH}-ish
 *       values for size and a slightly bouncier one for position, which gives the "pulled out of the icon" feel; the
 *       corner radius is derived from the size (icon radius at icon size, screen corner radius at full size).</li>
 *   <li>Interruptible at any moment: {@link #open} / {@link #close} retarget the springs from wherever they are, with
 *       their current velocity, so a close started half-way through an open just turns around.</li>
 *   <li>Interactive close: {@link #track} maps a home gesture (finger offset and velocity) to a shrinking, following
 *       window (scale falls with the drag, the window trails the finger, slight rubber band sideways);
 *       {@link #release} decides by projected position and velocity whether to go home (into the icon, carrying
 *       the finger's velocity) or back to full screen.</li>
 *   <li>Content cross-fade: {@link #contentAlpha} rises over the first part of an open and is held during
 *       interaction, the icon's alpha is its complement; nothing ever goes black between them.</li>
 * </ul>
 */
public final class LoxyWindowMorph {

    public interface Listener {
        /** Geometry changed; draw the window at {@link #rect()} with {@link #radius()}. */
        void onFrame(LoxyWindowMorph morph);

        default void onSettled(LoxyWindowMorph morph, boolean open) { }
    }

    /** Position springs: a touch bouncier than size, so the window seems to fly out of the icon. */
    public static final float[] POSITION = LoxyMotion.spring(0.42f, 0.86f);
    public static final float[] SIZE = LoxyMotion.spring(0.40f, 0.95f);
    /** Closing into the icon is a little quicker and firmer. */
    public static final float[] CLOSE_POSITION = LoxyMotion.spring(0.36f, 0.90f);
    public static final float[] CLOSE_SIZE = LoxyMotion.spring(0.34f, 1.0f);

    private final RectF mIcon = new RectF();
    private final RectF mScreen = new RectF();
    private final RectF mRect = new RectF();
    private final LoxySpringValue mCx;
    private final LoxySpringValue mCy;
    private final LoxySpringValue mW;
    private final LoxySpringValue mH;
    private final Listener mListener;
    private float mIconRadius;
    private float mScreenRadius;
    private boolean mOpen;
    private boolean mTracking;
    private int mSettledCount;

    public LoxyWindowMorph(Listener listener) {
        mListener = listener;
        LoxySpringValue.Listener l = (v, vel, settled) -> onSpring(settled);
        mCx = new LoxySpringValue(0f, POSITION, l);
        mCy = new LoxySpringValue(0f, POSITION, l);
        mW = new LoxySpringValue(0f, SIZE, l);
        mH = new LoxySpringValue(0f, SIZE, l);
    }

    private void onSpring(boolean settled) {
        if (mListener != null) mListener.onFrame(this);
        if (settled && !mTracking) {
            mSettledCount++;
            if (mSettledCount >= 4 && mListener != null) {
                mSettledCount = 0;
                mListener.onSettled(this, mOpen);
            }
        }
    }

    /** Where the window starts and ends: the icon's bounds and radius, the screen's bounds and corner radius. */
    public void setBounds(RectF icon, float iconRadius, RectF screen, float screenRadius) {
        mIcon.set(icon);
        mScreen.set(screen);
        mIconRadius = iconRadius;
        mScreenRadius = screenRadius;
    }

    /** Puts the window on the icon without motion (start of an open). */
    public void snapToIcon() {
        mCx.snapTo(mIcon.centerX());
        mCy.snapTo(mIcon.centerY());
        mW.snapTo(mIcon.width());
        mH.snapTo(mIcon.height());
        mOpen = false;
        if (mListener != null) mListener.onFrame(this);
    }

    public void open() {
        mOpen = true;
        mTracking = false;
        mSettledCount = 0;
        mCx.setSpring(POSITION);
        mCy.setSpring(POSITION);
        mW.setSpring(SIZE);
        mH.setSpring(SIZE);
        mCx.animateTo(mScreen.centerX());
        mCy.animateTo(mScreen.centerY());
        mW.animateTo(mScreen.width());
        mH.animateTo(mScreen.height());
    }

    public void close() {
        mOpen = false;
        mTracking = false;
        mSettledCount = 0;
        mCx.setSpring(CLOSE_POSITION);
        mCy.setSpring(CLOSE_POSITION);
        mW.setSpring(CLOSE_SIZE);
        mH.setSpring(CLOSE_SIZE);
        mCx.animateTo(mIcon.centerX());
        mCy.animateTo(mIcon.centerY());
        mW.animateTo(mIcon.width());
        mH.animateTo(mIcon.height());
    }

    public boolean isOpen() {
        return mOpen;
    }

    /**
     * Interactive home gesture. [dx], [dy] = finger offset from where the gesture started (dy negative = up).
     * The window shrinks as the finger rises (to 35 % at a full-screen drag), trails the finger and leans sideways.
     */
    public void track(float dx, float dy) {
        mTracking = true;
        float sh = mScreen.height();
        float up = Math.max(0f, -dy);
        float k = 1f - 0.65f * LoxyMotion.progress(up, 0f, sh * 0.9f);
        float w = mScreen.width() * k;
        float h = mScreen.height() * k;
        float cx = mScreen.centerX() + LoxyMotion.rubberBand(dx, mScreen.width()) * 0.8f;
        // the window's bottom edge follows the finger; its centre is half its height above
        float bottom = mScreen.bottom - up + (dy > 0 ? LoxyMotion.rubberBand(dy, sh) * 0.3f : 0f);
        float cy = bottom - h / 2f;
        mCx.snapTo(cx);
        mCy.snapTo(cy);
        mW.snapTo(w);
        mH.snapTo(h);
        if (mListener != null) mListener.onFrame(this);
    }

    /**
     * End of the home gesture with the finger's velocity (px/s). Goes home when the projected rise passes a quarter
     * of the screen or the fling is clearly upwards; otherwise returns to full screen. The springs start with the
     * finger's velocity, so there is no visible hand-over.
     */
    public void release(float vx, float vy) {
        mTracking = false;
        float projectedUp = (mScreen.bottom - (mCy.value() + mH.value() / 2f)) - LoxyMotion.project(vy, 0.99f);
        boolean home = vy < -900f || projectedUp > mScreen.height() * 0.25f;
        mCx.kick(vx);
        mCy.kick(vy);
        if (home) close();
        else open();
    }

    /** Current window rectangle. */
    public RectF rect() {
        float w = Math.max(1f, mW.value());
        float h = Math.max(1f, mH.value());
        mRect.set(mCx.value() - w / 2f, mCy.value() - h / 2f, mCx.value() + w / 2f, mCy.value() + h / 2f);
        return mRect;
    }

    /** 0 at icon size .. 1 at screen size (by width). */
    public float sizeProgress() {
        return LoxyMotion.progress(mW.value(), mIcon.width(), mScreen.width());
    }

    /** Corner radius for the current size (icon radius .. screen corner radius). */
    public float radius() {
        float p = sizeProgress();
        // the radius stays large until the window is nearly full size, then settles into the screen corners
        float eased = p * p;
        float minSide = Math.min(mW.value(), mH.value());
        return Math.min(minSide / 2f, LoxyMotion.lerp(mIconRadius, mScreenRadius, eased) + (1f - eased) * minSide * 0.08f);
    }

    /** Alpha of the app's content: fully visible from 35 % of the way; the icon shows below that. */
    public float contentAlpha() {
        return LoxyMotion.progress(sizeProgress(), 0.04f, 0.35f);
    }

    /** Alpha of the icon drawn inside the window while it is small. */
    public float iconAlpha() {
        return 1f - contentAlpha();
    }

    /** How much of the home screen behind should recede (scale down, dim) for the current size. */
    public float homeRecede() {
        return sizeProgress();
    }

    public void stop() {
        mCx.stop();
        mCy.stop();
        mW.stop();
        mH.stop();
    }
}
