/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.accessibility.AccessibilityNodeInfo;

import com.android.internal.loxy.LoxyButton;
import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaYay;

/**
 * The system's button (item 263) as it is inside the island: the same shape, press and tick, but filled with one plain
 * colour. The island is opaque black, so there is nothing behind a glass button to bend, and iOS keeps the buttons of
 * its Dynamic Island plain for the same reason.
 *
 * <p>It shows a symbol or a word. A symbol that changes (play / pause, microphone on / off) gives way to the new one on
 * a spring, and a switch passes from one colour to the other the same way. Public: the capsule layouts inflate it.
 */
public final class IslandButton extends LoxyButton {
    private static final int SYMBOL_DP = 24;

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mOn;
    private final LoxySpringValue mTurn;
    private int mBody;
    private int mInk;
    private int mBodyOn;
    private int mInkOn;
    private Drawable mSymbol;
    private Drawable mLeaving;
    private int mSymbolRes;
    private int mSymbolSize;
    private boolean mOwnColours;
    private boolean mLeavingOwnColours;
    private final RectF mBox = new RectF();
    private boolean mCheckable;
    private boolean mChecked;

    public IslandButton(Context context) {
        this(context, null);
    }

    public IslandButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        setKind(KIND_PLAIN);
        setMinHeight(0);
        setMinimumHeight(Math.round(40 * mDensity));
        setMinWidth(0);
        setMinimumWidth(Math.round(40 * mDensity));
        setPadding(Math.round(16 * mDensity), 0, Math.round(16 * mDensity), 0);
        setTextSize(LoxyDesign.TYPE_BUTTON_SMALL);
        mSymbolSize = Math.round(SYMBOL_DP * mDensity);
        mOn = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> {
            tintText();
            invalidate();
        });
        mTurn = new LoxySpringValue(1f, LoxySprings.BASELINE, (v, vel, settled) -> {
            if (settled) mLeaving = null;
            invalidate();
        });
        final int control = context.getColor(R.color.island_control);
        final int ink = context.getColor(R.color.island_on_surface);
        setColors(color(attrs, android.R.attr.backgroundTint, control), color(attrs, android.R.attr.iconTint, ink));
        if (attrs != null) {
            final TypedArray a = context.obtainStyledAttributes(attrs, new int[] {android.R.attr.icon});
            final int icon = a.getResourceId(0, 0);
            a.recycle();
            if (icon != 0) setSymbol(icon);
        }
    }

    private int color(AttributeSet attrs, int attr, int without) {
        if (attrs == null) return without;
        final TypedArray a = getContext().obtainStyledAttributes(attrs, new int[] {attr});
        try {
            return a.getColor(0, without);
        } finally {
            a.recycle();
        }
    }

    /** The body and what is on it; a body of 0 is none at all. */
    void setColors(int body, int ink) {
        setColors(body, ink, body, ink);
    }

    /** The same for a switch: off, then on. */
    void setColors(int body, int ink, int bodyOn, int inkOn) {
        mBody = body;
        mInk = ink;
        mBodyOn = bodyOn;
        mInkOn = inkOn;
        // the view would lay the tint over a background it does not have
        setBackgroundTintList(null);
        tintText();
        invalidate();
    }

    private int ink() {
        return LoxyColors.mix(mInk, mInkOn, on());
    }

    private float on() {
        return mOn == null ? 0f : Math.max(0f, Math.min(1f, mOn.value()));
    }

    private void tintText() {
        setTextColor(ink());
    }

    // ------------------------------------------------------------------ the symbol

    /** A symbol in the button's colour. */
    void setSymbol(int res) {
        if (res == mSymbolRes) return;
        final Drawable d = IslandSigns.of(getContext(), res);
        final boolean twin = d instanceof ParcaSembol && mSymbol instanceof ParcaSembol
                && ParcaSembol.ikiz(((ParcaSembol) mSymbol).id(), ((ParcaSembol) d).id());
        replace(d, false, SYMBOL_DP, twin);
        mSymbolRes = res;
        // the same sign, crossed out or no longer: only the line moves
        if (twin && isLaidOut() && isShown() && !ParcaYay.hareketAzalt(getContext())) {
            ((ParcaSembol) d).ikizinden(this);
        }
    }

    /** A picture in its own colours, e.g. an app's icon. */
    void setPicture(Drawable d, int sizeDp) {
        if (d == mSymbol) return;
        replace(d, true, sizeDp, false);
        mSymbolRes = 0;
    }

    void setSymbolSize(int dp) {
        mSymbolSize = Math.round(dp * mDensity);
        invalidate();
    }

    private void replace(Drawable d, boolean ownColours, int sizeDp, boolean inPlace) {
        final boolean turn = !inPlace && mSymbol != null && isLaidOut() && isShown();
        mLeaving = turn ? mSymbol : null;
        mLeavingOwnColours = mOwnColours;
        mSymbol = d == null ? null : d.mutate();
        mOwnColours = ownColours;
        if (ownColours) mSymbolSize = Math.round(sizeDp * mDensity);
        if (turn) {
            mTurn.snapTo(0f);
            mTurn.animateTo(1f);
        } else {
            mTurn.snapTo(1f);
        }
        invalidate();
    }

    // ------------------------------------------------------------------ the switch

    void setCheckable(boolean checkable) {
        mCheckable = checkable;
    }

    /** What the system says; the button never changes it by itself. */
    void setChecked(boolean checked) {
        mCheckable = true;
        if (checked == mChecked && mOn.value() == (checked ? 1f : 0f)) return;
        mChecked = checked;
        if (isLaidOut() && isShown()) mOn.animateTo(checked ? 1f : 0f);
        else mOn.snapTo(checked ? 1f : 0f);
        tintText();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mCheckable) {
            info.setCheckable(true);
            info.setChecked(mChecked);
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        final float w = getWidth();
        final float h = getHeight();
        mPaint.setColor(LoxyColors.mix(mBody, mBodyOn, on()));
        if (mPaint.getAlpha() > 0) {
            mBox.set(0f, 0f, w, h);
            c.drawRoundRect(mBox, h / 2f, h / 2f, mPaint); // parca: düğmenin iki rengi yayla karışıyor
            LoxyEdge.draw(c, mBox, h / 2f, mPaint.getColor(), 1f, mDensity);
        }
        final float turn = mTurn.value();
        if (mLeaving != null) symbol(c, mLeaving, mLeavingOwnColours, 1f - turn);
        if (mSymbol != null) symbol(c, mSymbol, mOwnColours, mLeaving == null ? 1f : turn);
        super.onDraw(c);
    }

    private void symbol(Canvas c, Drawable d, boolean ownColours, float there) {
        final float alpha = Math.max(0f, Math.min(1f, there));
        if (alpha <= 0.01f) return;
        final float size = mSymbolSize * (0.55f + 0.45f * Math.max(0f, there));
        final float ratio = d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0
                ? d.getIntrinsicWidth() / (float) d.getIntrinsicHeight() : 1f;
        final float dw = ratio >= 1f ? size : size * ratio;
        final float dh = ratio >= 1f ? size / ratio : size;
        // whole bounds and a matrix, so that the change of size is smooth
        final int bw = Math.max(1, Math.round(ratio >= 1f ? mSymbolSize : mSymbolSize * ratio));
        final int bh = Math.max(1, Math.round(ratio >= 1f ? mSymbolSize / ratio : mSymbolSize));
        d.setBounds(0, 0, bw, bh);
        if (!ownColours) d.setTint(ink());
        d.setAlpha(Math.round(255 * alpha));
        final int n = c.save();
        c.translate((getWidth() - dw) / 2f, (getHeight() - dh) / 2f);
        c.scale(dw / bw, dh / bh);
        d.draw(c);
        c.restoreToCount(n);
    }

    @Override
    protected void onDetachedFromWindow() {
        mOn.stop();
        mTurn.stop();
        super.onDetachedFromWindow();
    }
}
