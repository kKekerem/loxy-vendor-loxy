/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Stepper (– | +) drawn by hand (items 151 / 153). A capsule well split in two halves by a hairline; each half
 * presses separately with a tint and a slight sink. Holding a half repeats: first after the long-press delay, then
 * faster and faster (every 400 ms, 200 ms, 100 ms, 50 ms), the way a held stepper accelerates. A half is dimmed and
 * refuses (with a reject tick) at its limit. Values are integers in [min, max] with a step.
 */
public class LoxyStepperView extends View {

    public interface OnValueListener {
        void onValue(LoxyStepperView stepper, int value, boolean fromUser);
    }

    private final float mDensity;
    private final Paint mWell = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPress = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LoxySpringValue mMinusPress;
    private final LoxySpringValue mPlusPress;
    private LoxyGlass.Style mStyle;
    private OnValueListener mListener;
    private int mMin;
    private int mMax = 100;
    private int mStep = 1;
    private int mValue;
    private int mHeld; // -1 minus, 1 plus, 0 none
    private int mRepeats;
    private final Runnable mRepeat = new Runnable() {
        @Override
        public void run() {
            if (mHeld == 0) return;
            stepBy(mHeld);
            mRepeats++;
            long delay = mRepeats < 3 ? 400 : mRepeats < 8 ? 200 : mRepeats < 20 ? 100 : 50;
            postDelayed(this, delay);
        }
    };

    public LoxyStepperView(Context context) {
        this(context, null);
    }

    public LoxyStepperView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mMinusPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> invalidate());
        mPlusPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> invalidate());
        mGlyph.setStyle(Paint.Style.STROKE);
        mGlyph.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        setFocusable(true);
    }

    public void setRange(int min, int max, int step) {
        mMin = min;
        mMax = Math.max(min, max);
        mStep = Math.max(1, step);
        setValue(mValue);
    }

    public void setValue(int value) {
        mValue = Math.max(mMin, Math.min(mMax, value));
        invalidate();
    }

    public int getValue() {
        return mValue;
    }

    public void setOnValueListener(OnValueListener l) {
        mListener = l;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(94 * mDensity), wSpec),
                resolveSize(Math.round(32 * mDensity), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        mWell.setColor(mStyle.controlWell());
        mRect.set(0f, 0f, w, h);
        LoxySquircle.draw(c, mRect, h / 2f, mWell);
        float mp = Math.max(0f, Math.min(1f, mMinusPress.value()));
        float pp = Math.max(0f, Math.min(1f, mPlusPress.value()));
        int pressColor = mStyle.dark ? 0x26FFFFFF : 0x1F000000;
        if (mp > 0.01f) {
            c.save();
            c.clipRect(0f, 0f, w / 2f, h);
            mPress.setColor(pressColor);
            mPress.setAlpha(Math.round(mPress.getAlpha() * mp));
            LoxySquircle.draw(c, mRect, h / 2f, mPress);
            c.restore();
        }
        if (pp > 0.01f) {
            c.save();
            c.clipRect(w / 2f, 0f, w, h);
            mPress.setColor(pressColor);
            mPress.setAlpha(Math.round(mPress.getAlpha() * pp));
            LoxySquircle.draw(c, mRect, h / 2f, mPress);
            c.restore();
        }
        mWell.setColor(mStyle.separator());
        c.drawRect(w / 2f - 0.5f * mDensity, h * 0.25f, w / 2f + 0.5f * mDensity, h * 0.75f, mWell);
        float s = 7f * mDensity;
        mGlyph.setStrokeWidth(2f * mDensity);
        int on = mStyle.labelPrimary();
        int off = mStyle.labelTertiary();
        float cy = h / 2f;
        float cxm = w / 4f;
        float cxp = w * 3f / 4f;
        mGlyph.setColor(mValue > mMin && isEnabled() ? on : off);
        c.drawLine(cxm - s + mp * mDensity, cy, cxm + s - mp * mDensity, cy, mGlyph);
        mGlyph.setColor(mValue < mMax && isEnabled() ? on : off);
        c.drawLine(cxp - s + pp * mDensity, cy, cxp + s - pp * mDensity, cy, mGlyph);
        c.drawLine(cxp, cy - s + pp * mDensity, cxp, cy + s - pp * mDensity, mGlyph);
    }

    private void stepBy(int dir) {
        int next = Math.max(mMin, Math.min(mMax, mValue + dir * mStep));
        if (next == mValue) {
            LoxyHaptics.reject(this);
            mHeld = 0;
            return;
        }
        mValue = next;
        LoxyHaptics.tick(this);
        if (mListener != null) mListener.onValue(this, mValue, true);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        int side = e.getX() < getWidth() / 2f ? -1 : 1;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mHeld = side;
                mRepeats = 0;
                (side < 0 ? mMinusPress : mPlusPress).animateTo(1f);
                stepBy(side);
                postDelayed(mRepeat, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getY() < -24 * mDensity || e.getY() > getHeight() + 24 * mDensity) release();
                return true;
            case MotionEvent.ACTION_UP:
                release();
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                release();
                return true;
            default:
                return true;
        }
    }

    private void release() {
        mHeld = 0;
        removeCallbacks(mRepeat);
        mMinusPress.setSpring(LoxyMotion.PRESS_UP);
        mPlusPress.setSpring(LoxyMotion.PRESS_UP);
        mMinusPress.animateTo(0f);
        mPlusPress.animateTo(0f);
        mMinusPress.setSpring(LoxyMotion.PRESS_DOWN);
        mPlusPress.setSpring(LoxyMotion.PRESS_DOWN);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.NumberPicker");
        info.setStateDescription(String.valueOf(mValue));
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, mMin, mMax, mValue));
        if (mValue < mMax) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (mValue > mMin) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            stepBy(1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            stepBy(-1);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mRepeat);
        mMinusPress.stop();
        mPlusPress.stop();
        super.onDetachedFromWindow();
    }
}
