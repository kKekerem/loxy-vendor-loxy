/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Search field in liquid glass, drawn by hand (items 151 / 153; Home Screen search, App Library, Settings, the
 * Control Center gallery).
 *
 * <ul>
 *   <li>A glass capsule with a magnifier, the text and a clear button that grows in once there is text.</li>
 *   <li>Focusing it slides a "Vazgeç" text button in from the trailing edge while the capsule shortens (both on one
 *       spring); cancel clears, hides the keyboard and springs back.</li>
 *   <li>The placeholder and the magnifier stay centred while idle and glide to the leading edge on focus, like the
 *       reference system's search bars.</li>
 *   <li>Reports text changes and the search action.</li>
 * </ul>
 */
public class LoxySearchField extends FrameLayout {

    public interface Listener {
        void onQuery(LoxySearchField field, String query);

        default void onSubmit(LoxySearchField field, String query) { }

        default void onCancel(LoxySearchField field) { }
    }

    private final float mDensity;
    private final EditText mEdit;
    private final TextView mCancel;
    private final LoxyGlass.GlassDrawable mGlass;
    private final LoxySpringValue mFocus;
    private final LoxySpringValue mClear;
    private final Paint mGlyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.drawable.Drawable mMagnifier = LoxyGlyphs.of(LoxyGlyphs.SEARCH);
    private LoxyGlass.Style mStyle;
    private Listener mListener;
    private CharSequence mHint = "Ara";
    private float mCancelWidth;

    public LoxySearchField(Context context) {
        this(context, null);
    }

    public LoxySearchField(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.LIQUID);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setCapsule();
        mGlass.setCallback(this);
        setWillNotDraw(false);

        mEdit = new EditText(context);
        mEdit.setBackground(null);
        mEdit.setSingleLine(true);
        mEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        mEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        mEdit.setTextSize(17f);
        mEdit.setPadding(0, 0, 0, 0);
        mEdit.setGravity(Gravity.CENTER_VERTICAL);
        mEdit.setHint(null);
        addView(mEdit, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mCancel = new TextView(context);
        mCancel.setText("Vazgeç");
        mCancel.setTextSize(17f);
        mCancel.setGravity(Gravity.CENTER);
        mCancel.setTextColor(LoxyDesign.accent(context));
        mCancel.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        mCancel.setOnClickListener(v -> cancel());
        addView(mCancel, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));

