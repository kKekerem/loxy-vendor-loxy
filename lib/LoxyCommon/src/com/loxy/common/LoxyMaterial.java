/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;

/**
 * Per-component surface material. Every Loxy surface (shade, dock, drawer...)
 * resolves its look through {@link #resolve} so the user can pick, per piece,
 * between opaque, translucent, transparent and liquid glass.
 */
public final class LoxyMaterial {
    private LoxyMaterial() {}

    public static final int OPAQUE = 0;
    public static final int TRANSLUCENT = 1;
    public static final int TRANSPARENT = 2;
    public static final int GLASS = 3;

    // Surface ids (suffix of LoxyKeys.MATERIAL_PREFIX)
    public static final String SHADE = "shade";
    public static final String NOTIF_CARD = "notif_card";
    public static final String DOCK = "dock";
    public static final String DRAWER = "drawer";
    public static final String FOLDER = "folder";
    public static final String WIDGET = "widget";
    public static final String VOLUME = "volume";
    public static final String POWER = "power";
    public static final String BUTTON = "button";
    public static final String SLIDER = "slider";
    public static final String NAVBAR = "navbar";
    public static final String KEYBOARD = "keyboard";
    public static final String LOCK_WIDGET = "lock_widget";
    public static final String ISLAND = "island";
    // Loxy Tasarım Dili surfaces (Settings and every app using LoxyDesign).
    public static final String CARD = "card";       // grouped list cards
    public static final String SEARCH = "search";   // search bars
    public static final String DIALOG = "dialog";   // dialogs
    public static final String SHEET = "sheet";     // bottom sheets

    public static final String[] SURFACES = {
        SHADE, NOTIF_CARD, DOCK, DRAWER, FOLDER, WIDGET, VOLUME, POWER,
        BUTTON, SLIDER, NAVBAR, KEYBOARD, LOCK_WIDGET, ISLAND,
        CARD, SEARCH, DIALOG, SHEET
    };

    /** Factory default: glass for the shade, dock, drawer, volume, power menu and dialogs. */
    public static int defaultFor(String surface) {
        switch (surface) {
            case ISLAND: // merges with the camera cutout
            case BUTTON:
            case SLIDER:
            case CARD: // Settings pages are plain black / white: nothing to see through
                return OPAQUE;
            default:
                // Liquid glass everywhere else by default (user decision 10 Nov).
                return GLASS;
        }
    }

    public static int get(ContentResolver cr, String surface) {
        return LoxyKeys.getInt(cr, LoxyKeys.MATERIAL_PREFIX + surface, defaultFor(surface));
    }

    /** Resolved rendering parameters for a surface. */
    public static final class Spec {
        public final int material;
        /** Background fill alpha 0..255 applied to the surface colour. */
        public final int fillAlpha;
        /** Backdrop blur radius in px (0 = none). */
        public final int blurRadiusPx;
        /** True when an edge refraction / specular highlight should be drawn. */
        public final boolean liquid;

        Spec(int material, int fillAlpha, int blurRadiusPx, boolean liquid) {
            this.material = material;
            this.fillAlpha = fillAlpha;
            this.blurRadiusPx = blurRadiusPx;
            this.liquid = liquid;
        }

        public boolean needsBlur() {
            return blurRadiusPx > 0;
        }
    }

    /**
     * Resolve a surface into concrete render values. The quality tier written by
     * the adaptive governor downgrades glass gracefully on slow GPUs.
     */
    /** loxy_glass_liquid value at which blur and tint are used exactly as set. */
    private static final int LIQUID_AS_SET = 70;

    public static Spec resolve(ContentResolver cr, String surface, float density) {
        int m = get(cr, surface);
        int tier = LoxyKeys.getInt(cr, LoxyKeys.QUALITY_TIER, 0);
        int blurDp = LoxyKeys.getInt(cr, LoxyKeys.GLASS_BLUR_RADIUS, 28);
        int tint = LoxyKeys.getInt(cr, LoxyKeys.GLASS_TINT_ALPHA, 45);
        int translucent = LoxyKeys.getInt(cr, LoxyKeys.TRANSLUCENT_ALPHA, 72);
        if (m == GLASS) {
            // "Cam yoğunluğu" (loxy_glass_liquid, 70 = as set): scales the frost of every glass
            // surface, blur and tint together.
            float k = Math.max(0f, Math.min(100, LoxyKeys.getInt(cr, LoxyKeys.GLASS_LIQUID,
                    LIQUID_AS_SET))) / (float) LIQUID_AS_SET;
            blurDp = Math.max(1, Math.round(blurDp * k));
            tint = Math.round(Math.min(100f, tint * k));
            // Slow GPUs lose the blur, never the transparency: "Şeffaf" must not turn into an
            // opaque surface behind the user's back.
            if (tier >= 2) {
                return new Spec(TRANSLUCENT, pct(translucent), 0, false);
            } else if (tier == 1) {
                blurDp = Math.max(8, blurDp / 2);
            }
            return new Spec(GLASS, pct(tint), Math.round(blurDp * density), tier == 0);
        }
        switch (m) {
            case TRANSLUCENT:
                return new Spec(TRANSLUCENT, pct(translucent), 0, false);
            case TRANSPARENT:
                return new Spec(TRANSPARENT, 0, 0, false);
            default:
                return new Spec(OPAQUE, 255, 0, false);
        }
    }

    private static int pct(int percent) {
        return Math.max(0, Math.min(255, Math.round(percent * 2.55f)));
    }
}
