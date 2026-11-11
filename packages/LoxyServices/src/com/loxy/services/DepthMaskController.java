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
                        mask = segment(picture);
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
