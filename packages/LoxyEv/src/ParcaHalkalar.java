/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nested progress rings (item 159.6, "Etkinlik halkaları (iç içe 3 halka)"): one to four concentric rings, each a
 * value of its own goal (0..1, and past 1 it keeps going round).
 *
 * <p>Each ring runs from a deeper to a lighter tone of its colour along its length, with round ends and a dim track
 * of the same colour under it. Past a full turn the extra lap is drawn over the first with a soft shadow under its
 * head, so the overlap reads. A small chevron near the start of each ring shows the direction. Values fill on a
 * spring, the outer ring first and each inner one a beat later. The rings show whatever real values the caller gives
 * (battery, storage, screen time…) — nothing is made up here.
 */
public class ParcaHalkalar extends View {

    /** One ring. */
    public static final class Halka {
        public final String ad;
        public final int[] renk;
        float deger;
        final LoxySpringValue yay;
        String aciklama;

        Halka(String ad, int[] renk, LoxySpringValue yay) {
            this.ad = ad;
            this.renk = renk;
            this.yay = yay;
        }
    }

    private final float d;
    private final List<Halka> mHalkalar = new ArrayList<>();
    private final Paint mIz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDolu = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGolge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mOkYol = new Path();
    private final Matrix mM = new Matrix();
    private float mKalinlikDp = 0f;
    private float mBoslukDp = 2f;
    private Boolean mKoyu;
    private boolean mOkGoster = true;

    public ParcaHalkalar(Context c) {
        this(c, null);
    }

