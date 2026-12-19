/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySquircle;

/**
 * A system icon (user, 9 Dec: "çift renkli ikon"): a symbol in two tones, on a tile or bare. The same symbol and
 * colour pair look right in every style, so the style is ONE setting of the system (Ayarlar › Loxy UI › Simge
 * stili) and every row, tile and shortcut follows it:
 * <ul>
 * <li>{@link Stil#RENKLI}: vivid tile (soft top-to-bottom light), white symbol, its inner areas white 45%.</li>
 * <li>{@link Stil#ACIK}: pale tile of the colour, symbol in the colour, inner areas the colour at 35%.</li>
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
    private final Path mKutu = new Path();
    private final RectF mR = new RectF();
    private int mAlpha = 255;
    private float mOlcek = 1f;
    private int mKutuKey;
    private int mSonAna, mSonIkinci, mSonAlpha = -1;

    /** [sembol] a {@link ParcaSembol} id, [renk] a system colour pair ({@link LoxyColors#BLUE}...). */
    public ParcaIkonKutusu(int sembol, int[] renk) {
        mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.ORTA);
        mSembol.setCallback(this);
        mRenk = renk == null ? LoxyColors.GRAY : renk;
    }

    /** null = follow the system style. */
    public ParcaIkonKutusu setStil(Stil s) {
        if (s == mStil) return this;
        mStil = s;
        mKutuKey = 0;
        invalidateSelf();
        return this;
    }

    public Stil stil() {
        return mStil != null ? mStil : sVarsayilan;
    }

    public ParcaIkonKutusu setKoyu(Boolean k) {
        if (k == null ? mKoyu == null : k.equals(mKoyu)) return this;
        mKoyu = k;
        mKutuKey = 0;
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

    /** The tile colours (top, bottom) and the symbol colours (main, second) for the current style. */
    private int[] renkler() {
        boolean k = koyu();
        int c = LoxyColors.pick(mRenk, k);
        switch (stil()) {
            case ACIK: {
                int zemin = k ? LoxyColors.mix(0xFF1C1C1E, c, 0.26f) : LoxyColors.mix(0xFFFFFFFF, c, 0.16f);
                int ust = k ? LoxyColors.mix(zemin, 0xFFFFFFFF, 0.04f) : LoxyColors.mix(zemin, 0xFFFFFFFF, 0.35f);
                return new int[] {ust, zemin, c, (c & 0x00FFFFFF) | 0x5C000000};
            }
            case KOYU: {
                int ust = k ? 0xFF3A3A3C : 0xFFFFFFFF;
                int alt = k ? 0xFF1C1C1E : 0xFFEDEDF2;
                return new int[] {ust, alt, c, (c & 0x00FFFFFF) | 0x66000000};
            }
            case TONLU: {
                int t = LoxyColors.pick(sTon, k);
                int ust = k ? 0xFF2C2C2E : 0xFFFFFFFF;
                int alt = k ? 0xFF161618 : 0xFFEFEFF4;
                return new int[] {ust, alt, t, (t & 0x00FFFFFF) | 0x66000000};
            }
            case YALIN:
                return new int[] {0, 0, c, (c & 0x00FFFFFF) | 0x59000000};
            case RENKLI:
            default: {
                int ust = LoxyColors.mix(c, 0xFFFFFFFF, 0.16f);
                int alt = LoxyColors.mix(c, 0xFF000000, 0.06f);
                return new int[] {ust, alt, 0xFFFFFFFF, 0x73FFFFFF};
            }
        }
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
            int key = (int) s * 31 + stil().ordinal() * 7 + (koyu() ? 1 : 0);
            if (key != mKutuKey) {
                mKutuKey = key;
                mR.set(-s / 2f, -s / 2f, s / 2f, s / 2f);
                mKutu.reset();
                // 10 Dec 07:56 (note 82, "Logolar da kare olmayacak, ARAYÜZDE HİÇBİR ŞEY KARE OLMAYACAK"): a circle
                mKutu.addOval(mR, android.graphics.Path.Direction.CW);
                mZemin.setShader(new LinearGradient(0, -s / 2f, 0, s / 2f, r[0], r[1], Shader.TileMode.CLAMP));
            }
            mZemin.setAlpha(mAlpha);
            c.drawPath(mKutu, mZemin);
        }
        float g = kutulu ? s * 0.60f : s;
        mSembol.setBounds(Math.round(-g / 2f), Math.round(-g / 2f), Math.round(g / 2f), Math.round(g / 2f));
        // setters invalidate; only call them on a change, or the icon would redraw forever through the callback
        if (r[2] != mSonAna || r[3] != mSonIkinci || mAlpha != mSonAlpha) {
            mSembol.setCallback(null);
            mSembol.setTint(r[2]);
            mSembol.setIkinciRenk(r[3]);
            mSembol.setAlpha(mAlpha);
            mSembol.setCallback(this);
            mSonAna = r[2];
            mSonIkinci = r[3];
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
