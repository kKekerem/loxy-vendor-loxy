/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

/**
 * Liquid glass that bends light (items 161.1 / 164): the way the reference glass passes light through itself.
 *
 * <p>For every pixel of a glass shape (capsule, circle or rounded rectangle) the AGSL shader
 * <ol>
 *   <li>measures how deep the pixel is inside the shape (signed distance) and the surface normal there;</li>
 *   <li>inside the <em>bezel</em> (the curved rim, a few dp wide) it samples the backdrop displaced inward along
 *       the normal, with a circular lens profile, so what is behind the edge bends and magnifies like light through
 *       the rim of a thick lens; the flat middle shows the backdrop undisplaced;</li>
 *   <li>optionally splits red, green and blue with slightly different displacements (dispersion, the faint rainbow
 *       of real glass edges);</li>
 *   <li>mixes towards a pre-blurred copy of the backdrop for frost, then a tint;</li>
 *   <li>adds a specular highlight on the rim that faces the light and a thin thickness shade on the far side.</li>
 * </ol>
 * The backdrop is a bitmap mapped to the canvas (a wallpaper, or a snapshot of the content behind a bar); the
 * frosted copy is made once with a Kawase blur. Everything is one draw call per shape.
 */
public final class LoxyLiquidGlass {

    /** The look of one glass. Values are in dp where noted; all of them can be animated. */
    public static final class Params {
        /** Width of the curved rim that refracts, dp. */
        public float bezelDp = 14f;
        /** Largest displacement of the backdrop at the very edge, dp. */
        public float refractDp = 16f;
        /** Chromatic dispersion 0..1. */
        public float dispersion = 0f;
        /** Frost 0 (clear) .. 1 (fully blurred inside). */
        public float frost = 0.6f;
        /** Tint colour (ARGB, alpha = strength). */
        public int tint = 0x14FFFFFF;
        /** Specular strength 0..1. */
        public float specular = 0.55f;
        /** Light direction in screen space (x, y), pointing from the light towards the scene (default: from above, a
         * little from the left, so the top-left rim catches the highlight). */
        public float lightX = 0.45f;
        public float lightY = 1f;
        /** Brightness lift of the glass body (-1..1). */
        public float lift = 0.02f;
        /** Saturation of what is seen through the glass (1 = unchanged). */
        public float saturation = 1.12f;
        /** Strength of the faint thickness shade on the side away from the light. */
        public float edgeShade = 0f;
        /** Soft contact shadow under the glass (ARGB, 0 = none). */
        public int shadow = 0x2E000000;
        /** Soft light from above inside the glass, 0..1. */
        public float topGlow = 0.06f;
        /** Lens magnification of the middle (0 = none, 0.04 = the middle shows the backdrop 4 % larger). */
        public float magnify = 0f;
        /** Thin rim light along the edge, 0..1 (brightest where the edge faces the light, and opposite). */
        public float rimLight = 0f;

        public Params copy() {
            Params p = new Params();
            p.bezelDp = bezelDp;
            p.refractDp = refractDp;
            p.dispersion = dispersion;
            p.frost = frost;
            p.tint = tint;
            p.specular = specular;
            p.lightX = lightX;
            p.lightY = lightY;
            p.lift = lift;
            p.saturation = saturation;
            p.edgeShade = edgeShade;
            p.shadow = shadow;
            p.topGlow = topGlow;
            p.magnify = magnify;
            p.rimLight = rimLight;
            return p;
        }
    }