        mFocus = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, s) -> {
            requestLayout();
            invalidate();
        });
        mClear = new LoxySpringValue(0f, LoxyMotion.BOUNCY, (v, vel, s) -> invalidate());

        mEdit.setOnFocusChangeListener((v, has) -> mFocus.animateTo(has ? 1f : (textEmpty() ? 0f : 1f)));
        mEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                mClear.animateTo(s.length() > 0 ? 1f : 0f);
                if (mListener != null) mListener.onQuery(LoxySearchField.this, s.toString());
                invalidate();
            }
        });
        mEdit.setOnEditorActionListener((v, actionId, event) -> {
            boolean search = actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER);
            if (search && mListener != null) mListener.onSubmit(this, mEdit.getText().toString());
            return search;
        });
        applyColors();
    }

    public void setHint(CharSequence hint) {
        mHint = hint;
        invalidate();
    }

    public void setListener(Listener l) {
        mListener = l;
    }

    public EditText getEditText() {
        return mEdit;
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        applyColors();
        invalidate();
    }

    private void applyColors() {
        mEdit.setTextColor(mStyle.labelPrimary());
        mEdit.setHintTextColor(mStyle.labelSecondary());
    }

    private boolean textEmpty() {
        return mEdit.getText().length() == 0;
    }

    public void cancel() {
        mEdit.setText("");
        mEdit.clearFocus();
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
        mFocus.animateTo(0f);
        if (mListener != null) mListener.onCancel(this);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(44 * mDensity);
        mCancel.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        mCancelWidth = mCancel.getMeasuredWidth() + 12f * mDensity;
        int w = MeasureSpec.getSize(wSpec);
        float f = Math.max(0f, Math.min(1f, mFocus.value()));
        int capsuleW = Math.round(w - mCancelWidth * f);
        int left = Math.round(capsuleLeftPadding(f));
        int right = Math.round(34 * mDensity);
        mEdit.measure(MeasureSpec.makeMeasureSpec(Math.max(0, capsuleW - left - right), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    private float capsuleLeftPadding(float focus) {
        return 38f * mDensity * Math.max(0.6f, focus) + 2f * mDensity;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        float f = Math.max(0f, Math.min(1f, mFocus.value()));
        int capsuleW = Math.round(w - mCancelWidth * f);
        int left = Math.round(capsuleLeftPadding(f));
        mEdit.layout(left, 0, left + mEdit.getMeasuredWidth(), h);
        int cw = mCancel.getMeasuredWidth();
        int cx = Math.round(capsuleW + 12f * mDensity + (1f - f) * mCancelWidth);
        mCancel.layout(cx, 0, cx + cw, h);
        mCancel.setAlpha(f);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float f = Math.max(0f, Math.min(1f, mFocus.value()));
        float capsuleW = w - mCancelWidth * f;
        mGlass.setBounds(0, 0, Math.round(capsuleW), Math.round(h));
        mGlass.draw(c);
        // magnifier + placeholder: centred while idle, leading while focused
        float s = 18f * mDensity;
        String hint = mHint == null ? "" : mHint.toString();
        Paint tp = mEdit.getPaint();
        float hintW = textEmpty() ? tp.measureText(hint) : 0f;
        float groupW = s + 6f * mDensity + hintW;
        float idleX = (capsuleW - groupW) / 2f;
        float focusX = 12f * mDensity;
        float x = LoxyMotion.lerp(idleX, focusX, f);
        mMagnifier.setBounds(Math.round(x), Math.round(h / 2f - s / 2f), Math.round(x + s), Math.round(h / 2f + s / 2f));
        mMagnifier.setTint(mStyle.labelSecondary());
        mMagnifier.draw(c);
        if (textEmpty()) {
            int save = c.save();
            c.translate(x + s + 6f * mDensity - mEdit.getLeft(), 0f);
            Paint.FontMetrics fm = tp.getFontMetrics();
            int old = tp.getColor();
            tp.setColor(mStyle.labelSecondary());
            c.drawText(hint, mEdit.getLeft(), h / 2f - (fm.ascent + fm.descent) / 2f, tp);
            tp.setColor(old);
            c.restoreToCount(save);
        }
        float cl = Math.max(0f, Math.min(1.1f, mClear.value()));
        if (cl > 0.01f) {
            float cx = capsuleW - 20f * mDensity;
            float r = 9f * mDensity * cl;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(mStyle.labelTertiary());
            c.drawCircle(cx, h / 2f, r, mGlyph);
            mGlyph.setStyle(Paint.Style.STROKE);
            mGlyph.setStrokeWidth(1.6f * mDensity);
            mGlyph.setStrokeCap(Paint.Cap.ROUND);
            mGlyph.setColor(mStyle.dark ? 0xFF1C1C1E : 0xFFFFFFFF);
            float k = r * 0.38f;
            c.drawLine(cx - k, h / 2f - k, cx + k, h / 2f + k, mGlyph);
            c.drawLine(cx + k, h / 2f - k, cx - k, h / 2f + k, mGlyph);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && mClear.value() > 0.5f) {
            float f = Math.max(0f, Math.min(1f, mFocus.value()));
            float capsuleW = getWidth() - mCancelWidth * f;
            if (e.getX() > capsuleW - 40f * mDensity && e.getX() < capsuleW) {
                mEdit.setText("");
                LoxyHaptics.tick(this);
                return true;
            }
        }
        return super.onInterceptTouchEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            mEdit.requestFocus();
            InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
            if (imm != null) imm.showSoftInput(mEdit, 0);
        }
        return true;
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mGlass || super.verifyDrawable(who);
    }

    @Override
    protected void onDetachedFromWindow() {
        mFocus.stop();
        mClear.stop();
        super.onDetachedFromWindow();
    }

    @Override
    public View focusSearch(View focused, int direction) {
        return super.focusSearch(focused, direction);
    }
}
