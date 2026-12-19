/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

/**
 * Contract of the user's own island controls (user decision 23 Oct: arranged like the home
 * screen), shared by LoxyServices (IslandShortcuts, IslandPanel) and Settings
 * (LoxyIslandControlsFragment). Settings.Secure {@link #KEY}:
 * <pre>
 * {"half": [item, ...], "full": [item, ...]}
 * item = {"t": "tile",   "id": "wifi"}                    system control
 *      | {"t": "app",    "c": "pkg/cls"}                   open an app
 *      | {"t": "action", "p": "pkg", "id": "shortcutId"}   an app's own action (app shortcut)
 * </pre>
 * The order is the order on screen. Without the key the island keeps its stock layout, which
 * is {@link #DEFAULT_HALF} / {@link #DEFAULT_FULL}.
 */
public final class LoxyIslandControls {
    public static final String KEY = "loxy_island_controls";
    public static final String HALF = "half";
    public static final String FULL = "full";

    public static final String TYPE_TILE = "tile";
    public static final String TYPE_APP = "app";
    public static final String TYPE_ACTION = "action";

    /** System controls the island can switch, in their default order. */
    public static final String[] TILES = {"wifi", "bluetooth", "flashlight", "ringer", "dnd",
            "rotation", "location", "dark", "saver", "airplane"};

    /** The stock layouts (island_controls_half.xml / island_controls_full.xml). */
    public static final String[] DEFAULT_HALF = {"wifi", "bluetooth", "flashlight", "ringer"};
    public static final String[] DEFAULT_FULL = {"wifi", "bluetooth", "dnd", "flashlight",
            "ringer"};

    /** Half capsule: three on each side of the camera. Full capsule: two rows of five. */
    public static final int MAX_HALF = 6;
    public static final int MAX_FULL = 10;
    public static final int FULL_COLUMNS = 5;

    private LoxyIslandControls() {}

    public static boolean isTile(String id) {
        for (String t : TILES) if (t.equals(id)) return true;
        return false;
    }

    public static String tileLabel(String id) {
        switch (id) {
            case "wifi": return "Wi-Fi";
            case "bluetooth": return "Bluetooth";
            case "flashlight": return "Fener";
            case "ringer": return "Zil";
            case "dnd": return "Rahatsız etme";
            case "rotation": return "Döndürme";
            case "location": return "Konum";
            case "dark": return "Koyu mod";
            case "saver": return "Pil tasarrufu";
            case "airplane": return "Uçak modu";
            default: return id;
        }
    }

    /** LoxyServices drawable of a tile (Settings loads it from com.loxy.services). */
    public static String tileIconName(String id) {
        return isTile(id) ? "ic_island_" + id : "ic_island_open";
    }
}
