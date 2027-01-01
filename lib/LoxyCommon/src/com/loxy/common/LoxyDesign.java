/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.util.TypedValue;

/**
 * Loxy Tasarım Dili (LTD) tokens. The source of truth is
 * D:/Loxy-HQ/LOXY_TASARIM_DILI.md; every Loxy surface (Settings, SystemUI,
 * Launcher, keyboard, Loxy apps) reads its colours, type, shapes, spacing and
 * component sizes from here so the whole OS speaks one language.
 *
 * <p>20 Oct 2026 decision: components are AOSP / Material 3 (MaterialSwitch, Slider,
 * SettingsLib widgets); only the THEME comes from One UI 7/8. The neutral palette below
 * follows One UI's published values (developer.samsung.com One UI colour system and the
 * sesl / One UI design library: light page #F6F6F6, dark page #010101, dark item #171717,
 * sub text #8C8C8C / #999999, list divider #E6E6E6, rounded corner 26 dp, list item
 * 58.5 dp, extended title 38 sp). The accent reaches Material components through the
 * Material 3 colour roles (system dynamic colours seeded by loxy_accent_color).
 *
 * <p>Dimensions are in dp / sp; use {@link #dp(Context, float)} to convert.
 * Colour tables are indexed by {@link #theme(Context)}: [light, dark, extra dark].
 */
public final class LoxyDesign {
    private LoxyDesign() {}

    // ------------------------------------------------------------------ theme
    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_EXTRA_DARK = 2;

    /** Light / dark from the UI mode, extra dark from LoxyServices' flag. */
    public static int theme(Context context) {
        int night = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        if (night != Configuration.UI_MODE_NIGHT_YES) return THEME_LIGHT;
        try {
            return LoxyKeys.getBool(context.getContentResolver(), LoxyKeys.EXTRA_DARK_ACTIVE, false)
                    ? THEME_EXTRA_DARK : THEME_DARK;
        } catch (RuntimeException e) {
            return THEME_DARK;
        }
    }

    // ----------------------------------------------------------------- colour
    /**
     * Neutral surfaces [light, dark, extra dark], the Stüdyo's (item 348.5, the settings board the user chose
     * on 23 Dec): the same page and card as {@link LoxyColors#ramp}, so a Stüdyo part and an ordinary card
     * beside it are one material. Black pages with a lifted card, light grey pages with a white one;
     * "Ekstra koyu" keeps the cards black, only their edge line shows. SystemUI's ThemeOverlayController writes the
     * same values into the system palette (surface / surface_container), so AOSP and Material components match these
     * tables.
     */
    public static final int[] BG = {0xFFF2F2F7, 0xFF000000, 0xFF000000};
    public static final int[] CARD = {0xFFFFFFFF, LoxyColors.CELL_DARK, LoxyColors.CELL_DARK};
    /** Pressed card / key; extra dark: white at 20 % over black (the keyboard's AMOLED keys). */
    public static final int[] CARD_PRESSED = {0xFFEBEBEB, 0xFF2A2A2D, 0x33FFFFFF};
    /** Card outline (no row dividers anywhere, user decision 27 Oct). */
    public static final int[] SEPARATOR = {0x14000000, 0x1FFFFFFF, 0x29FFFFFF};
    public static final int[] TEXT_PRIMARY = {0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF};
    /** Secondary text as alpha over the primary text colour. */
    public static final float[] TEXT_SECONDARY_ALPHA = {0.45f, 0.60f, 0.70f};
    public static final float[] TEXT_TERTIARY_ALPHA = {0.32f, 0.40f, 0.45f};
    /** Switch track when off (filled "Hap" switch variant); white at low alpha on black. */
    public static final int[] SWITCH_OFF = {0xFF999999, 0xFF666666, 0x52FFFFFF};
    /** Slider inactive track. */
    public static final int[] SLIDER_INACTIVE = {0xFFE3E3E3, 0xFF3A3A3A, 0x4DFFFFFF};
    /** No accent tint on neutral surfaces (kept for callers built against the old tables). */
    public static final float[] SURFACE_TINT = {0f, 0f, 0f};

