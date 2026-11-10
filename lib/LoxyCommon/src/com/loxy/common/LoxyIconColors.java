/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;

/**
 * Colours of the flat two / three colour app icons (loxy_icon_mode duo / trio, user decision
 * 10 Nov: Samsung-like squircles, colours picked by the user or taken from the wallpaper).
 *
 * <p>A colour role value is "#RRGGBB", a Monet role ("accent1_600", read by the caller) or one of
 * the wallpaper roles {@link #WALLPAPER_1}..{@link #WALLPAPER_3}: the wallpaper's primary,
 * secondary and tertiary colours (WallpaperColors), not the system palette, which follows the
 * user's accent. The launcher and the Settings preview both resolve them here.
 */
public final class LoxyIconColors {
    private LoxyIconColors() {}

    public static final String WALLPAPER_1 = "wallpaper1";
    public static final String WALLPAPER_2 = "wallpaper2";
    public static final String WALLPAPER_3 = "wallpaper3";

    /** Defaults of the colour modes: wallpaper plate, white glyph, second wallpaper colour. */
    public static final String DEFAULT_BG = WALLPAPER_1;
    public static final String DEFAULT_GLYPH = "#FFFFFF";
    public static final String DEFAULT_DETAIL = WALLPAPER_2;

    /** Plate lightness (HSL): deep enough for a white glyph in light and dark mode. */
    private static final float PLATE_L = 0.40f;
    /** Plate lightness of an almost grey wallpaper (the black Loxy wallpapers): near black. */
    private static final float NEUTRAL_PLATE_L = 0.16f;
    /** Detail (third colour) lightness: a light tone that reads on the plate. */
    private static final float DETAIL_L = 0.78f;
    private static final float NEUTRAL_SATURATION = 0.12f;

    private static volatile int[] sColors;
    private static boolean sListening;

    /** True for {@link #WALLPAPER_1}..{@link #WALLPAPER_3}. */
    public static boolean isWallpaperRole(String value) {
        return value != null && value.trim().toLowerCase(java.util.Locale.ROOT)
                .matches("wallpaper[123]");
    }

    /**
     * The wallpaper role {@code value} as an icon colour: the plate tone for the plate, the
     * detail tone otherwise (a glyph or detail picked from the wallpaper).
     */
    public static int wallpaper(Context context, String value, boolean plate) {
        int index = value.trim().charAt(value.trim().length() - 1) - '1';
        int[] colors = colors(context);
        int c = colors[Math.max(0, Math.min(2, index))];
        float[] hsl = new float[3];
        colorToHsl(c, hsl);
        boolean neutral = hsl[1] < NEUTRAL_SATURATION;
        hsl[2] = plate ? (neutral ? NEUTRAL_PLATE_L : PLATE_L) : DETAIL_L;
        if (neutral) hsl[1] = 0f;
        return hslToColor(hsl);
    }

    /**
     * Any colour role value ("#RRGGBB", a Monet role like "accent1_600", a wallpaper role or a
     * decimal ARGB int) as a colour, 0 for empty or malformed. For callers without their own
     * Monet lookup (the keyboard).
     */
    public static int resolve(Context context, String value, boolean plate) {
        if (value == null || value.trim().isEmpty()) return 0;
        String v = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (isWallpaperRole(v)) return wallpaper(context, v, plate);
        if (v.startsWith("system_")) v = v.substring("system_".length());
        if (v.matches("(accent[123]|neutral[12]|neutral_variant[12]?)_\\d{1,4}")) {
            int id = android.content.res.Resources.getSystem()
                    .getIdentifier("system_" + v, "color", "android");
            if (id == 0) return 0;
            try {
                return context.getColor(id);
            } catch (RuntimeException e) {
                return 0;
            }
        }
        return LoxyDesign.parseAccent(value);
    }

    /** Primary, secondary and tertiary wallpaper colours (missing ones derived from primary). */
    private static int[] colors(Context context) {
        int[] cached = sColors;
        if (cached != null) return cached;
        int[] out = {LoxyDesign.ACCENT_DEFAULT, 0, 0};
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context);
            WallpaperColors wc = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
            if (wc != null) {
                out[0] = wc.getPrimaryColor().toArgb();
                if (wc.getSecondaryColor() != null) out[1] = wc.getSecondaryColor().toArgb();
                if (wc.getTertiaryColor() != null) out[2] = wc.getTertiaryColor().toArgb();
            }
            listen(wm);
        } catch (RuntimeException e) {
            // no wallpaper service (preview tools): the default accent
        }
        if (out[1] == 0) out[1] = out[0];
        if (out[2] == 0) out[2] = out[1];
        sColors = out;
        return out;
    }

    /** Forgets the cached wallpaper colours (callers that react to a wallpaper change). */
    public static void invalidate() {
        sColors = null;
    }

    private static synchronized void listen(WallpaperManager wm) {
        if (sListening) return;
        sListening = true;
        wm.addOnColorsChangedListener((colors, which) -> {
            if ((which & WallpaperManager.FLAG_SYSTEM) != 0) sColors = null;
        }, new Handler(Looper.getMainLooper()));
    }

    private static void colorToHsl(int color, float[] hsl) {
        float r = Color.red(color) / 255f;
        float g = Color.green(color) / 255f;
        float b = Color.blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        float h = 0f;
        float s = 0f;
        float d = max - min;
        if (d > 1e-4f) {
            s = d / (1f - Math.abs(2f * l - 1f));
            if (max == r) {
                h = ((g - b) / d) % 6f;
            } else if (max == g) {
                h = (b - r) / d + 2f;
            } else {
                h = (r - g) / d + 4f;
            }
            h *= 60f;
            if (h < 0) h += 360f;
        }
        hsl[0] = h;
        hsl[1] = Math.max(0f, Math.min(1f, s));
        hsl[2] = l;
    }

    private static int hslToColor(float[] hsl) {
        float h = hsl[0];
        float s = hsl[1];
        float l = hsl[2];
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c / 2f;
        float r;
        float g;
        float b;
        if (h < 60) {
            r = c; g = x; b = 0;
        } else if (h < 120) {
            r = x; g = c; b = 0;
        } else if (h < 180) {
            r = 0; g = c; b = x;
        } else if (h < 240) {
            r = 0; g = x; b = c;
        } else if (h < 300) {
            r = x; g = 0; b = c;
        } else {
            r = c; g = 0; b = x;
        }
        return Color.rgb(Math.round((r + m) * 255), Math.round((g + m) * 255),
                Math.round((b + m) * 255));
    }
}
