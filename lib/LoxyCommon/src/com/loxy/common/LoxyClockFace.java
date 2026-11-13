/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/**
 * The Loxy clock, redrawn from scratch (LOXY_SAAT_TASARIMI.md): one drawer for the editor's
 * preview and the lock screen, four faces from one design language, the AOD look derived by
 * the face itself. The numerals are Roboto Flex at its own axes (weight, width, figure height
 * YTFI, optical size), never stretched. Glass is a milky veil over the very blurred wallpaper
 * with a sharp light edge and an inner shade; nothing bends the wallpaper (the old refraction
 * made the numerals muddy).
 */
public final class LoxyClockFace {

    public static final String GLASS = "glass";
    public static final String SOLID = "solid";
    public static final String OUTLINE = "outline";

    /** The clock element's props (editor, §7 of the design). */
    public static final class Style {
        public String face = GLASS;
        /** "13" over "12" in two rows. */
        public boolean stacked;
        public int weight = 600;
        /** Roboto Flex wdth 25..151. */
        public int width = 75;
        /** Roboto Flex YTFI 560..788: the figures' own height (tall like iOS at the top). */
        public int figureHeight = 700;
        /** Solid colour (0 = from the wallpaper / white). */
        public int color;
        /** Glass veil 0.2..0.7. */
        public float veil = 0.45f;
        public float outlineDp = 2f;
        /** null = the system 12/24 h setting. */
        public Boolean hour24;
        public boolean seconds;

        public static Style fromProps(JSONObject p) {
            Style s = new Style();
            if (p == null) return s;
            s.face = p.optString("look", GLASS);
            if (!GLASS.equals(s.face) && !SOLID.equals(s.face) && !OUTLINE.equals(s.face)) {
                s.face = GLASS;
            }
            s.stacked = "stacked".equals(p.optString("layout", "line"));
            s.weight = clamp(p.optInt("weight", s.weight), 100, 1000);
            s.width = clamp(p.optInt("width", s.width), 25, 151);
            // Old "height" was 100..200 %: map it to the figure height axis.
            int h = p.optInt("figureHeight", -1);
            if (h < 0) h = 560 + Math.round((clamp(p.optInt("height", 140), 100, 200) - 100) * 2.28f);
            s.figureHeight = clamp(h, 560, 788);
            s.color = p.optInt("color", 0);
            s.veil = Math.max(0.2f, Math.min(0.7f, (float) p.optDouble("veil", 0.45)));
            s.outlineDp = Math.max(1f, Math.min(4f, (float) p.optDouble("outline", 2)));
            if (p.has("hour24")) s.hour24 = p.optBoolean("hour24");
            s.seconds = p.optBoolean("seconds", false);
            return s;
        }
    }

    /** What the face needs from its host. */
    public static final class Env {
        public float density = 1f;
        /** 0 awake .. 1 AOD. */
        public float doze;
        /** The system 24 h setting (used when the style does not say). */
        public boolean system24 = true;
        /** The wallpaper blurred very strongly, at screen size or any scale of it. */
        public Bitmap blurredWallpaper;
        /** Where the drawing canvas' origin is on the screen (for sampling the wallpaper). */
        public float screenX;
        public float screenY;
        public int screenW;
        public int screenH;
        /** Light from the top left by default; the host can follow the tilt (radians). */
        public float lightAngle = (float) Math.toRadians(-125);
        /** True when the wallpaper is light (dark veil, dark ink). */
        public boolean lightWallpaper;
    }

    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final Path mLine = new Path();
    private final Matrix mMatrix = new Matrix();
    private final Rect mBounds = new Rect();
    private final RectF mInk = new RectF();
    private String mFontKey = "";

    public LoxyClockFace() {
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeJoin(Paint.Join.ROUND);
    }