    /**
     * Default accent of the Loxy theme: the palette's blue (item 414: a colour beside glass is pure light, never
     * soft). Loxy UI writes it as the Material 3 seed (theme_customization_overlay_packages system_palette) so
     * Material components get it through their colour roles; "Otomatik" switches back to the wallpaper.
     */
    public static final int ACCENT_DEFAULT = LoxyColors.BLUE[1];
    /** Fallback accent when there is neither a user colour nor Monet. */
    public static final int ACCENT_FALLBACK = ACCENT_DEFAULT;

    /** Item 424: the neutral colours of the user's theme in this app, null = the tables above hold. */
    private static LoxyColors.Ramp themed(int t) {
        return LoxyColors.themed(t != THEME_LIGHT);
    }

    public static int bg(Context c) {
        return bg(theme(c));
    }

    public static int bg(Context c, int t) {
        return bg(t);
    }

    /** Page background of theme {@code t}: pure white or pure black, or the one the user gave it. */
    public static int bg(int t) {
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.groupedBackground : BG[t];
    }

    public static int card(Context c) {
        return card(theme(c));
    }

    public static int card(Context c, int t) {
        return card(t);
    }

    /** Grouped card / menu / option background of theme {@code t}. */
    public static int card(int t) {
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.cell : CARD[t];
    }

    public static int cardPressed(Context c) {
        int t = theme(c);
        // Extra dark has no greys: the pressed card takes a touch of the accent.
        if (t == THEME_EXTRA_DARK && themed(t) == null) return tint(0xFF000000, accent(c), 0.18f);
        return cardPressed(t);
    }

    public static int cardPressed(int t) {
        final LoxyColors.Ramp r = themed(t);
        return r != null ? LoxyColors.mix(r.cell, r.pressed | 0xFF000000, (r.pressed >>> 24) / 255f) : CARD_PRESSED[t];
    }

    /** Card outline colour (rows have no dividers). */
    public static int separator(Context c) {
        final int t = theme(c);
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.separator : SEPARATOR[t];
    }

    public static int textPrimary(Context c) {
        return textPrimary(theme(c));
    }

    public static int textPrimary(Context c, int t) {
        return textPrimary(t);
    }

    public static int textPrimary(int t) {
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.labelPrimary : TEXT_PRIMARY[t];
    }

    public static int textSecondary(Context c) {
        return textSecondary(c, theme(c));
    }

    /** Secondary text: the primary text colour (black or white) at lower alpha. */
    public static int textSecondary(Context c, int t) {
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.labelSecondary : withAlpha(TEXT_PRIMARY[t], TEXT_SECONDARY_ALPHA[t]);
    }

    public static int textTertiary(Context c) {
        int t = theme(c);
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.labelTertiary : withAlpha(TEXT_PRIMARY[t], TEXT_TERTIARY_ALPHA[t]);
    }

    /** Line icons use the secondary text colour; active icons use {@link #accent}. */
    public static int icon(Context c) {
        return textSecondary(c);
    }

    public static int switchOff(Context c) {
        final int t = theme(c);
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.fill : SWITCH_OFF[t];
    }

    /**
     * The accent: the user's loxy_accent_color; "auto" takes the wallpaper (Monet) accent;
     * nothing stored yet is the default blue ({@link #ACCENT_DEFAULT}).
     */
    /**
     * App-level accent override (0 = none). Prototype hosts such as Loxy Galeri set it so every component is judged
     * with the same accent the reference uses, independent of the phone's wallpaper accent.
     */
    public static volatile int sAccentOverride = 0;

    public static int accent(Context c) {
        LoxyColorTheme.watch(c, null);
        return LoxyColorTheme.accent(chosenAccent(c));
    }

