/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Alert drawn by hand (items 151 / 153 / 160.3 / 161.10), in the current reference look.
 *
 * <ul>
 *   <li>A floating glass card with large G2 corners (34 dp) and a soft shadow; title (17 sp semibold) and message
 *       (15 sp, secondary) are left aligned.</li>
 *   <li>Buttons are capsules inside the card: side by side when two fit, otherwise stacked full width.
 *       {@link #STYLE_PRIMARY} (or the last default button) is filled with the accent; cancel and default buttons are
 *       grey capsules; destructive ones are grey capsules with a red label.</li>
 *   <li>Appears with a scale from 1.12 to 1 and a fade on {@link LoxyMotion#SNAPPY} behind a dim scrim; leaves with a
 *       quick fade.</li>
 *   <li>Drag-through: press one button, slide to another, release chooses; the capsule under the finger darkens and
 *       ticks on each change.</li>
 *   <li>Accessibility announces title and message and offers each button as an action; back chooses the cancel
 *       button when there is one.</li>
 * </ul>
 */
public class LoxyAlertView extends FrameLayout {

    public static final int STYLE_DEFAULT = 0;
    public static final int STYLE_CANCEL = 1;
    public static final int STYLE_DESTRUCTIVE = 2;
    /** The preferred action: accent-filled capsule. */
    public static final int STYLE_PRIMARY = 3;

    public interface OnButtonListener {
        void onButton(LoxyAlertView alert, int index);
    }

    private static final class Button {
        final CharSequence label;
        final int style;

        Button(CharSequence label, int style) {
            this.label = label;
            this.style = style;
        }
    }

    private final float mDensity;
    private final Card mCard;
    private final LoxySpringValue mShow;
    private final Paint mScrim = new Paint();
    private final List<Button> mButtons = new ArrayList<>();
    private CharSequence mTitle = "";
    private CharSequence mMessage = "";
    private OnButtonListener mListener;
    private boolean mClosing;
    private int mChosen = -1;

    public LoxyAlertView(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mCard = new Card(context);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        addView(mCard, new LayoutParams(Math.min(Math.round(300 * mDensity), screenW - Math.round(56 * mDensity)),
                LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
        mShow = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, settled) -> {
            apply(v);
            if (settled && mClosing) finish();
        });
        setWillNotDraw(false);
        setClickable(true);
    }

    public LoxyAlertView title(CharSequence title) {
        mTitle = title == null ? "" : title;
        return this;
    }

    public LoxyAlertView message(CharSequence message) {
        mMessage = message == null ? "" : message;
        return this;
    }

    public LoxyAlertView button(CharSequence label, int style) {
        mButtons.add(new Button(label, style));
        return this;
    }

    public LoxyAlertView onButton(OnButtonListener l) {
        mListener = l;
        return this;
    }

    public void show(ViewGroup root) {
        if (getParent() == null) {
            root.addView(this, new ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        mClosing = false;
        mShow.snapTo(0f);
        apply(0f);
        mShow.setSpring(LoxyMotion.SNAPPY);
        mShow.animateTo(1f);
        mCard.requestLayout();
        mCard.post(() -> mCard.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED));
    }

    public void dismiss() {
        if (mClosing) return;
        mClosing = true;
        mShow.setSpring(LoxyMotion.spring(0.22f, 1f));
        mShow.animateTo(0f);
    }

    private void finish() {
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) p.removeView(this);
        if (mChosen >= 0 && mListener != null) mListener.onButton(this, mChosen);
    }

    private void apply(float v) {
        float s = mClosing ? 1f : 1.12f - 0.12f * Math.max(0f, Math.min(1f, v));
        mCard.setScaleX(s);
        mCard.setScaleY(s);
        mCard.setAlpha(Math.max(0f, Math.min(1f, v)));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float v = Math.max(0f, Math.min(1f, mShow.value()));
        mScrim.setColor(Color.argb(Math.round(255 * 0.30f * v), 0, 0, 0));
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), mScrim);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return true; // modal: taps outside do nothing
    }

    private int cancelIndex() {
        for (int i = 0; i < mButtons.size(); i++) if (mButtons.get(i).style == STYLE_CANCEL) return i;
        return -1;
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK
                && event.getAction() == android.view.KeyEvent.ACTION_UP && cancelIndex() >= 0) {
            mChosen = cancelIndex();
            dismiss();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private int primaryIndex() {
        int last = -1;
        for (int i = 0; i < mButtons.size(); i++) {
            int st = mButtons.get(i).style;
            if (st == STYLE_PRIMARY) return i;
            if (st == STYLE_DEFAULT) last = i;
        }
        return last;
    }

    private final class Card extends View {
        private final LoxyGlass.GlassDrawable mGlass;
        private final LoxyGlass.Style mStyle;
        private final TextPaint mTitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mMsgPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mBtnPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<android.graphics.RectF> mRects = new ArrayList<>();
        private final LoxySpringValue mPress;
        private StaticLayout mTitleLayout;
        private StaticLayout mMsgLayout;
        private boolean mStacked;
        private float mTextH;
        private int mHot = -1;
        private int mPressedIndex = -1;

        Card(Context context) {
            super(context);
            mStyle = LoxyGlass.forSurface(context, LoxyMaterial.DIALOG);
            mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
            mGlass.setRounded(34f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
            mGlass.setCallback(this);
            float fs = getResources().getConfiguration().fontScale;
            mTitlePaint.setTextSize(17f * mDensity * fs);
            mTitlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
            mMsgPaint.setTextSize(15f * mDensity * fs);
            mBtnPaint.setTextSize(17f * mDensity * fs);
            mBtnPaint.setTextAlign(Paint.Align.CENTER);
            mPress = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, st) -> invalidate());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        private float pad() {
            return 22f * mDensity;
        }

        private float btnPad() {
            return 14f * mDensity;
        }

        private float btnH() {
            return Math.max(48f * mDensity, mBtnPaint.getTextSize() * 2.6f);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int textW = Math.max(1, Math.round(w - 2 * pad()));
            mTitlePaint.setColor(mStyle.labelPrimary());
            mMsgPaint.setColor(mStyle.labelSecondary());
            mTitleLayout = TextUtils.isEmpty(mTitle) ? null : StaticLayout.Builder
                    .obtain(mTitle, 0, mTitle.length(), mTitlePaint, textW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            mMsgLayout = TextUtils.isEmpty(mMessage) ? null : StaticLayout.Builder
                    .obtain(mMessage, 0, mMessage.length(), mMsgPaint, textW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f * mDensity, 1f).build();
            mTextH = pad() + (mTitleLayout == null ? 0 : mTitleLayout.getHeight())
                    + (mMsgLayout == null ? 0 : mMsgLayout.getHeight() + (mTitleLayout == null ? 0 : 6f * mDensity))
                    + 18f * mDensity;
            int n = mButtons.size();
            float gap = 8f * mDensity;
            float inner = w - 2 * btnPad();
            mStacked = n > 2;
            if (n == 2) {
                float half = (inner - gap) / 2f - 20f * mDensity;
                for (Button b : mButtons) {
                    if (mBtnPaint.measureText(b.label, 0, b.label.length()) > half) mStacked = true;
                }
            }
            mRects.clear();
            float h = btnH();
            float y = mTextH;
            if (n > 0) {
                if (mStacked) {
                    for (int i = 0; i < n; i++) {
                        mRects.add(new android.graphics.RectF(btnPad(), y, w - btnPad(), y + h));
                        y += h + gap;
                    }
                    y -= gap;
                } else {
                    float bw = (inner - gap * (n - 1)) / n;
                    for (int i = 0; i < n; i++) {
                        float l = btnPad() + i * (bw + gap);
                        mRects.add(new android.graphics.RectF(l, y, l + bw, y + h));
                    }
                    y += h;
                }
                y += btnPad();
            }
            setMeasuredDimension(w, Math.round(y));
        }

        @Override
        protected void onDraw(Canvas c) {
            mGlass.setBounds(0, 0, getWidth(), getHeight());
            mGlass.draw(c);
            float y = pad();
            if (mTitleLayout != null) {
                c.save();
                c.translate(pad(), y);
                mTitleLayout.draw(c);
                c.restore();
                y += mTitleLayout.getHeight() + 6f * mDensity;
            }
            if (mMsgLayout != null) {
                c.save();
                c.translate(pad(), y);
                mMsgLayout.draw(c);
                c.restore();
            }
            int accent = LoxyDesign.accent(getContext());
            int primary = primaryIndex();
            float press = Math.max(0f, Math.min(1f, mPress.value()));
            for (int i = 0; i < mButtons.size() && i < mRects.size(); i++) {
                Button b = mButtons.get(i);
                android.graphics.RectF r = mRects.get(i);
                boolean isPrimary = i == primary;
                float p = i == mPressedIndex ? press : 0f;
                int fill = isPrimary ? LoxyGlass.shade(accent, 0.14f * p)
                        : LoxyGlass.withAlphaScale(mStyle.controlWell(), 1f + 0.9f * p);
                mFill.setColor(fill);
                float rad = r.height() / 2f;
                c.save();
                float k = 1f - 0.03f * p;
                c.scale(k, k, r.centerX(), r.centerY());
                LoxySquircle.draw(c, r, rad, mFill);
                c.restore();
                int label = isPrimary ? LoxyColors.onColor(accent)
                        : b.style == STYLE_DESTRUCTIVE ? 0xFFFF3B30 : mStyle.labelPrimary();
                mBtnPaint.setColor(label);
                mBtnPaint.setTypeface(Typeface.create(Typeface.DEFAULT, isPrimary ? 600 : 500, false));
                Paint.FontMetrics fm = mBtnPaint.getFontMetrics();
                CharSequence text = TextUtils.ellipsize(b.label, mBtnPaint, r.width() - 20f * mDensity,
                        TextUtils.TruncateAt.END);
                c.drawText(text, 0, text.length(), r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f,
                        mBtnPaint);
            }
        }

        private int buttonAt(float x, float y) {
            float slop = 6f * mDensity;
            for (int i = 0; i < mRects.size(); i++) {
                android.graphics.RectF r = mRects.get(i);
                if (x >= r.left - slop && x <= r.right + slop && y >= r.top - slop && y <= r.bottom + slop) return i;
            }
            return -1;
        }

        private void setHot(int b) {
            if (b == mHot) return;
            if (b >= 0 && mHot >= 0) LoxyHaptics.tick(this);
            mHot = b;
            if (b >= 0) {
                mPressedIndex = b;
                mPress.snapTo(0f);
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
            int b = buttonAt(e.getX(), e.getY());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    setHot(b);
                    return true;
                case MotionEvent.ACTION_UP:
                    setHot(-1);
                    if (b >= 0) {
                        mChosen = b;
                        dismiss();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    setHot(-1);
                    return true;
                default:
                    return true;
            }
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return who == mGlass || super.verifyDrawable(who);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.app.AlertDialog");
            info.setContentDescription(mTitle + ". " + mMessage);
            for (int i = 0; i < mButtons.size(); i++) {
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(0x7f000000 + i, mButtons.get(i).label));
            }
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle args) {
            int i = action - 0x7f000000;
            if (i >= 0 && i < mButtons.size()) {
                mChosen = i;
                dismiss();
                return true;
            }
            return super.performAccessibilityAction(action, args);
        }

        @Override
        protected void onDetachedFromWindow() {
            mPress.stop();
            super.onDetachedFromWindow();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mShow.stop();
        super.onDetachedFromWindow();
    }
}
