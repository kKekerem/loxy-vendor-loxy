/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;

/**
 * On/off switch drawn by hand (item 151): 51 x 31 dp capsule, a white knob with a soft contact shadow. Holding it
 * stretches the knob towards the centre (a press you can feel before the flip); while it is held the knob turns
 * into liquid glass. Tap flips it, dragging the knob decides by where it is released. The track colour crosses
 * over on the same spring as the knob, so colour and motion never disagree.
 */
public class LoxySwitchView extends View implements Checkable {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(LoxySwitchView view, boolean checked, boolean fromUser);
    }

    private static final float W_DP = 51f;
    private static final float H_DP = 31f;
    private static final float KNOB_DP = 27f;
    private static final float STRETCH_DP = 7f;

    private final float mDensity;
    private final LoxySpringValue mPos;
    private final LoxySpringValue mPress;
    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKnob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LoxyGlass.GlassDrawable mLens;
    private LoxyGlass.Style mStyle;
    private OnCheckedChangeListener mListener;
    private boolean mChecked;
    private int mOnColor;
    private boolean mDragging;
    private float mDownX;
    private float mDownPos;
    private final int mTouchSlop;

    public LoxySwitchView(Context context) {
        this(context, null);
    }

    public LoxySwitchView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mOnColor = LoxyDesign.accent(context);
        mLens = new LoxyGlass.GlassDrawable(LoxyGlass.style(context, LoxyGlass.CLEAR), mDensity);
        mLens.setCapsule();
        mLens.setShadowEnabled(false);
        mLens.setCallback(this);
        mPos = new LoxySpringValue(0f, new float[] {800f, 0.78f}, (v, vel, settled) -> invalidate());
        mPress = new LoxySpringValue(0f, new float[] {900f, 0.80f}, (v, vel, settled) -> invalidate());
        mKnob.setShadowLayer(3f * mDensity, 0f, 1.5f * mDensity, 0x40000000);
        setClickable(true);
        setFocusable(true);
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener l) {
        mListener = l;
    }

    public void setOnColor(int color) {
        mOnColor = color;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    @Override
    public void setChecked(boolean checked) {
        setChecked(checked, isLaidOut(), false);
    }

    public void setChecked(boolean checked, boolean animate, boolean fromUser) {
        boolean changed = checked != mChecked;
        mChecked = checked;
        if (animate) mPos.animateTo(checked ? 1f : 0f);
        else mPos.snapTo(checked ? 1f : 0f);
        if (changed) {
            if (fromUser) LoxyHaptics.toggle(this);
            if (mListener != null) mListener.onCheckedChanged(this, checked, fromUser);
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
        }
        invalidate();
    }

    @Override
    public boolean isChecked() {
        return mChecked;
    }

    @Override
    public void toggle() {
        setChecked(!mChecked, true, true);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(W_DP * mDensity) + getPaddingLeft() + getPaddingRight(), wSpec),
                resolveSize(Math.round(H_DP * mDensity) + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = W_DP * mDensity;
        float h = H_DP * mDensity;
        float left = (getWidth() - w) / 2f;
        float top = (getHeight() - h) / 2f;
        float p = Math.max(0f, Math.min(1f, mPos.value()));
        float press = Math.max(0f, Math.min(1.1f, mPress.value()));
        int off = mStyle.controlWell();
        mTrack.setColor(blend(off, mOnColor, p));
        if (!isEnabled()) mTrack.setAlpha(Math.round(Color.alpha(mTrack.getColor()) * 0.45f));
        mRect.set(left, top, left + w, top + h);
        c.drawRoundRect(mRect, h / 2f, h / 2f, mTrack);

        float inset = (h - KNOB_DP * mDensity) / 2f;
        float knob = KNOB_DP * mDensity;
        float stretch = STRETCH_DP * mDensity * Math.min(1f, press);
        float travel = w - 2f * inset - knob - stretch;
        float kx = left + inset + travel * mPos.value();
        mRect.set(kx, top + inset, kx + knob + stretch, top + inset + knob);
        float solid = 1f - 0.75f * Math.min(1f, press);
        mKnob.setColor(Color.WHITE);
        mKnob.setAlpha(Math.round(255 * solid * (isEnabled() ? 1f : 0.8f)));
        c.drawRoundRect(mRect, knob / 2f, knob / 2f, mKnob);
        if (press > 0.01f) {
            mLens.setBounds(Math.round(mRect.left), Math.round(mRect.top), Math.round(mRect.right),
                    Math.round(mRect.bottom));
            mLens.setAlpha(Math.round(255 * Math.min(1f, press)));
            mLens.setPressed(Math.min(1f, press));
            mLens.draw(c);
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mLens || super.verifyDrawable(who);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) LoxyHaptics.reject(this);
            return false;
        }
        float w = W_DP * mDensity;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDownPos = mPos.value();
                mDragging = false;
                mPress.animateTo(1f);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - mDownX;
                if (!mDragging && Math.abs(dx) > mTouchSlop) {
                    mDragging = true;
                    ViewParent parent = getParent();
                    if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
                }
                if (mDragging) {
                    float travel = w - KNOB_DP * mDensity;
                    mPos.snapTo(Math.max(0f, Math.min(1f, mDownPos + dx / travel)));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mPress.animateTo(0f);
                if (mDragging) {
                    setChecked(mPos.value() > 0.5f, true, true);
                    mPos.animateTo(mChecked ? 1f : 0f);
                } else {
                    performClick();
                }
                mDragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mPress.animateTo(0f);
                mPos.animateTo(mChecked ? 1f : 0f);
                mDragging = false;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        toggle();
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(mChecked);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPos.stop();
        mPress.stop();
        super.onDetachedFromWindow();
    }

    private static int blend(int a, int b, float t) {
        float u = 1f - t;
        return Color.argb(Math.round(Color.alpha(a) * u + Color.alpha(b) * t),
                Math.round(Color.red(a) * u + Color.red(b) * t),
                Math.round(Color.green(a) * u + Color.green(b) * t),
                Math.round(Color.blue(a) * u + Color.blue(b) * t));
    }
}
