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
 */
public final class LoxySquircle {
    private LoxySquircle() {}

    public static final float N_ICON = 4.0f;
    public static final float N_CARD = 3.8f;
    public static final float N_TILE = 3.6f;

    private static final int STEPS = 12;

    /** Adds a superelliptic rounded rect to {@code path}. */
    public static void addRect(Path path, RectF r, float radius, float n) {
        float rad = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        if (rad <= 0f) {
            path.addRect(r, Path.Direction.CW);
            return;
        }
        // Superellipse corners extend a little further than circular ones to
        // look optically equal; 1.28x is the usual smoothing factor.
        float c = Math.min(rad * 1.28f, Math.min(r.width(), r.height()) / 2f);
        path.moveTo(r.left + c, r.top);
        path.lineTo(r.right - c, r.top);
        corner(path, r.right - c, r.top + c, c, n, 270f);
        path.lineTo(r.right, r.bottom - c);
        corner(path, r.right - c, r.bottom - c, c, n, 0f);
        path.lineTo(r.left + c, r.bottom);
        corner(path, r.left + c, r.bottom - c, c, n, 90f);
        path.lineTo(r.left, r.top + c);
        corner(path, r.left + c, r.top + c, c, n, 180f);
        path.close();
    }

    public static Path rect(RectF r, float radius, float n) {
        Path p = new Path();
        addRect(p, r, radius, n);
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
