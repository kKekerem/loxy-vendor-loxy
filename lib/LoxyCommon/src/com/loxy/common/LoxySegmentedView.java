/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Segmented control (item 151; e.g. "Küçük | Büyük" on the Home Screen customise sheet). A capsule well with a
 * glass thumb that springs to the chosen segment; the thumb can be dragged across, and grows slightly while held.
 * Labels cross-fade between the label colour and the selected colour as the thumb passes over them.
 */
public class LoxySegmentedView extends View {

    public interface OnSelectListener {
        void onSelect(LoxySegmentedView view, int index, boolean fromUser);
    }

    private final float mDensity;
    private final LoxySpringValue mPos;
    private final LoxySpringValue mPress;
    private final Paint mWell = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LoxyGlass.GlassDrawable mThumb;
    private LoxyGlass.Style mStyle;
    private CharSequence[] mLabels = new CharSequence[0];
    private Drawable[] mIcons;
    private int mSelected;
    private OnSelectListener mListener;
    private boolean mDragging;
    private float mDownX;

    public LoxySegmentedView(Context context) {
        this(context, null);
    }

    public LoxySegmentedView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        LoxyGlass.Style thumb = LoxyGlass.style(mStyle.dark ? LoxyGlass.LIQUID : LoxyGlass.THICK, mStyle.dark,
                30, false, 0);
        mThumb = new LoxyGlass.GlassDrawable(thumb, mDensity);
        mThumb.setCapsule();
        mThumb.setCallback(this);
        mPos = new LoxySpringValue(0f, new float[] {650f, 0.80f}, (v, vel, settled) -> invalidate());
        mPress = new LoxySpringValue(0f, new float[] {900f, 0.80f}, (v, vel, settled) -> invalidate());
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mText.setTextSize(14f * mDensity * getResources().getConfiguration().fontScale);
        setClickable(true);
        setFocusable(true);
    }

    public void setSegments(CharSequence... labels) {
        mLabels = labels == null ? new CharSequence[0] : labels;
        mSelected = Math.min(mSelected, Math.max(0, mLabels.length - 1));
        mPos.snapTo(mSelected);
        requestLayout();
        invalidate();
    }

    /** Optional icon above / instead of each label (null entries allowed). */
    public void setIcons(Drawable... icons) {
        mIcons = icons;
        invalidate();
    }

    public void setOnSelectListener(OnSelectListener l) {
        mListener = l;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    public int getSelected() {
        return mSelected;
    }

    public void setSelected(int index, boolean animate) {
        select(index, animate, false);
    }

    private void select(int index, boolean animate, boolean fromUser) {
        if (mLabels.length == 0) return;
        int i = Math.max(0, Math.min(mLabels.length - 1, index));
        boolean changed = i != mSelected;
        mSelected = i;
        if (animate) mPos.animateTo(i);
        else mPos.snapTo(i);
        if (changed) {
            if (fromUser) LoxyHaptics.tick(this);
            if (mListener != null) mListener.onSelect(this, i, fromUser);
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(Math.round(Math.max(1, mLabels.length) * 96 * mDensity), wSpec);
        int h = resolveSize(Math.round(36 * mDensity), hSpec);
        setMeasuredDimension(w, h);
    }

    private float segmentWidth() {
        return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) Math.max(1, mLabels.length);
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = mLabels.length;
        if (n == 0) return;
        float l = getPaddingLeft();
        float t = getPaddingTop();
        float r = getWidth() - getPaddingRight();
        float b = getHeight() - getPaddingBottom();
        float h = b - t;
        mRect.set(l, t, r, b);
        mWell.setColor(mStyle.controlWell());
        c.drawRoundRect(mRect, h / 2f, h / 2f, mWell);

        float seg = segmentWidth();
        float inset = 2.5f * mDensity;
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        float grow = 2f * mDensity * press;
        float x = l + seg * mPos.value();
        mThumb.setBounds(Math.round(x + inset - grow), Math.round(t + inset - grow),
                Math.round(x + seg - inset + grow), Math.round(b - inset + grow));
        mThumb.setPressed(press);
        mThumb.draw(c);

        int normal = mStyle.labelSecondary();
        int selected = mStyle.labelPrimary();
        Paint.FontMetrics fm = mText.getFontMetrics();
        float baseline = (t + b) / 2f - (fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < n; i++) {
            float near = Math.max(0f, 1f - Math.abs(mPos.value() - i));
            mText.setColor(blend(normal, selected, near));
            float cx = l + seg * i + seg / 2f;
            Drawable icon = mIcons != null && i < mIcons.length ? mIcons[i] : null;
            if (icon != null && mLabels[i] == null) {
                int s = Math.round(18 * mDensity);
                icon.setBounds(Math.round(cx - s / 2f), Math.round((t + b) / 2f - s / 2f), Math.round(cx + s / 2f),
                        Math.round((t + b) / 2f + s / 2f));
                icon.setTint(mText.getColor());
                icon.draw(c);
            } else if (mLabels[i] != null) {
                CharSequence label = mLabels[i];
                c.drawText(label, 0, label.length(), cx, baseline, mText);
            }
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mThumb || super.verifyDrawable(who);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mLabels.length == 0) return false;
        float seg = segmentWidth();
        float l = getPaddingLeft();
        int under = (int) Math.max(0, Math.min(mLabels.length - 1, Math.floor((e.getX() - l) / seg)));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDragging = under == mSelected;
                if (mDragging) {
                    mPress.animateTo(1f);
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mDragging) {
                    float pos = Math.max(0f, Math.min(mLabels.length - 1, (e.getX() - l) / seg - 0.5f));
                    mPos.snapTo(pos);
                    int near = Math.round(pos);
                    if (near != mSelected) {
                        mSelected = near;
                        LoxyHaptics.tick(this);
                        if (mListener != null) mListener.onSelect(this, near, true);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                mPress.animateTo(0f);
                if (mDragging) {
                    mPos.animateTo(mSelected);
                } else {
                    select(under, true, true);
                    performClick();
                }
                mDragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mPress.animateTo(0f);
                mPos.animateTo(mSelected);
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

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.RadioGroup");
        if (mSelected < mLabels.length && mLabels[mSelected] != null) {
            info.setStateDescription(mLabels[mSelected]);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mPos.stop();
        mPress.stop();
        super.onDetachedFromWindow();
    }

    private static int blend(int a, int b, float t) {
        float u = 1f - t;
        return android.graphics.Color.argb(
                Math.round(android.graphics.Color.alpha(a) * u + android.graphics.Color.alpha(b) * t),
                Math.round(android.graphics.Color.red(a) * u + android.graphics.Color.red(b) * t),
                Math.round(android.graphics.Color.green(a) * u + android.graphics.Color.green(b) * t),
                Math.round(android.graphics.Color.blue(a) * u + android.graphics.Color.blue(b) * t));
    }
}
