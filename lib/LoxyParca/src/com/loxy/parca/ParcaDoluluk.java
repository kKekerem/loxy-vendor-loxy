/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * How full something is, as one thick bar across the page: a battery (one share) or a storage (a share for every kind
 * of file, in the colours their amounts have in the list under it). Only shows; nothing to drag.
 */
public class ParcaDoluluk extends View {

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final LoxySpringValue mYol;
    private float[] mPaylar = new float[0];
    private int[] mRenkler = new int[0];
    private boolean mKoyu;
    private ParcaSembol mSembol;

    public ParcaDoluluk(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mYol = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
    }

    /** Shares of the whole (0..1 each, together at most 1) and their colour pairs. */
    public ParcaDoluluk paylar(float[] paylar, int[]... renkler) {
        boolean ilk = mPaylar.length == 0;
        mPaylar = paylar.clone();
        mRenkler = new int[renkler.length];
        for (int i = 0; i < renkler.length; i++) mRenkler[i] = LoxyColors.pick(renkler[i], mKoyu);
        // comes from empty the first time it is seen; after that it stays where it is
        if (ilk && isAttachedToWindow()) {
            mYol.snapTo(0f);
            mYol.animateTo(1f);
        }
        invalidate();
        return this;
    }

    /** Before {@link #paylar}: the colours are picked for it. */
    public ParcaDoluluk koyu(boolean k) {
        mKoyu = k;
        return this;
    }

    /** A symbol at the start of the bar (charging); -1 = none. */
    public ParcaDoluluk sembol(int s) {
        mSembol = s < 0 ? null : ParcaSembol.of(s, ParcaSembol.Agirlik.KALIN).optik();
        invalidate();
        return this;
    }

    public ParcaDoluluk aciklama(String a) {
        setContentDescription(a);
        return this;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(320 * d), wSpec), resolveSize(Math.round(56 * d), hSpec));
    }

    private void parca(Canvas c, float sol, float sag, float w, float h, int renk, boolean r2l) {
        mR.set(r2l ? w - sag : sol, 0, r2l ? w - sol : sag, h);
        mBoya.setColor(renk);
        ParcaKenar.govde(c, mR, Math.min(h, mR.width()) / 2f, mBoya, mKoyu, d);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float kose = h / 2f;
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float q = Math.max(0f, Math.min(1f, mYol.value()));
        if (mPaylar.length == 1) {
            // one level: the same colour nearly out behind it
            int bos = LoxyColors.track(mRenkler[0], mKoyu);
            mR.set(0, 0, w, h);
            mBoya.setColor(bos);
            ParcaKenar.govde(c, mR, kose, mBoya, mKoyu, d);
            parca(c, 0f, Math.max(h, w * mPaylar[0] * q), w, h, mRenkler[0], r2l);
        } else {
            // every kind a capsule of its own; what is left over is the last one
            float ara = 4f * d;
            float x = 0f;
            float dolu = 0f;
            float yer = w - ara * mPaylar.length;
            for (int i = 0; i < mPaylar.length; i++) {
                float en = Math.max(h * 0.5f, yer * mPaylar[i] * q);
                parca(c, x, x + en, w, h, mRenkler[i % mRenkler.length], r2l);
                x += en + ara;
                dolu += mPaylar[i];
            }
            if (dolu < 0.995f && w - x > h * 0.5f) parca(c, x, w, w, h, LoxyColors.ramp(mKoyu).raised, r2l);
        }
        if (mSembol == null) return;
        float g = h * 0.46f;
        float cx = r2l ? w - h / 2f : h / 2f;
        mSembol.setTint(0xFFFFFFFF);
        mSembol.setBounds(Math.round(cx - g / 2f), Math.round((h - g) / 2f), Math.round(cx + g / 2f), Math.round((h + g) / 2f));
        mSembol.draw(c);
    }
}
