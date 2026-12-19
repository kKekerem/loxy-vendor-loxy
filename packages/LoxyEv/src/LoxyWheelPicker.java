/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Wheel picker drawn by hand (items 151 / 153; alarm and timer times, dates, the Home Screen grid picker): items on
 * the rim of a cylinder seen from the front.
 *
 * <ul>
 *   <li>Each row is drawn rotated about the cylinder axis with a perspective camera: rows bend away, shrink and fade
 *       towards the top and bottom edges; the centre row sits under a glass selection band.</li>
 *   <li>Dragging moves the cylinder 1:1; a fling decelerates like a scroll view (exponential friction per frame,
 *       advanced with the frame clock) and is caught by the nearest row on a critically damped spring before it
 *       stops, so it always lands exactly on a value.</li>
 *   <li>Every row passing the band gives a light tick; tapping a row above or below scrolls to it.</li>
 *   <li>Optional cyclic mode (minutes 00..59 wrap around).</li>
 *   <li>Accessibility: value text and scroll forward / backward.</li>
 * </ul>
 */
public class LoxyWheelPicker extends View implements Choreographer.FrameCallback {

    public interface OnValueListener {
        void onValue(LoxyWheelPicker picker, int index, boolean fromUser);
    }

    private static final int VISIBLE_HALF = 3; // rows shown above and below the centre
    private static final float FRICTION_PER_MS = 0.9965f;

    private final float mDensity;
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Camera mCamera = new Camera();
    private final Matrix mMatrix = new Matrix();
    private final RectF mRect = new RectF();
    private final LoxyGlass.GlassDrawable mBand;
    private final LoxyMotion.Tracker mTracker = new LoxyMotion.Tracker();
    private final LoxySpringValue mSnap;
    private final int mTouchSlop;
    private final float mMaxVelocity;
    private LoxyGlass.Style mStyle;
    private CharSequence[] mItems = new CharSequence[0];
    private boolean mCyclic;
    private float mOffset;      // in rows; 0 = item 0 centred
    private float mVelocity;    // rows per second while flinging
    private boolean mFlinging;
    private long mLastFrame;
    private boolean mDragging;
    private float mDownY;
    private float mDownOffset;
    private int mLastTick = Integer.MIN_VALUE;
    private OnValueListener mListener;
    private float mRowH;

    public LoxyWheelPicker(Context context) {
        this(context, null);
    }

