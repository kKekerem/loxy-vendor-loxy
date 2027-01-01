/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

/**
 * Item 366: the colour filter. An app's own icon, with everything that is drawn on it, in the shades of one colour: its
 * ground becomes the colour, what stands on the ground runs from there towards white, what is deeper than the ground
 * towards the dark end. Gradients, shadows and the parts of a logo stay apart from each other; nothing is flattened to
 * two colours. The home screen, Settings, the choice pages and the widgets all take their shades from here.
 */
public final class LoxyIconTones {
    private LoxyIconTones() {}

    /** Place of the ground's colour among the shades (0 = the deepest, 255 = the ink). */
    public static final int PLATE = 102;

    private static final float P = PLATE / 255f;
    /** Colours on the icon's rim closer together than this are one ground (as {@link LoxyIconGlyph}). */
    private static final float EVEN = 0.10f;
    /** A plate that white can no longer be read on takes dark ink. */
    private static final float WHITE_READS = 1.75f;

    // ------------------------------------------------------------------ the shades

    /**
     * The colour of the ground: {@code color} itself at {@code shade} 0.5, deeper below it, paler above it.
     */
    public static int plate(int color, float shade) {
        final float s = clamp(shade) * 2f - 1f;
        final float[] c = lab(color);
        if (s < 0f) {
            c[0] = mix(c[0], c[0] * 0.38f + 0.05f, -s);
            c[1] *= 1f + 0.42f * s;
            c[2] *= 1f + 0.42f * s;
        } else {
            c[0] = mix(c[0], 0.93f, s);
            c[1] *= 1f - 0.62f * s;
            c[2] *= 1f - 0.62f * s;
        }
        return rgb(c[0], c[1], c[2]);
    }

    /** True when what stands on {@code plate} is light, false when only dark can be read there. */
    public static boolean lightInk(int plate) {
        return 1.05f / (luminance(plate) + 0.05f) >= WHITE_READS;
    }

    /** The colour of what stands out most on {@code plate}: a badge, a hand of the clock, a line of text. */
    public static int ink(int plate) {
        return at(plate, 1f, lightInk(plate));
    }

    /** All shades of {@code plate}, the ground at {@link #PLATE}. */
    public static int[] shades(int plate) {
        return shades(plate, lightInk(plate));
    }

    private static int[] shades(int plate, boolean light) {
        final int[] out = new int[256];
        for (int i = 0; i < 256; i++) out[i] = at(plate, i / 255f, light);
        return out;
    }

    /** One shade: {@code tone} 0..1 as in {@link #shades}. */
    public static int at(int plate, float tone, boolean light) {
        final float[] c = lab(plate);
        // the two ends: the ink keeps a breath of the colour, the deep end most of it
        final float up = Math.max(0f, (tone - P) / (1f - P)), down = Math.max(0f, (P - tone) / P);
        final float inkL = light ? 0.985f : 0.24f, inkC = light ? 0.10f : 0.55f;
        final float deepL = light ? c[0] * 0.42f : mix(c[0], 1f, 0.8f), deepC = light ? 0.72f : 0.35f;
        final float l = up > 0f ? mix(c[0], inkL, up) : mix(c[0], deepL, down);
        final float k = up > 0f ? mix(1f, inkC, up) : mix(1f, deepC, down);
        return rgb(l, c[1] * k, c[2] * k);
    }

    // ------------------------------------------------------------------ the filter

    /**
     * {@code flat} (the whole icon as the plate shows it, unmasked) in the shades of {@code plate}, as a new bitmap.
     *
     * @param strength 1: only the colour; less lets the icon's own colours show through, its light and dark stay
     */
    public static Bitmap filter(Bitmap flat, int plate, float strength) {
        return read(flat).in(plate, strength, null);
    }

    /**
     * An icon that has been read: which shade each of its points takes. Reading is the slow half; {@link #in} then shows
     * the icon in any colour, fast enough to follow a slider under the finger.
     */
    public static final class Reading {
        public final int width, height;
        private final int[] px;
        private final byte[] tone;
        private final boolean picture;
        /** The icon's own colour of each point, once it is to show through. */
        private float[] own;
        private int[] out;

        private Reading(int w, int h, int[] px) {
            width = w;
            height = h;
            this.px = px;
            tone = new byte[px.length];
            picture = tones(px, w, h, tone);
        }

