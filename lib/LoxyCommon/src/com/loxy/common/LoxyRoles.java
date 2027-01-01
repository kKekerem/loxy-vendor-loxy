/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;

/**
 * Item 414: what Android's own colour roles answer. Material takes its accent at the lightness of 80 on dark and of 90
 * for containers, where no hue has any purity left: every window that is not ours was pastel. Here each role of the
 * accent is the accent itself, its containers are the same hue deep and clear, and what stands on it is white or
 * near black, whichever reads.
 *
 * <p>An accent is a pair: its colour on light pages and on dark ones.
 */
public final class LoxyRoles {
    private LoxyRoles() {}

    /** The pair of a chosen colour, the same on both pages, as LoxyDesign.accent gives it to the parts. */
    public static int[] chosen(int color) {
        final int c = LoxyDesign.current(color | 0xFF000000);
        return new int[] {c, c};
    }

    /** The pair of a hue that comes from a wallpaper. */
    public static int[] found(int color) {
        return new int[] {LoxyTint.vivid(color, false), LoxyTint.vivid(color, true)};
    }

    /** The colour of Android's role {@code system_<name>}, 0 when it is not one of the accent's. */
    public static int of(String name, int[] accent, boolean dark) {
        final int full = accent[dark ? 1 : 0];
        final int red = LoxyColors.pick(LoxyColors.RED, dark);
        switch (name) {
            case "primary":
            case "primary_container":
            case "primary_fixed":
            case "primary_fixed_dim":
            case "secondary":
            case "secondary_fixed":
            case "secondary_fixed_dim":
            case "tertiary":
            case "tertiary_container":
            case "tertiary_fixed":
            case "tertiary_fixed_dim":
            case "inverse_primary":
            case "palette_key_color_primary":
            case "palette_key_color_secondary":
            case "palette_key_color_tertiary":
            case "control_activated":
            case "shade_active":
            case "clock_second":
            case "weather_temp":
            case "theme_app_ring":
            case "theme_notif":
            case "brand_a":
            case "brand_c":
            case "brand_d":
                return full;
            case "primary_dim":
            case "secondary_dim":
            case "tertiary_dim":
                return LoxyTint.sunk(full);
            case "on_primary":
            case "on_primary_container":
            case "on_primary_fixed":
            case "on_primary_fixed_variant":
            case "on_secondary":
            case "on_secondary_fixed":
            case "on_secondary_fixed_variant":
            case "on_tertiary":
            case "on_tertiary_container":
            case "on_tertiary_fixed":
            case "on_tertiary_fixed_variant":
            case "on_shade_active":
            case "on_shade_active_variant":
                return LoxyColors.onColor(full);
            // the empty part of Material's sliders and bars takes this role: it must not be the accent itself
            case "secondary_container":
            case "theme_app":
                return LoxyTint.deep(full, dark);
            case "on_secondary_container":
            case "on_theme_app":
                return dark ? Color.WHITE : LoxyColors.inkOn(full, LoxyTint.deep(full, false));
            case "error":
            case "error_container":
            case "palette_key_color_error":
                return red;
            case "error_dim":
                return LoxyTint.sunk(red);
            case "on_error":
            case "on_error_container":
                return Color.WHITE;
            // raised Material surfaces were dyed with the accent; ours are grey, black and white
            case "surface_tint":
                return LoxyColors.GRAY[0];
            case "widget_background":
                return dark ? LoxyColors.CELL_DARK : Color.WHITE;
            case "clock_hour":
            case "clock_minute":
                return dark ? Color.WHITE : LoxyColors.INK;
            case "brand_b":
                return dark ? Color.WHITE : full;
            default:
                return 0;
        }
    }

    /**
     * Step 0 (white) to 1000 (black) of an accent's ladder, {@code system_accent1_<step>}. Android's controls take 200 on
     * dark pages and 600 on light ones: there stands the accent itself. 100 is a step lighter, the steps above 600 go
     * down in the same hue.
     */
    public static int step(int[] accent, int step) {
        if (step <= 0) return Color.WHITE;
        if (step >= 1000) return Color.BLACK;
        final double[] dark = LoxyTint.lch(accent[1]);
        if (step < 100) return LoxyTint.of(step < 50 ? 0.985 : 0.955, Math.min(dark[1], step < 50 ? 0.012 : 0.035), dark[2]);
        if (step < 200) return LoxyTint.lit(accent[1]);
        if (step == 200) return accent[1];
        if (step == 600) return accent[0];
        final double[] light = LoxyTint.lch(accent[0]);
        if (step < 600) return LoxyColors.mix(accent[1], accent[0], (step - 200) / 400f);
        final double l = light[0] * (1.0 - (step - 600) / 400.0 * 0.82);
        return LoxyTint.of(l, light[1], light[2]);
    }
}
