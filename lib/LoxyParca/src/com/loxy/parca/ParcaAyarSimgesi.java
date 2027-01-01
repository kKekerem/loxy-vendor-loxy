/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import com.loxy.common.LoxyColors;

/**
 * The symbol and the colour of every page of Settings, by the key of its row. One table for the list, the board, the
 * pages themselves and the pictures of Settings in the choices (items 353.1, 363.3).
 */
public final class ParcaAyarSimgesi {
    /** The page of another app: it brings its own icon. */
    public static final int YOK = -1;

    private ParcaAyarSimgesi() {
    }

    /** The symbol of a page of Android's own or of Loxy's, or {@link #YOK}. */
    public static int sembol(String key) {
        if (key == null) return YOK;
        switch (key) {
            case "top_level_network": return ParcaSembol.WIFI;
            case "top_level_connected_devices": return ParcaSembol.BAGLI_CIHAZLAR;
            case "top_level_apps": return ParcaSembol.IZGARA;
            case "top_level_notifications": return ParcaSembol.ZIL;
            case "top_level_sound": return ParcaSembol.HOPARLOR_2;
            case "top_level_priority_modes": return ParcaSembol.AY;
            case "top_level_display": return ParcaSembol.GUNES;
            case "top_level_wallpaper": return ParcaSembol.FOTO;
            case "top_level_loxy": return ParcaSembol.FIRCA;
            case "top_level_storage": return ParcaSembol.DEPOLAMA;
            case "top_level_battery": return ParcaSembol.PIL;
            case "top_level_system": return ParcaSembol.AYARLAR;
            case "top_level_update": return ParcaSembol.GUNCELLEME;
            case "top_level_about_device": return ParcaSembol.HAKKINDA;
            case "top_level_safety_center": return ParcaSembol.KILIT;
            case "top_level_security": return ParcaSembol.KILIT;
            case "top_level_privacy": return ParcaSembol.GIZLILIK;
            case "top_level_location": return ParcaSembol.KONUM;
            case "top_level_accounts": return ParcaSembol.KISILER;
            case "top_level_accounts_and_backup": return ParcaSembol.KISILER;
            case "top_level_supervision": return ParcaSembol.AILE;
            case "top_level_emergency": return ParcaSembol.UYARI;
            case "top_level_accessibility": return ParcaSembol.ERISILEBILIRLIK;
            case "top_level_support": return ParcaSembol.BILGI;
            default: return YOK;
        }
    }

    /** The colour of the page's subject, {light, dark}. */
    public static int[] renk(String key) {
        if (key == null) return LoxyColors.GRAY;
        switch (key) {
            case "top_level_network":
            case "top_level_apps":
            case "top_level_location":
            case "top_level_privacy":
            case "top_level_support":
            case "top_level_update":
                return LoxyColors.BLUE;
            case "top_level_connected_devices":
            case "top_level_wallpaper":
                return LoxyColors.CYAN;
            case "top_level_notifications":
            case "top_level_emergency":
                return LoxyColors.RED;
            case "top_level_sound":
                return LoxyColors.PINK;
            case "top_level_display":
            case "top_level_supervision":
                return LoxyColors.ORANGE;
            case "top_level_priority_modes":
            case "top_level_loxy":
            case "top_level_accessibility":
                return LoxyColors.INDIGO;
            case "top_level_loxy_ai":
            case "top_level_communal":
                return LoxyColors.PURPLE;
            case "top_level_storage":
                return LoxyColors.TEAL;
            case "top_level_battery":
            case "top_level_safety_center":
            case "top_level_security":
            case "top_level_accounts":
            case "top_level_accounts_and_backup":
                return LoxyColors.GREEN;
            default:
                return LoxyColors.GRAY;
        }
    }
}
