/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Path;
import android.graphics.RectF;

/**
 * G2-continuous corners built from Lamé superellipse quadrants
 * |x/a|^n + |y/b|^n = 1 (constitution Madde 17-19). Only the corner regions are
 * superelliptic so long edges stay straight, matching the squircle token table.
 * Supports per-corner masking for One UI grouped cards (top, middle, bottom, single).
 */
public final class LoxySquircle {
    private LoxySquircle() {}

    public static final float N_ICON = 4.0f;
    /** App icons (config_icon_mask): the roundest G2 shape allowed, Samsung-like. */
    public static final float N_APP_ICON = 3.6f;
    public static final float N_CARD = 3.8f;
    public static final float N_TILE = 3.6f;

    public static final int CORNER_NONE = 0;
    public static final int CORNER_TOP_LEFT = 1;
    public static final int CORNER_TOP_RIGHT = 2;
    public static final int CORNER_BOTTOM_RIGHT = 4;
    public static final int CORNER_BOTTOM_LEFT = 8;
    public static final int CORNER_TOP = CORNER_TOP_LEFT | CORNER_TOP_RIGHT;
    public static final int CORNER_BOTTOM = CORNER_BOTTOM_LEFT | CORNER_BOTTOM_RIGHT;
    public static final int CORNER_ALL = 15;

    private static final int STEPS = 12;

    /** Adds a superelliptic rounded rect to {@code path}. */
    public static void addRect(Path path, RectF r, float radius, float n) {
        addRect(path, r, radius, n, CORNER_ALL);
    }

    /** Adds a superelliptic rounded rect with selective corners to {@code path}. */
    public static void addRect(Path path, RectF r, float radius, float n, int cornersMask) {
        float rad = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        if (rad <= 0f || cornersMask == CORNER_NONE) {
            path.addRect(r, Path.Direction.CW);
            return;
        }
        float c = Math.min(rad * 1.28f, Math.min(r.width(), r.height()) / 2f);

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
