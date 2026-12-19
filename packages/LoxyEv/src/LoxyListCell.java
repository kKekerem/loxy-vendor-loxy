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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Inset grouped list row drawn by hand (items 151 / 153; Settings-style lists, the Control Center editor, sheets).
 *
 * <p>Row anatomy, left to right: optional leading glyph on a coloured superellipse plate (the Settings look), title
 * with an optional subtitle under it, an optional trailing value text, and an accessory: chevron (navigation),
 * checkmark (selection), switch (a {@link LoxySwitchView} child), info, or none. Separators start at the text, not at
 * the edge, and are hidden for the last row of a section. Pressing a row tints it and releases on a spring; switch
 * rows toggle the switch when the row is tapped.
 *
 * <p>{@link Section} groups rows into one rounded card (superellipse corners on the first and last row only) with an
 * optional header above and footer below, in the reference system's inset grouped style.
 */
public class LoxyListCell extends ViewGroup {

    public static final int ACCESSORY_NONE = 0;
    public static final int ACCESSORY_CHEVRON = 1;
    public static final int ACCESSORY_CHECK = 2;
    public static final int ACCESSORY_SWITCH = 3;
    public static final int ACCESSORY_INFO = 4;
    /** Leading radio ring (single choice lists in the "radio" look); the dot grows in on a spring. */
    public static final int ACCESSORY_RADIO = 5;

    public interface OnRowListener {
        void onRowClick(LoxyListCell cell);
    }

    private final float mDensity;
    private final TextPaint mTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mValue = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPlate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSep = new Paint();
    private final Paint mPress = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPlatePath = new Path();
    private final LoxySpringValue mPressed;
    /** 0..1 appearance of the checkmark / radio dot (springs in with a little overshoot, fades out). */
    private final LoxySpringValue mCheckAnim;
    private final Drawable mChevron = LoxyGlyphs.of(LoxyGlyphs.CHEVRON);
    private final Drawable mCheck = LoxyGlyphs.of(LoxyGlyphs.CHECK);
    private LoxyGlass.Style mStyle;
    private CharSequence mTitleText = "";
    private CharSequence mSubText;
    private CharSequence mValueText;
    private Drawable mIcon;
    private int mIconPlate;
    private int mAccessory = ACCESSORY_NONE;
    private boolean mChecked;
    private boolean mShowSeparator = true;
    private boolean mDestructive;
    private float mChevronRotation;
    private LoxySwitchView mSwitch;
    private OnRowListener mListener;
    private int mAccent;

    public LoxyListCell(Context context) {
        this(context, null);
    }

    public LoxyListCell(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.REGULAR);
        mAccent = LoxyDesign.accent(context);
        float fs = getResources().getConfiguration().fontScale;
        mTitle.setTextSize(17f * mDensity * fs);
        mSub.setTextSize(13f * mDensity * fs);
        mValue.setTextSize(17f * mDensity * fs);
        mTitle.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
        mPressed = new LoxySpringValue(0f, LoxyMotion.PRESS_DOWN, (v, vel, s) -> invalidate());
        mCheckAnim = new LoxySpringValue(0f, LoxyMotion.BOUNCY, (v, vel, s) -> invalidate());
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API

    public LoxyListCell title(CharSequence title) {
        mTitleText = title == null ? "" : title;
        updateDescription();
        requestLayout();
        invalidate();
        return this;
    }

    public LoxyListCell subtitle(CharSequence subtitle) {
        mSubText = subtitle;
        updateDescription();
        requestLayout();
        invalidate();
        return this;
    }

    public LoxyListCell value(CharSequence value) {
        mValueText = value;
        updateDescription();
        invalidate();
        return this;
    }

    /** Leading glyph on a coloured superellipse plate ([plateColor] 0 = glyph only, no plate). */
    public LoxyListCell icon(Drawable icon, int plateColor) {
        mIcon = icon;
        mIconPlate = plateColor;
        requestLayout();
        invalidate();
        return this;
    }

    public LoxyListCell accessory(int accessory) {
        mAccessory = accessory;
        if (accessory == ACCESSORY_SWITCH && mSwitch == null) {
            mSwitch = new LoxySwitchView(getContext());
            mSwitch.setMaterial(mStyle);
            addView(mSwitch);
        } else if (accessory != ACCESSORY_SWITCH && mSwitch != null) {
            removeView(mSwitch);
            mSwitch = null;
        }
        requestLayout();
        invalidate();
        return this;
    }