    public LoxyWheelPicker(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        mTouchSlop = vc.getScaledTouchSlop();
        mMaxVelocity = vc.getScaledMaximumFlingVelocity();
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mBand = new LoxyGlass.GlassDrawable(LoxyGlass.style(LoxyGlass.CLEAR, mStyle.dark, 50, false, 0), mDensity);
        mBand.setRounded(10f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
        mBand.setShadowEnabled(false);
        mBand.setCallback(this);
        mSnap = new LoxySpringValue(0f, LoxyMotion.spring(0.30f, 1.0f), (v, vel, settled) -> {
            mOffset = v;
            tickIfCrossed(true);
            invalidate();
            if (settled) report(true);
        });
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
        mText.setTextSize(22f * mDensity * getResources().getConfiguration().fontScale);
        mRowH = 34f * mDensity;
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API

    public void setItems(CharSequence[] items, boolean cyclic) {
        mItems = items == null ? new CharSequence[0] : items;
        mCyclic = cyclic && mItems.length > 2 * VISIBLE_HALF;
        setSelected(0, false);
    }

    public void setOnValueListener(OnValueListener l) {
        mListener = l;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    public int getSelected() {
        if (mItems.length == 0) return 0;
        int i = Math.round(mOffset);
        return mCyclic ? Math.floorMod(i, mItems.length) : Math.max(0, Math.min(mItems.length - 1, i));
    }

    public void setSelected(int index, boolean animate) {
        if (mItems.length == 0) return;
        int i = Math.max(0, Math.min(mItems.length - 1, index));
        stopFling();
        if (animate) {
            float target = mCyclic ? nearestCyclic(i) : i;
            mSnap.snapTo(mOffset);
            mSnap.animateTo(target);
        } else {
            mSnap.stop();
            mOffset = i;
            mLastTick = i;
            invalidate();
        }
    }

    private float nearestCyclic(int index) {
        int n = mItems.length;
        float base = (float) Math.floor(mOffset / n) * n + index;
        float best = base;
        for (int k = -1; k <= 1; k++) {
            float cand = base + k * n;
            if (Math.abs(cand - mOffset) < Math.abs(best - mOffset)) best = cand;
        }
        return best;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(mRowH * (2 * VISIBLE_HALF + 1) * 0.86f);
        setMeasuredDimension(resolveSize(Math.round(120 * mDensity), wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        mBand.setBounds(Math.round(6f * mDensity), Math.round(cy - mRowH / 2f), Math.round(w - 6f * mDensity),
                Math.round(cy + mRowH / 2f));
        mBand.draw(c);
        if (mItems.length == 0) return;
        float radius = mRowH * (2 * VISIBLE_HALF + 1) / (float) Math.PI;
        int first = (int) Math.floor(mOffset) - VISIBLE_HALF - 1;
        int last = (int) Math.ceil(mOffset) + VISIBLE_HALF + 1;
        Paint.FontMetrics fm = mText.getFontMetrics();
        float baselineShift = -(fm.ascent + fm.descent) / 2f;
        for (int i = first; i <= last; i++) {
            int idx = mCyclic ? Math.floorMod(i, mItems.length) : i;
            if (idx < 0 || idx >= mItems.length) continue;
            float rel = i - mOffset; // rows from the centre
            float angle = rel * (float) (Math.PI / (2 * VISIBLE_HALF + 1)); // radians on the cylinder
            if (Math.abs(angle) >= Math.PI / 2 * 0.98f) continue;
            float y = cy + (float) Math.sin(angle) * radius;
            float depth = (float) Math.cos(angle);
            mCamera.save();
            mCamera.rotateX((float) Math.toDegrees(-angle));
            mCamera.getMatrix(mMatrix);
            mCamera.restore();
            mMatrix.preTranslate(-w / 2f, -y);
            mMatrix.postTranslate(w / 2f, y);
            float near = Math.max(0f, 1f - Math.abs(rel));
            int base = near > 0.5f ? mStyle.labelPrimary() : mStyle.labelSecondary();
            int alpha = Math.round((base >>> 24) * (0.25f + 0.75f * depth * depth));
            mText.setColor((base & 0x00FFFFFF) | (alpha << 24));
            c.save();
            c.concat(mMatrix);
            CharSequence t = mItems[idx];
            c.drawText(t, 0, t.length(), w / 2f, y + baselineShift, mText);
            c.restore();
        }
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mBand || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ touch and fling

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mItems.length == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                stopFling();
                mSnap.stop();
                mTracker.down(e);
                mDownY = e.getY();
                mDownOffset = mOffset;
                mDragging = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                mTracker.move(e);
                float dy = e.getY() - mDownY;
                if (!mDragging && Math.abs(dy) > mTouchSlop) {
                    mDragging = true;
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                if (mDragging) {
                    float o = mDownOffset - dy / mRowH;
                    mOffset = mCyclic ? o : LoxyMotion.rubberClamp(o, 0f, mItems.length - 1, 2f);
                    tickIfCrossed(true);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                mTracker.move(e);
                float vy = mTracker.velocity(mMaxVelocity)[1];
                mTracker.recycle();
                if (mDragging) {
                    startFling(-vy / mRowH);
                } else {
                    // tap: scroll the tapped row into the band
                    float rows = (e.getY() - getHeight() / 2f) / mRowH;
                    int target = Math.round(mOffset + rows);
                    snapTo(target);
                    performClick();
                }
                mDragging = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mTracker.recycle();
                snapTo(Math.round(mOffset));
                mDragging = false;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void startFling(float rowsPerSecond) {
        mVelocity = rowsPerSecond;
        if (Math.abs(mVelocity) < 0.8f) {
            snapTo(Math.round(mOffset));
            return;
        }
        mFlinging = true;
        mLastFrame = 0L;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void stopFling() {
        mFlinging = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!mFlinging) return;
        if (mLastFrame == 0L) {
            mLastFrame = frameTimeNanos;
            Choreographer.getInstance().postFrameCallback(this);
            return;
        }
        float dtMs = Math.min(40f, (frameTimeNanos - mLastFrame) / 1e6f);
        mLastFrame = frameTimeNanos;
        mOffset += mVelocity * dtMs / 1000f;
        mVelocity *= (float) Math.pow(FRICTION_PER_MS, dtMs);
        boolean outOfRange = !mCyclic && (mOffset < 0f || mOffset > mItems.length - 1);
        tickIfCrossed(true);
        invalidate();
        // hand over to the spring once slow (or out of range): it lands on a row without a visible stop-then-move
        if (Math.abs(mVelocity) < 3f || outOfRange) {
            mFlinging = false;
            float target = Math.round(mOffset + mVelocity * 0.08f);
            if (!mCyclic) target = Math.max(0, Math.min(mItems.length - 1, target));
            mSnap.snapTo(mOffset);
            mSnap.kick(mVelocity);
            mSnap.animateTo(target);
            return;
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void snapTo(int index) {
        float target = mCyclic ? index : Math.max(0, Math.min(mItems.length - 1, index));
        mSnap.snapTo(mOffset);
        mSnap.animateTo(target);
    }

    private void tickIfCrossed(boolean fromUser) {
        int r = Math.round(mOffset);
        if (r != mLastTick) {
            mLastTick = r;
            if (fromUser) LoxyHaptics.tick(this);
        }
    }

    private void report(boolean fromUser) {
        if (mListener != null) mListener.onValue(this, getSelected(), fromUser);
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.NumberPicker");
        if (mItems.length > 0) info.setStateDescription(mItems[getSelected()]);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            snapTo(Math.round(mOffset) + 1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            snapTo(Math.round(mOffset) - 1);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFling();
        mSnap.stop();
        mTracker.recycle();
        super.onDetachedFromWindow();
    }
}
