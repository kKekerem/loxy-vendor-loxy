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
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Horizontal slider, drawn by hand in the Loxy material language (item 151; the user's reference: the iOS 26
 * settings sliders).
 *
 * <ul>
 *   <li>A capsule well, the accent fill up to the thumb, optional leading / trailing glyphs.</li>
 *   <li>At rest the thumb is a white capsule with a contact shadow. While it is held it grows into a liquid
 *       glass lens: the track stays visible through it, its rim catches the light, the track thickens.</li>
 *   <li>Continuous or stepped ([setSteps]); a tick at every step and a firmer one at both ends.</li>
 *   <li>Programmatic changes glide on a spring; dragging follows the finger exactly.</li>
 *   <li>Accessibility: range info and scroll forward / backward actions.</li>
 * </ul>
 */
public class LoxySliderView extends View {

    public interface OnChangeListener {
        void onValueChange(LoxySliderView slider, float value, boolean fromUser);

        default void onStartTracking(LoxySliderView slider) { }

        default void onStopTracking(LoxySliderView slider) { }
    }

    /** How much larger the rail looks through the held thumb (the glass file). */
    private static final String LENS = "parca.tutamak.buyut_kaydirici";

    private final float mDensity;
    private final LoxySpringValue mPos;
    private final LoxySpringValue mPress;
    private final Paint mWell = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mTrack = new RectF();
    private final RectF mThumbBox = new RectF();
    private final LoxyLens mLens = new LoxyLens(this::rail);
    /** Where the thumb is this frame, for the rail under the glass. */
    private float mX;
    private LoxyGlass.Style mStyle;
    private OnChangeListener mListener;
    private Drawable mStartIcon;
    private Drawable mEndIcon;
    private int mAccent;
    private float mValue;
    private int mSteps;
    private int mLastStep = -1;
    private boolean mDragging;
    private float mDownX;
    private float mDownY;
    private float mDownValue;
    private final int mTouchSlop;

    public LoxySliderView(Context context) {
        this(context, null);
    }