    public ParcaHalkalar(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mIz.setStyle(Paint.Style.STROKE);
        mIz.setStrokeCap(Paint.Cap.ROUND);
        mDolu.setStyle(Paint.Style.STROKE);
        mDolu.setStrokeCap(Paint.Cap.ROUND);
        mGolge.setStyle(Paint.Style.STROKE);
        mGolge.setStrokeCap(Paint.Cap.ROUND);
        mOk.setStyle(Paint.Style.STROKE);
        mOk.setStrokeCap(Paint.Cap.ROUND);
        mOk.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    /** Adds a ring (outermost first) named [ad] in the system colour pair [renk]. */
    public ParcaHalkalar halka(String ad, int[] renk) {
        if (mHalkalar.size() >= 4) return this;
        int sira = mHalkalar.size();
        LoxySpringValue y = new LoxySpringValue(0f, ParcaYay.uygun(getContext(),
                new float[] {ParcaYay.APPLE_SMOOTH[0] * (1f - 0.08f * sira), ParcaYay.APPLE_SMOOTH[1]}),
                (v, h, s) -> invalidate());
        mHalkalar.add(new Halka(ad, renk, y));
        erisimGuncelle();
        invalidate();
        return this;
    }

    /** Sets ring [i] to [deger] (1 = goal met) and an optional spoken detail ("%62, 3 sa kaldı"). */
    public ParcaHalkalar deger(int i, float deger, String aciklama) {
        if (i < 0 || i >= mHalkalar.size()) return this;
        Halka h = mHalkalar.get(i);
        h.deger = Math.max(0f, Math.min(3f, deger));
        h.aciklama = aciklama;
        if (isAttachedToWindow()) {
            final Halka hh = h;
            postOnAnimationDelayed(() -> hh.yay.animateTo(hh.deger), 70L * i);
        } else {
            h.yay.snapTo(h.deger);
        }
        erisimGuncelle();
        return this;
    }

    public ParcaHalkalar deger(int i, float deger) {
        return deger(i, deger, null);
    }

    /** Fills every ring again from empty (when the view comes into sight). */
    public void oynat() {
        for (int i = 0; i < mHalkalar.size(); i++) {
            Halka h = mHalkalar.get(i);
            h.yay.snapTo(0f);
            final Halka hh = h;
            postOnAnimationDelayed(() -> hh.yay.animateTo(hh.deger), 80L * i);
        }
    }

    /** Ring thickness in dp (0: a share of the size, like the system's). */
    public ParcaHalkalar kalinlik(float dp) {
        mKalinlikDp = dp;
        invalidate();
        return this;
    }

    /** Gap between rings in dp. */
    public ParcaHalkalar bosluk(float dp) {
        mBoslukDp = dp;
        invalidate();
        return this;
    }

    /** The direction chevrons at the start of each ring (on by default). */
    public ParcaHalkalar oklar(boolean goster) {
        mOkGoster = goster;
        invalidate();
        return this;
    }

    public ParcaHalkalar koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    public int halkaSayisi() {
        return mHalkalar.size();
    }

    private void erisimGuncelle() {
        StringBuilder b = new StringBuilder();
        for (Halka h : mHalkalar) {
            if (b.length() > 0) b.append(", ");
            b.append(h.ad).append(' ').append(String.format(Locale.forLanguageTag("tr"), "%%%d",
                    Math.round(h.deger * 100)));
            if (h.aciklama != null) b.append(" (").append(h.aciklama).append(')');
        }
        setContentDescription(b.toString());
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        int onerilen = Math.round(150 * d);
        int boy;
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = onerilen;
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED) h = onerilen;
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY && MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
            setMeasuredDimension(w, h);
            return;
        }
        boy = Math.min(Math.min(w, h), onerilen);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) boy = Math.min(w, h == 0 ? w : h);
        setMeasuredDimension(boy, boy);
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = mHalkalar.size();
        if (n == 0) return;
        boolean koyu = koyu();
        float boy = Math.min(getWidth() - getPaddingLeft() - getPaddingRight(),
                getHeight() - getPaddingTop() - getPaddingBottom());
        float cx = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) / 2f;
        float cy = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;
        float kal = mKalinlikDp > 0 ? mKalinlikDp * d : boy * (n <= 1 ? 0.16f : n == 2 ? 0.13f : 0.105f);
        float bos = mBoslukDp * d;
        float r = boy / 2f - kal / 2f;
        for (int i = 0; i < n; i++) {
            Halka h = mHalkalar.get(i);
            int renk = LoxyColors.pick(h.renk, koyu);
            int derin = LoxyColors.mix(renk, koyu ? 0xFF000000 : 0xFF000000, 0.18f);
            int acik = LoxyColors.mix(renk, 0xFFFFFFFF, koyu ? 0.22f : 0.12f);
            mR.set(cx - r, cy - r, cx + r, cy + r);
            // track
            mIz.setStrokeWidth(kal);
            mIz.setColor((renk & 0x00FFFFFF) | ((koyu ? 0x48 : 0x30) << 24));
            c.drawOval(mR, mIz);
            float v = Math.max(0f, h.yay.value());
            if (v > 0.001f) {
                mDolu.setStrokeWidth(kal);
                // the ring's own gradient runs over what is filled (to a lap)
                float tur = Math.min(1f, v);
                SweepGradient g = new SweepGradient(cx, cy, new int[] {derin, acik, acik},
                        new float[] {0f, Math.max(0.01f, Math.min(0.999f, tur)), 1f});
                mM.setRotate(-90f, cx, cy);
                g.setLocalMatrix(mM);
                mDolu.setShader(g);
                if (v <= 1f) {
                    // a filled dot (round cap) even at a sliver, as the system draws it
                    c.drawArc(mR, -90f, Math.max(0.5f, 360f * v), false, mDolu);
                } else {
                    c.drawOval(mR, mDolu);
                    // the extra lap: a shadow under its head, then the arc in the light tone
                    float ek = (v - 1f) % 1f == 0f ? 1f : (v - 1f) % 1f;
                    float bitis = -90f + 360f * ek;
                    mDolu.setShader(null);
                    mGolge.setStrokeWidth(kal);
                    mGolge.setColor(renk);
                    mGolge.setShadowLayer(kal * 0.35f, 0f, 0f, 0x66000000);
                    c.drawArc(mR, bitis - 1f, 1f, false, mGolge);
                    mGolge.clearShadowLayer();
                    SweepGradient g2 = new SweepGradient(cx, cy, new int[] {renk, acik, acik},
                            new float[] {0f, Math.max(0.01f, Math.min(0.999f, ek)), 1f});
                    g2.setLocalMatrix(mM);
                    mDolu.setShader(g2);
                    c.drawArc(mR, -90f, 360f * ek, false, mDolu);
                }
                mDolu.setShader(null);
            }
            if (mOkGoster) okCiz(c, cx, cy, r, kal, LoxyColors.onColor(renk), v);
            r -= kal + bos;
            if (r <= kal / 2f) break;
        }
    }

    /** A chevron at the ring's start, pointing along it. */
    private void okCiz(Canvas c, float cx, float cy, float r, float kal, int renk, float v) {
        float boy = kal * 0.42f;
        mOk.setStrokeWidth(Math.max(1.4f * d, kal * 0.13f));
        mOk.setColor(v > 0.05f ? renk : (renk & 0x00FFFFFF) | 0x8C000000);
        float x = cx + boy * 0.2f;
        float y = cy - r;
        mOkYol.reset();
        mOkYol.moveTo(x - boy * 0.35f, y - boy * 0.55f);
        mOkYol.lineTo(x + boy * 0.25f, y);
        mOkYol.lineTo(x - boy * 0.35f, y + boy * 0.55f);
        c.drawPath(mOkYol, mOk);
    }
}
