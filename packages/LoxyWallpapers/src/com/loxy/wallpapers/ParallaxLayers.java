/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.InputStream;

/**
 * The two layers of the parallax wallpaper, prepared once per picture (never per frame):
 * <ul>
 *   <li>{@link #back}: the picture; where a depth layer exists, the subject is replaced by the
 *       colours around it (push-pull fill), so the subject moving over it never shows its own
 *       copy behind it;</li>
 *   <li>{@link #front}: the subject cut out of the picture (the depth layer as alpha), or null
 *       when the picture has no depth layer (a photo of the user's: one layer).</li>
 * </ul>
 * The Loxy pictures carry pre-made depth layers (/product/media/wallpaper/loxy/depth,
 * grayscale, 255 = in front), the same ones the lock-screen glass clock uses.
 * Both bitmaps are HARDWARE bitmaps: uploaded to the GPU once, drawn with a matrix per frame.
 */
final class ParallaxLayers {
    private static final String TAG = "LoxyParallax";
    static final String DEPTH_DIR = "/product/media/wallpaper/loxy/depth/";
    /** Prefix of a Loxy picture source ("loxy:pair01_loxy_genesis", pairs follow dark/light). */
    static final String LOXY = "loxy:";
    /** Prefix of a picture the user picked ("uri:content://..."). */
    static final String URI = "uri:";
    static final String DEFAULT_SOURCE = LOXY + "pair01_loxy_genesis";

    final Bitmap back;
    final Bitmap front;
    /** Small software copy for WallpaperColors. */
    final Bitmap colors;
    /** The Loxy picture and its depth layer on disk, null for a photo of the user's. */
    File pictureFile;
    File depthFile;

    private ParallaxLayers(Bitmap back, Bitmap front, Bitmap colors) {
        this.back = back;
        this.front = front;
        this.colors = colors;
    }

    void recycle() {
        back.recycle();
        if (front != null) front.recycle();
        colors.recycle();
    }

    /** The picture name a Loxy source shows in this theme (pairs have _dark / _light files). */
    static String loxyVariant(String name, boolean dark) {
        for (String pair : GalleryActivity.PAIRS) {
            if (pair.equals(name)) return name + (dark ? "_dark" : "_light");
        }
        return name;
    }