    public LoxySliderView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mAccent = LoxyDesign.accent(context);
        mPos = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> invalidate());
        mPress = new LoxySpringValue(0f, new float[] {700f, 0.72f}, (v, vel, settled) -> invalidate());
        mThumb.setShadowLayer(4f * mDensity, 0f, 1.5f * mDensity, 0x33000000);
        setFocusable(true);
        setClickable(true);
    }

    // ------------------------------------------------------------------ API

    public void setOnChangeListener(OnChangeListener listener) {
        mListener = listener;
    }

    /** Value 0..1; [animate] glides the thumb on a spring. */
    public void setValue(float value, boolean animate) {
        float v = quantize(clamp(value));
        mValue = v;
        mLastStep = mSteps > 0 ? Math.round(v * mSteps) : -1;
        if (animate && isLaidOut()) mPos.animateTo(v);
        else mPos.snapTo(v);
        invalidate();
    }

    public float getValue() {
        return mValue;
    }

    /** Number of steps between 0 and 1 (0 = continuous). */
    public void setSteps(int steps) {
        mSteps = Math.max(0, steps);
        setValue(mValue, false);
    }

    public void setIcons(Drawable start, Drawable end) {
        mStartIcon = start;
        mEndIcon = end;
        requestLayout();
        invalidate();
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    private int[] mTrackColors;
    private android.graphics.Shader mTrackShader;
    private float mShaderLeft = Float.NaN;
    private float mShaderRight = Float.NaN;

    /**
     * Gradient track instead of a well + fill (colour pickers: a hue rainbow, a saturation ramp). The thumb keeps its
     * white capsule; null restores the normal track.
     */
    public void setTrackColors(int[] colors) {
        mTrackColors = colors;
        mTrackShader = null;
        invalidate();
    }

    /** The material the slider sits on (its well colour and label colours follow it). */
    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        invalidate();
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize(Math.round(240 * mDensity), widthMeasureSpec);
        int h = resolveSize(Math.round(44 * mDensity), heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    private float iconSpace(Drawable d) {
        return d == null ? 0f : 22f * mDensity + 10f * mDensity;
    }

    private float trackLeft() {
        return getPaddingLeft() + iconSpace(mStartIcon) + thumbRestW() / 2f;
    }

    private float trackRight() {
        return getWidth() - getPaddingRight() - iconSpace(mEndIcon) - thumbRestW() / 2f;
    }

    private float thumbRestW() {
        return 38f * mDensity;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float cy = h / 2f;
        float press = Math.max(0f, Math.min(1.2f, mPress.value()));
        float left = trackLeft();
        float right = trackRight();
        float x = left + (right - left) * clamp(mPos.value());

        // icons
        int glyph = mStyle.labelSecondary();
        if (mStartIcon != null) {
            int s = Math.round(22 * mDensity);
            int l = getPaddingLeft();
            mStartIcon.setBounds(l, Math.round(cy - s / 2f), l + s, Math.round(cy + s / 2f));
            mStartIcon.setTint(glyph);
            mStartIcon.draw(c);
        }
        if (mEndIcon != null) {
            int s = Math.round(22 * mDensity);
            int r = Math.round(w - getPaddingRight());
            mEndIcon.setBounds(r - s, Math.round(cy - s / 2f), r, Math.round(cy + s / 2f));
            mEndIcon.setTint(glyph);
            mEndIcon.draw(c);
        }

        // rail: 6 dp at rest, 9 dp while held (a colour rail at least 10 dp)
        float th = (6f + 3f * press) * mDensity;
        if (mTrackColors != null && mTrackColors.length > 1) th = Math.max(th, 10f * mDensity);
        mTrack.set(left - thumbRestW() / 2f + 2f * mDensity, cy - th / 2f, right + thumbRestW() / 2f - 2f * mDensity,
                cy + th / 2f);
        mX = x;

        // thumb: a white capsule that turns into the system's glass while held
        float tw = thumbRestW() + 16f * mDensity * press;
        float thh = (24f + 8f * press) * mDensity;
        mThumbBox.set(x - tw / 2f, cy - thh / 2f, x + tw / 2f, cy + thh / 2f);
        float solid = mLens.draw(c, getContext(), mThumbBox, thh / 2f, Math.min(1f, press), LENS);
        if (solid > 0.01f) {
            mThumb.setColor(Color.WHITE);
            mThumb.setAlpha(Math.round(255 * solid));
            LoxyEdge.body(c, mThumbBox, thh / 2f, mThumb, mDensity);
        }
    }

    /** Everything that lies under the thumb: the rail with its line, the part up to the thumb, the step dots. */
    private void rail(Canvas c) {
        float r = mTrack.height() / 2f;
        if (mTrackColors != null && mTrackColors.length > 1) {
            if (mTrackShader == null || mShaderLeft != mTrack.left || mShaderRight != mTrack.right) {
                mTrackShader = new android.graphics.LinearGradient(mTrack.left, 0f, mTrack.right, 0f, mTrackColors,
                        null, android.graphics.Shader.TileMode.CLAMP);
                mShaderLeft = mTrack.left;
                mShaderRight = mTrack.right;
            }
            mWell.setShader(mTrackShader);
            mWell.setAlpha(255);
            LoxySquircle.draw(c, mTrack, r, mWell);
            mWell.setShader(null);
            LoxyEdge.draw(c, mTrack, r, Color.WHITE, 0.35f, mDensity);
            return;
        }
        mWell.setColor(LoxyColors.ramp(mStyle.dark).fill);
        LoxyEdge.body(c, mTrack, r, mWell, mDensity);
        mFill.setColor(mAccent);
        mRect.set(mTrack.left, mTrack.top, Math.max(mTrack.left + mTrack.height(), mX), mTrack.bottom);
        LoxyEdge.body(c, mRect, r, mFill, mDensity);
        if (mSteps > 0) {
            // small dots under the rail, one per step
            mWell.setColor(LoxyColors.ramp(mStyle.dark).labelTertiary);
            float from = trackLeft();
            float to = trackRight();
            float dy = mTrack.centerY() + 12f * mDensity;
            for (int i = 0; i <= mSteps; i++) {
                c.drawCircle(from + (to - from) * i / (float) mSteps, dy, 1.5f * mDensity, mWell);
            }
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDownY = e.getY();
                mDownValue = mValue;
                mDragging = false;
                // A press on the thumb grabs it at once; elsewhere wait for a horizontal move (scrolling lists).
                if (Math.abs(e.getX() - thumbX()) < thumbRestW()) startDrag();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - mDownX;
                if (!mDragging) {
                    if (Math.abs(dx) > mTouchSlop && Math.abs(dx) > Math.abs(e.getY() - mDownY)) {
                        startDrag();
                    } else {
                        return true;
                    }
                }
                float span = Math.max(1f, trackRight() - trackLeft());
                applyUser(mDownValue + dx / span);
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!mDragging) {
                    // tap: jump to the tapped position
                    float span = Math.max(1f, trackRight() - trackLeft());
                    float v = (e.getX() - trackLeft()) / span;
                    mPress.animateTo(1f);
                    applyUser(v);
                    mPos.animateTo(mValue);
                    post(() -> mPress.animateTo(0f));
                    performClick();
                } else {
                    endDrag();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mDragging) endDrag();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private float thumbX() {
        return trackLeft() + (trackRight() - trackLeft()) * clamp(mPos.value());
    }

    private void startDrag() {
        mDragging = true;
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(true);
        mPress.animateTo(1f);
        if (mListener != null) mListener.onStartTracking(this);
    }

    private void endDrag() {
        mDragging = false;
        mPress.animateTo(0f);
        if (mListener != null) mListener.onStopTracking(this);
    }

    private void applyUser(float raw) {
        float v = quantize(clamp(raw));
        boolean edgeHit = (v == 0f || v == 1f) && v != mValue;
        if (mSteps > 0) {
            int step = Math.round(v * mSteps);
            if (step != mLastStep) {
                mLastStep = step;
                if (!edgeHit) LoxyHaptics.tick(this);
            }
        }
        if (edgeHit) LoxyHaptics.edge(this);
        if (v != mValue) {
            mValue = v;
            mPos.snapTo(v);
            if (mListener != null) mListener.onValueChange(this, v, true);
            invalidate();
        }
    }

    private float quantize(float v) {
        return mSteps > 0 ? Math.round(v * mSteps) / (float) mSteps : v;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, mValue * 100f));
        if (isEnabled()) {
            if (mValue > 0f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if (mValue < 1f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        float step = mSteps > 0 ? 1f / mSteps : 0.05f;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            setValue(mValue + step, true);
            if (mListener != null) mListener.onValueChange(this, mValue, true);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            setValue(mValue - step, true);
            if (mListener != null) mListener.onValueChange(this, mValue, true);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPos.stop();
        mPress.stop();
        super.onDetachedFromWindow();
    }
}
