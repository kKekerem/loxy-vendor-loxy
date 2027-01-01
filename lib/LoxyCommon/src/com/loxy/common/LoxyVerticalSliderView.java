/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * The tall Control Center slider (brightness, volume) drawn by hand (items 141 and 151). A rounded glass column
 * whose lower part fills with a bright plate as the value rises; the glyph at the bottom switches from the label
 * colour to a dark ink once the plate covers it. Dragging is relative (the value moves with the finger, it does
 * not jump to the touch point). Pulling past either end stretches the whole column a few percent like rubber and
 * springs back on release; both ends give a firm tick.
 */
public class LoxyVerticalSliderView extends View {

    /** 215e-6l: the Control Center pieces are the system glass of the "denetim_merkezi" place when it is on. */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LoxyGlass.systemGlass(this, mGlass, "denetim_merkezi");
    }


    public interface OnChangeListener {
        void onValueChange(LoxyVerticalSliderView view, float value, boolean fromUser);

        default void onStartTracking(LoxyVerticalSliderView view) { }

        default void onStopTracking(LoxyVerticalSliderView view) { }
    }

    private static final float MAX_STRETCH = 0.06f;

    private final float mDensity;
    private final LoxySpringValue mFillSpring;
    private final LoxySpringValue mStretch;
    private final LoxySpringValue mPress;
    private final Paint mPlate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mClip = new Path();
    private final LoxyGlass.GlassDrawable mGlass;
    private LoxyGlass.Style mStyle;
    private Drawable mIcon;
    private Drawable mIconHigh;
    private OnChangeListener mListener;
    private float mValue;
    private boolean mDragging;
    private float mDownY;
    private float mDownValue;
    private float mRadius;
    private int mPlateColor = Color.WHITE;

    public LoxyVerticalSliderView(Context context) {
        this(context, null);
    }

    public LoxyVerticalSliderView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCallback(this);
        mRadius = 28f * mDensity;
        mGlass.setRounded(mRadius, LoxySquircle.N_TILE, LoxySquircle.CORNER_ALL);
        mFillSpring = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, s) -> invalidate());
        mStretch = new LoxySpringValue(0f, new float[] {600f, 0.62f}, (v, vel, s) -> applyStretch(v));
        mPress = new LoxySpringValue(0f, LoxySprings.PRESS, (v, vel, s) -> invalidate());
        setClickable(true);
        setFocusable(true);
    }

    public void setOnChangeListener(OnChangeListener l) {
        mListener = l;
    }

    /** Glyph at the bottom; [high] (optional) is shown above 66 % (e.g. a louder speaker). */
    public void setIcons(Drawable icon, Drawable high) {
        mIcon = icon;
        mIconHigh = high;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        invalidate();
    }

    public void setCornerRadius(float px) {
        mRadius = px;
        mGlass.setRounded(px, LoxySquircle.N_TILE, LoxySquircle.CORNER_ALL);
        invalidate();
    }

    public void setPlateColor(int color) {
        mPlateColor = color;
        invalidate();
    }

    public void setValue(float v, boolean animate) {
        mValue = clamp(v);
        if (animate && isLaidOut()) mFillSpring.animateTo(mValue);
        else mFillSpring.snapTo(mValue);
        invalidate();
    }

    public float getValue() {
        return mValue;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(72 * mDensity), wSpec),
                resolveSize(Math.round(160 * mDensity), hSpec));
    }

    private void applyStretch(float s) {
        // Rubber: the column grows towards the pull, anchored at the opposite end.
        float k = Math.abs(s);
        setPivotX(getWidth() / 2f);
        setPivotY(s > 0 ? getHeight() : 0f);
        setScaleY(1f + k);
        setScaleX(1f - k * 0.35f);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        mGlass.setBounds(0, 0, Math.round(w), Math.round(h));
        mGlass.setPressed(press * 0.6f);
        mGlass.draw(c);

        float f = clamp(mFillSpring.value());
        float top = h - h * f;
        mClip.reset();
        mRect.set(0f, 0f, w, h);
        LoxySquircle.addClipRect(mClip, mRect, mRadius, LoxySquircle.CORNER_ALL);
        c.save();
        c.clipPath(mClip);
        mPlate.setColor(mPlateColor);
        mPlate.setAlpha(Math.round(Color.alpha(mPlateColor) * (mStyle.dark ? 0.92f : 0.96f)));
        c.drawRect(0f, top, w, h, mPlate);
        c.restore();
        if (!mGlass.isSystem() && f > 0f) {
            // the line lies on two colours: the filled part's and, above it, the body's (drawn with the body)
            c.save();
            c.clipRect(0f, top, w, h);
            mGlass.line(c, mPlateColor | 0xFF000000);
            c.restore();
        }

        Drawable icon = mIconHigh != null && f > 0.66f ? mIconHigh : mIcon;
        if (icon != null) {
            float s = 26f * mDensity;
            float cy = h - w / 2f;
            icon.setBounds(Math.round(w / 2f - s / 2f), Math.round(cy - s / 2f), Math.round(w / 2f + s / 2f),
                    Math.round(cy + s / 2f));
            boolean covered = top < cy;
            icon.setTint(covered ? 0xE6000000 : mStyle.labelPrimary());
            icon.draw(c);
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mGlass || super.verifyDrawable(who);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float h = Math.max(1f, getHeight());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mDownValue = mValue;
                mDragging = true;
                mPress.animateTo(1f);
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
                if (mListener != null) mListener.onStartTracking(this);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mDragging) return true;
                float raw = mDownValue + (mDownY - e.getRawY()) / h;
                float v = clamp(raw);
                float over = raw - v; // past an end
                float stretch = Math.signum(over) * MAX_STRETCH * (1f - 1f / (1f + Math.abs(over) * 3f));
                mStretch.snapTo(stretch);
                applyStretch(stretch);
                if (v != mValue) {
                    if ((v == 0f || v == 1f)) LoxyHaptics.edge(this);
                    mValue = v;
                    mFillSpring.snapTo(v);
                    if (mListener != null) mListener.onValueChange(this, v, true);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                mPress.animateTo(0f);
                mStretch.animateTo(0f);
                if (mListener != null) mListener.onStopTracking(this);
                if (e.getActionMasked() == MotionEvent.ACTION_UP
                        && Math.abs(e.getRawY() - mDownY) < 4 * mDensity) {
                    performClick();
                }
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
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, mValue * 100f));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            setValue(mValue + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.1f : -0.1f), true);
            if (mListener != null) mListener.onValueChange(this, mValue, true);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mFillSpring.stop();
        mStretch.stop();
        mPress.stop();
        super.onDetachedFromWindow();
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
