/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.calculator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyHesap;
import com.loxy.common.LoxySpringValue;
import com.loxy.parca.ParcaVurgu;
import com.loxy.parca.ParcaYay;
import com.loxy.parca.ParcaYazi;

import java.util.ArrayList;
import java.util.List;

/**
 * The number display. Three lines stand on each other: what was asked before (small), what is being written (large)
 * and what it makes so far (small, below). Every sign is a piece of its own that travels: a new digit grows in and the
 * others make room, "=" lifts the question up and the answer grows into its place. One spring carries all of it.
 */
final class HesapEkrani extends View {

    interface Dinleyici {
        /** A swipe over the number takes the last sign away. */
        void sil();

        void basiliTutuldu();
    }

    private static final int UST = 0;
    private static final int ANA = 1;
    private static final int ALT = 2;

    /** One drawn sign with the place it comes from (0) and the place it goes to (1). */
    private static final class Isaret {
        char c;
        /** Position in the unformatted text; dots between thousands have the digit they stand before, negated. */
        int sira;
        float x0, y0, boy0, alfa0, x1, y1, boy1, alfa1;
        int renk0, renk1;

        float x(float p) {
            return x0 + (x1 - x0) * p;
        }

        float y(float p) {
            return y0 + (y1 - y0) * p;
        }

        float boy(float p) {
            return Math.max(0f, boy0 + (boy1 - boy0) * p);
        }

        float alfa(float p) {
            return Math.max(0f, Math.min(1f, alfa0 + (alfa1 - alfa0) * p));
        }
    }

    private final float mDensity;
    private final int mSlop;
    private final TextPaint mBoya = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mAkis;
    private final LoxySpringValue mSarsinti;
    @SuppressWarnings("unchecked")
    private final List<Isaret>[] mKatman = new List[] {new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};
    private final String[] mMetin = {"", "", ""};
    private boolean mHata;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private float mBasX;
    private float mBasY;
    private float mSonX;
    private boolean mKaydirma;
    private boolean mBirakildi;
    private final Runnable mUzun = () -> {
        mBirakildi = true;
        LoxyHaptics.longPress(this);
        if (mDinleyici != null) mDinleyici.basiliTutuldu();
    };

    HesapEkrani(Context c) {
        super(c);
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mAkis = new LoxySpringValue(1f, ParcaYay.uygun(c, new float[] {520f, 0.80f}), (v, vel, bitti) -> {
            if (bitti && v > 0.99f) temizle();
            invalidate();
        });
        mSarsinti = new LoxySpringValue(0f, ParcaYay.SARSINTI, (v, vel, bitti) -> invalidate());
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    HesapEkrani koyu(Boolean k) {
        mKoyuZorla = k;
        return this;
    }

    // ------------------------------------------------------------------ what is shown

    /** The state while something is being written: the expression and what it makes ("" = nothing yet). */
    void yaz(String ifade, String sonuc) {
        goster("", ifade, sonuc, false, false);
    }

    /** "=" was pressed: the question goes up, the answer takes its place. */
    void sonuc(String ifade, String sonuc, boolean tanimsiz) {
        goster(ifade, sonuc, "", true, tanimsiz);
        if (tanimsiz) {
            LoxyHaptics.reject(this);
            if (ParcaYay.sismeCarpani(getContext()) > 0f) mSarsinti.kick(900f * mDensity);
        }
    }

    private void goster(String ust, String ana, String alt, boolean esittir, boolean hata) {
        final float p = Math.max(0f, Math.min(1.1f, mAkis.value()));
        // where everything is right now is where it starts from
        for (List<Isaret> k : mKatman) {
            for (Isaret i : k) {
                float x = i.x(p);
                float y = i.y(p);
                float boy = i.boy(p);
                float alfa = i.alfa(p);
                i.renk0 = LoxyColors.mix(i.renk0, i.renk1, Math.min(1f, p));
                i.x0 = x;
                i.y0 = y;
                i.boy0 = boy;
                i.alfa0 = alfa;
            }
        }
        if (esittir && !mMetin[ANA].isEmpty()) {
            // the question becomes the upper line, the answer that was waiting below becomes the large one
            sondur(mKatman[UST], -14f);
            mKatman[ANA].addAll(0, mKatman[UST]);
            mKatman[UST] = mKatman[ANA];
            mKatman[ANA] = mKatman[ALT];
            mKatman[ALT] = new ArrayList<>();
            mMetin[UST] = mMetin[ANA];
            mMetin[ANA] = mMetin[ALT];
            mMetin[ALT] = "";
        }
        mHata = hata;
        yerlestir(UST, ust);
        yerlestir(ANA, ana);
        yerlestir(ALT, alt);
        setContentDescription(LoxyHesap.grupla(ana) + (alt.isEmpty() ? "" : " = " + LoxyHesap.grupla(alt)));
        if (getWidth() == 0 || !isAttachedToWindow() && getParent() == null) {
            mAkis.snapTo(1f);
            return;
        }
        mAkis.snapTo(0f);
        mAkis.animateTo(1f);
    }

    /** For still pictures: the movement stopped at {@code p}. */
    void resimde(float p) {
        mAkis.snapTo(p);
    }

    /** The signs that have gone are forgotten once nothing moves. */
    private void temizle() {
        for (List<Isaret> k : mKatman) k.removeIf(i -> i.alfa1 <= 0f);
    }

    private void sondur(List<Isaret> k, float dy) {
        for (Isaret i : k) {
            if (i.alfa1 <= 0f) continue;
            i.x1 = i.x0;
            i.y1 = i.y0 + dy * mDensity;
            i.boy1 = i.boy0;
            i.alfa1 = 0f;
            i.renk1 = i.renk0;
        }
    }

    // ------------------------------------------------------------------ measures

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return com.loxy.common.LoxyDesign.theme(getContext()) != 0;
    }

