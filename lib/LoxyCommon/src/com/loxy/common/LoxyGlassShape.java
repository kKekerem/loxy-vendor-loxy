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
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

import java.nio.ByteBuffer;

/**
 * The system glass for pictures: of a free shape (the lock screen in the editor and the gallery, where the wallpaper is in
 * the same picture and no window lies behind) and of a box (the previews of Loxy UI). The shaders and the mask are the
 * system's own, its numbers the glass file's ({@link LoxyCam}); this class has none.
 */
public final class LoxyGlassShape {
    /** The kinds of glass. */
    public static final int CLEAR = LoxyCam.CLEAR;
    public static final int LIGHT = LoxyCam.LIGHT;
    public static final int HEAVY = LoxyCam.HEAVY;

    /** The mask is made at this share of the canvas pixels. */
    private static final float MASK_SCALE = 0.5f;

    private RuntimeShader mShader;
    private Bitmap mMask;
    private String mKey = "";
    private float mLeft;
    private float mTop;
    private float mRim;
    private final float[] mBezel = new float[1];
    private final Paint mPaint = new Paint();
    private final Matrix mM = new Matrix();

    /** Gives one of the shaders below everything it takes from the glass file. */
    public static void numbers(RuntimeShader s, LoxyCam.Look l, float density) {
        s.setFloatUniform("uDp", density);
        s.setFloatUniform("uBezel", l.rim);
        s.setFloatUniform("uRefract", l.bend);
        s.setFloatUniform("uAngle", l.sin, l.cot);
        s.setFloatUniform("uDisperse", l.split);
        s.setFloatUniform("uSat", l.saturation);
        s.setFloatUniform("uLift", l.lift);
        s.setFloatUniform("uTintR", l.red);
        s.setFloatUniform("uTintG", l.green);
        s.setFloatUniform("uTintB", l.blue);
        s.setFloatUniform("uTintA", l.amount);
        s.setFloatUniform("uDye", l.up, l.down);
        s.setFloatUniform("uRead", l.read);
        s.setFloatUniform("uEdge", l.line, l.lit, l.rest, l.fall);
        s.setFloatUniform("uAlpha", 1f);
    }

    /**
     * The same for {@link #GLASS_HELD}, the glass a finger holds: on a box at {@code x}, {@code y} with corners
     * {@code radius}, as the framework's own controls have it. {@code magnify}: how much larger things look through it,
     * {@code t}: 0 as if it were not there, 1 the whole glass. Its blur and its line are the caller's.
     */
    public static void held(RuntimeShader s, LoxyCam.Look l, float x, float y, float width, float height, float radius,
            float magnify, float t) {
        s.setFloatUniform("uOrigin", x, y);
        s.setFloatUniform("uSize", width, height);
        s.setFloatUniform("uRadius", radius);
        s.setFloatUniform("uN", 2f);
        s.setFloatUniform("uBezel", l.rim);
        s.setFloatUniform("uRefract", l.bend * t);
        s.setFloatUniform("uAngle", l.sin, l.cot);
        s.setFloatUniform("uDisperse", l.split * t);
        s.setFloatUniform("uMag", (l.magnify + 1f - 1f / (1f + magnify)) * t);
        s.setFloatUniform("uSat", 1f + (l.saturation - 1f) * t);
        s.setFloatUniform("uLift", l.lift * t);
        s.setFloatUniform("uDye", l.up, l.down);
        // as clear as water: no tone and no ice over the control's own drawing, whose surroundings stay see-through
        s.setFloatUniform("uTint", 0f, 0f, 0f, 0f);
        s.setFloatUniform("uRead", 0f);
        s.setFloatUniform("uKeep", 1f);
    }