    /** The accent of Loxy UI itself, whatever the theme (item 424) makes of it. */
    public static int chosenAccent(Context c) {
        if (sAccentOverride != 0) return sAccentOverride;
        LoxyEdge.watch(c); // whatever asks for the accent draws bodies: they follow the glass page from here on
        try {
            String v = LoxyKeys.getString(c.getContentResolver(), LoxyKeys.ACCENT_COLOR, "");
            int user = parseAccent(v);
            if (user != 0) return current(user);
            if (v == null || !"auto".equalsIgnoreCase(v.trim())) return ACCENT_DEFAULT;
        } catch (RuntimeException ignored) {
            return ACCENT_DEFAULT;
        }
        try {
            // the wallpaper gives the hue; its own tone (200 on dark) is a pastel, so the palette's purity goes with it
            return LoxyTint.vivid(c.getColor(android.R.color.system_accent1_500), theme(c) != THEME_LIGHT);
        } catch (RuntimeException e) {
            return ACCENT_FALLBACK;
        }
    }

    /** The accents offered until 1 Jan 2027, each with the palette's colour that took its place (item 414). */
    private static final int[][] RETIRED = {
            {0xFF3E91FF, 0xFF0091FF}, {0xFF38BDF8, 0xFF00C0E8}, {0xFF2563EB, 0xFF0091FF}, {0xFF8B5CF6, 0xFF6155F5},
            {0xFFEC4899, 0xFFFF2D55}, {0xFFEF4444, 0xFFFF383C}, {0xFFF97316, 0xFFFF8D28}, {0xFFFACC15, 0xFFFFCC00},
            {0xFF10B981, 0xFF00C8B3}, {0xFF22C55E, 0xFF34C759}, {0xFF14B8A6, 0xFF00C3D0}};

    /** A stored accent as it is offered now: a retired one gives its successor, every other stays itself. */
    public static int current(int accent) {
        for (int[] r : RETIRED) if (r[0] == accent) return r[1];
        return accent;
    }

