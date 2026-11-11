/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Log
import android.view.View

/**
 * Real glass numerals for the GLASS clock (user decision 23 Oct). The numerals are a lens over
 * the lock wallpaper: their outline is turned into a height field whose slope bends (refracts)
 * a blurred copy of the wallpaper, with a frosted tint, a specular rim lit from the top left and
 * a soft inner shade. Depth: where the wallpaper's subject layer says the picture is in front,
 * the sharp wallpaper is drawn again over the numeral, so the clock passes behind the subject.
 */
class LoxyGlassNumerals(private val view: View) {

    private val density = view.resources.displayMetrics.density
    private val shader: RuntimeShader? =
        try {
            RuntimeShader(AGSL)
        } catch (t: Throwable) {
            Log.w(TAG, "Glass shader unavailable", t)
            null
        }
    private val paint = Paint()
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private var cover: Bitmap? = null
    private var height: Bitmap? = null
    private var maskKey: String? = null
    private val toLocal = Matrix()
    private val toGlobal = Matrix()
    private val rootM = Matrix()
    private val rootInv = Matrix()

    /**
     * Draws [lines] (baselines at [xs], [ys]) as glass. False when the shader or the wallpaper is
     * not available yet; the caller then draws its fallback.
     */
    fun draw(
        canvas: Canvas,
        lines: List<String>,
        xs: FloatArray,
        ys: FloatArray,
        textPaint: Paint,
        alpha: Float,
        tint: Int,
        tintAmount: Float,
        stretch: Float = 1f,
        stretchTop: Float = 0f,
        lightX: Float = DEFAULT_LIGHT_X,
        lightY: Float = DEFAULT_LIGHT_Y,
        frost: Float = DEFAULT_FROST,
    ): Boolean {
        val s = shader ?: return miss("no shader")
        if (!canvas.isHardwareAccelerated) return miss("software canvas")
        val st = LoxyGlassBackdrop.get(view.context).state ?: return miss("no wallpaper backdrop")
        if (st.sharp.isRecycled || st.blur.isRecycled) return miss("backdrop recycled")
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return false
        if (!ensureMasks(lines, xs, ys, textPaint, w, h, stretch, stretchTop)) {
            return miss("no numeral masks")
        }
        // Screen -> view-local coordinates (includes translation, scale and every parent). The
        // screen is the root of the window without its own transform: in SystemUI's remote
        // preview the root is scaled down into the preview surface, the wallpaper is not.
        toGlobal.reset()
        view.transformMatrixToGlobal(toGlobal)
        var root: View = view
        while (root.parent is View) root = root.parent as View
        if (root !== view) {
            rootM.set(root.matrix)
            rootM.postTranslate(root.left.toFloat(), root.top.toFloat())
            if (rootM.invert(rootInv)) toGlobal.postConcat(rootInv)
        }
        if (!toGlobal.invert(toLocal)) return false
        s.setInputShader("uBack", picture(st.blur, st))
        s.setInputShader("uSharp", picture(st.sharp, st))
        s.setInputShader("uCover", local(cover!!))
        s.setInputShader("uHeight", local(height!!))
        val depth = st.depth
        if (depth != null && !depth.isRecycled) {
            s.setInputShader("uDepth", picture(depth, st))
            s.setFloatUniform("uDepthOn", 1f)
        } else {
            s.setInputShader("uDepth", local(cover!!))
            s.setFloatUniform("uDepthOn", 0f)
        }
        s.setFloatUniform("uDp", density)
        s.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
        s.setFloatUniform("uDim", st.dim)
        s.setFloatUniform(
            "uTint",
            Color.red(tint) / 255f,
            Color.green(tint) / 255f,
            Color.blue(tint) / 255f,
            1f,
        )
        s.setFloatUniform("uTintAmt", tintAmount.coerceIn(0f, 1f))
        s.setFloatUniform("uLight", lightX, lightY)
        s.setFloatUniform("uFrost", frost.coerceIn(0f, 1f))
        paint.shader = s
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        return true
    }

    private var lastMiss: String? = null

    /** Logs once why the glass could not be drawn (the clock falls back to its plain look). */
    private fun miss(reason: String): Boolean {
        if (reason != lastMiss) {
            lastMiss = reason
            Log.w(TAG, "Glass numerals not drawn: $reason")
        }
        return false
    }

    fun release() {
        cover?.recycle()
        height?.recycle()
        cover = null
        height = null
        maskKey = null
    }

