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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * One Control Center control, drawn by hand (items 141 and 151). Sizes follow the grid of the panel:
 * <ul>
 *   <li>{@link #SIZE_SMALL} 1x1: a glass circle with a glyph (Wi-Fi, flashlight, timer...).</li>
 *   <li>{@link #SIZE_WIDE} 2x1: a rounded tile with the glyph in a circle on the left, title and state on the
 *       right (Focus, a smart-home scene, screen mirroring).</li>
 *   <li>{@link #SIZE_TALL} 1x2 and {@link #SIZE_LARGE} 2x2: glyph at the top left, title and state at the bottom
 *       (media, a home accessory with detail).</li>
 * </ul>
 * Inactive controls are liquid glass with a vibrant glyph; active ones fill with their own colour (Wi-Fi blue,
 * Do Not Disturb indigo, flashlight white, low power yellow...) with a white glyph. Press sinks the control on a
 * spring; a long press reports {@link Listener#onLongPress} for the expanded detail panel.
 */
public class LoxyControlTileView extends View {

    /** 215e-6l: the Control Center pieces are the system glass of the "denetim_merkezi" place when it is on. */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LoxyGlass.systemGlass(this, mGlass, "denetim_merkezi");
    }


    public interface Listener {
        void onTap(LoxyControlTileView tile);

        default void onLongPress(LoxyControlTileView tile) { }
    }

    public static final int SIZE_SMALL = 0;
    public static final int SIZE_WIDE = 1;
    public static final int SIZE_TALL = 2;
    public static final int SIZE_LARGE = 3;

    /** Colours of active controls (one per kind, like the reference panel). */
    public static final int COLOR_BLUE = 0xFF0091FF;
    public static final int COLOR_GREEN = 0xFF30D158;
    public static final int COLOR_INDIGO = 0xFF6D7CFF;
    public static final int COLOR_ORANGE = 0xFFFF9230;
    public static final int COLOR_YELLOW = 0xFFFFD600;
    public static final int COLOR_RED = 0xFFFF4245;
    public static final int COLOR_WHITE = 0xFFFFFFFF;

    private final float mDensity;
    private final LoxySpringValue mPress;
    private final LoxySpringValue mActive;
    private final LoxyGlass.GlassDrawable mGlass;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDisc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mState = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private LoxyGlass.Style mStyle;
    private Listener mListener;
    private int mSize = SIZE_SMALL;
    private Drawable mIcon;
    private CharSequence mTitleText = "";
    private CharSequence mStateText = "";
    private int mActiveColor = COLOR_BLUE;
    private boolean mOn;
    private float mCell;
    private final Runnable mLongPress = this::fireLongPress;
    private boolean mLongFired;

    public LoxyControlTileView(Context context) {
        this(context, null);
    }

    public LoxyControlTileView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mCell = 68f * mDensity;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCallback(this);
        mPress = new LoxySpringValue(0f, LoxySprings.PRESS, (v, vel, s) -> {
            float k = 1f - 0.07f * Math.max(0f, Math.min(1f, v));
            setScaleX(k);
            setScaleY(k);
            invalidate();
        });
        mActive = new LoxySpringValue(0f, new float[] {500f, 0.85f}, (v, vel, s) -> invalidate());
        mTitle.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mTitle.setTextSize(LoxyDesign.TYPE_BUTTON_SMALL * mDensity);
        mState.setTextSize(12f * mDensity);
        setClickable(true);
        setFocusable(true);
        applyShape();
    }

    public void setListener(Listener l) {
        mListener = l;
    }

    public void setSize(int size) {
        mSize = size;
        applyShape();
        requestLayout();
        invalidate();
    }

    public int getSize() {
        return mSize;
    }

    /** Cell size of the panel grid in px (a small control is one cell). */
    public void setCellSize(float px) {
        mCell = px;
        applyShape();
        requestLayout();
    }

    public void setIcon(Drawable icon) {
        mIcon = icon;
        invalidate();
    }

    public void setTexts(CharSequence title, CharSequence state) {
        mTitleText = title == null ? "" : title;
        mStateText = state == null ? "" : state;
        setContentDescription(TextUtils.isEmpty(mStateText) ? mTitleText : mTitleText + ", " + mStateText);
        invalidate();
    }

    public void setActiveColor(int color) {
        mActiveColor = color;
        invalidate();
    }

    public void setOn(boolean on, boolean animate) {
        mOn = on;
        if (animate && isLaidOut()) mActive.animateTo(on ? 1f : 0f);
        else mActive.snapTo(on ? 1f : 0f);
        invalidate();
    }

    public boolean isOn() {
        return mOn;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        invalidate();
    }

    private void applyShape() {
        if (mSize == SIZE_SMALL) {
            mGlass.setCircle();
        } else {
            mGlass.setRounded(mCell * 0.42f, LoxySquircle.N_TILE, LoxySquircle.CORNER_ALL);
        }
    }

    private float cornerRadius(float w, float h) {
        return mSize == SIZE_SMALL ? Math.min(w, h) / 2f : mCell * 0.42f;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float gap = 14f * mDensity;
        int cols = mSize == SIZE_WIDE || mSize == SIZE_LARGE ? 2 : 1;
        int rows = mSize == SIZE_TALL || mSize == SIZE_LARGE ? 2 : 1;
        int w = Math.round(cols * mCell + (cols - 1) * gap);
        int h = Math.round(rows * mCell + (rows - 1) * gap);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float a = Math.max(0f, Math.min(1f, mActive.value()));
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        float r = cornerRadius(w, h);

        mGlass.setBounds(0, 0, Math.round(w), Math.round(h));
        mGlass.setPressed(press);
        mGlass.draw(c);
        if (a > 0.001f) {
            mFill.setColor(mActiveColor);
            mFill.setAlpha(Math.round(255 * a));
            mRect.set(0f, 0f, w, h);
            if (mSize == SIZE_SMALL) mRect.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
            LoxyEdge.body(c, mRect, r, mFill, mDensity);
        }
        int glyphOff = mStyle.labelPrimary();
        int glyphOn = mActiveColor == COLOR_WHITE || mActiveColor == COLOR_YELLOW ? 0xE6000000 : Color.WHITE;
        int glyph = blend(glyphOff, glyphOn, a);
        int titleColor = blend(mStyle.labelPrimary(), glyphOn, a);
        int stateColor = blend(mStyle.labelSecondary(), LoxyGlass.withAlphaScale(glyphOn, 0.75f), a);

        float iconS = LoxyDesign.ICON_BUTTON * mDensity;
        switch (mSize) {
            case SIZE_SMALL:
                drawIcon(c, w / 2f, h / 2f, iconS, glyph);
                break;
            case SIZE_WIDE: {
                float disc = mCell - 16f * mDensity;
                float cx = 8f * mDensity + disc / 2f;
                mDisc.setColor(a > 0.5f ? LoxyGlass.withAlphaScale(Color.WHITE, 0.25f) : mStyle.controlWell());
                mRect.set(cx - disc / 2f, h / 2f - disc / 2f, cx + disc / 2f, h / 2f + disc / 2f);
                LoxyEdge.body(c, mRect, disc / 2f, mDisc, mDensity);
                drawIcon(c, cx, h / 2f, iconS * 0.9f, glyph);
                float tx = cx + disc / 2f + 10f * mDensity;
                drawTexts(c, tx, w - tx - 10f * mDensity, h / 2f, titleColor, stateColor, true);
                break;
            }
            default: {
                float pad = 16f * mDensity;
                drawIcon(c, pad + iconS / 2f, pad + iconS / 2f, iconS, glyph);
                drawTexts(c, pad, w - 2 * pad, h - pad - 30f * mDensity, titleColor, stateColor, false);
                break;
            }
        }
    }

    private void drawIcon(Canvas c, float cx, float cy, float s, int color) {
        if (mIcon == null) return;
        mIcon.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f),
                Math.round(cy + s / 2f));
        mIcon.setTint(color);
        mIcon.draw(c);
    }

    private void drawTexts(Canvas c, float x, float maxW, float centerY, int titleColor, int stateColor,
            boolean centered) {
        mTitle.setColor(titleColor);
        mState.setColor(stateColor);
        CharSequence t = TextUtils.ellipsize(mTitleText, mTitle, maxW, TextUtils.TruncateAt.END);
        CharSequence s = TextUtils.ellipsize(mStateText, mState, maxW, TextUtils.TruncateAt.END);
        float lineGap = 3f * mDensity;
        Paint.FontMetrics ft = mTitle.getFontMetrics();
        Paint.FontMetrics fs = mState.getFontMetrics();
        float th = ft.descent - ft.ascent;
        float sh = TextUtils.isEmpty(s) ? 0f : fs.descent - fs.ascent;
        float top = centered ? centerY - (th + (sh > 0 ? lineGap + sh : 0f)) / 2f : centerY;
        c.drawText(t, 0, t.length(), x, top - ft.ascent, mTitle);
        if (sh > 0) c.drawText(s, 0, s.length(), x, top + th + lineGap - fs.ascent, mState);
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mGlass || super.verifyDrawable(who);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mLongFired = false;
                mPress.animateTo(1f);
                postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getX() < -20 * mDensity || e.getY() < -20 * mDensity
                        || e.getX() > getWidth() + 20 * mDensity || e.getY() > getHeight() + 20 * mDensity) {
                    removeCallbacks(mLongPress);
                    mPress.animateTo(0f);
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mLongPress);
                mPress.animateTo(0f);
                mPress.kick(-5f);
                if (!mLongFired && e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth()
                        && e.getY() <= getHeight()) {
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mLongPress);
                mPress.animateTo(0f);
                return true;
            default:
                return true;
        }
    }

    private void fireLongPress() {
        mLongFired = true;
        LoxyHaptics.longPress(this);
        if (mListener != null) mListener.onLongPress(this);
    }

    @Override
    public boolean performClick() {
        LoxyHaptics.tick(this);
        if (mListener != null) mListener.onTap(this);
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.ToggleButton");
        info.setCheckable(true);
        info.setChecked(mOn);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mLongPress);
        mPress.stop();
        mActive.stop();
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