    public LoxySwitchView getSwitch() {
        return mSwitch;
    }

    public LoxyListCell checked(boolean checked) {
        setChecked(checked, false);
        return this;
    }

    /** Selects / deselects a check or radio row; animated changes spring the mark in and fade it out. */
    public void setChecked(boolean checked, boolean animate) {
        mChecked = checked;
        if (animate) {
            mCheckAnim.setSpring(checked ? LoxyMotion.BOUNCY : LoxyMotion.SNAPPY);
            mCheckAnim.animateTo(checked ? 1f : 0f);
        } else {
            mCheckAnim.snapTo(checked ? 1f : 0f);
        }
        invalidate();
    }

    public boolean isChecked() {
        return mAccessory == ACCESSORY_SWITCH && mSwitch != null ? mSwitch.isChecked() : mChecked;
    }

    public LoxyListCell destructive(boolean destructive) {
        mDestructive = destructive;
        invalidate();
        return this;
    }

    public void setShowSeparator(boolean show) {
        mShowSeparator = show;
        invalidate();
    }

    /** Rotation of the disclosure chevron in degrees (0 = pointing right, 90 = down; used by expanding groups). */
    public void setChevronRotation(float degrees) {
        mChevronRotation = degrees;
        invalidate();
    }

    public LoxyListCell onRow(OnRowListener l) {
        mListener = l;
        return this;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        if (mSwitch != null) mSwitch.setMaterial(style);
        invalidate();
    }

    private void updateDescription() {
        StringBuilder sb = new StringBuilder(mTitleText);
        if (!TextUtils.isEmpty(mSubText)) sb.append(", ").append(mSubText);
        if (!TextUtils.isEmpty(mValueText)) sb.append(", ").append(mValueText);
        setContentDescription(sb);
    }

    // ------------------------------------------------------------------ layout

    private float leading() {
        return 16f * mDensity;
    }

    /** Extra leading space taken by a radio ring. */
    private float radioBox() {
        return mAccessory == ACCESSORY_RADIO ? 22f * mDensity + 14f * mDensity : 0f;
    }

