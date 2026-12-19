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
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.util.Calendar;
import java.util.Locale;

/**
 * The Loxy clock, redrawn from scratch (LOXY_SAAT_TASARIMI.md): one drawer for the editor's
 * preview and the lock screen, four faces from one design language, the AOD look derived by
 * the face itself. The numerals are Roboto Flex at its own axes (weight, width, figure height
 * YTFI, optical size), never stretched. Glass is a real glass body (item 117): every numeral is
 * a clear rod that bends the sharp wallpaper behind it where it is on the screen right now, with
 * Fresnel rims, a highlight that follows the tilt and a light shadow. Without RuntimeShader or the
 * sharp wallpaper it falls back to a milky veil over the blurred wallpaper.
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
        /** The sharp wallpaper the glass body bends (item 117); null = the milky glass. */
        public Bitmap sharpWallpaper;
        /**
         * Wallpaper bitmap pixels -> screen pixels as the wallpaper is drawn at this frame (tilt
         * slide included); null = the bitmap stretched over screenW x screenH.
         */
        public Matrix sharpToScreen;
        public Matrix blurToScreen;
        /** The viewer's tilt -1..1 (the wallpaper slide): what is behind shifts in the glass. */
        public float tiltX;
        public float tiltY;
        /**
         * Item 259: who draws the glass face's numerals. {@link #GLASS_OWN}: this drawer (the editor's preview,
         * whose wallpaper is in the same picture); {@link #GLASS_SYSTEM}: the host's system glass view (nothing is
         * drawn here); {@link #GLASS_OFF}: the lock clock's system glass is off: plain numerals, nothing like glass.
         */
        public int glassMode = GLASS_OWN;
    }

    public static final int GLASS_OWN = 0;
    public static final int GLASS_SYSTEM = 1;
    public static final int GLASS_OFF = 2;

    /** Item 259: the numerals' outline as the last draw() laid it out (the host's system glass takes it). */
    public Path numeralPath() {
        return mPath;
    }

    /** What {@link #numeralPath()} holds (text, size, box, font): changes exactly when the path does. */
    public String numeralKey() {
        return mPathKey;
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
    /** What {@link #mPath} holds (text, size, box, font): the glass normals follow it. */
    private String mPathKey = "";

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
        mPathKey = String.join("|", lines) + "@" + size + "@" + box + "@" + align + "@" + mFontKey;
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
                // item 259: on the lock screen the system glass draws the numerals (or, off, plain ones)
                if (env.glassMode == GLASS_SYSTEM) break;
                if (env.glassMode == GLASS_OFF) {
                    drawSolid(c, s, env, d);
                    break;
                }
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

    // ------------------------------------------------------------------ real glass (item 117)

    private static final String TAG = "LoxyClockFace";

    /**
     * One numeral pixel of the glass body. uN: slope (rg, -1..1 as 0..1) and height (b) of the
     * rod; uSharp / uSoft: the wallpaper (sharp / blurred) in canvas space as it is on the screen.
     */
    private static final String GLASS_AGSL = String.join("\n",
            "uniform shader uN;",
            "uniform shader uSharp;",
            "uniform shader uSoft;",
            "uniform float uThick;",
            "uniform float uDisp;",
            "uniform float uFrost;",
            "uniform float2 uView;",
            "uniform float2 uLight;",
            "uniform float uLift;",
            "float3 behind(float2 q) {",
            "    return mix(float3(uSharp.eval(q).rgb), float3(uSoft.eval(q).rgb), uFrost);",
            "}",
            "half4 main(float2 p) {",
            "    float4 m = float4(uN.eval(p));",
            "    float2 nxy = (m.rg - 0.5) * 2.0;",
            "    float hgt = m.b;",
            "    float nz = sqrt(max(1.0 - dot(nxy, nxy), 0.0));",
            "    float3 N = float3(nxy, nz);",
            // Snell (glass n = 1.5): the view ray bends towards the normal and lands on the
            // picture inside the numeral; the rims magnify and shift what is behind.
            "    float eta = 0.667;",
            "    float k = 1.0 - eta * eta * (1.0 - nz * nz);",
            "    float3 T = float3(0.0, 0.0, -eta) + (eta * nz - sqrt(max(k, 0.0))) * N;",
            "    float depth = uThick * (0.35 + 0.65 * hgt);",
            "    float2 off = T.xy / max(-T.z, 0.3) * depth + uView * depth * 0.6;",
            "    float3 col = float3(behind(p + off * (1.0 + uDisp)).r, behind(p + off).g,",
            "            behind(p + off * (1.0 - uDisp)).b);",
            // Fresnel: steep rims reflect more than they let through.
            "    float fres = 0.04 + 0.96 * pow(1.0 - nz, 5.0);",
            "    float3 refl = float3(uSoft.eval(p - nxy * uThick * 2.0).rgb) * 1.12 + 0.08;",
            "    col = mix(col, refl, min(fres * 0.9, 1.0));",
            // Light: sharp highlight on the bevels facing it, a soft sheen, and the light that
            // went through coming out on the far rim.
            "    float3 L = normalize(float3(uLight, 0.8));",
            "    float3 H = normalize(L + float3(0.0, 0.0, 1.0));",
            "    float nh = max(dot(N, H), 0.0);",
            "    float spec = pow(nh, 90.0) * 0.85 + pow(nh, 14.0) * 0.07;",
            "    float rim = pow(max(dot(nxy, -uLight), 0.0), 2.0) * (1.0 - nz) * 0.25;",
            "    col += float3(spec + rim);",
            "    col = col * (1.0 - uLift) + uLift;",
            "    return half4(float4(clamp(col, 0.0, 1.0), 1.0));",
            "}");

    private RuntimeShader mGlassProgram;
    private boolean mGlassFailed;
    private final Paint mGlass = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Slope and height of the rods at {@link #mNormalsScale} of canvas pixels. */
    private Bitmap mNormals;
    private String mNormalsKey = "";
    private float mNormalsLeft;
    private float mNormalsTop;
    private float mNormalsScale = 1f;
    /** Radius of the rods' round profile, canvas pixels. */
    private float mBevel;
    private final Matrix mGlassM = new Matrix();

    private RuntimeShader glassProgram() {
        if (mGlassFailed || Build.VERSION.SDK_INT < 33) return null;
        if (mGlassProgram == null) {
            try {
                mGlassProgram = new RuntimeShader(GLASS_AGSL);
            } catch (RuntimeException e) {
                mGlassFailed = true;
                Log.w(TAG, "Glass body shader unavailable, milky glass", e);
                return null;
            }
        }
        return mGlassProgram;
    }

    /** The glass clock: the real glass body, or the milky veil when it cannot be drawn. */
    private void drawGlass(Canvas c, Style s, Env env, float d) {
        if (!drawGlassBody(c, s, env, d)) drawMilkyGlass(c, s, env, d);
    }

    private boolean drawGlassBody(Canvas c, Style s, Env env, float d) {
        Bitmap sharp = env.sharpWallpaper;
        if (sharp == null || sharp.isRecycled() || !c.isHardwareAccelerated()) return false;
        RuntimeShader rs = glassProgram();
        if (rs == null || !ensureNormals(d)) return false;
        Bitmap soft = env.blurredWallpaper;
        Matrix softM = env.blurToScreen;
        if (soft == null || soft.isRecycled()) {
            soft = sharp;
            softM = env.sharpToScreen;
        }
        mGlassM.setScale(1f / mNormalsScale, 1f / mNormalsScale);
        mGlassM.postTranslate(mNormalsLeft, mNormalsTop);
        BitmapShader normals = new BitmapShader(mNormals, Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP);
        normals.setLocalMatrix(mGlassM);
        normals.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        rs.setInputShader("uN", normals);
        rs.setInputShader("uSharp", wallShader(sharp, env.sharpToScreen, env));
        rs.setInputShader("uSoft", wallShader(soft, softM, env));
        // "Tül" 0.2..0.7: clear .. frosted glass.
        float frost = Math.max(0f, Math.min(0.6f, (s.veil - 0.2f) * 1.2f));
        float lx = (float) Math.cos(env.lightAngle);
        float ly = (float) Math.sin(env.lightAngle);
        rs.setFloatUniform("uThick", mBevel * 0.9f);
        rs.setFloatUniform("uDisp", 0.07f);
        rs.setFloatUniform("uFrost", frost);
        rs.setFloatUniform("uView", env.tiltX, env.tiltY);
        rs.setFloatUniform("uLight", lx, ly);
        rs.setFloatUniform("uLift", env.lightWallpaper ? 0f : 0.02f + frost * 0.1f);

        // A light shadow away from the light: glass lets most of the light through.
        mFill.setShader(null);
        mFill.setColor(0x1F000000);
        mFill.setShadowLayer(16f * d, -lx * 5f * d, -ly * 5f * d, 0x30000000);
        c.drawPath(mPath, mFill);
        mFill.clearShadowLayer();
        // The body.
        mGlass.setShader(rs);
        c.drawPath(mPath, mGlass);
        mGlass.setShader(null);
        // A hairline edge, bright towards the light.
        RectF b = new RectF();
        mPath.computeBounds(b, true);
        float r = Math.max(b.width(), b.height()) / 2f;
        mStroke.setShader(new LinearGradient(b.centerX() + lx * r, b.centerY() + ly * r,
                b.centerX() - lx * r, b.centerY() - ly * r,
                new int[] {0xB3FFFFFF, 0x33FFFFFF, 0x0DFFFFFF}, new float[] {0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        mStroke.setStrokeWidth(0.9f * d);
        c.drawPath(mPath, mStroke);
        mStroke.setShader(null);
        return true;
    }

    /** A wallpaper bitmap mapped into the canvas: bitmap -> screen -> canvas origin. */
    private static BitmapShader wallShader(Bitmap b, Matrix toScreen, Env env) {
        Matrix m = new Matrix();
        if (toScreen != null) {
            m.set(toScreen);
        } else {
            m.setScale(env.screenW / (float) b.getWidth(), env.screenH / (float) b.getHeight());
        }
        m.postTranslate(-env.screenX, -env.screenY);
        BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        sh.setLocalMatrix(m);
        sh.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return sh;
    }

    /**
     * The rods' slope and height for the current {@link #mPath}: the distance to the numeral's
     * edge (chamfer), a round profile over it, smoothed, as an opaque bitmap (r, g = slope, b =
     * height). Built only when the path changes (each minute).
     */
    private boolean ensureNormals(float d) {
        if (mNormals != null && !mNormals.isRecycled() && mPathKey.equals(mNormalsKey)) {
            return true;
        }
        if (mNormals != null) mNormals.recycle();
        mNormals = null;
        mNormalsKey = "";
        RectF pb = new RectF();
        mPath.computeBounds(pb, true);
        if (pb.isEmpty()) return false;
        float area = (pb.width() + 4f) * (pb.height() + 4f);
        float q = area > 250_000f ? 0.5f : 1f;
        float left = (float) Math.floor(pb.left) - 2f;
        float top = (float) Math.floor(pb.top) - 2f;
        int w = (int) Math.ceil((pb.right + 2f - left) * q);
        int h = (int) Math.ceil((pb.bottom + 2f - top) * q);
        if (w <= 2 || h <= 2 || (long) w * h > 2_000_000L) return false;
        try {
            Bitmap mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
            Canvas mc = new Canvas(mask);
            mc.scale(q, q);
            mc.translate(-left, -top);
            Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
            mp.setColor(Color.WHITE);
            mc.drawPath(mPath, mp);
            int stride = mask.getRowBytes();
            ByteBuffer buf = ByteBuffer.allocate(stride * h);
            mask.copyPixelsToBuffer(buf);
            mask.recycle();
            byte[] cov = buf.array();
            int n = w * h;
            float[] dist = new float[n];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    dist[y * w + x] = (cov[y * stride + x] & 0xFF) >= 128 ? 1e6f : 0f;
                }
            }
            final float diag = 1.4142135f;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    float v = dist[i];
                    if (v == 0f) continue;
                    if (x > 0) v = Math.min(v, dist[i - 1] + 1f);
                    if (y > 0) {
                        v = Math.min(v, dist[i - w] + 1f);
                        if (x > 0) v = Math.min(v, dist[i - w - 1] + diag);
                        if (x < w - 1) v = Math.min(v, dist[i - w + 1] + diag);
                    }
                    dist[i] = v;
                }
            }
            float max = 0f;
            for (int y = h - 1; y >= 0; y--) {
                for (int x = w - 1; x >= 0; x--) {
                    int i = y * w + x;
                    float v = dist[i];
                    if (v == 0f) continue;
                    if (x < w - 1) v = Math.min(v, dist[i + 1] + 1f);
                    if (y < h - 1) {
                        v = Math.min(v, dist[i + w] + 1f);
                        if (x < w - 1) v = Math.min(v, dist[i + w + 1] + diag);
                        if (x > 0) v = Math.min(v, dist[i + w - 1] + diag);
                    }
                    dist[i] = v;
                    if (v > max) max = v;
                }
            }
            // Round profile over the half width of the strokes (a rod), in bitmap pixels.
            float bevel = Math.max(2f * d * q, Math.min(max * 0.95f, 28f * d * q));
            float[] hgt = new float[n];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    float c = (cov[y * stride + x] & 0xFF) / 255f;
                    float de = (dist[i] > 0f ? dist[i] - 1f : 0f) + c;
                    float o = 1f - Math.min(1f, de / bevel);
                    hgt[i] = (float) Math.sqrt(Math.max(0f, 1f - o * o));
                }
            }
            float[] tmp = new float[n];
            box3(hgt, tmp, w, h);
            box3(hgt, tmp, w, h);
            int[] px = new int[n];
            for (int y = 0; y < h; y++) {
                int y0 = Math.max(0, y - 1);
                int y1 = Math.min(h - 1, y + 1);
                for (int x = 0; x < w; x++) {
                    int x0 = Math.max(0, x - 1);
                    int x1 = Math.min(w - 1, x + 1);
                    // Slope per bevel radius; the normal leans outwards (downhill).
                    float gx = (hgt[y * w + x1] - hgt[y * w + x0]) / Math.max(1, x1 - x0) * bevel;
                    float gy = (hgt[y1 * w + x] - hgt[y0 * w + x]) / Math.max(1, y1 - y0) * bevel;
                    float nz = (float) (1.0 / Math.sqrt(1.0 + gx * gx + gy * gy));
                    int r = Math.round(127.5f - 127.5f * gx * nz);
                    int g = Math.round(127.5f - 127.5f * gy * nz);
                    int bl = Math.round(255f * hgt[y * w + x]);
                    px[y * w + x] = 0xFF000000 | (clamp(r, 0, 255) << 16)
                            | (clamp(g, 0, 255) << 8) | clamp(bl, 0, 255);
                }
            }
            mNormals = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
            mNormalsLeft = left;
            mNormalsTop = top;
            mNormalsScale = q;
            mBevel = bevel / q;
            mNormalsKey = mPathKey;
            return true;
        } catch (OutOfMemoryError | RuntimeException e) {
            Log.w(TAG, "Glass normals failed, milky glass", e);
            mNormals = null;
            return false;
        }
    }

    /** 3 x 3 box blur in place (separable, edges clamped). */
    private static void box3(float[] a, float[] tmp, int w, int h) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float l = a[row + Math.max(0, x - 1)];
                float r = a[row + Math.min(w - 1, x + 1)];
                tmp[row + x] = (l + a[row + x] + r) / 3f;
            }
        }
        for (int y = 0; y < h; y++) {
            int up = Math.max(0, y - 1) * w;
            int dn = Math.min(h - 1, y + 1) * w;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                a[row + x] = (tmp[up + x] + tmp[row + x] + tmp[dn + x]) / 3f;
            }
        }
    }

    /** Milky glass over the very blurred wallpaper (fallback without the glass body). */
    private void drawMilkyGlass(Canvas c, Style s, Env env, float d) {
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