    private static final String SHADER = ""
            + "uniform shader sharp;\n"
            + "uniform shader frosted;\n"
            + "uniform float4 uRect;\n"
            + "uniform float uRadius;\n"
            + "uniform float uBezel;\n"
            + "uniform float uRefract;\n"
            + "uniform float uDisperse;\n"
            + "uniform float uFrost;\n"
            + "uniform half4 uTint;\n"
            + "uniform float2 uLight;\n"
            + "uniform float uSpec;\n"
            + "uniform float uLift;\n"
            + "uniform float uSat;\n"
            + "uniform float uEdge;\n"
            + "uniform float uPress;\n"
            + "uniform float uTopGlow;\n"
            + "uniform float uDp;\n"
            + "float sdBox(float2 p, float2 b, float r) {\n"
            + "  float2 q = abs(p) - b + r;\n"
            + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "half3 sat(half3 c, float s) {\n"
            + "  half l = dot(c, half3(0.2126, 0.7152, 0.0722));\n"
            + "  return mix(half3(l), c, half(s));\n"
            + "}\n"
            + "half3 lookSoft(float2 q) {\n"
            + "  half3 s = sharp.eval(q).rgb;\n"
            + "  half3 f = frosted.eval(q).rgb;\n"
            + "  return mix(s, f, half(max(uFrost, 0.5)));\n"
            + "}\n"
            + "half3 look(float2 q) {\n"
            + "  half3 s = sharp.eval(q).rgb;\n"
            + "  half3 f = frosted.eval(q).rgb;\n"
            + "  return mix(s, f, half(uFrost));\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "  float2 c = (uRect.xy + uRect.zw) * 0.5;\n"
            + "  float2 hb = (uRect.zw - uRect.xy) * 0.5;\n"
            + "  float2 p = xy - c;\n"
            + "  float r = min(uRadius, min(hb.x, hb.y));\n"
            + "  float d = sdBox(p, hb, r);\n"
            + "  if (d > 1.0) return half4(0.0);\n"
            + "  float e = 0.75;\n"
            + "  float2 g = float2(sdBox(p + float2(e, 0.0), hb, r) - sdBox(p - float2(e, 0.0), hb, r),\n"
            + "                    sdBox(p + float2(0.0, e), hb, r) - sdBox(p - float2(0.0, e), hb, r));\n"
            + "  float2 n = g / max(length(g), 1e-4);\n"
            + "  float bez = max(uBezel, 1.0);\n"
            + "  float t = clamp(1.0 + d / bez, 0.0, 1.0);\n"
            // lens: the rim is a quarter-circle bezel; the bend follows its slope (gentle where the bezel starts,
            // strong near the edge), so the edge is drawn by the bent picture itself, not by a line
            + "  float u = min(t, 0.985);\n"
            + "  float slope = u / sqrt(1.0 - u * u);\n"
            + "  float prof = clamp(slope / 3.2, 0.0, 1.0);\n"
            + "  float k = uRefract * (1.0 + 0.25 * uPress);\n"
            + "  float2 off = -n * prof * k;\n"
            + "  half3 col;\n"
            + "  if (uDisperse > 0.001) {\n"
            + "    float2 sp = n * prof * k * 0.22 * uDisperse;\n"
            + "    col = half3(look(xy + off - sp).r, look(xy + off).g, look(xy + off + sp).b);\n"
            + "  } else {\n"
            + "    col = look(xy + off);\n"
            + "  }\n"
            + "  col = sat(col, uSat);\n"
            + "  col = clamp(col + half(uLift), 0.0, 1.0);\n"
            + "  col = mix(col, uTint.rgb, uTint.a);\n"
            + "  float2 L = normalize(uLight);\n"
            + "  float facing = max(0.0, dot(n, -L));\n"
            + "  float away = max(0.0, dot(n, L));\n"
            // the approved light (round "cam" v3 #9, 3 Dec): a soft crescent where the curved rim faces the light
            // and a fainter one opposite, light from above inside the glass, a little brighter under the finger
            + "  float band = smoothstep(0.45, 1.0, t);\n"
            + "  float lit = pow(facing, 3.0) * band * band;\n"
            + "  float back = pow(away, 3.0) * smoothstep(0.7, 1.0, t) * 0.35;\n"
            + "  col += half(uSpec * 0.55 * (lit + back));\n"
            + "  col *= half(1.0 - uEdge * 0.10 * pow(t, 8.0) * away);\n"
            + "  col += half(uPress * 0.05 * (1.0 - t));\n"
            + "  float gy = clamp(1.0 - (p.y + hb.y) / max(2.0 * hb.y, 1.0), 0.0, 1.0);\n"
            + "  col += half(uTopGlow * pow(gy, 2.2) * (0.55 + 0.45 * t));\n"
            + "  float a = clamp(0.5 - d, 0.0, 1.0);\n"
            + "  return half4(col * a, a);\n"
            + "}\n";

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.BlurMaskFilter mShadowBlur;
    private final RuntimeShader mShader;
    private BitmapShader mSharp;
    private BitmapShader mFrosted;
    private final Matrix mMatrix = new Matrix();
    private final Matrix mFrostMatrix = new Matrix();
    private int mBitmapW;
    private int mBitmapH;
    private int mFrostW;
    private int mFrostH;

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    public LoxyLiquidGlass(float density) {
        mDensity = density;
        mShader = supported() ? new RuntimeShader(SHADER) : null;
        mShadowBlur = new android.graphics.BlurMaskFilter(12f * density, android.graphics.BlurMaskFilter.Blur.NORMAL);
    }

