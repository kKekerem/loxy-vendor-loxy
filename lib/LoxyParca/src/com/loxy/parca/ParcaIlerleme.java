/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.util.TypedValue;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * How far something is that takes a while (item 406: an update coming down): the share as the page's one large number, the
 * thick bar of {@link ParcaDoluluk} under it and one line about it. Number and bar follow the same spring, so a report ten
 * times a second is one movement and not ten steps.
 */
public class ParcaIlerleme extends LinearLayout {

    /** Side of the text inside the page's margin, dp (as in {@link ParcaSayfaUstu}). */
    private static final float YAZI = 22f;

    private final float d;
    private final TextView mSayi;
    private final TextView mBirim;
    private final TextView mAlt;
    private final ParcaDoluluk mCubuk;
    private final LoxySpringValue mOran;
    private int[] mRenk = LoxyColors.BLUE;
    private int mYuzde = -1;

    public ParcaIlerleme(Context c, boolean koyu) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        setOrientation(VERTICAL);
        setClipChildren(false);
        LinearLayout ust = new LinearLayout(c);
        ust.setBaselineAligned(true);
        // text begins where the rows' text does, the bar is as wide as the cards
        ust.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        // the sign stands before the number, as Turkish writes it
        mBirim = yazi(44f, 400, ramp.labelSecondary);
        mBirim.setText("%");
        mSayi = yazi(88f, 500, ramp.labelPrimary);
        mSayi.setLetterSpacing(-0.035f);
        mSayi.setFontFeatureSettings("tnum");
        ust.addView(mBirim);
        ust.addView(mSayi);
        addView(ust);
        mCubuk = new ParcaDoluluk(c).koyu(koyu);
        LayoutParams cp = new LayoutParams(-1, Math.round(28 * d));
        cp.topMargin = Math.round(8 * d);
        addView(mCubuk, cp);
        mAlt = ParcaYazi.uygula(new TextView(c), ParcaYazi.Stil.GOVDE);
        mAlt.setTextColor(ramp.labelSecondary);
        mAlt.setFontFeatureSettings("tnum");
        LayoutParams ap = new LayoutParams(-1, -2);
        ap.topMargin = Math.round(14 * d);
        ap.leftMargin = ap.rightMargin = Math.round(YAZI * d);
        addView(mAlt, ap);
        // it only follows: no overshoot, a share never runs back
        mOran = new LoxySpringValue(0f, new float[] {120f, 1f}, (v, hiz, durdu) -> goster(v));
        goster(0f);
    }

    /** The colour pair of the bar. */
    public ParcaIlerleme renk(int[] cift) {
        mRenk = cift;
        goster(mOran.value());
        return this;
    }

    /** How far it is, 0..1; [hemen]: it was so before the page opened. */
    public ParcaIlerleme oran(float k, boolean hemen) {
        float v = Math.max(0f, Math.min(1f, k));
        if (hemen || !isAttachedToWindow()) {
            mOran.snapTo(v);
            goster(v);
        } else {
            mOran.animateTo(v);
        }
        return this;
    }

    public ParcaIlerleme alt(CharSequence a) {
        mAlt.setText(a);
        return this;
    }

    private void goster(float v) {
        // the last per cent belongs to the end, not to 99.5
        int y = v >= 0.9995f ? 100 : (int) Math.floor(Math.max(0f, v) * 100f);
        if (y != mYuzde) {
            mYuzde = y;
            mSayi.setText(String.valueOf(y));
        }
        mCubuk.paylar(new float[] {Math.max(0f, Math.min(1f, v))}, mRenk);
    }

    private TextView yazi(float sp, int agirlik, int renk) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(ParcaYazi.yuz(agirlik));
        t.setTextColor(renk);
        t.setIncludeFontPadding(false);
        t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mOran.stop();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.ProgressBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, mYuzde));
        info.setContentDescription(mAlt.getText());
    }
}