    /**
     * Draws {@code shape} as {@code glass}. {@code behind}: what is behind it, in canvas space; {@code soft}: the same as
     * this glass blurs it, null when it does not. {@code key} changes when the shape does. {@code ground}: what a glass that
     * is read itself stands on (LoxyCam.GROUND_*). {@code tint}: a colour of its own (its alpha = how strong), 0 = neutral.
     * False: this canvas cannot show it.
     */
    public boolean draw(Canvas c, Path shape, String key, Shader behind, Shader soft, float density, LoxyCam.Glass glass,
            int ground, int tint) {
        if (!c.isHardwareAccelerated()) return false;
        final float rim = glass.rimPx(density);
        if (mMask == null || !key.equals(mKey) || rim != mRim) {
            final RectF b = new RectF();
            shape.computeBounds(b, true);
            if (b.isEmpty()) return false;
            final float pad = 4f * density;
            mLeft = b.left - pad;
            mTop = b.top - pad;
            mM.setTranslate(-mLeft, -mTop);
            mM.postScale(MASK_SCALE, MASK_SCALE);
            final Path small = new Path();
            shape.transform(mM, small);
            mMask = maskBitmap(small, 0, 0, (int) Math.ceil((b.width() + 2 * pad) * MASK_SCALE),
                    (int) Math.ceil((b.height() + 2 * pad) * MASK_SCALE), rim * MASK_SCALE, 0f, mBezel);
            mKey = key;
            mRim = rim;
        }
        if (mMask == null) return false;
        if (mShader == null) mShader = new RuntimeShader(GLASS_SF_MASK);
        final BitmapShader mask = new BitmapShader(mMask, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mask.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        mM.setScale(1f / MASK_SCALE, 1f / MASK_SCALE);
        mM.postTranslate(mLeft, mTop);
        mask.setLocalMatrix(mM);
        final RuntimeShader s = mShader;
        s.setInputShader("backdrop", soft != null ? soft : behind);
        s.setInputShader("sharp", behind);
        s.setInputShader("shape", mask);
        numbers(s, glass.free(mBezel[0] / MASK_SCALE, density, ground != LoxyCam.GROUND_LIGHT, ground, tint,
                LoxyGlassHue.NEUTRAL), density);
        s.setFloatUniform("uClear", soft == null ? 1f : 0f);
        mPaint.setShader(s);
        c.drawRect(mLeft, mTop, mLeft + mMask.getWidth() / MASK_SCALE, mTop + mMask.getHeight() / MASK_SCALE, mPaint);
        return true;
    }

    // ------------------------------------------------------------------ the system's own, written by cam_sekil_uret.py
    // (Loxy-HQ/tools/cizim, from com.android.internal.loxy.LoxyMaterial: run it again after a change there, never edit here)

    public static final String GLASS_BOX = ""
            + "uniform shader backdrop;\n"
            + "uniform float4 uSeen;\n"
            + "uniform float uOx;\n"
            + "uniform float uOy;\n"
            + "uniform float uW;\n"
            + "uniform float uH;\n"
            + "uniform float uRadius;\n"
            + "uniform float uN;\n"
            + "uniform float uDp;\n"
            + "uniform float uBezel;\n"
            + "uniform float uRefract;\n"
            + "uniform float2 uAngle;\n"
            + "uniform float uDisperse;\n"
            + "uniform float uSat;\n"
            + "uniform float uLift;\n"
            + "uniform float uTintR;\n"
            + "uniform float uTintG;\n"
            + "uniform float uTintB;\n"
            + "uniform float uTintA;\n"
            + "uniform float2 uDye;\n"
            + "uniform float uRead;\n"
            + "uniform float4 uEdge;\n"
            + "uniform float uAlpha;\n"
            + LoxyGlassCode.COMMON
            + "half3 look(float2 q) {\n"
            + "  return backdrop.eval(clamp(q, uSeen.xy, uSeen.zw)).rgb;\n"
            + "}\n"
            + "float sdAt(float2 xy) {\n"
            + "  float2 b = float2(uW, uH) * 0.5;\n"
            + "  float2 q = abs(xy - float2(uOx, uOy) - b) - b + uRadius;\n"
            + "  if (uN > 2.01 && q.x > 0.0 && q.y > 0.0) {\n"
            + "    float2 m = q / max(uRadius, 1e-3);\n"
            + "    float l = pow(pow(m.x, uN) + pow(m.y, uN), 1.0 / uN);\n"
            + "    return (1.0 - l) * uRadius - min(max(q.x, q.y), 0.0);\n"
            + "  }\n"
            + "  return uRadius - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "  float sd = sdAt(xy);\n"
            + "  float cover = clamp(sd + 0.5, 0.0, 1.0);\n"
            + "  if (cover <= 0.0) return half4(0.0);\n"
            + "  float2 g = float2(sdAt(xy + float2(uDp, 0.0)) - sdAt(xy - float2(uDp, 0.0)),\n"
            + "                    sdAt(xy + float2(0.0, uDp)) - sdAt(xy - float2(0.0, uDp)));\n"
            + "  float2 n = -g / max(length(g), 1e-4);\n"
            + "  float t = clamp(1.0 - sd / max(uBezel, 1.0), 0.0, 1.0);\n"
            + "  float prof = bending(t, uAngle);\n"
            + "  float2 off = -n * prof * uRefract;\n"
            + "  half3 col;\n"
            + "  if (uDisperse > 0.001) {\n"
            + "    float2 sp = n * prof * uRefract * 0.2 * uDisperse;\n"
            + "    col = half3(look(xy + off - sp).r, look(xy + off).g, look(xy + off + sp).b);\n"
            + "  } else {\n"
            + "    col = look(xy + off);\n"
            + "  }\n"
            + "  col = sat(col, uSat);\n"
            + "  col = clamp(col + half(uLift), 0.0, 1.0);\n"
            + "  col = legible(dye(col, half3(uTintR, uTintG, uTintB), uTintA, uDye), uRead);\n"
            + "  float band = uEdge.x > 0.0 ? clamp(uEdge.x + 0.5 - sd, 0.0, 1.0) : 0.0;\n"
            + "  if (band > 0.001) {\n"
            + "    half4 k = hairline(n, uEdge.y, uEdge.z, uEdge.w) * half(band);\n"
            + "    col = k.rgb + col * (1.0 - k.a);\n"
            + "  }\n"
            + "  half a = half(clamp(cover, 0.0, 1.0) * uAlpha);\n"
            + "  return half4(col * a, a);\n"
            + "}\n";

    public static final String GLASS_HELD = ""
            + "uniform shader backdrop;\n"
            + "uniform float2 uOrigin;\n"
            + "uniform float2 uSize;\n"
            + "uniform float uRadius;\n"
            + "uniform float uN;\n"
            + "uniform float uBezel;\n"
            + "uniform float uRefract;\n"
            + "uniform float2 uAngle;\n"
            + "uniform float uDisperse;\n"
            + "uniform float uMag;\n"
            + "uniform float uSat;\n"
            + "uniform float uLift;\n"
            + "uniform half4 uTint;\n"
            + "uniform float2 uDye;\n"
            + "uniform float uRead;\n"
            // 1 when SurfaceFlinger draws the glass over other windows: here only this window's own content is
            // bent, its transparency kept (the layer underneath shows through), no second tint
            + "uniform float uKeep;\n"
            // rounded box; super-ellipse corners when uN > 2 (continuous corner), circular when uN == 2
            + "float sdShape(float2 p, float2 b, float r) {\n"
            + "  float2 q = abs(p) - b + r;\n"
            + "  if (uN > 2.01 && q.x > 0.0 && q.y > 0.0) {\n"
            + "    float2 m = q / max(r, 1e-3);\n"
            + "    float l = pow(pow(m.x, uN) + pow(m.y, uN), 1.0 / uN);\n"
            + "    return (l - 1.0) * r + min(max(q.x, q.y), 0.0);\n"
            + "  }\n"
            + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + LoxyGlassCode.COMMON
            + "half4 main(float2 xy) {\n"
            + "  float2 hb = uSize * 0.5;\n"
            + "  float2 p = xy - uOrigin - hb;\n"
            + "  float r = min(uRadius, min(hb.x, hb.y));\n"
            + "  float d = sdShape(p, hb, r);\n"
            // outside the shape: unchanged (the outline clip cuts it away)
            + "  if (d > 0.5) return backdrop.eval(xy);\n"
            + "  float e = 0.75;\n"
            + "  float2 g = float2(sdShape(p + float2(e, 0.0), hb, r) - sdShape(p - float2(e, 0.0), hb, r),\n"
            + "                    sdShape(p + float2(0.0, e), hb, r) - sdShape(p - float2(0.0, e), hb, r));\n"
            + "  float2 n = g / max(length(g), 1e-4);\n"
            // the lens: flat in the middle, its edge turns down and bends what is behind inwards
            + "  float t = clamp(1.0 + d / max(uBezel, 1.0), 0.0, 1.0);\n"
            + "  float prof = bending(t, uAngle);\n"
            + "  float2 off = -n * prof * uRefract - p * uMag * (1.0 - 0.4 * t);\n"
            + "  half4 mid = backdrop.eval(xy + off);\n"
            + "  half3 col;\n"
            + "  if (uDisperse > 0.001) {\n"
            + "    float2 sp = n * prof * uRefract * 0.2 * uDisperse;\n"
            + "    col = half3(backdrop.eval(xy + off - sp).r, mid.g, backdrop.eval(xy + off + sp).b);\n"
            + "  } else {\n"
            + "    col = mid.rgb;\n"
            + "  }\n"
            + "  if (uKeep > 0.5) {\n"
            + "    half a = mid.a;\n"
            + "    if (a < 0.002) return half4(0.0);\n"
            + "    half3 u = clamp(col / a, 0.0, 1.0);\n"
            + "    u = clamp(sat(u, uSat) + half(uLift), 0.0, 1.0);\n"
            + "    return half4(u * a, a);\n"
            + "  }\n"
            + "  col = sat(col, uSat);\n"
            + "  col = clamp(col + half(uLift), 0.0, 1.0);\n"
            // 419: one even tone over the whole glass; nothing runs inwards from the edge
            + "  return half4(legible(dye(col, uTint.rgb, float(uTint.a), uDye), uRead), 1.0);\n"
            + "}\n";

    static final String GLASS_SF_MASK = ""
            + "uniform shader backdrop;\n"
            + "uniform shader sharp;\n"
            + "uniform shader shape;\n"
            + "uniform float uDp;\n"
            + "uniform float uBezel;\n"
            + "uniform float uRefract;\n"
            + "uniform float2 uAngle;\n"
            + "uniform float uDisperse;\n"
            + "uniform float uSat;\n"
            + "uniform float uLift;\n"
            + "uniform float uTintR;\n"
            + "uniform float uTintG;\n"
            + "uniform float uTintB;\n"
            + "uniform float uTintA;\n"
            + "uniform float2 uDye;\n"
            + "uniform float uRead;\n"
            + "uniform float uClear;\n"
            + "uniform float4 uEdge;\n"
            + "uniform float uAlpha;\n"
            + LoxyGlassCode.COMMON
            + "half3 look(float2 q) {\n"
            + "  return uClear > 0.5 ? sharp.eval(q).rgb : backdrop.eval(q).rgb;\n"
            + "}\n"
            + "float sdAt(float2 q) {\n"
            + "  return (float(shape.eval(q).g) - 0.5) * 2.0 * uBezel;\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "  half4 outside = half4(0.0);\n"
            + "  half4 m = shape.eval(xy);\n"
            + "  float cover = float(m.r);\n"
            + "  if (cover < 0.004) return outside;\n"
            + "  float sd = (float(m.g) - 0.5) * 2.0 * uBezel;\n"
            + "  float2 g = float2(sdAt(xy + float2(uDp, 0.0)) - sdAt(xy - float2(uDp, 0.0)),\n"
            + "                    sdAt(xy + float2(0.0, uDp)) - sdAt(xy - float2(0.0, uDp)));\n"
            + "  float2 n = -g / max(length(g), 1e-4);\n"
            + "  float t = clamp(1.0 - sd / max(uBezel, 1.0), 0.0, 1.0);\n"
            + "  float prof = bending(t, uAngle);\n"
            + "  float2 off = -n * prof * uRefract;\n"
            + "  half3 col;\n"
            + "  if (uDisperse > 0.001) {\n"
            + "    float2 sp = n * prof * uRefract * 0.2 * uDisperse;\n"
            + "    col = half3(look(xy + off - sp).r, look(xy + off).g, look(xy + off + sp).b);\n"
            + "  } else {\n"
            + "    col = look(xy + off);\n"
            + "  }\n"
            + "  col = sat(col, uSat);\n"
            + "  col = clamp(col + half(uLift), 0.0, 1.0);\n"
            + "  col = legible(dye(col, half3(uTintR, uTintG, uTintB), uTintA, uDye), uRead);\n"
            + "  float band = uEdge.x > 0.0 ? clamp(uEdge.x + 0.5 - sd, 0.0, 1.0) : 0.0;\n"
            + "  if (band > 0.001) {\n"
            + "    half4 k = hairline(n, uEdge.y, uEdge.z, uEdge.w) * half(band);\n"
            + "    col = k.rgb + col * (1.0 - k.a);\n"
            + "  }\n"
            + "  half a = half(clamp(cover, 0.0, 1.0) * uAlpha);\n"
            + "  return mix(outside, half4(col, 1.0), a);\n"
            + "}\n";

    static final float FAR = 1e20f;
    // the worker's arrays (one worker thread: never shared)
    static float[] sIn;
    static float[] sOut;
    static int[] sPx;
    static double[] sF;
    static double[] sD;
    static int[] sV;
    static double[] sZ;

    static float freeShare() {
        return LoxyCam.now().share("kucuk.serbest_kenar");
    }

    static Bitmap maskBitmap(Path shape, int x0, int y0, int w, int h, float bezelMax, float bezelFixed,
            float[] bezOut) {
        Bitmap cov = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        Canvas cc = new Canvas(cov);
        cc.translate(-x0, -y0);
        cc.drawPath(shape, new Paint(Paint.ANTI_ALIAS_FLAG));
        int stride = cov.getRowBytes();
        byte[] a = new byte[stride * h];
        cov.copyPixelsToBuffer(ByteBuffer.wrap(a));
        cov.recycle();
        int n = w * h;
        if (sIn == null || sIn.length < n) {
            sIn = new float[n];
            sOut = new float[n];
            sPx = new int[n];
        }
        int m = Math.max(w, h);
        if (sF == null || sF.length < m) {
            sF = new double[m];
            sD = new double[m];
            sV = new int[m];
            sZ = new double[m + 1];
        }
        float[] in = sIn;
        float[] out = sOut;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean inside = (a[y * stride + x] & 0xFF) >= 128;
                in[y * w + x] = inside ? FAR : 0f;
                out[y * w + x] = inside ? 0f : FAR;
            }
        }
        edt(in, w, h);
        edt(out, w, h);
        float depth = 0f;
        for (int i = 0; i < n; i++) {
            int v = a[(i / w) * stride + (i % w)] & 0xFF;
            float sd;
            if (v > 0 && v < 255) {
                sd = v / 255f - 0.5f;
            } else if (v >= 128) {
                sd = (float) Math.sqrt(in[i]) - 0.5f;
            } else {
                sd = 0.5f - (float) Math.sqrt(out[i]);
            }
            in[i] = sd;
            if (sd > depth) depth = sd;
        }
        float bez = bezelFixed > 0f ? bezelFixed : Math.max(1.5f, Math.min(bezelMax, depth * freeShare()));
        bezOut[0] = bez;
        int[] px = sPx;
        for (int i = 0; i < n; i++) {
            int v = a[(i / w) * stride + (i % w)] & 0xFF;
            float g = 0.5f + in[i] / (2f * bez);
            int gi = Math.round(Math.max(0f, Math.min(1f, g)) * 255f);
            px[i] = 0xFF000000 | (v << 16) | (gi << 8);
        }
        Bitmap mask = Bitmap.createBitmap(px, 0, w, w, h, Bitmap.Config.ARGB_8888);
        Bitmap hw = mask.copy(Bitmap.Config.HARDWARE, false);
        mask.recycle();
        return hw;
    }

    static void edt(float[] g, int w, int h) {
        double[] f = sF;
        double[] d = sD;
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) f[y] = g[y * w + x];
            edt1(f, d, h);
            for (int y = 0; y < h; y++) g[y * w + x] = (float) d[y];
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) f[x] = g[y * w + x];
            edt1(f, d, w);
            for (int x = 0; x < w; x++) g[y * w + x] = (float) d[x];
        }
    }

    static void edt1(double[] f, double[] d, int n) {
        int[] v = sV;
        double[] z = sZ;
        int k = 0;
        v[0] = 0;
        z[0] = -Double.MAX_VALUE;
        z[1] = Double.MAX_VALUE;
        for (int q = 1; q < n; q++) {
            double s = ((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            while (s <= z[k]) {
                k--;
                s = ((f[q] + (double) q * q) - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = Double.MAX_VALUE;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) k++;
            double dq = q - v[k];
            d[q] = dq * dq + f[v[k]];
        }
    }
}
