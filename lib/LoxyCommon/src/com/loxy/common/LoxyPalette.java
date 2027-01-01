/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;

/**
 * Item 424: Android's palette ({@code system_<name>}) in the user's theme, for everybody or for one app. Google's apps and all
 * others that follow the phone's colours know only these names; a page that is pink in Loxy's own apps is pink in them too.
 */
public final class LoxyPalette {
    private final int[][] mAccents;
    private final int mSwitch;
    /** Light and dark; null where the theme leaves the phone's own. */
    private final LoxyColors.Ramp[] mRamps = new LoxyColors.Ramp[2];

    private LoxyPalette(int[][] accents, int on) {
        mAccents = accents;
        mSwitch = on;
    }

    /**
     * The palette of {@code app} (null: of everything), null when the theme changes nothing in it. {@code accents}: the
     * three ladders of the phone, each {light, dark}.
     */
    public static LoxyPalette of(LoxyColorTheme theme, String app, int[][] accents) {
        if (!theme.on()) return null;
        final boolean one = LoxyColorTheme.ONE.equals(theme.way());
        final int accent = one ? theme.tint() : theme.role(app, LoxyColorTheme.ACCENT);
        final int on = one ? theme.tint() : theme.role(app, LoxyColorTheme.SWITCH);
        final int[] pair = {accent, accent};
        final LoxyPalette p = new LoxyPalette(accent == 0 ? accents : new int[][] {pair, pair, pair}, on);
        for (int i = 0; i < 2; i++) {
            final LoxyColors.Ramp own = LoxyColors.plain(i == 1);
            final LoxyColors.Ramp r = theme.ramp(app, i == 1, own);
            if (r != own) p.mRamps[i] = r;
        }
        return accent == 0 && on == 0 && p.mRamps[0] == null && p.mRamps[1] == null ? null : p;
    }

    /** The colour of {@code system_<name>}, 0 = what it is without a theme. */
    public int color(String name, boolean dark) {
        if (name.startsWith("accent")) {
            return LoxyRoles.step(mAccents[name.charAt(6) - '1'], Integer.parseInt(name.substring(8)));
        }
        if (mSwitch != 0 && name.equals("control_activated")) return mSwitch;
        final LoxyColors.Ramp r = mRamps[dark ? 1 : 0];
        if (r != null) {
            final int c = name.startsWith("neutral") ? step(r, Integer.parseInt(name.substring(9))) : surface(name, r);
            if (c != 0) return c;
        }
        return LoxyRoles.of(name, mAccents[0], dark);
    }

    /** What is a page, a card or a word among Android's names. */
    private static int surface(String name, LoxyColors.Ramp r) {
        switch (name) {
            case "background":
            case "surface":
            case "surface_dim":
            case "inverse_on_surface":
                return solid(r.groupedBackground, Color.BLACK);
            case "surface_container_lowest":
                return r.dark ? r.groupedBackground : r.cell;
            case "surface_container_low":
                return LoxyColors.mix(r.groupedBackground, r.cell, r.dark ? 0.5f : 1f);
            // the cards of SettingsLib and of Google's apps
            case "surface_bright":
            case "surface_container":
            case "widget_background":
            case "surface_effect_0_fallback":
                return r.cell;
            case "surface_container_high":
                return LoxyColors.mix(r.cell, r.raised, r.dark ? 0.5f : 0f);
            case "surface_container_highest":
            case "surface_variant":
                return r.raised;
            case "on_background":
            case "on_surface":
            case "inverse_surface":
            case "clock_hour":
            case "clock_minute":
                return r.labelPrimary | 0xFF000000;
            case "on_surface_variant":
                return solid(r.labelSecondary, r.cell);
            case "outline":
                return solid(r.labelTertiary, r.cell);
            case "outline_variant":
                return solid(r.separator, r.cell);
            default:
                return 0;
        }
    }

    private static final int[] STEPS = {0, 50, 100, 200, 500, 700, 800, 900, 1000};

    /**
     * Step 0 (white) to 1000 (black) of Android's neutral ladders. Older apps build their pages from it: on light pages 10
     * is the page, 100 a raised part and 900 the words, on dark ones 900 is the page, 800 a card and 100 the words.
     */
    private static int step(LoxyColors.Ramp r, int step) {
        final int words = r.labelPrimary | 0xFF000000;
        final int notes = solid(r.labelSecondary, r.cell);
        final int half = LoxyColors.mix(r.raised, notes, 0.6f);
        final int[] at = r.dark
                ? new int[] {words, words, words, notes, half, r.raised, r.cell, r.groupedBackground, r.groupedBackground}
                : new int[] {r.cell, r.groupedBackground, r.raised, LoxyColors.mix(r.raised, notes, 0.25f), half, notes,
                        LoxyColors.mix(notes, words, 0.6f), words, words};
        // 10 is the page itself, not something between it and the card
        if (!r.dark && step == 10) return r.groupedBackground;
        for (int i = 1; i < STEPS.length; i++) {
            if (step > STEPS[i]) continue;
            return LoxyColors.mix(at[i - 1], at[i], (step - STEPS[i - 1]) / (float) (STEPS[i] - STEPS[i - 1]));
        }
        return at[at.length - 1];
    }

    /** {@code color} laid over {@code ground}, without transparency. */
    private static int solid(int color, int ground) {
        return LoxyColors.mix(ground | 0xFF000000, color | 0xFF000000, Color.alpha(color) / 255f);
    }
}
