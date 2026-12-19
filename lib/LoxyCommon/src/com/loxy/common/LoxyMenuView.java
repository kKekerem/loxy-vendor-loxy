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
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Context / pull-down menu drawn by hand (items 151 / 153): the glass card that grows out of the element that opened
 * it (long press on an icon, the Home Screen "Düzenle" button, a toolbar button).
 *
 * <ul>
 *   <li>Rows with title, optional subtitle, trailing glyph, a checkmark state, destructive (red) and disabled rows;
 *       groups separated by a thick divider; an optional small header.</li>
 *   <li>Opens from the anchor point: scale from about 0.25 and fade on {@link LoxyMotion#MENU}, so the card looks like
 *       it is pulled out of the source; closes back into it.</li>
 *   <li>Placement: below the anchor if it fits, else above; kept inside the screen with a 12 dp margin; aligned to the
 *       anchor's leading or trailing edge, whichever leaves more room.</li>
 *   <li>Drag to choose: the finger that opened the menu (or any touch) can slide over the rows; the row under the
 *       finger lights up with a tick on every change and is chosen on release, like the reference system.</li>
 *   <li>Taps outside close it. Accessibility: each row is announced; TalkBack can activate rows.</li>
 * </ul>
 */
public class LoxyMenuView extends FrameLayout {

    /** One row. */
    public static final class Item {
        public final int id;
        public final CharSequence title;
        public CharSequence subtitle;
        public Drawable icon;
        public boolean checked;
        public boolean destructive;
        public boolean enabled = true;
        /** True: a group divider is drawn above this row. */
        public boolean groupStart;

        public Item(int id, CharSequence title) {
            this.id = id;
            this.title = title;
        }

        public Item icon(Drawable d) {
            icon = d;
            return this;
        }

        public Item subtitle(CharSequence s) {
            subtitle = s;
            return this;
        }

        public Item checked(boolean c) {
            checked = c;
            return this;
        }

        public Item destructive() {
            destructive = true;
            return this;
        }

        public Item disabled() {
            enabled = false;
            return this;
        }

        public Item newGroup() {
            groupStart = true;
            return this;
        }
    }

    public interface OnItemListener {
        void onItem(LoxyMenuView menu, Item item);
    }

    private static final int RED = 0xFFFF3B30;

    private final float mDensity;
    private final List<Item> mItems = new ArrayList<>();
    private final Panel mPanel;
    private final LoxySpringValue mOpen;
    private OnItemListener mListener;
    private CharSequence mHeader;
    private final Rect mAnchor = new Rect();
    private boolean mClosing;
    private Runnable mAfterClose;

    public LoxyMenuView(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mPanel = new Panel(context);
        addView(mPanel, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mOpen = new LoxySpringValue(0f, LoxyMotion.MENU, (v, vel, settled) -> {
            applyOpen(v);
            if (settled && mClosing) finishClose();
        });
        setClickable(true);
    }

    public LoxyMenuView setHeader(CharSequence header) {
        mHeader = header;
        mPanel.requestLayout();
        return this;
    }

    public LoxyMenuView add(Item item) {
        mItems.add(item);
        mPanel.requestLayout();
        return this;
    }

    public LoxyMenuView setOnItemListener(OnItemListener l) {
        mListener = l;
        return this;
    }

    /** Opens the menu in [root] from [anchor] (screen-space bounds are converted to the root). */
    public void show(ViewGroup root, View anchor) {
        int[] a = new int[2];
        int[] r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        mAnchor.set(a[0] - r[0], a[1] - r[1], a[0] - r[0] + anchor.getWidth(), a[1] - r[1] + anchor.getHeight());
        showAt(root, mAnchor);
    }

    /** Opens the menu in [root] from a rectangle in the root's coordinates. */
    public void showAt(ViewGroup root, Rect anchorInRoot) {
        mAnchor.set(anchorInRoot);
        if (getParent() == null) {
            root.addView(this, new ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        mClosing = false;
        mOpen.snapTo(0f);
        applyOpen(0f);
        post(() -> {
            place();
            mOpen.setSpring(LoxyMotion.MENU);
            mOpen.animateTo(1f);
            mPanel.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        });
    }

    public void dismiss() {
        dismiss(null);
    }

    private void dismiss(Runnable after) {
        if (mClosing) return;
        mClosing = true;
        mAfterClose = after;
        mOpen.setSpring(LoxyMotion.SNAPPY);
        mOpen.animateTo(0f);
    }

    private void finishClose() {
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) p.removeView(this);
        Runnable r = mAfterClose;
        mAfterClose = null;
        if (r != null) r.run();
    }

    // ------------------------------------------------------------------ placement

    private void place() {
        float margin = 12f * mDensity;
        float gap = 8f * mDensity;
        int w = mPanel.getMeasuredWidth();
        int h = mPanel.getMeasuredHeight();
        float below = getHeight() - mAnchor.bottom - gap - margin;
        boolean down = below >= h || mAnchor.top - gap - margin < h && below >= mAnchor.top;
        float top = down ? mAnchor.bottom + gap : mAnchor.top - gap - h;
        top = Math.max(margin, Math.min(getHeight() - margin - h, top));
        boolean alignLeft = mAnchor.centerX() < getWidth() / 2f;
        float left = alignLeft ? mAnchor.left : mAnchor.right - w;
        left = Math.max(margin, Math.min(getWidth() - margin - w, left));
        mPanel.setX(left);
        mPanel.setY(top);
        // grow from the point of the anchor nearest to the panel
        float px = Math.max(0f, Math.min(w, mAnchor.centerX() - left));
        float py = down ? 0f : h;
        mPanel.setPivotX(px);
        mPanel.setPivotY(py);
    }

    private void applyOpen(float v) {
        float s = 0.25f + 0.75f * v;
        mPanel.setScaleX(s);
        mPanel.setScaleY(s);
        mPanel.setAlpha(Math.max(0f, Math.min(1f, v * 1.6f)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) dismiss();
        return true;
    }

    /** Lets the touch that opened the menu (still down on the anchor) slide into it. */
    public boolean forwardTouch(MotionEvent screenEvent) {
        MotionEvent e = MotionEvent.obtain(screenEvent);
        int[] p = new int[2];
        mPanel.getLocationOnScreen(p);
        e.setLocation(screenEvent.getRawX() - p[0], screenEvent.getRawY() - p[1]);
        boolean r = mPanel.trackFinger(e);
        e.recycle();
        return r;
    }

    // ------------------------------------------------------------------ the card

    private final class Panel extends View {

        /** 215e-6l: the menu panel is the system glass of the "menu" place when it is on. */
        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LoxyGlass.systemGlass(this, mGlass, "menu");
        }

        private final LoxyGlass.GlassDrawable mGlass;
        private final LoxyGlass.Style mStyle;
        private final TextPaint mTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mHead = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHi = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRow = new RectF();
        private float[] mTops = new float[0];
        private float[] mHeights = new float[0];
        private int mHot = -1;
        private final LoxySpringValue mHotAlpha;

        Panel(Context context) {
            super(context);
            mStyle = LoxyGlass.style(context, LoxyGlass.THICK);
            mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
            mGlass.setRounded(26f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
            mGlass.setCallback(this);
            setBackground(null);
            float fs = getResources().getConfiguration().fontScale;
            mTitle.setTextSize(17f * mDensity * fs);
            mSub.setTextSize(13f * mDensity * fs);
            mHead.setTextSize(13f * mDensity * fs);
            mTitle.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
            mHotAlpha = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, s) -> invalidate());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setElevation(0f);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = Math.round(250f * mDensity);
            float y = 0f;
            int n = mItems.size();
            mTops = new float[n];
            mHeights = new float[n];
            if (!TextUtils.isEmpty(mHeader)) y += 34f * mDensity;
            for (int i = 0; i < n; i++) {
                Item it = mItems.get(i);
                if (it.groupStart && i > 0) y += 8f * mDensity;
                mTops[i] = y;
                mHeights[i] = (TextUtils.isEmpty(it.subtitle) ? 44f : 58f) * mDensity;
                y += mHeights[i];
            }
            setMeasuredDimension(w, Math.round(y));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            mGlass.setBounds(0, 0, getWidth(), getHeight());
            mGlass.draw(c);
            float pad = 16f * mDensity;
            if (!TextUtils.isEmpty(mHeader)) {
                mHead.setColor(mStyle.labelSecondary());
                CharSequence h = TextUtils.ellipsize(mHeader, mHead, w - 2 * pad, TextUtils.TruncateAt.END);
                c.drawText(h, 0, h.length(), pad, 22f * mDensity, mHead);
            }
            for (int i = 0; i < mItems.size(); i++) {
                Item it = mItems.get(i);
                float top = mTops[i];
                float hgt = mHeights[i];
                if (it.groupStart && i > 0) {
                    mLine.setColor(mStyle.dark ? 0x40000000 : 0x14000000);
                    c.drawRect(0f, top - 8f * mDensity, w, top, mLine);
                } else if (i > 0) {
                    mLine.setColor(mStyle.separator());
                    c.drawRect(pad, top, w, top + Math.max(1f, 0.5f * mDensity), mLine);
                }
                if (i == mHot && it.enabled) {
                    mHi.setColor(mStyle.dark ? 0x26FFFFFF : 0x1A000000);
                    mHi.setAlpha(Math.round(mHi.getAlpha() * Math.min(1f, mHotAlpha.value())));
                    mRow.set(0f, top, w, top + hgt);
                    c.drawRect(mRow, mHi);
                }
                int color = it.destructive ? RED : mStyle.labelPrimary();
                float alpha = it.enabled ? 1f : 0.35f;
                float textLeft = pad + (anyChecked() ? 26f * mDensity : 0f);
                if (it.checked) {
                    drawCheck(c, pad + 8f * mDensity, top + hgt / 2f, color, alpha);
                }
                float maxText = w - textLeft - pad - (it.icon != null ? 34f * mDensity : 0f);
                mTitle.setColor(color);
                mTitle.setAlpha(Math.round(mTitle.getAlpha() * alpha));
                CharSequence t = TextUtils.ellipsize(it.title, mTitle, maxText, TextUtils.TruncateAt.END);
                Paint.FontMetrics fm = mTitle.getFontMetrics();
                if (TextUtils.isEmpty(it.subtitle)) {
                    c.drawText(t, 0, t.length(), textLeft, top + hgt / 2f - (fm.ascent + fm.descent) / 2f, mTitle);
                } else {
                    c.drawText(t, 0, t.length(), textLeft, top + 24f * mDensity, mTitle);
                    mSub.setColor(mStyle.labelSecondary());
                    mSub.setAlpha(Math.round(mSub.getAlpha() * alpha));
                    CharSequence s = TextUtils.ellipsize(it.subtitle, mSub, maxText, TextUtils.TruncateAt.END);
                    c.drawText(s, 0, s.length(), textLeft, top + 44f * mDensity, mSub);
                }
                if (it.icon != null) {
                    int s = Math.round(20f * mDensity);
                    int r = Math.round(w - pad);
                    int cy = Math.round(top + hgt / 2f);
                    it.icon.setBounds(r - s, cy - s / 2, r, cy + s / 2);
                    it.icon.setTint(color);
                    it.icon.setAlpha(Math.round(255 * alpha));
                    it.icon.draw(c);
                }
            }
        }

        private boolean anyChecked() {
            for (Item it : mItems) if (it.checked) return true;
            return false;
        }

        private void drawCheck(Canvas c, float cx, float cy, int color, float alpha) {
            mLine.setColor(color);
            mLine.setAlpha(Math.round(255 * alpha));
            mLine.setStyle(Paint.Style.STROKE);
            mLine.setStrokeWidth(2f * mDensity);
            mLine.setStrokeCap(Paint.Cap.ROUND);
            mLine.setStrokeJoin(Paint.Join.ROUND);
            float s = 5f * mDensity;
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(cx - s, cy);
            p.lineTo(cx - s * 0.3f, cy + s * 0.75f);
            p.lineTo(cx + s * 1.1f, cy - s * 0.9f);
            c.drawPath(p, mLine);
            mLine.setStyle(Paint.Style.FILL);
        }

        private int rowAt(float y) {
            for (int i = 0; i < mTops.length; i++) {
                if (y >= mTops[i] && y < mTops[i] + mHeights[i]) return i;
            }
            return -1;
        }

        boolean trackFinger(MotionEvent e) {
            int row = (e.getX() >= 0 && e.getX() <= getWidth()) ? rowAt(e.getY()) : -1;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (row != mHot) {
                        mHot = row;
                        if (row >= 0 && mItems.get(row).enabled) {
                            LoxyHaptics.tick(this);
                            mHotAlpha.snapTo(0.4f);
                            mHotAlpha.animateTo(1f);
                        }
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (row >= 0) choose(row);
                    else if (mHot != -1) {
                        mHot = -1;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    mHot = -1;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private void choose(int row) {
            Item it = mItems.get(row);
            if (!it.enabled) {
                LoxyHaptics.reject(this);
                return;
            }
            mHot = row;
            invalidate();
            dismiss(() -> {
                if (mListener != null) mListener.onItem(LoxyMenuView.this, it);
            });
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            return trackFinger(e);
        }

        @Override
        protected boolean verifyDrawable(Drawable who) {
            return who == mGlass || super.verifyDrawable(who);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.ListView");
            StringBuilder sb = new StringBuilder();
            for (Item it : mItems) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(it.title);
            }
            info.setContentDescription(sb);
        }

        @Override
        protected void onDetachedFromWindow() {
            mHotAlpha.stop();
            super.onDetachedFromWindow();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mOpen.stop();
        super.onDetachedFromWindow();
    }
}
