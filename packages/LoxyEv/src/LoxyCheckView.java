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
import android.graphics.PathMeasure;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;

/**
 * Round checkbox and radio mark drawn by hand (items 151 / 153; selection lists, the Control Center editor's
 * "remove" marks, multi-select in grids).
 *
 * <ul>
 *   <li>{@link #STYLE_CHECK}: an empty ring that fills with the accent and draws its checkmark stroke along the path
 *       (the tick is "written" by the spring, not faded in).</li>
 *   <li>{@link #STYLE_RADIO}: the current reference radio: a soft filled well when off; when on the well floods with
 *       the accent from the centre and a white dot grows in it with a small overshoot.</li>
 *   <li>{@link #STYLE_REMOVE}: the red minus badge used in edit modes.</li>
 *   <li>{@link #STYLE_BOX}: rounded-square checkbox (G2 corners): soft well when off, accent fill with a written white
 *       tick when on, white dash in the mixed state ({@link #setMixed}).</li>
 * </ul>
 * Press sinks the mark; toggling ticks. Over photos it gets a white ring and a soft shadow for contrast.
 */
public class LoxyCheckView extends View implements Checkable {

    public static final int STYLE_CHECK = 0;
    public static final int STYLE_RADIO = 1;
    public static final int STYLE_REMOVE = 2;
    public static final int STYLE_BOX = 3;

    public interface OnCheckedListener {
        void onChecked(LoxyCheckView view, boolean checked, boolean fromUser);
    }

    private final float mDensity;
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mTickPath = new Path();
    private final Path mTickPart = new Path();
    private final LoxySpringValue mOn;
    private final LoxySpringValue mPress;
    private LoxyGlass.Style mStyle;
    private OnCheckedListener mListener;
    private int mKind = STYLE_CHECK;
    private boolean mChecked;
    private boolean mOverPhoto;
    private boolean mMixed;
    private final android.graphics.RectF mBox = new android.graphics.RectF();
    private final Path mBoxPath = new Path();
    private int mAccent;

    public LoxyCheckView(Context context) {
        this(context, null);
    }

