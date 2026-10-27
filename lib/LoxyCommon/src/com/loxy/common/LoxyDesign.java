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
     * Neutral surfaces [light, dark, extra dark]. The real colours come from the system palette
     * (the Material roles AOSP Settings uses: page = surface_container, card = surface_bright,
     * text = on_surface / on_surface_variant), see {@link #bg(Context, int)} and friends; these
     * tables are only what a context-free caller gets. "Ekstra koyu" is black, white and the
     * accent only (user decision 27 Oct): black page and cards, white text.
     */
    public static final int[] BG = {0xFFF6F6F6, 0xFF121212, 0xFF000000};
    public static final int[] CARD = {0xFFFFFFFF, 0xFF1E1E1E, 0xFF000000};
    /** Pressed card / key; extra dark: white at 20 % over black (the keyboard's AMOLED keys). */
    public static final int[] CARD_PRESSED = {0xFFEBEBEB, 0xFF2B2B2B, 0x33FFFFFF};
    /** Card outline (no row dividers anywhere, user decision 27 Oct). */
    public static final int[] SEPARATOR = {0x1A000000, 0x26D4D4D4, 0x29FFFFFF};
    public static final int[] TEXT_PRIMARY = {0xFF010101, 0xFFFAFAFA, 0xFFFFFFFF};
    /** Secondary text as alpha over the primary text colour. */
    public static final float[] TEXT_SECONDARY_ALPHA = {0.45f, 0.60f, 0.70f};
    public static final float[] TEXT_TERTIARY_ALPHA = {0.32f, 0.40f, 0.45f};
    /** Switch track when off (filled "Hap" switch variant); white at low alpha on black. */
    public static final int[] SWITCH_OFF = {0xFF999999, 0xFF666666, 0x52FFFFFF};
    /** Slider inactive track. */
    public static final int[] SLIDER_INACTIVE = {0xFFE3E3E3, 0xFF3A3A3A, 0x4DFFFFFF};
    /** No accent tint on neutral surfaces (kept for callers built against the old tables). */
    public static final float[] SURFACE_TINT = {0f, 0f, 0f};

    /** One UI primary blue (FAB, sliders). */
    public static final int ONEUI_PRIMARY = 0xFF0381FE;
    /** One UI "primary dark" [light, dark] (contained buttons, sub text links). */
    public static final int[] ONEUI_PRIMARY_DARK = {0xFF0072DE, 0xFF3E91FF, 0xFF3E91FF};
    /** One UI "colour control activated" (switches, check boxes). */
    public static final int ONEUI_CONTROL_ACTIVATED = 0xFF3E91FF;
    /**
     * Default accent of the Loxy theme: One UI blue. Loxy UI writes it as the Material 3
     * seed (theme_customization_overlay_packages system_palette) so Material components
     * get it through their colour roles; "Otomatik" switches back to the wallpaper.
     */
    public static final int ACCENT_DEFAULT = ONEUI_CONTROL_ACTIVATED;
    /** Fallback accent when there is neither a user colour nor Monet. */
    public static final int ACCENT_FALLBACK = ACCENT_DEFAULT;

    public static int bg(Context c) {
        return bg(c, theme(c));
    }

    /** Page background of theme {@code t}: the system palette's surface_container. */
    public static int bg(Context c, int t) {
        if (t == THEME_EXTRA_DARK) return 0xFF000000;
        return palette(c, t == THEME_LIGHT ? android.R.color.system_surface_container_light
                : android.R.color.system_surface_container_dark, BG[t]);
    }

    public static int card(Context c) {
        return card(c, theme(c));
    }

    /** Grouped card of theme {@code t}: the palette's surface_bright (the SettingsLib card). */
    public static int card(Context c, int t) {
        if (t == THEME_EXTRA_DARK) return 0xFF000000;
        return palette(c, t == THEME_LIGHT ? android.R.color.system_surface_bright_light
                : android.R.color.system_surface_bright_dark, CARD[t]);
    }

    public static int cardPressed(Context c) {
        int t = theme(c);
        // Extra dark has no greys: the pressed card takes a touch of the accent.
        if (t == THEME_EXTRA_DARK) return tint(0xFF000000, accent(c), 0.18f);
        return tint(card(c, t), textPrimary(c, t), 0.10f);
    }

    /** Card outline colour (rows have no dividers). */
    public static int separator(Context c) {
        return SEPARATOR[theme(c)];
    }

    public static int textPrimary(Context c) {
        return textPrimary(c, theme(c));
    }

    public static int textPrimary(Context c, int t) {
        if (t == THEME_EXTRA_DARK) return 0xFFFFFFFF;
        return palette(c, t == THEME_LIGHT ? android.R.color.system_on_surface_light
                : android.R.color.system_on_surface_dark, TEXT_PRIMARY[t]);
    }

    public static int textSecondary(Context c) {
        return textSecondary(c, theme(c));
    }

    public static int textSecondary(Context c, int t) {
        if (t == THEME_EXTRA_DARK) return withAlpha(0xFFFFFFFF, TEXT_SECONDARY_ALPHA[t]);
        return palette(c, t == THEME_LIGHT ? android.R.color.system_on_surface_variant_light
                : android.R.color.system_on_surface_variant_dark,
                withAlpha(TEXT_PRIMARY[t], TEXT_SECONDARY_ALPHA[t]));
    }

    public static int textTertiary(Context c) {
        int t = theme(c);
        return withAlpha(textPrimary(c, t), TEXT_TERTIARY_ALPHA[t]);
    }

    private static int palette(Context c, int res, int table) {
        try {
            return c.getColor(res);
        } catch (RuntimeException e) {
            return table;
        }
    }

    /** Line icons use the secondary text colour; active icons use {@link #accent}. */
    public static int icon(Context c) {
        return textSecondary(c);
    }

    public static int switchOff(Context c) {
        return SWITCH_OFF[theme(c)];
    }

    /**
     * The accent: the user's loxy_accent_color, else the Monet (wallpaper) accent, else
     * {@link #ACCENT_FALLBACK} (One UI blue).
     */
    public static int accent(Context c) {
        try {
            int user = parseAccent(
                    LoxyKeys.getString(c.getContentResolver(), LoxyKeys.ACCENT_COLOR, ""));
            if (user != 0) return user;
        } catch (RuntimeException ignored) {
            // no resolver access: fall through to Monet
        }
        try {
            return c.getColor(theme(c) == THEME_LIGHT
                    ? android.R.color.system_accent1_600 : android.R.color.system_accent1_200);
        } catch (RuntimeException e) {
            return ACCENT_FALLBACK;
        }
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
    /** Default family (Roboto Flex); the user's font overlay may replace it. */
    public static final String FONT_FAMILY = "roboto-flex";
    public static final float TYPE_VIEWING_TITLE = 38f; // sp, One UI extended (viewing area) title
    public static final float TYPE_VIEWING_SUBTITLE = 15f; // sp, One UI extended subtitle
    public static final float TYPE_LARGE_TITLE = 28f;   // sp, weight 700
    public static final float TYPE_TITLE = 20f;         // sp, weight 600 (dialogs, sections)
    public static final float TYPE_BAR_TITLE = 19f;     // sp, One UI collapsed toolbar title
    public static final float TYPE_ROW = 16f;           // sp, weight 400 (One UI list primary)
    public static final float TYPE_ROW_SUMMARY = 13f;   // sp, weight 400 (One UI list secondary)
    public static final float TYPE_GROUP_HEADER = 13f;  // sp, weight 600 (One UI sub header)
    public static final float TYPE_BUTTON = 15f;        // sp, weight 600 (One UI button text)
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
    public static final float RADIUS_CHIP = 18f; // category chip
    public static final float RADIUS_POPUP = 24f; // One UI popup menu

    // ---------------------------------------------------------------- spacing
    // ----------------------------------------------------------- One UI layout
    public static final float VIEWING_AREA_RATIO = 0.38f;     // Top ~38% of screen
    public static final float VIEWING_AREA_MIN_HEIGHT = 160f; // dp
    public static final float VIEWING_AREA_MAX_HEIGHT = 280f; // dp
    public static final float BOTTOM_BAR_HEIGHT = 56f;        // dp, pill bottom bar
    public static final float CHIP_HEIGHT = 36f;              // dp, category chips

    /** One UI list rows: 56 dp small item, ~58.5 dp standard; two-line rows grow. */
    public static final float ROW_ONE_LINE = 56f;
    public static final float ROW_TWO_LINE = 68f;
    /** Card edge to screen edge (One UI keeps cards nearly full width). */
    public static final float PAGE_MARGIN = 12f;
    /** Card edge to row text (PAGE_MARGIN + CARD_PADDING = the stock 32 dp inset). */
    public static final float CARD_PADDING = 20f;
    public static final float GROUP_GAP = 18f;
    public static final float GROUP_HEADER_GAP = 6f;
    public static final float ICON_SIZE = 24f;
    public static final float ICON_GAP = 16f;
    public static final float SEPARATOR_WIDTH = 0.5f;

    // ------------------------------------------------------------- components
    public static final float SEARCH_HEIGHT = 48f;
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
    public static final float BUTTON_HEIGHT = 48f;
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
        return SLIDER_INACTIVE[theme(c)];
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