    private float kenar() {
        return 28f * mDensity;
    }

    private float enBuyuk() {
        return Math.max(38f * mDensity, Math.min(80f * mDensity, getHeight() * 0.26f));
    }

    private float altBoy() {
        return Math.max(20f * mDensity, Math.min(27f * mDensity, getHeight() * 0.1f));
    }

    private float altTaban() {
        return getHeight() - 0.42f * altBoy() - 4f * mDensity;
    }

    private float anaTaban() {
        return altTaban() - altBoy() * 1.62f;
    }

    /** The top of what is written, from the top of the view (the history ends above it). */
    float yaziUstu() {
        return anaTaban() - enBuyuk() * 0.72f - 22f * mDensity - altBoy() * 1.4f;
    }

    private void bicimle(int katman, float boy) {
        mBoya.setTypeface(ParcaYazi.yuz(400));
        mBoya.setTextSize(boy);
    }

    /** An operation has air on both sides, except where it only signs a number. */
    private float isaretBoslugu(String s, int i, float boy) {
        char c = s.charAt(i);
        if (!LoxyHesap.islem(c) || c == '^' || i == 0) return 0f;
        char o = s.charAt(i - 1);
        return LoxyHesap.islem(o) || o == '(' ? 0f : boy * 0.17f;
    }

    private float en(String s, int bas, int son, float boy) {
        float w = 0f;
        for (int i = bas; i < son; i++) {
            if (noktaOnunde(s, i) && i > bas) w += mBoya.measureText(".");
            w += mBoya.measureText(s, i, i + 1) + 2 * isaretBoslugu(s, i, boy);
        }
        return w;
    }

    /** A dot between the thousands stands before digit {@code i}. */
    private static boolean noktaOnunde(String s, int i) {
        if (i == 0 || !rakam(s.charAt(i)) || !rakam(s.charAt(i - 1))) return false;
        int b = i;
        while (b > 0 && rakam(s.charAt(b - 1))) b--;
        if (b > 0 && s.charAt(b - 1) == ',') return false;
        int e = i;
        while (e < s.length() && rakam(s.charAt(e))) e++;
        return (e - i) % 3 == 0;
    }

    private static boolean rakam(char c) {
        return c >= '0' && c <= '9';
    }

