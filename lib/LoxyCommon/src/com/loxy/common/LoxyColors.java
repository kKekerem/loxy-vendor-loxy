/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Color;

/**
 * The neutral ramp, the toned system colours and contrast helpers of the Loxy interface (items 159.0 / 163).
 *
 * <p>Rules (from the design review of 3 Dec):
 * <ul>
 *   <li>Backgrounds, surfaces, separators and text come from one neutral ramp. Night is true black (AMOLED); the day
 *       ramp is a cool light grey. The content carries the colour, the chrome stays quiet.</li>
 *   <li>Three text roles only: primary, secondary, tertiary.</li>
 *   <li>One accent, used rarely (primary action, selection, the one value that matters).</li>
 *   <li>Anything drawn on the accent picks white or near-black by real contrast ({@link #onColor}), so a pale
 *       wallpaper-derived accent never gets white text on it.</li>
 *   <li>Semantic colours (red, green, orange...) only carry meaning and are toned to sit inside the palette.</li>
 * </ul>
 */
public final class LoxyColors {

    private LoxyColors() { }

    /** One step of the neutral ramp for one appearance. */
    public static final class Ramp {
        public final boolean dark;
        /** Screen background of a plain screen. */
        public final int background;
        /** Background behind inset grouped sections. */
        public final int groupedBackground;
        /** A cell / card on the grouped background. */
        public final int cell;
        /** A raised element on a cell (wells, inactive controls). */
        public final int raised;
        /** Pressed tint over a cell. */
        public final int pressed;
        public final int separator;
        public final int labelPrimary;
        public final int labelSecondary;
        public final int labelTertiary;
        public final int fill;

        Ramp(boolean dark) {
            this.dark = dark;
            if (dark) {
                background = 0xFF000000;
                groupedBackground = 0xFF000000;
                cell = 0xFF1C1C1E;
                raised = 0xFF2C2C2E;
                pressed = 0x1FFFFFFF;
                separator = 0x2EFFFFFF;
                labelPrimary = 0xFFFFFFFF;
                labelSecondary = 0x99EBEBF5;
                labelTertiary = 0x4DEBEBF5;
                fill = 0x3D767680;
            } else {
                background = 0xFFFFFFFF;
                groupedBackground = 0xFFF2F2F7;
                cell = 0xFFFFFFFF;
                raised = 0xFFE9E9EE;
                pressed = 0x14000000;
                separator = 0x2E3C3C43;
                labelPrimary = 0xFF000000;
                labelSecondary = 0x993C3C43;
                labelTertiary = 0x4D3C3C43;
                fill = 0x33787880;
            }
        }
    }

    private static final Ramp DARK = new Ramp(true);
    private static final Ramp LIGHT = new Ramp(false);

    public static Ramp ramp(boolean dark) {
        return dark ? DARK : LIGHT;
    }

    public static Ramp ramp(Context c) {
        return ramp(LoxyGlass.isDark(c));
    }

    // ------------------------------------------------------------------ toned system colours [light, dark]
    // iOS 26 system colours, {light, dark}, from the HIG colour page (GORSELLER/ios_referans/hig/_json/color.json,
    // 8 Dec: "renk canlılığı önemli, Apple'ın renk tonu ayarlarını bul"). The iOS 17/18 values these replace were
    // duller (blue #007AFF → #0088FF, orange #FF9500 → #FF8D28, purple #AF52DE → #CB30E0 ...).
    public static final int[] RED = {0xFFFF383C, 0xFFFF4245};
    public static final int[] ORANGE = {0xFFFF8D28, 0xFFFF9230};
    public static final int[] YELLOW = {0xFFFFCC00, 0xFFFFD600};
    public static final int[] GREEN = {0xFF34C759, 0xFF30D158};
    public static final int[] MINT = {0xFF00C8B3, 0xFF00DAC3};
    public static final int[] TEAL = {0xFF00C3D0, 0xFF00D2E0};
    public static final int[] CYAN = {0xFF00C0E8, 0xFF3CD3FE};
    public static final int[] BLUE = {0xFF0088FF, 0xFF0091FF};
    public static final int[] INDIGO = {0xFF6155F5, 0xFF6D7CFF};
    public static final int[] PURPLE = {0xFFCB30E0, 0xFFDB34F2};
    public static final int[] PINK = {0xFFFF2D55, 0xFFFF375F};
    public static final int[] BROWN = {0xFFAC7F5E, 0xFFB78A66};
    /** Increased-contrast variants (accessibility), {light, dark}, same source. */
    public static final int[] RED_HC = {0xFFE9152D, 0xFFFF6165};
    public static final int[] ORANGE_HC = {0xFFC55300, 0xFFFFA056};
    public static final int[] YELLOW_HC = {0xFFA16A00, 0xFFFEDF43};
    public static final int[] GREEN_HC = {0xFF008932, 0xFF4AD968};
    public static final int[] MINT_HC = {0xFF008575, 0xFF54DFCB};
    public static final int[] TEAL_HC = {0xFF008198, 0xFF3BDDEC};
    public static final int[] CYAN_HC = {0xFF007EAE, 0xFF6DD9FF};
    public static final int[] BLUE_HC = {0xFF1E6EF4, 0xFF5CB8FF};
    public static final int[] INDIGO_HC = {0xFF564ADE, 0xFFA7AAFF};
    public static final int[] PURPLE_HC = {0xFFB02FC2, 0xFFEA8DFF};
    public static final int[] PINK_HC = {0xFFE7124D, 0xFFFF8AC4};
    public static final int[] BROWN_HC = {0xFF956D51, 0xFFDBA679};
    public static final int[] GRAY = {0xFF8E8E93, 0xFF8E8E93};