    public LoxyCheckView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.REGULAR);
        mAccent = LoxyDesign.accent(context);
        mOn = new LoxySpringValue(0f, LoxyMotion.BOUNCY, (v, vel, s) -> invalidate());
        mPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> {
            float k = 1f - 0.12f * Math.max(0f, Math.min(1f, v));
            setScaleX(k);
            setScaleY(k);
        });
        mRing.setStyle(Paint.Style.STROKE);
        mTick.setStyle(Paint.Style.STROKE);
        mTick.setStrokeCap(Paint.Cap.ROUND);
        mTick.setStrokeJoin(Paint.Join.ROUND);
        setClickable(true);
        setFocusable(true);
    }

    public void setKind(int kind) {
        mKind = kind;
        invalidate();
    }

    public void setOverPhoto(boolean overPhoto) {
        mOverPhoto = overPhoto;
        if (overPhoto) mFill.setShadowLayer(3f * mDensity, 0f, 1f * mDensity, 0x55000000);
        else mFill.clearShadowLayer();
        invalidate();
    }

    /** Mixed ("some children selected") state of a box: shows a dash instead of the tick. */
    public void setMixed(boolean mixed) {
        mMixed = mixed;
        invalidate();
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    public void setOnCheckedListener(OnCheckedListener l) {
        mListener = l;
    }

    @Override
    public void setChecked(boolean checked) {
        setChecked(checked, isLaidOut(), false);
    }

    public void setChecked(boolean checked, boolean animate, boolean fromUser) {
        boolean changed = checked != mChecked;
        mChecked = checked;
        if (animate) mOn.animateTo(checked ? 1f : 0f);
        else mOn.snapTo(checked ? 1f : 0f);
        if (changed) {
            if (fromUser) LoxyHaptics.tick(this);
            if (mListener != null) mListener.onChecked(this, checked, fromUser);
        }
        invalidate();
    }

    @Override
    public boolean isChecked() {
        return mChecked;
    }

    @Override
    public void toggle() {
        if (mKind == STYLE_RADIO && mChecked) return; // a radio is unchecked by its group
        if (mMixed) {
            mMixed = false;
            setChecked(true, true, true);
            return;
        }
        setChecked(!mChecked, true, true);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int s = Math.round(24 * mDensity);
        setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float r = Math.min(w, h) / 2f - 1.5f * mDensity;
        float cx = w / 2f;
        float cy = h / 2f;
        float on = Math.max(0f, Math.min(1.15f, mOn.value()));
        if (mKind == STYLE_REMOVE) {
            mFill.setColor(0xFFFF3B30);
            c.drawCircle(cx, cy, r, mFill);
            mTick.setColor(Color.WHITE);
            mTick.setStrokeWidth(2.2f * mDensity);
            c.drawLine(cx - r * 0.45f, cy, cx + r * 0.45f, cy, mTick);
            return;
        }
        if (mKind == STYLE_RADIO) {
            // soft well; the accent floods it from the centre, then the white dot grows (overshoot from the spring)
            mFill.setColor(mOverPhoto ? 0x66FFFFFF : mStyle.controlWell());
            c.drawCircle(cx, cy, r, mFill);
            if (on > 0.001f) {
                mFill.setColor(mAccent);
                c.drawCircle(cx, cy, r * Math.min(1f, on * 1.25f), mFill);
                float dot = LoxyMotion.progress(on, 0.35f, 1f);
                if (dot > 0f) {
                    mFill.setColor(LoxyColors.onColor(mAccent));
                    c.drawCircle(cx, cy, r * 0.38f * dot * (on > 1f ? on : 1f), mFill);
                }
            }
            return;
        }
        if (mKind == STYLE_BOX) {
            drawBox(c, w, h, on);
            return;
        }
        int ringColor = mOverPhoto ? Color.WHITE : mStyle.labelTertiary();
        mRing.setColor(ringColor);
        mRing.setStrokeWidth(1.5f * mDensity);
        if (on < 0.999f) c.drawCircle(cx, cy, r, mRing);
        if (on > 0.001f) {
            mFill.setColor(mAccent);
            c.drawCircle(cx, cy, r * Math.min(1f, on), mFill);
            // the tick is written along its path as the spring advances
            mTickPath.reset();
            mTickPath.moveTo(cx - r * 0.45f, cy + r * 0.02f);
            mTickPath.lineTo(cx - r * 0.12f, cy + r * 0.33f);
            mTickPath.lineTo(cx + r * 0.48f, cy - r * 0.32f);
            PathMeasure pm = new PathMeasure(mTickPath, false);
            float len = 0f;
            do {
                len += pm.getLength();
            } while (pm.nextContour());
            pm = new PathMeasure(mTickPath, false);
            mTickPart.reset();
            float part = len * Math.max(0f, Math.min(1f, (on - 0.25f) / 0.75f));
            pm.getSegment(0f, part, mTickPart, true);
            mTick.setColor(LoxyColors.onColor(mAccent));
            mTick.setStrokeWidth(2.2f * mDensity);
            c.drawPath(mTickPart, mTick);
        }
    }

    /** Rounded-square checkbox: well, accent flood, written tick or the mixed dash. */
    private void drawBox(Canvas c, float w, float h, float on) {
        float s = Math.min(w, h) - 3f * mDensity;
        mBox.set((w - s) / 2f, (h - s) / 2f, (w + s) / 2f, (h + s) / 2f);
        mBoxPath.reset();
        LoxySquircle.addRect(mBoxPath, mBox, s * 0.28f, LoxySquircle.N_CARD);
        mFill.setColor(mOverPhoto ? 0x66FFFFFF : mStyle.controlWell());
        c.drawPath(mBoxPath, mFill);
        float shown = mMixed ? 1f : on;
        if (shown <= 0.001f) return;
        c.save();
        float k = 0.55f + 0.45f * Math.min(1f, shown);
        c.scale(k, k, w / 2f, h / 2f);
        mFill.setColor(mAccent);
        mFill.setAlpha(Math.round(255 * Math.min(1f, shown * 1.4f)));
        c.drawPath(mBoxPath, mFill);
        mFill.setAlpha(255);
        c.restore();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = s / 2f;
        mTick.setColor(LoxyColors.onColor(mAccent));
        mTick.setStrokeWidth(2.3f * mDensity);
        if (mMixed) {
            c.drawLine(cx - r * 0.42f, cy, cx + r * 0.42f, cy, mTick);
            return;
        }
        mTickPath.reset();
        mTickPath.moveTo(cx - r * 0.46f, cy + r * 0.02f);
        mTickPath.lineTo(cx - r * 0.13f, cy + r * 0.34f);
        mTickPath.lineTo(cx + r * 0.48f, cy - r * 0.34f);
        PathMeasure pm = new PathMeasure(mTickPath, false);
        mTickPart.reset();
        pm.getSegment(0f, pm.getLength() * Math.max(0f, Math.min(1f, (on - 0.2f) / 0.8f)), mTickPart, true);
        c.drawPath(mTickPart, mTick);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                LoxyMotion.setPressed(mPress, true);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                LoxyMotion.setPressed(mPress, false);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        toggle();
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(mKind == STYLE_RADIO ? "android.widget.RadioButton" : "android.widget.CheckBox");
        info.setCheckable(mKind != STYLE_REMOVE);
        info.setChecked(mChecked);
        if (mMixed) info.setStateDescription("Kısmen seçili");
    }

    @Override
    protected void onDetachedFromWindow() {
        mOn.stop();
        mPress.stop();
        super.onDetachedFromWindow();
    }
}
