/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;

/**
 * A level inside the island: a capsule that is filled, without a thumb, as the sliders of Control Center and the player
 * of the Dynamic Island. With a symbol it is the thick kind (brightness, volume), without one the thin line of the
 * player. It takes the finger anywhere and follows it from where the level is, and grows a little while it is held.
 * Public: the capsule layouts inflate it.
 */
public final class IslandSlider extends View {
    interface Listener {
        void onHold(boolean held);

        void onMove(float value);
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();
    private final RectF mBox = new RectF();
    private final LoxySpringValue mShown;
    private final LoxySpringValue mHeld;
    private final int mWell;
    private final int mFill;
    private Drawable mSymbol;
    private int mSymbolRes;
    private Listener mListener;
    private float mFrom;
    private float mTo = 1f;
    private float mValue;
    private float mStep;
    private boolean mTracking;
    private float mDownX;
    private float mDownPart;

    public IslandSlider(Context context) {
        this(context, null);
    }

    public IslandSlider(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mWell = context.getColor(R.color.island_control);
        mFill = context.getColor(R.color.island_on_surface);
        mShown = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> invalidate());
        mHeld = new LoxySpringValue(0f, LoxySprings.PRESS, (v, vel, settled) -> invalidate());
        setFocusable(true);
        if (attrs != null) {
            final TypedArray a = context.obtainStyledAttributes(attrs, new int[] {android.R.attr.icon});
            final int icon = a.getResourceId(0, 0);
            a.recycle();
            if (icon != 0) setSymbol(icon);
        }
    }

    void setListener(Listener l) {
        mListener = l;
    }

    void setSymbol(int res) {
        if (res == mSymbolRes) return;
        final boolean first = mSymbol == null;
        mSymbolRes = res;
        mSymbol = IslandSigns.of(getContext(), res).mutate();
        if (first) requestLayout();
        invalidate();
    }

    /** {@code step} 0: any value. */
    void setRange(float from, float to, float step) {
        if (from == mFrom && to == mTo && step == mStep) return;
        final boolean seen = to == mTo && from == mFrom;
        mFrom = from;
        mTo = Math.max(from + 1e-6f, to);
        mStep = step;
        mValue = Math.max(mFrom, Math.min(mTo, mValue));
        if (!seen) mShown.snapTo(part(mValue));
        invalidate();
    }

    /** What the system says; not taken over while the finger is on it. */
    void setValue(float value) {
        if (mTracking) return;
        final float v = Math.max(mFrom, Math.min(mTo, value));
        if (v == mValue && Math.abs(mShown.value() - part(v)) < 0.002f) return;
        mValue = v;
        if (isLaidOut() && isShown()) mShown.animateTo(part(v));
        else mShown.snapTo(part(v));
    }

    float getValue() {
        return mValue;
    }

    float getTo() {
        return mTo;
    }

    boolean isHeld() {
        return mTracking;
    }

    private float part(float value) {
        return (value - mFrom) / (mTo - mFrom);
    }

    private boolean thick() {
        return mSymbol != null;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int h = Math.round((thick() ? 50 : 28) * mDensity);
        setMeasuredDimension(resolveSize(Math.round(200 * mDensity), widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        final float w = getWidth();
        final float held = Math.max(0f, mHeld.value());
        final float height = Math.min(getHeight(), (thick() ? 44f + 6f * held : 7f + 6f * held) * mDensity);
        // the player's line reaches the edges only while it is held, as on the iPhone
        final float inset = thick() ? 3f * mDensity * (1f - Math.min(1f, held)) : 2f * mDensity * (1f - Math.min(1f, held));
        final float top = (getHeight() - height) / 2f;
        final float full = w - 2f * inset;
        final float fill = full * Math.max(0f, Math.min(1f, mShown.value()));
        final boolean rtl = isLayoutRtl();
        final float from = rtl ? w - inset - fill : inset;
        mPaint.setColor(mWell);
        mBox.set(inset, top, w - inset, top + height);
        c.drawRoundRect(mBox, height / 2f, height / 2f, mPaint); // parca: Stüdyo'nun ince kaydırıcısı, adada
        if (thick()) LoxyEdge.draw(c, mBox, height / 2f, mWell, 1f, mDensity);
        final float size = 22f * mDensity;
        final float x = rtl ? w - inset - 14f * mDensity - size : inset + 14f * mDensity;
        if (thick()) symbol(c, x, size, mFill);
        if (fill <= 0f) return;
        final int n = c.save();
        mClip.rewind();
        mClip.addRoundRect(mBox, height / 2f, height / 2f, Path.Direction.CW); // parca: oluğun içi
        c.clipPath(mClip);
        mPaint.setColor(mFill);
        mPaint.setAlpha(isEnabled() ? 255 : 110);
        c.drawRect(from, top, from + fill, top + height, mPaint);
        if (thick()) {
            c.clipRect(from, top, from + fill, top + height);
            symbol(c, x, size, 0xFF000000);
        }
        c.restoreToCount(n);
    }

    private void symbol(Canvas c, float x, float size, int color) {
        final int s = Math.round(size);
        final int l = Math.round(x);
        final int t = Math.round((getHeight() - size) / 2f);
        mSymbol.setBounds(l, t, l + s, t + s);
        mSymbol.setTint(color);
        mSymbol.draw(c);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                mTracking = true;
                mDownX = e.getX();
                mDownPart = part(mValue);
                mHeld.animateTo(1f);
                if (mListener != null) mListener.onHold(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                final float dx = (e.getX() - mDownX) * (isLayoutRtl() ? -1f : 1f);
                move(mDownPart + dx / Math.max(1f, getWidth()));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!mTracking) return true;
                mHeld.animateTo(0f);
                // steps are felt while the finger moves, the fill itself rests on a step
                if (mStep > 0f) mShown.animateTo(part(mValue));
                if (mListener != null) mListener.onHold(false);
                mTracking = false;
                return true;
            default:
                return true;
        }
    }

    private void move(float wanted) {
        final float p = Math.max(0f, Math.min(1f, wanted));
        if (p == mShown.value()) return;
        if (p == 0f || p == 1f) LoxyHaptics.edge(this);
        mShown.snapTo(p);
        float v = mFrom + (mTo - mFrom) * p;
        if (mStep > 0f) v = mFrom + Math.round((v - mFrom) / mStep) * mStep;
        if (v == mValue) return;
        mValue = v;
        if (mListener != null) mListener.onMove(v);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f,
                100f, part(mValue) * 100f));
        if (!isEnabled()) return;
        if (mValue > mFrom) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (mValue < mTo) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        final boolean more = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
        if (!more && action != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return super.performAccessibilityAction(action, arguments);
        }
        final float by = mStep > 0f ? mStep / (mTo - mFrom) : 0.05f;
        if (mListener != null) mListener.onHold(true);
        move(part(mValue) + (more ? by : -by));
        if (mListener != null) mListener.onHold(false);
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        mShown.stop();
        mHeld.stop();
        super.onDetachedFromWindow();
    }
}