    /** Picks the light or dark version of a toned system colour. */
    public static int pick(int[] pair, boolean dark) {
        return pair[dark ? 1 : 0];
    }

    // ------------------------------------------------------------------ contrast

    /** WCAG relative luminance of an opaque colour (0 black .. 1 white). */
    public static double luminance(int color) {
        return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color))
                + 0.0722 * channel(Color.blue(color));
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio of two opaque colours (1 .. 21). */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** Label colour for text or glyphs drawn on [background]: white unless near-black reads clearly better. */
    public static int onColor(int background) {
        int opaque = background | 0xFF000000;
        return contrast(opaque, Color.WHITE) >= 3.0 ? Color.WHITE : 0xFF101012;
    }

    /**
     * The accent made legible as ink on a surface: when the accent is too light for text on a light surface (or too
     * dark on a dark one) it is shifted in lightness until it reaches 4.5:1.
     */
    public static int inkOn(int accent, int surface) {
        int a = accent | 0xFF000000;
        int s = surface | 0xFF000000;
        if (contrast(a, s) >= 4.5) return a;
        boolean darken = luminance(s) > 0.5;
        float[] hsl = new float[3];
        androidx_rgbToHsl(a, hsl);
        for (int i = 0; i < 20 && contrast(a, s) < 4.5; i++) {
            hsl[2] = Math.max(0f, Math.min(1f, hsl[2] + (darken ? -0.04f : 0.04f)));
            a = hslToRgb(hsl);
        }
        return a;
    }

    /** Blends two colours (t = 0 gives a, 1 gives b), alpha included. */
    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.argb(Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** Same hue and saturation, lightness set to [l] (0..1). Used for tinted tone ramps. */
    public static int withLightness(int color, float l) {
        float[] hsl = new float[3];
        androidx_rgbToHsl(color | 0xFF000000, hsl);
        hsl[2] = Math.max(0f, Math.min(1f, l));
        return (hslToRgb(hsl) & 0x00FFFFFF) | (color & 0xFF000000);
    }

    /** Same hue, saturation scaled by [k]. */
    public static int withSaturation(int color, float k) {
        float[] hsl = new float[3];
        androidx_rgbToHsl(color | 0xFF000000, hsl);
        hsl[1] = Math.max(0f, Math.min(1f, hsl[1] * k));
        return (hslToRgb(hsl) & 0x00FFFFFF) | (color & 0xFF000000);
    }

    /** Hue (0..360) of a colour. */
    public static float hue(int color) {
        float[] hsl = new float[3];
        androidx_rgbToHsl(color | 0xFF000000, hsl);
        return hsl[0];
    }

    /** Colour from hue (0..360), saturation and lightness (0..1). */
    public static int hsl(float h, float s, float l) {
        return hslToRgb(new float[] {((h % 360f) + 360f) % 360f, s, l});
    }

    static void androidx_rgbToHsl(int color, float[] out) {
        float r = Color.red(color) / 255f;
        float g = Color.green(color) / 255f;
        float b = Color.blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h;
        float s;
        float l = (max + min) / 2f;
        if (max == min) {
            h = s = 0f;
        } else {
            if (max == r) h = ((g - b) / d) % 6f;
            else if (max == g) h = ((b - r) / d) + 2f;
            else h = ((r - g) / d) + 4f;
            s = d / (1f - Math.abs(2f * l - 1f));
        }
        h = (h * 60f) % 360f;
        if (h < 0) h += 360f;
        out[0] = h;
        out[1] = Math.max(0f, Math.min(1f, s));
        out[2] = Math.max(0f, Math.min(1f, l));
    }

    static int hslToRgb(float[] hsl) {
        float h = hsl[0];
        float s = hsl[1];
        float l = hsl[2];
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float m = l - 0.5f * c;
        float x = c * (1f - Math.abs((h / 60f % 2f) - 1f));
        int hi = (int) h / 60;
        float r;
        float g;
        float b;
        switch (hi) {
            case 0: r = c; g = x; b = 0; break;
            case 1: r = x; g = c; b = 0; break;
            case 2: r = 0; g = c; b = x; break;
            case 3: r = 0; g = x; b = c; break;
            case 4: r = x; g = 0; b = c; break;
            default: r = c; g = 0; b = x; break;
        }
        return Color.rgb(Math.round(255 * Math.max(0f, Math.min(1f, r + m))),
                Math.round(255 * Math.max(0f, Math.min(1f, g + m))),
                Math.round(255 * Math.max(0f, Math.min(1f, b + m))));
    }
}
