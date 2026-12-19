/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

/**
 * Subject layer of the lock screen wallpaper for the glass clock's depth effect (user decision
 * 23 Oct: the clock passes behind the objects of the picture, as on iOS).
 *
 * <p>For a Loxy wallpaper the pre-made layer of that picture is used
 * (/product/media/wallpaper/loxy/depth/loxy_depth_&lt;name&gt;). For any other picture the MediaPipe
 * DeepLab-v3 model finds the people, animals, vehicles and furniture in it (everything that is
 * not "background"). The layer is a grayscale PNG in picture coordinates (255 = in front of the
 * clock), served to SystemUI by {@link DepthProvider}; {@link #KEY_VERSION} changes whenever it
 * changes.
 */
final class DepthMaskController {
    private static final String TAG = "LoxyDepth";
    /** Bumped (wall time) whenever the layer changes; the clock reloads it. */
    static final String KEY_VERSION = "loxy_depth_version";
    /** 1 (default) = depth effect on. */
    static final String KEY_ENABLED = "loxy_clock_depth";
    /** Id and name of a Loxy picture set on the lock screen alone (Settings writes them). */
    static final String LOCK_WALL_ID = "loxy_wall_lock_id";
    static final String LOCK_WALL_NAME = "loxy_wall_lock_name";
    private static final String MODEL = "/product/etc/loxy/deeplab_v3.tflite";
    /** U²-Netp in LXM1 (items 143 / 187): the main path, DeepLab only if it cannot run. */
    private static final String NET_MODEL = "/product/etc/loxy/loxy_derinlik.lxm";
    private static final int NET_W = 160;
    private static final String LOXY_DEPTH_DIR = "/product/media/wallpaper/loxy/depth/";
    private static final String FILE = "depth_lock.png";
    /** Longest side of the stored layer for a photo. */
    private static final int MAX_SIDE = 512;

    private final Context mContext;
    private final Handler mWorker;
    private final ContentResolver mResolver;
    private final Runnable mCompute = this::compute;

    DepthMaskController(Context context, Handler worker) {
        mContext = context;
        mWorker = worker;
        mResolver = context.getContentResolver();
    }

    static File maskFile(Context context) {
        return new File(context.createDeviceProtectedStorageContext().getFilesDir(), FILE);
    }

    void start() {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        wm.addOnColorsChangedListener((colors, which) -> schedule(), mWorker);
        ContentObserver o = new ContentObserver(mWorker) {
            @Override
            public void onChange(boolean selfChange) {
                schedule();
            }
        };
        for (String k : new String[] {KEY_ENABLED, LOCK_WALL_NAME, ThemeController.WALL_APPLIED}) {
            mResolver.registerContentObserver(Settings.Secure.getUriFor(k), false, o,
                    UserHandle.USER_ALL);
        }
        schedule();
    }

    private void schedule() {
        mWorker.removeCallbacks(mCompute);
        // Wallpaper changes come in bursts (home + lock, colours): wait for the last one.
        mWorker.postDelayed(mCompute, 1500);
    }

    private void compute() {
        Bitmap mask = null;
        try {
            if (LoxyKeys.getInt(mResolver, KEY_ENABLED, 1) != 0) {
                mask = loxyLayer();
                if (mask == null) {
                    Bitmap picture = lockPicture();
                    if (picture != null) {
                        try {
                            // null here = no clear subject / it would hide the clock: no depth (not DeepLab)
                            mask = network(picture);
                        } catch (Throwable t) {
                            Log.w(TAG, "Depth network unavailable, DeepLab instead", t);
                            mask = segment(picture);
                        }
                        picture.recycle();
                    }
                }
            }
            save(mask);
        } catch (Throwable t) {
            // Never crash the persistent process over an optional effect.
            Log.w(TAG, "Depth layer failed", t);
            save(null);
        } finally {
            if (mask != null) mask.recycle();
        }
        Settings.Secure.putLong(mResolver, KEY_VERSION, System.currentTimeMillis());
    }

