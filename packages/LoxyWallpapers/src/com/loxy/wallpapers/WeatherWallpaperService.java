/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.provider.Settings;
import android.service.wallpaper.WallpaperService;
import android.view.Choreographer;
import android.view.SurfaceHolder;

import java.io.InputStream;
import java.util.Random;

/**
 * Photo + weather wallpaper. Rain / snow fall over the chosen photo and land on
 * the objects in it: a per-column "ground" height is estimated once from the
 * image (first strong edge from the top in the lower 85%), so drops splash on
 * roofs, heads or hills instead of falling through them. Fog drifts on top.
 * Effect chosen in Settings > Loxy UI > Wallpapers (loxy_wall_effect).
 */
public class WeatherWallpaperService extends WallpaperService {
    @Override
    public Engine onCreateEngine() {
        return new WeatherEngine();
    }

    private class WeatherEngine extends Engine implements Choreographer.FrameCallback {
        private static final int COLS = 96;
        private static final int DROPS = 160;

        private Bitmap mPhoto;
        private final Rect mDst = new Rect();
        private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint mDropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] mGround = new float[COLS]; // 0..1 of height
        private final float[] mX = new float[DROPS], mY = new float[DROPS], mV = new float[DROPS];
        private final float[] mSplash = new float[DROPS];
        private final Random mRandom = new Random(42);
        private int mWidth, mHeight;
        private boolean mVisible;
        private long mLast;
        private String mEffect = "rain";

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            loadPhoto();
            mDropPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        private void loadPhoto() {
            String uri = GalleryActivity.Prefs.get(WeatherWallpaperService.this)
                    .getString(GalleryActivity.Prefs.PHOTO, null);
            try {
                if (uri != null) {
                    try (InputStream in = getContentResolver().openInputStream(Uri.parse(uri))) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 2;
                        mPhoto = BitmapFactory.decodeStream(in, null, o);
                    }
                }
            } catch (Exception ignored) {
                mPhoto = null;
            }
            if (mPhoto == null) {
                java.io.File fallback = GalleryActivity.resolveFile("pair02_fluid_void_dark");
                if (fallback != null && fallback.canRead()) {
                    mPhoto = BitmapFactory.decodeFile(fallback.getPath());
                }
            }
            computeGround();
        }

        /** Estimate where falling drops hit something, per image column. */
        private void computeGround() {
            for (int i = 0; i < COLS; i++) mGround[i] = 1f;
            if (mPhoto == null) return;
            int sw = COLS, sh = 160;
            Bitmap small = Bitmap.createScaledBitmap(mPhoto, sw, sh, true);
            int[] px = new int[sw * sh];
            small.getPixels(px, 0, sw, 0, 0, sw, sh);
            for (int x = 0; x < sw; x++) {
                for (int y = (int) (sh * 0.15f); y < sh - 1; y++) {
                    float a = lum(px[y * sw + x]);
                    float b = lum(px[(y + 1) * sw + x]);
                    if (Math.abs(a - b) > 0.18f) {
                        mGround[x] = y / (float) sh;
                        break;
                    }
                }
            }
            small.recycle();
        }

        private float lum(int c) {
            return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            mWidth = width;
            mHeight = height;
            for (int i = 0; i < DROPS; i++) respawn(i, true);
            fitPhoto();
            draw(0f);
        }

        private void fitPhoto() {
            if (mPhoto == null) return;
            float s = Math.max(mWidth / (float) mPhoto.getWidth(), mHeight / (float) mPhoto.getHeight());
            int w = Math.round(mPhoto.getWidth() * s), h = Math.round(mPhoto.getHeight() * s);
            mDst.set((mWidth - w) / 2, (mHeight - h) / 2, (mWidth + w) / 2, (mHeight + h) / 2);
        }

        private void respawn(int i, boolean anywhere) {
            mX[i] = mRandom.nextFloat() * mWidth;
            mY[i] = anywhere ? mRandom.nextFloat() * mHeight : -mRandom.nextFloat() * mHeight * 0.3f;
            mV[i] = 0.6f + mRandom.nextFloat() * 0.6f;
            mSplash[i] = 0f;
        }

        private float groundAt(float x) {
            float g = mHeight;
            if (mDst.width() > 0) {
                int col = (int) ((x - mDst.left) / mDst.width() * COLS);
                col = Math.max(0, Math.min(COLS - 1, col));
                g = mDst.top + mGround[col] * mDst.height();
            }
            // 3D Crystal facet collision bounds:
            float cx = mWidth / 2f;
            float cy = mHeight * 0.46f;
            float cw = mWidth * 0.28f;
            float ch = mWidth * 0.36f;
            float dx = Math.abs(x - cx);
            if (dx < cw) {
                // Top facet slopes from apex (cx, cy - ch) to shoulder/girdle (cx ± cw, cy)
                float facetY = (cy - ch) + (ch * (dx / cw));
                if (facetY < g) {
                    g = facetY;
                }
            }
            return g;
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            mVisible = visible;
            mEffect = Settings.Secure.getString(getContentResolver(), "loxy_wall_effect");
            if (mEffect == null || mEffect.isEmpty()) mEffect = "rain";
            mLast = 0;
            if (visible) Choreographer.getInstance().postFrameCallback(this);
            else Choreographer.getInstance().removeFrameCallback(this);
        }

        @Override
        public void onDestroy() {
            Choreographer.getInstance().removeFrameCallback(this);
            super.onDestroy();
        }

        @Override
        public void doFrame(long now) {
            if (!mVisible) return;
            float dt = mLast == 0 ? 1f / 60f : Math.min(1f / 30f, (now - mLast) / 1e9f);
            mLast = now;
            draw(dt);
            int tier = Settings.Secure.getInt(getContentResolver(), "loxy_quality_tier", 0);
            if (tier < 3 && !"none".equals(mEffect)) {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        private void draw(float dt) {
            if (mWidth <= 0) return;
            SurfaceHolder h = getSurfaceHolder();
            Canvas c = null;
            try {
                c = h.lockHardwareCanvas();
                c.drawColor(Color.BLACK);
                if (mPhoto != null) c.drawBitmap(mPhoto, null, mDst, mBitmapPaint);
                float d = getResources().getDisplayMetrics().density;
                switch (mEffect) {
                    case "snow": stepSnow(c, dt, d); break;
                    case "fog": drawFog(c, d); break;
                    case "none": break;
                    default: stepRain(c, dt, d); break;
                }
            } catch (RuntimeException ignored) {
                // surface gone
            } finally {
                if (c != null) h.unlockCanvasAndPost(c);
            }
        }

        private void stepRain(Canvas c, float dt, float d) {
            mDropPaint.setStrokeWidth(1.3f * d);
            for (int i = 0; i < DROPS; i++) {
                if (mSplash[i] > 0f) {
                    mSplash[i] -= dt * 4f;
                    mDropPaint.setColor(Color.argb((int) (160 * Math.max(0, mSplash[i])), 220, 230, 255));
                    float r = (1f - mSplash[i]) * 7 * d;
                    c.drawLine(mX[i] - r, mY[i], mX[i] + r, mY[i] - r * 0.6f, mDropPaint);
                    if (mSplash[i] <= 0f) respawn(i, false);
                    continue;
                }
                mY[i] += mV[i] * 1400 * d * dt / 3f;
                mX[i] -= 40 * d * dt / 3f;
                if (mY[i] >= groundAt(mX[i])) {
                    mY[i] = groundAt(mX[i]);
                    mSplash[i] = 1f;
                    continue;
                }
                mDropPaint.setColor(Color.argb(150, 210, 225, 255));
                c.drawLine(mX[i], mY[i], mX[i] + 3 * d, mY[i] - 18 * d * mV[i], mDropPaint);
            }
        }

        private void stepSnow(Canvas c, float dt, float d) {
            mDropPaint.setColor(Color.argb(220, 255, 255, 255));
            for (int i = 0; i < DROPS; i++) {
                if (mSplash[i] > 0f) { // resting flake melts away
                    mSplash[i] -= dt * 0.5f;
                    c.drawCircle(mX[i], mY[i], 2.2f * d * mSplash[i], mDropPaint);
                    if (mSplash[i] <= 0f) respawn(i, false);
                    continue;
                }
                mY[i] += mV[i] * 90 * d * dt;
                mX[i] += (float) Math.sin((mY[i] + i * 37) / (40 * d)) * 20 * d * dt;
                if (mY[i] >= groundAt(mX[i])) {
                    mY[i] = groundAt(mX[i]);
                    mSplash[i] = 1f;
                }
                c.drawCircle(mX[i], mY[i], 2.2f * d, mDropPaint);
            }
        }

        private void drawFog(Canvas c, float d) {
            long t = System.nanoTime() / 1_000_000L;
            for (int i = 0; i < 5; i++) {
                float y = mHeight * (0.35f + i * 0.12f);
                float x = (float) ((t * (0.02 + i * 0.01)) % (mWidth * 2)) - mWidth * 0.5f;
                mDropPaint.setColor(Color.argb(28, 230, 230, 235));
                c.drawOval(x - mWidth * 0.7f, y - 60 * d, x + mWidth * 0.7f, y + 60 * d, mDropPaint);
            }
        }
    }
}
