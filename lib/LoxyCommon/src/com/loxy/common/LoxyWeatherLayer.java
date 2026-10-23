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

import java.util.Random;

/**
 * Weather drawn over a wallpaper (loxy_wall_effect: "rain" | "snow" | "fog" | "none").
 *
 * <p>Rain and snow land on the objects in the picture: a per-column "ground" height is
 * estimated once from the image (the first strong edge from the top in the lower 85%), so drops
 * splash on roofs, heads or hills instead of falling through them. Fog drifts on top. Used by
 * SystemUI's ImageWallpaper (any still wallpaper, home and lock screen) and by the Loxy photo +
 * weather live wallpaper.
 */
public final class LoxyWeatherLayer {
    public static final String KEY = "loxy_wall_effect";
    public static final String NONE = "none";
    public static final String RAIN = "rain";
    public static final String SNOW = "snow";
    public static final String FOG = "fog";

    private static final int COLS = 96;
    private static final int DROPS = 160;

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] mGround = new float[COLS]; // 0..1 of the picture height
    private final float[] mX = new float[DROPS], mY = new float[DROPS], mV = new float[DROPS];
    private final float[] mSplash = new float[DROPS];
    private final Random mRandom = new Random(42);
    private final Rect mPicture = new Rect();
    private int mWidth, mHeight;
    private String mEffect = NONE;
    private float mTime;

    public LoxyWeatherLayer(float density) {
        mDensity = density;
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < COLS; i++) mGround[i] = 1f;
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
        for (int x = 0; x < sw; x++) {
            for (int y = (int) (sh * 0.15f); y < sh - 1; y++) {
                if (Math.abs(lum(px[y * sw + x]) - lum(px[(y + 1) * sw + x])) > 0.18f) {
                    mGround[x] = y / (float) sh;
                    break;
                }
            }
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

    private static float lum(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    private void respawn(int i, boolean anywhere) {
        mX[i] = mRandom.nextFloat() * mWidth;
        mY[i] = anywhere ? mRandom.nextFloat() * mHeight : -mRandom.nextFloat() * mHeight * 0.3f;
        mV[i] = 0.6f + mRandom.nextFloat() * 0.6f;
        mSplash[i] = 0f;
    }

    private float groundAt(float x) {
        if (mPicture.width() <= 0) return mHeight;
        int col = (int) ((x - mPicture.left) / mPicture.width() * COLS);
        col = Math.max(0, Math.min(COLS - 1, col));
        return mPicture.top + mGround[col] * mPicture.height();
    }

    private void stepRain(Canvas c, float dt) {
        final float d = mDensity;
        mPaint.setStrokeWidth(1.3f * d);
        for (int i = 0; i < DROPS; i++) {
            if (mSplash[i] > 0f) {
                mSplash[i] -= dt * 4f;
                mPaint.setColor(Color.argb((int) (160 * Math.max(0, mSplash[i])), 220, 230, 255));
                float r = (1f - mSplash[i]) * 7 * d;
                c.drawLine(mX[i] - r, mY[i], mX[i] + r, mY[i] - r * 0.6f, mPaint);
                if (mSplash[i] <= 0f) respawn(i, false);
                continue;
            }
            mY[i] += mV[i] * 1400 * d * dt / 3f;
            mX[i] -= 40 * d * dt / 3f;
            float g = groundAt(mX[i]);
            if (mY[i] >= g) {
                mY[i] = g;
                mSplash[i] = 1f;
                continue;
            }
            mPaint.setColor(Color.argb(150, 210, 225, 255));
            c.drawLine(mX[i], mY[i], mX[i] + 3 * d, mY[i] - 18 * d * mV[i], mPaint);
        }
    }

    private void stepSnow(Canvas c, float dt) {
        final float d = mDensity;
        mPaint.setColor(Color.argb(220, 255, 255, 255));
        for (int i = 0; i < DROPS; i++) {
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
        mPaint.setColor(Color.argb(28, 230, 230, 235));
        for (int i = 0; i < 5; i++) {
            float y = mHeight * (0.35f + i * 0.12f);
            float x = (mTime * 1000f * (0.02f + i * 0.01f)) % (mWidth * 2) - mWidth * 0.5f;
            c.drawOval(x - mWidth * 0.7f, y - 60 * d, x + mWidth * 0.7f, y + 60 * d, mPaint);
        }
    }
}
