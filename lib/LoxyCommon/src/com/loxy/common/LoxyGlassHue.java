/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;

/**
 * Item 404.2: the colour of a glass card. It stays the same glass, with the same bending, the same blur of its kind and the
 * same line; only the light that comes through it has a colour: more of what lies behind it, or the app's, the accent or one
 * the user picked. Every number stands in the glass file ({@link LoxyCam}, [renk]).
 *
 * <p>Twice in the system: written here, copied into com.android.internal.loxy by Loxy-HQ/tools/cizim/cam_sekil_uret.py.
 */
public final class LoxyGlassHue {
    public static final String FROM_BEHIND = "arka";
    public static final String FROM_APP = "uygulama";
    public static final String FROM_ACCENT = "vurgu";
    public static final String FROM_OWN = "secilen";
    public static final String NONE = "yok";

    /** What {@link #of} answers for a glass without a colour, and for one that takes it from behind. */
    public static final int NEUTRAL = 0;
    public static final int BEHIND = 1;

    private final LoxyCam mCam;
    public final String source;
    /** 0..1. */
    public final float power;

    LoxyGlassHue(LoxyCam cam) {
        mCam = cam;
        source = cam.word("renk.kaynak");
        power = Math.max(0f, Math.min(1f, cam.share("renk.guc")));
    }

    /** Whether the things at {@code place} take a colour. */
    public boolean at(String place) {
        return place != null && power > 0f && !NONE.equals(source) && mCam.on("parca." + place + ".renkli");
    }

    /**
     * The colour of the glass at {@code place}: {@link #NEUTRAL}, {@link #BEHIND} or a colour. {@code app}: the colour of
     * what the card shows, 0 = it has none (then it takes what lies behind it).
     */
    public int of(String place, int app, int accent) {
        if (!at(place)) return NEUTRAL;
        final int c = FROM_APP.equals(source) ? app : FROM_ACCENT.equals(source) ? accent
                : FROM_OWN.equals(source) ? mCam.color("renk.secilen") : 0;
        return hasHue(c) ? c | 0xFF000000 : BEHIND;
    }

    /** Whether a colour is more than a grey. */
    public static boolean hasHue(int c) {
        final int most = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
        final int least = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
        return Color.alpha(c) > 0 && most - least >= LoxyCam.now().num("renk.gri_siniri");
    }

    /** How strongly the colours behind come through; {@code base}: as they do in a glass without a colour. */
    float saturation(int hue, float base) {
        if (hue == NEUTRAL) return base;
        return base + power * mCam.share(hue == BEHIND ? "renk.arkadan_canlilik" : "renk.renkten_canlilik");
    }

    /** How much of what is seen is the colour inside; {@code neutral}: the share of the tone of a glass without one. */
    float share(int hue, float neutral) {
        if (hue == NEUTRAL) return neutral;
        if (hue == BEHIND) return neutral * (1f - power * mCam.share("renk.arkadan_ton"));
        final float least = mCam.share("renk.renk_en_az");
        return Math.max(neutral, least + power * (mCam.share("renk.renk_en_cok") - least));
    }

    /** The colour inside as the theme shows it: the same hue, dark enough or light enough for the words on it. */
    int inside(int hue, boolean dark) {
        if (hue == NEUTRAL || hue == BEHIND) return dark ? 0xFF000000 : 0xFFFFFFFF;
        float r = Color.red(hue) / 255f;
        float g = Color.green(hue) / 255f;
        float b = Color.blue(hue) / 255f;
        final float luma = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        final float want = mCam.share(dark ? "renk.koyu_isik" : "renk.acik_isik");
        if (luma > want) {
            final float k = want / luma;
            r *= k;
            g *= k;
            b *= k;
        } else {
            final float k = (want - luma) / Math.max(0.001f, 1f - luma);
            r += (1f - r) * k;
            g += (1f - g) * k;
            b += (1f - b) * k;
        }
        return Color.rgb(Math.round(r * 255f), Math.round(g * 255f), Math.round(b * 255f));
    }
}
