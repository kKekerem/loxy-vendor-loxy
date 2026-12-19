/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Toolbar item group (items 161.2 / 161.14): several actions sharing one liquid glass capsule, the way toolbars group
 * related actions (undo + redo, share + more). Items are glyphs or short words; glyphs and words are never mixed in
 * one group (reference rule).
 *
 * <ul>
 *   <li>Glyph items are 44 dp wide, word items hug their text with 14 dp on each side; the capsule is 44 dp tall.</li>
 *   <li>A lone item can be {@link #setProminent prominent}: the capsule becomes an accent-filled circle (the "done"
 *       check of sheets) with a contrast-correct glyph colour.</li>
 *   <li>Touch: the item under the finger gets a soft inner capsule and the glass swells a little (the material
 *       answers the finger); sliding along the group moves the highlight with a tick; release triggers the item.</li>
 *   <li>The listener receives the item's bounds in this view so a menu or popover can grow out of exactly that
 *       item.</li>
 * </ul>
 */
public class LoxyButtonGroup extends View {

    public interface OnItemListener {
        void onItem(LoxyButtonGroup group, int id, Rect itemBounds);
    }

    private static final class Item {
        final int id;
        final Drawable glyph;
        final CharSequence text;
        final CharSequence label;
        final RectF rect = new RectF();
        boolean enabled = true;

        Item(int id, Drawable glyph, CharSequence text, CharSequence label) {
            this.id = id;
            this.glyph = glyph;
            this.text = text;
            this.label = label;
        }
    }

    private final float mDensity;
    private final List<Item> mItems = new ArrayList<>();
    private final LoxyGlass.GlassDrawable mGlass;
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTmp = new RectF();
    private final LoxySpringValue mPress;
    private final LoxySpringValue mHighlightX;
    private LoxyGlass.Style mStyle;
    private OnItemListener mListener;
    private boolean mProminent;
    private int mAccent;
    private int mHot = -1;
    private int mShownHot = -1;

