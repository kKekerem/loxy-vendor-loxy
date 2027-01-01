/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyTint;

/**
 * A system icon (user, 9 Dec: "çift renkli ikon"): a symbol in two tones, on a tile or bare. The same symbol and
 * colour pair look right in every style, so the style is ONE setting of the system (Ayarlar › Loxy UI › Simge
 * stili) and every row, tile and shortcut follows it:
 * <ul>
 * <li>{@link Stil#RENKLI}: vivid tile lit from inside like ice, white symbol, its inner areas white 50%.</li>
 * <li>{@link Stil#ACIK}: a deep tile of the colour, symbol in the colour, inner areas the colour at 35%.</li>
 * <li>{@link Stil#KOYU}: dark (or light) neutral tile, symbol in the colour with its inner areas at 40%.</li>
 * <li>{@link Stil#TONLU}: neutral tile, every symbol in one tint (the accent), two tones of it.</li>
 * <li>{@link Stil#YALIN}: no tile, the symbol in the colour, hierarchical.</li>
 * </ul>
 * The tile is a continuous-corner squircle (no frame, no outline). The symbol keeps its own animation
 * ({@link #oynat(View)}).
 */
public final class ParcaIkonKutusu extends Drawable implements Drawable.Callback {

    public enum Stil {
        RENKLI("Renkli"), ACIK("Açık"), KOYU("Koyu"), TONLU("Tonlu"), YALIN("Yalın");

        public final String ad;

        Stil(String ad) {
            this.ad = ad;
        }
    }

    private static volatile Stil sVarsayilan = Stil.RENKLI;
    private static volatile int[] sTon = LoxyColors.BLUE;

    /** The system-wide icon style (one setting, every icon follows it). */
    public static void setVarsayilanStil(Stil s) {
        sVarsayilan = s == null ? Stil.RENKLI : s;
    }

    public static Stil varsayilanStil() {
        return sVarsayilan;
    }

    /** The tint of {@link Stil#TONLU} (the accent colour pair). */
    public static void setVarsayilanTon(int[] ton) {
        sTon = ton == null ? LoxyColors.BLUE : ton;
    }

    private static volatile float sTonHue = 211f;
    private static volatile float sTonDoygunluk = 1f;

    /**
     * Apple's tinted icons (Stüdyo note 179, 9 Dec: "Tinted için Apple gibi 2 bar, oradan ayarlayalım"): one bar picks
     * the hue (0–360), the other the saturation (0 = almost white, the tint fades; 1 = the full colour). Sets the
     * {@link Stil#TONLU} pair: a deeper value for the light theme (reads on a white tile), a brighter one for dark.
     */
    public static void setTon(float hue, float doygunluk) {
        sTonHue = ((hue % 360f) + 360f) % 360f;
        sTonDoygunluk = Math.max(0f, Math.min(1f, doygunluk));
        int acik = android.graphics.Color.HSVToColor(new float[] {sTonHue, sTonDoygunluk, 0.88f});
        int koyu = android.graphics.Color.HSVToColor(new float[] {sTonHue, sTonDoygunluk * 0.88f, 1f});
        sTon = new int[] {acik, koyu};
    }

    public static float tonHue() {
        return sTonHue;
    }

    public static float tonDoygunluk() {
        return sTonDoygunluk;
    }

    private final ParcaSembol mSembol;
    private final int[] mRenk;
    private Stil mStil;
    private Boolean mKoyu;
    private final Paint mZemin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mAlpha = 255;
    private float mOlcek = 1f;
    private int mSonAna, mSonIkinci, mSonAlpha = -1;

