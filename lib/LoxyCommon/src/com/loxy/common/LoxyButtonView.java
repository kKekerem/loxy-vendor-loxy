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
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Button drawn by hand (item 151). Styles:
 * <ul>
 *   <li>{@link #FILLED}: accent capsule, white label (primary action, e.g. "Bitti").</li>
 *   <li>{@link #TINTED}: accent at low strength with an accent label.</li>
 *   <li>{@link #GLASS}: liquid glass with a vibrant label (floating actions, toolbar buttons).</li>
 *   <li>{@link #PLAIN}: label only (secondary action, e.g. "Şimdi değil").</li>
 *   <li>{@link #DESTRUCTIVE}: red label on a glass or tinted base.</li>
 * </ul>
 * Shape is a capsule by default, a circle when it has an icon and no text, or a rounded superellipse.
 * Press: the button sinks to 96 % on a stiff spring and brightens; release springs back with a little overshoot.
 */
public class LoxyButtonView extends View {

    /** 215e-6l: glass buttons are the system glass of the "dugme" place when it is on (filled/tinted/plain never). */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSystemGlass();
    }

    private void updateSystemGlass() {
        LoxyGlass.systemGlass(this, mGlass, mKind == GLASS || mKind == DESTRUCTIVE ? "dugme" : null);
    }


    public static final int FILLED = 0;
    public static final int TINTED = 1;
    public static final int GLASS = 2;
    public static final int PLAIN = 3;
    public static final int DESTRUCTIVE = 4;

    public static final int DESTRUCTIVE_RED = 0xFFFF3B30;

    private final float mDensity;
    private final LoxySpringValue mPress;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LoxyGlass.GlassDrawable mGlass;
    private LoxyGlass.Style mStyle;
    private int mKind = FILLED;
    private CharSequence mLabel = "";
    private Drawable mIcon;
    private int mAccent;
    private float mRadius = -1f;

    public LoxyButtonView(Context context) {
        this(context, null);
    }

    public LoxyButtonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mAccent = LoxyDesign.accent(context);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCapsule();
        mGlass.setCallback(this);
        mPress = new LoxySpringValue(0f, LoxySprings.PRESS, (v, vel, settled) -> {
            // Press feel per kind (item 157): glass bulges outwards and glows like a drop of liquid under the finger,
            // solid buttons sink a little, plain text buttons only dim (no scale).
            float p = Math.max(0f, Math.min(1.2f, v));
            float s;
            switch (mKind) {
                case GLASS:
                case DESTRUCTIVE:
                    s = 1f + 0.06f * p;
                    break;
                case PLAIN:
                    s = 1f;
                    break;
                default:
                    s = 1f - 0.035f * p;
                    break;
            }
            setScaleX(s);
            setScaleY(s);
            invalidate();
        });
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mText.setTextSize(LoxyDesign.TYPE_BUTTON * mDensity * getResources().getConfiguration().fontScale);
        setClickable(true);
        setFocusable(true);
    }

    public void setKind(int kind) {
        mKind = kind;
        if (isAttachedToWindow()) updateSystemGlass();
        invalidate();
    }

    public void setLabel(CharSequence label) {
        mLabel = label == null ? "" : label;
        setContentDescription(mLabel);
        requestLayout();
        invalidate();
    }

    public void setIcon(Drawable icon) {
        mIcon = icon;
        requestLayout();
        invalidate();
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    public void setTextSizeSp(float sp) {
        mText.setTextSize(sp * mDensity * getResources().getConfiguration().fontScale);
        requestLayout();
    }

    /** Corner radius in px; negative = capsule (circle for an icon-only button). */
    public void setCornerRadius(float px) {
        mRadius = px;
        if (px >= 0f) mGlass.setRounded(px, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
        else mGlass.setCapsule();
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float textW = TextUtils.isEmpty(mLabel) ? 0f : mText.measureText(mLabel, 0, mLabel.length());
        float iconW = mIcon == null ? 0f : LoxyDesign.ICON_BUTTON * mDensity + (textW > 0 ? 8f * mDensity : 0f);
        int h = Math.round(LoxyDesign.BUTTON_HEIGHT * mDensity);
        int w = textW == 0f && mIcon != null ? h : Math.round(textW + iconW + 40f * mDensity);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        float alpha = isEnabled() ? 1f : 0.4f;
        float radius = mRadius >= 0f ? mRadius : h / 2f;
        mRect.set(0f, 0f, w, h);
        int label;
        switch (mKind) {
            case FILLED:
                mFill.setColor(LoxyGlass.shade(mAccent, 0.10f * press));
                mFill.setAlpha(Math.round(255 * alpha));
                LoxyEdge.body(c, mRect, radius, mFill, mDensity);
                label = LoxyColors.onColor(mAccent);
                break;
            case TINTED:
                mFill.setColor(LoxyGlass.withAlphaScale(mAccent, 0.16f + 0.08f * press));
                LoxyEdge.body(c, mRect, radius, mFill, mDensity);
                label = mAccent;
                break;
            case GLASS:
            case DESTRUCTIVE:
                mGlass.setBounds(0, 0, Math.round(w), Math.round(h));
                mGlass.setPressed(press);
                mGlass.setAlpha(Math.round(255 * alpha));
                mGlass.draw(c);
                label = mKind == DESTRUCTIVE ? DESTRUCTIVE_RED : mStyle.labelPrimary();
                break;
            case PLAIN:
            default:
                // plain buttons: the label dims while held (the reference highlight), nothing else moves
                label = mAccent;
                alpha *= 1f - 0.68f * press;
                break;
        }
        mText.setColor(label);
        mText.setAlpha(Math.round(Color.alpha(label) * alpha));
        float textW = TextUtils.isEmpty(mLabel) ? 0f : mText.measureText(mLabel, 0, mLabel.length());
        float iconS = LoxyDesign.ICON_BUTTON * mDensity;
        float gap = textW > 0 && mIcon != null ? 8f * mDensity : 0f;
        float total = textW + (mIcon == null ? 0f : iconS) + gap;
        float x = (w - total) / 2f;
        if (mIcon != null) {
            mIcon.setBounds(Math.round(x), Math.round((h - iconS) / 2f), Math.round(x + iconS),
                    Math.round((h + iconS) / 2f));
            mIcon.setTint(mText.getColor());
            mIcon.draw(c);
            x += iconS + gap;
        }
        if (textW > 0f) {
            Paint.FontMetrics fm = mText.getFontMetrics();
            c.drawText(mLabel, 0, mLabel.length(), x + textW / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, mText);
        }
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
                mPress.animateTo(1f);
                break;
            case MotionEvent.ACTION_MOVE:
                boolean inside = e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight();
                mPress.animateTo(inside ? 1f : 0f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mPress.animateTo(0f);
                mPress.kick(-6f);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }

    @Override
    protected void onDetachedFromWindow() {
        mPress.stop();
        super.onDetachedFromWindow();
    }
}