    /**
     * Parses a stored loxy_accent_color value. Returns 0 for "follow the wallpaper"
     * ("", "auto", "0" or anything malformed).
     *
     * <p>Writers use {@code Settings.Secure.putInt} (a DECIMAL ARGB int string, for example
     * "-13125128") or "#RRGGBB" (the Loxy UI accent row), so a leading '#' goes through
     * {@link Color#parseColor} and everything else is tried as decimal first. Hex without '#'
     * is only a fallback: a 6 or 8 digit string whose decimal value has no alpha byte (an
     * opaque ARGB int is always negative or above 0xFEFFFFFF) is read as hex.
     */
    public static int parseAccent(String value) {
        if (value == null) return 0;
        String v = value.trim();
        if (v.isEmpty() || "auto".equalsIgnoreCase(v)) return 0;
        try {
            if (v.startsWith("#")) return Color.parseColor(v) | 0xFF000000;
        } catch (IllegalArgumentException e) {
            return 0;
        }
        try {
            long dec = Long.parseLong(v);
            int argb = (int) dec;
            if (argb == 0) return 0;
            if ((argb >>> 24) != 0) return argb;
            // No alpha byte: either a 6-digit hex string or an RGB-only int.
            if (!looksHex(v)) return argb | 0xFF000000;
        } catch (NumberFormatException ignored) {
            // not decimal: try hex below
        }
        if (looksHex(v)) {
            try {
                return (int) Long.parseLong(v, 16) | 0xFF000000;
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static boolean looksHex(String v) {
        if (v.length() != 6 && v.length() != 8) return false;
        for (int i = 0; i < v.length(); i++) {
            if (Character.digit(v.charAt(i), 16) < 0) return false;
        }
        return true;
    }

    /** Mixes {@code amount} (0..1) of {@code accent} into {@code base}, keeping base alpha. */
    public static int tint(int base, int accent, float amount) {
        if (amount <= 0f) return base;
        float k = Math.min(1f, amount);
        int r = Math.round(Color.red(base) * (1 - k) + Color.red(accent) * k);
        int g = Math.round(Color.green(base) * (1 - k) + Color.green(accent) * k);
        int b = Math.round(Color.blue(base) * (1 - k) + Color.blue(accent) * k);
        return Color.argb(Color.alpha(base), r, g, b);
    }

    public static int withAlpha(int color, float alpha) {
        return (Math.round(Math.max(0f, Math.min(1f, alpha)) * 255) << 24) | (color & 0x00FFFFFF);
    }

    // ------------------------------------------------------------------- type
    /** The system font: the one the user chose (item 288). */
    public static final String FONT_FAMILY = "sans-serif";
    /** The clock's numerals (item 310): a variable face with round terminals (ROND) and widths from 25 to 151. */
    public static final String CLOCK_FONT_FAMILY = "loxy-sans";
    /** Its serif design (item 311): Fraunces with its soft corners. */
    public static final String CLOCK_SERIF_FAMILY = "fraunces";
    // The one table (item 340.1): between the iPhone's sizes and One UI's. Six text sizes, no others:
    //   34 page title · 20 title · 17 row and button · 15 running text and small control · 14 second line · 12 label
    // Everything around a text follows from it: a symbol is about 1.5 × its text, a control about 3 × its text.
    //   17 sp → symbol 26 (24 inside a button), row 58, button 52      15 sp → symbol 20, small control 40
    public static final float TYPE_VIEWING_TITLE = 34f;    // sp, weight 700: a page's large title
    public static final float TYPE_VIEWING_SUBTITLE = 15f; // sp, under it
    public static final float TYPE_LARGE_TITLE = 34f;      // sp, weight 700
    public static final float TYPE_TITLE = 20f;            // sp, weight 600: dialogs, sheets, sections
    public static final float TYPE_BAR_TITLE = 17f;        // sp, weight 600: the bar's title once the page scrolled
    public static final float TYPE_ROW = 17f;              // sp, weight 400
    public static final float TYPE_BODY = 15f;             // sp, weight 400: a paragraph, a dialog's message
    public static final float TYPE_ROW_SUMMARY = 14f;      // sp, weight 400
    public static final float TYPE_GROUP_HEADER = 14f;     // sp, weight 600
    public static final float TYPE_LABEL = 12f;            // sp, weight 500: under an icon, a badge
    public static final float TYPE_BUTTON = 17f;           // sp, weight 600
    public static final float TYPE_BUTTON_SMALL = 15f;     // sp, weight 600
    public static final int WEIGHT_LARGE_TITLE = 700;
    public static final int WEIGHT_TITLE = 600;
    public static final int WEIGHT_ROW = 400;
    public static final int WEIGHT_BODY = 400;

    // ------------------------------------------------------------------ shape
    /** G2 squircle radii (dp); draw them with LoxySquircle / LoxySquircleDrawable. */
    public static final float RADIUS_XS = 8f;
    public static final float RADIUS_S = 12f;
    public static final float RADIUS_M = 26f;   // One UI rounded corner (grouped cards)
    public static final float RADIUS_CARD = 26f;
    public static final float RADIUS_DIALOG = 26f; // One UI dialogs / buttons (26 dp)
    public static final float RADIUS_L = 28f;   // notification card, big tiles
    public static final float RADIUS_XL = 34f;  // bottom sheets, big panels
    public static final float RADIUS_BOTTOM_BAR = 28f; // pill bottom bar
    public static final float RADIUS_CHIP = 20f; // category chip
    public static final float RADIUS_POPUP = 24f; // One UI popup menu

    // ---------------------------------------------------------------- spacing
    // ----------------------------------------------------------- One UI layout
    public static final float VIEWING_AREA_RATIO = 0.38f;     // Top ~38% of screen
    public static final float VIEWING_AREA_MIN_HEIGHT = 160f; // dp
    public static final float VIEWING_AREA_MAX_HEIGHT = 280f; // dp
    public static final float BOTTOM_BAR_HEIGHT = 56f;        // dp, pill bottom bar
    public static final float CHIP_HEIGHT = 40f;              // dp, category chips

    /** List rows of the one table: 58 dp with one line, 72 dp with two. */
    public static final float ROW_ONE_LINE = 58f;
    public static final float ROW_TWO_LINE = 72f;
    /** Card edge to screen edge (One UI keeps cards nearly full width). */
    public static final float PAGE_MARGIN = 16f;
    /** Card edge to row text (PAGE_MARGIN + CARD_PADDING = the stock 32 dp inset). */
    public static final float CARD_PADDING = 16f;
    /** Card edge to the text of an airy settings row (ParcaSatir#ferah, item 395). */
    public static final float ROW_SIDE = 22f;
    public static final float GROUP_GAP = 18f;
    public static final float GROUP_HEADER_GAP = 6f;
    public static final float ICON_SIZE = 26f;       // in a row, 1.5 × its text
    public static final float ICON_BUTTON = 24f;     // inside a 52 dp button
    public static final float ICON_SMALL = 20f;      // inside a 40 dp control or beside 15 sp text
    public static final float ICON_GAP = 14f;
    public static final float SEPARATOR_WIDTH = 0.5f;

    // ------------------------------------------------------------- components
    public static final float SEARCH_HEIGHT = 52f;
    // Interactive controls are the stock AOSP / Material 3 components; these are their sizes.
    public static final float CONTROL_TOUCH_TARGET = 48f;     // dp min touch target
    public static final float RADIO_BUTTON_SIZE = 20f;        // dp AOSP radio
    public static final float CHECKBOX_SIZE = 18f;            // dp AOSP checkbox
    public static final float SWITCH_WIDTH = 52f;             // dp M3 switch track width
    public static final float SWITCH_HEIGHT = 32f;            // dp M3 switch track height
    public static final float SWITCH_THUMB_ON = 24f;          // dp M3 thumb when checked
    public static final float SWITCH_THUMB_OFF = 16f;         // dp M3 thumb when unchecked
    public static final float SWITCH_KNOB = 26f;              // dp "Hap" variant thumb (fixed size)
    /**
     * Slider ("Kalın" default, One UI thick slider on the M3 Slider): 16 dp rounded track
     * that springs to 22 dp while touched, 24 dp round thumb that springs to 28 dp.
     */
    public static final float SLIDER_TRACK = 16f;
    public static final float SLIDER_TRACK_PRESSED = 22f;
    public static final float SLIDER_TRACK_THIN = 4f;         // "İnce" variant
    public static final float SLIDER_KNOB = 24f;
    public static final float SLIDER_KNOB_PRESSED = 28f;
    public static final float BUTTON_HEIGHT = 52f;
    public static final float BUTTON_HEIGHT_SMALL = 40f;
    public static final float PRESS_SCALE = 0.97f;

    // ----------------------------------------------------------------- motion
    public static final float[] SPRING = LoxySprings.BASELINE;
    public static final float[] SPRING_PRESS = LoxySprings.PRESS;
    /** Slider touch reaction (track / thumb grow): soft but quick, slight overshoot. */
    public static final float[] SPRING_SLIDER = {700f, 0.62f};

    // ------------------------------------------------------- component variants
    /** Switch variant key values (LoxyKeys.SWITCH_STYLE). */
    public static final String SWITCH_STYLE_M3 = "m3";
    public static final String SWITCH_STYLE_PILL = "pill";
    /** Slider variant key values (LoxyKeys.SLIDER_STYLE). */
    public static final String SLIDER_STYLE_THICK = "thick";
    public static final String SLIDER_STYLE_M3 = "m3";
    public static final String SLIDER_STYLE_THIN = "thin";

    /** Neutral slider inactive-track colour for the current theme. */
    public static int sliderInactive(Context c) {
        final int t = theme(c);
        final LoxyColors.Ramp r = themed(t);
        return r != null ? r.fill : SLIDER_INACTIVE[t];
    }

    // ---------------------------------------------------------------- helpers
    public static float dp(Context c, float dp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float dp) {
        return Math.round(dp(c, dp));
    }
}
