/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.provider.Settings;

import com.loxy.common.LoxyMotion;

/**
 * The springs decided in Loxy Stüdyo, saved (item 165.2). Every moving part of Loxy uses one of these; there are no
 * durations anywhere (constitution, Madde 24). Arrays are {stiffness, dampingRatio} for
 * {@link com.loxy.common.LoxySpringValue} (unit mass).
 *
 * <p>The user's rule (4 Dec 07:38, tab bar v2): "Sadece bura için değil tüm parçalarda yay efekti kullan, biraz daha
 * fazla genişlesin sonra geri sönsün" — every part swells a little past its size and settles back. So the
 * selection, press and toggle springs here are under-damped (0.56–0.66), and the swell amounts in {@link Sisme} are
 * the ones the user saw and kept.
 *
 * <p>Apple's presets are kept next to them for parts that follow the reference 1:1 (k = (2π / response)²,
 * ζ = 1 − bounce): {@link #APPLE_SMOOTH}, {@link #APPLE_SNAPPY}, {@link #APPLE_BOUNCY}, {@link #APPLE_INTERACTIVE}.
 */
public final class ParcaYay {

    private ParcaYay() {
    }

    // ---- decided in Stüdyo (4 Dec)

    /** A selection piece travelling between items (segment pill, tab pill): 380 / 0.66. */
    public static final float[] SECIM = {380f, 0.66f};
    /** The glass swelling while a selection travels or a part is held: 700 / 0.62. */
    public static final float[] SISME = {700f, 0.62f};
    /** Button press and release: 700 / 0.56 (the button grows 8.5 % and settles back). */
    public static final float[] BASMA = {700f, 0.56f};
    /** Switch knob travel: 800 / 0.78. */
    public static final float[] ANAHTAR = {800f, 0.78f};
    /** A knob turning into glass while held (switch, slider): 700 / 0.74. */
    public static final float[] TOPUZ_CAM = {700f, 0.74f};
    /** Slider value following the finger: 900 / 0.85. */
    public static final float[] KAYDIRICI = {900f, 0.85f};
    /** Control Center toggle (fill and swell): 420 / 0.58. */
    public static final float[] DENETIM = {420f, 0.58f};
    /** A check mark rising with its tick: 520 / 0.62. */
    public static final float[] ONAY = {520f, 0.62f};
    /** Menu growing out of its button and back: 380 / 0.78. */
    public static final float[] MENU = LoxyMotion.MENU;
    /** Sheets settling into a detent: response 0.42 s, 0.82. */
    public static final float[] SAYFA = LoxyMotion.SHEET;
    /** Alert appearing (scale 1.12 → 1 with a fade): 600 / 0.80. */
    public static final float[] UYARI = {600f, 0.80f};
    /** List row highlight under the finger and back: 900 / 0.9. */
    public static final float[] SATIR = {900f, 0.9f};
    /** A wrong code / password: a quick side-to-side shake that dies out (kicked, then back to 0). */
    public static final float[] SARSINTI = {1500f, 0.22f};

    // ---- the reference presets (0.5 s family, item 161.A)

    public static final float[] APPLE_SMOOTH = LoxyMotion.spring(0.5f, 1.0f);
    public static final float[] APPLE_SNAPPY = LoxyMotion.spring(0.5f, 0.85f);
    public static final float[] APPLE_BOUNCY = LoxyMotion.spring(0.5f, 0.7f);
    public static final float[] APPLE_INTERACTIVE = LoxyMotion.spring(0.15f, 0.86f);

    /** Swell amounts the user kept (dp unless noted). */
    public static final class Sisme {
        private Sisme() {
        }

        /** A travelling selection pill grows this much horizontally and vertically. */
        public static final float SECIM_YATAY_DP = 13f;
        public static final float SECIM_DIKEY_DP = 7f;
        /** The tab pill grows a little more (it is larger). */
        public static final float SEKME_YATAY_DP = 14f;
        public static final float SEKME_DIKEY_DP = 7f;
        /** How much a moving pill stretches with its speed, and the cap (fraction of a slot). */
        public static final float GERILME_KATSAYI = 0.12f;
        public static final float GERILME_EN_FAZLA = 0.7f;
        /** A pressed button grows by this fraction. */
        public static final float DUGME = 0.085f;
        /** A Control Center toggle grows by this fraction at the middle of its change. */
        public static final float DENETIM = 0.10f;
        /** A switch knob stretches this much (dp) and lifts this much (dp) while held. */
        public static final float TOPUZ_GERILME_DP = 8f;
        public static final float TOPUZ_KALKMA_DP = 4f;
    }

    // ---- reduce motion

    /**
     * Whether the user asked for less motion (Apple: with "Reduce Motion" the system cross-fades instead of sliding
     * and growing). Android has no separate switch; animator scale 0 ("Animasyonları kaldır") is the signal.
     */
    public static boolean hareketAzalt(Context c) {
        if (c == null) return false;
        try {
            float s = Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return s == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * [yay] for this context: unchanged normally; with reduced motion the overshoot goes (critically damped) so
     * nothing swells or bounces, but it is still a spring (the constitution forbids duration animators).
     */
    public static float[] uygun(Context c, float[] yay) {
        if (!hareketAzalt(c)) return yay;
        return new float[] {yay[0] * 1.6f, 1f};
    }

    /** Swell multiplier for this context: 1 normally, 0 with reduced motion. */
    public static float sismeCarpani(Context c) {
        return hareketAzalt(c) ? 0f : 1f;
    }

    /**
     * Swell that peaks in the middle of a change and is zero at both ends: [t] is the progress 0..1 of the change,
     * [en] the largest swell. Used where the swell rides on one spring instead of a second "glass" spring.
     */
    public static float ortaSisme(float t, float en) {
        float u = Math.max(0f, Math.min(1f, t));
        return en * (float) Math.sin(Math.PI * u);
    }

    /** Stretch of a moving selection from its velocity (slots per second), capped. */
    public static float gerilme(float hiz) {
        return Math.min(Sisme.GERILME_EN_FAZLA, Math.abs(hiz) * Sisme.GERILME_KATSAYI);
    }
}
