/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * Colour beside glass (item 414; the user, 1 Jan 2027: "renklerin de cam temasına uyacak şeyler olması lazım, sen soft
 * renkler seçiyorsun"). A colour here is always as pure as its hue can be, and a lighter, a darker or a quieter version of
 * it is found at the same purity. Nothing is mixed with white, black or grey, which is what makes a colour pale.
 *
 * <p>A body has one flat colour (item 419): what makes it a thing is the hairline on its edge ({@link LoxyEdge}), never a
 * colour that changes from its top to its bottom. The few things that do change have only {@link #soft}.
 *
 * <p>The sums are done in OKLCH, where equal steps look equal and the hue stays the hue.
 */
public final class LoxyTint {
    private LoxyTint() { }

    // ------------------------------------------------------------------ OKLCH

    private static double linear(int v) {
        double c = v / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double gamma(double c) {
        return c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
    }

    /** {lightness 0..1, purity (0 = grey, about 0.3 at most), hue in degrees}. */
    public static double[] lch(int color) {
        double r = linear(Color.red(color));
        double g = linear(Color.green(color));
        double b = linear(Color.blue(color));
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        double h = Math.toDegrees(Math.atan2(bb, a));
        return new double[] {0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, Math.hypot(a, bb), h < 0 ? h + 360 : h};
    }

    private static double[] rgb(double l, double c, double h) {
        double a = c * Math.cos(Math.toRadians(h));
        double b = c * Math.sin(Math.toRadians(h));
        double x = Math.pow(l + 0.3963377774 * a + 0.2158037573 * b, 3);
        double y = Math.pow(l - 0.1055613458 * a - 0.0638541728 * b, 3);
        double z = Math.pow(l - 0.0894841775 * a - 1.2914855480 * b, 3);
        return new double[] {4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z,
                -1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z,
                -0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z};
    }

    private static boolean shown(double[] v) {
        for (double c : v) if (c < -0.0005 || c > 1.0005) return false;
        return true;
    }

    /** The colour of that lightness and hue, as pure as asked or as the screen can show. */
    public static int of(double l, double c, double h) {
        l = Math.max(0, Math.min(1, l));
        double[] v = rgb(l, c, h);
        if (!shown(v)) {
            double low = 0;
            double high = c;
            for (int i = 0; i < 14; i++) {
                double mid = (low + high) / 2;
                if (shown(rgb(l, mid, h))) low = mid;
                else high = mid;
            }
            v = rgb(l, low, h);
        }
        return Color.rgb(level(v[0]), level(v[1]), level(v[2]));
    }

    private static int level(double v) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, gamma(Math.max(0, v)))));
    }

    // ------------------------------------------------------------------ the colours

    /** Below this a colour counts as grey, black or white and is left alone. */
    private static final double GREY = 0.045;

    /** The hues of the palette in the order of the circle. */
    private static final int[][] CIRCLE = {LoxyColors.RED, LoxyColors.ORANGE, LoxyColors.YELLOW, LoxyColors.GREEN,
            LoxyColors.MINT, LoxyColors.TEAL, LoxyColors.CYAN, LoxyColors.BLUE, LoxyColors.INDIGO, LoxyColors.PURPLE,
            LoxyColors.PINK};
    private static final double[][][] ANCHORS = anchors();

    private static double[][][] anchors() {
        double[][][] out = new double[2][CIRCLE.length][];
        for (int d = 0; d < 2; d++) {
            for (int i = 0; i < CIRCLE.length; i++) out[d][i] = lch(CIRCLE[i][d]);
            java.util.Arrays.sort(out[d], (a, b) -> Double.compare(a[2], b[2]));
        }
        return out;
    }

    /**
     * The palette's colour of this hue: what comes from a wallpaper, from an app or from a user's own pick gets the lightness
     * and the purity the palette has around it. Greys stay as they are.
     */
    public static int vivid(int color, boolean dark) {
        double[] v = lch(color);
        if (v[1] < GREY) return color | 0xFF000000;
        double[][] ring = ANCHORS[dark ? 1 : 0];
        int n = ring.length;
        int next = 0;
        while (next < n && ring[next][2] <= v[2]) next++;
        double[] b = ring[next % n];
        double[] a = ring[(next + n - 1) % n];
        double span = (b[2] - a[2] + 360) % 360;
        double t = span == 0 ? 0 : ((v[2] - a[2] + 360) % 360) / span;
        return of(a[0] + (b[0] - a[0]) * t, Math.max(a[1] + (b[1] - a[1]) * t, 0.13), v[2]);
    }

    /** The colour for words and thin symbols on a page or a card: itself where it reads, else its nearest lightness that does. */
    public static int ink(int color, boolean dark) {
        int out = color | 0xFF000000;
        if (LoxyColorTheme.marking()) return out;
        int ground = LoxyColors.ramp(dark).cell;
        // the theme's card may be as light as a page by day, whatever the phone is set to (item 424)
        dark = LoxyColors.luminance(ground) < 0.3;
        if (LoxyColors.contrast(out, ground) >= 4.5) return out;
        double[] v = lch(out);
        for (int i = 0; i < 40 && LoxyColors.contrast(out, ground) < 4.5; i++) {
            v[0] += dark ? 0.012 : -0.012;
            out = of(v[0], v[1] < GREY ? v[1] : Math.max(v[1], 0.16), v[2]);
        }
        return out;
    }

    /** The ground of something the colour only stands for (a quiet key, a chosen chip beside a filled one): deep, not greyed. */
    public static int deep(int color, boolean dark) {
        double[] v = lch(color);
        if (v[1] < GREY) return LoxyColors.ramp(dark).raised;
        return dark ? of(0.30, 0.115, v[2]) : of(0.925, 0.055, v[2]);
    }

    /** How far the ends of {@link #soft} are from the colour itself. */
    private static final double SOFT = 0.04;

    /**
     * The only change of tone a surface may have (the user, 1 Jan 2027: "renkten renge geçiş olabilir de sen maviden çok başka
     * renge geçiyorsun ve her yerde olmamalı"): the same colour a little lighter above and a little deeper below, never another
     * hue. It belongs to what stands for itself: the plate of an app icon, the fill of a chart. Controls, cards, windows and
     * glass stay one tone.
     *
     * @return the upper and the lower end
     */
    public static int[] soft(int color) {
        final double[] v = lch(color);
        // black stays black: a black screen is off there
        if (v[0] < 0.1) return new int[] {color, color};
        final int alpha = color & 0xFF000000;
        return new int[] {of(v[0] + SOFT, v[1], v[2]) & 0xFFFFFF | alpha, of(v[0] - SOFT, v[1], v[2]) & 0xFFFFFF | alpha};
    }

    /** {@link #soft} as something to paint with. */
    public static Shader soft(int color, float top, float bottom) {
        final int[] c = soft(color);
        return new LinearGradient(0f, top, 0f, bottom, c[0], c[1], Shader.TileMode.CLAMP);
    }

    /** Hue and lightness go towards where light goes: yellow for the warm half, cyan for the cold one, pink for violet. */
    private static int turned(int color, double light, double degrees) {
        double[] v = lch(color);
        double h = v[2];
        boolean up = h < 105 || h >= 285; // red to yellow, violet to pink
        double to = h + (up ? degrees : -degrees);
        // yellow is where light is: a warm colour goes up to it and never past it into green
        if (h < 105 && degrees > 0) to = Math.min(to, Math.max(h, 98));
        // a colour on its way in or out of grey turns only as far as it is a colour
        double pure = Math.min(1, v[1] / 0.12);
        return of(v[0] + light, v[1] < GREY ? v[1] : Math.max(v[1], 0.12 * pure), h + (to - h) * pure);
    }

    /** The next lighter colour (a role beside this one, a part of a sign): a step lighter, a little towards light, as pure. */
    public static int lit(int color) {
        return turned(color, 0.055, 16);
    }

    /** The next deeper colour: a step deeper, as pure. */
    public static int sunk(int color) {
        return turned(color, -0.045, -9);
    }
}
