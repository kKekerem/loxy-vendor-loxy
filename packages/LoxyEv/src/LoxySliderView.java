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

    private final float mDensity;
    private final LoxySpringValue mPos;
    private final LoxySpringValue mPress;
    private final Paint mWell = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mTrack = new RectF();
    private final Path mPath = new Path();
    private final LoxyGlass.GlassDrawable mLens;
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
        mLens = new LoxyGlass.GlassDrawable(LoxyGlass.style(context, LoxyGlass.CLEAR), mDensity);
        mLens.setCapsule();
        mLens.setCallback(this);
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

        // track: 6 dp at rest, 9 dp while held
        float th = (6f + 3f * press) * mDensity;
        float tl = left - thumbRestW() / 2f + 2f * mDensity;
        float tr = right + thumbRestW() / 2f - 2f * mDensity;
        mTrack.set(tl, cy - th / 2f, tr, cy + th / 2f);
        if (mTrackColors != null && mTrackColors.length > 1) {
            // colour picker track: a thicker gradient capsule, no separate fill
            float gh = Math.max(th, 10f * mDensity);
            mTrack.set(tl, cy - gh / 2f, tr, cy + gh / 2f);
            if (mTrackShader == null || mShaderLeft != tl || mShaderRight != tr) {
                mTrackShader = new android.graphics.LinearGradient(tl, 0f, tr, 0f, mTrackColors, null,
                        android.graphics.Shader.TileMode.CLAMP);
                mShaderLeft = tl;
                mShaderRight = tr;
            }
            mWell.setShader(mTrackShader);
            LoxySquircle.draw(c, mTrack, gh / 2f, mWell);
            mWell.setShader(null);
        } else {
            mWell.setColor(LoxyColors.ramp(mStyle.dark).fill);
            LoxySquircle.draw(c, mTrack, th / 2f, mWell);
            mFill.setColor(mAccent);
            mRect.set(tl, mTrack.top, Math.max(tl + th, x), mTrack.bottom);
            LoxySquircle.draw(c, mRect, th / 2f, mFill);
            if (mSteps > 0) {
                // reference: small tick dots under the track, one per step
                mWell.setColor(LoxyColors.ramp(mStyle.dark).labelTertiary);
                float dy = cy + 3f * mDensity + 9f * mDensity;
                for (int i = 0; i <= mSteps; i++) {
                    float dx = left + (right - left) * i / (float) mSteps;
                    c.drawCircle(dx, dy, 1.5f * mDensity, mWell);
                }
            }
        }

        // thumb: white capsule -> liquid lens while held
        float tw = thumbRestW() + 16f * mDensity * press;
        float thh = (24f + 8f * press) * mDensity;
        mRect.set(x - tw / 2f, cy - thh / 2f, x + tw / 2f, cy + thh / 2f);
        float solid = 1f - Math.min(1f, press);
        if (solid > 0.01f) {
            mThumb.setColor(Color.WHITE);
            mThumb.setAlpha(Math.round(255 * solid));
            LoxySquircle.draw(c, mRect, thh / 2f, mThumb);
        }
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
