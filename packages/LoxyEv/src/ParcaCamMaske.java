/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * A free shape for THE glass (9 Dec, note 54: "sıvı cam saati yap, isLiquidGlass ile"): numerals, letters, any
 * path. The glass engine needs the distance to the shape's edge at every pixel to bend the backdrop along the
 * rim; for a rounded box it computes it, for a free shape it reads it here — the shape drawn once into a small
 * mask and softened, so that the mask's alpha crosses 0.5 on the edge and falls off over [yumusak] px on both
 * sides. The mask is a measuring tool, never drawn: what is seen is the backdrop through the glass.
 */
public final class ParcaCamMaske {

    /** A part whose glass has a free shape (THE glass layer asks it before each draw). */
    public interface Sahibi {
        ParcaCamMaske camMaskesi();
    }

    /** Mask resolution against the canvas (half: smooth enough for a rim, four times fewer pixels). */
    private static final float OLCEK = 0.5f;

    final Bitmap bitmap;
    final BitmapShader shader;
    /** The shape's bounds in the owner's coordinates. */
    public final RectF sinir = new RectF();
    /** The distance (px) that the mask encodes from the edge to full inside. */
    final float yaricap;
    /** The shape itself (the opaque stand-in draws it when the glass can't run). */
    final Path yol;

    private ParcaCamMaske(Bitmap b, Matrix m, RectF sinir, float yaricap, Path yol) {
        this.yol = new Path(yol);
        bitmap = b;
        shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        if (android.os.Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        this.sinir.set(sinir);
        this.yaricap = yaricap;
    }

    /** The mask of [yol] (owner coordinates), its edge softened over [yumusak] px. */
    public static ParcaCamMaske yap(Path yol, float yumusak) {
        RectF b = new RectF();
        yol.computeBounds(b, true);
        if (b.isEmpty()) return null;
        float pad = yumusak * 2.5f + 2f;
        int w = Math.max(1, (int) Math.ceil((b.width() + 2 * pad) * OLCEK));
        int h = Math.max(1, (int) Math.ceil((b.height() + 2 * pad) * OLCEK));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(OLCEK, OLCEK);
        c.translate(pad - b.left, pad - b.top);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        c.drawPath(yol, p);
        // soften: three box passes each way ≈ a Gaussian of sigma [yumusak]
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        float[] a = new float[w * h];
        for (int i = 0; i < px.length; i++) a[i] = (px[i] >>> 24) / 255f;
        float sigma = Math.max(0.6f, yumusak * OLCEK);
        int r = Math.max(1, Math.round((float) Math.sqrt(12f * sigma * sigma / 3f + 1f) / 2f));
        float[] t = new float[a.length];
        for (int k = 0; k < 3; k++) {
            kutu(a, t, w, h, r, true);
            kutu(t, a, w, h, r, false);
        }
        for (int i = 0; i < px.length; i++) {
            int v = Math.max(0, Math.min(255, Math.round(a[i] * 255f)));
            px[i] = (v << 24) | (v << 16) | (v << 8) | v;
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h);
        Matrix m = new Matrix();
        m.setScale(1f / OLCEK, 1f / OLCEK);
        m.postTranslate(b.left - pad, b.top - pad);
        // near the edge a Gaussian-softened step reads a ≈ 0.5 − d / (σ·√(2π)): 1.25σ maps it back to pixels
        return new ParcaCamMaske(bmp, m, b, yumusak * 1.25f, yol);
    }

    private static void kutu(float[] in, float[] out, int w, int h, int r, boolean yatay) {
        float bol = 1f / (2 * r + 1);
        if (yatay) {
            for (int y = 0; y < h; y++) {
                int o = y * w;
                float s = 0;
                for (int i = -r; i <= r; i++) s += in[o + Math.max(0, Math.min(w - 1, i))];
                for (int x = 0; x < w; x++) {
                    out[o + x] = s * bol;
                    s += in[o + Math.min(w - 1, x + r + 1)] - in[o + Math.max(0, x - r)];
                }
            }
        } else {
            for (int x = 0; x < w; x++) {
                float s = 0;
                for (int i = -r; i <= r; i++) s += in[Math.max(0, Math.min(h - 1, i)) * w + x];
                for (int y = 0; y < h; y++) {
                    out[y * w + x] = s * bol;
                    s += in[Math.min(h - 1, y + r + 1) * w + x] - in[Math.max(0, y - r) * w + x];
                }
            }
        }
    }
}
