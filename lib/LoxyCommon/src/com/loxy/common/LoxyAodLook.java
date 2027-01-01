/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Arrays;

/**
 * Item 317.13: what the lock screen's clock turns into on the always-on display. The numerals stay the user's own:
 *
 * <ul>
 *   <li>{@link #SAME}: the very clock of the lock screen, matt and calmer;</li>
 *   <li>{@link #THIN}: the same numerals grow thin;</li>
 *   <li>{@link #DOTS}: the same numerals fall apart into dots, smaller ones where their edge runs;</li>
 *   <li>{@link #LED}: the time on a board of LEDs that lights up from its middle.</li>
 * </ul>
 *
 * {@link LoxyClockFace} draws it; {@code form} 0..1 is how far the look has formed.
 */
public final class LoxyAodLook {
    public static final int SAME = 0;
    public static final int THIN = 1;
    public static final int DOTS = 2;
    public static final int LED = 3;

    /** loxy_aod_style. */
    public static final String LOCK = "lock";
    public static final String WALLPAPER = "dim_wallpaper";
    /** The wallpaper for the first {@link #FULL_MS}, then {@link #BLACK}. */
    public static final String FULL = "tam_ekran";
    public static final String BLACK = "black";
    /** {@link #BLACK} in the middle of the screen, nothing else. */
    public static final String CENTER = "orta";
    public static final String DOT = "dots";
    public static final String BOARD = "led";

    public static final long FULL_MS = 5000L;

    /** How much of its light the wallpaper loses where it stays behind the clock. */
    public static final float WALLPAPER_DIM = 0.66f;

    /** How bright the numerals are: calm where they are bodies, a little more where they are lines and points. */
    private static final float BODY = 0.70f;
    private static final float FINE = 0.88f;
    private static final float UNLIT = 0.10f;

    /** The look of a loxy_aod_style; {@code wallpaper}: its wallpaper is (still) shown. */
    public static int of(String style, boolean wallpaper) {
        if (style == null) return SAME;
        switch (style) {
            case BLACK:
            case CENTER:
                return THIN;
            case FULL:
                return wallpaper ? SAME : THIN;
            case DOT:
                return DOTS;
            case BOARD:
                return LED;
            default:
                return SAME;
        }
    }

    /** Whether the wallpaper stays behind the clock ({@link #FULL}: at first). */
    public static boolean onWallpaper(String style) {
        return WALLPAPER.equals(style) || FULL.equals(style);
    }

    /** The numerals' weight in {@code look}. */
    static int weight(int weight, int look) {
        return look == THIN ? 100 : look == DOTS ? Math.max(weight, 560) : weight;
    }

    /** How strongly the light numerals are lit. */
    static float light(int look, float form) {
        return look == SAME ? BODY : BODY + (FINE - BODY) * form;
    }

    private final Paint mPen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBox = new RectF();
    private final Matrix mM = new Matrix();

    // ------------------------------------------------------------------ dots

    /** Dot sizes, in shares of the largest: points of one size are one call. */
    private static final int SIZES = 5;
    /** Rows of dots over the height of a numeral. */
    private static final float ROWS = 22f;
    private static final int SAMPLE = 5;

    private String mDotKey;
    private float mCell;
    private final float[][] mPoints = new float[SIZES][];
    private final int[] mCount = new int[SIZES];

    LoxyAodLook() {
        mPen.setStrokeCap(Paint.Cap.ROUND);
    }

    /**
     * The numerals {@code path} as dots of {@code ink}. They start as large as their cells, touching each other, and
     * draw together while the look forms.
     */
    void dots(Canvas c, Path path, String key, float figure, float density, int ink, float form) {
        if (!key.equals(mDotKey)) sample(path, key, Math.max(figure / ROWS, 3.4f * density));
        final float grow = 1.45f - 0.45f * form;
        mPen.setStyle(Paint.Style.STROKE);
        mPen.setColor(ink);
        for (int i = 0; i < SIZES; i++) {
            if (mCount[i] == 0) continue;
            mPen.setStrokeWidth(mCell * 0.9f * (i + 1) / SIZES * grow);
            c.drawPoints(mPoints[i], 0, mCount[i], mPen);
        }
    }

