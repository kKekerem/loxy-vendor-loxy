/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Item 282: the one-colour drawing of an app that ships none (no monochrome layer). The home screen, Settings and the
 * choice pages all take it from here, so an app looks the same everywhere.
 *
 * <ul>
 *   <li>A logo with a shape of its own: its silhouette.</li>
 *   <li>A logo that would only be a disc or a block: what stands out from the plate's own colour, so the drawing
 *       inside it stays (an arrow in a disc is an arrow cut out of the disc).</li>
 *   <li>A picture from edge to edge: the whole picture in one colour, light and dark kept ({@link #full}), as iOS
 *       tints such icons.</li>
 * </ul>
 */
public final class LoxyIconGlyph {
    /** How strong the one colour is at each point: ALPHA_8, as large as the plate. */
    public final Bitmap mask;
    /** The mask covers the plate as it is; otherwise its ink is centred and scaled like any glyph. */
    public final boolean full;

    private LoxyIconGlyph(Bitmap mask, boolean full) {
        this.mask = mask;
        this.full = full;
    }

    /** More of its box than this and a silhouette says nothing (a disc fills 0.79 of it). */
    private static final float BLOCK = 0.70f;
    /** Colours on the plate's rim closer together than this are one ground. */
    private static final float EVEN = 0.10f;
    private static final int INK = 24;

    /**
     * @param flat the whole icon as the plate shows it, unmasked
     * @param front the logo alone in the same place, or null
     */
    public static LoxyIconGlyph of(Bitmap flat, Bitmap front) {
        final int w = flat.getWidth();
        final int h = flat.getHeight();
        final int[] px = new int[w * h];
        if (front != null) {
            front.getPixels(px, 0, w, 0, 0, w, h);
            final byte[] a = new byte[w * h];
            for (int i = 0; i < a.length; i++) a[i] = (byte) (px[i] >>> 24);
            final float box = filled(a, w, h);
            if (box > 0f && box < BLOCK) return new LoxyIconGlyph(alpha(a, w, h), false);
        }
        flat.getPixels(px, 0, w, 0, 0, w, h);
        // the ground: the colour along the rim of the largest circle, which every plate shows
        final int n = 72;
        final float[] r = new float[n], g = new float[n], b = new float[n];
        for (int i = 0; i < n; i++) {
            final double t = 2 * Math.PI * i / n;
            final int x = Math.min(w - 1, Math.max(0, (int) (w * (0.5 + 0.46 * Math.cos(t)))));
            final int y = Math.min(h - 1, Math.max(0, (int) (h * (0.5 + 0.46 * Math.sin(t)))));
            final int c = px[y * w + x];
            r[i] = Color.red(c) / 255f;
            g[i] = Color.green(c) / 255f;
            b[i] = Color.blue(c) / 255f;
        }
        final float gr = middle(r), gg = middle(g), gb = middle(b);
        int apart = 0;
        for (int i = 0; i < n; i++) if (distance(r[i], g[i], b[i], gr, gg, gb) > EVEN) apart++;
        final float[] v = new float[w * h];
        final boolean picture = apart > n / 4;
        for (int i = 0; i < v.length; i++) {
            final float cr = Color.red(px[i]) / 255f, cg = Color.green(px[i]) / 255f, cb = Color.blue(px[i]) / 255f;
            v[i] = picture ? light(cr, cg, cb) : distance(cr, cg, cb, gr, gg, gb);
        }
        final byte[] out = new byte[w * h];
        if (picture) {
            final float[] s = sorted(v, 0f);
            final float lo = s[s.length / 20], hi = Math.max(lo + 0.05f, s[s.length - 1 - s.length / 20]);
            for (int i = 0; i < out.length; i++) out[i] = tone(0.10f + 0.90f * clamp((v[i] - lo) / (hi - lo)));
            return new LoxyIconGlyph(alpha(out, w, h), true);
        }
        final float[] s = sorted(v, 0.06f);
        // one plain colour: nothing to show but the plate itself
        if (s.length < v.length / 200) return new LoxyIconGlyph(alpha(out, w, h), true);
        final float hi = s[(int) (s.length * 0.8f)];
        for (int i = 0; i < out.length; i++) {
            final float t = clamp((v[i] / hi - 0.10f) / 0.62f);
            out[i] = tone(t * t * (3f - 2f * t));
        }
        return new LoxyIconGlyph(alpha(out, w, h), false);
    }

    /** Share of its own box that the ink fills; 0 when there is none. */
    private static float filled(byte[] a, int w, int h) {
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        long sum = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int v = a[y * w + x] & 0xFF;
                if (v <= INK) continue;
                sum += v;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
            }
        }
        if (x1 < x0) return 0f;
        return sum / (255f * (x1 - x0 + 1) * (y1 - y0 + 1));
    }

    private static float light(float r, float g, float b) {
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static float distance(float r, float g, float b, float r2, float g2, float b2) {
        final float dr = r - r2, dg = g - g2, db = b - b2;
        return (float) Math.sqrt(0.30f * dr * dr + 0.55f * dg * dg + 0.15f * db * db);
    }

    private static float middle(float[] v) {
        final float[] s = v.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }

    private static float[] sorted(float[] v, float above) {
        int n = 0;
        for (float x : v) if (x >= above) n++;
        final float[] s = new float[n];
        n = 0;
        for (float x : v) if (x >= above) s[n++] = x;
        Arrays.sort(s);
        return s;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static byte tone(float v) {
        return (byte) Math.round(255f * v);
    }

    private static Bitmap alpha(byte[] a, int w, int h) {
        final Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        final int stride = b.getRowBytes();
        final byte[] rows = stride == w ? a : new byte[stride * h];
        if (rows != a) for (int y = 0; y < h; y++) System.arraycopy(a, y * w, rows, y * stride, w);
        b.copyPixelsFromBuffer(ByteBuffer.wrap(rows));
        return b;
    }
}