    /** The text the clock shows at {@code now}. */
    public static String[] lines(long now, Style s, Env env) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        boolean h24 = s.hour24 != null ? s.hour24 : env.system24;
        int hour = h24 ? c.get(Calendar.HOUR_OF_DAY) : (c.get(Calendar.HOUR) == 0 ? 12
                : c.get(Calendar.HOUR));
        String hh = h24 ? String.format(Locale.ROOT, "%02d", hour) : Integer.toString(hour);
        String mm = String.format(Locale.ROOT, "%02d", c.get(Calendar.MINUTE));
        if (s.stacked) return new String[] {hh, mm};
        String t = hh + ":" + mm;
        if (s.seconds && env.doze < 0.5f) {
            t += ":" + String.format(Locale.ROOT, "%02d", c.get(Calendar.SECOND));
        }
        return new String[] {t};
    }

    /** Draws the clock into {@code box} (the element's cell rectangle on {@code c}). */
    public void draw(Canvas c, RectF box, long now, Style s, Env env, String align) {
        boolean aod = env.doze >= 0.5f;
        String[] lines = lines(now, s, env);
        float lineH = box.height() / lines.length;
        int weight = aod && SOLID.equals(s.face) ? Math.min(s.weight, 300) : s.weight;
        applyFont(weight, s.width, s.figureHeight, aod ? -50 : 0);
        // Size: the figures fill the line height; if a line is too wide, it shrinks.
        mText.setTextSize(100f);
        mText.getTextBounds("0", 0, 1, mBounds);
        float figure = Math.max(1, mBounds.height());
        float size = 100f * (lineH * 0.9f) / figure;
        for (String l : lines) {
            mText.setTextSize(size);
            float w = mText.measureText(l);
            if (w > box.width() * 0.98f) size *= box.width() * 0.98f / w;
        }
        mText.setTextSize(size);
        mPath.reset();
        for (int i = 0; i < lines.length; i++) {
            float w = mText.measureText(lines[i]);
            float x;
            if ("start".equals(align)) {
                x = box.left;
            } else if ("end".equals(align)) {
                x = box.right - w;
            } else {
                x = box.centerX() - w / 2f;
            }
            mText.getTextBounds(lines[i], 0, lines[i].length(), mBounds);
            float baseline = box.top + lineH * i + (lineH + mBounds.height()) / 2f
                    - mBounds.bottom;
            mText.getTextPath(lines[i], 0, lines[i].length(), x, baseline, mLine);
            // Place the line by its ink, not its advance: the time fills the box, and unequal
            // side bearings put the numerals left of the middle (item 111).
            mLine.computeBounds(mInk, true);
            if (!mInk.isEmpty()) {
                float dx;
                if ("start".equals(align)) {
                    dx = box.left - mInk.left;
                } else if ("end".equals(align)) {
                    dx = box.right - mInk.right;
                } else {
                    dx = box.centerX() - mInk.centerX();
                }
                mLine.offset(dx, 0f);
            }
            mPath.addPath(mLine);
        }
        float d = env.density;
        if (aod) {
            drawAod(c, s, d);
            return;
        }
        switch (s.face) {
            case SOLID:
                drawSolid(c, s, env, d);
                break;
            case OUTLINE:
                mStroke.setShader(null);
                mStroke.setStrokeWidth(s.outlineDp * d);
                mStroke.setColor(ink(s, env));
                c.drawPath(mPath, mStroke);
                break;
            default:
                drawGlass(c, s, env, d);
                break;
        }
    }

    private void drawAod(Canvas c, Style s, float d) {
        if (SOLID.equals(s.face)) {
            mFill.setShader(null);
            mFill.setColor(0x8CFFFFFF);
            c.drawPath(mPath, mFill);
            return;
        }
        mStroke.setShader(null);
        mStroke.setStrokeWidth((OUTLINE.equals(s.face) ? s.outlineDp : 1.2f) * d);
        mStroke.setColor(0xB3FFFFFF);
        c.drawPath(mPath, mStroke);
    }

    private void drawSolid(Canvas c, Style s, Env env, float d) {
        mFill.setShader(null);
        mFill.setColor(ink(s, env));
        mFill.setShadowLayer(14f * d, 0f, 4f * d, 0x33000000);
        c.drawPath(mPath, mFill);
        mFill.clearShadowLayer();
    }

    /** Milky glass over the very blurred wallpaper, a sharp light edge, an inner shade. */
    private void drawGlass(Canvas c, Style s, Env env, float d) {
        // Soft shadow under the numerals.
        mFill.setShader(null);
        mFill.setColor(0x2E000000);
        mFill.setShadowLayer(18f * d, 0f, 6f * d, 0x2E000000);
        c.drawPath(mPath, mFill);
        mFill.clearShadowLayer();

        int save = c.save();
        c.clipPath(mPath);
        // Body: what is behind, without its texture.
        Bitmap wall = env.blurredWallpaper;
        if (wall != null && !wall.isRecycled() && env.screenW > 0 && env.screenH > 0) {
            BitmapShader sh = new BitmapShader(wall, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
            mMatrix.setScale(env.screenW / (float) wall.getWidth(),
                    env.screenH / (float) wall.getHeight());
            mMatrix.postTranslate(-env.screenX, -env.screenY);
            sh.setLocalMatrix(mMatrix);
            mFill.setShader(sh);
            mFill.setColor(Color.WHITE);
            c.drawPaint(mFill);
            mFill.setShader(null);
        } else {
            mFill.setColor(0x66808080);
            c.drawPaint(mFill);
        }
        int veil = Math.round(255 * s.veil);
        c.drawColor(env.lightWallpaper ? Color.argb(veil / 2, 0, 0, 0)
                : Color.argb(veil, 255, 255, 255));
        // Inner shade on the side away from the light.
        float dx = (float) Math.cos(env.lightAngle);
        float dy = (float) Math.sin(env.lightAngle);
        mStroke.setShader(null);
        mStroke.setStrokeWidth(2.4f * d);
        mStroke.setColor(0x40000000);
        c.translate(dx * 1.2f * d, dy * 1.2f * d);
        c.drawPath(mPath, mStroke);
        c.restoreToCount(save);

        // Light edge: a sharp line, bright towards the light, fading away from it.
        RectF b = new RectF();
        mPath.computeBounds(b, true);
        float r = Math.max(b.width(), b.height()) / 2f;
        float cx = b.centerX();
        float cy = b.centerY();
        mStroke.setShader(new LinearGradient(cx + dx * r, cy + dy * r, cx - dx * r, cy - dy * r,
                new int[] {0xE6FFFFFF, 0x4DFFFFFF, 0x14FFFFFF}, new float[] {0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        mStroke.setStrokeWidth(1.2f * d);
        c.drawPath(mPath, mStroke);
        mStroke.setShader(null);
    }

    private static int ink(Style s, Env env) {
        if (s.color != 0) return s.color | 0xFF000000;
        return env.lightWallpaper ? 0xFF1C1C1E : Color.WHITE;
    }

    private void applyFont(int weight, int width, int figureHeight, int grade) {
        String key = weight + "/" + width + "/" + figureHeight + "/" + grade;
        if (key.equals(mFontKey)) return;
        mFontKey = key;
        mText.setTypeface(Typeface.create(LoxyDesign.FONT_FAMILY, Typeface.NORMAL));
        mText.setFontVariationSettings(String.format(Locale.ROOT,
                "'wght' %d, 'wdth' %d, 'YTFI' %d, 'opsz' 144, 'GRAD' %d",
                weight, width, figureHeight, grade));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
