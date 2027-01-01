/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;

/**
 * What lies behind the pulled down panel and behind the app drawer (item 340.7a): one of the three kinds of the system's
 * glass or none, a colour of its own, and how much of the screen behind shows through. It stands in the glass file
 * ({@link LoxyCam}, [zemin.…]); the panel, the launcher and the picture in Settings all read it here, so they cannot differ.
 *
 * <p>Item 382: the panel is full of glass itself, and glass on a ground that is already frosted shows nothing: light glass
 * behind it leaves the wallpaper to be bent and frosted by the tiles and cards. The drawer holds icons and names only; they
 * read best on the heavy one.
 */
public final class LoxyGround {
    /** The lines of a ground in the file. */
    public static final String KIND = "tur";
    public static final String COLOR = "renk";
    /** Percent that shows through: of glass, and of a ground without glass (each keeps its own). */
    public static final String THROUGH = "gorunen";
    public static final String THROUGH_SOLID = "gorunen_duz";

    private final LoxyCam mCam;
    /** {@link LoxyCam#NONE} .. {@link LoxyCam#HEAVY}. */
    public final int kind;
    /** 0..1, how much of the ground's colour lies over what is behind. */
    public final float cover;
    /** "" = the phone's own ground, otherwise a colour value (LoxyIconColors). */
    public final String color;

    private LoxyGround(LoxyCam cam, String at) {
        mCam = cam;
        kind = cam.kindAt(at + KIND);
        cover = 1f - Math.max(0f, Math.min(1f, cam.share(at + (kind == LoxyCam.NONE ? THROUGH_SOLID : THROUGH))));
        final String c = cam.word(at + COLOR);
        color = c == null || LoxyCam.OWN.equals(c) ? "" : c;
    }

    /** [surface]: {@link LoxyMaterial#SHADE} or {@link LoxyMaterial#DRAWER}. */
    public static LoxyGround read(LoxyCam cam, String surface) {
        return new LoxyGround(cam, section(surface));
    }

    private static String section(String surface) {
        return LoxyMaterial.SHADE.equals(surface) ? "zemin.panel." : "zemin.cekmece.";
    }

    /** The key of a ground's row in Settings; {@code line}: {@link #KIND}, {@link #COLOR}, … */
    public static String key(String surface, String line) {
        return LoxyCam.KEY + section(surface) + line;
    }

    /** Whether a row of Settings is about one of the grounds. */
    public static boolean isKey(String key) {
        return key != null && key.startsWith(LoxyCam.KEY + "zemin.");
    }

    /** Nothing behind it can be seen. */
    public boolean isOpaque() {
        return kind == LoxyCam.NONE && cover >= 0.995f;
    }

    /**
     * The ground's colour without its transparency. [own] = {@link #color} resolved, 0 without one; [plain] = the phone's
     * own ground. A colour of the user's is kept as far from the text on it (white in the dark theme, black in the light
     * one) as reading needs; the more shows through, the less the colour decides that.
     */
    public int paint(int own, int plain, int accent, boolean dark) {
        if (own == 0) {
            return cover >= 0.995f ? plain | 0xFF000000
                    : LoxyColors.mix(plain | 0xFF000000, accent | 0xFF000000, mCam.share("zemin.vurgu"));
        }
        int c = own | 0xFF000000;
        float weight = Math.max(0f, Math.min(1f, (cover - 0.3f) / 0.5f));
        float limit = dark ? 1f - weight * (1f - mCam.share("zemin.yazi_koyu")) : weight * mCam.share("zemin.yazi_acik");
        int to = dark ? 0xFF000000 : 0xFFFFFFFF;
        for (int i = 1; i <= 20; i++) {
            float l = Color.luminance(c);
            if (dark ? l <= limit : l >= limit) break;
            c = LoxyColors.mix(own | 0xFF000000, to, i / 20f);
        }
        return c;
    }
}