    /** The numeral coverage (sharp) and height field (blurred) at view size. */
    private fun ensureMasks(
        lines: List<String>,
        xs: FloatArray,
        ys: FloatArray,
        textPaint: Paint,
        w: Int,
        h: Int,
        stretch: Float,
        stretchTop: Float,
    ): Boolean {
        // The vertical stretch (adaptive time) is baked into the masks, so the wallpaper is
        // still sampled at the right place; quantised so a settling spring rebuilds them rarely.
        val st = Math.round(stretch * 200f) / 200f
        val key =
            buildString {
                append(w).append('x').append(h).append('|').append(textPaint.textSize)
                append('|').append(st).append('@').append(stretchTop)
                append('|').append(textPaint.typeface?.hashCode())
                append('|').append(textPaint.fontVariationSettings)
                for (i in lines.indices) append('|').append(lines[i]).append('@')
                    .append(xs[i]).append(',').append(ys[i])
            }
        if (key == maskKey && cover?.isRecycled == false && height?.isRecycled == false) return true
        release()
        return try {
            val c = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val hb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            maskPaint.set(textPaint)
            maskPaint.shader = null
            maskPaint.style = Paint.Style.FILL
            maskPaint.color = Color.WHITE
            maskPaint.maskFilter = null
            val cc = Canvas(c)
            cc.scale(1f, st, 0f, stretchTop)
            for (i in lines.indices) cc.drawText(lines[i], xs[i], ys[i], maskPaint)
            maskPaint.maskFilter = BlurMaskFilter(5f * density, BlurMaskFilter.Blur.NORMAL)
            val hc = Canvas(hb)
            hc.scale(1f, st, 0f, stretchTop)
            for (i in lines.indices) hc.drawText(lines[i], xs[i], ys[i], maskPaint)
            maskPaint.maskFilter = null
            cover = c
            height = hb
            maskKey = key
            true
        } catch (e: OutOfMemoryError) {
            release()
            false
        }
    }

    private fun local(b: Bitmap): BitmapShader =
        BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }

    /** A wallpaper-space bitmap mapped into view-local coordinates. */
    private fun picture(b: Bitmap, st: LoxyGlassBackdrop.State): BitmapShader {
        val m = Matrix()
        LoxyGlassBackdrop.pictureToScreen(b.width, b.height, st.screenW, st.screenH, m, st.zoom)
        m.postConcat(toLocal)
        return BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            setLocalMatrix(m)
        }
    }

    companion object {
        private const val TAG = "LoxyGlassNumerals"

        /** Light from the top left when the phone is held upright. */
        /** Frosting of the glass body (Settings > Kilit ekranı > Cam buzluluğu, 0..1). */
        const val DEFAULT_FROST = 0.18f
        const val DEFAULT_LIGHT_X = -0.55f
        const val DEFAULT_LIGHT_Y = -0.835f

        private const val AGSL =
            """
            uniform shader uBack;    // blurred lock wallpaper
            uniform shader uSharp;   // sharp lock wallpaper
            uniform shader uCover;   // numerals, sharp (alpha)
            uniform shader uHeight;  // numerals, blurred (alpha) = height field
            uniform shader uDepth;   // subject layer (r: 1 = in front of the clock)
            uniform float uDp;
            uniform float uAlpha;
            uniform float uDim;
            uniform float uDepthOn;
            uniform float4 uTint;
            uniform float uTintAmt; // 0.10 automatic, more for a chosen colour
            uniform float2 uLight;  // towards the light (screen space, unit); follows the tilt
            uniform float uFrost;   // 0 clear .. 1 frosted (Settings)

            half4 main(float2 p) {
              float cover = uCover.eval(p).a;
              float d = 0.0;
              if (uDepthOn > 0.5) d = clamp(uDepth.eval(p).r, 0.0, 1.0);
              if (cover < 0.003) {
                // A soft shadow under the glass, away from the light, so the numerals stand off
                // the picture; hidden where the subject is in front.
                float sh = uHeight.eval(p + uLight * 4.0 * uDp).a;
                float sa = sh * 0.20 * uAlpha * (1.0 - d);
                return half4(0.0, 0.0, 0.0, sa);
              }
              float e = 1.5 * uDp;
              float hx = uHeight.eval(p + float2(e, 0.0)).a - uHeight.eval(p - float2(e, 0.0)).a;
              float hy = uHeight.eval(p + float2(0.0, e)).a - uHeight.eval(p - float2(0.0, e)).a;
              float2 n = float2(hx, hy);
              float len = length(n);
              float slope = clamp(len * 4.0, 0.0, 1.0);
              float2 dir = n / max(len, 0.0001);
              // Lens: the wallpaper bends towards the inside at the edges, with a little
              // dispersion (red and blue split apart like real glass).
              float2 refr = -dir * slope * 22.0 * uDp;
              float r = uBack.eval(p + refr * 1.10).r;
              float g = uBack.eval(p + refr).g;
              float b = uBack.eval(p + refr * 0.90).b;
              float3 glass = float3(r, g, b) * (1.0 - uDim);
              // Body: frosted, a touch brighter than what is behind it (readable on any picture).
              glass = mix(glass, float3(1.0), 0.08 + uFrost * 0.55);
              glass = mix(glass, uTint.rgb, uTintAmt);
              // Light: a bright specular rim on the edge facing the light, a soft inner shadow
              // on the other side, a faint fresnel glow all along the edge.
              float facing = clamp(dot(dir, uLight), 0.0, 1.0);
              float away = clamp(dot(dir, -uLight), 0.0, 1.0);
              glass += pow(facing, 1.5) * slope * 0.85;
              glass += slope * 0.10;
              glass -= away * slope * 0.16;
              glass = clamp(glass, 0.0, 1.0);
              float a = cover * uAlpha;
              float3 col = glass;
              if (uDepthOn > 0.5) {
                // Depth: where the picture's subject is in front, show the wallpaper itself.
                float3 sharp = float3(uSharp.eval(p).rgb) * (1.0 - uDim);
                col = mix(col, sharp, d);
                a = mix(a, cover, d);
              }
              return half4(half3(col * a), half(a));
            }
            """
    }
}