    /** Lays out {@code s} on its line and gives every sign its way there. */
    private void yerlestir(int katman, String s) {
        final List<Isaret> k = mKatman[katman];
        final String eski = mMetin[katman];
        mMetin[katman] = s;
        int ortak = 0;
        while (ortak < s.length() && ortak < eski.length() && s.charAt(ortak) == eski.charAt(ortak)) ortak++;
        final boolean sozcuk = katman == ANA && mHata;
        final float w = getWidth() - 2 * kenar();
        final float buyuk = katman == ANA ? enBuyuk() : altBoy();
        final float kucuk = katman == ANA ? Math.min(buyuk, 33f * mDensity) : altBoy() * 0.8f;
        float boy = buyuk;
        bicimle(katman, boy);
        if (w > 0) {
            float gereken = en(s, 0, s.length(), boy);
            if (gereken > w) boy = Math.max(kucuk, boy * w / gereken);
        }
        bicimle(katman, boy);
        // Lines from the end backwards; only the large text may take three, broken before an operation.
        final int enCok = katman == ANA ? 3 : 1;
        List<int[]> satirlar = new ArrayList<>();
        int son = s.length();
        while (son > 0 && satirlar.size() < enCok) {
            int bas = son;
            int kirik = -1;
            while (bas > 0 && en(s, bas - 1, son, boy) <= w) {
                bas--;
                if (bas > 0 && LoxyHesap.islem(s.charAt(bas)) && s.charAt(bas) != '^') kirik = bas;
            }
            if (bas > 0 && kirik > 0 && satirlar.size() < enCok - 1) bas = kirik;
            if (bas == son) bas = son - 1; // nothing fits: never stand still
            satirlar.add(new int[] {bas, son});
            son = bas;
        }
        final float taban = katman == ANA ? anaTaban() : katman == ALT ? altTaban()
                : anaTaban() - enBuyuk() * 0.72f - 22f * mDensity;
        final boolean koyu = koyu();
        final LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        final int vurgu = ParcaVurgu.renk(getContext());
        final int islem = koyu ? LoxyColors.mix(vurgu, 0xFFFFFFFF, 0.18f) : vurgu;
        final int metin = sozcuk ? LoxyColors.pick(LoxyColors.RED, koyu)
                : katman == ANA ? ramp.labelPrimary : ramp.labelSecondary;
        final List<Isaret> yeni = new ArrayList<>();
        for (int r = 0; r < satirlar.size(); r++) {
            int[] a = satirlar.get(r);
            float x = getWidth() - kenar() - en(s, a[0], a[1], boy);
            float y = taban - r * boy * 1.18f;
            for (int i = a[0]; i < a[1]; i++) {
                if (!sozcuk && noktaOnunde(s, i) && i > a[0]) {
                    yeni.add(kur(k, '.', -i, i < ortak || i <= ortak, x, y, boy, metin));
                    x += mBoya.measureText(".");
                }
                float b = sozcuk ? 0f : isaretBoslugu(s, i, boy);
                char c = s.charAt(i);
                boolean op = !sozcuk && katman == ANA && (LoxyHesap.islem(c) || c == '%');
                yeni.add(kur(k, c, i + 1, i < ortak, x + b, y, boy, op ? islem : metin));
                x += mBoya.measureText(s, i, i + 1) + 2 * b;
            }
        }
        // what is left over has been taken away: it shrinks where it stands
        for (Isaret i : k) {
            if (i.alfa1 > 0f) {
                i.x1 = i.x0 + i.boy0 * 0.12f;
                i.y1 = i.y0 - i.boy0 * 0.12f;
                i.boy1 = i.boy0 * 0.55f;
                i.renk1 = i.renk0;
                i.alfa1 = 0f;
            }
            yeni.add(i);
        }
        mKatman[katman] = yeni;
    }

    private Isaret kur(List<Isaret> eskiler, char c, int sira, boolean ayni, float x, float y, float boy, int renk) {
        Isaret b = null;
        if (ayni) {
            for (Isaret i : eskiler) {
                if (i.alfa1 > 0f && i.sira == sira && i.c == c) {
                    b = i;
                    eskiler.remove(i);
                    break;
                }
            }
        }
        if (b == null) {
            b = new Isaret();
            b.c = c;
            b.sira = sira;
            // grows out of its own middle
            b.boy0 = boy * 0.45f;
            b.x0 = x + boy * 0.15f;
            b.y0 = y - boy * 0.2f;
            b.alfa0 = 0f;
            b.renk0 = renk;
        }
        b.x1 = x;
        b.y1 = y;
        b.boy1 = boy;
        b.alfa1 = 1f;
        b.renk1 = renk;
        return b;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        for (int i = 0; i < 3; i++) yerlestir(i, mMetin[i]);
        mAkis.snapTo(1f);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        final float p = mAkis.value();
        mBoya.setTypeface(ParcaYazi.yuz(400));
        final float sars = mSarsinti.value();
        for (int k = 0; k < 3; k++) {
            for (Isaret i : mKatman[k]) {
                float alfa = i.alfa(p);
                if (alfa <= 0.004f) continue;
                int renk = LoxyColors.mix(i.renk0, i.renk1, Math.max(0f, Math.min(1f, p)));
                mBoya.setTextSize(i.boy(p));
                mBoya.setColor(renk);
                mBoya.setAlpha(Math.round((renk >>> 24) * alfa));
                c.drawText(String.valueOf(i.c), i.x(p) + (k == ANA ? sars : 0f), i.y(p), mBoya);
            }
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasX = mSonX = e.getX();
                mBasY = e.getY();
                mKaydirma = false;
                mBirakildi = false;
                postDelayed(mUzun, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mBirakildi) return true;
                float dx = e.getX() - mBasX;
                float dy = e.getY() - mBasY;
                if (Math.hypot(dx, dy) > mSlop) removeCallbacks(mUzun);
                if (!mKaydirma && Math.abs(dx) > mSlop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    mKaydirma = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mSonX = e.getX();
                    adim();
                }
                // a longer swipe takes more, one sign for each step of the way
                while (mKaydirma && Math.abs(e.getX() - mSonX) >= 38f * mDensity) {
                    mSonX += Math.signum(e.getX() - mSonX) * 38f * mDensity;
                    adim();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mUzun);
                return true;
            default:
                return true;
        }
    }

    private void adim() {
        LoxyHaptics.tick(this);
        if (mDinleyici != null) mDinleyici.sil();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mUzun);
        mAkis.stop();
        mSarsinti.stop();
    }
}
