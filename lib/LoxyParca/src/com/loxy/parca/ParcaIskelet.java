/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Loading skeleton (item 159.3, "Yükleme iskeleti (shimmer)"): the shape of what is coming — rounded blocks where
 * the avatar, the lines and the picture will be — with a soft light passing over them while the real data loads.
 *
 * <p>Templates: {@link Sablon#SATIR} (a round avatar and two lines, for lists), {@link Sablon#KART} (a picture block
 * and two lines), {@link Sablon#METIN} (a paragraph, the last line shorter), {@link Sablon#IZGARA} (squircle tiles).
 * The light runs on a spring that starts again when it settles, so even the loop is spring motion; with reduced
 * motion the blocks just sit still. {@link #bitti} fades the skeleton out on a spring when the data is there.
 */
public class ParcaIskelet extends View {

    public enum Sablon {
        SATIR, KART, METIN, IZGARA
    }

    private final float d;
    private final Paint mBlok = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIsik = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mM = new Matrix();
    private final List<RectF> mBloklar = new ArrayList<>();
    private final List<Float> mYaricap = new ArrayList<>();
    private final LoxySpringValue mFaz;
    private final LoxySpringValue mSolma;
    private Sablon mSablon = Sablon.SATIR;
    private int mTekrar = 3;
    private Boolean mKoyu;
    private LinearGradient mGradyan;
    private boolean mCalisiyor;
    private Runnable mBittiSonra;

    public ParcaIskelet(Context c) {
        this(c, null);
    }

    public ParcaIskelet(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        // a slow, critically damped glide 0 → 1; when it settles it starts again (a spring loop, no duration)
        mFaz = new LoxySpringValue(0f, new float[] {38f, 1f}, (v, h, s) -> {
            invalidate();
            // snapTo also reports "settled": restart only when the light really reached the end
            if (s && mCalisiyor && v > 0.99f) {
                postOnAnimation(this::isikBaslat);
            }
        });
        mSolma = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            setAlpha(Math.max(0f, Math.min(1f, v)));
            if (s && v < 0.02f) {
                mCalisiyor = false;
                setVisibility(GONE);
                if (mBittiSonra != null) {
                    Runnable r = mBittiSonra;
                    mBittiSonra = null;
                    r.run();
                }
            }
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Yükleniyor");
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaIskelet sablon(Sablon s) {
        mSablon = s;
        requestLayout();
        invalidate();
        return this;
    }

    /** How many rows (SATIR, KART), lines (METIN) or tiles (IZGARA). */
    public ParcaIskelet tekrar(int n) {
        mTekrar = Math.max(1, n);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaIskelet koyu(Boolean koyu) {
        mKoyu = koyu;
        mGradyan = null;
        invalidate();
        return this;
    }

    /** The data is there: fades away on a spring, then runs [sonra] (show the real content there). */
    public void bitti(Runnable sonra) {
        mBittiSonra = sonra;
        mSolma.animateTo(0f);
    }

    /** Back to loading (shown again). */
    public void yeniden() {
        setVisibility(VISIBLE);
        mSolma.snapTo(1f);
        setAlpha(1f);
        baslat();
    }

    private void baslat() {
        if (ParcaYay.hareketAzalt(getContext())) return;
        if (!mCalisiyor) {
            mCalisiyor = true;
            isikBaslat();
        }
    }

    private void isikBaslat() {
        if (!mCalisiyor || !isAttachedToWindow()) return;
        mFaz.snapTo(0f);
        mFaz.animateTo(1f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE && mSolma.value() > 0.5f) baslat();
    }

    @Override
    protected void onDetachedFromWindow() {
        mCalisiyor = false;
        mFaz.stop();
        super.onDetachedFromWindow();
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout

    private float satirBoyu() {
        switch (mSablon) {
            case KART:
                return 236 * d;
            case METIN:
                return 22 * d;
            case IZGARA:
                return 0f;
            default:
                return 64 * d;
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(320 * d);
        float h;
        if (mSablon == Sablon.IZGARA) {
            int sutun = 3;
            float bos = 4 * d;
            float kare = (w - getPaddingLeft() - getPaddingRight() - bos * (sutun - 1)) / sutun;
            int satir = (mTekrar + sutun - 1) / sutun;
            h = satir * kare + (satir - 1) * bos;
        } else {
            h = satirBoyu() * mTekrar;
        }
        setMeasuredDimension(w, resolveSize(Math.round(h) + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        bloklariKur();
        mGradyan = null;
    }

    private void blok(float l, float t, float r, float b, float rad) {
        mBloklar.add(new RectF(l, t, r, b));
        mYaricap.add(rad);
    }

    /** The blocks of the template, laid out once per size. */
    private void bloklariKur() {
        mBloklar.clear();
        mYaricap.clear();
        float sol = getPaddingLeft();
        float sag = getWidth() - getPaddingRight();
        float y = getPaddingTop();
        float gen = sag - sol;
        switch (mSablon) {
            case SATIR:
                for (int i = 0; i < mTekrar; i++) {
                    float cy = y + 32 * d;
                    float av = 40 * d;
                    blok(sol, cy - av / 2f, sol + av, cy + av / 2f, av / 2f);
                    float x = sol + av + 14 * d;
                    // lines of different lengths so a list does not look like a wall
                    float uz1 = 0.55f + 0.12f * ((i * 37) % 3);
                    float uz2 = 0.35f + 0.1f * ((i * 53) % 3);
                    blok(x, cy - 12 * d, x + (sag - x) * uz1, cy - 2 * d, 5 * d);
                    blok(x, cy + 4 * d, x + (sag - x) * uz2, cy + 12 * d, 4 * d);
                    y += satirBoyu();
                }
                break;
            case KART:
                for (int i = 0; i < mTekrar; i++) {
                    blok(sol, y, sag, y + 164 * d, 22 * d);
                    blok(sol + 4 * d, y + 180 * d, sol + gen * 0.7f, y + 194 * d, 7 * d);
                    blok(sol + 4 * d, y + 202 * d, sol + gen * 0.45f, y + 214 * d, 6 * d);
                    y += satirBoyu();
                }
                break;
            case METIN:
                for (int i = 0; i < mTekrar; i++) {
                    float son = i == mTekrar - 1 ? 0.6f : (i % 4 == 2 ? 0.92f : 1f);
                    blok(sol, y + 5 * d, sol + gen * son, y + 17 * d, 6 * d);
                    y += satirBoyu();
                }
                break;
            case IZGARA: {
                int sutun = 3;
                float bos = 4 * d;
                float kare = (gen - bos * (sutun - 1)) / sutun;
                for (int i = 0; i < mTekrar; i++) {
                    float x = sol + (i % sutun) * (kare + bos);
                    float t = y + (i / sutun) * (kare + bos);
                    blok(x, t, x + kare, t + kare, 12 * d);
                }
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        int taban = LoxyColors.ramp(koyu).raised;
        int isik = LoxyColors.mix(taban, 0xFFFFFFFF, koyu ? 0.10f : 0.6f);
        mBlok.setColor(taban);
        for (int i = 0; i < mBloklar.size(); i++) LoxySquircle.draw(c, mBloklar.get(i), mYaricap.get(i), mBlok);
        if (!mCalisiyor) return;
        // the light: a soft diagonal band from beyond the left edge to beyond the right, drawn only on the blocks
        float w = getWidth();
        float band = Math.max(120 * d, w * 0.45f);
        if (mGradyan == null) {
            int s = isik & 0x00FFFFFF;
            mGradyan = new LinearGradient(0, 0, band, 0, new int[] {s, isik, s}, new float[] {0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP);
        }
        float x = -band + (w + band) * Math.max(0f, Math.min(1f, mFaz.value()));
        mM.setRotate(14f);
        mM.postTranslate(x, 0);
        mGradyan.setLocalMatrix(mM);
        mIsik.setShader(mGradyan);
        for (int i = 0; i < mBloklar.size(); i++) {
            RectF r = mBloklar.get(i);
            if (r.right < x - band * 0.2f || r.left > x + band * 1.2f) continue;
            LoxySquircle.draw(c, r, mYaricap.get(i), mIsik);
        }
    }
}
