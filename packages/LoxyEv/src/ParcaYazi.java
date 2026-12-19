/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;

/**
 * The type scale every part uses (item 165.5, "Apple'ın taktikleri"). Part of what made the first gallery read like a
 * web page was the text: browser-default tracking and weights. The reference's system text is set slightly tighter
 * at reading sizes and slightly looser at small sizes, with a small, fixed set of sizes and weights; this is that
 * scale in sp, with the tracking expressed as em for {@link Paint#setLetterSpacing}.
 *
 * <pre>
 *   stil            boyut  ağırlık  aralık
 *   BUYUK_BASLIK      34    700     +0.011  (large title)
 *   BASLIK1           28    700     +0.012
 *   BASLIK2           22    700     -0.012
 *   BASLIK3           20    600     -0.022
 *   GOVDE_KALIN       17    600     -0.025  (headline, buttons)
 *   GOVDE             17    400     -0.025  (body, list rows)
 *   CAGRI             16    400     -0.020  (callout)
 *   ALT_BASLIK        15    400     -0.015  (subheadline, alert message)
 *   DIPNOT            13    400     -0.006  (footnote, section headers)
 *   ACIKLAMA1         12    400     +0.000
 *   ACIKLAMA2         11    400     +0.006  (tab labels 10–11)
 * </pre>
 */
public final class ParcaYazi {

    private ParcaYazi() {
    }

    public enum Stil {
        BUYUK_BASLIK(34f, 700, 0.011f),
        BASLIK1(28f, 700, 0.012f),
        BASLIK2(22f, 700, -0.012f),
        BASLIK3(20f, 600, -0.022f),
        GOVDE_KALIN(17f, 600, -0.025f),
        GOVDE(17f, 400, -0.025f),
        CAGRI(16f, 400, -0.020f),
        ALT_BASLIK(15f, 400, -0.015f),
        ALT_BASLIK_KALIN(15f, 600, -0.015f),
        DIPNOT(13f, 400, -0.006f),
        DIPNOT_KALIN(13f, 600, -0.006f),
        ACIKLAMA1(12f, 400, 0f),
        ACIKLAMA2(11f, 400, 0.006f),
        SEKME(10f, 500, 0.01f);

        public final float sp;
        public final int agirlik;
        public final float aralik;

        Stil(float sp, int agirlik, float aralik) {
            this.sp = sp;
            this.agirlik = agirlik;
            this.aralik = aralik;
        }
    }

    private static final Typeface[] CACHE = new Typeface[10];

    /** The system sans-serif at [agirlik] (100..900), cached. */
    public static synchronized Typeface yuz(int agirlik) {
        int i = Math.max(1, Math.min(9, Math.round(agirlik / 100f)));
        if (CACHE[i] == null) CACHE[i] = Typeface.create(Typeface.DEFAULT, i * 100, false);
        return CACHE[i];
    }

    /** Sets [p] to style [s] at [density] (sp ≈ dp here: the parts follow the font scale through their hosts). */
    public static TextPaint uygula(TextPaint p, Stil s, float density) {
        p.setTextSize(s.sp * density);
        p.setTypeface(yuz(s.agirlik));
        p.setLetterSpacing(s.aralik);
        p.setAntiAlias(true);
        p.setSubpixelText(true);
        return p;
    }

    /** Sets a TextView to style [s] (size in sp so it follows the user's font size). */
    public static android.widget.TextView uygula(android.widget.TextView t, Stil s) {
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, s.sp);
        t.setTypeface(yuz(s.agirlik));
        t.setLetterSpacing(s.aralik);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** A new paint in style [s]. */
    public static TextPaint boya(Stil s, float density) {
        return uygula(new TextPaint(Paint.ANTI_ALIAS_FLAG), s, density);
    }

    /** Baseline that centres one line of [p] vertically on [cy]. */
    public static float ortaTaban(TextPaint p, float cy) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }
}
