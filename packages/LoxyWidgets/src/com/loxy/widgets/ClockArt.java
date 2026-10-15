/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.widgets;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import com.loxy.common.LoxySquircle;

/** Bitmap art for the widget backgrounds. All corners are G2 superellipses (LoxySquircle). */
final class ClockArt {
    private ClockArt() { }

    static Bitmap newBitmap(int w, int h) {
        return Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
    }

    /** Solid squircle card. */
    static Bitmap card(int w, int h, float radius, int color) {
        Bitmap b = newBitmap(w, h);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        c.drawPath(LoxySquircle.rect(new RectF(0, 0, w, h), radius, LoxySquircle.N_CARD), p);
        return b;
    }

    /** Glass card: light translucent fill, top-lit specular edge. */
    static Bitmap glass(int w, int h, float radius, float density) {
        Bitmap b = newBitmap(w, h);
        Canvas c = new Canvas(b);
        RectF r = new RectF(0, 0, w, h);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, 0, 0, h, 0x38FFFFFF, 0x1AFFFFFF,
                Shader.TileMode.CLAMP));
        c.drawPath(LoxySquircle.rect(r, radius, LoxySquircle.N_CARD), fill);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        float sw = Math.max(1f, density);
        edge.setStrokeWidth(sw);
        edge.setShader(new LinearGradient(0, 0, 0, h, 0x80FFFFFF, 0x14FFFFFF,
                Shader.TileMode.CLAMP));
        r.inset(sw / 2f, sw / 2f);
        c.drawPath(LoxySquircle.rect(r, radius - sw / 2f, LoxySquircle.N_CARD), edge);
        return b;
    }

    /** Neon card: near black with a soft cyan glow edge. */
    static Bitmap neon(int w, int h, float radius, float density) {
        Bitmap b = card(w, h, radius, 0xF20A0A12);
        Canvas c = new Canvas(b);
        RectF r = new RectF(0, 0, w, h);
        float sw = 1.5f * density;
        r.inset(sw, sw);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(sw);
        edge.setShader(new LinearGradient(0, 0, w, h, 0xCC00E5FF, 0xCCFF2BD6,
                Shader.TileMode.CLAMP));
        c.drawPath(LoxySquircle.rect(r, radius - sw, LoxySquircle.N_CARD), edge);
        return b;
    }

    /** Eight petal flower (scalloped disc) in the accent container colour. */
    static Bitmap flower(int w, int h, int color) {
        Bitmap b = newBitmap(w, h);
        Canvas c = new Canvas(b);
        float cx = w / 2f;
        float cy = h / 2f;
        float radius = Math.min(w, h) / 2f;
        Path path = new Path();
        int steps = 240;
        for (int i = 0; i <= steps; i++) {
            double t = 2 * Math.PI * i / steps;
            double r = radius * (0.88 + 0.12 * Math.cos(8 * t));
            float x = (float) (cx + r * Math.cos(t));
            float y = (float) (cy + r * Math.sin(t));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        c.drawPath(path, p);
        return b;
    }

    /** Hour (outer) and minute (inner) progress rings on a dark disc. */
    static Bitmap rings(int w, int h, float hourProgress, float minuteProgress, int hourColor,
            int minuteColor, float density) {
        Bitmap b = newBitmap(w, h);
        Canvas c = new Canvas(b);
        float size = Math.min(w, h);
        float cx = w / 2f;
        float cy = h / 2f;
        Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        disc.setColor(0xF0141418);
        c.drawCircle(cx, cy, size / 2f, disc);

        float stroke = Math.max(4f, size * 0.07f);
        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(stroke);
        track.setColor(0x26FFFFFF);
        Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(stroke);
        arc.setStrokeCap(Paint.Cap.ROUND);

        float outer = size / 2f - stroke - 2 * density;
        float inner = outer - stroke * 1.6f;
        RectF ro = new RectF(cx - outer, cy - outer, cx + outer, cy + outer);
        RectF ri = new RectF(cx - inner, cy - inner, cx + inner, cy + inner);
        c.drawOval(ro, track);
        c.drawOval(ri, track);
        arc.setColor(hourColor);
        c.drawArc(ro, -90f, Math.max(1f, 360f * hourProgress), false, arc);
        arc.setColor(minuteColor);
        c.drawArc(ri, -90f, Math.max(1f, 360f * minuteProgress), false, arc);
        return b;
    }

    /**
     * Solar arc: dashed day arc over a horizon line, the travelled part solid and the sun at
     * {@code dayProgress} (0 sunrise .. 1 sunset). Outside the day the sun rests dimmed on the
     * horizon.
     */
    static Bitmap solar(int w, int h, float radius, float dayProgress, boolean isDay,
            int accent, float density) {
        Bitmap b = card(w, h, radius, 0xE6141418);
        Canvas c = new Canvas(b);
        float pad = 18 * density;
        float horizon = h * 0.58f;
        float arcTop = 14 * density;
        RectF oval = new RectF(pad, arcTop, w - pad, horizon + (horizon - arcTop));

        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x33FFFFFF);
        line.setStrokeWidth(Math.max(1f, density));
        c.drawLine(pad * 0.6f, horizon, w - pad * 0.6f, horizon, line);

        Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
        dashed.setStyle(Paint.Style.STROKE);
        dashed.setStrokeWidth(Math.max(1.5f, 1.5f * density));
        dashed.setColor(0x4DFFFFFF);
        dashed.setPathEffect(new DashPathEffect(new float[] {4 * density, 4 * density}, 0));
        c.drawArc(oval, 180f, 180f, false, dashed);

        float p = Math.max(0f, Math.min(1f, dayProgress));
        if (isDay && p > 0f) {
            Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
            solid.setStyle(Paint.Style.STROKE);
            solid.setStrokeWidth(Math.max(2f, 2.5f * density));
            solid.setStrokeCap(Paint.Cap.ROUND);
            solid.setColor(accent);
            c.drawArc(oval, 180f, 180f * p, false, solid);
        }

        double angle = Math.PI * (1 - p);
        float sx = (float) (oval.centerX() + oval.width() / 2f * Math.cos(angle));
        float sy = (float) (oval.centerY() - oval.height() / 2f * Math.sin(angle));
        float sunR = 7 * density;
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(sx, sy, sunR * 3f,
                isDay ? 0x66FFD54F : 0x26FFFFFF, 0x00FFD54F, Shader.TileMode.CLAMP));
        c.drawCircle(sx, sy, sunR * 3f, glow);
        Paint sun = new Paint(Paint.ANTI_ALIAS_FLAG);
        sun.setColor(isDay ? 0xFFFFD54F : 0x66FFFFFF);
        c.drawCircle(sx, sy, sunR, sun);
        return b;
    }

    // ------------------------------------------------------------------------- dot matrix

    /** 5x7 font: digits 0-9, rows top to bottom, 5 bits each (MSB = left column). */
    private static final int[][] DIGITS = {
            {0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110},
            {0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110},
            {0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b01000, 0b11111},
            {0b11111, 0b00010, 0b00100, 0b00010, 0b00001, 0b10001, 0b01110},
            {0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010},
            {0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110},
            {0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110},
            {0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000},
            {0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110},
            {0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100},
    };

    /** Draws "HH:MM" as a lit dot matrix on a dark squircle. */
    static Bitmap dotMatrix(int w, int h, float radius, int hour, int minute, int onColor) {
        Bitmap b = card(w, h, radius, 0xF20B0B0E);
        Canvas c = new Canvas(b);
        int[] glyphs = {hour / 10, hour % 10, -1, minute / 10, minute % 10};
        int cols = 5 * 4 + 1 + 4; // four digits, the colon and the gaps between glyphs
        int rows = 7;
        float pitch = Math.min(w * 0.86f / cols, h * 0.62f / rows);
        float dot = pitch * 0.38f;
        float startX = (w - pitch * cols) / 2f + pitch / 2f;
        float startY = (h - pitch * rows) / 2f + pitch / 2f;
        Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
        on.setColor(onColor);
        Paint off = new Paint(Paint.ANTI_ALIAS_FLAG);
        off.setColor(0x1AFFFFFF);

        int col = 0;
        for (int g = 0; g < glyphs.length; g++) {
            int glyph = glyphs[g];
            int width = glyph < 0 ? 1 : 5;
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < rows; y++) {
                    boolean lit;
                    if (glyph < 0) {
                        lit = y == 2 || y == 4;
                    } else {
                        lit = (DIGITS[glyph][y] & (1 << (4 - x))) != 0;
                    }
                    c.drawCircle(startX + (col + x) * pitch, startY + y * pitch, dot,
                            lit ? on : off);
                }
            }
            col += width + 1;
        }
        return b;
    }
}
