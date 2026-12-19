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
            return place.isEmpty() || camKind(cr, place) == 0 ? OPAQUE : GLASS;
        }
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

    // ------------------------------------------------------------------ the system glass (15 Dec, item 215e / 20)

    /**
     * One setting, one place: every glass object follows the system material
     * (com.android.internal.loxy.LoxyMaterial, Settings -> Loxy UI -> Malzemeler -> "Cam nerede, hangi tur").
     * The old per-piece rows are gone; a piece maps to the place Apple uses glass for and takes that place's kind
     * (0 none, 1 clear, 2 light blur, 3 heavy blur), the kind's blur and its tint. Empty: never glass. Null: a window
     * background (shade, app drawer), which keeps the "Panel arka planlari" values below.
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

    /** Settings key prefix of the system material (as the framework reads it). */
    public static final String CAM_PREFIX = "loxy_cam_";
    /** Kind keys, index = kind (must match com.android.internal.loxy.LoxyMaterial.KIND_KEYS). */
    private static final String[] CAM_KIND_KEYS = {"", "seffaf", "hafif", "yogun"};
    /** Factory blur (dp) and tint (%) per kind = the framework Params defaults (tools/cam_varsayilan_denetle.py). */
    private static final float[] CAM_KIND_BLUR_DP = {0f, 0f, 1.125f, 10f};
    private static final float[] CAM_KIND_TINT_PCT = {0f, 4f, 6f, 16f};

    /** Default kind of a place = the framework PLACE_DEFAULTS (tools/cam_varsayilan_denetle.py). */
    private static int camDefaultKind(String place) {
        switch (place) {
            case "kilit_saat": case "kilit_dugme": case "medya_kontrol": case "tutamak":
                return 1;
            case "bildirim": case "menu": case "popover": case "alt_sayfa": case "uyari": case "klavye":
                return 3;
            default:
                return 2;
        }
    }

    /** Every system-material key a piece's look depends on (observers listen to these too). */
    public static final String[] CAM_KEYS = {
            "loxy_cam_yer_bildirim", "loxy_cam_yer_dock", "loxy_cam_yer_klasor", "loxy_cam_yer_widget",
            "loxy_cam_yer_ses_paneli", "loxy_cam_yer_menu", "loxy_cam_yer_dugme", "loxy_cam_yer_tutamak",
            "loxy_cam_yer_klavye", "loxy_cam_yer_arama", "loxy_cam_yer_uyari", "loxy_cam_yer_alt_sayfa",
            "loxy_cam_bulaniklik_seffaf", "loxy_cam_bulaniklik_hafif", "loxy_cam_bulaniklik_yogun",
            "loxy_cam_ton_seffaf", "loxy_cam_ton_hafif", "loxy_cam_ton_yogun", "loxy_cam_bulaniklik", "loxy_cam_ton"};

    private static float camRead(ContentResolver cr, String key, float def, float scale) {
        try {
            String v = android.provider.Settings.Secure.getString(cr, CAM_PREFIX + key);
            if (v == null || v.trim().isEmpty()) return def;
            return Float.parseFloat(v.trim()) / scale;
        } catch (RuntimeException e) {
            return def;
        }
    }

    /** The kind (0..3) the user chose for [place]. */
    public static int camKind(ContentResolver cr, String place) {
        float k = camRead(cr, "yer_" + place, -1f, 1f);
        int kind = k >= 0f ? (int) k : camDefaultKind(place);
        return Math.max(0, Math.min(3, kind));
    }

    private static Spec resolvePlace(ContentResolver cr, String place, float density, int tier) {
        int kind = place.isEmpty() ? 0 : camKind(cr, place);
        if (kind == 0) return new Spec(OPAQUE, 255, 0, false);
        // "bulaniklik" / "ton" are the older single knobs = the light kind
        float blurDp = CAM_KIND_BLUR_DP[kind];
        float tint = CAM_KIND_TINT_PCT[kind];
        if (kind == 2) {
            blurDp = camRead(cr, "bulaniklik", blurDp, 10f);
            tint = camRead(cr, "ton", tint, 1f);
        }
        blurDp = camRead(cr, "bulaniklik_" + CAM_KIND_KEYS[kind], blurDp, 10f);
        tint = camRead(cr, "ton_" + CAM_KIND_KEYS[kind], tint, 1f);
        if (tier >= 2) blurDp = 0f; // slow GPU: the blur goes, the transparency stays
        int px = blurDp > 0f ? Math.max(1, Math.round(blurDp * density)) : 0;
        return new Spec(GLASS, pct(Math.round(tint)), px, tier < 2);
    }

    /** The least blur (dp) of a glass panel background: the blur slider's minimum (item 247). */
    public static final int PANEL_MIN_BLUR_DP = 8;

    public static Spec resolve(ContentResolver cr, String surface, float density) {
        String place = placeOf(surface);
        if (place != null) {
            return resolvePlace(cr, place, density, LoxyKeys.getInt(cr, LoxyKeys.QUALITY_TIER, 0));
        }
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
            // Item 247 (16 Dec): "Panel arka plani yogunlugu" at 10 took the shade's blur to 2 dp (5 px on the
            // phone) and its veil to 10 %: the app behind read clearly through the notifications. The density
            // never takes the blur under the blur slider's own minimum (8 dp): a panel stays readable.
            blurDp = Math.max(PANEL_MIN_BLUR_DP, Math.round(blurDp * k));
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
