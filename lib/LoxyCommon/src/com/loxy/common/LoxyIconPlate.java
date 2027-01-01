/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * What an app icon stands on. The icon itself is the app's own artwork and stays as the app drew it, on a plate of one
 * colour ({@link #fill}); what the system adds is the edge every part has ({@link LoxyEdge#along}). Also worked out here:
 * which colour the plate has at its edge, and, on the dark plate, which parts of the artwork were made for a light one and
 * have to become lighter to be seen (items 415.1 and 419).
 */
public final class LoxyIconPlate {
    private LoxyIconPlate() { }

    /**
     * A plate the system colours itself, {@code size} high: one colour, a little lighter above and a little deeper below, as
     * icons have it everywhere ({@link LoxyTint#soft}). The paint's alpha stays what it is.
     */
    public static void fill(Paint paint, int color, float size) {
        final int alpha = paint.getAlpha();
        paint.setColor(Color.BLACK);
        paint.setAlpha(alpha);
        paint.setShader(LoxyTint.soft(color, 0f, size));
    }

    /** A drawing that covers this much of the shape brings its own ground: nothing of it stands on the plate. */
    private static final float FULL = 0.92f;
    /** What is thinner than this is a shadow the app painted, not a part of the drawing. */
    private static final int SOLID = 90;
    /** Areas: how many at most, how near two colours count as one, and the smallest that counts. */
    private static final int MOST = 6;
    private static final float NEAR = 0.19f;
    private static final float LEAST = 0.012f;
    /** Darker than this a colour is lost on the dark plate; what it becomes, and what black becomes. */
    private static final double DARK = 0.46;
    private static final double SEEN = 0.60;
    private static final int WHITE = 0xFFEDEDF2;

    /** The colour along the edge of an icon made of these layers (either may be missing; equally large). */
    public static int rim(Bitmap back, Bitmap front) {
        long red = 0;
        long green = 0;
        long blue = 0;
        final int points = 40;
        for (int i = 0; i < points; i++) {
            final double t = 2 * Math.PI * i / points;
            int c = Color.WHITE;
            if (back != null) c = over(at(back, t), c);
            if (front != null) c = over(at(front, t), c);
            red += Color.red(c);
            green += Color.green(c);
            blue += Color.blue(c);
        }
        return Color.rgb((int) (red / points), (int) (green / points), (int) (blue / points));
    }

    private static int at(Bitmap b, double t) {
        final int w = b.getWidth();
        final int h = b.getHeight();
        return b.getPixel(Math.min(w - 1, (int) (w * (0.5 + 0.47 * Math.cos(t)))),
                Math.min(h - 1, (int) (h * (0.5 + 0.47 * Math.sin(t)))));
    }

    private static int over(int top, int under) {
        final float a = Color.alpha(top) / 255f;
        return Color.rgb(Math.round(Color.red(under) + (Color.red(top) - Color.red(under)) * a),
                Math.round(Color.green(under) + (Color.green(top) - Color.green(under)) * a),
                Math.round(Color.blue(under) + (Color.blue(top) - Color.blue(under)) * a));
    }

    /**
     * Makes {@code front} (ARGB_8888, mutable) readable on the dark plate: every part of it that is dark and stands on the
     * plate itself becomes the same colour lighter, black becomes white. What lies on another part of the drawing stays.
     *
     * @param shape the outline of the icon in the picture's own pixels
     */
    public static void lift(Bitmap front, Path shape) {
        final int n = front.getWidth();
        if (n < 12 || n != front.getHeight()) return;
        final int[] px = new int[n * n];
        front.getPixels(px, 0, n, 0, 0, n, n);
        final boolean[] seen = seen(shape, n);
        final byte[] area = new byte[px.length];
        Arrays.fill(area, (byte) -1);
        int all = 0;
        int ink = 0;
        for (int i = 0; i < px.length; i++) {
            if (!seen[i]) continue;
            all++;
            if (px[i] >>> 24 < SOLID) continue;
            area[i] = 0;
            ink++;
        }
        if (ink == 0 || ink > FULL * all) return;
        final int areas = areas(px, area, n);

        final long[][] sum = new long[areas][4];
        final int[] open = new int[areas];
        final int[] shut = new int[areas];
        for (int i = 0; i < px.length; i++) {
            final int m = area[i];
            if (m < 0) continue;
            final int a = px[i] >>> 24;
            sum[m][0] += (long) a * Color.red(px[i]);
            sum[m][1] += (long) a * Color.green(px[i]);
            sum[m][2] += (long) a * Color.blue(px[i]);
            sum[m][3] += a;
            final int x = i % n;
            meet(m, x > 0 ? area[i - 1] : -1, open, shut);
            meet(m, x < n - 1 ? area[i + 1] : -1, open, shut);
            meet(m, i >= n ? area[i - n] : -1, open, shut);
            meet(m, i < px.length - n ? area[i + n] : -1, open, shut);
        }
        hem(px, area, n);
        boolean changed = false;
        for (int m = 0; m < areas; m++) {
            if (sum[m][3] == 0 || open[m] < shut[m]) continue;
            final double[] v = LoxyTint.lch(Color.rgb((int) (sum[m][0] / sum[m][3]), (int) (sum[m][1] / sum[m][3]),
                    (int) (sum[m][2] / sum[m][3])));
            if (v[0] >= DARK) continue;
            changed = true;
            final boolean coloured = v[1] > 0.045;
            final double up = SEEN - v[0];
            for (int i = 0; i < px.length; i++) {
                if (area[i] != m) continue;
                int c = WHITE;
                if (coloured) {
                    final double[] own = LoxyTint.lch(px[i] | 0xFF000000);
                    c = LoxyTint.of(Math.min(0.97, own[0] + up), own[1], own[2]);
                }
                px[i] = px[i] & 0xFF000000 | c & 0x00FFFFFF;
            }
        }
        if (changed) front.setPixels(px, 0, n, 0, 0, n, n);
    }

    private static void meet(int m, int other, int[] open, int[] shut) {
        if (other < 0) open[m]++;
        else if (other != m) shut[m]++;
    }

    // ------------------------------------------------------------------ the areas

    private static final float[] LINEAR = new float[256];

    static {
        for (int i = 0; i < 256; i++) {
            final double v = i / 255.0;
            LINEAR[i] = (float) (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
    }

    /** Where a colour lies, so that distances are differences one sees; hues count more than light and shade. */
    private static void place(int r, int g, int b, float[] out) {
        final float lr = LINEAR[r];
        final float lg = LINEAR[g];
        final float lb = LINEAR[b];
        final float l = (float) Math.cbrt(0.41222147f * lr + 0.53633254f * lg + 0.05144599f * lb);
        final float m = (float) Math.cbrt(0.21190350f * lr + 0.68069955f * lg + 0.10739696f * lb);
        final float s = (float) Math.cbrt(0.08830246f * lr + 0.28171884f * lg + 0.62997870f * lb);
        out[0] = 0.7f * (0.21045426f * l + 0.79361779f * m - 0.00407205f * s);
        out[1] = 1.6f * (1.97799850f * l - 2.42859221f * m + 0.45059371f * s);
        out[2] = 1.6f * (0.02590404f * l + 0.78277177f * m - 0.80867577f * s);
    }

    private static int bin(int c) {
        return (c >> 19 & 31) << 10 | (c >> 11 & 31) << 5 | c >> 3 & 31;
    }

    /**
     * Gives every point of the drawing its area of one colour and returns how many numbers there are. Gradients stay in one
     * area; the blended points between two areas go to one of them.
     */
    private static int areas(int[] px, byte[] area, int n) {
        final int[] many = new int[32768];
        int total = 0;
        for (int i = 0; i < px.length; i++) {
            if (area[i] < 0 || px[i] >>> 24 < 200) continue;
            many[bin(px[i])]++;
            total++;
        }
        if (total < 50) return 1;
        int kinds = 0;
        for (int v : many) if (v > 0) kinds++;
        final int[] id = new int[kinds];
        final float[][] at = new float[kinds][3];
        for (int i = 0, k = 0; i < many.length; i++) {
            if (many[i] == 0) continue;
            id[k] = i;
            place((i >> 10) * 255 / 31, (i >> 5 & 31) * 255 / 31, (i & 31) * 255 / 31, at[k++]);
        }

        // the most frequent colour, then the most frequent one that is clearly another, until little is left
        final float[][] mid = new float[MOST][];
        int mids = 0;
        while (mids < MOST) {
            int best = -1;
            int left = 0;
            for (int k = 0; k < kinds; k++) {
                if (nearest(at[k], mid, mids, NEAR * 1.1f) >= 0) continue;
                left += many[id[k]];
                if (best < 0 || many[id[k]] > many[id[best]]) best = k;
            }
            if (best < 0 || mids > 0 && left < LEAST * total) break;
            mid[mids++] = at[best].clone();
        }
        final int[] of = new int[kinds];
        final int[] size = new int[MOST];
        for (int round = 0; round < 4; round++) {
            Arrays.fill(size, 0);
            final float[][] sum = new float[mids][3];
            for (int k = 0; k < kinds; k++) {
                of[k] = nearest(at[k], mid, mids, Float.MAX_VALUE);
                size[of[k]] += many[id[k]];
                for (int j = 0; j < 3; j++) sum[of[k]][j] += at[k][j] * many[id[k]];
            }
            for (int m = 0; m < mids; m++) {
                if (size[m] == 0) continue;
                for (int j = 0; j < 3; j++) mid[m][j] = sum[m][j] / size[m];
            }
        }
        // two that came close to each other are one, and so is what is too small with its neighbour
        final int[] into = new int[mids];
        for (int m = 0; m < mids; m++) into[m] = m;
        for (int m = 0; m < mids; m++) {
            int to = -1;
            float d = Float.MAX_VALUE;
            for (int o = 0; o < mids; o++) {
                if (o == m || into[o] != o || size[o] == 0) continue;
                final float q = gap(mid[m], mid[o]);
                if (q < d) {
                    d = q;
                    to = o;
                }
            }
            if (to < 0 || d > NEAR && size[m] >= LEAST * total) continue;
            if (d <= NEAR && size[to] < size[m]) {
                into[to] = m;
                size[m] += size[to];
            } else {
                into[m] = to;
                size[to] += size[m];
            }
        }
        final byte[] label = new byte[32768];
        Arrays.fill(label, (byte) -1);
        for (int k = 0; k < kinds; k++) label[id[k]] = (byte) root(into, of[k]);
        final float[] q = new float[3];
        for (int i = 0; i < px.length; i++) {
            if (area[i] < 0) continue;
            final int e = bin(px[i]);
            if (label[e] < 0) {
                place(Color.red(px[i]), Color.green(px[i]), Color.blue(px[i]), q);
                label[e] = (byte) root(into, nearest(q, mid, mids, Float.MAX_VALUE));
            }
            area[i] = label[e];
        }
        System.arraycopy(calm(area, n, mids), 0, area, 0, area.length);
        return mids;
    }

    private static int root(int[] into, int m) {
        for (int i = 0; i < into.length && into[m] != m; i++) m = into[m];
        return m;
    }

    private static float gap(float[] a, float[] b) {
        final float x = a[0] - b[0];
        final float y = a[1] - b[1];
        final float z = a[2] - b[2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static int nearest(float[] c, float[][] mid, int mids, float within) {
        int best = -1;
        float d = within;
        for (int m = 0; m < mids; m++) {
            final float q = gap(c, mid[m]);
            if (q < d) {
                d = q;
                best = m;
            }
        }
        return best;
    }

    /** Where areas meet, each point goes with most of its neighbours: no thin seam of a third colour in between. */
    private static byte[] calm(byte[] in, int n, int mids) {
        byte[] from = in;
        final int[] votes = new int[mids];
        for (int round = 0; round < 2; round++) {
            final byte[] out = from.clone();
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    final int i = y * n + x;
                    if (from[i] < 0) continue;
                    final boolean edge = x > 0 && from[i - 1] != from[i] || x < n - 1 && from[i + 1] != from[i]
                            || y > 0 && from[i - n] != from[i] || y < n - 1 && from[i + n] != from[i];
                    if (!edge) continue;
                    Arrays.fill(votes, 0);
                    for (int b = Math.max(0, y - 2); b <= Math.min(n - 1, y + 2); b++) {
                        for (int a = Math.max(0, x - 2); a <= Math.min(n - 1, x + 2); a++) {
                            final int o = from[b * n + a];
                            if (o >= 0) votes[o]++;
                        }
                    }
                    int best = from[i];
                    for (int m = 0; m < mids; m++) if (votes[m] > votes[best]) best = m;
                    out[i] = (byte) best;
                }
            }
            from = out;
        }
        return from;
    }

    /** The thin points of a drawing's soft edge go with the part they belong to. */
    private static void hem(int[] px, byte[] area, int n) {
        final byte[] was = area.clone();
        for (int y = 1; y < n - 1; y++) {
            for (int x = 1; x < n - 1; x++) {
                final int i = y * n + x;
                if (was[i] >= 0 || px[i] >>> 24 == 0) continue;
                int best = -1;
                for (int b = -n; b <= n; b += n) {
                    for (int a = -1; a <= 1; a++) best = Math.max(best, was[i + b + a]);
                }
                area[i] = (byte) best;
            }
        }
    }

    /** The points the icon's outline lets through. */
    private static boolean[] seen(Path shape, int n) {
        final Bitmap mask = Bitmap.createBitmap(n, n, Bitmap.Config.ALPHA_8);
        final Canvas c = new Canvas(mask);
        c.drawPath(shape, new Paint(Paint.ANTI_ALIAS_FLAG));
        c.setBitmap(null);
        final int stride = mask.getRowBytes();
        final byte[] a = new byte[stride * n];
        mask.copyPixelsToBuffer(ByteBuffer.wrap(a));
        mask.recycle();
        final boolean[] in = new boolean[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) in[y * n + x] = (a[y * stride + x] & 0xFF) > 100;
        }
        return in;
    }
}
