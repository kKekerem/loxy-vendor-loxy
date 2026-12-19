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
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating tab bar in liquid glass, drawn by hand (items 151 / 153; the tab bar of the reference system since its
 * glass redesign).
 *
 * <ul>
 *   <li>A capsule of liquid glass floating above the bottom edge; each tab is a glyph over a short label.</li>
 *   <li>The selected tab sits under a glass lens that slides and stretches between tabs on a spring: while it travels
 *       it widens towards its destination and narrows again on arrival (a liquid drop moving).</li>
 *   <li>Scrubbing: press and slide along the bar, the lens follows the finger, every tab it crosses ticks, release
 *       selects the tab under it.</li>
 *   <li>{@link #setMinimized}: when content scrolls down the bar shrinks to a compact capsule that shows only the
 *       selected tab (tapping it expands the bar again); scrolling up brings it back.</li>
 *   <li>Optional accessory button (e.g. search) as a separate glass circle at the trailing end.</li>
 *   <li>Accessibility: exposed as a tab list with selected state; TalkBack activates tabs.</li>
 * </ul>
 */
public class LoxyTabBarView extends View {

    public interface OnTabListener {
        void onTabSelected(LoxyTabBarView bar, int index, boolean fromUser);

        default void onTabReselected(LoxyTabBarView bar, int index) { }

        default void onAccessory(LoxyTabBarView bar) { }
    }

    private static final class Tab {
        final CharSequence label;
        final Drawable icon;

        Tab(CharSequence label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private final float mDensity;
    private final List<Tab> mTabs = new ArrayList<>();
    private final LoxyGlass.GlassDrawable mBar;
    private final LoxyGlass.GlassDrawable mLens;
    private final LoxyGlass.GlassDrawable mAccessoryGlass;
    private final LoxySpringValue mLensPos;   // in tab units (0 .. n-1)
    private final LoxySpringValue mLensPress;
    private final LoxySpringValue mMini;      // 0 expanded .. 1 minimized
    private final TextPaint mLabel = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private LoxyGlass.Style mStyle;
    private OnTabListener mListener;
    private Drawable mAccessory;
    private int mSelected;
    private int mAccent;
    private boolean mScrubbing;
    private int mPressedTab = -1;
    private float mLastLensTarget;

    public LoxyTabBarView(Context context) {
        this(context, null);
    }

    public LoxyTabBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mAccent = LoxyDesign.accent(context);
        mBar = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mBar.setCapsule();
        mBar.setCallback(this);
        mLens = new LoxyGlass.GlassDrawable(LoxyGlass.style(LoxyGlass.CLEAR, mStyle.dark, 40, false, 0), mDensity);
        mLens.setCapsule();
        mLens.setShadowEnabled(false);
        mLens.setCallback(this);
        mAccessoryGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mAccessoryGlass.setCircle();
        mAccessoryGlass.setCallback(this);
        mLensPos = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, s) -> invalidate());
        mLensPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> invalidate());
        mMini = new LoxySpringValue(0f, LoxyMotion.SHEET, (v, vel, s) -> invalidate());
        mLabel.setTextAlign(Paint.Align.CENTER);
        mLabel.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        mLabel.setTextSize(10.5f * mDensity * getResources().getConfiguration().fontScale);
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API

    public LoxyTabBarView addTab(CharSequence label, Drawable icon) {
        mTabs.add(new Tab(label, icon));
        requestLayout();
        invalidate();
        return this;
    }

    public void setAccessory(Drawable icon) {
        mAccessory = icon;
        invalidate();
    }

    public void setOnTabListener(OnTabListener l) {
        mListener = l;
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mBar.setStyle(style);
        mAccessoryGlass.setStyle(style);
        invalidate();
    }

    public int getSelected() {
        return mSelected;
    }

    public void setSelected(int index, boolean animate) {
        select(index, animate, false);
    }

    /** Shrinks the bar to the selected tab only (content scrolled down) or expands it again. */
    public void setMinimized(boolean minimized) {
        mMini.animateTo(minimized ? 1f : 0f);
    }

    public boolean isMinimized() {
        return mMini.value() > 0.5f;
    }

    private void select(int index, boolean animate, boolean fromUser) {
        if (mTabs.isEmpty()) return;
        int i = Math.max(0, Math.min(mTabs.size() - 1, index));
        boolean changed = i != mSelected;
        if (!changed && fromUser && mListener != null) mListener.onTabReselected(this, i);
        mSelected = i;
        mLastLensTarget = i;
        if (animate) mLensPos.animateTo(i);
        else mLensPos.snapTo(i);
        if (changed) {
            if (fromUser) LoxyHaptics.tick(this);
            if (mListener != null) mListener.onTabSelected(this, i, fromUser);
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
        invalidate();
    }

    // ------------------------------------------------------------------ geometry

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(Math.round(360 * mDensity), wSpec);
        int h = resolveSize(Math.round(62 * mDensity), hSpec);
        setMeasuredDimension(w, h);
    }

    private float accessoryWidth() {
        return mAccessory == null ? 0f : getHeight() + 10f * mDensity;
    }

    /** Bar rectangle for the current minimize amount. */
    private void barRect(RectF out) {
        float h = getHeight();
        float full = getWidth() - accessoryWidth();
        float mini = Math.min(full, h * 1.25f);
        float m = Math.max(0f, Math.min(1f, mMini.value()));
        float w = LoxyMotion.lerp(full, mini, m);
        out.set(0f, 0f, w, h);
    }

    private float tabWidth(RectF bar) {
        return bar.width() / Math.max(1, mTabs.size());
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mTabs.isEmpty()) return;
        barRect(mRect);
        float h = mRect.height();
        float m = Math.max(0f, Math.min(1f, mMini.value()));
        mBar.setBounds(Math.round(mRect.left), Math.round(mRect.top), Math.round(mRect.right),
                Math.round(mRect.bottom));
        mBar.draw(c);

        int n = mTabs.size();
        float tw = tabWidth(mRect);
        float inset = 4f * mDensity;
        if (m < 0.98f) {
            // lens: stretches while travelling (difference between spring value and its target)
            float pos = mLensPos.value();
            float travel = Math.abs(mLastLensTarget - pos);
            float stretch = Math.min(0.6f, travel) * tw;
            float press = Math.max(0f, Math.min(1f, mLensPress.value()));
            float cx = mRect.left + tw * (pos + 0.5f);
            float lw = tw - 2 * inset + stretch + press * 6f * mDensity;
            float lh = h - 2 * inset + press * 4f * mDensity;
            int alpha = Math.round(255 * (1f - m));
            mLens.setBounds(Math.round(cx - lw / 2f), Math.round(h / 2f - lh / 2f), Math.round(cx + lw / 2f),
                    Math.round(h / 2f + lh / 2f));
            mLens.setAlpha(alpha);
            mLens.setPressed(press);
            mLens.draw(c);
            for (int i = 0; i < n; i++) {
                float near = Math.max(0f, 1f - Math.abs(pos - i));
                drawTab(c, mTabs.get(i), mRect.left + tw * i, tw, h, near, 1f - m);
            }
        }
        if (m > 0.02f) {
            // minimized: only the selected tab, centred in the shrunken capsule
            drawTab(c, mTabs.get(mSelected), mRect.left, mRect.width(), h, 1f, m);
        }
        if (mAccessory != null) {
            float d = h;
            float left = getWidth() - d;
            mAccessoryGlass.setBounds(Math.round(left), 0, Math.round(left + d), Math.round(d));
            mAccessoryGlass.draw(c);
            int s = Math.round(22 * mDensity);
            mAccessory.setBounds(Math.round(left + d / 2f - s / 2f), Math.round(d / 2f - s / 2f),
                    Math.round(left + d / 2f + s / 2f), Math.round(d / 2f + s / 2f));
            mAccessory.setTint(mStyle.labelPrimary());
            mAccessory.draw(c);
        }
    }

    private void drawTab(Canvas c, Tab tab, float left, float width, float h, float selectedness, float alpha) {
        int base = mStyle.labelPrimary();
        int color = blend(base, mAccent, selectedness);
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        float cx = left + width / 2f;
        boolean hasLabel = !TextUtils.isEmpty(tab.label);
        float iconS = 24f * mDensity;
        float iconCy = hasLabel ? h / 2f - 7f * mDensity : h / 2f;
        if (tab.icon != null) {
            tab.icon.setBounds(Math.round(cx - iconS / 2f), Math.round(iconCy - iconS / 2f),
                    Math.round(cx + iconS / 2f), Math.round(iconCy + iconS / 2f));
            tab.icon.setTint(color);
            tab.icon.setAlpha(a);
            tab.icon.draw(c);
        }
        if (hasLabel) {
            mLabel.setColor(color);
            mLabel.setAlpha(Math.round(Color2.alpha(color) * (a / 255f)));
            CharSequence t = TextUtils.ellipsize(tab.label, mLabel, width - 6f * mDensity, TextUtils.TruncateAt.END);
            c.drawText(t, 0, t.length(), cx, h / 2f + 15f * mDensity, mLabel);
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mBar || who == mLens || who == mAccessoryGlass || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ touch

    private int tabAt(float x) {
        barRect(mRect);
        if (x < mRect.left || x > mRect.right) return -1;
        return (int) Math.max(0, Math.min(mTabs.size() - 1, Math.floor((x - mRect.left) / tabWidth(mRect))));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mTabs.isEmpty()) return false;
        barRect(mRect);
        boolean onAccessory = mAccessory != null && e.getX() > getWidth() - getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (onAccessory) {
                    mPressedTab = -2;
                    return true;
                }
                if (isMinimized()) {
                    mPressedTab = -3;
                    return true;
                }
                mPressedTab = tabAt(e.getX());
                mScrubbing = mPressedTab == mSelected;
                mLensPress.setSpring(LoxyMotion.PRESS_DOWN);
                mLensPress.animateTo(1f);
                if (mScrubbing) {
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mScrubbing) {
                    float tw = tabWidth(mRect);
                    float pos = Math.max(0f, Math.min(mTabs.size() - 1, (e.getX() - mRect.left) / tw - 0.5f));
                    mLensPos.snapTo(pos);
                    mLastLensTarget = pos;
                    int near = Math.round(pos);
                    if (near != mPressedTab) {
                        mPressedTab = near;
                        LoxyHaptics.tick(this);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                mLensPress.setSpring(LoxyMotion.PRESS_UP);
                mLensPress.animateTo(0f);
                if (mPressedTab == -2) {
                    if (onAccessory && mListener != null) mListener.onAccessory(this);
                } else if (mPressedTab == -3) {
                    setMinimized(false);
                } else if (mScrubbing) {
                    select(mPressedTab, true, true);
                    mLensPos.animateTo(mSelected);
                } else {
                    int t = tabAt(e.getX());
                    if (t >= 0) select(t, true, true);
                }
                mScrubbing = false;
                mPressedTab = -1;
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                mLensPress.animateTo(0f);
                mLensPos.animateTo(mSelected);
                mScrubbing = false;
                mPressedTab = -1;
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
        info.setClassName("android.widget.TabWidget");
        if (mSelected < mTabs.size() && mTabs.get(mSelected).label != null) {
            info.setStateDescription(mTabs.get(mSelected).label);
        }
        info.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(1, mTabs.size(), false));
    }

    @Override
    protected void onDetachedFromWindow() {
        mLensPos.stop();
        mLensPress.stop();
        mMini.stop();
        super.onDetachedFromWindow();
    }

    private static int blend(int a, int b, float t) {
        float u = 1f - t;
        return Color2.argb(Math.round(Color2.alpha(a) * u + Color2.alpha(b) * t),
                Math.round(Color2.red(a) * u + Color2.red(b) * t),
                Math.round(Color2.green(a) * u + Color2.green(b) * t),
                Math.round(Color2.blue(a) * u + Color2.blue(b) * t));
    }

    /** android.graphics.Color, aliased to keep the drawing code short. */
    private static final class Color2 {
        static int alpha(int c) {
            return c >>> 24;
        }

        static int red(int c) {
            return (c >> 16) & 0xFF;
        }

        static int green(int c) {
            return (c >> 8) & 0xFF;
        }

        static int blue(int c) {
            return c & 0xFF;
        }

        static int argb(int a, int r, int g, int b) {
            return (a << 24) | (r << 16) | (g << 8) | b;
        }
    }
}
