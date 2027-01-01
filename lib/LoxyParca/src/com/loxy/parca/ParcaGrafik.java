/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Charts (item 161.1, "Grafikler: çubuk, çizgi, alan, halka; seçince değer balonu"), Loxy's own.
 *
 * <ul>
 *   <li><b>Bar</b>: continuous-corner bars (top corners), the reference's health look; <b>line</b>: a smooth curve
 *       through the points; <b>area</b>: the curve over a fill that fades to nothing; <b>ring</b>: the shares of a
 *       whole around a ring, the total in the middle.</li>
 *   <li>Every value rides its own spring: a new chart grows in (each bar a moment after the one before), a changed
 *       value moves to its new height.</li>
 *   <li>Scale: three soft grid lines at round numbers, their values at the trailing edge; labels under the points,
 *       thinned to fit. An optional goal line ({@link #hedef}), dashed, with its own label.</li>
 *   <li>Selection: touch and drag along the chart — the nearest point is picked (a tick at each one), the others
 *       dim, a capsule bubble above it says its value and label. In a ring the touched share comes out a little and
 *       the middle says what it is. The bubble goes when the finger lifts.</li>
 *   <li>Numbers in Turkish style (1.250 · 3,5) with the unit ({@link #birim}).</li>
 *   <li>Accessibility: a summary (count, smallest, largest, total) and each value through scroll actions.</li>
 * </ul>
 */
public class ParcaGrafik extends View {

    public enum Tur {
        CUBUK, CIZGI, ALAN, HALKA
    }

    private static final int[][] PALET = {LoxyColors.BLUE, LoxyColors.GREEN, LoxyColors.ORANGE, LoxyColors.PINK,
            LoxyColors.PURPLE, LoxyColors.TEAL, LoxyColors.YELLOW, LoxyColors.INDIGO, LoxyColors.MINT,
            LoxyColors.RED};

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCizgi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mEtiket;
    private final TextPaint mBalonDeger;
    private final TextPaint mBalonEtiket;
    private final TextPaint mOrtaDeger;
    private final Path mYol = new Path();
    private final RectF mR = new RectF();
    private final RectF mAlan = new RectF();
    private final NumberFormat mSayi = NumberFormat.getInstance(new Locale("tr", "TR"));
    private final List<LoxySpringValue> mDegerler = new ArrayList<>();
    private final LoxySpringValue mOlcek;
    private final LoxySpringValue mSecimX;
    private final LoxySpringValue mSecimGor;
    private Tur mTur = Tur.CUBUK;
    private float[] mHam = new float[0];
    private String[] mEtiketler = new String[0];
    private String mBirim = "";
    private Float mHedef;
    private String mHedefAdi;
    private Integer mRenk;
    private Boolean mKoyuZorla;
    private int mSecili = -1;
    private boolean mIlkKez = true;
    private boolean mKutuda;
    private int mOne = -1;
    private float mUst = 1f;

    public ParcaGrafik(Context c) {
        this(c, null);
    }

    public ParcaGrafik(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mEtiket = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mEtiket.setFontFeatureSettings("tnum");
        mBalonDeger = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mBalonDeger.setTextAlign(Paint.Align.CENTER);
        mBalonDeger.setFontFeatureSettings("tnum");
        mBalonEtiket = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mBalonEtiket.setTextAlign(Paint.Align.CENTER);
        mOrtaDeger = ParcaYazi.boya(ParcaYazi.Stil.BASLIK1, d);
        mOrtaDeger.setTextAlign(Paint.Align.CENTER);
        mOrtaDeger.setFontFeatureSettings("tnum");
        mSayi.setMaximumFractionDigits(1);
        mCizgi.setStyle(Paint.Style.STROKE);
        mCizgi.setStrokeCap(Paint.Cap.ROUND);
        mCizgi.setStrokeJoin(Paint.Join.ROUND);
        mOlcek = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        mSecimX = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
        mSecimGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaGrafik tur(Tur t) {
        mTur = t == null ? Tur.CUBUK : t;
        requestLayout();
        invalidate();
        return this;
    }

    /** The values and their labels (labels may be null or shorter). New charts grow in; changes slide. */
    public ParcaGrafik veri(float[] degerler, String[] etiketler) {
        float[] eski = mHam;
        mHam = degerler == null ? new float[0] : degerler.clone();
        mEtiketler = etiketler == null ? new String[0] : etiketler.clone();
        while (mDegerler.size() > mHam.length) mDegerler.remove(mDegerler.size() - 1).stop();
        while (mDegerler.size() < mHam.length) {
            mDegerler.add(new LoxySpringValue(0f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_BOUNCY),
                    (v, h, s) -> invalidate()));
        }
        float ust = 0f;
        for (float v : mHam) ust = Math.max(ust, v);
        if (mHedef != null) ust = Math.max(ust, mHedef);
        float yeniUst = tavan(ust);
        if (mIlkKez || eski.length == 0) mOlcek.snapTo(yeniUst);
        else mOlcek.animateTo(yeniUst);
        mUst = yeniUst;
        boolean buyu = mIlkKez && isAttachedToWindow();
        for (int i = 0; i < mHam.length; i++) {
            final LoxySpringValue s = mDegerler.get(i);
            final float hedef = mHam[i];
            if (buyu || mIlkKez) {
                s.snapTo(0f);
                // each bar a moment after the one before (grows in from the left)
                postDelayed(() -> s.animateTo(hedef), 28L * i + 60L);
            } else {
                s.animateTo(hedef);
            }
        }
        mIlkKez = false;
        mSecili = Math.min(mSecili, mHam.length - 1);
        invalidate();
        return this;
    }

    public ParcaGrafik birim(String b) {
        mBirim = b == null ? "" : b;
        invalidate();
        return this;
    }

    /** A dashed goal line at [deger] with its label ("Hedef"). */
    public ParcaGrafik hedef(Float deger, String ad) {
        mHedef = deger;
        mHedefAdi = ad;
        if (mHam.length > 0) veri(mHam, mEtiketler);
        invalidate();
        return this;
    }

    public ParcaGrafik renk(int r) {
        mRenk = r;
        invalidate();
        return this;
    }

    public ParcaGrafik koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /**
     * Inside a tile that has its own header: the chart starts right under it. The bubble then stands over the header
     * while a value is held, so the tile must not clip its children.
     */
    public ParcaGrafik kutuda(boolean k) {
        mKutuda = k;
        if (mHam.length > 0) {
            float ust = mHedef != null ? mHedef : 0f;
            for (float v : mHam) ust = Math.max(ust, v);
            mUst = tavan(ust);
            mOlcek.snapTo(mUst);
        }
        mEtiket.setTextSize((k ? 13f : ParcaYazi.Stil.ACIKLAMA2.sp) * d);
        invalidate();
        return this;
    }

    /** The largest value is the one that is written over its bar: it needs its room there. */
    boolean basliBasina() {
        if (mOne < 0 || mOne >= mHam.length) return false;
        for (float v : mHam) if (v > mHam[mOne]) return false;
        return true;
    }

    /** The value the chart is about (today): the others step back. -1 = all the same. */
    public ParcaGrafik one(int i) {
        mOne = i;
        invalidate();
        return this;
    }

    /** In a picture ({@link ParcaResim}): every value at [q] of its way, 1 = there. */
    public void resimde(float q) {
        for (int i = 0; i < mDegerler.size(); i++) mDegerler.get(i).snapTo(mHam[i] * q);
        invalidate();
    }

    /** The room above the plot for the bubble, dp; the host writes its heading there. */
    static final float BALON = 46f;

    // ------------------------------------------------------------------ numbers

    /** Where the plot ends: at a round number beside a scale; without one at the largest value (a share: at 100). */
    private float tavan(float v) {
        if (!mKutuda) return yuvarlakUst(v);
        return mBirim.equals("%") ? 100f : Math.max(0.0001f, v);
    }

    /** A round top for the scale: 1, 2, 2.5, 5 × 10^n just above [v]. */
    static float yuvarlakUst(float v) {
        if (v <= 0f) return 1f;
        double us = Math.pow(10, Math.floor(Math.log10(v)));
        // the half of each is round too: it stands beside the middle line
        double[] adim = {1, 1.2, 1.6, 2, 3, 4, 5, 6, 8, 10};
        for (double a : adim) if (a * us >= v) return (float) (a * us);
        return (float) (10 * us);
    }

    private String sayi(float v) {
        String s = mSayi.format(v);
        // Turkish writes the sign before the number
        return mBirim.isEmpty() ? s : mBirim.equals("%") ? "%" + s : s + " " + mBirim;
    }

    private String kisaSayi(float v) {
        if (v >= 1_000_000f) return mSayi.format(v / 1_000_000f) + " Mn";
        if (v >= 10_000f) return mSayi.format(Math.round(v / 1000f)) + " B";
        return mSayi.format(v);
    }

    private float toplam() {
        float t = 0f;
        for (float v : mHam) t += Math.max(0f, v);
        return t;
    }

    // ------------------------------------------------------------------ geometry

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(320 * d);
        int h = mTur == Tur.HALKA ? Math.min(w, Math.round(220 * d)) : Math.round(210 * d);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    /** The plotting area: room for the bubble above, the scale at the trailing edge, labels below. */
    private void alan(RectF out) {
        if (mKutuda) {
            // straight on a page or in a tile: no scale, the value it is about is written over it
            out.set(0, (mOne >= 0 && (mTur != Tur.CUBUK || basliBasina()) ? 30 : 8) * d, getWidth(), getHeight() - 28 * d);
            return;
        }
        float olcekEni = mEtiket.measureText(kisaSayi(mUst)) + 10 * d;
        out.set(4 * d, (mKutuda ? 8 : BALON) * d, getWidth() - olcekEni - 4 * d, getHeight() - 24 * d);
    }

    private float x(int i) {
        if (mHam.length == 0) return mAlan.left;
        float adim = mAlan.width() / mHam.length;
        return mAlan.left + adim * (i + 0.5f);
    }

    private float y(float v) {
        float ust = Math.max(0.0001f, mOlcek.value());
        return mAlan.bottom - mAlan.height() * Math.max(0f, v) / ust;
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mHam.length == 0) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        if (mTur == Tur.HALKA) {
            halka(c, ramp, koyu);
            return;
        }
        int renk = mRenk != null ? mRenk : ParcaVurgu.renk(getContext());
        alan(mAlan);
        if (!mKutuda) olcek(c, ramp);
        float sec = Math.max(0f, Math.min(1f, mSecimGor.value()));
        switch (mTur) {
            case CUBUK:
                cubuklar(c, renk, ramp, sec);
                break;
            default:
                egri(c, renk, ramp, sec, mTur == Tur.ALAN);
                break;
        }
        etiketler(c, ramp, sec);
        if (mKutuda && mOne >= 0 && mOne < mHam.length && sec < 0.99f) oneYazi(c, ramp, 1f - sec);
        if (mHedef != null) hedefCizgisi(c, ramp, koyu);
        if (sec > 0.01f && mSecili >= 0) balon(c, ramp, renk, koyu, sec);
    }

    private void olcek(Canvas c, LoxyColors.Ramp ramp) {
        float ust = mOlcek.value();
        mBoya.setColor(ramp.separator);
        mEtiket.setColor(ramp.labelTertiary);
        mEtiket.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i <= 2; i++) {
            float v = ust * i / 2f;
            float yy = y(v);
            c.drawRect(mAlan.left, yy - 0.5f * d, mAlan.right, yy + 0.5f * d, mBoya);
            c.drawText(kisaSayi(v), mAlan.right + 8 * d, yy + mEtiket.getTextSize() * 0.35f, mEtiket);
        }
    }

    private void cubuklar(Canvas c, int renk, LoxyColors.Ramp ramp, float sec) {
        float adim = mAlan.width() / mHam.length;
        float en = mKutuda ? Math.min(34 * d, adim * 0.62f) : Math.min(28 * d, adim * 0.64f);
        int geride = LoxyColors.mix(ramp.raised, 0xFF8E8E93, 0.18f);
        for (int i = 0; i < mHam.length; i++) {
            float v = mDegerler.get(i).value();
            float cx = x(i);
            float ust = y(v);
            if (mAlan.bottom - ust < 0.5f) continue;
            float r = en / 2f;
            mYol.rewind();
            if (mKutuda) {
                // a capsule: the smallest value is still a whole dot
                mR.set(cx - r, Math.min(ust, mAlan.bottom - en), cx + r, mAlan.bottom);
                LoxySquircle.addRect(mYol, mR, r, 2f);
                float on = i == mSecili ? sec : 0f;
                if (mOne < 0 || i == mOne) on = Math.max(on, i == mSecili ? 1f : 1f - sec);
                mBoya.setColor(LoxyColors.mix(geride, renk, on));
                ParcaKenar.dolu(c, mYol, mR, r, mBoya, d);
                continue;
            }
            mR.set(cx - r, ust, cx + r, mAlan.bottom);
            LoxySquircle.addRect(mYol, mR, r, LoxySquircle.N_CARD, LoxySquircle.CORNER_TOP);
            boolean soluk = sec > 0.01f && mSecili >= 0 && i != mSecili;
            mBoya.setColor(renk);
            if (soluk) mBoya.setAlpha(Math.round(255 * (1f - 0.6f * sec)));
            else if (mOne >= 0 && i != mOne) mBoya.setAlpha(Math.round(255 * (0.42f + (i == mSecili ? 0.58f * sec : 0f))));
            c.drawPath(mYol, mBoya);
        }
    }

    /** The value the chart is about, over its bar or point. */
    private void oneYazi(Canvas c, LoxyColors.Ramp ramp, float q) {
        String s = sayi(mHam[mOne]);
        float yari = mBalonDeger.measureText(s) / 2f;
        float tepe = y(mDegerler.get(mOne).value());
        if (mTur == Tur.CUBUK) tepe = Math.min(tepe, mAlan.bottom - Math.min(34 * d, mAlan.width() / mHam.length * 0.62f));
        mBalonDeger.setColor(ramp.labelPrimary);
        mBalonDeger.setAlpha(Math.round(255 * q));
        float cx = Math.max(yari, Math.min(getWidth() - yari, x(mOne)));
        c.drawText(s, cx, tepe - (mTur == Tur.CUBUK ? 10 : 14) * d, mBalonDeger);
    }

    /** A smooth curve (Catmull-Rom turned into cubic Béziers) through the points; an area under it on request. */
    private void egri(Canvas c, int renk, LoxyColors.Ramp ramp, float sec, boolean dolu) {
        int n = mHam.length;
        float[] px = new float[n];
        float[] py = new float[n];
        for (int i = 0; i < n; i++) {
            px[i] = x(i);
            py[i] = y(mDegerler.get(i).value());
        }
        mYol.rewind();
        mYol.moveTo(px[0], py[0]);
        for (int i = 0; i < n - 1; i++) {
            float x0 = i > 0 ? px[i - 1] : px[i];
            float y0 = i > 0 ? py[i - 1] : py[i];
            float x3 = i + 2 < n ? px[i + 2] : px[i + 1];
            float y3 = i + 2 < n ? py[i + 2] : py[i + 1];
            float c1x = px[i] + (px[i + 1] - x0) / 6f;
            float c1y = py[i] + (py[i + 1] - y0) / 6f;
            float c2x = px[i + 1] - (x3 - px[i]) / 6f;
            float c2y = py[i + 1] - (y3 - py[i]) / 6f;
            // never above the top / below the floor between the points
            c1y = Math.max(mAlan.top, Math.min(mAlan.bottom, c1y));
            c2y = Math.max(mAlan.top, Math.min(mAlan.bottom, c2y));
            mYol.cubicTo(c1x, c1y, c2x, c2y, px[i + 1], py[i + 1]);
        }
        if (dolu) {
            Path alan = new Path(mYol);
            alan.lineTo(px[n - 1], mAlan.bottom);
            alan.lineTo(px[0], mAlan.bottom);
            alan.close();
            mBoya.setShader(new LinearGradient(0, mAlan.top, 0, mAlan.bottom, (renk & 0x00FFFFFF) | 0x59000000,
                    renk & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(alan, mBoya);
            mBoya.setShader(null);
        }
        mCizgi.setColor(renk);
        mCizgi.setStrokeWidth(2.6f * d);
        c.drawPath(mYol, mCizgi);
        // the points: small discs, the chosen one larger with a ring of the background
        for (int i = 0; i < n; i++) {
            boolean secili = sec > 0.01f && i == mSecili;
            if (!secili && (n > 14 || mKutuda && i != (mOne >= 0 ? mOne : n - 1))) continue;
            float r = (secili ? 5.5f : 3.2f) * d;
            mBoya.setColor((mKutuda ? ramp.tile : ramp.background) | 0xFF000000);
            mR.set(px[i] - r - 1.5f * d, py[i] - r - 1.5f * d, px[i] + r + 1.5f * d, py[i] + r + 1.5f * d);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.setColor(renk);
            mR.set(px[i] - r, py[i] - r, px[i] + r, py[i] + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
    }

    /** Labels under the points, thinned so they never touch. */
    private void etiketler(Canvas c, LoxyColors.Ramp ramp, float sec) {
        if (mEtiketler.length == 0) return;
        mEtiket.setTextAlign(Paint.Align.CENTER);
        float adim = mAlan.width() / mHam.length;
        float enGenis = 0f;
        for (String e : mEtiketler) if (e != null) enGenis = Math.max(enGenis, mEtiket.measureText(e));
        int atla = Math.max(1, (int) Math.ceil((enGenis + 6 * d) / Math.max(1f, adim)));
        for (int i = 0; i < Math.min(mHam.length, mEtiketler.length); i++) {
            if (mEtiketler[i] == null || (i % atla != 0 && !(sec > 0.01f && i == mSecili))) continue;
            boolean parlak = sec > 0.01f ? i == mSecili : mKutuda && i == mOne;
            mEtiket.setColor(parlak ? ramp.labelPrimary : mKutuda ? ramp.labelSecondary : ramp.labelTertiary);
            c.drawText(mEtiketler[i], x(i), mAlan.bottom + (mKutuda ? 21 : 17) * d, mEtiket);
        }
    }

    private void hedefCizgisi(Canvas c, LoxyColors.Ramp ramp, boolean koyu) {
        float yy = y(mHedef);
        int renk = LoxyColors.pick(LoxyColors.GREEN, koyu);
        mCizgi.setColor(renk);
        mCizgi.setStrokeWidth(1.5f * d);
        mCizgi.setPathEffect(new DashPathEffect(new float[] {5 * d, 4 * d}, 0));
        c.drawLine(mAlan.left, yy, mAlan.right, yy, mCizgi);
        mCizgi.setPathEffect(null);
        if (mHedefAdi != null) {
            mEtiket.setTextAlign(Paint.Align.LEFT);
            mEtiket.setColor(renk);
            c.drawText(mHedefAdi, mAlan.left + 2 * d, yy - 5 * d, mEtiket);
        }
    }

    /** The value bubble above the chosen point: a capsule with the value and its label. */
    private void balon(Canvas c, LoxyColors.Ramp ramp, int renk, boolean koyu, float sec) {
        float cx = mSecimX.value();
        String deger = sayi(mHam[mSecili]);
        String et = mSecili < mEtiketler.length && mEtiketler[mSecili] != null ? mEtiketler[mSecili] : "";
        float w = Math.max(mBalonDeger.measureText(deger), mBalonEtiket.measureText(et)) + 24 * d;
        float h = 40 * d;
        float l = Math.max(2 * d, Math.min(getWidth() - 2 * d - w, cx - w / 2f));
        float s = 0.85f + 0.15f * sec;
        float t = (mKutuda ? -38 : 2) * d;
        mR.set(l, t, l + w, t + h);
        c.save();
        c.scale(s, s, cx, mR.bottom);
        mBoya.setColor(ramp.raised);
        mBoya.setAlpha(Math.round(255 * sec));
        LoxySquircle.draw(c, mR, h / 2f, mBoya);
        if (sec > 0.6f) ParcaKenar.cizgi(c, mR, h / 2f, ramp.raised, koyu, d);
        mBalonDeger.setColor(ramp.labelPrimary);
        mBalonDeger.setAlpha(Math.round(255 * sec));
        c.drawText(deger, mR.centerX(), mR.top + 18 * d, mBalonDeger);
        mBalonEtiket.setColor(ramp.labelSecondary);
        mBalonEtiket.setAlpha(Math.round(255 * sec));
        c.drawText(et, mR.centerX(), mR.top + 33 * d, mBalonEtiket);
        c.restore();
        // the guide from the bubble down to the chart
        mBoya.setColor(ramp.separator);
        mBoya.setAlpha(Math.round(((ramp.separator >>> 24) & 0xFF) * sec * 1.6f));
        c.drawRect(cx - 0.75f * d, mR.bottom + 2 * d, cx + 0.75f * d, mAlan.bottom, mBoya);
    }

    /** The ring: shares of the whole, the touched one comes out; the middle says the total or the share. */
    private void halka(Canvas c, LoxyColors.Ramp ramp, boolean koyu) {
        float t = 0f;
        float[] v = new float[mHam.length];
        for (int i = 0; i < v.length; i++) {
            v[i] = Math.max(0f, mDegerler.get(i).value());
            t += v[i];
        }
        if (t <= 0f) return;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - 14 * d;
        float kalin = r * 0.26f;
        float sec = Math.max(0f, Math.min(1f, mSecimGor.value()));
        mCizgi.setStrokeCap(Paint.Cap.BUTT);
        float bas = -90f;
        float bosluk = v.length > 1 ? 2.2f : 0f;
        for (int i = 0; i < v.length; i++) {
            float aci = 360f * v[i] / t;
            boolean secili = sec > 0.01f && i == mSecili;
            float rr = r - kalin / 2f + (secili ? 6 * d * sec : 0f);
            mCizgi.setStrokeWidth(kalin + (secili ? 4 * d * sec : 0f));
            int renk = LoxyColors.pick(PALET[i % PALET.length], koyu);
            mCizgi.setColor(renk);
            if (sec > 0.01f && mSecili >= 0 && !secili) mCizgi.setAlpha(Math.round(255 * (1f - 0.55f * sec)));
            mR.set(cx - rr, cy - rr, cx + rr, cy + rr);
            if (aci - bosluk > 0.2f) c.drawArc(mR, bas + bosluk / 2f, aci - bosluk, false, mCizgi);
            bas += aci;
        }
        mCizgi.setStrokeCap(Paint.Cap.ROUND);
        // middle
        boolean parca = sec > 0.5f && mSecili >= 0;
        String ust = parca ? sayi(mHam[mSecili]) : sayi(toplam());
        String alt = parca ? (mSecili < mEtiketler.length && mEtiketler[mSecili] != null ? mEtiketler[mSecili] : "")
                + " · %" + mSayi.format(Math.round(100f * mHam[mSecili] / Math.max(0.0001f, toplam())))
                : "Toplam";
        mOrtaDeger.setColor(ramp.labelPrimary);
        mOrtaDeger.setTextSize(Math.min(ParcaYazi.Stil.BASLIK1.sp * d, (r - kalin) * 0.5f));
        c.drawText(ust, cx, cy + 4 * d, mOrtaDeger);
        mBalonEtiket.setColor(ramp.labelSecondary);
        mBalonEtiket.setAlpha(255);
        c.drawText(alt, cx, cy + 24 * d, mBalonEtiket);
    }

    // ------------------------------------------------------------------ touch

    private int enYakin(float x, float y) {
        if (mHam.length == 0) return -1;
        if (mTur == Tur.HALKA) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(getWidth(), getHeight()) / 2f - 14 * d;
            double uz = Math.hypot(x - cx, y - cy);
            if (uz < r * 0.5f || uz > r + 16 * d) return -1;
            double aci = (Math.toDegrees(Math.atan2(y - cy, x - cx)) + 90 + 360) % 360;
            float t = toplam();
            float bas = 0f;
            for (int i = 0; i < mHam.length; i++) {
                bas += 360f * Math.max(0f, mHam[i]) / Math.max(0.0001f, t);
                if (aci <= bas) return i;
            }
            return mHam.length - 1;
        }
        alan(mAlan);
        float adim = mAlan.width() / mHam.length;
        return Math.max(0, Math.min(mHam.length - 1, (int) ((x - mAlan.left) / adim)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mHam.length == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    removeCallbacks(mGizle);
                }
                int i = enYakin(e.getX(), e.getY());
                if (i != mSecili && i >= 0) {
                    boolean ilk = mSecili < 0 || mSecimGor.value() < 0.05f;
                    mSecili = i;
                    if (mTur != Tur.HALKA) {
                        if (ilk) mSecimX.snapTo(x(i));
                        else mSecimX.animateTo(x(i));
                    }
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    setStateDescription(aciklama(i));
                }
                if (i >= 0) mSecimGor.animateTo(1f);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                postDelayed(mGizle, mTur == Tur.HALKA ? 1800 : 900);
                return true;
            default:
                return true;
        }
    }

    private final Runnable mGizle = this::gizle;

    private void gizle() {
        mSecimGor.animateTo(0f);
    }

    // ------------------------------------------------------------------ accessibility

    private String aciklama(int i) {
        String et = i < mEtiketler.length && mEtiketler[i] != null ? mEtiketler[i] + ": " : "";
        return et + sayi(mHam[i]);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.ProgressBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mHam.length == 0) return;
        float enAz = Float.MAX_VALUE;
        float enCok = -Float.MAX_VALUE;
        for (float v : mHam) {
            enAz = Math.min(enAz, v);
            enCok = Math.max(enCok, v);
        }
        if (getContentDescription() == null) {
            info.setContentDescription("Grafik, " + mHam.length + " değer, en az " + sayi(enAz) + ", en çok "
                    + sayi(enCok) + ", toplam " + sayi(toplam()));
        }
        if (mSecili >= 0) info.setStateDescription(aciklama(mSecili));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (mHam.length > 0 && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            int i = mSecili < 0 ? 0 : mSecili + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1);
            mSecili = Math.max(0, Math.min(mHam.length - 1, i));
            if (mTur != Tur.HALKA) mSecimX.animateTo(x(mSecili));
            mSecimGor.animateTo(1f);
            announceForAccessibility(aciklama(mSecili));
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // a chart that was filled before it was shown grows in now
        if (mHam.length > 0) {
            for (int i = 0; i < mHam.length; i++) {
                LoxySpringValue s = mDegerler.get(i);
                if (Math.abs(s.value() - mHam[i]) > 0.001f) {
                    final float h = mHam[i];
                    postDelayed(() -> s.animateTo(h), 28L * i + 60L);
                }
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mGizle);
        for (LoxySpringValue s : mDegerler) s.stop();
        super.onDetachedFromWindow();
    }
}
