/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Segmented progress (item 159.6, "Segmentli ilerleme"): a row of short capsules for steps — set-up pages, a story's
 * slides, the parts of a backup — the done ones filled, the current one filling, the rest dim.
 *
 * <p>Each segment has its own spring, so moving on fills the next one while the last settles; the current segment
 * can carry its own 0..1 progress (a story timer, a step's work). Optional step label under it ("2 / 5 · Wi-Fi").
 */
public class ParcaSegmentliIlerleme extends View {

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mR = new RectF();
    private LoxySpringValue[] mDolu = new LoxySpringValue[0];
    private int mSayi;
    private int mSimdiki;
    private float mIcIlerleme;
    private String[] mAdlar;
    private boolean mEtiket;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private Boolean mKoyu;

    public ParcaSegmentliIlerleme(Context c) {
        this(c, null);
    }

    public ParcaSegmentliIlerleme(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        sayi(4);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaSegmentliIlerleme sayi(int n) {
        n = Math.max(1, Math.min(20, n));
        LoxySpringValue[] yeni = new LoxySpringValue[n];
        for (int i = 0; i < n; i++) {
            yeni[i] = i < mDolu.length ? mDolu[i]
                    : new LoxySpringValue(0f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_SMOOTH),
                            (v, h, s) -> invalidate());
        }
        mDolu = yeni;
        mSayi = n;
        mSimdiki = Math.min(mSimdiki, n - 1);
        guncelle(false);
        requestLayout();
        return this;
    }

    /** Step names (for the label and accessibility). */
    public ParcaSegmentliIlerleme adlar(String... a) {
        mAdlar = a;
        if (a != null && a.length != mSayi) sayi(a.length);
        guncelle(false);
        return this;
    }

    /** Shows "2 / 5 · name" under the bar. */
    public ParcaSegmentliIlerleme etiket(boolean goster) {
        mEtiket = goster;
        requestLayout();
        invalidate();
        return this;
    }

    /** The current step [i] (0-based) and how far into it ([ic] 0..1; 0 for a plain step bar). */
    public ParcaSegmentliIlerleme adim(int i, float ic) {
        mSimdiki = Math.max(0, Math.min(mSayi - 1, i));
        mIcIlerleme = Math.max(0f, Math.min(1f, ic));
        guncelle(true);
        return this;
    }

    public int adim() {
        return mSimdiki;
    }

    /** Next step (or stays on the last). */
    public ParcaSegmentliIlerleme ileri() {
        return adim(Math.min(mSayi - 1, mSimdiki + 1), 0f);
    }

    public ParcaSegmentliIlerleme geri() {
        return adim(Math.max(0, mSimdiki - 1), 0f);
    }

    /** Every segment filled (the last step done). */
    public ParcaSegmentliIlerleme tamam() {
        for (LoxySpringValue v : mDolu) v.animateTo(1f);
        mSimdiki = mSayi - 1;
        mIcIlerleme = 1f;
        erisim();
        return this;
    }

    public ParcaSegmentliIlerleme renk(int[] cift) {
        mRenk = cift;
        invalidate();
        return this;
    }

    public ParcaSegmentliIlerleme koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    private void guncelle(boolean yayla) {
        for (int i = 0; i < mSayi; i++) {
            float hedef = i < mSimdiki ? 1f : i == mSimdiki ? Math.max(mIcIlerleme, 0f) : 0f;
            // a plain step bar shows the current step as a short head start, so where you are reads
            if (i == mSimdiki && mIcIlerleme == 0f) hedef = 0.18f;
            if (yayla && isAttachedToWindow()) mDolu[i].animateTo(hedef);
            else mDolu[i].snapTo(hedef);
        }
        erisim();
        invalidate();
    }

    private String ad(int i) {
        return mAdlar != null && i < mAdlar.length ? mAdlar[i] : null;
    }

    private void erisim() {
        String a = ad(mSimdiki);
        String m = "Adım " + (mSimdiki + 1) + " / " + mSayi + (a != null ? ", " + a : "");
        setContentDescription(m);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ size and drawing

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(280 * d);
        float h = 5 * d + (mEtiket ? 22 * d : 0f);
        setMeasuredDimension(w, resolveSize(Math.round(h) + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int renk = LoxyColors.pick(mRenk, koyu);
        float sol = getPaddingLeft();
        float sag = getWidth() - getPaddingRight();
        float bos = 4 * d;
        float kal = 5 * d;
        float y = getPaddingTop();
        float seg = (sag - sol - bos * (mSayi - 1)) / mSayi;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < mSayi; i++) {
            float x = rtl ? sag - (i + 1) * seg - i * bos : sol + i * (seg + bos);
            mR.set(x, y, x + seg, y + kal);
            mBoya.setColor(koyu ? 0x3DFFFFFF : 0x1F000000);
            LoxySquircle.draw(c, mR, kal / 2f, mBoya);
            float k = Math.max(0f, Math.min(1f, mDolu[i].value()));
            if (k > 0.001f) {
                float gen = Math.max(kal, seg * k);
                if (rtl) mR.set(x + seg - gen, y, x + seg, y + kal);
                else mR.set(x, y, x + gen, y + kal);
                mBoya.setColor(renk);
                ParcaKenar.dolu(c, mR, kal / 2f, mBoya, d);
            }
        }
        if (mEtiket) {
            String a = ad(mSimdiki);
            String m = (mSimdiki + 1) + " / " + mSayi + (a != null ? "  ·  " + a : "");
            mYazi.setColor(ramp.labelSecondary);
            mYazi.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            c.drawText(m, rtl ? sag : sol, y + kal + 17 * d, mYazi);
        }
    }
}
