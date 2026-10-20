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
 * Loxy Tasarım Dili (LTD) v1 tokens. The source of truth is
 * D:/Loxy-HQ/LOXY_TASARIM_DILI.md; every Loxy surface (Settings, SystemUI,
 * Launcher, keyboard, Loxy apps) reads its colours, type, shapes, spacing and
 * component sizes from here so the whole OS speaks one language.
 *
 * <p>Dimensions are in dp / sp; use {@link #dp(Context, float)} to convert.
 * Colour tables are indexed by {@link #theme(Context)}.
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
    /** Neutral surfaces [light, dark, extra dark]; tinted 6-8 % by the accent. */
    public static final int[] BG = {0xFFF2F2F7, 0xFF0D0E12, 0xFF000000};
    public static final int[] CARD = {0xFFFFFFFF, 0xFF0F1015, 0xFF050507};
    public static final int[] CARD_PRESSED = {0xFFE8E8ED, 0xFF181A22, 0xFF181A22};
    public static final int[] SEPARATOR = {0x1A000000, 0x14FFFFFF, 0x10FFFFFF};
    public static final int[] TEXT_PRIMARY = {0xFF0B0B0F, 0xFFF2F2F5, 0xFFEDEDF0};
    public static final float[] TEXT_SECONDARY_ALPHA = {0.60f, 0.62f, 0.58f};
    public static final float[] TEXT_TERTIARY_ALPHA = {0.38f, 0.40f, 0.38f};
    /** Switch track when off. */
    public static final int[] SWITCH_OFF = {0xFFE3E3E8, 0xFF3A3B40, 0xFF2C2C2E};
    public static final float[] SURFACE_TINT = {0f, 0f, 0f};
    /** Fallback accent when there is neither a user colour nor Monet. */
    public static final int ACCENT_FALLBACK = 0xFF38BDF8;

    public static int bg(Context c) {
        int t = theme(c);
        return tint(BG[t], accent(c), t == THEME_EXTRA_DARK ? 0f : SURFACE_TINT[t] * 0.5f);
    }

    public static int card(Context c) {
        int t = theme(c);
        return tint(CARD[t], accent(c), SURFACE_TINT[t]);
    }

    public static int cardPressed(Context c) {
        int t = theme(c);
        return tint(CARD_PRESSED[t], accent(c), SURFACE_TINT[t]);
    }

    public static int separator(Context c) {
        return SEPARATOR[theme(c)];
    }

    public static int textPrimary(Context c) {
        return TEXT_PRIMARY[theme(c)];
    }

    public static int textSecondary(Context c) {
        int t = theme(c);
        return withAlpha(TEXT_PRIMARY[t], TEXT_SECONDARY_ALPHA[t]);
    }

    public static int textTertiary(Context c) {
        int t = theme(c);
        return withAlpha(TEXT_PRIMARY[t], TEXT_TERTIARY_ALPHA[t]);
    }

    /** Line icons use the secondary text colour; active icons use {@link #accent}. */
    public static int icon(Context c) {
        return textSecondary(c);
    }

    public static int switchOff(Context c) {
        return SWITCH_OFF[theme(c)];
    }

    /**
     * The accent: the user's loxy_accent_color, else Monet (wallpaper) accent,
     * else Loxy cyan.
     */
    public static int accent(Context c) {
        try {
            String user = LoxyKeys.getString(c.getContentResolver(), LoxyKeys.ACCENT_COLOR, "");
            if (!user.isEmpty() && !"auto".equals(user)) {
                if (user.startsWith("#")) {
                    return Color.parseColor(user);
                } else {
                    try {
                        return (int) Long.parseLong(user, 16);
                    } catch (NumberFormatException e) {
                        return (int) Long.parseLong(user);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // malformed value: fall through to Monet
        }
        try {
            return c.getColor(theme(c) == THEME_LIGHT
                    ? android.R.color.system_accent1_600 : android.R.color.system_accent1_200);
        } catch (RuntimeException e) {
            return ACCENT_FALLBACK;
        }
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
    public static final float TYPE_VIEWING_TITLE = 34f; // sp, One UI Viewing Area large title
    public static final float TYPE_VIEWING_SUBTITLE = 14f; // sp, One UI Viewing Area subtitle
    public static final float TYPE_LARGE_TITLE = 28f;   // sp, weight 650
    public static final float TYPE_TITLE = 20f;         // sp, weight 600
    public static final float TYPE_BAR_TITLE = 17f;     // sp, weight 600 (collapsed bar)
    public static final float TYPE_ROW = 15f;           // sp, weight 450
    public static final float TYPE_ROW_SUMMARY = 13f;   // sp, weight 400
    public static final float TYPE_GROUP_HEADER = 12f;  // sp, weight 600
    public static final float TYPE_BUTTON = 15f;        // sp, weight 600
    public static final int WEIGHT_LARGE_TITLE = 650;
    public static final int WEIGHT_TITLE = 600;
    public static final int WEIGHT_ROW = 450;
    public static final int WEIGHT_BODY = 400;

    // ------------------------------------------------------------------ shape
    /** G2 squircle radii (dp); draw them with LoxySquircle / LoxySquircleDrawable. */
    public static final float RADIUS_XS = 8f;
    public static final float RADIUS_S = 12f;
    public static final float RADIUS_M = 24f;   // One UI 7 grouped squircle cards (22-24dp)
    public static final float RADIUS_CARD = 24f;
    public static final float RADIUS_DIALOG = 28f; // One UI 7 dialogs
    public static final float RADIUS_L = 28f;   // dialogs, notification card
    public static final float RADIUS_XL = 34f;  // bottom sheets, big panels
    public static final float RADIUS_BOTTOM_BAR = 28f; // One UI 7 pill bottom bar
    public static final float RADIUS_CHIP = 18f; // One UI 7 category chip

    // ---------------------------------------------------------------- spacing
    // ----------------------------------------------------------- One UI layout
    public static final float VIEWING_AREA_RATIO = 0.38f;     // Top ~38% of screen
    public static final float VIEWING_AREA_MIN_HEIGHT = 160f; // dp
    public static final float VIEWING_AREA_MAX_HEIGHT = 280f; // dp
    public static final float BOTTOM_BAR_HEIGHT = 56f;        // dp, pill bottom bar
    public static final float CHIP_HEIGHT = 36f;              // dp, category chips

    public static final float ROW_ONE_LINE = 52f;
    public static final float ROW_TWO_LINE = 64f;
    public static final float PAGE_MARGIN = 16f;
    public static final float CARD_PADDING = 16f;
    public static final float GROUP_GAP = 18f;
    public static final float GROUP_HEADER_GAP = 6f;
    public static final float ICON_SIZE = 22f;
    public static final float ICON_GAP = 14f;
    public static final float SEPARATOR_WIDTH = 0.5f;

    // ------------------------------------------------------------- components
    public static final float SEARCH_HEIGHT = 44f;
    // Interactive controls: refined AOSP / Material 3 specifications
    public static final float CONTROL_TOUCH_TARGET = 48f;     // dp min touch target
    public static final float RADIO_BUTTON_SIZE = 20f;        // dp refined AOSP radio
    public static final float CHECKBOX_SIZE = 18f;            // dp refined AOSP checkbox
    public static final float SWITCH_WIDTH = 52f;             // dp M3 switch track width
    public static final float SWITCH_HEIGHT = 32f;            // dp M3 switch track height
    public static final float SWITCH_THUMB_ON = 24f;          // dp M3 thumb when checked
    public static final float SWITCH_THUMB_OFF = 16f;         // dp M3 thumb when unchecked
    public static final float SWITCH_KNOB = 24f;              // legacy alias
    public static final float SLIDER_TRACK = 8f;              // dp refined AOSP/M3 slider track
    public static final float SLIDER_KNOB = 20f;              // dp refined AOSP/M3 slider thumb
    public static final float SLIDER_KNOB_PRESSED = 24f;      // dp pressed thumb
    public static final float BUTTON_HEIGHT = 44f;
    public static final float PRESS_SCALE = 0.97f;

    // ----------------------------------------------------------------- motion
    public static final float[] SPRING = LoxySprings.BASELINE;
    public static final float[] SPRING_PRESS = LoxySprings.PRESS;

    // ---------------------------------------------------------------- helpers
    public static float dp(Context c, float dp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float dp) {
        return Math.round(dp(c, dp));
    }
}
