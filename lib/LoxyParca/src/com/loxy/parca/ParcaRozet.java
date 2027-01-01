/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Badge (item 159.6, "Rozet: sayı, nokta, \"yeni\" etiketi"): a red count capsule ("3", "99+"), a dot, or a short
 * label capsule ("Yeni", "Beta") in any of the system colours.
 *
 * <p>It moves like the rest of Loxy: appearing it swells past its size and settles on a spring; a new count rolls in —
 * the old number slides up and fades while the new one rises from below — and the capsule widens or narrows on the
 * same spring when the digits change; reaching zero it shrinks away. An optional ring in the surface colour cuts it
 * out of what it sits on (avatars, app icons).
 *
 * <p>Two ways to use it: as a view in a layout ({@link ParcaRozet}), or pinned to the top corner of any view with
 * {@link #bagla(View)} — then it is a {@link Cizim} in that view's overlay and follows its size.
 */
public class ParcaRozet extends View {

    public enum Tur {
        /** Red capsule with a count; nothing at zero. */
        SAYI,
        /** A dot (unread, new). */
        NOKTA,
        /** A short label capsule ("Yeni"). */
        ETIKET
    }

    private final Cizim mCizim;

    public ParcaRozet(Context c) {
        this(c, null);
    }

    public ParcaRozet(Context c, AttributeSet a) {
        super(c, a);
        mCizim = new Cizim(c);
        mCizim.setCallback(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaRozet tur(Tur t) {
        mCizim.tur(t);
        guncelle();
        return this;
    }

    public ParcaRozet sayi(int n) {
        mCizim.sayi(n);
        guncelle();
        return this;
    }

    public int sayi() {
        return mCizim.mSayi;
    }

    public ParcaRozet etiket(String s) {
        mCizim.etiket(s);
        guncelle();
        return this;
    }

    /** The capsule's colour (a system pair like {@link LoxyColors#BLUE}); red by default. */
    public ParcaRozet renk(int[] cift) {
        mCizim.renk(cift);
        return this;
    }

    /** A ring of [renk] around it (the colour of what it sits on), [kalinlikDp] thick. */
    public ParcaRozet halka(int renk, float kalinlikDp) {
        mCizim.halka(renk, kalinlikDp);
        requestLayout();
        return this;
    }

    public ParcaRozet koyu(Boolean koyu) {
        mCizim.koyu(koyu);
        return this;
    }

    /** Pins a badge to the top end corner of [hedef]; the returned drawable is the badge (set its count). */
    public static Cizim bagla(View hedef) {
        Object eski = hedef.getTag(R_ETIKET);
        if (eski instanceof Cizim) return (Cizim) eski;
        Cizim c = new Cizim(hedef.getContext());
        c.mHedef = hedef;
        hedef.setTag(R_ETIKET, c);
        hedef.getOverlay().add(c);
        c.konumla();
        hedef.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> c.konumla());
        return c;
    }

    /** Takes the badge [bagla] put on [hedef] away. */
    public static void kaldir(View hedef) {
        Object eski = hedef.getTag(R_ETIKET);
        if (eski instanceof Cizim) {
            hedef.getOverlay().remove((Cizim) eski);
            hedef.setTag(R_ETIKET, null);
        }
    }

    /** A key for the view tag that holds a pinned badge (any id unlikely to clash; tags need an int). */
    private static final int R_ETIKET = 0x7F0B0E01;

    private void guncelle() {
        setContentDescription(mCizim.erisimMetni());
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(Math.round(mCizim.genislik(true)) + getPaddingLeft() + getPaddingRight(),
                Math.round(mCizim.yukseklik()) + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        mCizim.setBounds(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom());
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mCizim || super.verifyDrawable(who);
    }

    @Override
    protected void onDraw(Canvas c) {
        mCizim.draw(c);
    }

    // ------------------------------------------------------------------ the drawing

    /** The badge itself, usable in any view's overlay. */
    public static final class Cizim extends Drawable {

        private final float d;
        private final Context mBaglam;
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mYazi;
        private final RectF mR = new RectF();
        private final LoxySpringValue mGorun;
        private final LoxySpringValue mGecis;
        private final LoxySpringValue mGenislik;
        private Tur mTur = Tur.SAYI;
        private int mSayi;
        private String mYaziSimdi = "";
        private String mYaziEski = "";
        private boolean mYukari = true;
        private String mEtiket = "Yeni";
        private int[] mRenk = LoxyColors.RED;
        private Integer mHalka;
        private float mHalkaK = 2f;
        private Boolean mKoyu;
        private View mHedef;

        Cizim(Context c) {
            mBaglam = c;
            d = c.getResources().getDisplayMetrics().density;
            mYazi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, d);
            mYazi.setTypeface(ParcaYazi.yuz(600));
            mYazi.setTextAlign(Paint.Align.CENTER);
            mGorun = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidateSelf());
            mGecis = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidateSelf());
            mGenislik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
                if (mHedef != null) konumla();
                invalidateSelf();
            });
        }

        public Cizim tur(Tur t) {
            mTur = t;
            if (t != Tur.SAYI) mGorun.animateTo(1f);
            else mGorun.animateTo(mSayi > 0 ? 1f : 0f);
            mGenislik.snapTo(genislik(false));
            konumla();
            invalidateSelf();
            return this;
        }

        public Cizim sayi(int n) {
            int eski = mSayi;
            mSayi = Math.max(0, n);
            String yeni = metin(mSayi);
            if (!yeni.equals(mYaziSimdi)) {
                mYaziEski = mYaziSimdi;
                mYaziSimdi = yeni;
                mYukari = mSayi >= eski;
                if (mGorun.value() > 0.2f && !mYaziEski.isEmpty()) {
                    mGecis.snapTo(0f);
                    mGecis.animateTo(1f);
                } else {
                    mGecis.snapTo(1f);
                }
            }
            if (mTur == Tur.SAYI) {
                if (mSayi > 0 && eski == 0) {
                    mGenislik.snapTo(genislik(false));
                    mGorun.snapTo(0f);
                }
                mGorun.animateTo(mSayi > 0 ? 1f : 0f);
            }
            mGenislik.animateTo(genislik(false));
            invalidateSelf();
            return this;
        }

        public Cizim etiket(String s) {
            mEtiket = s == null ? "" : s;
            mGenislik.animateTo(genislik(false));
            invalidateSelf();
            return this;
        }

        public Cizim renk(int[] cift) {
            mRenk = cift == null ? LoxyColors.RED : cift;
            invalidateSelf();
            return this;
        }

        public Cizim halka(int renk, float kalinlikDp) {
            mHalka = renk;
            mHalkaK = kalinlikDp;
            konumla();
            invalidateSelf();
            return this;
        }

        public Cizim koyu(Boolean koyu) {
            mKoyu = koyu;
            invalidateSelf();
            return this;
        }

        String erisimMetni() {
            switch (mTur) {
                case NOKTA:
                    return "Yeni";
                case ETIKET:
                    return mEtiket;
                default:
                    return mSayi == 0 ? null : mSayi + " yeni";
            }
        }

        private static String metin(int n) {
            if (n <= 0) return "";
            return n > 99 ? "99+" : Integer.toString(n);
        }

        float yukseklik() {
            float h;
            switch (mTur) {
                case NOKTA:
                    h = 10 * d;
                    break;
                case ETIKET:
                    h = 20 * d;
                    break;
                default:
                    h = 18 * d;
                    break;
            }
            return h + (mHalka != null ? 2 * mHalkaK * d : 0f);
        }

        /** Width: [hedef] the target (for layout), else the animated one. */
        float genislik(boolean hedef) {
            if (!hedef) {
                float h = yukseklik() - (mHalka != null ? 2 * mHalkaK * d : 0f);
                switch (mTur) {
                    case NOKTA:
                        return h;
                    case ETIKET:
                        return Math.max(h, mYazi.measureText(mEtiket.toUpperCase(java.util.Locale.forLanguageTag("tr")))
                                + 14 * d);
                    default:
                        String m = metin(Math.max(1, mSayi));
                        return Math.max(h, mYazi.measureText(m) + 11 * d);
                }
            }
            return genislik(false) + (mHalka != null ? 2 * mHalkaK * d : 0f);
        }

        private boolean koyuMu() {
            if (mKoyu != null) return mKoyu;
            int m = mBaglam.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return m == Configuration.UI_MODE_NIGHT_YES;
        }

        /** Pinned: sits on the top end corner, its centre a little inside the target's corner. */
        void konumla() {
            if (mHedef == null) return;
            float w = Math.max(genislik(false), mGenislik.value()) + (mHalka != null ? 2 * mHalkaK * d : 0f);
            float h = yukseklik();
            boolean rtl = mHedef.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float icerde = Math.min(mHedef.getWidth(), mHedef.getHeight()) * 0.12f;
            float cx = rtl ? icerde + w / 2f - h / 2f : mHedef.getWidth() - icerde - w / 2f + h / 2f;
            float cy = icerde;
            setBounds(Math.round(cx - w / 2f), Math.round(cy - h / 2f), Math.round(cx + w / 2f),
                    Math.round(cy + h / 2f));
        }

        @Override
        public void draw(Canvas c) {
            float g = mGorun.value();
            if (g <= 0.01f) return;
            Rect b = getBounds();
            boolean koyu = koyuMu();
            float halka = mHalka != null ? mHalkaK * d : 0f;
            float h = b.height() - 2 * halka;
            float w = Math.max(h, (mGenislik.value() > 0 ? mGenislik.value() : genislik(false)));
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            c.save();
            c.scale(g, g, cx, cy);
            if (mHalka != null) {
                mBoya.setColor(mHalka);
                mR.set(cx - w / 2f - halka, cy - h / 2f - halka, cx + w / 2f + halka, cy + h / 2f + halka);
                LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            }
            int renk = LoxyColors.pick(mRenk, koyu);
            mBoya.setColor(renk);
            mR.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            ParcaKenar.govde(c, mR, h / 2f, mBoya, koyu, d);
            if (mTur == Tur.NOKTA) {
                c.restore();
                return;
            }
            mYazi.setColor(LoxyColors.onColor(renk));
            if (mTur == Tur.ETIKET) {
                mYazi.setLetterSpacing(0.04f);
                c.drawText(mEtiket.toUpperCase(java.util.Locale.forLanguageTag("tr")), cx,
                        ParcaYazi.ortaTaban(mYazi, cy), mYazi);
                mYazi.setLetterSpacing(0f);
                c.restore();
                return;
            }
            // the count rolls: the old one leaves up (or down when the count fell), the new one comes in
            c.save();
            c.clipRect(mR);
            float k = Math.max(0f, Math.min(1f, mGecis.value()));
            float yol = h * 0.7f * (mYukari ? 1f : -1f);
            int a = mYazi.getAlpha();
            if (k < 1f && !mYaziEski.isEmpty()) {
                mYazi.setAlpha(Math.round(255 * (1f - k)));
                c.drawText(mYaziEski, cx, ParcaYazi.ortaTaban(mYazi, cy - yol * k), mYazi);
            }
            mYazi.setAlpha(Math.round(255 * k));
            c.drawText(mYaziSimdi, cx, ParcaYazi.ortaTaban(mYazi, cy + yol * (1f - k)), mYazi);
            mYazi.setAlpha(a);
            c.restore();
            c.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            mBoya.setAlpha(alpha);
            mYazi.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            mBoya.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