    /** How much of every cell the numerals cover gives its dot's size, so that round edges stay round. */
    private void sample(Path path, String key, float cell) {
        mDotKey = key;
        mCell = cell;
        Arrays.fill(mCount, 0);
        path.computeBounds(mBox, true);
        if (mBox.isEmpty()) return;
        final int cols = (int) Math.ceil(mBox.width() / cell) + 2;
        final int rows = (int) Math.ceil(mBox.height() / cell) + 2;
        final float left = mBox.centerX() - cols * cell / 2f;
        final float top = mBox.centerY() - rows * cell / 2f;
        final Bitmap b = Bitmap.createBitmap(cols * SAMPLE, rows * SAMPLE, Bitmap.Config.ARGB_8888);
        mM.setTranslate(-left, -top);
        mM.postScale(SAMPLE / cell, SAMPLE / cell);
        final Canvas on = new Canvas(b);
        on.concat(mM);
        mPen.setStyle(Paint.Style.FILL);
        mPen.setColor(Color.WHITE);
        on.drawPath(path, mPen);
        final int w = b.getWidth();
        final int[] px = new int[w * b.getHeight()];
        b.getPixels(px, 0, w, 0, 0, w, b.getHeight());
        b.recycle();
        for (int i = 0; i < SIZES; i++) {
            if (mPoints[i] == null || mPoints[i].length < cols * rows * 2) mPoints[i] = new float[cols * rows * 2];
        }
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                int sum = 0;
                for (int sy = 0; sy < SAMPLE; sy++) {
                    final int row = (y * SAMPLE + sy) * w + x * SAMPLE;
                    for (int sx = 0; sx < SAMPLE; sx++) sum += px[row + sx] >>> 24;
                }
                final float covered = sum / (255f * SAMPLE * SAMPLE);
                if (covered < 0.12f) continue;
                final int size = Math.min(SIZES - 1, (int) (Math.sqrt(covered) * SIZES));
                mPoints[size][mCount[size]++] = left + (x + 0.5f) * cell;
                mPoints[size][mCount[size]++] = top + (y + 0.5f) * cell;
            }
        }
    }

    // ------------------------------------------------------------------ LEDs

    /**
     * The time on a board of LEDs in {@code box}, not wider than {@code room}; its rounded corners have none. While the
     * look forms the LEDs come up from the middle outwards.
     */
    void board(Canvas c, RectF box, float room, String[] lines, int rgb, float alpha, float form) {
        int wide = 0;
        for (String l : lines) wide = Math.max(wide, columns(l));
        final int cols = wide + 4;
        final int rows = lines.length * 7 + (lines.length - 1) * 2 + 4;
        final float cell = Math.min(Math.min(box.width(), room) / cols, box.height() / rows);
        final float left = box.centerX() - cols * cell / 2f;
        final float top = box.centerY() - rows * cell / 2f;
        final float r = cell * 0.4f;
        final float corner = Math.min(rows, cols) * 0.42f;
        mPen.setStyle(Paint.Style.FILL);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                // the board's corners are round
                final float dx = Math.max(0f, Math.abs(x + 0.5f - cols / 2f) - (cols / 2f - corner));
                final float dy = Math.max(0f, Math.abs(y + 0.5f - rows / 2f) - (rows / 2f - corner));
                if (dx * dx + dy * dy > corner * corner) continue;
                final float far = Math.abs(x + 0.5f - cols / 2f) / (cols / 2f);
                final float on = Math.max(0f, Math.min(1f, form * 1.9f - far * 0.9f));
                if (on <= 0f) continue;
                final float a = lit(lines, wide, x - 2, y - 2) ? FINE : UNLIT;
                mPen.setColor((rgb & 0xFFFFFF) | (Math.round(255f * a * on * alpha) << 24));
                c.drawCircle(left + (x + 0.5f) * cell, top + (y + 0.5f) * cell, r * (0.55f + 0.45f * on), mPen);
            }
        }
    }

    private static int columns(String line) {
        int n = -1;
        for (int i = 0; i < line.length(); i++) n += (line.charAt(i) == ':' ? 1 : 5) + 1;
        return n;
    }

    private static boolean lit(String[] lines, int wide, int x, int y) {
        if (x < 0 || y < 0) return false;
        final int line = y / 9;
        final int row = y % 9;
        if (line >= lines.length || row >= 7) return false;
        final String text = lines[line];
        int at = (wide - columns(text)) / 2;
        for (int i = 0; i < text.length(); i++) {
            final char ch = text.charAt(i);
            final int w = ch == ':' ? 1 : 5;
            if (x >= at && x < at + w) {
                return ch == ':' ? row == 2 || row == 4 : LoxyNumerals.dot(ch, x - at, row);
            }
            at += w + 1;
        }
        return false;
    }
}
