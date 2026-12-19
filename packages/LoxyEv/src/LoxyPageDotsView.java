/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Page indicator drawn by hand (items 151 / 153; Home Screen pages, Control Center pages, onboarding).
 *
 * <ul>
 *   <li>Dots with the current page bright; the position follows the pager continuously ({@link #setPosition} with a
 *       fractional page while swiping), so the bright dot slides instead of jumping.</li>
 *   <li>More than {@link #MAX_FULL} pages: the dots near the edges of the visible window shrink, like the reference
 *       system does for long page lists.</li>
 *   <li>Scrub: press and slide along the dots to move between pages, with a tick per page; a translucent capsule
 *       appears behind the dots while scrubbing.</li>
 *   <li>Tap left or right of the current dot steps one page.</li>
 * </ul>
 */
public class LoxyPageDotsView extends View {

    public interface OnPageListener {
        void onPage(LoxyPageDotsView view, int page);
    }

    public static final int MAX_FULL = 7;

    private final float mDensity;
    private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCapsule = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mScrub;
    private int mCount;
    private float mPosition;
    private int mLastPage;
    private boolean mScrubbing;
    private boolean mOnDark = true;
    private OnPageListener mListener;

    public LoxyPageDotsView(Context context) {
        this(context, null);
    }

    public LoxyPageDotsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mScrub = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, s) -> invalidate());
        setClickable(true);
    }

    public void setCount(int count) {
        mCount = Math.max(0, count);
        requestLayout();
        invalidate();
    }

    /** Fractional page position (e.g. 1.4 while swiping from page 1 to 2). */
    public void setPosition(float position) {
        mPosition = Math.max(0f, Math.min(Math.max(0, mCount - 1), position));
        invalidate();
    }

    /** Dots over a dark backdrop (white) or a light one (black). */
    public void setOnDark(boolean onDark) {
        mOnDark = onDark;
        invalidate();
    }

    public void setOnPageListener(OnPageListener l) {
        mListener = l;
    }

    private float spacing() {
        return 16f * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int visible = Math.min(mCount, MAX_FULL + 2);
        int w = Math.round(visible * spacing() + 16f * mDensity);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(Math.round(28 * mDensity), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mCount <= 1) return;
        float h = getHeight();
        float cy = h / 2f;
        float s = spacing();
        int visible = Math.min(mCount, MAX_FULL);
        // window of visible dots, scrolled so the current page stays inside
        float first = Math.max(0f, Math.min(mCount - visible, mPosition - (visible - 1) / 2f));
        float total = visible * s;
        float x0 = (getWidth() - total) / 2f + s / 2f;
        float scrub = Math.max(0f, Math.min(1f, mScrub.value()));
        if (scrub > 0.01f) {
            mCapsule.setColor(mOnDark ? 0x33FFFFFF : 0x1F000000);
            mCapsule.setAlpha(Math.round(mCapsule.getAlpha() * scrub));
            float pad = 8f * mDensity;
            LoxySquircle.draw(c, x0 - s / 2f - pad / 2f, cy - h * 0.42f, x0 + total - s / 2f + pad / 2f, cy + h * 0.42f, h * 0.42f, mCapsule);
        }
        int on = mOnDark ? 0xFFFFFFFF : 0xFF000000;
        int off = mOnDark ? 0x59FFFFFF : 0x40000000;
        int lo = (int) Math.floor(first);
        int hi = Math.min(mCount - 1, (int) Math.ceil(first + visible - 1));
        for (int i = lo; i <= hi; i++) {
            float rel = i - first;
            float x = x0 + rel * s;
            float edge = 1f;
            if (mCount > MAX_FULL) {
                float fromStart = rel;
                float fromEnd = (visible - 1) - rel;
                float d = Math.min(fromStart, fromEnd);
                if (d < 1.2f) edge = 0.55f + 0.45f * Math.max(0f, d / 1.2f);
            }
            float near = Math.max(0f, 1f - Math.abs(mPosition - i));
            float r = 3.6f * mDensity * edge * (1f + 0.12f * scrub);
            mDot.setColor(blend(off, on, near));
            c.drawCircle(x, cy, r, mDot);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mCount <= 1) return false;
        float s = spacing();
        int visible = Math.min(mCount, MAX_FULL);
        float first = Math.max(0f, Math.min(mCount - visible, mPosition - (visible - 1) / 2f));
        float x0 = (getWidth() - visible * s) / 2f + s / 2f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mLastPage = Math.round(mPosition);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mScrubbing && Math.abs(e.getX() - (x0 + (mPosition - first) * s)) > s) {
                    mScrubbing = true;
                    mScrub.animateTo(1f);
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                if (mScrubbing) {
                    int page = Math.round(Math.max(0f, Math.min(mCount - 1, first + (e.getX() - x0) / s)));
                    if (page != mLastPage) {
                        mLastPage = page;
                        LoxyHaptics.tick(this);
                        if (mListener != null) mListener.onPage(this, page);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!mScrubbing) {
                    float cur = x0 + (mPosition - first) * s;
                    int page = Math.round(mPosition) + (e.getX() < cur ? -1 : 1);
                    page = Math.max(0, Math.min(mCount - 1, page));
                    if (page != Math.round(mPosition)) {
                        LoxyHaptics.tick(this);
                        if (mListener != null) mListener.onPage(this, page);
                    }
                    performClick();
                }
                mScrubbing = false;
                mScrub.animateTo(0f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                mScrubbing = false;
                mScrub.animateTo(0f);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setStateDescription((Math.round(mPosition) + 1) + " / " + mCount);
    }

    @Override
    protected void onDetachedFromWindow() {
        mScrub.stop();
        super.onDetachedFromWindow();
    }

    private static int blend(int a, int b, float t) {
        float u = 1f - t;
        int aa = Math.round((a >>> 24) * u + (b >>> 24) * t);
        int r = Math.round(((a >> 16) & 0xFF) * u + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * u + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * u + (b & 0xFF) * t);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }
}