        /** The icon in the shades of {@code plate}, in {@code to} when that has the icon's size, else in a new bitmap. */
        public Bitmap in(int plate, float strength, Bitmap to) {
            if (out == null) out = new int[px.length];
            paint(plate, strength, out);
            final Bitmap b = to != null && to.isMutable() && to.getWidth() == width && to.getHeight() == height ? to
                    : Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            b.setPixels(out, 0, width, 0, 0, width, height);
            return b;
        }

        void paint(int plate, float strength, int[] to) {
            final boolean light = picture || lightInk(plate);
            final int[] shade = shades(plate, light);
            final float through = 1f - clamp(strength);
            if (through < 0.004f) {
                for (int i = 0; i < to.length; i++) to[i] = shade[tone[i] & 0xFF];
                return;
            }
            if (own == null) {
                own = new float[2 * px.length];
                for (int i = 0; i < px.length; i++) {
                    final float[] o = lab(px[i]);
                    own[2 * i] = o[1];
                    own[2 * i + 1] = o[2];
                }
            }
            final float[] l = new float[256], a = new float[256], b = new float[256];
            for (int i = 0; i < 256; i++) {
                final float[] s = lab(shade[i]);
                l[i] = s[0];
                a[i] = s[1];
                b[i] = s[2];
            }
            for (int i = 0; i < to.length; i++) {
                final int t = tone[i] & 0xFF;
                final float oa = own[2 * i], ob = own[2 * i + 1];
                // near white no colour has room: what is to show its own steps down a little
                final float rich = (float) Math.sqrt(oa * oa + ob * ob);
                to[i] = rgb(l[t] * (1f - 0.75f * through * rich), mix(a[t], oa, through), mix(b[t], ob, through));
            }
        }
    }

    /** Reads {@code flat}, the whole icon as the plate shows it, unmasked. */
    public static Reading read(Bitmap flat) {
        final int w = flat.getWidth(), h = flat.getHeight();
        final int[] px = new int[w * h];
        if (flat.hasAlpha()) {
            // an icon with holes in it stands on white, as every plate without a ground of its own
            final Bitmap full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas c = new Canvas(full);
            c.drawColor(Color.WHITE);
            c.drawBitmap(flat, 0f, 0f, null);
            c.setBitmap(null);
            full.getPixels(px, 0, w, 0, 0, w, h);
            full.recycle();
        } else {
            flat.getPixels(px, 0, w, 0, 0, w, h);
        }
        return new Reading(w, h, px);
    }

    /** {@link #filter(Bitmap, int, float)} on opaque pixels, in place. */
    static void filter(int[] px, int w, int h, int plate, float strength) {
        new Reading(w, h, px.clone()).paint(plate, strength, px);
    }

    /** The shade of every point, 0..255 into {@code tone}; true for a picture that has no ground. */
    private static boolean tones(int[] px, int w, int h, byte[] tone) {
        // the ground: the colour along the rim of the largest circle, which every plate shows
        final int n = 72;
        final float[] r = new float[n], g = new float[n], b = new float[n];
        for (int i = 0; i < n; i++) {
            final double t = 2 * Math.PI * i / n;
            final int x = Math.min(w - 1, Math.max(0, (int) (w * (0.5 + 0.46 * Math.cos(t)))));
            final int y = Math.min(h - 1, Math.max(0, (int) (h * (0.5 + 0.46 * Math.sin(t)))));
            final int c = px[y * w + x];
            r[i] = red(c);
            g[i] = green(c);
            b[i] = blue(c);
        }
        final float gr = middle(r), gg = middle(g), gb = middle(b), gl = light(gr, gg, gb);
        int apart = 0;
        for (int i = 0; i < n; i++) if (distance(r[i] - gr, g[i] - gg, b[i] - gb) > EVEN) apart++;

        final float[] v = new float[w * h];
        final boolean picture = apart > n / 4;
        if (picture) {
            // edge to edge: light stays light and dark stays dark, spread over all shades
            for (int i = 0; i < v.length; i++) v[i] = light(red(px[i]), green(px[i]), blue(px[i]));
            final float lo = share(v, -1f, 0.04f), hi = Math.max(lo + 0.12f, share(v, -1f, 0.96f));
            for (int i = 0; i < v.length; i++) v[i] = 0.14f + 0.84f * clamp((v[i] - lo) / (hi - lo));
        } else {
            // which way the drawing goes from its ground; on a light ground the dark parts are the drawing
            double way = 0;
            for (int c : px) {
                final float dr = red(c) - gr, dg = green(c) - gg, db = blue(c) - gb;
                if (distance(dr, dg, db) > EVEN) way += light(dr, dg, db);
            }
            final float sign = gl > 0.86f ? -1f : gl < 0.14f ? 1f : way >= 0 ? 1f : -1f;
            for (int i = 0; i < v.length; i++) {
                final float dr = red(px[i]) - gr, dg = green(px[i]) - gg, db = blue(px[i]) - gb;
                final float dl = light(dr, dg, db), d = distance(dr, dg, db);
                // a part of another colour but equally light still stands out
                v[i] = sign * dl + 0.55f * (float) Math.sqrt(Math.max(0f, d * d - dl * dl));
            }
            final float top = Math.max(0.24f, share(v, 0.07f, 0.94f));
            for (int i = 0; i < v.length; i++) {
                v[i] = v[i] > 0f ? P + (1f - P) * (float) Math.pow(Math.min(1f, v[i] / top), 0.80)
                        : Math.max(0.03f, P + 0.75f * v[i]);
            }
        }
        for (int i = 0; i < v.length; i++) tone[i] = (byte) Math.round(255f * clamp(v[i]));
        return picture;
    }

