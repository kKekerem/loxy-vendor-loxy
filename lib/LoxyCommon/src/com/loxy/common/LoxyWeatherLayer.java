/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.util.Random;

/**
 * Weather drawn over a wallpaper (loxy_wall_effect: "rain" | "snow" | "fog" | "none").
 *
 * <p>Rain and snow land on the objects in the picture: a per-column "ground" height is
 * estimated once from the image (the first edge in the lower half below which the picture is
 * clearly darker and not sky blue), so drops splash on roofs, heads or hills instead of falling
 * through them, and not on clouds (12 Nov night: drops stopped on cloud edges in mid air). Fog
 * drifts on top. Used by
 * SystemUI's ImageWallpaper (any still wallpaper, home and lock screen) and by the Loxy photo +
 * weather live wallpaper.
 *
 * <p>Rain (user, 12 Nov: "with the rain on it turns into lines") falls in three depth layers.
 * Far drops are many, thin, faint and slow; near drops are few, wider, brighter and fast. Each
 * drop is a soft motion streak, not a stroke. It fades from a transparent tail to its head and
 * from its centre line to its edges. The streak is one small texture drawn scaled, so the GPU
 * batches all drops. A streak is as long as the drop travels in one frame at 30 fps, so the fall
 * reads as continuous. Near and middle drops leave a small soft mark that fades where they land
 * (a stroked ring floating on the picture looked like a fault).
 */
public final class LoxyWeatherLayer {
    public static final String KEY = "loxy_wall_effect";
    public static final String NONE = "none";
    public static final String RAIN = "rain";
    public static final String SNOW = "snow";
    public static final String FOG = "fog";

    private static final int COLS = 96;
    private static final int SNOW_DROPS = 160;

    // Rain layers: far, middle, near.
    private static final int[] RAIN_COUNT = {120, 70, 26};
    /** Streak width (dp). */
    private static final float[] RAIN_WIDTH = {1.1f, 1.6f, 2.4f};
    /** Streak length (dp): the distance a drop falls in one 30 fps frame. */
    private static final float[] RAIN_LENGTH = {12f, 20f, 30f};
    /** Fall speed (dp / s). */
    private static final float[] RAIN_SPEED = {380f, 600f, 900f};
    /** Streak opacity (0..255) at its head. */
    private static final int[] RAIN_ALPHA = {70, 105, 140};
    /** Horizontal drift per unit of fall (light wind to the left). */
    private static final float WIND = 0.09f;
    private static final int RAIN_DROPS = RAIN_COUNT[0] + RAIN_COUNT[1] + RAIN_COUNT[2];
    private static final int DROPS = Math.max(SNOW_DROPS, RAIN_DROPS);

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStreakPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF mDst = new RectF();
    private Bitmap mStreak;
    private final float[] mGround = new float[COLS]; // 0..1 of the picture height
    private final float[] mX = new float[DROPS], mY = new float[DROPS], mV = new float[DROPS];
    private final float[] mSplash = new float[DROPS];
    private final int[] mLayer = new int[DROPS];
    private final Random mRandom = new Random(42);
    private final Rect mPicture = new Rect();
    private int mWidth, mHeight;
    private String mEffect = NONE;
    private float mTime;

