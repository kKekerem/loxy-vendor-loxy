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
 * Segmented control (items 151 / 161.6; e.g. "Küçük | Büyük" on the Home Screen customise sheet), drawn like the
 * reference: a flat grey capsule well (32 dp) and a flat selected pill (white with a soft shadow in light mode,
 * #636366 in dark mode) that springs to the chosen segment. Labels are 13 sp, the selected one semibold. Only while
 * the pill is held does it turn into clear glass (the material appears under the finger, nowhere else); it can be
 * dragged across the segments.
 *
 * <p>Motion = the approved Stüdyo segment v7 (item 273, flat form): the pill travels on k 380, ζ 0.66 and swells
 * (k 700, ζ 0.62) — grows 8.5 % — when held or when a tap moves it, settling back once it has arrived.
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
    private final Paint mPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    /** How much larger the labels look through the travelling piece (the glass file). */
    private static final String LENS = "parca.tutamak.buyut_secim";

    private final LoxyLens mPiece = new LoxyLens(this::labels);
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
        mPress = new LoxySpringValue(0f, new float[] {700f, 0.62f}, (v, vel, settled) -> invalidate());
        mPos = new LoxySpringValue(0f, new float[] {380f, 0.66f}, (v, vel, settled) -> {
            if (settled && !mDragging) mPress.animateTo(0f);
            invalidate();
        });
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mText.setTextSize(LoxyDesign.TYPE_BUTTON_SMALL * mDensity * getResources().getConfiguration().fontScale);
        mPill.setShadowLayer(3f * mDensity, 0f, 1f * mDensity, 0x1F000000);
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
        if (animate) {
            if (changed) mPress.animateTo(1f);
            mPos.animateTo(i);
        } else {
            mPos.snapTo(i);
            mPress.snapTo(0f);
        }
        if (changed) {
            if (fromUser) LoxyHaptics.tick(this);
            if (mListener != null) mListener.onSelect(this, i, fromUser);
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(Math.round(Math.max(1, mLabels.length) * 96 * mDensity), wSpec);
        int h = resolveSize(Math.round(LoxyDesign.BUTTON_HEIGHT_SMALL * mDensity), hSpec);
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
        LoxyColors.Ramp ramp = LoxyColors.ramp(mStyle.dark);
        mWell.setColor(ramp.fill);
        LoxyEdge.body(c, mRect, h / 2f, mWell, mDensity);

        float seg = segmentWidth();
        float inset = 2f * mDensity;
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        float x = l + seg * mPos.value();
        mRect.set(x + inset, t + inset, x + seg - inset, b - inset);
        // swollen: 8.5 % larger, never outside the view
        float gx = mRect.width() * 0.085f * press / 2f;
        float gy = mRect.height() * 0.085f * press / 2f;
        mRect.set(Math.max(l, mRect.left - gx), Math.max(t, mRect.top - gy), Math.min(r, mRect.right + gx),
                Math.min(b, mRect.bottom + gy));
        float pr = mRect.height() / 2f;
        mPill.setColor(mStyle.dark ? 0xFF636366 : 0xFFFFFFFF);
        boolean glass = press > 0.01f && LoxyLens.available();
        float solid = glass ? 1f - press : 1f;
        if (solid > 0.01f) {
            mPill.setAlpha(Math.round(255 * solid));
            LoxyEdge.body(c, mRect, pr, mPill, mDensity);
        }
        // travelling or held: the piece is the system's glass, the labels bend and grow inside it as it passes
        mPiece.draw(c, getContext(), mRect, pr, press, LENS);
    }

    /** The labels as they lie on the well. */
    private void labels(Canvas c) {
        int n = mLabels.length;
        float l = getPaddingLeft();
        float t = getPaddingTop();
        float b = getHeight() - getPaddingBottom();
        float seg = segmentWidth();
        LoxyColors.Ramp ramp = LoxyColors.ramp(mStyle.dark);
        int normal = ramp.labelPrimary;
        int selected = ramp.labelPrimary;
        Paint.FontMetrics fm = mText.getFontMetrics();
        float baseline = (t + b) / 2f - (fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < n; i++) {
            float near = Math.max(0f, 1f - Math.abs(mPos.value() - i));
            mText.setColor(blend(normal, selected, near));
            mText.setTypeface(Typeface.create(Typeface.DEFAULT, near > 0.5f ? 600 : 500, false));
            float cx = l + seg * i + seg / 2f;
            Drawable icon = mIcons != null && i < mIcons.length ? mIcons[i] : null;
            if (icon != null && mLabels[i] == null) {
                int s = Math.round(LoxyDesign.ICON_SMALL * mDensity);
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
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mLabels.length == 0) return false;
        float seg = segmentWidth();
        float l = getPaddingLeft();
        int under = (int) Math.max(0, Math.min(mLabels.length - 1, Math.floor((e.getX() - l) / seg)));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDragging = under == mSelected;
                if (mDragging) mPress.animateTo(1f);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mDragging && Math.abs(e.getX() - mDownX) > 8f * mDensity) {
                    // a sideways drag of the held pill: the list must not take it any more
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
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