    /** The pre-made layer when the lock wallpaper is the Loxy wallpaper LoxyServices set. */
    private Bitmap loxyLayer() {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        int lockId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK);
        int systemId = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
        // The Loxy picture on the lock screen: set by the theme (home + lock pair) or by
        // Settings > Duvar kağıtları (LOCK_WALL_ID / LOCK_WALL_NAME, any target). Both ids are
        // tried: begonia keeps a lock "fallback" record (id > 0) while the home picture is on
        // both screens (11 Nov).
        String variant = null;
        if (lockId > 0 && lockId == Settings.Secure.getInt(mResolver, LOCK_WALL_ID, -1)) {
            variant = Settings.Secure.getString(mResolver, LOCK_WALL_NAME);
        }
        if ((variant == null || variant.isEmpty()) && systemId > 0
                && systemId == Settings.Secure.getInt(mResolver, ThemeController.WALL_ID, -1)) {
            variant = Settings.Secure.getString(mResolver, ThemeController.WALL_APPLIED);
        }
        if (variant == null || variant.isEmpty()) return null;
        String name = variant.startsWith("loxy_wall_")
                ? variant.substring("loxy_wall_".length()) : variant;
        if (name.endsWith(".jpg")) name = name.substring(0, name.length() - 4);
        // vendor/loxy Android.bp installs every layer under its module name
        // (prebuilt_media "loxy_depth_<picture>", without a file extension).
        File f = new File(LOXY_DEPTH_DIR + "loxy_depth_" + name);
        if (!f.canRead()) {
            Log.w(TAG, "No depth layer for the Loxy picture " + name);
            return null;
        }
        return BitmapFactory.decodeFile(f.getPath());
    }

    private Bitmap lockPicture() {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        // A lock-only picture if there is one, else the home picture (see loxyLayer).
        Bitmap lock = wm.getBitmapAsUser(UserHandle.myUserId(), false,
                WallpaperManager.FLAG_LOCK, false);
        return lock != null ? lock : wm.getBitmapAsUser(UserHandle.myUserId(), false,
                WallpaperManager.FLAG_SYSTEM, true);
    }

    /**
     * Items 143 / 187 (16 Dec): the subject of ANY photo with the on-device U²-Netp (LoxyDerinlikAgi, the same
     * network and the same steps as Stüdyo's DerinlikAlgoritmasi, note 72). DeepLab knew 21 classes only (people,
     * pets, cars...): a landscape, a flower, a building or a mountain had no subject, so the clock never went behind
     * anything ("derinlik efekti hâlâ yok"). Input 160 px wide in the photo's own proportions, ImageNet mean/std;
     * the output goes to the layer's size, its edges follow the photo (guided filter on the brightness), then a soft
     * threshold. No subject (under 1.5 % of the photo) or a subject covering most of the clock's place (over 62 %):
     * null, no depth, as iOS does. Throws when the network cannot run (the caller uses DeepLab then).
     */
    private Bitmap network(Bitmap picture) throws Exception {
        com.loxy.common.LoxyDerinlikAgi net;
        try (FileInputStream in = new FileInputStream(NET_MODEL)) {
            net = com.loxy.common.LoxyDerinlikAgi.yukle(in);
        }
        int pw = picture.getWidth();
        int ph = picture.getHeight();
        final int sw = NET_W;
        final int sh = Math.max(NET_W, Math.min(NET_W * 3, Math.round(NET_W * ph / (float) pw / 16f) * 16));
        Bitmap small = Bitmap.createScaledBitmap(picture, sw, sh, true);
        int[] px = new int[sw * sh];
        small.getPixels(px, 0, sw, 0, 0, sw, sh);
        if (small != picture) small.recycle();
        int max = 1;
        for (int v : px) max = Math.max(max, Math.max((v >> 16) & 255, Math.max((v >> 8) & 255, v & 255)));
        final int n = sw * sh;
        float[] x = new float[3 * n];
        float div = 1f / max;
        for (int i = 0; i < n; i++) {
            x[i] = (((px[i] >> 16) & 255) * div - 0.485f) / 0.229f;
            x[n + i] = (((px[i] >> 8) & 255) * div - 0.456f) / 0.224f;
            x[2 * n + i] = ((px[i] & 255) * div - 0.406f) / 0.225f;
        }
        float[] prob = net.calistir(x, sh, sw, Math.max(2, Runtime.getRuntime().availableProcessors()));
        // the stored layer: the picture's proportions, longest side MAX_SIDE (as the DeepLab layer)
        float k = MAX_SIDE / (float) Math.max(pw, ph);
        int mw = Math.max(16, Math.round(pw * k));
        int mh = Math.max(16, Math.round(ph * k));
        float[] alpha = scale(prob, sw, sh, mw, mh);
        Bitmap g = Bitmap.createScaledBitmap(picture, mw, mh, true);
        int[] gp = new int[mw * mh];
        g.getPixels(gp, 0, mw, 0, 0, mw, mh);
        if (g != picture) g.recycle();
        float[] bright = new float[mw * mh];
        for (int i = 0; i < gp.length; i++) {
            bright[i] = (0.299f * ((gp[i] >> 16) & 255) + 0.587f * ((gp[i] >> 8) & 255) + 0.114f * (gp[i] & 255))
                    / 255f;
        }
        alpha = guided(bright, alpha, mw, mh, Math.max(2, mw / 80), 1e-3f);
        int area = 0;
        for (int i = 0; i < alpha.length; i++) {
            float a = Math.max(0f, Math.min(1f, (alpha[i] - 0.25f) / 0.5f));
            alpha[i] = a * a * (3 - 2 * a);
            if (alpha[i] > 0.5f) area++;
        }
        if (area < alpha.length * 0.015f) return null; // no clear subject
        // the clock's place on the screen (the lock screen shows the picture centre-cropped to the screen)
        android.util.DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        float screen = Math.min(dm.widthPixels, dm.heightPixels) / (float) Math.max(dm.widthPixels, dm.heightPixels);
        float vw = Math.min(mw, mh * screen);
        float off = (mw - vw) / 2f;
        int y0 = Math.round(mh * 0.12f);
        int y1 = Math.round(mh * 0.30f);
        int x0 = Math.round(off + vw * 0.12f);
        int x1 = Math.round(off + vw * 0.88f);
        int covered = 0;
        int total = 0;
        for (int y = y0; y < y1; y++) {
            for (int xx = x0; xx < x1; xx++) {
                total++;
                if (alpha[y * mw + xx] > 0.5f) covered++;
            }
        }
        if (total > 0 && covered / (float) total >= 0.62f) return null; // it would hide the clock
        int[] out = new int[mw * mh];
        for (int i = 0; i < out.length; i++) {
            int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha[i])));
            out[i] = Color.argb(255, a, a, a);
        }
        return Bitmap.createBitmap(out, mw, mh, Bitmap.Config.ARGB_8888);
    }

    /** Bilinear scaling of one plane (half-pixel centres). */
    private static float[] scale(float[] a, int w, int h, int ow, int oh) {
        float[] d = new float[ow * oh];
        float sx = w / (float) ow;
        float sy = h / (float) oh;
        for (int y = 0; y < oh; y++) {
            float fy = Math.max(0f, (y + 0.5f) * sy - 0.5f);
            int y0 = Math.min((int) fy, h - 1);
            int y1 = Math.min(y0 + 1, h - 1);
            float ty = fy - y0;
            for (int x = 0; x < ow; x++) {
                float fx = Math.max(0f, (x + 0.5f) * sx - 0.5f);
                int x0 = Math.min((int) fx, w - 1);
                int x1 = Math.min(x0 + 1, w - 1);
                float tx = fx - x0;
                float u = a[y0 * w + x0] * (1 - tx) + a[y0 * w + x1] * tx;
                float v = a[y1 * w + x0] * (1 - tx) + a[y1 * w + x1] * tx;
                d[y * ow + x] = u * (1 - ty) + v * ty;
            }
        }
        return d;
    }

    /** He et al.'s guided filter (grey guide): the mask's edges snap to the photo's own edges (hair, leaves). */
    private static float[] guided(float[] I, float[] p, int w, int h, int r, float eps) {
        int n = w * h;
        float[] ip = new float[n];
        float[] ii = new float[n];
        for (int i = 0; i < n; i++) {
            ip[i] = I[i] * p[i];
            ii[i] = I[i] * I[i];
        }
        float[] mI = box(I, w, h, r);
        float[] mP = box(p, w, h, r);
        float[] mIP = box(ip, w, h, r);
        float[] mII = box(ii, w, h, r);
        float[] a = new float[n];
        float[] b = new float[n];
        for (int i = 0; i < n; i++) {
            float v = mII[i] - mI[i] * mI[i];
            a[i] = (mIP[i] - mI[i] * mP[i]) / (v + eps);
            b[i] = mP[i] - a[i] * mI[i];
        }
        float[] ma = box(a, w, h, r);
        float[] mb = box(b, w, h, r);
        float[] q = new float[n];
        for (int i = 0; i < n; i++) q[i] = ma[i] * I[i] + mb[i];
        return q;
    }

    /** A (2r+1)² box mean with separable running sums; the edges average over what is inside. */
    private static float[] box(float[] a, int w, int h, int r) {
        float[] t = new float[w * h];
        for (int y = 0; y < h; y++) {
            int o = y * w;
            float s = 0;
            int c = 0;
            for (int x = 0; x <= Math.min(r, w - 1); x++) {
                s += a[o + x];
                c++;
            }
            for (int x = 0; x < w; x++) {
                t[o + x] = s / c;
                int in = x + r + 1;
                int out = x - r;
                if (in < w) {
                    s += a[o + in];
                    c++;
                }
                if (out >= 0) {
                    s -= a[o + out];
                    c--;
                }
            }
        }
        float[] d = new float[w * h];
        for (int x = 0; x < w; x++) {
            float s = 0;
            int c = 0;
            for (int y = 0; y <= Math.min(r, h - 1); y++) {
                s += t[y * w + x];
                c++;
            }
            for (int y = 0; y < h; y++) {
                d[y * w + x] = s / c;
                int in = y + r + 1;
                int out = y - r;
                if (in < h) {
                    s += t[in * w + x];
                    c++;
                }
                if (out >= 0) {
                    s -= t[out * w + x];
                    c--;
                }
            }
        }
        return d;
    }

    /** DeepLab-v3: every pixel whose best class is not "background" (class 0). */
    private Bitmap segment(Bitmap picture) throws Exception {
        MappedByteBuffer model;
        try (FileInputStream in = new FileInputStream(MODEL);
                FileChannel ch = in.getChannel()) {
            model = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
        }
        Interpreter tfl = new Interpreter(model);
        try {
            int[] inShape = tfl.getInputTensor(0).shape(); // [1, H, W, 3]
            int ih = inShape[1], iw = inShape[2];
            boolean inFloat = tfl.getInputTensor(0).dataType() == DataType.FLOAT32;
            Bitmap small = Bitmap.createScaledBitmap(picture, iw, ih, true);
            int[] px = new int[iw * ih];
            small.getPixels(px, 0, iw, 0, 0, iw, ih);
            if (small != picture) small.recycle();
            ByteBuffer input = ByteBuffer.allocateDirect(iw * ih * 3 * (inFloat ? 4 : 1))
                    .order(ByteOrder.nativeOrder());
            for (int c : px) {
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                if (inFloat) {
                    input.putFloat(r / 127.5f - 1f);
                    input.putFloat(g / 127.5f - 1f);
                    input.putFloat(b / 127.5f - 1f);
                } else {
                    input.put((byte) r).put((byte) g).put((byte) b);
                }
            }
            input.rewind();
            int[] outShape = tfl.getOutputTensor(0).shape(); // [1, H, W, classes]
            int oh = outShape[1], ow = outShape[2];
            int classes = outShape.length > 3 ? outShape[3] : 1;
            boolean outFloat = tfl.getOutputTensor(0).dataType() == DataType.FLOAT32;
            ByteBuffer output = ByteBuffer.allocateDirect(oh * ow * classes * (outFloat ? 4 : 1))
                    .order(ByteOrder.nativeOrder());
            tfl.run(input, output);
            output.rewind();
            int[] alpha = new int[ow * oh];
            int found = 0;
            for (int i = 0; i < ow * oh; i++) {
                int best = 0;
                float bestV = -Float.MAX_VALUE;
                for (int k = 0; k < classes; k++) {
                    float v = outFloat ? output.getFloat() : (output.get() & 0xFF);
                    if (v > bestV) {
                        bestV = v;
                        best = k;
                    }
                }
                boolean front = classes > 1 ? best != 0 : bestV > 0.5f;
                if (front) found++;
                int a = front ? 255 : 0;
                alpha[i] = Color.argb(255, a, a, a);
            }
            if (found < ow * oh / 200) return null; // nothing in the picture
            Bitmap mask = Bitmap.createBitmap(alpha, ow, oh, Bitmap.Config.ARGB_8888);
            // Back to the picture's aspect ratio (the model input was square), smooth edges.
            float k = MAX_SIDE / (float) Math.max(picture.getWidth(), picture.getHeight());
            int mw = Math.max(1, Math.round(picture.getWidth() * k));
            int mh = Math.max(1, Math.round(picture.getHeight() * k));
            Bitmap scaled = Bitmap.createScaledBitmap(mask, mw, mh, true);
            if (scaled != mask) mask.recycle();
            return scaled;
        } finally {
            tfl.close();
        }
    }

    private void save(Bitmap mask) {
        File f = maskFile(mContext);
        if (mask == null) {
            if (f.exists() && !f.delete()) Log.w(TAG, "Could not delete " + f);
            return;
        }
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            mask.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            Log.w(TAG, "Could not write the depth layer", e);
            return;
        }
        if (!tmp.renameTo(f)) Log.w(TAG, "Could not move the depth layer into place");
    }
}