    /**
     * Loads {@code source} for a surface of {@code minW} x {@code minH} px (the picture is
     * decoded no smaller than that). Returns null when the picture cannot be read.
     */
    static ParallaxLayers load(Context context, String source, boolean dark, int minW, int minH) {
        Bitmap picture = null;
        Bitmap mask = null;
        File pictureFile = null;
        File depthFile = null;
        try {
            if (source != null && source.startsWith(URI)) {
                Uri uri = Uri.parse(source.substring(URI.length()));
                picture = decodeUri(context, uri, minW, minH);
            } else {
                String name = source != null && source.startsWith(LOXY)
                        ? source.substring(LOXY.length()) : DEFAULT_SOURCE.substring(LOXY.length());
                String variant = loxyVariant(name, dark);
                File f = GalleryActivity.resolveFile(variant);
                picture = decodeFile(f, minW, minH);
                File depth = new File(DEPTH_DIR + "loxy_depth_" + variant);
                if (picture != null && depth.canRead()) {
                    mask = BitmapFactory.decodeFile(depth.getPath());
                    if (mask != null) depthFile = depth;
                }
                if (picture != null) pictureFile = f;
            }
            if (picture == null) return null;
            Bitmap back;
            Bitmap front = null;
            if (mask != null) {
                int[] alpha = maskAlpha(mask);
                front = cutOut(picture, alpha, mask.getWidth(), mask.getHeight());
                back = fillBehind(picture, alpha, mask.getWidth(), mask.getHeight());
            } else {
                back = picture.copy(Bitmap.Config.ARGB_8888, false);
            }
            Bitmap colors = Bitmap.createScaledBitmap(picture, 64,
                    Math.max(1, Math.round(64f * picture.getHeight() / picture.getWidth())), true);
            Bitmap hwBack = back.copy(Bitmap.Config.HARDWARE, false);
            Bitmap hwFront = front != null ? front.copy(Bitmap.Config.HARDWARE, false) : null;
            back.recycle();
            if (front != null) front.recycle();
            if (hwBack == null) return null;
            ParallaxLayers layers = new ParallaxLayers(hwBack, hwFront, colors);
            layers.pictureFile = pictureFile;
            layers.depthFile = depthFile;
            return layers;
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "Could not prepare " + source, e);
            return null;
        } finally {
            if (picture != null) picture.recycle();
            if (mask != null) mask.recycle();
        }
    }

    private static Bitmap decodeFile(File f, int minW, int minH) {
        if (f == null || !f.canRead()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = sampleSize(o.outWidth, o.outHeight, minW, minH);
        o.inJustDecodeBounds = false;
        o.inMutable = false;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private static Bitmap decodeUri(Context context, Uri uri, int minW, int minH)
            throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        o.inSampleSize = sampleSize(o.outWidth, o.outHeight, minW, minH);
        o.inJustDecodeBounds = false;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, o);
        }
    }

    /** Largest power of two that keeps the picture covering minW x minH. */
    private static int sampleSize(int w, int h, int minW, int minH) {
        int s = 1;
        if (w <= 0 || h <= 0) return 1;
        // Cover scale: the picture is drawn centre-cropped, so one side may be cropped.
        float cover = Math.max(minW / (float) w, minH / (float) h);
        while (cover * s * 2 <= 1f) s *= 2;
        return s;
    }

    /** Grayscale depth layer -> alpha 0..255 per mask pixel. */
    private static int[] maskAlpha(Bitmap mask) {
        int n = mask.getWidth() * mask.getHeight();
        int[] px = new int[n];
        mask.getPixels(px, 0, mask.getWidth(), 0, 0, mask.getWidth(), mask.getHeight());
        for (int i = 0; i < n; i++) px[i] = Color.red(px[i]);
        return px;
    }

    /** The subject: the picture with the depth layer as its alpha (scaled up, filtered). */
    private static Bitmap cutOut(Bitmap picture, int[] alpha, int mw, int mh) {
        int[] px = new int[alpha.length];
        for (int i = 0; i < px.length; i++) px[i] = alpha[i] << 24;
        Bitmap a = Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888);
        Bitmap out = Bitmap.createBitmap(picture.getWidth(), picture.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawBitmap(picture, 0, 0, null);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawBitmap(a, null, new Rect(0, 0, out.getWidth(), out.getHeight()), p);
        a.recycle();
        return out;
    }

    /**
     * The background: the picture with the (slightly grown) subject area filled from its
     * surroundings by push-pull interpolation at the depth layer's resolution.
     */
    private static Bitmap fillBehind(Bitmap picture, int[] alpha, int mw, int mh) {
        Bitmap small = Bitmap.createScaledBitmap(picture, mw, mh, true);
        int n = mw * mh;
        int[] px = new int[n];
        small.getPixels(px, 0, mw, 0, 0, mw, mh);
        if (small != picture) small.recycle();
        float[] hole = grow(alpha, mw, mh, 2);
        float[] r = new float[n];
        float[] g = new float[n];
        float[] b = new float[n];
        float[] w = new float[n];
        for (int i = 0; i < n; i++) {
            w[i] = 1f - hole[i];
            r[i] = Color.red(px[i]) * w[i];
            g[i] = Color.green(px[i]) * w[i];
            b[i] = Color.blue(px[i]) * w[i];
        }
        pushPull(r, g, b, w, mw, mh);
        for (int i = 0; i < n; i++) {
            int a = Math.round(hole[i] * 255f);
            px[i] = Color.argb(a, clamp255(r[i]), clamp255(g[i]), clamp255(b[i]));
        }
        Bitmap fill = Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888);
        Bitmap out = picture.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        c.drawBitmap(fill, null, new Rect(0, 0, out.getWidth(), out.getHeight()),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        fill.recycle();
        return out;
    }

    /** Max filter of radius {@code rad} over alpha, as 0..1. */
    private static float[] grow(int[] alpha, int w, int h, int rad) {
        float[] tmp = new float[w * h];
        float[] out = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int m = 0;
                for (int k = Math.max(0, x - rad); k <= Math.min(w - 1, x + rad); k++) {
                    m = Math.max(m, alpha[y * w + k]);
                }
                tmp[y * w + x] = m / 255f;
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float m = 0f;
                for (int k = Math.max(0, y - rad); k <= Math.min(h - 1, y + rad); k++) {
                    m = Math.max(m, tmp[k * w + x]);
                }
                out[y * w + x] = m;
            }
        }
        return out;
    }

    /**
     * Push-pull: premultiplied colours (r, g, b weighted by w) are averaged down a pyramid, then
     * each level's holes are filled from the coarser level. On return r, g, b hold plain colours.
     */
    private static void pushPull(float[] r, float[] g, float[] b, float[] w, int width,
            int height) {
        if (width <= 1 && height <= 1) {
            normalise(r, g, b, w);
            return;
        }
        int cw = Math.max(1, (width + 1) / 2);
        int ch = Math.max(1, (height + 1) / 2);
        int cn = cw * ch;
        float[] cr = new float[cn];
        float[] cg = new float[cn];
        float[] cb = new float[cn];
        float[] cwt = new float[cn];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int j = (y / 2) * cw + x / 2;
                cr[j] += r[i];
                cg[j] += g[i];
                cb[j] += b[i];
                cwt[j] += w[i];
            }
        }
        // Coarse level stays premultiplied with its weight capped at 1.
        for (int j = 0; j < cn; j++) {
            if (cwt[j] > 1f) {
                float k = 1f / cwt[j];
                cr[j] *= k;
                cg[j] *= k;
                cb[j] *= k;
                cwt[j] = 1f;
            }
        }
        pushPull(cr, cg, cb, cwt, cw, ch); // cr.. now plain colours of the coarse level
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int j = (y / 2) * cw + x / 2;
                float known = Math.min(1f, w[i]);
                float pr = w[i] > 0f ? r[i] / w[i] : 0f;
                float pg = w[i] > 0f ? g[i] / w[i] : 0f;
                float pb = w[i] > 0f ? b[i] / w[i] : 0f;
                r[i] = pr * known + cr[j] * (1f - known);
                g[i] = pg * known + cg[j] * (1f - known);
                b[i] = pb * known + cb[j] * (1f - known);
            }
        }
    }

    private static void normalise(float[] r, float[] g, float[] b, float[] w) {
        for (int i = 0; i < r.length; i++) {
            if (w[i] > 0f) {
                r[i] /= w[i];
                g[i] /= w[i];
                b[i] /= w[i];
            }
        }
    }

    private static int clamp255(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}
