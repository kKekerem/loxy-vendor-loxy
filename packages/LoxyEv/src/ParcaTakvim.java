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
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * The calendar (item 161.16), from the reference's inline / popover date picker, Loxy's own.
 *
 * <ul>
 *   <li>Header "Aralık 2026 ›" in the accent; a tap turns the chevron down and the days give way to the twelve
 *       months of that year (‹ › change the year), a month takes you back to its days.</li>
 *   <li>‹ › at the right change the month; so does a horizontal drag — the months follow the finger and a release
 *       settles on the nearest one, a flick goes one further (spring {@link ParcaYay#SAYFA}).</li>
 *   <li>Week from Monday, Turkish day names; today in the accent; the selected day a light accent disc with the
 *       accent number (today selected: a full accent disc, white number); the disc slides from day to day on a
 *       spring. Days with something on them carry a small dot ({@link #isaretler}).</li>
 *   <li>Optional earliest / latest day: the days outside are faint and cannot be chosen.</li>
 *   <li>Accessibility: the chosen day is spoken ("10 Aralık 2026 Perşembe"); actions for the next / previous day,
 *       week and month.</li>
 * </ul>
 */
public class ParcaTakvim extends View {

    public interface Dinleyici {
        /** [ay] is 0-based (Calendar.MONTH). */
        void secildi(int yil, int ay, int gun);
    }

    /** Range mode ({@link #aralik(boolean)}): [bit] is null while the end is still to be chosen. */
    public interface AralikDinleyici {
        void aralikSecildi(int[] bas, int[] bit);
    }

    public static final String[] GUNLER = {"PZT", "SAL", "ÇAR", "PER", "CUM", "CMT", "PAZ"};
    public static final String[] GUN_ADLARI = {"Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi",
            "Pazar"};
    public static final String[] KISA_AYLAR = {"Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki",
            "Kas", "Ara"};

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mGunAdi;
    private final TextPaint mSayi;
    private final RectF mR = new RectF();
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mSol = ParcaSembol.of(ParcaSembol.GERI, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mSag = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
    private final LoxySpringValue mAyKay;
    private final LoxySpringValue mMod;
    private final LoxySpringValue mSecX;
    private final LoxySpringValue mSecY;
    private final LoxySpringValue mSecOlcek;
    private final LoxySpringValue mBasili;
    private final Set<Integer> mIsaretler = new HashSet<>();
    private Boolean mKoyuZorla;
    private Integer mVurgu;
    private Dinleyici mDinleyici;
    // what is shown
    private int mYil;
    private int mAy;
    private int mSecYil;
    private int mSecAy;
    private int mSecGun;
    private int mEnAz = Integer.MIN_VALUE;
    private int mEnCok = Integer.MAX_VALUE;
    // touch
    private VelocityTracker mHiz;
    private float mIlkX;
    private float mIlkY;
    private boolean mYatay;
    private boolean mKaydi;
    private float mIlkKay;
    private float mBasX;
    private float mBasY;
    private int mAylarYili;
    // range mode: the first and the last day (keys from anahtar(); 0 = not chosen)
    private boolean mAralik;
    private int mBas;
    private int mBit;
    private LoxySpringValue mBant;
    private AralikDinleyici mAralikDinleyici;

    public ParcaTakvim(Context c) {
        this(c, null);
    }

    public ParcaTakvim(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mGunAdi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mGunAdi.setTypeface(ParcaYazi.yuz(600));
        mGunAdi.setTextAlign(Paint.Align.CENTER);
        mSayi = ParcaYazi.boya(ParcaYazi.Stil.BASLIK3, d);
        mSayi.setTypeface(ParcaYazi.yuz(400));
        mSayi.setTextAlign(Paint.Align.CENTER);
        mSayi.setFontFeatureSettings("tnum");
        mAyKay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SAYFA), (v, h, s) -> {
            if (s) ayiOturt();
            invalidate();
        });
        mMod = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        mSecX = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
        mSecY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
        mSecOlcek = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> invalidate());
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mBant = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        Calendar b = Calendar.getInstance();
        mYil = mSecYil = b.get(Calendar.YEAR);
        mAy = mSecAy = b.get(Calendar.MONTH);
        mSecGun = b.get(Calendar.DAY_OF_MONTH);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        durumuYaz();
    }

    // ------------------------------------------------------------------ API (chainable)

    /** Shows and selects [gun] [ay] (0-based) [yil]. */
    public ParcaTakvim tarih(int yil, int ay, int gun) {
        mYil = mSecYil = yil;
        mAy = mSecAy = ay;
        mSecGun = Math.max(1, Math.min(gunSayisi(yil, ay), gun));
        mAyKay.snapTo(0f);
        mSecilenYerde = false;
        durumuYaz();
        invalidate();
        return this;
    }

    /** {year, month (0-based), day} of the chosen day. */
    public int[] secili() {
        return new int[] {mSecYil, mSecAy, mSecGun};
    }

    public ParcaTakvim dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** Days that have something on them (keys from {@link #anahtar}): a small dot under the number. */
    public ParcaTakvim isaretler(Set<Integer> gunler) {
        mIsaretler.clear();
        if (gunler != null) mIsaretler.addAll(gunler);
        invalidate();
        return this;
    }

    /** The earliest and latest day that may be chosen (inclusive; null = no limit). */
    public ParcaTakvim sinir(int[] enAz, int[] enCok) {
        mEnAz = enAz == null ? Integer.MIN_VALUE : anahtar(enAz[0], enAz[1], enAz[2]);
        mEnCok = enCok == null ? Integer.MAX_VALUE : anahtar(enCok[0], enCok[1], enCok[2]);
        invalidate();
        return this;
    }

    public ParcaTakvim koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaTakvim vurgu(int renk) {
        mVurgu = renk;
        invalidate();
        return this;
    }

    /**
     * Range mode (a stay, a leave): the first tap is the first day, the second the last (an earlier day swaps them),
     * a third starts again. The days between sit on one accent band per week row, rounded at its ends; the two ends
     * are full accent discs.
     */
    public ParcaTakvim aralik(boolean a) {
        mAralik = a;
        mBas = 0;
        mBit = 0;
        mBant.snapTo(0f);
        durumuYaz();
        invalidate();
        return this;
    }

    /** Sets a range ({year, month 0-based, day} each; [bit] may be null). */
    public ParcaTakvim aralik(int[] bas, int[] bit) {
        mAralik = true;
        mBas = bas == null ? 0 : anahtar(bas[0], bas[1], bas[2]);
        mBit = bit == null ? 0 : anahtar(bit[0], bit[1], bit[2]);
        if (mBas != 0 && mBit != 0 && mBit < mBas) {
            int t = mBas;
            mBas = mBit;
            mBit = t;
        }
        mBant.snapTo(mBit != 0 ? 1f : 0f);
        if (mBas != 0) {
            mYil = mBas / 10000;
            mAy = mBas / 100 % 100 - 1;
            mAyKay.snapTo(0f);
        }
        durumuYaz();
        invalidate();
        return this;
    }

    public ParcaTakvim aralikDinleyici(AralikDinleyici l) {
        mAralikDinleyici = l;
        return this;
    }

    /** {first, last} as {year, month 0-based, day} arrays; an unchosen end is null. */
    public int[][] secilenAralik() {
        return new int[][] {anahtarCoz(mBas), anahtarCoz(mBit)};
    }

    /** How many nights the range spans (0 while unfinished). */
    public int geceSayisi() {
        if (mBas == 0 || mBit == 0) return 0;
        Calendar a = Calendar.getInstance();
        a.clear();
        a.set(mBas / 10000, mBas / 100 % 100 - 1, mBas % 100);
        Calendar b = Calendar.getInstance();
        b.clear();
        b.set(mBit / 10000, mBit / 100 % 100 - 1, mBit % 100);
        return (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86_400_000.0);
    }

    private static int[] anahtarCoz(int k) {
        return k == 0 ? null : new int[] {k / 10000, k / 100 % 100 - 1, k % 100};
    }

    private void aralikSec(int yil, int ay, int gun) {
        int k = anahtar(yil, ay, gun);
        if (mBas == 0 || mBit != 0) {
            mBas = k;
            mBit = 0;
            mBant.snapTo(0f);
        } else if (k == mBas) {
            mBas = 0;
        } else {
            if (k < mBas) {
                mBit = mBas;
                mBas = k;
            } else {
                mBit = k;
            }
            mBant.snapTo(0f);
            mBant.animateTo(1f);
        }
        mSecOlcek.snapTo(0.4f);
        mSecOlcek.animateTo(1f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        durumuYaz();
        if (mAralikDinleyici != null) mAralikDinleyici.aralikSecildi(anahtarCoz(mBas), anahtarCoz(mBit));
        invalidate();
    }

    /** The range band of one month: one capsule per week row over the days between the ends. */
    private void bantCiz(Canvas c, int yil, int ay, int vurgu, boolean koyu, float cap) {
        if (mBas == 0) return;
        int n = gunSayisi(yil, ay);
        int ilk = anahtar(yil, ay, 1);
        int son = anahtar(yil, ay, n);
        float bant = Math.max(0f, Math.min(1f, mBant.value()));
        if (mBit != 0 && bant > 0.01f && mBit >= ilk && mBas <= son) {
            int g0 = mBas < ilk ? 1 : mBas % 100;
            int g1 = mBit > son ? n : mBit % 100;
            mBoya.setColor((vurgu & 0x00FFFFFF) | (koyu ? 0x40000000 : 0x24000000));
            mBoya.setAlpha(Math.round(mBoya.getAlpha() * bant));
            int g = g0;
            while (g <= g1) {
                int satir = (ilkSutun(yil, ay) + g - 1) / 7;
                int sonG = g;
                while (sonG + 1 <= g1 && (ilkSutun(yil, ay) + sonG) / 7 == satir) sonG++;
                RectF a = new RectF();
                RectF b = new RectF();
                gunYeri(yil, ay, g, a);
                gunYeri(yil, ay, sonG, b);
                float cy = a.centerY();
                // the band grows from the first day towards the last on its spring
                float sol = a.centerX() - cap / 2f;
                float sag = sol + (b.centerX() + cap / 2f - sol) * bant;
                mR.set(sol, cy - cap / 2f, sag, cy + cap / 2f);
                LoxySquircle.draw(c, mR, cap / 2f, mBoya);
                g = sonG + 1;
            }
        }
        float olcek = Math.max(0f, mSecOlcek.value());
        for (int u : new int[] {mBas, mBit}) {
            if (u == 0 || u < ilk || u > son) continue;
            gunYeri(yil, ay, u % 100, mR);
            float cx = mR.centerX();
            float cy = mR.centerY();
            float r = cap / 2f * (u == mBit || mBit == 0 ? olcek : 1f);
            mBoya.setColor(vurgu);
            mR.set(cx - r, cy - r, cx + r, cy + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
    }

    /** The key of a day for {@link #isaretler} (20261210). */
    public static int anahtar(int yil, int ay, int gun) {
        return yil * 10000 + (ay + 1) * 100 + gun;
    }

    /** "10 Aralık 2026 Perşembe". */
    public static String uzunAd(int yil, int ay, int gun) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(yil, ay, gun);
        return gun + " " + ParcaTekerlek.AYLAR[ay] + " " + yil + " " + GUN_ADLARI[(c.get(Calendar.DAY_OF_WEEK) + 5) % 7];
    }

    // ------------------------------------------------------------------ calendar math

    private static int gunSayisi(int yil, int ay) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(yil, ay, 1);
        return c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    /** Monday-based column of the month's first day (0 = Monday). */
    private static int ilkSutun(int yil, int ay) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(yil, ay, 1);
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    private static int[] ayEkle(int yil, int ay, int n) {
        int t = yil * 12 + ay + n;
        return new int[] {Math.floorDiv(t, 12), Math.floorMod(t, 12)};
    }

    private boolean secilebilir(int yil, int ay, int gun) {
        int k = anahtar(yil, ay, gun);
        return k >= mEnAz && k <= mEnCok;
    }

    // ------------------------------------------------------------------ geometry

    private float baslikH() {
        return 50 * d;
    }

    private float gunAdiH() {
        return 24 * d;
    }

    private float hucreW() {
        return (getWidth() - 2 * kenar()) / 7f;
    }

    private float hucreH() {
        return Math.min(46 * d, (getHeight() - baslikH() - gunAdiH() - 6 * d) / 6f);
    }

    private float kenar() {
        return 8 * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int istenen = Math.round(336 * d);
        int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED ? istenen
                : Math.min(istenen, MeasureSpec.getSize(wSpec));
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) w = MeasureSpec.getSize(wSpec);
        int h = Math.round(50 * d + 24 * d + 6 * 46 * d + 6 * d);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    /** Centre of day [gun] of the shown month (offset [ayFark] months, 0 = the shown one). */
    private void gunYeri(int yil, int ay, int gun, RectF out) {
        int i = ilkSutun(yil, ay) + gun - 1;
        float l = kenar() + (i % 7) * hucreW();
        float t = baslikH() + gunAdiH() + (i / 7) * hucreH();
        out.set(l, t, l + hucreW(), t + hucreH());
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private int vurguRengi(boolean koyu) {
        return mVurgu != null ? mVurgu : LoxyColors.pick(LoxyColors.BLUE, koyu);
    }

    /** Where the selection disc should be (only when the chosen day is in the shown month). */
    private boolean mSecilenYerde;

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        mSecilenYerde = false;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = vurguRengi(koyu);
        float mod = Math.max(0f, Math.min(1f, mMod.value()));
        // header: "Aralık 2026 ›" (the chevron turns down in the month list)
        String baslik = ParcaTekerlek.AYLAR[mAy] + " " + mYil;
        if (mod > 0.5f) baslik = String.valueOf(mAylarYili);
        mBaslik.setColor(mod > 0.02f ? vurgu : ramp.labelPrimary);
        mBaslik.setTextAlign(Paint.Align.LEFT);
        float by = baslikH() / 2f;
        float bx = kenar() + 8 * d;
        c.drawText(baslik, bx, ParcaYazi.ortaTaban(mBaslik, by), mBaslik);
        float okX = bx + mBaslik.measureText(baslik) + 10 * d;
        int g = Math.round(13 * d);
        c.save();
        c.rotate(90f * mod, okX, by);
        mOk.setBounds(Math.round(okX - g / 2f), Math.round(by - g / 2f), Math.round(okX + g / 2f),
                Math.round(by + g / 2f));
        mOk.setTint(vurgu);
        mOk.draw(c);
        c.restore();
        // ‹ ›
        int og = Math.round(19 * d);
        float sx = getWidth() - kenar() - 62 * d;
        float tx = getWidth() - kenar() - 20 * d;
        mSol.setBounds(Math.round(sx - og / 2f), Math.round(by - og / 2f), Math.round(sx + og / 2f),
                Math.round(by + og / 2f));
        mSol.setTint(vurgu);
        mSol.draw(c);
        mSag.setBounds(Math.round(tx - og / 2f), Math.round(by - og / 2f), Math.round(tx + og / 2f),
                Math.round(by + og / 2f));
        mSag.setTint(vurgu);
        mSag.draw(c);
        // the body: days (fading out) and months (fading in)
        c.save();
        c.clipRect(0, baslikH(), getWidth(), getHeight());
        if (mod < 0.99f) {
            int a = c.saveLayerAlpha(0, baslikH(), getWidth(), getHeight(), Math.round(255 * (1f - mod)));
            gunler(c, ramp, vurgu, koyu);
            c.restoreToCount(a);
        }
        if (mod > 0.01f) {
            int a = c.saveLayerAlpha(0, baslikH(), getWidth(), getHeight(), Math.round(255 * mod));
            float s = 0.94f + 0.06f * mod;
            c.scale(s, s, getWidth() / 2f, (baslikH() + getHeight()) / 2f);
            aylar(c, ramp, vurgu);
            c.restoreToCount(a);
        }
        c.restore();
    }

    private void gunler(Canvas c, LoxyColors.Ramp ramp, int vurgu, boolean koyu) {
        // day names
        mGunAdi.setColor(ramp.labelTertiary);
        for (int i = 0; i < 7; i++) {
            float x = kenar() + i * hucreW() + hucreW() / 2f;
            c.drawText(GUNLER[i], x, ParcaYazi.ortaTaban(mGunAdi, baslikH() + gunAdiH() / 2f), mGunAdi);
        }
        float kay = mAyKay.value();
        float w = getWidth();
        int ilk = (int) Math.floor(kay);
        c.save();
        c.clipRect(0, baslikH() + gunAdiH(), w, getHeight());
        for (int f = ilk; f <= ilk + 1; f++) {
            float dx = (f - kay) * w;
            if (dx <= -w || dx >= w) continue;
            int[] ya = ayEkle(mYil, mAy, f);
            c.save();
            c.translate(dx, 0);
            ay(c, ya[0], ya[1], ramp, vurgu, koyu, f == 0);
            c.restore();
        }
        c.restore();
    }

    private void ay(Canvas c, int yil, int ay, LoxyColors.Ramp ramp, int vurgu, boolean koyu, boolean gosterilen) {
        Calendar b = Calendar.getInstance();
        int bugun = anahtar(b.get(Calendar.YEAR), b.get(Calendar.MONTH), b.get(Calendar.DAY_OF_MONTH));
        int n = gunSayisi(yil, ay);
        float cap = Math.min(hucreW(), hucreH()) - 6 * d;
        boolean secimBurada = !mAralik && yil == mSecYil && ay == mSecAy;
        if (mAralik) bantCiz(c, yil, ay, vurgu, koyu, cap);
        // the selection disc (sliding on its springs in the shown month)
        if (secimBurada) {
            gunYeri(yil, ay, mSecGun, mR);
            float cx = gosterilen && mSecilenYerde ? mSecX.value() : mR.centerX();
            float cy = gosterilen && mSecilenYerde ? mSecY.value() : mR.centerY();
            if (gosterilen && !mSecilenYerde) {
                mSecX.snapTo(cx);
                mSecY.snapTo(cy);
                mSecilenYerde = true;
            }
            float r = cap / 2f * Math.max(0f, mSecOlcek.value());
            boolean bugunSecili = anahtar(yil, ay, mSecGun) == bugun;
            mBoya.setColor(bugunSecili ? vurgu : (vurgu & 0x00FFFFFF) | (koyu ? 0x4D000000 : 0x29000000));
            mR.set(cx - r, cy - r, cx + r, cy + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        // the pressed cell
        float bas = Math.max(0f, Math.min(1f, mBasili.value()));
        if (gosterilen && bas > 0.01f) {
            float r = cap / 2f * (0.7f + 0.3f * bas);
            mBoya.setColor(koyu ? 0x29FFFFFF : 0x14000000);
            mBoya.setAlpha(Math.round(mBoya.getAlpha() * bas));
            mR.set(mBasX - r, mBasY - r, mBasX + r, mBasY + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        for (int gun = 1; gun <= n; gun++) {
            gunYeri(yil, ay, gun, mR);
            int k = anahtar(yil, ay, gun);
            boolean uc = mAralik && (k == mBas || k == mBit);
            boolean secili = (secimBurada && gun == mSecGun) || uc;
            boolean bugunMu = k == bugun || uc;
            boolean olur = secilebilir(yil, ay, gun);
            int renk;
            int agirlik = 400;
            if (secili && bugunMu) {
                renk = 0xFFFFFFFF;
                agirlik = 600;
            } else if (secili) {
                renk = vurgu;
                agirlik = 600;
            } else if (bugunMu) {
                renk = vurgu;
                agirlik = 600;
            } else {
                renk = ramp.labelPrimary;
            }
            if (!olur) renk = ramp.labelTertiary;
            mSayi.setTypeface(ParcaYazi.yuz(agirlik));
            mSayi.setColor(renk);
            c.drawText(String.valueOf(gun), mR.centerX(), ParcaYazi.ortaTaban(mSayi, mR.centerY()), mSayi);
            if (mIsaretler.contains(k)) {
                mBoya.setColor(secili && bugunMu ? 0xFFFFFFFF : ramp.labelTertiary);
                float nr = 2.2f * d;
                float ny = mR.centerY() + cap / 2f - 5 * d;
                mR.set(mR.centerX() - nr, ny - nr, mR.centerX() + nr, ny + nr);
                LoxySquircle.draw(c, mR, nr, mBoya);
            }
        }
    }

    /** The twelve months of {@link #mAylarYili}: 3 × 4, the shown month in the accent. */
    private void aylar(Canvas c, LoxyColors.Ramp ramp, int vurgu) {
        float ust = baslikH() + 8 * d;
        float hw = (getWidth() - 2 * kenar()) / 3f;
        float hh = (getHeight() - ust - 8 * d) / 4f;
        for (int i = 0; i < 12; i++) {
            float l = kenar() + (i % 3) * hw;
            float t = ust + (i / 3) * hh;
            mR.set(l + 6 * d, t + 6 * d, l + hw - 6 * d, t + hh - 6 * d);
            boolean secili = mAylarYili == mSecYil && i == mSecAy;
            if (secili) {
                mBoya.setColor((vurgu & 0x00FFFFFF) | 0x29000000);
                LoxySquircle.draw(c, mR, Math.min(mR.height(), mR.width()) / 2f, mBoya);
            }
            mSayi.setTypeface(ParcaYazi.yuz(secili ? 600 : 500));
            mSayi.setColor(secili ? vurgu : ramp.labelPrimary);
            c.drawText(KISA_AYLAR[i], mR.centerX(), ParcaYazi.ortaTaban(mSayi, mR.centerY()), mSayi);
        }
    }

    // ------------------------------------------------------------------ changing

    /** After a slide settles: the month it settled on becomes the shown one, without a jump. */
    private void ayiOturt() {
        float v = mAyKay.value();
        int n = Math.round(v);
        if (n == 0) return;
        int[] ya = ayEkle(mYil, mAy, n);
        mYil = ya[0];
        mAy = ya[1];
        mAyKay.snapTo(v - n);
        mSecilenYerde = false;
        durumuYaz();
    }

    private void ayDegistir(int n) {
        if (mMod.value() > 0.5f) {
            mAylarYili += n;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
            return;
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mAyKay.animateTo(Math.round(mAyKay.value()) + n);
    }

    private void modDegistir() {
        boolean aylara = mMod.value() < 0.5f;
        if (aylara) mAylarYili = mYil;
        mMod.animateTo(aylara ? 1f : 0f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void sec(int yil, int ay, int gun) {
        if (!secilebilir(yil, ay, gun)) {
            performHapticFeedback(HapticFeedbackConstants.REJECT);
            return;
        }
        if (mAralik) {
            aralikSec(yil, ay, gun);
            return;
        }
        boolean ayni = yil == mSecYil && ay == mSecAy;
        mSecYil = yil;
        mSecAy = ay;
        mSecGun = gun;
        gunYeri(yil, ay, gun, mR);
        if (ayni && mSecilenYerde) {
            mSecX.animateTo(mR.centerX());
            mSecY.animateTo(mR.centerY());
        } else {
            mSecX.snapTo(mR.centerX());
            mSecY.snapTo(mR.centerY());
            mSecilenYerde = true;
            mSecOlcek.snapTo(0.4f);
            mSecOlcek.animateTo(1f);
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        durumuYaz();
        if (mDinleyici != null) mDinleyici.secildi(yil, ay, gun);
        invalidate();
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkX = x;
                mIlkY = y;
                mKaydi = false;
                mYatay = false;
                mIlkKay = mAyKay.value();
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                if (y > baslikH() + gunAdiH() && mMod.value() < 0.5f) {
                    int[] g = gunBul(x, y);
                    if (g != null) {
                        gunYeri(mYil, mAy, g[2], mR);
                        mBasX = mR.centerX();
                        mBasY = mR.centerY();
                        mBasili.animateTo(1f);
                    }
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mHiz != null) mHiz.addMovement(e);
                if (!mKaydi && Math.hypot(x - mIlkX, y - mIlkY) > 10 * d) {
                    mKaydi = true;
                    mYatay = Math.abs(x - mIlkX) > Math.abs(y - mIlkY) && mMod.value() < 0.5f;
                    mBasili.animateTo(0f);
                    if (!mYatay) getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (mYatay) mAyKay.snapTo(mIlkKay - (x - mIlkX) / Math.max(1f, getWidth()));
                return true;
            case MotionEvent.ACTION_UP: {
                mBasili.animateTo(0f);
                if (mYatay) {
                    mHiz.computeCurrentVelocity(1000);
                    float v = -mHiz.getXVelocity() / Math.max(1f, getWidth());
                    float hedef = Math.round(mAyKay.value() + v * 0.18f);
                    if (Math.abs(v) > 0.6f && hedef == Math.round(mIlkKay)) hedef += v > 0 ? 1 : -1;
                    hedef = Math.max(Math.round(mIlkKay) - 1, Math.min(Math.round(mIlkKay) + 1, hedef));
                    mAyKay.kick(v);
                    mAyKay.animateTo(hedef);
                    if (hedef != Math.round(mIlkKay)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (!mKaydi) {
                    dokun(x, y);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                if (mYatay) mAyKay.animateTo(Math.round(mAyKay.value()));
                return true;
            default:
                return true;
        }
    }

    private void dokun(float x, float y) {
        if (y < baslikH()) {
            if (x > getWidth() - kenar() - 84 * d && x < getWidth() - kenar() - 41 * d) ayDegistir(-1);
            else if (x >= getWidth() - kenar() - 41 * d) ayDegistir(1);
            else modDegistir();
            return;
        }
        if (mMod.value() > 0.5f) {
            float ust = baslikH() + 8 * d;
            float hw = (getWidth() - 2 * kenar()) / 3f;
            float hh = (getHeight() - ust - 8 * d) / 4f;
            int sut = (int) ((x - kenar()) / hw);
            int sat = (int) ((y - ust) / hh);
            if (sut < 0 || sut > 2 || sat < 0 || sat > 3) return;
            mYil = mAylarYili;
            mAy = sat * 3 + sut;
            mAyKay.snapTo(0f);
            mSecilenYerde = false;
            mMod.animateTo(0f);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            durumuYaz();
            return;
        }
        int[] g = gunBul(x, y);
        if (g != null) sec(g[0], g[1], g[2]);
    }

    /** The day of the shown month under (x, y), or null. */
    private int[] gunBul(float x, float y) {
        float t = baslikH() + gunAdiH();
        int sut = (int) ((x - kenar()) / hucreW());
        int sat = (int) ((y - t) / hucreH());
        if (sut < 0 || sut > 6 || sat < 0 || sat > 5) return null;
        int gun = sat * 7 + sut - ilkSutun(mYil, mAy) + 1;
        if (gun < 1 || gun > gunSayisi(mYil, mAy)) return null;
        return new int[] {mYil, mAy, gun};
    }

    // ------------------------------------------------------------------ accessibility

    private static final int A_SONRAKI_GUN = View.generateViewId();
    private static final int A_ONCEKI_GUN = View.generateViewId();
    private static final int A_SONRAKI_HAFTA = View.generateViewId();
    private static final int A_ONCEKI_HAFTA = View.generateViewId();
    private static final int A_SONRAKI_AY = View.generateViewId();
    private static final int A_ONCEKI_AY = View.generateViewId();

    private void durumuYaz() {
        setStateDescription(durum());
    }

    private String durum() {
        if (!mAralik) return uzunAd(mSecYil, mSecAy, mSecGun);
        if (mBas == 0) return "Başlangıç günü seçilmedi";
        int[] a = anahtarCoz(mBas);
        if (mBit == 0) return uzunAd(a[0], a[1], a[2]) + ", bitiş günü seç";
        int[] b = anahtarCoz(mBit);
        return uzunAd(a[0], a[1], a[2]) + " ile " + uzunAd(b[0], b[1], b[2]) + " arası, " + geceSayisi() + " gece";
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.CalendarView.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (getContentDescription() == null) info.setContentDescription("Takvim");
        info.setStateDescription(durum());
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_SONRAKI_GUN, "Sonraki gün"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_ONCEKI_GUN, "Önceki gün"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_SONRAKI_HAFTA, "Sonraki hafta"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_ONCEKI_HAFTA, "Önceki hafta"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_SONRAKI_AY, "Sonraki ay"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_ONCEKI_AY, "Önceki ay"));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        int gunFark = action == A_SONRAKI_GUN ? 1 : action == A_ONCEKI_GUN ? -1 : action == A_SONRAKI_HAFTA ? 7
                : action == A_ONCEKI_HAFTA ? -7 : 0;
        int ayFark = action == A_SONRAKI_AY ? 1 : action == A_ONCEKI_AY ? -1 : 0;
        if (gunFark == 0 && ayFark == 0) return super.performAccessibilityAction(action, args);
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(mSecYil, mSecAy, mSecGun);
        if (gunFark != 0) c.add(Calendar.DAY_OF_MONTH, gunFark);
        if (ayFark != 0) c.add(Calendar.MONTH, ayFark);
        int y = c.get(Calendar.YEAR);
        int m = c.get(Calendar.MONTH);
        if (y != mYil || m != mAy) {
            mYil = y;
            mAy = m;
            mAyKay.snapTo(0f);
            mSecilenYerde = false;
        }
        sec(y, m, c.get(Calendar.DAY_OF_MONTH));
        announceForAccessibility(uzunAd(mSecYil, mSecAy, mSecGun));
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        mAyKay.stop();
        mMod.stop();
        if (mHiz != null) {
            mHiz.recycle();
            mHiz = null;
        }
        super.onDetachedFromWindow();
    }
}