    // ------------------------------------------------------------------ numbers

    /** The value below which {@code part} of all values above {@code above} lie. */
    private static float share(float[] v, float above, float part) {
        final int[] count = new int[512];
        int n = 0;
        for (float x : v) {
            if (x <= above) continue;
            count[Math.max(0, Math.min(511, (int) (x * 256f)))]++;
            n++;
        }
        // fewer than one in two hundred is a speck, not a drawing
        if (n < v.length / 200) return 0f;
        int left = Math.round(n * part);
        for (int i = 0; i < 512; i++) {
            left -= count[i];
            if (left <= 0) return (i + 0.5f) / 256f;
        }
        return 1f;
    }

    private static float middle(float[] v) {
        final float[] s = v.clone();
        java.util.Arrays.sort(s);
        return s[s.length / 2];
    }

    private static float red(int c) {
        return ((c >> 16) & 0xFF) / 255f;
    }

    private static float green(int c) {
        return ((c >> 8) & 0xFF) / 255f;
    }

    private static float blue(int c) {
        return (c & 0xFF) / 255f;
    }

    static float light(float r, float g, float b) {
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static float distance(float dr, float dg, float db) {
        return (float) Math.sqrt(0.30f * dr * dr + 0.55f * dg * dg + 0.15f * db * db);
    }

    private static float luminance(int c) {
        return light(linear(red(c)), linear(green(c)), linear(blue(c)));
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** The screen's 256 steps as amounts of light, and back in 4096 steps: a table instead of a power for each point. */
    private static final float[] LINEAR = new float[256];
    private static final short[] SCREEN = new short[4097];

    static {
        for (int i = 0; i < 256; i++) {
            final float c = i / 255f;
            LINEAR[i] = c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
        }
        for (int i = 0; i <= 4096; i++) {
            final float c = i / 4096f;
            final float s = c <= 0.0031308f ? 12.92f * c : 1.055f * (float) Math.pow(c, 1 / 2.4) - 0.055f;
            SCREEN[i] = (short) Math.round(255f * clamp(s));
        }
    }

    private static float linear(float c) {
        return LINEAR[Math.round(255f * c)];
    }

    private static int channel(float linear) {
        return SCREEN[Math.round(4096f * clamp(linear))];
    }

    /** OKLab: steps of equal size look equally large, so a ramp through it has no dull or bright band. */
    private static float[] lab(int color) {
        final float r = linear(red(color)), g = linear(green(color)), b = linear(blue(color));
        final float l = (float) Math.cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b);
        final float m = (float) Math.cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b);
        final float s = (float) Math.cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b);
        return new float[] {0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
                1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
                0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s};
    }

    private static int rgb(float light, float a, float b) {
        final float l = light + 0.3963377774f * a + 0.2158037573f * b;
        final float m = light - 0.1055613458f * a - 0.0638541728f * b;
        final float s = light - 0.0894841775f * a - 1.2914855480f * b;
        final float l3 = l * l * l, m3 = m * m * m, s3 = s * s * s;
        return 0xFF000000
                | channel(4.0767416621f * l3 - 3.3077115913f * m3 + 0.2309699292f * s3) << 16
                | channel(-1.2684380046f * l3 + 2.6097574011f * m3 - 0.3413193965f * s3) << 8
                | channel(-0.0041960863f * l3 - 0.7034186147f * m3 + 1.7076147010f * s3);
    }
}
