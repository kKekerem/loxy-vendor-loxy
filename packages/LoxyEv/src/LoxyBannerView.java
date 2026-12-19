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
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;

/**
 * In-app banner drawn by hand (items 151 / 153): the glass capsule that drops in from the top for short feedback
 * ("Kopyalandı", "Ana ekran kaydedildi", "Wi-Fi'a bağlandı").
 *
 * <ul>
 *   <li>Drops from above the status bar with {@link LoxyMotion#BOUNCY} (a small bounce at the end), holds for its
 *       duration, then lifts away on {@link LoxyMotion#SMOOTH}.</li>
 *   <li>Swipe it up to dismiss early (follows the finger, rubber-bands downwards); a tap runs its action.</li>
 *   <li>Leading glyph, title and an optional subtitle; width fits the text up to the screen width minus gutters.</li>
 *   <li>Accessibility: announced politely; it stays while TalkBack focus is on it.</li>
 * </ul>
 */
public class LoxyBannerView extends View {

    private final float mDensity;
    private final LoxyGlass.GlassDrawable mGlass;
    private final LoxyGlass.Style mStyle;
    private final TextPaint mTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mY;
    private final LoxyMotion.Tracker mTracker = new LoxyMotion.Tracker();
    private final RectF mRect = new RectF();
    private CharSequence mTitleText = "";
    private CharSequence mSubText;
    private Drawable mIcon;
    private Runnable mAction;
    private long mDurationMs = 2600;
    private int mTopInset;
    private boolean mLeaving;
    private float mDownY;
    private float mDownPos;
    private boolean mDragging;
    private final int mTouchSlop;
    private final Runnable mAutoHide = this::hide;

    public LoxyBannerView(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCapsule();
        mGlass.setCallback(this);
        float fs = getResources().getConfiguration().fontScale;
        mTitle.setTextSize(15f * mDensity * fs);
        mTitle.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mSub.setTextSize(13f * mDensity * fs);
        mY = new LoxySpringValue(-200f * mDensity, LoxyMotion.BOUNCY, (v, vel, settled) -> {
            setTranslationY(v);
            if (settled && mLeaving) remove();
        });
        setClickable(true);
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    public LoxyBannerView title(CharSequence title) {
        mTitleText = title == null ? "" : title;
        setContentDescription(mTitleText);
        return this;
    }

    public LoxyBannerView subtitle(CharSequence subtitle) {
        mSubText = subtitle;
        return this;
    }

    public LoxyBannerView icon(Drawable icon) {
        mIcon = icon;
        return this;
    }

    public LoxyBannerView action(Runnable action) {
        mAction = action;
        return this;
    }

    public LoxyBannerView duration(long ms) {
        mDurationMs = ms;
        return this;
    }

    public void show(ViewGroup root) {
        WindowInsets wi = root.getRootWindowInsets();
        mTopInset = wi == null ? Math.round(24 * mDensity) : wi.getInsets(WindowInsets.Type.statusBars()).top;
        if (getParent() == null) {
            ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            root.addView(this, lp);
        }
        mLeaving = false;
        post(() -> {
            setX((((View) getParent()).getWidth() - getWidth()) / 2f);
            mY.snapTo(-getHeight() - mTopInset);
            mY.setSpring(LoxyMotion.BOUNCY);
            mY.animateTo(mTopInset + 6f * mDensity);
            sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT);
            postDelayed(mAutoHide, mDurationMs);
        });
    }

    public void hide() {
        if (mLeaving) return;
        if (isAccessibilityFocused()) {
            postDelayed(mAutoHide, 1500);
            return;
        }
        mLeaving = true;
        removeCallbacks(mAutoHide);
        mY.setSpring(LoxyMotion.SMOOTH);
        mY.animateTo(-getHeight() - mTopInset - 20f * mDensity);
    }

    private void remove() {
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) p.removeView(this);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int parentW = MeasureSpec.getSize(wSpec);
        int maxW = Math.max(1, Math.round((parentW > 0 ? parentW : 1080) - 32f * mDensity));
        float textW = Math.max(mTitle.measureText(mTitleText, 0, mTitleText.length()),
                TextUtils.isEmpty(mSubText) ? 0f : mSub.measureText(mSubText, 0, mSubText.length()));
        float iconW = mIcon == null ? 0f : 28f * mDensity + 10f * mDensity;
        int w = Math.min(maxW, Math.round(textW + iconW + 40f * mDensity));
        int h = Math.round((TextUtils.isEmpty(mSubText) ? 48f : 58f) * mDensity);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        mGlass.setBounds(0, 0, Math.round(w), Math.round(h));
        mGlass.draw(c);
        float x = 18f * mDensity;
        if (mIcon != null) {
            float s = 24f * mDensity;
            mIcon.setBounds(Math.round(x), Math.round(h / 2f - s / 2f), Math.round(x + s), Math.round(h / 2f + s / 2f));
            mIcon.setTint(mStyle.labelPrimary());
            mIcon.draw(c);
            x += s + 10f * mDensity;
        }
        float maxText = w - x - 18f * mDensity;
        mTitle.setColor(mStyle.labelPrimary());
        CharSequence t = TextUtils.ellipsize(mTitleText, mTitle, maxText, TextUtils.TruncateAt.END);
        Paint.FontMetrics ft = mTitle.getFontMetrics();
        if (TextUtils.isEmpty(mSubText)) {
            c.drawText(t, 0, t.length(), x, h / 2f - (ft.ascent + ft.descent) / 2f, mTitle);
        } else {
            c.drawText(t, 0, t.length(), x, h / 2f - 3f * mDensity, mTitle);
            mSub.setColor(mStyle.labelSecondary());
            CharSequence s = TextUtils.ellipsize(mSubText, mSub, maxText, TextUtils.TruncateAt.END);
            c.drawText(s, 0, s.length(), x, h / 2f + 15f * mDensity, mSub);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTracker.down(e);
                mDownY = e.getRawY();
                mDownPos = mY.value();
                mDragging = false;
                removeCallbacks(mAutoHide);
                return true;
            case MotionEvent.ACTION_MOVE: {
                mTracker.move(e);
                float dy = e.getRawY() - mDownY;
                if (!mDragging && Math.abs(dy) > mTouchSlop) mDragging = true;
                if (mDragging) {
                    float rest = mTopInset + 6f * mDensity;
                    float y = mDownPos + dy;
                    if (y > rest) y = rest + LoxyMotion.rubberBand(y - rest, getHeight());
                    mY.snapTo(y);
                    setTranslationY(y);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                mTracker.move(e);
                float vy = mTracker.velocity(8000f)[1];
                mTracker.recycle();
                if (mDragging) {
                    float rest = mTopInset + 6f * mDensity;
                    if (mY.value() < rest - getHeight() * 0.35f || vy < -600f * mDensity) {
                        mY.kick(vy);
                        hide();
                    } else {
                        mY.setSpring(LoxyMotion.BOUNCY);
                        mY.animateTo(rest);
                        postDelayed(mAutoHide, mDurationMs);
                    }
                } else {
                    if (mAction != null) mAction.run();
                    hide();
                    performClick();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mTracker.recycle();
                mY.animateTo(mTopInset + 6f * mDensity);
                postDelayed(mAutoHide, mDurationMs);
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
    protected boolean verifyDrawable(Drawable who) {
        return who == mGlass || super.verifyDrawable(who);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mAutoHide);
        mY.stop();
        mTracker.recycle();
        super.onDetachedFromWindow();
    }
}