    /**
     * Sets the backdrop. [frosted] may be null: a Kawase-blurred copy is made from [sharp] (downscaled), which costs a
     * few milliseconds once.
     */
    public void setBackdrop(Bitmap sharp, Bitmap frosted) {
        if (sharp == null) return;
        if (frosted == null) frosted = makeFrosted(sharp, 18f);
        mBitmapW = sharp.getWidth();
        mBitmapH = sharp.getHeight();
        mFrostW = frosted.getWidth();
        mFrostH = frosted.getHeight();
        mSharp = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mFrosted = new BitmapShader(frosted, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
    }

    /** A blurred, downscaled copy of [src] for the frost (radius in source pixels, roughly). */
    public static Bitmap makeFrosted(Bitmap src, float radius) {
        int w = Math.max(8, src.getWidth() / 6);
        int h = Math.max(8, src.getHeight() / 6);
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        return LoxyGlassShader.kawaseBlur(small, 4, Math.max(1f, radius / 8f));
    }

    /**
     * Maps the backdrop so that it covers a frame of [frameW] x [frameH] px whose top-left is at ([left], [top]) in
     * the coordinates of the canvas that will be drawn into (the same "cover" mapping the Loxy panels use).
     */
    public void setFrame(int frameW, int frameH, float left, float top) {
        if (mSharp == null) return;
        float s = Math.max(frameW / (float) mBitmapW, frameH / (float) mBitmapH);
        mMatrix.setScale(s, s);
        mMatrix.postTranslate(left - (mBitmapW * s - frameW) / 2f, top - (mBitmapH * s - frameH) / 2f);
        mSharp.setLocalMatrix(mMatrix);
        float fs = Math.max(frameW / (float) mFrostW, frameH / (float) mFrostH);
        mFrostMatrix.setScale(fs, fs);
        mFrostMatrix.postTranslate(left - (mFrostW * fs - frameW) / 2f, top - (mFrostH * fs - frameH) / 2f);
        mFrosted.setLocalMatrix(mFrostMatrix);
    }

    /**
     * Draws a glass shape: [rect] in canvas coordinates, [radius] in px (half the height for a capsule, larger
     * than half the size for a circle), [press] 0..1 makes the lens a little stronger and brighter.
     */
    public void draw(Canvas c, RectF rect, float radius, Params p, float press) {
        if (p.shadow != 0) {
            mShadowPaint.setColor(p.shadow);
            mShadowPaint.setMaskFilter(mShadowBlur);
            float dy = 3f * mDensity * (1f + 0.6f * press);
            LoxySquircle.draw(c, rect.left + 2f * mDensity, rect.top + dy, rect.right - 2f * mDensity, rect.bottom + dy, radius, mShadowPaint);
        }
        if (mShader == null || mSharp == null) {
            fallback(c, rect, radius, p);
            return;
        }
        mShader.setInputShader("sharp", mSharp);
        mShader.setInputShader("frosted", mFrosted);
        mShader.setFloatUniform("uRect", rect.left, rect.top, rect.right, rect.bottom);
        mShader.setFloatUniform("uRadius", radius);
        mShader.setFloatUniform("uBezel", p.bezelDp * mDensity);
        mShader.setFloatUniform("uRefract", p.refractDp * mDensity);
        mShader.setFloatUniform("uDisperse", p.dispersion);
        mShader.setFloatUniform("uFrost", p.frost);
        float ta = ((p.tint >>> 24) & 0xFF) / 255f;
        mShader.setFloatUniform("uTint", ((p.tint >> 16) & 0xFF) / 255f, ((p.tint >> 8) & 0xFF) / 255f,
                (p.tint & 0xFF) / 255f, ta);
        mShader.setFloatUniform("uLight", p.lightX, p.lightY);
        mShader.setFloatUniform("uSpec", p.specular);
        mShader.setFloatUniform("uLift", p.lift);
        mShader.setFloatUniform("uSat", p.saturation);
        mShader.setFloatUniform("uEdge", p.edgeShade);
        mShader.setFloatUniform("uPress", Math.max(0f, Math.min(1f, press)));
        mShader.setFloatUniform("uTopGlow", p.topGlow * (1f + 0.4f * Math.max(0f, Math.min(1f, press))));
        mShader.setFloatUniform("uDp", mDensity);
        mPaint.setShader(mShader);
        float pad = 2f;
        c.drawRect(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad, mPaint);
    }

    /** Older GPUs: a frosted fill with the same tint, no refraction. */
    private void fallback(Canvas c, RectF rect, float radius, Params p) {
        mPaint.setShader(null);
        mPaint.setColor(p.tint | 0x66000000);
        LoxySquircle.draw(c, rect, radius, mPaint);
    }
}
