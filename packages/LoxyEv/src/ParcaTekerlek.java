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
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * Wheel picker (user, 9 Dec: "seçim elemanları"): one or more columns on a drum. Rows are projected on a cylinder
 * (they lean away and fade towards the edges), the middle row sits in a band, and every row that passes the band
 * ticks under the finger. A fling glides on a critically damped spring to the row it would stop at (no duration
 * animator); a column that does not loop rubber-bands at its ends. The band is a plain fill or our glass as a lens
 * ({@link Bant#CAM}: it magnifies the chosen row).
 */
public class ParcaTekerlek extends View {

    public interface Dinleyici {
        void secildi(ParcaTekerlek t, int sutun, int indeks);
    }

    public enum Bant {
        DOLGU, CAM
    }

    private static final class Sutun {
        String[] ogeler;
        boolean dongu;
        float agirlik;
        int hizala;
        String birim;
        LoxySpringValue konum;
        int sonTik;
        int sonBildirim;
        final RectF alan = new RectF();
    }

    private final float mDensity;
    private final List<Sutun> mSutunlar = new ArrayList<>();
    private final TextPaint mYazi = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBirim = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBant = new RectF();
    private final RectF mLensAlan = new RectF();
    private ParcaMercek mMercek;
    private Bant mBantBicimi = Bant.DOLGU;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private VelocityTracker mHiz;
    private Sutun mTutulan;
    private float mSonY;
    private float mIlkY;
    private boolean mSurukleme;

    public ParcaTekerlek(Context context) {
        this(context, null);
    }

    public ParcaTekerlek(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        ParcaYazi.uygula(mYazi, ParcaYazi.Stil.BASLIK3, mDensity);
        mYazi.setTypeface(ParcaYazi.yuz(400));
        mYazi.setTextSize(22f * mDensity);
        ParcaYazi.uygula(mBirim, ParcaYazi.Stil.GOVDE_KALIN, mDensity);
        setFocusable(true);
        setClickable(true);
    }

    // ------------------------------------------------------------------ API

    /** Adds a column; [hizala] -1 start, 0 centre, 1 end; returns its index. */
    public int sutunEkle(String[] ogeler, boolean dongu, float agirlik, int hizala) {
        Sutun s = new Sutun();
        s.ogeler = ogeler;
        s.dongu = dongu;
        s.agirlik = agirlik;
        s.hizala = hizala;
        final Sutun ref = s;
        s.konum = new LoxySpringValue(0f, ParcaYay.APPLE_SMOOTH, (v, hiz, durdu) -> konumDegisti(ref, v, durdu));
        mSutunlar.add(s);
        invalidate();
        return mSutunlar.size() - 1;
    }

    /** A fixed unit drawn after the chosen row of a column ("sa", "dk"). */
    public void setBirim(int sutun, String birim) {
        mSutunlar.get(sutun).birim = birim;
        invalidate();
    }

    public void setSecili(int sutun, int indeks, boolean animasyon) {
        Sutun s = mSutunlar.get(sutun);
        float hedef = indeks;
        if (s.dongu) {
            // the nearest turn of the drum that shows [indeks]
            int n = s.ogeler.length;
            float v = s.konum.value();
            float tur = (float) Math.floor(v / n) * n;
            hedef = tur + indeks;
            if (hedef - v > n / 2f) hedef -= n;
            if (v - hedef > n / 2f) hedef += n;
        }
        if (animasyon) {
            s.konum.setSpring(ParcaYay.uygun(getContext(), ParcaYay.APPLE_SMOOTH));
            s.konum.animateTo(hedef);
        } else {
            s.sonTik = Math.round(hedef);
            s.sonBildirim = indeks;
            s.konum.snapTo(hedef);
        }
    }

    public int getSecili(int sutun) {
        Sutun s = mSutunlar.get(sutun);
        return indeks(s, Math.round(s.konum.value()));
    }

    public void setBant(Bant b) {
        mBantBicimi = b == null ? Bant.DOLGU : b;
        invalidate();
    }

    public void setKoyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /** Hours 00–23 and minutes 00–59, both looping. */
    public static ParcaTekerlek saat(Context c, int saat, int dakika) {
        ParcaTekerlek t = new ParcaTekerlek(c);
        String[] sa = new String[24];
        for (int i = 0; i < 24; i++) sa[i] = (i < 10 ? "0" : "") + i;
        String[] dk = new String[60];
        for (int i = 0; i < 60; i++) dk[i] = (i < 10 ? "0" : "") + i;
        t.sutunEkle(sa, true, 1f, 1);
        t.sutunEkle(dk, true, 1f, -1);
        t.setSecili(0, saat, false);
        t.setSecili(1, dakika, false);
        return t;
    }

    /**
     * Duration (a timer, a reminder before an event): hours 0–23, minutes and seconds 0–59 with their units beside
     * the band ("sa", "dk", "sn"); [saniyeli] false leaves the seconds out. Nothing loops past zero, as a countdown
     * does not.
     */
    public static ParcaTekerlek sure(Context c, int saat, int dakika, int saniye, boolean saniyeli) {
        ParcaTekerlek t = new ParcaTekerlek(c);
        String[] sa = new String[24];
        for (int i = 0; i < 24; i++) sa[i] = String.valueOf(i);
        String[] dk = new String[60];
        for (int i = 0; i < 60; i++) dk[i] = String.valueOf(i);
        t.sutunEkle(sa, false, 1f, 1);
        t.setBirim(0, "sa");
        t.sutunEkle(dk, true, 1f, 1);
        t.setBirim(1, "dk");
        if (saniyeli) {
            t.sutunEkle(dk.clone(), true, 1f, 1);
            t.setBirim(2, "sn");
        }
        t.setSecili(0, Math.max(0, Math.min(23, saat)), false);
        t.setSecili(1, Math.max(0, Math.min(59, dakika)), false);
        if (saniyeli) t.setSecili(2, Math.max(0, Math.min(59, saniye)), false);
        return t;
    }

    /** Seconds of a {@link #sure} wheel's choice. */
    public static int sureSaniye(ParcaTekerlek t) {
        int s = t.getSecili(0) * 3600 + t.getSecili(1) * 60;
        if (t.mSutunlar.size() > 2) s += t.getSecili(2);
        return s;
    }

    public static final String[] AYLAR = {"Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos",
            "Eylül", "Ekim", "Kasım", "Aralık"};

    /** Day, month (names) and year; day and month loop. */
    public static ParcaTekerlek tarih(Context c, int gun, int ay, int yil) {
        ParcaTekerlek t = new ParcaTekerlek(c);
        String[] g = new String[31];
        for (int i = 0; i < 31; i++) g[i] = String.valueOf(i + 1);
        String[] y = new String[101];
        for (int i = 0; i <= 100; i++) y[i] = String.valueOf(1970 + i);
        t.sutunEkle(g, true, 0.7f, 1);
        t.sutunEkle(AYLAR, true, 1.5f, 0);
        t.sutunEkle(y, false, 1f, -1);
        t.setSecili(0, gun - 1, false);
        t.setSecili(1, ay, false);
        t.setSecili(2, Math.max(0, Math.min(100, yil - 1970)), false);
        return t;
    }

    // ------------------------------------------------------------------ model

    private float satir() {
        return 36f * mDensity;
    }

    private float yaricap() {
        return getHeight() / 2f;
    }

    private int indeks(Sutun s, int i) {
        int n = s.ogeler.length;
        if (s.dongu) return ((i % n) + n) % n;
        return Math.max(0, Math.min(n - 1, i));
    }

    private void konumDegisti(Sutun s, float v, boolean durdu) {
        int tik = Math.round(v);
        if (tik != s.sonTik) {
            s.sonTik = tik;
            if (s.dongu || (tik >= 0 && tik < s.ogeler.length)) LoxyHaptics.tick(this);
        }
        if (durdu && mTutulan != s) {
            int i = indeks(s, Math.round(v));
            if (i != s.sonBildirim) {
                s.sonBildirim = i;
                if (mDinleyici != null) mDinleyici.secildi(this, mSutunlar.indexOf(s), i);
                sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
            }
        }
        invalidate();
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, resolveSize(Math.round(208 * mDensity), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pay = 10f * mDensity;
        float top = 0f;
        for (Sutun s : mSutunlar) top += s.agirlik;
        float x = pay;
        float gen = w - 2 * pay;
        for (Sutun s : mSutunlar) {
            float sw = gen * s.agirlik / Math.max(0.01f, top);
            s.alan.set(x, 0, x + sw, h);
            x += sw;
        }
        float rh = satir();
        mBant.set(pay, h / 2f - rh / 2f, w - pay, h / 2f + rh / 2f);
        mLensAlan.set(mBant.left, mBant.top - rh * 1.5f, mBant.right, mBant.bottom + rh * 1.5f);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mSutunlar.isEmpty()) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float rh = satir();
        c.save();
        c.clipOutRect(mBant);
        satirlar(c, ramp, false);
        c.restore();
        if (mBantBicimi == Bant.CAM && c.isHardwareAccelerated()) {
            if (mMercek == null) mMercek = new ParcaMercek(this).yaziIcin(true);
            mMercek.ciz(c, mBant, rh / 2f, mLensAlan, cv -> {
                cv.save();
                cv.clipRect(mLensAlan);
                satirlar(cv, ramp, true);
                cv.restore();
            }, 0f);
        } else {
            mBoya.setColor(koyu ? 0x3D767680 : 0x1F767680);
            float r = 9f * mDensity;
            LoxySquircle.draw(c, mBant, r, mBoya);
            c.save();
            c.clipRect(mBant);
            satirlar(c, ramp, true);
            c.restore();
        }
    }

    private void satirlar(Canvas c, LoxyColors.Ramp ramp, boolean tam) {
        float rh = satir();
        float cy = getHeight() / 2f;
        float R = yaricap();
        Paint.FontMetrics fm = mYazi.getFontMetrics();
        float taban = -(fm.ascent + fm.descent) / 2f;
        for (Sutun s : mSutunlar) {
            float v = s.konum.value();
            int orta = Math.round(v);
            float x = s.hizala < 0 ? s.alan.left + 14 * mDensity
                    : (s.hizala > 0 ? s.alan.right - 14 * mDensity : s.alan.centerX());
            mYazi.setTextAlign(s.hizala < 0 ? Paint.Align.LEFT : (s.hizala > 0 ? Paint.Align.RIGHT : Paint.Align.CENTER));
            for (int k = -6; k <= 6; k++) {
                int i = orta + k;
                if (!s.dongu && (i < 0 || i >= s.ogeler.length)) continue;
                float d = i - v;
                float teta = d * rh / R;
                if (Math.abs(teta) > 1.5f) continue;
                float cos = (float) Math.cos(teta);
                float y = cy + R * (float) Math.sin(teta);
                int renk = ramp.labelPrimary;
                if (!tam) {
                    float a = (0.22f + 0.6f * cos * cos) * ((renk >>> 24) / 255f);
                    renk = (renk & 0x00FFFFFF) | (Math.round(a * 255) << 24);
                }
                mYazi.setColor(renk);
                c.save();
                c.translate(x, y);
                float buyut = tam && mBantBicimi == Bant.CAM ? 1.06f : 1f;
                c.scale((1f - 0.06f * (1f - cos)) * buyut, cos * buyut);
                c.drawText(s.ogeler[indeks(s, i)], 0, taban, mYazi);
                c.restore();
            }
            if (s.birim != null && tam) {
                mBirim.setColor(ramp.labelPrimary);
                mBirim.setTextAlign(Paint.Align.LEFT);
                String en = s.ogeler[indeks(s, orta)];
                float bx = s.hizala < 0 ? x + mYazi.measureText(en) + 8 * mDensity : s.alan.centerX() + 22 * mDensity;
                Paint.FontMetrics bf = mBirim.getFontMetrics();
                c.drawText(s.birim, bx, cy - (bf.ascent + bf.descent) / 2f, mBirim);
            }
        }
    }

    // ------------------------------------------------------------------ touch

    private Sutun sutunAt(float x) {
        for (Sutun s : mSutunlar) if (x >= s.alan.left && x < s.alan.right) return s;
        if (mSutunlar.isEmpty()) return null;
        return x < getWidth() / 2f ? mSutunlar.get(0) : mSutunlar.get(mSutunlar.size() - 1);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float rh = satir();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTutulan = sutunAt(e.getX());
                if (mTutulan == null) return false;
                mTutulan.konum.stop();
                mSonY = mIlkY = e.getY();
                mSurukleme = false;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mTutulan == null) return false;
                mHiz.addMovement(e);
                if (!mSurukleme && Math.abs(e.getY() - mIlkY) > 6 * mDensity) mSurukleme = true;
                float dy = e.getY() - mSonY;
                mSonY = e.getY();
                if (mSurukleme) {
                    float v = mTutulan.konum.value();
                    float ham = v - dy / rh;
                    if (!mTutulan.dongu) {
                        // move in "unrubbered" space so the resistance grows smoothly
                        float max = mTutulan.ogeler.length - 1;
                        if ((v < 0f && dy > 0) || (v > max && dy < 0)) ham = v - dy / rh * 0.35f;
                    }
                    mTutulan.konum.snapTo(ham);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mTutulan == null) return false;
                Sutun s = mTutulan;
                mTutulan = null;
                float v = s.konum.value();
                float hedef;
                float hizSatir = 0f;
                if (mSurukleme) {
                    mHiz.addMovement(e);
                    mHiz.computeCurrentVelocity(1000);
                    hizSatir = -mHiz.getYVelocity() / rh;
                    hedef = Math.round(v + hizSatir * 0.32f);
                } else {
                    // tap: the row under the finger comes to the band
                    float y = e.getY() - getHeight() / 2f;
                    float R = yaricap();
                    float teta = (float) Math.asin(Math.max(-0.99f, Math.min(0.99f, y / R)));
                    hedef = Math.round(v + teta * R / rh);
                    performClick();
                }
                if (!s.dongu) hedef = Math.max(0, Math.min(s.ogeler.length - 1, hedef));
                // Stüdyo note 176 ("animasyonlar sorunlu"): the drum used to leave the finger at 60 % of its speed
                // and then catch up — a hitch on every fling. Now it leaves at the finger's own speed and slows
                // like friction: a critically damped spring whose rate is speed / distance moves as a pure
                // exponential decay (x = D·e^(−ωt), starting speed ωD = the finger's), so it glides and lands
                // exactly on a row without overshoot. A slow release or a tap settles with Apple's smooth spring.
                float D = hedef - v;
                boolean kayar = Math.abs(hizSatir) > 0.6f && Math.abs(D) > 0.08f && Math.signum(D) == Math.signum(hizSatir);
                if (kayar) {
                    float w = Math.max(3.2f, Math.min(26f, Math.abs(hizSatir / D)));
                    s.konum.setSpring(ParcaYay.uygun(getContext(), new float[] {w * w, 1f}));
                    s.konum.animateTo(hedef);
                    s.konum.kick(hizSatir);
                } else {
                    s.konum.setSpring(ParcaYay.uygun(getContext(), com.loxy.common.LoxyMotion.spring(0.42f, 1f)));
                    s.konum.animateTo(hedef);
                }
                if (mHiz != null) {
                    mHiz.recycle();
                    mHiz = null;
                }
                return true;
            }
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < mSutunlar.size(); i++) {
            if (i > 0) b.append(' ');
            b.append(mSutunlar.get(i).ogeler[getSecili(i)]);
        }
        info.setText(b);
        info.setClassName("android.widget.NumberPicker");
    }
}