    /** [sembol] a {@link ParcaSembol} id, [renk] a system colour pair ({@link LoxyColors#BLUE}...). */
    public ParcaIkonKutusu(int sembol, int[] renk) {
        mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.ORTA).optik();
        mSembol.setCallback(this);
        mRenk = renk == null ? LoxyColors.GRAY : renk;
    }

    /** null = follow the system style. */
    public ParcaIkonKutusu setStil(Stil s) {
        if (s == mStil) return this;
        mStil = s;
        invalidateSelf();
        return this;
    }

    public Stil stil() {
        return mStil != null ? mStil : sVarsayilan;
    }

    public ParcaIkonKutusu setKoyu(Boolean k) {
        if (k == null ? mKoyu == null : k.equals(mKoyu)) return this;
        mKoyu = k;
        invalidateSelf();
        return this;
    }

    /** Press / pop scale around the centre. */
    public void setOlcek(float s) {
        if (s == mOlcek) return;
        mOlcek = s;
        invalidateSelf();
    }

    public ParcaSembol sembol() {
        return mSembol;
    }

    /** Plays the symbol's own animation; [host] draws this icon. */
    public void oynat(View host) {
        mSembol.setKoyu(koyu()).oynat(host);
    }

    private boolean koyu() {
        return mKoyu != null && mKoyu;
    }

    /**
     * The tile's colour and the symbol's (main, second) for the current style. The tile is a body like every other (items
     * 414, 415): pure colour lit from inside, or a neutral one, never a colour thinned with white.
     */
    private int[] renkler() {
        boolean k = koyu();
        int c = LoxyColors.pick(mRenk, k);
        switch (stil()) {
            case ACIK:
                return new int[] {LoxyTint.deep(c, k), c, (c & 0x00FFFFFF) | 0x5C000000};
            case KOYU:
                return new int[] {k ? LoxyColors.RAISED_DARK : 0xFFF4F4F8, c, (c & 0x00FFFFFF) | 0x66000000};
            case TONLU: {
                int t = LoxyColors.pick(sTon, k);
                return new int[] {k ? LoxyColors.RAISED_DARK : 0xFFF4F4F8, t, (t & 0x00FFFFFF) | 0x66000000};
            }
            case YALIN:
                return new int[] {0, c, (c & 0x00FFFFFF) | 0x59000000};
            case RENKLI:
            default: {
                int on = LoxyColors.onColor(c);
                return new int[] {c, on, (on & 0x00FFFFFF) | 0x80000000};
            }
        }
    }

    /** No plate: the symbol fills the bounds, so the host gives it the symbol's size. */
    boolean yalin() {
        return stil() == Stil.YALIN;
    }

    @Override
    public void draw(Canvas c) {
        if (getBounds().isEmpty()) return;
        int[] r = renkler();
        float w = getBounds().width();
        float h = getBounds().height();
        float s = Math.min(w, h);
        int save = c.save();
        c.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        if (mOlcek != 1f) c.scale(mOlcek, mOlcek);
        boolean kutulu = stil() != Stil.YALIN;
        if (kutulu) {
            // 10 Dec 07:56 (note 82, "Logolar da kare olmayacak, ARAYÜZDE HİÇBİR ŞEY KARE OLMAYACAK"): a circle
            mZemin.setColor(r[0]);
            mZemin.setAlpha(mAlpha);
            ParcaKenar.daireGovde(c, 0f, 0f, s / 2f, mZemin, koyu(), s / 30f);
        }
        float g = kutulu ? s * 0.60f : s;
        mSembol.setBounds(Math.round(-g / 2f), Math.round(-g / 2f), Math.round(g / 2f), Math.round(g / 2f));
        // setters invalidate; only call them on a change, or the icon would redraw forever through the callback
        if (r[1] != mSonAna || r[2] != mSonIkinci || mAlpha != mSonAlpha) {
            mSembol.setCallback(null);
            mSembol.setTint(r[1]);
            mSembol.setIkinciRenk(r[2]);
            mSembol.setAlpha(mAlpha);
            mSembol.setCallback(this);
            mSonAna = r[1];
            mSonIkinci = r[2];
            mSonAlpha = mAlpha;
        }
        mSembol.draw(c);
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        if (alpha == mAlpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        mZemin.setColorFilter(cf);
        mSembol.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void invalidateDrawable(Drawable who) {
        invalidateSelf();
    }

    @Override
    public void scheduleDrawable(Drawable who, Runnable what, long when) {
        scheduleSelf(what, when);
    }

    @Override
    public void unscheduleDrawable(Drawable who, Runnable what) {
        unscheduleSelf(what);
    }
}
