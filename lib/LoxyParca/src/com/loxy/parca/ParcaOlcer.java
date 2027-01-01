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
import android.graphics.SweepGradient;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Gauge (item 159.6, "Ölçer: çizgisel/dairesel, aksesuar boyu, renk gradyanlı"): a value inside a range, read at a
 * glance.
 *
 * <ul>
 *   <li>{@link Bicim#CIZGI}: a capsule track; filled to the value, or — with a gradient — the whole track in the
 *       gradient and a ringed marker at the value (the way the system shows air quality or UV).
 *   <li>{@link Bicim#DAIRE}: an open ring (a 270° arc, the gap at the bottom), the value in the middle, the range's
 *       ends under the gap.
 *   <li>{@link Bicim#AKSESUAR}: the small circular lock-screen size (about 54 dp): a thin open ring, a symbol or the
 *       value inside, the range's ends tiny under it.
 * </ul>
 *
 * <p>The value moves on a spring; the marker swells a little while it moves. Only real values are shown — what the
 * caller measures (battery, storage, volume, brightness…).
 */
public class ParcaOlcer extends View {

    public enum Bicim {
        CIZGI, DAIRE, AKSESUAR
    }

    private final float d;
    private final Paint mIz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDolu = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIsaret = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mDeger;
    private final TextPaint mUc;
    private final TextPaint mBaslik;
    private final RectF mR = new RectF();
    private final Matrix mM = new Matrix();
    private final LoxySpringValue mYay;
    private final LoxySpringValue mHareket;
    private Bicim mBicim = Bicim.CIZGI;
    private float mMin = 0f;
    private float mMax = 1f;
    private float mDegerHedef;
    private String mDegerYazi;
    private String mMinYazi;
    private String mMaxYazi;
    private String mBaslikYazi;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private int[][] mGradyan;
    private int mSembol = -1;
    private ParcaSembol mSembolCizim;
    private Boolean mKoyu;

    public ParcaOlcer(Context c) {
        this(c, null);
    }

    public ParcaOlcer(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mIz.setStyle(Paint.Style.STROKE);
        mIz.setStrokeCap(Paint.Cap.ROUND);
        mDolu.setStyle(Paint.Style.STROKE);
        mDolu.setStrokeCap(Paint.Cap.ROUND);
        mDeger = ParcaYazi.boya(ParcaYazi.Stil.BASLIK2, d);
        mDeger.setTextAlign(Paint.Align.CENTER);
        mUc = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mUc.setTextAlign(Paint.Align.CENTER);
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT_KALIN, d);
        mHareket = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
        mYay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            mHareket.animateTo(s ? 0f : Math.min(1f, Math.abs(h) * 0.6f));
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaOlcer bicim(Bicim b) {
        mBicim = b;
        mDeger.set(ParcaYazi.boya(b == Bicim.AKSESUAR ? ParcaYazi.Stil.GOVDE_KALIN : ParcaYazi.Stil.BASLIK2, d));
        mDeger.setTextAlign(Paint.Align.CENTER);
        sembolHazirla();
        requestLayout();
        invalidate();
        return this;
    }

    /** The range. */
    public ParcaOlcer aralik(float min, float max) {
        mMin = min;
        mMax = max > min ? max : min + 1f;
        return this;
    }

    /** The value (clamped to the range) and how to write it ("%62", "14°"); null writes nothing. */
    public ParcaOlcer deger(float v, String yazi) {
        mDegerHedef = Math.max(mMin, Math.min(mMax, v));
        mDegerYazi = yazi;
        float k = (mDegerHedef - mMin) / (mMax - mMin);
        if (isAttachedToWindow() && isLaidOut()) mYay.animateTo(k);
        else mYay.snapTo(k);
        setContentDescription((mBaslikYazi != null ? mBaslikYazi + " " : "") + (yazi != null ? yazi
                : Math.round(k * 100) + " yüzde"));
        return this;
    }

    /** What the range's ends say ("0", "100", "Düşük", "Yüksek"). */
    public ParcaOlcer uclar(String min, String max) {
        mMinYazi = min;
        mMaxYazi = max;
        requestLayout();
        invalidate();
        return this;
    }

    /** A title above the line gauge ("Pil"). */
    public ParcaOlcer baslik(String b) {
        mBaslikYazi = b;
        requestLayout();
        invalidate();
        return this;
    }

    /** The colour (a system pair). */
    public ParcaOlcer renk(int[] cift) {
        mRenk = cift;
        mGradyan = null;
        invalidate();
        return this;
    }

    /** A gradient along the range from the first pair to the last (green → yellow → red). */
    public ParcaOlcer gradyan(int[]... ciftler) {
        mGradyan = ciftler != null && ciftler.length >= 2 ? ciftler : null;
        invalidate();
        return this;
    }

    /** A symbol inside the accessory gauge instead of the value. */
    public ParcaOlcer sembol(int id) {
        mSembol = id;
        sembolHazirla();
        invalidate();
        return this;
    }

    public ParcaOlcer koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    /** Fills from the start again (when it comes into sight). */
    public void oynat() {
        mYay.snapTo(0f);
        mYay.animateTo((mDegerHedef - mMin) / (mMax - mMin));
    }

    private void sembolHazirla() {
        if (mSembol < 0) {
            mSembolCizim = null;
            return;
        }
        mSembolCizim = ParcaSembol.of(mSembol, ParcaSembol.Agirlik.YARI_KALIN);
        mSembolCizim.setCallback(this);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mSembolCizim || super.verifyDrawable(who);
    }

    /** The colour at [k] 0..1 along the range. */
    private int renkBurada(float k, boolean koyu) {
        if (mGradyan == null) return LoxyColors.pick(mRenk, koyu);
        float p = Math.max(0f, Math.min(1f, k)) * (mGradyan.length - 1);
        int i = Math.min(mGradyan.length - 2, (int) p);
        return LoxyColors.mix(LoxyColors.pick(mGradyan[i], koyu), LoxyColors.pick(mGradyan[i + 1], koyu), p - i);
    }

    private int[] gradyanRenkleri(boolean koyu) {
        int[] r = new int[mGradyan.length];
        for (int i = 0; i < r.length; i++) r[i] = LoxyColors.pick(mGradyan[i], koyu);
        return r;
    }

    // ------------------------------------------------------------------ layout and drawing

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w;
        int h;
        switch (mBicim) {
            case DAIRE: {
                int boy = Math.round(132 * d);
                w = resolveSize(boy + getPaddingLeft() + getPaddingRight(), wSpec);
                int ic = Math.min(w - getPaddingLeft() - getPaddingRight(), boy);
                h = resolveSize(ic + getPaddingTop() + getPaddingBottom(), hSpec);
                break;
            }
            case AKSESUAR: {
                int boy = Math.round(54 * d);
                w = resolveSize(boy + getPaddingLeft() + getPaddingRight(), wSpec);
                h = resolveSize(boy + getPaddingTop() + getPaddingBottom(), hSpec);
                break;
            }
            default: {
                w = resolveSize(Math.round(240 * d), wSpec);
                float ic = 8 * d + (mMinYazi != null || mMaxYazi != null ? 14 * d : 0f);
                if (mBaslikYazi != null) ic += 20 * d;
                h = resolveSize(Math.round(ic) + getPaddingTop() + getPaddingBottom(), hSpec);
                break;
            }
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        switch (mBicim) {
            case DAIRE:
                daire(c, koyu, ramp, false);
                break;
            case AKSESUAR:
                daire(c, koyu, ramp, true);
                break;
            default:
                cizgi(c, koyu, ramp);
                break;
        }
    }

    private void cizgi(Canvas c, boolean koyu, LoxyColors.Ramp ramp) {
        float sol = getPaddingLeft();
        float sag = getWidth() - getPaddingRight();
        float y = getPaddingTop();
        if (mBaslikYazi != null) {
            mBaslik.setColor(ramp.labelPrimary);
            mBaslik.setTextAlign(Paint.Align.LEFT);
            c.drawText(mBaslikYazi, sol, y + 14 * d, mBaslik);
            if (mDegerYazi != null) {
                mBaslik.setColor(ramp.labelSecondary);
                mBaslik.setTextAlign(Paint.Align.RIGHT);
                c.drawText(mDegerYazi, sag, y + 14 * d, mBaslik);
            }
            y += 20 * d;
        }
        // as thick as a slider's track
        float kal = 6 * d;
        float iy = y + kal / 2f;
        float k = Math.max(0f, Math.min(1f, mYay.value()));
        if (mGradyan != null) {
            // whole track in the gradient, a ringed marker at the value
            mDolu.setStyle(Paint.Style.FILL);
            mDolu.setShader(new LinearGradient(sol, 0, sag, 0, gradyanRenkleri(koyu), null, Shader.TileMode.CLAMP));
            mR.set(sol, iy - kal / 2f, sag, iy + kal / 2f);
            LoxySquircle.draw(c, mR, kal / 2f, mDolu);
            mDolu.setShader(null);
            float x = sol + kal / 2f + (sag - sol - kal) * k;
            float r = kal * (0.85f + 0.25f * mHareket.value());
            mIsaret.setStyle(Paint.Style.FILL);
            mIsaret.setColor(koyu ? 0xFF000000 : 0xFFFFFFFF);
            c.drawCircle(x, iy, r + 2.5f * d, mIsaret);
            mIsaret.setColor(renkBurada(k, koyu));
            c.drawCircle(x, iy, r, mIsaret);
        } else {
            mDolu.setStyle(Paint.Style.FILL);
            mDolu.setShader(null);
            int renk = LoxyColors.pick(mRenk, koyu);
            mDolu.setColor(com.loxy.common.LoxyTint.deep(renk, koyu));
            mR.set(sol, iy - kal / 2f, sag, iy + kal / 2f);
            LoxySquircle.draw(c, mR, kal / 2f, mDolu);
            if (k > 0.002f) {
                mDolu.setColor(renk);
                mR.set(sol, iy - kal / 2f, sol + Math.max(kal, (sag - sol) * k), iy + kal / 2f);
                ParcaKenar.dolu(c, mR, kal / 2f, mDolu, d);
            }
        }
        if (mMinYazi != null || mMaxYazi != null) {
            mUc.setColor(ramp.labelSecondary);
            float ty = iy + kal / 2f + 12 * d;
            if (mMinYazi != null) {
                mUc.setTextAlign(Paint.Align.LEFT);
                c.drawText(mMinYazi, sol, ty, mUc);
            }
            if (mMaxYazi != null) {
                mUc.setTextAlign(Paint.Align.RIGHT);
                c.drawText(mMaxYazi, sag, ty, mUc);
            }
            mUc.setTextAlign(Paint.Align.CENTER);
        }
    }

    private void daire(Canvas c, boolean koyu, LoxyColors.Ramp ramp, boolean kucuk) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float boy = Math.min(w, h);
        float cx = getPaddingLeft() + w / 2f;
        float cy = getPaddingTop() + h / 2f;
        float kal = kucuk ? Math.max(4 * d, boy * 0.085f) : boy * 0.1f;
        float r = boy / 2f - kal / 2f - (kucuk ? 0 : 1 * d);
        float bas = 135f;
        float sup = 270f;
        float k = Math.max(0f, Math.min(1f, mYay.value()));
        mR.set(cx - r, cy - r, cx + r, cy + r);
        mIz.setStrokeWidth(kal);
        mDolu.setStrokeWidth(kal);
        mDolu.setStyle(Paint.Style.STROKE);
        if (mGradyan != null) {
            int[] renkler = gradyanRenkleri(koyu);
            float[] konum = new float[renkler.length];
            for (int i = 0; i < konum.length; i++) konum[i] = (sup / 360f) * i / (konum.length - 1);
            SweepGradient g = new SweepGradient(cx, cy, renkler, konum);
            mM.setRotate(bas, cx, cy);
            g.setLocalMatrix(mM);
            mDolu.setShader(g);
            c.drawArc(mR, bas, sup, false, mDolu);
            mDolu.setShader(null);
            // a gap-ringed marker at the value
            double a = Math.toRadians(bas + sup * k);
            float mx = cx + (float) Math.cos(a) * r;
            float my = cy + (float) Math.sin(a) * r;
            float mr = kal * (0.62f + 0.18f * mHareket.value());
            mIsaret.setStyle(Paint.Style.FILL);
            mIsaret.setColor(koyu ? 0xFF000000 : 0xFFFFFFFF);
            c.drawCircle(mx, my, mr + kal * 0.32f, mIsaret);
            mIsaret.setColor(renkBurada(k, koyu));
            c.drawCircle(mx, my, mr, mIsaret);
        } else {
            int renk = LoxyColors.pick(mRenk, koyu);
            mIz.setColor(com.loxy.common.LoxyTint.deep(renk, koyu));
            c.drawArc(mR, bas, sup, false, mIz);
            if (k > 0.002f) {
                mDolu.setColor(renk);
                c.drawArc(mR, bas, Math.max(0.5f, sup * k), false, mDolu);
            }
        }
        // inside: a symbol, else the value
        if (kucuk && mSembolCizim != null) {
            float s = boy * 0.36f;
            mSembolCizim.setTint(ramp.labelPrimary);
            mSembolCizim.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f - boy * 0.02f),
                    Math.round(cx + s / 2f), Math.round(cy + s / 2f - boy * 0.02f));
            mSembolCizim.draw(c);
        } else if (mDegerYazi != null) {
            mDeger.setColor(ramp.labelPrimary);
            float sigdir = mDeger.getTextSize();
            float maks = r * 1.5f;
            if (mDeger.measureText(mDegerYazi) > maks) {
                mDeger.setTextSize(sigdir * maks / mDeger.measureText(mDegerYazi));
            }
            c.drawText(mDegerYazi, cx, ParcaYazi.ortaTaban(mDeger, cy), mDeger);
            mDeger.setTextSize(sigdir);
        }
        if (!kucuk && mBaslikYazi != null) {
            mBaslik.setTextAlign(Paint.Align.CENTER);
            mBaslik.setColor(ramp.labelSecondary);
            c.drawText(mBaslikYazi, cx, cy + r * 0.42f, mBaslik);
        }
        // the range's ends under the gap
        if (mMinYazi != null || mMaxYazi != null) {
            mUc.setColor(ramp.labelSecondary);
            float uy = cy + r * 0.86f + (kucuk ? 2 * d : 4 * d);
            float ux = r * 0.62f;
            if (kucuk) mUc.setTextSize(Math.max(8 * d, boy * 0.16f));
            if (mMinYazi != null) c.drawText(mMinYazi, cx - ux, uy, mUc);
            if (mMaxYazi != null) c.drawText(mMaxYazi, cx + ux, uy, mUc);
            if (kucuk) mUc.setTextSize(ParcaYazi.Stil.ACIKLAMA2.sp * getResources().getDisplayMetrics().scaledDensity);
        }
    }
}
