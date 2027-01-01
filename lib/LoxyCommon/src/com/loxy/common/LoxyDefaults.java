/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.provider.Settings;

/**
 * What a new phone starts with where that is not simply an unset setting. The first boot writes these, and "back to
 * the Loxy defaults" in Settings ends with the same ones.
 */
public final class LoxyDefaults {
    /** The accent (user decision 23 Oct): blue in light and dark mode. */
    public static final int ACCENT = 0xFF387AFF;
    /** The system font: Rubik, which the user picked (item 340.8). */
    public static final String FONT = "com.loxy.overlay.font.rubik";
    /** The outline of the app icons. */
    public static final String SHAPE = "com.loxy.overlay.shape.squircle";
    /** The lock screen's clock. */
    public static final String CLOCK = "LOXY_GLASS";

    private static final String[][] VALUES = {
        {LoxyKeys.THEME_MODE, LoxyKeys.THEME_MODE_DEFAULT},
        {LoxyKeys.UI_SCALE, String.valueOf(LoxyKeys.UI_SCALE_DEFAULT)},
        {LoxyKeys.ACCENT_COLOR, String.valueOf(ACCENT)},
        {LoxyKeys.CHARGE_ANIM, "energy"},
        {LoxyKeys.PBA_MS, "500"},
        {LoxyKeys.QUALITY_MODE, "auto"},
        {LoxyKeys.VOLUME_POSITION, "notch"},
        // Android's own sounds (27 Oct)
        {LoxyKeys.SOUND_THEME, "none"},
        {LoxyKeys.NAV_PILL, "wide"},
        // the dimmed wallpaper behind the clock
        {LoxyKeys.AOD_STYLE, "dim_wallpaper"},
        // a clean home screen: no box behind the dock, no drawer button, no search bar, the apps' own icons
        {LoxyKeys.DOCK_STYLE, "none"},
        {LoxyKeys.DRAWER_BUTTON, "0"},
        {LoxyKeys.HOME_SEARCH, "0"},
        {LoxyKeys.ICON_PACK, ""},
        {LoxyKeys.SB_BATTERY_STYLE, "pill"},
        // 23 Dec: the panel in two halves, the power menu pulled up or down
        {LoxyKeys.QS_LAYOUT, "dual"},
        {LoxyKeys.POWER_MENU_STYLE, "cek"},
        {LoxyKeys.SB_BATTERY_PERCENT, "1"},
    };

    private LoxyDefaults() {}

    /** Writes the defaults that have no value yet. */
    public static void write(ContentResolver cr) {
        for (String[] v : VALUES) {
            if (Settings.Secure.getString(cr, v[0]) == null) Settings.Secure.putString(cr, v[0], v[1]);
        }
    }
}