    private float iconBox() {
        return mIcon == null ? 0f : 30f * mDensity + 14f * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        float base = TextUtils.isEmpty(mSubText) ? 44f : 60f;
        int h = Math.round(Math.max(base * mDensity, mTitle.getTextSize() * 2.6f));
        if (mSwitch != null) mSwitch.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (mSwitch != null) {
            int sw = mSwitch.getMeasuredWidth();
            int sh = mSwitch.getMeasuredHeight();
            int right = Math.round(getWidth() - leading());
            int top = (getHeight() - sh) / 2;
            mSwitch.layout(right - sw, top, right, top + sh);
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float press = Math.max(0f, Math.min(1f, mPressed.value()));
        if (press > 0.01f) {
            mPress.setColor(mStyle.dark ? 0x1FFFFFFF : 0x14000000);
            mPress.setAlpha(Math.round(mPress.getAlpha() * press));
            c.drawRect(0f, 0f, w, h, mPress);
        }
        float x = leading();
        if (mAccessory == ACCESSORY_RADIO) {
            drawRadio(c, x + 11f * mDensity, h / 2f);
            x += radioBox();
        }
        if (mIcon != null) {
            float s = 30f * mDensity;
            float top = (h - s) / 2f;
            if (mIconPlate != 0) {
                mRect.set(x, top, x + s, top + s);
                mPlatePath.reset();
                LoxySquircle.addRect(mPlatePath, mRect, 7.5f * mDensity, LoxySquircle.N_APP_ICON);
                mPlate.setColor(mIconPlate);
                c.drawPath(mPlatePath, mPlate);
            }
            float g = mIconPlate != 0 ? s * 0.62f : s * 0.8f;
            mIcon.setBounds(Math.round(x + (s - g) / 2f), Math.round(top + (s - g) / 2f),
                    Math.round(x + (s + g) / 2f), Math.round(top + (s + g) / 2f));
            mIcon.setTint(mIconPlate != 0 ? Color.WHITE : mStyle.labelPrimary());
            mIcon.draw(c);
            x += iconBox();
        }
        float right = w - leading();
        float accessoryW = accessoryWidth();
        right -= accessoryW;
        float valueW = 0f;
        if (!TextUtils.isEmpty(mValueText)) {
            mValue.setColor(mStyle.labelSecondary());
            CharSequence v = TextUtils.ellipsize(mValueText, mValue, (right - x) * 0.45f, TextUtils.TruncateAt.END);
            valueW = mValue.measureText(v, 0, v.length());
            Paint.FontMetrics fm = mValue.getFontMetrics();
            c.drawText(v, 0, v.length(), right - valueW, h / 2f - (fm.ascent + fm.descent) / 2f, mValue);
            valueW += 8f * mDensity;
        }
        float textMax = right - x - valueW;
        int titleColor = mDestructive ? 0xFFFF3B30 : mStyle.labelPrimary();
        if (!isEnabled()) titleColor = mStyle.labelTertiary();
        mTitle.setColor(titleColor);
        CharSequence t = TextUtils.ellipsize(mTitleText, mTitle, textMax, TextUtils.TruncateAt.END);
        Paint.FontMetrics ft = mTitle.getFontMetrics();
        if (TextUtils.isEmpty(mSubText)) {
            c.drawText(t, 0, t.length(), x, h / 2f - (ft.ascent + ft.descent) / 2f, mTitle);
        } else {
            Paint.FontMetrics fs = mSub.getFontMetrics();
            float th = ft.descent - ft.ascent;
            float sh = fs.descent - fs.ascent;
            float top = (h - th - sh - 2f * mDensity) / 2f;
            c.drawText(t, 0, t.length(), x, top - ft.ascent, mTitle);
            mSub.setColor(mStyle.labelSecondary());
            CharSequence s = TextUtils.ellipsize(mSubText, mSub, textMax, TextUtils.TruncateAt.END);
            c.drawText(s, 0, s.length(), x, top + th + 2f * mDensity - fs.ascent, mSub);
        }
        drawAccessory(c, w, h);
        if (mShowSeparator) {
            mSep.setColor(mStyle.separator());
            float sx = leading() + radioBox() + (mIcon != null ? iconBox() : 0f);
            c.drawRect(sx, h - Math.max(1f, 0.5f * mDensity), w, h, mSep);
        }
    }

    private float accessoryWidth() {
        switch (mAccessory) {
            case ACCESSORY_CHEVRON:
            case ACCESSORY_CHECK:
            case ACCESSORY_INFO:
                return 26f * mDensity;
            case ACCESSORY_RADIO:
                return 0f;
            case ACCESSORY_SWITCH:
                return mSwitch == null ? 0f : mSwitch.getMeasuredWidth() + 10f * mDensity;
            default:
                return 0f;
        }
    }

    private void drawAccessory(Canvas c, float w, float h) {
        float r = w - leading();
        switch (mAccessory) {
            case ACCESSORY_CHEVRON: {
                int s = Math.round(16f * mDensity);
                mChevron.setBounds(Math.round(r - s), Math.round(h / 2f - s / 2f), Math.round(r),
                        Math.round(h / 2f + s / 2f));
                mChevron.setTint(mStyle.labelTertiary());
                c.save();
                c.rotate(mChevronRotation, r - s / 2f, h / 2f);
                mChevron.draw(c);
                c.restore();
                break;
            }
            case ACCESSORY_CHECK: {
                float a = Math.max(0f, mCheckAnim.value());
                if (a > 0.01f) {
                    // the mark pops in from 60 % with a little overshoot and fades out without shrinking much
                    float sc = mChecked ? 0.6f + 0.4f * a : 0.9f + 0.1f * a;
                    float s = 20f * mDensity * sc;
                    float cx = r - 10f * mDensity;
                    mCheck.setBounds(Math.round(cx - s / 2f), Math.round(h / 2f - s / 2f), Math.round(cx + s / 2f),
                            Math.round(h / 2f + s / 2f));
                    mCheck.setTint(mAccent);
                    mCheck.setAlpha(Math.round(255 * Math.min(1f, a)));
                    mCheck.draw(c);
                    mCheck.setAlpha(255);
                }
                break;
            }
            case ACCESSORY_INFO: {
                float cx = r - 11f * mDensity;
                mPlate.setStyle(Paint.Style.STROKE);
                mPlate.setStrokeWidth(1.6f * mDensity);
                mPlate.setColor(mAccent);
                c.drawCircle(cx, h / 2f, 10f * mDensity, mPlate);
                mPlate.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, h / 2f - 4.5f * mDensity, 1.4f * mDensity, mPlate);
                c.drawRect(cx - 0.9f * mDensity, h / 2f - 1.5f * mDensity, cx + 0.9f * mDensity,
                        h / 2f + 5.5f * mDensity, mPlate);
                break;
            }
            default:
                break;
        }
    }

