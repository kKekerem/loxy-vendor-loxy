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

    /**
     * The dark card of a list, one value for the whole system (user, 24 Dec, 19:00: "çok açık şu ayarlardaki liste
     * kartının, koyu yap onu, baya koyu yap"; it was 18181B): only just off the black page. SystemUI's ThemeOverlayController writes the same into the system palette.
     */
    public static final int CELL_DARK = 0xFF0D0D0F;
    /** What is laid over the wallpaper where no glass was chosen (the app list, the editor's sheet). */
    public static final int VEIL_DARK = 0xFF08080A;
    /** What stands on a dark card without glass (menus, bubbles, wells). */
    public static final int RAISED_DARK = 0xFF242427;

    /** One step of the neutral ramp for one appearance. */
    public static final class Ramp {
        public final boolean dark;
        /** Screen background of a plain screen. */
        public final int background;
        /** Background behind inset grouped sections. */
        public final int groupedBackground;
        /** A cell / card on the grouped background. */
        public final int cell;
        /**
         * A live tile of a board: the page's own colour, only its lit edge line shows it (user, 24 Dec: "ayarlardaki
         * kartların arkaplanı ayarların arkaplanı olsun, aynı renk; ama liste kartları yine düz renk").
         */
        public final int tile;
        /** A raised element on a cell (wells, inactive controls). */
        public final int raised;
        /** Pressed tint over a cell. */
        public final int pressed;
        public final int separator;
        public final int labelPrimary;
        public final int labelSecondary;
        public final int labelTertiary;
        /** The second ink on glass: what lies behind takes some of the contrast away, so it is a step stronger. */
        public final int labelOnGlass;
        public final int fill;

        Ramp(boolean dark, boolean extra) {
            this.dark = dark;
            if (dark) {
                background = 0xFF000000;
                groupedBackground = 0xFF000000;
                cell = CELL_DARK;
                tile = groupedBackground;
                raised = extra ? 0xFF1C1C1E : RAISED_DARK;
                pressed = 0x1FFFFFFF;
                separator = 0x2EFFFFFF;
                labelPrimary = 0xFFFFFFFF;
                labelSecondary = 0x99EBEBF5;
                labelTertiary = 0x4DEBEBF5;
                labelOnGlass = 0xB8EBEBF5;
                fill = 0x3D767680;
            } else {
                background = 0xFFFFFFFF;
                groupedBackground = 0xFFF2F2F7;
                cell = 0xFFFFFFFF;
                tile = groupedBackground;
                raised = 0xFFE9E9EE;
                pressed = 0x14000000;
                separator = 0x2E3C3C43;
                labelPrimary = 0xFF000000;
                labelSecondary = 0x993C3C43;
                labelTertiary = 0x4D3C3C43;
                labelOnGlass = 0xCC3C3C43;
                fill = 0x33787880;
            }
        }

        private Ramp(Maker m) {
            dark = m.dark;
            background = m.plain;
            groupedBackground = tile = m.page;
            cell = m.cell;
            raised = m.raised;
            pressed = m.pressed;
            separator = m.line;
            labelPrimary = m.words;
            labelSecondary = m.notes;
            labelTertiary = m.faint;
            labelOnGlass = m.onGlass;
            fill = m.track;
        }

        /** Item 424: the ramp of a theme, made from the phone's own ({@link LoxyColorTheme}). */
        static final class Maker {
            final boolean dark;
            int plain;
            int page;
            int cell;
            int raised;
            int pressed;
            int line;
            int words;
            int notes;
            int faint;
            int onGlass;
            int track;

            Maker(Ramp r) {
                dark = r.dark;
                plain = r.background;
                page = r.groupedBackground;
                cell = r.cell;
                raised = r.raised;
                pressed = r.pressed;
                line = r.separator;
                words = r.labelPrimary;
                notes = r.labelSecondary;
                faint = r.labelTertiary;
                onGlass = r.labelOnGlass;
                track = r.fill;
            }

            Ramp make() {
                return new Ramp(this);
            }
        }
    }

    private static final Ramp DARK = new Ramp(true, false);
    private static final Ramp EXTRA_DARK = new Ramp(true, true);
    private static final Ramp LIGHT = new Ramp(false, false);
    private static volatile boolean sExtraDark;

    /**
     * "Ekstra koyu" is on: what stands out from a card (fields, wells) is darker. The cards of a list keep the tone the
     * user picked ({@link #CELL_DARK}) in both dark themes.
     */
    public static void extraDark(boolean on) {
        sExtraDark = on;
    }

    public static boolean extraDark() {
        return sExtraDark;
    }

    /** The neutral colours of this app: the user's theme ({@link LoxyColorTheme}) or the phone's own. */
    public static Ramp ramp(boolean dark) {
        final Ramp own = plain(dark);
        final Ramp themed = LoxyColorTheme.ramp(dark, own);
        return themed != null ? themed : own;
    }

    /** The phone's own, whatever the theme. */
    public static Ramp plain(boolean dark) {
        return dark ? (sExtraDark ? EXTRA_DARK : DARK) : LIGHT;
    }

    public static Ramp ramp(Context c) {
        return ramp(LoxyGlass.isDark(c));
    }

    /** The user's theme in this app, null = the phone's own colours hold (item 424). */
    public static Ramp themed(boolean dark) {
        final Ramp own = plain(dark);
        final Ramp r = LoxyColorTheme.ramp(dark, own);
        return r == own ? null : r;
    }

    /** What stands over a page without glass: a menu, a bubble, an alert. */
    public static int floating(boolean dark) {
        final Ramp r = themed(dark);
        if (r == null) return dark ? RAISED_DARK : Color.WHITE;
        return dark ? r.raised : r.cell;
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
        return LoxyColorTheme.pick(pair, pair[dark ? 1 : 0]);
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

    /** The near-black of a symbol on a white or a bright ground, in both themes. */
    public static final int INK = 0xFF1C1C1E;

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

    /**
     * A system colour for small words, at its full purity: only its lightness moves, and only where it would not read
     * (414: it used to be mixed with white, which made every value on a dark page pastel).
     */
    public static int words(int[] pair, boolean dark) {
        return LoxyTint.ink(pick(pair, dark), dark);
    }

    /** The empty part of a level that fills with [color]: a clear well. The colour is only where the level is (414). */
    public static int track(int color, boolean dark) {
        return dark ? 0xFF1B1B1F : 0xFFE2E2E8;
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
