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
        // a glass object follows its place in the system material (one setting, one place)
        String place = placeOf(surface);
        if (place != null) {
            return place.isEmpty() || LoxyCam.now().kind(place) == LoxyCam.NONE ? OPAQUE : GLASS;
        }
        LoxyGround ground = LoxyGround.read(LoxyCam.now(), surface);
        return ground.isOpaque() ? OPAQUE : ground.kind == LoxyCam.NONE ? TRANSLUCENT : GLASS;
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

    // ------------------------------------------------------------------ the glass file (421)

    /**
     * The part of the glass file ({@link LoxyCam}, [parca.…]) a surface is. Empty: never glass. Null: a window background
     * (shade, app drawer): one of the same kinds with a colour and a transparency of its own ({@link LoxyGround}).
     */
    public static String placeOf(String surface) {
        switch (surface) {
            case NOTIF_CARD: return "bildirim";
            case DOCK: return "dock";
            case FOLDER: return "klasor";
            case WIDGET:
            case LOCK_WIDGET: return "widget";
            case VOLUME: return "ses_paneli";
            case POWER: return "menu";
            case BUTTON: return "dugme";
            case SLIDER: return "tutamak";
            case KEYBOARD: return "klavye";
            case SEARCH: return "arama";
            case DIALOG: return "uyari";
            case SHEET: return "alt_sayfa";
            case ISLAND: // Dynamic Island stays black (LOXY_SIVI_CAM_YERLERI B3)
            case NAVBAR: // the bar is see-through, only its buttons are glass
            case CARD:   // Settings pages are ours, not Apple's
                return "";
            default:
                return null; // SHADE, DRAWER: window backgrounds
        }
    }

    /**
     * What a surface that does not draw the glass itself needs of it. The quality tier written by the adaptive governor takes
     * the blur away on a GPU that is too slow for it.
     */
    public static Spec resolve(ContentResolver cr, String surface, float density) {
        final LoxyCam cam = LoxyCam.now();
        final boolean slow = LoxyKeys.getInt(cr, LoxyKeys.QUALITY_TIER, 0) >= 2;
        final String place = placeOf(surface);
        if (place != null) {
            final int kind = place.isEmpty() ? LoxyCam.NONE : cam.kind(place);
            if (kind == LoxyCam.NONE) return new Spec(OPAQUE, 255, 0, false);
            final LoxyCam.Glass glass = cam.glass(place, kind);
            return new Spec(GLASS, Math.round(255f * Math.min(1f, glass.tone())), slow ? 0 : px(glass, density), !slow);
        }
        final LoxyGround ground = LoxyGround.read(cam, surface);
        if (ground.isOpaque()) return new Spec(OPAQUE, 255, 0, false);
        if (ground.kind == LoxyCam.NONE) return new Spec(TRANSLUCENT, Math.round(ground.cover * 255f), 0, false);
        final int px = px(cam.glass(null, ground.kind), density);
        final float cover = slow && px > 0 ? Math.max(ground.cover, cam.share("zemin.yavas_ekran")) : ground.cover;
        return new Spec(GLASS, Math.round(cover * 255f), slow ? 0 : px, !slow);
    }

    private static int px(LoxyCam.Glass glass, float density) {
        return glass.blur > 0f ? Math.max(1, glass.blurPx(density)) : 0;
    }
}
