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
 * On/off switch drawn by hand (items 151 / 161.3) with the reference proportions: a 63 x 28 dp flat track (system
 * green when on, a flat grey when off) and a horizontal white pill knob of 39 x 24 dp with a soft contact shadow.
 * Holding it widens the knob and turns it into clear liquid glass (the only moment the switch shows glass); tap
 * flips it, dragging decides by where it is released. Track colour and knob move on the same spring.
 */
public class LoxySwitchView extends View implements Checkable {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(LoxySwitchView view, boolean checked, boolean fromUser);
    }

    private static final float W_DP = 63f;
    private static final float H_DP = 28f;
    private static final float KNOB_DP = 24f;
    private static final float KNOB_W_DP = 39f;
    private static final float STRETCH_DP = 8f;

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
        mOnColor = LoxyColors.pick(LoxyColors.GREEN, LoxyGlass.isDark(context));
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
        int off = mStyle.dark ? 0xFF39393D : 0xFFE9E9EB;
        mTrack.setColor(blend(off, mOnColor, p));
        if (!isEnabled()) mTrack.setAlpha(Math.round(Color.alpha(mTrack.getColor()) * 0.45f));
        mRect.set(left, top, left + w, top + h);
        LoxySquircle.draw(c, mRect, h / 2f, mTrack);

        float inset = (h - KNOB_DP * mDensity) / 2f;
        float knob = KNOB_DP * mDensity;
        float knobW = KNOB_W_DP * mDensity;
        float stretch = STRETCH_DP * mDensity * Math.min(1f, press);
        float travel = w - 2f * inset - knobW - stretch;
        float kx = left + inset + travel * mPos.value();
        // held: the pill grows a little taller than the track (the glass lifts off it)
        float lift = 3f * mDensity * Math.min(1f, press);
        mRect.set(kx - lift / 2f, top + inset - lift, kx + knobW + stretch + lift / 2f, top + inset + knob + lift);
        float solid = 1f - 0.85f * Math.min(1f, press);
        mKnob.setColor(Color.WHITE);
        mKnob.setAlpha(Math.round(255 * solid * (isEnabled() ? 1f : 0.8f)));
        float kr = mRect.height() / 2f;
        LoxySquircle.draw(c, mRect, kr, mKnob);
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
                    float travel = w - KNOB_W_DP * mDensity;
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