    public LoxyButtonGroup(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mAccent = LoxyDesign.accent(context);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCapsule();
        mGlass.setCallback(this);
        mText.setTextSize(17f * mDensity * getResources().getConfiguration().fontScale);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        mText.setTextAlign(Paint.Align.CENTER);
        mPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> {
            float k = 1f + 0.035f * Math.max(0f, Math.min(1.2f, v));
            setScaleX(k);
            setScaleY(k);
            invalidate();
        });
        mHighlightX = new LoxySpringValue(0f, LoxyMotion.INTERACTIVE, (v, vel, s) -> invalidate());
        setClickable(true);
        setFocusable(true);
    }

    /** Adds a glyph item; [label] is what accessibility announces. */
    public LoxyButtonGroup addGlyph(int id, Drawable glyph, CharSequence label) {
        mItems.add(new Item(id, glyph, null, label));
        updateDescription();
        requestLayout();
        return this;
    }

    /** Adds a word item ("Düzenle"). */
    public LoxyButtonGroup addText(int id, CharSequence text) {
        mItems.add(new Item(id, null, text, text));
        updateDescription();
        requestLayout();
        return this;
    }

    public void setItemEnabled(int id, boolean enabled) {
        for (Item it : mItems) if (it.id == id) it.enabled = enabled;
        invalidate();
    }

    /** A single item drawn as an accent-filled circle (primary action such as "done"). */
    public void setProminent(boolean prominent) {
        mProminent = prominent;
        invalidate();
    }

    public void setAccent(int color) {
        mAccent = color;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        invalidate();
    }

    public void setOnItemListener(OnItemListener l) {
        mListener = l;
    }

    private void updateDescription() {
        StringBuilder sb = new StringBuilder();
        for (Item it : mItems) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(it.label);
        }
        setContentDescription(sb);
    }

    private float itemWidth(Item it) {
        if (it.glyph != null) return 44f * mDensity;
        return mText.measureText(it.text, 0, it.text.length()) + 28f * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float w = 0f;
        for (Item it : mItems) w += itemWidth(it);
        int h = Math.round(44f * mDensity);
        setMeasuredDimension(resolveSize(Math.max(h, Math.round(w)), wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float total = 0f;
        for (Item it : mItems) total += itemWidth(it);
        float x = (getWidth() - total) / 2f;
        for (Item it : mItems) {
            float w = itemWidth(it);
            it.rect.set(x, 0f, x + w, getHeight());
            x += w;
        }
        if (mShownHot >= 0 && mShownHot < mItems.size()) mHighlightX.snapTo(mItems.get(mShownHot).rect.centerX());
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mItems.isEmpty()) return;
        float h = getHeight();
        float press = Math.max(0f, Math.min(1f, mPress.value()));
        RectF first = mItems.get(0).rect;
        RectF last = mItems.get(mItems.size() - 1).rect;
        boolean prominent = mProminent && mItems.size() == 1;
        if (prominent) {
            mFill.setColor(LoxyGlass.shade(mAccent, 0.10f * press));
            float r = h / 2f;
            c.drawCircle(first.centerX(), h / 2f, r, mFill);
        } else {
            mGlass.setBounds(Math.round(first.left), 0, Math.round(last.right), Math.round(h));
            mGlass.setPressed(press);
            mGlass.draw(c);
            if (mShownHot >= 0 && press > 0.01f && mItems.size() > 1) {
                Item hot = mItems.get(mShownHot);
                float hw = hot.rect.width() - 6f * mDensity;
                float cx = mHighlightX.value();
                mTmp.set(cx - hw / 2f, 3f * mDensity, cx + hw / 2f, h - 3f * mDensity);
                mFill.setColor(mStyle.dark ? 0x26FFFFFF : 0x1A000000);
                mFill.setAlpha(Math.round(mFill.getAlpha() * press));
                float rr = mTmp.height() / 2f;
                LoxySquircle.draw(c, mTmp, rr, mFill);
            }
        }
        int label = prominent ? LoxyColors.onColor(mAccent) : mStyle.labelPrimary();
        for (Item it : mItems) {
            int color = it.enabled ? label : LoxyGlass.withAlphaScale(label, 0.35f);
            if (it.glyph != null) {
                int s = Math.round(21f * mDensity);
                int cx = Math.round(it.rect.centerX());
                int cy = Math.round(h / 2f);
                it.glyph.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
                it.glyph.setTint(color);
                it.glyph.draw(c);
            } else {
                mText.setColor(color);
                Paint.FontMetrics fm = mText.getFontMetrics();
                CharSequence t = TextUtils.ellipsize(it.text, mText, it.rect.width(), TextUtils.TruncateAt.END);
                c.drawText(t, 0, t.length(), it.rect.centerX(), h / 2f - (fm.ascent + fm.descent) / 2f, mText);
            }
        }
    }

    private int itemAt(float x, float y) {
        float slop = 8f * mDensity;
        if (y < -slop || y > getHeight() + slop) return -1;
        for (int i = 0; i < mItems.size(); i++) {
            RectF r = mItems.get(i).rect;
            if (x >= r.left - (i == 0 ? slop : 0) && x <= r.right + (i == mItems.size() - 1 ? slop : 0)) return i;
        }
        return -1;
    }

    private void setHot(int i) {
        if (i == mHot) return;
        if (i >= 0 && mHot >= 0) LoxyHaptics.tick(this);
        mHot = i;
        if (i >= 0) {
            if (mShownHot < 0) mHighlightX.snapTo(mItems.get(i).rect.centerX());
            else mHighlightX.animateTo(mItems.get(i).rect.centerX());
            mShownHot = i;
            mPress.setSpring(LoxyMotion.PRESS_DOWN);
            mPress.animateTo(1f);
        } else {
            mPress.setSpring(LoxyMotion.SMOOTH);
            mPress.animateTo(0f);
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        int i = itemAt(e.getX(), e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                setHot(i >= 0 && mItems.get(i).enabled ? i : -1);
                return true;
            case MotionEvent.ACTION_UP:
                setHot(-1);
                if (i >= 0 && mItems.get(i).enabled) {
                    trigger(i);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                setHot(-1);
                return true;
            default:
                return true;
        }
    }

    private void trigger(int i) {
        Item it = mItems.get(i);
        LoxyHaptics.tick(this);
        playSoundEffect(android.view.SoundEffectConstants.CLICK);
        if (mListener != null) {
            Rect r = new Rect();
            it.rect.round(r);
            mListener.onItem(this, it.id, r);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.LinearLayout");
        for (int i = 0; i < mItems.size(); i++) {
            if (!mItems.get(i).enabled) continue;
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(0x7f010000 + i, mItems.get(i).label));
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        int i = action - 0x7f010000;
        if (i >= 0 && i < mItems.size() && mItems.get(i).enabled) {
            trigger(i);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mGlass || super.verifyDrawable(who);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPress.stop();
        mHighlightX.stop();
        super.onDetachedFromWindow();
    }
}
