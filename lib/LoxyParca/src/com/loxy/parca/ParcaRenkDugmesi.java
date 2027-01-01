/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.function.BooleanSupplier;

/** A colour one can choose: a dot ({@link ParcaRenkNoktasi}) that sinks under the finger and springs into a ring when chosen. */
public final class ParcaRenkDugmesi extends View {
    private final float d;
    private final float mCap;
    private final ParcaRenkNoktasi.Fircalar mFircalar;
    private final BooleanSupplier mKoyu;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mHalka;
    private final LoxySpringValue mBasma;
    private final LoxySpringValue mGiris;
    private String mDeger = "";
    private boolean mOtomatik;
    private Paint mTayf;
    private int mBu;

    /** One colour by itself: [renk] in a dot of [cap] dp, said as [ad]. */
    public ParcaRenkDugmesi(Context c, float cap, int renk, String ad) {
        this(c, cap, new ParcaRenkNoktasi.Fircalar(c.getResources().getDisplayMetrics().density),
                () -> (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        mBu = renk;
        setContentDescription(ad);
    }

    ParcaRenkDugmesi(Context c, float cap, ParcaRenkNoktasi.Fircalar fircalar, BooleanSupplier koyu) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mCap = cap;
        mFircalar = fircalar;
        mKoyu = koyu;
        mHalka = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.ONAY), (v, h, s) -> invalidate());
        mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mGiris = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
        mBoya.setStyle(Paint.Style.STROKE);
        setClickable(true);
        setFocusable(true);
    }

    void rol(ParcaRenkPaneli.Rol r) {
        mDeger = r.deger;
        mOtomatik = r.deger.isEmpty();
        mBu = r.renk | 0xFF000000;
        setContentDescription(r.tamAd);
    }

    /** The value it stands for. */
    String deger() {
        return mDeger;
    }

    public void renk(int argb) {
        mBu = argb;
        invalidate();
    }

    /** The way to every other colour: a ring of all of them around the last one chosen there (0 = none yet). */
    void tayf(int icinde) {
        if (mTayf == null) {
            mTayf = new Paint(Paint.ANTI_ALIAS_FLAG);
            mTayf.setStyle(Paint.Style.STROKE);
            int[] renkler = new int[7];
            for (int i = 0; i < renkler.length; i++) renkler[i] = Color.HSVToColor(new float[] {i * 60f % 360f, 0.85f, 1f});
            mTayf.setShader(new SweepGradient(0f, 0f, renkler, null));
        }
        renk(icinde);
    }

    /** It has just come: it grows out of its place. */
    void gir() {
        mGiris.snapTo(0f);
        mGiris.animateTo(1f);
    }

    /** Whether it is the chosen one; [yayla] = its ring springs in. */
    public void secili(boolean s, boolean yayla) {
        setSelected(s);
        if (yayla) mHalka.animateTo(s ? 1f : 0f);
        else mHalka.snapTo(s ? 1f : 0f);
    }

    @Override
    protected void dispatchSetPressed(boolean basili) {
        super.dispatchSetPressed(basili);
        if (isClickable()) mBasma.animateTo(basili ? 1f : 0f);
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float tam = mCap / 2f * d * Math.max(0f, mGiris.value()) * (1f - 0.1f * mBasma.value());
        float halka = Math.max(0f, Math.min(1f, mHalka.value()));
        // the chosen one makes room for its ring
        float r = tam - 5f * d * halka;
        boolean koyu = mKoyu.getAsBoolean();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        if (mTayf != null) {
            float en = r * 0.3f;
            mTayf.setStrokeWidth(en);
            c.save();
            c.translate(x, y);
            c.drawCircle(0f, 0f, r - en / 2f, mTayf);
            c.restore();
            ParcaKenar.daire(c, x, y, r, ramp.raised, koyu, d);
            if (mBu != 0) ParcaRenkNoktasi.ciz(c, mFircalar, x, y, r - en - 2f * d, mBu, false, koyu, d);
        } else {
            ParcaRenkNoktasi.ciz(c, mFircalar, x, y, r, mBu, mOtomatik, koyu, d);
        }
        if (halka > 0.01f) {
            mBoya.setStrokeWidth(2.5f * d);
            mBoya.setColor(ramp.labelPrimary);
            mBoya.setAlpha(Math.round(Color.alpha(ramp.labelPrimary) * halka));
            c.drawCircle(x, y, tam - 1.25f * d, mBoya);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName((isClickable() ? android.widget.RadioButton.class : android.widget.ImageView.class).getName());
        info.setCheckable(isClickable());
        info.setChecked(isSelected());
    }
}