    public LoxyWeatherLayer(float density) {
        mDensity = density;
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < COLS; i++) mGround[i] = 1f;
        int i = 0;
        for (int layer = 0; layer < RAIN_COUNT.length; layer++) {
            for (int n = 0; n < RAIN_COUNT[layer]; n++) mLayer[i++] = layer;
        }
    }

    /** True when {@code effect} draws anything. */
    public static boolean isActive(String effect) {
        return RAIN.equals(effect) || SNOW.equals(effect) || FOG.equals(effect);
    }

    public void setEffect(String effect) {
        mEffect = isActive(effect) ? effect : NONE;
    }

    public String getEffect() {
        return mEffect;
    }

    /** Surface size; respawns the particles. */
    public void setSize(int width, int height) {
        if (width == mWidth && height == mHeight) return;
        mWidth = width;
        mHeight = height;
        for (int i = 0; i < DROPS; i++) respawn(i, true);
    }

    /**
     * The picture the weather falls on and where it is drawn ({@code dst}). The picture is only
     * read here (scaled down once), it is not kept.
     */
    public void setPicture(Bitmap picture, Rect dst) {
        mPicture.set(dst);
        for (int i = 0; i < COLS; i++) mGround[i] = 1f;
        if (picture == null || picture.isRecycled()) return;
        final int sw = COLS, sh = 160;
        Bitmap small = Bitmap.createScaledBitmap(picture, sw, sh, true);
        int[] px = new int[sw * sh];
        small.getPixels(px, 0, sw, 0, 0, sw, sh);
        final float[] raw = new float[sw];
        for (int x = 0; x < sw; x++) {
            raw[x] = 1f;
            for (int y = (int) (sh * 0.5f); y < sh - BAND - 1; y++) {
                float above = bandLum(px, sw, x, y - BAND, y);
                float below = bandLum(px, sw, x, y + 1, y + 1 + BAND);
                if (above - below > 0.15f && !skyBlue(px, sw, x, y + 1, y + 1 + BAND)) {
                    raw[x] = y / (float) sh;
                    break;
                }
            }
        }
        // A lone column is noise: each column takes the median of itself and its neighbours.
        final float[] win = new float[5];
        for (int x = 0; x < sw; x++) {
            for (int k = -2; k <= 2; k++) win[k + 2] = raw[Math.max(0, Math.min(sw - 1, x + k))];
            java.util.Arrays.sort(win);
            mGround[x] = win[2];
        }
        if (small != picture) small.recycle();
    }

    /** Advances the particles by {@code dt} seconds and draws them. */
    public void draw(Canvas c, float dt) {
        if (mWidth <= 0 || mHeight <= 0) return;
        mTime += dt;
        switch (mEffect) {
            case RAIN: stepRain(c, dt); break;
            case SNOW: stepSnow(c, dt); break;
            case FOG: drawFog(c); break;
            default: break;
        }
    }

    /** Rows of the edge bands of the ground search (of 160). */
    private static final int BAND = 4;

    /** Mean luminance of column {@code x}, rows [{@code from}, {@code to}). */
    private static float bandLum(int[] px, int sw, int x, int from, int to) {
        float sum = 0f;
        int n = 0;
        for (int y = Math.max(0, from); y < to; y++) {
            sum += lum(px[y * sw + x]);
            n++;
        }
        return n == 0 ? 0f : sum / n;
    }

    /** Whether column {@code x}, rows [{@code from}, {@code to}), is still blue sky. */
    private static boolean skyBlue(int[] px, int sw, int x, int from, int to) {
        float r = 0f, g = 0f, b = 0f;
        int n = 0;
        for (int y = Math.max(0, from); y < to; y++) {
            int c = px[y * sw + x];
            r += Color.red(c);
            g += Color.green(c);
            b += Color.blue(c);
            n++;
        }
        if (n == 0) return false;
        r /= n * 255f;
        g /= n * 255f;
        b /= n * 255f;
        return b > r + 0.12f && b > g + 0.02f;
    }

    private static float lum(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    private void respawn(int i, boolean anywhere) {
        mX[i] = mRandom.nextFloat() * mWidth * (1f + WIND) ;
        mY[i] = anywhere ? mRandom.nextFloat() * mHeight : -mRandom.nextFloat() * mHeight * 0.3f;
        mV[i] = 0.85f + mRandom.nextFloat() * 0.3f;
        mSplash[i] = 0f;
    }

    private float groundAt(float x) {
        if (mPicture.width() <= 0) return mHeight;
        int col = (int) ((x - mPicture.left) / mPicture.width() * COLS);
        col = Math.max(0, Math.min(COLS - 1, col));
        return mPicture.top + mGround[col] * mPicture.height();
    }

    /**
     * Soft streak texture, white: alpha rises from the tail (top) to the head (bottom) and falls
     * off from the centre line to the edges. Drawn scaled to every drop's width and length.
     */
    private Bitmap streak() {
        if (mStreak != null) return mStreak;
        final int w = 16, h = 96;
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            float t = y / (h - 1f);
            // Tail to head, then a short rounded head.
            float along = (float) Math.pow(t, 1.8f);
            if (t > 0.9f) along *= 1f - (t - 0.9f) / 0.1f * 0.7f;
            for (int x = 0; x < w; x++) {
                float u = ((x + 0.5f) / w) * 2f - 1f;
                float across = (float) Math.exp(-u * u * 5f);
                int a = Math.round(255f * along * across);
                px[y * w + x] = Color.argb(Math.max(0, Math.min(255, a)), 255, 255, 255);
            }
        }
        mStreak = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        return mStreak;
    }

    private void stepRain(Canvas c, float dt) {
        final float d = mDensity;
        final Bitmap streak = streak();
        // Shear so that a streak drawn upright lies along the fall direction (down and left).
        c.save();
        c.skew(-WIND, 0f);
        for (int layer = 0; layer < RAIN_COUNT.length; layer++) {
            final float w = RAIN_WIDTH[layer] * d;
            final float len = RAIN_LENGTH[layer] * d;
            final float speed = RAIN_SPEED[layer] * d;
            mStreakPaint.setAlpha(RAIN_ALPHA[layer]);
            for (int i = 0; i < RAIN_DROPS; i++) {
                if (mLayer[i] != layer || mSplash[i] > 0f) continue;
                float fall = speed * mV[i] * dt;
                mY[i] += fall;
                mX[i] -= fall * WIND;
                float g = groundAt(mX[i]);
                if (mY[i] >= g) {
                    mY[i] = g;
                    if (layer == 0) {
                        respawn(i, false); // far drops vanish behind the objects
                    } else {
                        mSplash[i] = 1f;
                    }
                    continue;
                }
                if (mY[i] < -len || mX[i] < -len) {
                    if (mX[i] < -len) respawn(i, false);
                    continue;
                }
                // Undo the shear for the position: (x, y) is where the head lands on screen.
                float sx = mX[i] + WIND * mY[i];
                float l = len * mV[i];
                mDst.set(sx - w / 2f, mY[i] - l, sx + w / 2f, mY[i]);
                c.drawBitmap(streak, null, mDst, mStreakPaint);
            }
        }
        c.restore();

        // Landing marks (middle and near drops): a small soft drop that spreads a little and
        // fades, drawn as two filled ellipses (a faint halo and a brighter core).
        mPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < RAIN_DROPS; i++) {
            if (mSplash[i] <= 0f) continue;
            mSplash[i] -= dt * 4f;
            float s = Math.max(0f, mSplash[i]);
            int layer = mLayer[i];
            float rx = (0.6f + 0.4f * (1f - s)) * (layer == 2 ? 3f : 2f) * d;
            int a = Math.round((layer == 2 ? 70 : 45) * s);
            mPaint.setColor(Color.argb(a / 3, 235, 240, 255));
            c.drawOval(mX[i] - rx * 1.6f, mY[i] - rx * 0.7f, mX[i] + rx * 1.6f,
                    mY[i] + rx * 0.7f, mPaint);
            mPaint.setColor(Color.argb(a, 240, 244, 255));
            c.drawOval(mX[i] - rx, mY[i] - rx * 0.45f, mX[i] + rx, mY[i] + rx * 0.45f, mPaint);
            if (mSplash[i] <= 0f) respawn(i, false);
        }
    }

    private void stepSnow(Canvas c, float dt) {
        final float d = mDensity;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(Color.argb(220, 255, 255, 255));
        for (int i = 0; i < SNOW_DROPS; i++) {
            if (mSplash[i] > 0f) { // a resting flake melts away
                mSplash[i] -= dt * 0.5f;
                c.drawCircle(mX[i], mY[i], 2.2f * d * Math.max(0f, mSplash[i]), mPaint);
                if (mSplash[i] <= 0f) respawn(i, false);
                continue;
            }
            mY[i] += mV[i] * 90 * d * dt;
            mX[i] += (float) Math.sin((mY[i] + i * 37) / (40 * d)) * 20 * d * dt;
            float g = groundAt(mX[i]);
            if (mY[i] >= g) {
                mY[i] = g;
                mSplash[i] = 1f;
            }
            c.drawCircle(mX[i], mY[i], 2.2f * d, mPaint);
        }
    }

    private void drawFog(Canvas c) {
        final float d = mDensity;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(Color.argb(28, 230, 230, 235));
        for (int i = 0; i < 5; i++) {
            float y = mHeight * (0.35f + i * 0.12f);
            float x = (mTime * 1000f * (0.02f + i * 0.01f)) % (mWidth * 2) - mWidth * 0.5f;
            c.drawOval(x - mWidth * 0.7f, y - 60 * d, x + mWidth * 0.7f, y + 60 * d, mPaint);
        }
    }
}
