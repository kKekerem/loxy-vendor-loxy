/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Progress indicators drawn by hand (items 151 / 153):
 * <ul>
 *   <li>{@link #LINEAR}: a thin capsule bar; the fill glides to each new value on a spring.</li>
 *   <li>{@link #RING}: a circular track with a round-capped arc (downloads, charging, timers).</li>
 *   <li>{@link #SPINNER}: the classic eight-spoke activity indicator; the bright spoke advances with the frame clock
 *       (no duration animator: one step per 1/12 s of real time), each spoke fading behind it.</li>
 *   <li>{@link #LINEAR_INDETERMINATE}: a light band sweeping along the bar for "working, unknown length".</li>
 * </ul>
 * Indeterminate styles run only while the view is visible and attached; they stop on their own otherwise.
 */
public class LoxyProgressView extends View implements Choreographer.FrameCallback {

    public static final int LINEAR = 0;
    public static final int RING = 1;
    public static final int SPINNER = 2;
    public static final int LINEAR_INDETERMINATE = 3;

    private final float mDensity;
    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LoxySpringValue mValue;
    private LoxyGlass.Style mStyle;
    private int mKind = LINEAR;
    private int mAccent;
    private float mTarget;
    private float mThicknessDp = 4f;
    private long mStartNanos;
    private float mPhase;
    private boolean mRunning;

    public LoxyProgressView(Context context) {
        this(context, null);
    }

    public LoxyProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mAccent = LoxyDesign.accent(context);
        mValue = new LoxySpringValue(0f, LoxyMotion.SMOOTH, (v, vel, s) -> invalidate());
        mTrack.setStrokeCap(Paint.Cap.ROUND);
        mFill.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setKind(int kind) {
        mKind = kind;
        updateRunning();
        requestLayout();
        invalidate();
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    public void setThicknessDp(float dp) {
        mThicknessDp = dp;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    /** 0..1; glides on a spring unless [animate] is false. */
    public void setProgress(float value, boolean animate) {
        mTarget = Math.max(0f, Math.min(1f, value));
        if (animate && isLaidOut()) mValue.animateTo(mTarget);
        else mValue.snapTo(mTarget);
        invalidate();
    }

    public float getProgress() {
        return mTarget;
    }

    private boolean indeterminate() {
        return mKind == SPINNER || mKind == LINEAR_INDETERMINATE;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w;
        int h;
        switch (mKind) {
            case RING:
            case SPINNER:
                w = h = Math.round(28 * mDensity);
                break;
            default:
                w = Math.round(200 * mDensity);
                h = Math.round(Math.max(4f, mThicknessDp) * mDensity);
                break;
        }
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float t = mThicknessDp * mDensity;
        switch (mKind) {
            case LINEAR: {
                mTrack.setColor(mStyle.controlWell());
                mRect.set(0f, h / 2f - t / 2f, w, h / 2f + t / 2f);
                LoxySquircle.draw(c, mRect, t / 2f, mTrack);
                float v = Math.max(0f, Math.min(1f, mValue.value()));
                if (v > 0.001f) {
                    mFill.setColor(mAccent);
                    mRect.set(0f, h / 2f - t / 2f, Math.max(t, w * v), h / 2f + t / 2f);
                    LoxySquircle.draw(c, mRect, t / 2f, mFill);
                }
                break;
            }
            case LINEAR_INDETERMINATE: {
                mTrack.setColor(mStyle.controlWell());
                mRect.set(0f, h / 2f - t / 2f, w, h / 2f + t / 2f);
                LoxySquircle.draw(c, mRect, t / 2f, mTrack);
                float band = w * 0.32f;
                float x = ((mPhase * 0.75f) % 1.4f - 0.2f) * w;
                c.save();
                c.clipRect(mRect);
                mFill.setColor(mAccent);
                mRect.set(x, h / 2f - t / 2f, x + band, h / 2f + t / 2f);
                LoxySquircle.draw(c, mRect, t / 2f, mFill);
                c.restore();
                break;
            }
            case RING: {
                float stroke = Math.max(2.5f * mDensity, t);
                float r = Math.min(w, h) / 2f - stroke / 2f;
                mTrack.setStyle(Paint.Style.STROKE);
                mTrack.setStrokeWidth(stroke);
                mTrack.setColor(mStyle.controlWell());
                c.drawCircle(w / 2f, h / 2f, r, mTrack);
                mFill.setStyle(Paint.Style.STROKE);
                mFill.setStrokeWidth(stroke);
                mFill.setColor(mAccent);
                mRect.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
                float v = Math.max(0f, Math.min(1f, mValue.value()));
                if (v > 0.001f) c.drawArc(mRect, -90f, 360f * v, false, mFill);
                mTrack.setStyle(Paint.Style.FILL);
                mFill.setStyle(Paint.Style.FILL);
                break;
            }
            case SPINNER: {
                float r = Math.min(w, h) / 2f;
                float inner = r * 0.42f;
                float outer = r * 0.92f;
                float stroke = Math.max(2f * mDensity, r * 0.17f);
                mFill.setStyle(Paint.Style.STROKE);
                mFill.setStrokeWidth(stroke);
                int head = (int) Math.floor(mPhase * 12f) % 8;
                int base = mStyle.labelPrimary();
                for (int i = 0; i < 8; i++) {
                    int age = (head - i + 8) % 8;
                    float a = 1f - age / 8f * 0.85f;
                    mFill.setColor((base & 0x00FFFFFF) | (Math.round(((base >>> 24) * a)) << 24));
                    double ang = Math.PI * 2 * i / 8 - Math.PI / 2;
                    float cx = (float) Math.cos(ang);
                    float sy = (float) Math.sin(ang);
                    c.drawLine(w / 2f + cx * inner, h / 2f + sy * inner, w / 2f + cx * outer, h / 2f + sy * outer,
                            mFill);
                }
                mFill.setStyle(Paint.Style.FILL);
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ frame clock (indeterminate styles)

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!mRunning) return;
        if (mStartNanos == 0L) mStartNanos = frameTimeNanos;
        mPhase = (frameTimeNanos - mStartNanos) / 1e9f;
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void updateRunning() {
        boolean want = indeterminate() && isAttachedToWindow() && isShown();
        if (want && !mRunning) {
            mRunning = true;
            mStartNanos = 0L;
            Choreographer.getInstance().postFrameCallback(this);
        } else if (!want && mRunning) {
            mRunning = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateRunning();
    }

    @Override
    protected void onDetachedFromWindow() {
        mRunning = false;
        Choreographer.getInstance().removeFrameCallback(this);
        mValue.stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateRunning();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.ProgressBar");
        if (!indeterminate()) {
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                    AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, mTarget * 100f));
        }
    }
}
