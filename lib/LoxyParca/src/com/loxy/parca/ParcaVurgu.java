/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.ContextWrapper;

import com.loxy.common.LoxyColorTheme;
import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyKeys;

import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;

/**
 * What the user chose once for every control (item 370): the accent, the look and the colour of the switches and the look
 * of the sliders. A part asks here for whatever its page did not set, so a choice in Loxy UI reaches every page that is
 * made of the parts, as it reaches Android's own controls through the framework.
 */
public final class ParcaVurgu {
    private ParcaVurgu() {
    }

    /**
     * A context whose parts follow choices that are not made yet: a picture of what is being chosen. Null from
     * [ayarlar] = nothing chosen.
     */
    public static final class Secim extends ContextWrapper {
        private final IntSupplier mRenk;
        private final UnaryOperator<String> mAyarlar;

        public Secim(Context c, IntSupplier renk, UnaryOperator<String> ayarlar) {
            super(c);
            mRenk = renk;
            mAyarlar = ayarlar;
        }
    }

    private static Secim secim(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Secim) return (Secim) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** The accent: filled buttons, chosen things, links, the active half of a track. */
    public static int renk(Context c) {
        Secim s = secim(c);
        // 424: in a theme the accent is the theme's, in a picture as on the page itself
        return s != null ? LoxyColorTheme.accent(s.mRenk.getAsInt()) : LoxyDesign.accent(c);
    }

    /** The accent for a part that keeps its colour as a {light, dark} pair. */
    public static int[] cift(Context c) {
        int v = renk(c);
        return new int[] {v, v};
    }

    /** The switch's look; Android's own ("aosp") is no part, the part stays Loxy's plain one. */
    static ParcaAnahtar.Bicim anahtar(Context c) {
        switch (deger(c, LoxyKeys.SWITCH_STYLE)) {
            case "etiketli":
                return ParcaAnahtar.Bicim.ETIKETLI;
            case "cerceveli":
                return ParcaAnahtar.Bicim.CERCEVELI;
            default:
                return ParcaAnahtar.Bicim.STANDART;
        }
    }

    /** The colour of a switch that is on: green, or the accent when the user wants it so. */
    static int anahtarRengi(Context c, boolean koyu) {
        return LoxyColorTheme.switched(
                "vurgu".equals(deger(c, LoxyKeys.SWITCH_COLOR)) ? renk(c) : LoxyColors.pick(LoxyColors.GREEN, koyu));
    }

    /** The slider's look. */
    static ParcaKaydirici.Bicim kaydirici(Context c) {
        switch (deger(c, LoxyKeys.SLIDER_STYLE)) {
            case LoxyDesign.SLIDER_STYLE_THICK:
                return ParcaKaydirici.Bicim.KALIN;
            case LoxyDesign.SLIDER_STYLE_THIN:
                return ParcaKaydirici.Bicim.INCE;
            default:
                return ParcaKaydirici.Bicim.STANDART;
        }
    }

    private static String deger(Context c, String anahtar) {
        Secim s = secim(c);
        if (s != null) {
            String v = s.mAyarlar.apply(anahtar);
            return v == null ? "" : v;
        }
        try {
            String v = LoxyKeys.getString(c.getContentResolver(), anahtar, "");
            return v == null ? "" : v;
        } catch (RuntimeException e) {
            // an app that may not read Loxy's settings has the defaults
            return "";
        }
    }
}
