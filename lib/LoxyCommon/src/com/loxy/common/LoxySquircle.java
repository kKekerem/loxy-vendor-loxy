/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;

/**
 * G2-continuous corners built from Lamé superellipse quadrants
 * |x/a|^n + |y/b|^n = 1 (constitution Madde 17-19). Only the corner regions are
 * superelliptic so long edges stay straight, matching the squircle token table.
 * Supports per-corner masking for One UI grouped cards (top, middle, bottom, single).
 *
 * <p>10 Dec 2026 (Stüdyo notes 74, 76, 79: "kare yapma şu kartların kenarlarını … Apple'a bak kareye benziyor mu",
 * "HİÇBİR YERDE KARE ŞEKİL OLMAYACAK"): continuous corners like Apple's. A superellipse quadrant squeezed into the
 * radius box sits further out than a circle of that radius, so every corner looked smaller and sharper than asked
 * (n = 3.8 in a 14 dp box reads like an 8 dp circle). Now the curve starts {@link #extent} along each edge, so its
 * middle is exactly where a circle of the given radius would be (same depth at 45°) and the curvature grows
 * smoothly from the straight edge. Where there is no room (a capsule's ends) the exponent eases to 2: the ends
 * are true half circles.
 */
public final class LoxySquircle {
    private LoxySquircle() {}

    public static final float N_ICON = 2.6f; // item 269 (16 Dec): near-circle, n 4 read as square
    /** App icons (config_icon_mask): the roundest G2 shape allowed, Samsung-like. */
    public static final float N_APP_ICON = 2.6f; // item 269
    public static final float N_CARD = 3.0f; // item 269: rounder
    public static final float N_TILE = 3.0f; // item 269: rounder

    public static final int CORNER_NONE = 0;
    public static final int CORNER_TOP_LEFT = 1;
    public static final int CORNER_TOP_RIGHT = 2;
    public static final int CORNER_BOTTOM_RIGHT = 4;
    public static final int CORNER_BOTTOM_LEFT = 8;
    public static final int CORNER_TOP = CORNER_TOP_LEFT | CORNER_TOP_RIGHT;
    public static final int CORNER_BOTTOM = CORNER_BOTTOM_LEFT | CORNER_BOTTOM_RIGHT;
    public static final int CORNER_ALL = 15;

    private static final int STEPS = 24;

    private static final double SQRT2 = Math.sqrt(2.0);

    /**
     * How far along each edge the continuous corner of visual radius [rad] starts: the quadrant of exponent [n] is
     * as deep at 45° as a circle of radius [rad] (about 1.7 × the radius for n = 3.6 … 4).
     */
    public static float extent(float rad, float n) {
        double d = SQRT2 * (1.0 - Math.pow(2.0, -1.0 / Math.max(2.0, n)));
        return (float) (rad * (SQRT2 - 1.0) / d);
    }

    /**
     * The exponent that keeps the depth of a circle of radius [rad] when the corner may only span [c] (no room
     * for the full {@link #extent}); 2 (a circular arc) when [c] equals [rad], [n] when there is room.
     */
    public static float exponent(float rad, float c, float n) {
        if (c <= 0f || rad <= 0f) return 2f;
        double v = (1.0 - Math.sqrt(0.5)) * rad / c;
        if (v >= 0.999) return 2f;
        double e = -Math.log(2.0) / Math.log(1.0 - v);
        return (float) Math.max(2.0, Math.min(n, e));
    }

    /** Adds a superelliptic rounded rect to {@code path}. */
    public static void addRect(Path path, RectF r, float radius, float n) {
        addRect(path, r, radius, n, CORNER_ALL);
    }

    /**
     * The clip / outline counterpart of a superellipse: a plain rounded rect of the same radius
     * (the fill keeps the superellipse). GPUs clip rounded rects analytically, while a
     * superellipse used as a clip or an outline makes HWUI draw a software mask and upload it
     * on every frame (11 Nov on begonia: ~30 ms of every notification shade frame).
     */
    public static void addClipRect(Path path, RectF r, float radius, int cornersMask) {
        float rad = Math.max(0f, Math.min(radius, Math.min(r.width(), r.height()) / 2f));
        if (rad <= 0f || cornersMask == CORNER_NONE) {
            path.addRect(r, Path.Direction.CW);
            return;
        }
        if (cornersMask == CORNER_ALL) {
            path.addRoundRect(r, rad, rad, Path.Direction.CW);
            return;
        }
        float tl = (cornersMask & CORNER_TOP_LEFT) != 0 ? rad : 0f;
        float tr = (cornersMask & CORNER_TOP_RIGHT) != 0 ? rad : 0f;
        float br = (cornersMask & CORNER_BOTTOM_RIGHT) != 0 ? rad : 0f;
        float bl = (cornersMask & CORNER_BOTTOM_LEFT) != 0 ? rad : 0f;
        path.addRoundRect(r, new float[] {tl, tl, tr, tr, br, br, bl, bl}, Path.Direction.CW);
    }

    /** Sets {@code outline} to the rounded rect of {@link #addClipRect}. */
    public static void setOutline(Outline outline, RectF r, float radius, int cornersMask) {
        float rad = Math.max(0f, Math.min(radius, Math.min(r.width(), r.height()) / 2f));
        if (cornersMask == CORNER_ALL || rad <= 0f || cornersMask == CORNER_NONE) {
            outline.setRoundRect(Math.round(r.left), Math.round(r.top), Math.round(r.right),
                    Math.round(r.bottom), cornersMask == CORNER_NONE ? 0f : rad);
            return;
        }
        Path p = new Path();
        addClipRect(p, r, rad, cornersMask);
        outline.setPath(p);
    }