    /**
     * Radio (current reference look): a soft filled well when off; when on the accent floods the well from the centre
     * and a white dot grows inside it with the spring's overshoot.
     */
    private void drawRadio(Canvas c, float cx, float cy) {
        float a = Math.max(0f, mCheckAnim.value());
        float r = 11f * mDensity;
        mPlate.setStyle(Paint.Style.FILL);
        mPlate.setColor(mStyle.controlWell());
        c.drawCircle(cx, cy, r, mPlate);
        if (a > 0.01f) {
            mPlate.setColor(mAccent);
            c.drawCircle(cx, cy, r * Math.min(1f, a * 1.25f), mPlate);
            float dot = LoxyMotion.progress(a, 0.35f, 1f);
            if (dot > 0f) {
                mPlate.setColor(LoxyColors.onColor(mAccent));
                c.drawCircle(cx, cy, r * 0.38f * dot * Math.max(1f, a), mPlate);
            }
        }
    }

    private static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = Color.alpha(a), ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        return Color.argb(Math.round(aa + (Color.alpha(b) - aa) * t), Math.round(ar + (Color.red(b) - ar) * t),
                Math.round(ag + (Color.green(b) - ag) * t), Math.round(ab + (Color.blue(b) - ab) * t));
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mPressed.setSpring(LoxyMotion.PRESS_DOWN);
                mPressed.animateTo(1f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mPressed.setSpring(LoxyMotion.SMOOTH);
                mPressed.animateTo(0f);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        if (mAccessory == ACCESSORY_SWITCH && mSwitch != null) {
            mSwitch.toggle();
        } else if (mAccessory == ACCESSORY_CHECK || mAccessory == ACCESSORY_RADIO) {
            LoxyHaptics.tick(this);
            ViewGroup card = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
            Section section = card != null && card.getParent() instanceof Section ? (Section) card.getParent() : null;
            if (section != null && section.isSingleChoice()) section.select(this);
            else if (mAccessory == ACCESSORY_CHECK) setChecked(!mChecked, true);
        }
        if (mListener != null) mListener.onRowClick(this);
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mAccessory == ACCESSORY_SWITCH || mAccessory == ACCESSORY_CHECK || mAccessory == ACCESSORY_RADIO) {
            info.setCheckable(true);
            info.setChecked(isChecked());
        }
        info.setClassName(mAccessory == ACCESSORY_SWITCH ? "android.widget.Switch"
                : mAccessory == ACCESSORY_RADIO ? "android.widget.RadioButton" : "android.widget.Button");
    }

    @Override
    protected void onDetachedFromWindow() {
        mPressed.stop();
        mCheckAnim.stop();
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ section

    /**
     * A group of rows: optional header (small, secondary, uppercase-free like the modern reference style), one rounded
     * card holding the rows (opaque or glass material), optional footer text.
     */
    public static class Section extends LinearLayout {
        private final float mDensity;
        private final LinearLayout mCard;
        private final LoxyGlass.GlassDrawable mBackground;
        private final TextView mHeader;
        private final TextView mFooter;
        private LoxyGlass.Style mStyle;
        private boolean mSingleChoice;
        private OnChoiceListener mChoiceListener;

        /** Called when a row of a single choice section is picked. */
        public interface OnChoiceListener {
            void onChoice(Section section, int index, LoxyListCell cell);
        }

        public Section(Context context) {
            super(context);
            mDensity = getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            mStyle = LoxyGlass.forSurface(context, LoxyMaterial.CARD);
            mHeader = new TextView(context);
            mHeader.setTextSize(13f);
            mHeader.setPadding(Math.round(16 * mDensity), Math.round(18 * mDensity), Math.round(16 * mDensity),
                    Math.round(6 * mDensity));
            mHeader.setVisibility(GONE);
            addView(mHeader);
            mCard = new LinearLayout(context);
            mCard.setOrientation(VERTICAL);
            mBackground = new LoxyGlass.GlassDrawable(mStyle, mDensity);
            mBackground.setRounded(14f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
            mBackground.setShadowEnabled(false);
            mCard.setBackground(mBackground);
            mCard.setClipToOutline(true);
            addView(mCard, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            mFooter = new TextView(context);
            mFooter.setTextSize(13f);
            mFooter.setPadding(Math.round(16 * mDensity), Math.round(6 * mDensity), Math.round(16 * mDensity), 0);
            mFooter.setVisibility(GONE);
            addView(mFooter);
            applyColors();
        }

        public Section header(CharSequence text) {
            mHeader.setText(text);
            mHeader.setVisibility(TextUtils.isEmpty(text) ? GONE : VISIBLE);
            return this;
        }

        public Section footer(CharSequence text) {
            mFooter.setText(text);
            mFooter.setVisibility(TextUtils.isEmpty(text) ? GONE : VISIBLE);
            return this;
        }

        public Section add(LoxyListCell cell) {
            cell.setMaterial(mStyle);
            mCard.addView(cell, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            refreshSeparators();
            return this;
        }

        /**
         * Flat section like the reference Settings: an opaque cell colour from the neutral ramp, 26 dp G2 corners, no
         * rim, no shadow, no glass (glass belongs to the floating layer, not to content).
         */
        public Section flat(boolean dark) {
            LoxyColors.Ramp ramp = LoxyColors.ramp(dark);
            final android.graphics.Path path = new android.graphics.Path();
            final android.graphics.RectF rect = new android.graphics.RectF();
            final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setColor(ramp.cell);
            final float radius = 26f * mDensity;
            mCard.setBackground(new android.graphics.drawable.Drawable() {
                @Override
                public void draw(android.graphics.Canvas c) {
                    rect.set(getBounds());
                    path.reset();
                    LoxySquircle.addRect(path, rect, radius, LoxySquircle.N_CARD);
                    c.drawPath(path, paint);
                }

                @Override
                public void getOutline(android.graphics.Outline outline) {
                    rect.set(getBounds());
                    LoxySquircle.setOutline(outline, rect, radius, LoxySquircle.CORNER_ALL);
                }

                @Override
                public void setAlpha(int alpha) { }

                @Override
                public void setColorFilter(android.graphics.ColorFilter cf) { }

                @Override
                public int getOpacity() {
                    return android.graphics.PixelFormat.TRANSLUCENT;
                }
            });
            mCard.setClipToOutline(true);
            setMaterial(LoxyGlass.style(LoxyGlass.REGULAR, dark, 0, true, 0));
            mHeader.setTextColor(ramp.labelSecondary);
            mFooter.setTextColor(ramp.labelSecondary);
            return this;
        }

        /** Adds any row view (for example a {@link LoxyExpandableView} group) to the card. */
        public Section addRow(View row) {
            if (row instanceof LoxyExpandableView) ((LoxyExpandableView) row).setMaterial(mStyle);
            mCard.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            refreshSeparators();
            return this;
        }

        /** Check / radio rows of this section become mutually exclusive (one always selected). */
        public Section singleChoice(OnChoiceListener l) {
            mSingleChoice = true;
            mChoiceListener = l;
            return this;
        }

        public boolean isSingleChoice() {
            return mSingleChoice;
        }

        /** Selects [cell] and deselects the other check / radio rows, animated. */
        public void select(LoxyListCell cell) {
            int index = -1;
            int k = 0;
            for (int i = 0; i < mCard.getChildCount(); i++) {
                View v = mCard.getChildAt(i);
                if (!(v instanceof LoxyListCell)) continue;
                LoxyListCell c = (LoxyListCell) v;
                if (c.mAccessory != ACCESSORY_CHECK && c.mAccessory != ACCESSORY_RADIO) continue;
                boolean on = c == cell;
                if (on) index = k;
                if (c.mChecked != on) c.setChecked(on, true);
                k++;
            }
            if (mChoiceListener != null && index >= 0) mChoiceListener.onChoice(this, index, cell);
        }

        public void setMaterial(LoxyGlass.Style style) {
            mStyle = style;
            mBackground.setStyle(style);
            for (int i = 0; i < mCard.getChildCount(); i++) {
                View v = mCard.getChildAt(i);
                if (v instanceof LoxyListCell) ((LoxyListCell) v).setMaterial(style);
            }
            applyColors();
        }

        private void applyColors() {
            mHeader.setTextColor(mStyle.labelSecondary());
            mFooter.setTextColor(mStyle.labelSecondary());
        }

        private void refreshSeparators() {
            int n = mCard.getChildCount();
            for (int i = 0; i < n; i++) {
                View v = mCard.getChildAt(i);
                if (v instanceof LoxyListCell) ((LoxyListCell) v).setShowSeparator(i < n - 1);
                else if (v instanceof LoxyExpandableView) ((LoxyExpandableView) v).setShowSeparator(i < n - 1);
            }
        }
    }
}