    /** Adds a superelliptic rounded rect with selective corners to {@code path}. */
    public static void addRect(Path path, RectF r, float radius, float n, int cornersMask) {
        float rad = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        if (rad <= 0f || cornersMask == CORNER_NONE) {
            path.addRect(r, Path.Direction.CW);
            return;
        }
        float c = Math.min(extent(rad, n), Math.min(r.width(), r.height()) / 2f);
        corners(path, r, c, exponent(rad, c, n), cornersMask);
    }

    /**
     * One superellipse of exponent [n] over all of [r]. {@link #addRect} with half the side as its radius is a circle:
     * it keeps the depth of the radius it was given.
     */
    public static void addWhole(Path path, RectF r, float n) {
        corners(path, r, Math.min(r.width(), r.height()) / 2f, n, CORNER_ALL);
    }

    private static volatile Path sShown;

    /** For a picture that shows app icons in another shape than the phone's: its outline, 100 × 100; null = the phone's. */
    public static void showIconsAs(Path mask) {
        sShown = mask;
    }

    /** The outline of an app icon on [r]: the icon shape that is chosen in the system, the same in every app. */
    public static void addIcon(Path path, RectF r) {
        Path mask = sShown;
        if (mask == null) mask = new AdaptiveIconDrawable(null, null).getIconMask();
        if (mask == null || mask.isEmpty()) {
            addWhole(path, r, N_APP_ICON);
            return;
        }
        Matrix m = new Matrix();
        m.setRectToRect(new RectF(0, 0, 100, 100), r, Matrix.ScaleToFit.FILL);
        path.addPath(mask, m);
    }

    private static void corners(Path path, RectF r, float c, float n, int cornersMask) {
        boolean tl = (cornersMask & CORNER_TOP_LEFT) != 0;
        boolean tr = (cornersMask & CORNER_TOP_RIGHT) != 0;
        boolean br = (cornersMask & CORNER_BOTTOM_RIGHT) != 0;
        boolean bl = (cornersMask & CORNER_BOTTOM_LEFT) != 0;

        path.moveTo(tl ? (r.left + c) : r.left, r.top);
        path.lineTo(tr ? (r.right - c) : r.right, r.top);
        if (tr) {
            corner(path, r.right - c, r.top + c, c, n, 270f);
        } else {
            path.lineTo(r.right, r.top);
        }

        path.lineTo(r.right, br ? (r.bottom - c) : r.bottom);
        if (br) {
            corner(path, r.right - c, r.bottom - c, c, n, 0f);
        } else {
            path.lineTo(r.right, r.bottom);
        }

        path.lineTo(bl ? (r.left + c) : r.left, r.bottom);
        if (bl) {
            corner(path, r.left + c, r.bottom - c, c, n, 90f);
        } else {
            path.lineTo(r.left, r.bottom);
        }

        path.lineTo(r.left, tl ? (r.top + c) : r.top);
        if (tl) {
            corner(path, r.left + c, r.top + c, c, n, 180f);
        } else {
            path.lineTo(r.left, r.top);
        }
        path.close();
    }

    /** Scratch path / rect per drawing thread (the UI thread almost always; offscreen renders too). */
    private static final ThreadLocal<Object[]> CIZ = ThreadLocal.withInitial(() -> new Object[] {new Path(),
            new RectF()});

    /**
     * {@code Canvas.drawRoundRect} with continuous (G2) corners: the constitution forbids circular-arc corners
     * (Madde 19), and the user (10 Dec, notes 76/82): nothing in the interface may look square or plainly rounded.
     * A capsule (radius = half the height) becomes Apple's continuous capsule.
     */
    public static void draw(Canvas c, RectF r, float radius, Paint p) {
        Path yol = (Path) CIZ.get()[0];
        yol.rewind();
        addRect(yol, r, radius, N_CARD);
        c.drawPath(yol, p);
    }

    public static void draw(Canvas c, float l, float t, float r, float b, float radius, Paint p) {
        RectF k = (RectF) CIZ.get()[1];
        k.set(l, t, r, b);
        draw(c, k, radius, p);
    }

    public static Path rect(RectF r, float radius, float n) {
        return rect(r, radius, n, CORNER_ALL);
    }

    public static Path rect(RectF r, float radius, float n, int cornersMask) {
        Path p = new Path();
        addRect(p, r, radius, n, cornersMask);
        return p;
    }

    /** Quarter superellipse around (cx, cy) starting at {@code startDeg}. */
    private static void corner(Path p, float cx, float cy, float a, float n, float startDeg) {
        for (int i = 1; i <= STEPS; i++) {
            double t = Math.toRadians(startDeg + 90.0 * i / STEPS);
            double cos = Math.cos(t);
            double sin = Math.sin(t);
            double x = Math.signum(cos) * Math.pow(Math.abs(cos), 2.0 / n) * a;
            double y = Math.signum(sin) * Math.pow(Math.abs(sin), 2.0 / n) * a;
            p.lineTo((float) (cx + x), (float) (cy + y));
        }
    }
}
