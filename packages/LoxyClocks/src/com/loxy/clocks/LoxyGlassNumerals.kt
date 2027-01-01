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
 * Item 259 (16 Dec): the numerals of the GLASS clock are the SYSTEM glass now (a view whose outline is their path,
 * place "kilit_saat"; the framework bends what is really behind them every frame, SurfaceFlinger with a free-shape
 * mask). What stays here is the DEPTH layer: where the wallpaper's subject is in front of the clock, the subject
 * (the sharp wallpaper cut by the subject mask) is drawn over the glass, only where the glass and its shadow are.
 */
class LoxyGlassNumerals(private val view: View) {

    private val density = view.resources.displayMetrics.density
    private val shader: RuntimeShader? =
        try {
            RuntimeShader(AGSL)
        } catch (t: Throwable) {
            Log.w(TAG, "Subject shader unavailable", t)
            null
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cover: Bitmap? = null
    private var height: Bitmap? = null
    private var maskKey: String? = null
    private val toLocal = Matrix()
    private val toGlobal = Matrix()
    private val rootM = Matrix()
    private val rootInv = Matrix()
    /** Item 308: coverage everywhere (the moving outline does the cutting). */
    private val full = android.graphics.LinearGradient(0f, 0f, 1f, 0f, Color.WHITE, Color.WHITE, Shader.TileMode.CLAMP)
    private val stretched = android.graphics.Path()
    private val stretchM = Matrix()

    /**
     * Draws the wallpaper's subject over the glass numerals ([path], view pixels, unstretched; [key] changes with
     * it). [moving]: the numerals' outline while they roll (item 308); it then cuts the subject itself, no masks are
     * built for a single frame. Nothing when the wallpaper has no subject layer (or it is not readable): then the numerals are simply in
     * front.
     */
    fun drawSubject(
        canvas: Canvas,
        path: android.graphics.Path,
        key: String,
        alpha: Float,
        stretch: Float = 1f,
        stretchTop: Float = 0f,
        moving: android.graphics.Path? = null,
    ): Boolean {
        val s = shader ?: return false
        val st = subject() ?: return false
        val depth = st.depth ?: return false
        val w = view.width
        val h = view.height
        if (moving == null && !ensureMasks(path, key, w, h, stretch, stretchTop)) return false
        if (!toLocal(canvas)) return false
        s.setInputShader("uSharp", picture(st.sharp, st))
        s.setInputShader("uCover", if (moving == null) local(cover!!) else full)
        s.setInputShader("uHeight", if (moving == null) local(height!!) else full)
        s.setInputShader("uDepth", picture(depth, st))
        s.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
        s.setFloatUniform("uDim", st.dim)
        paint.shader = s
        if (moving == null) {
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        } else {
            stretched.set(moving)
            if (stretch != 1f) {
                stretchM.setScale(1f, stretch, 0f, stretchTop)
                stretched.transform(stretchM)
            }
            canvas.drawPath(stretched, paint)
        }
        paint.shader = null
        return true
    }

    /**
     * Item 317.13: takes the wallpaper's subject out of matt numerals that were just drawn into a layer of [canvas], so
     * that they stand behind it like glass ones. [amount] 0..1: on the way to a black AOD the numerals become whole.
     */
    fun cutSubject(canvas: Canvas, amount: Float) {
        val s = shader ?: return
        val st = subject() ?: return
        if (!toLocal(canvas)) return
        s.setInputShader("uSharp", full)
        s.setInputShader("uCover", full)
        s.setInputShader("uHeight", full)
        s.setInputShader("uDepth", picture(st.depth!!, st))
        s.setFloatUniform("uAlpha", amount.coerceIn(0f, 1f))
        s.setFloatUniform("uDim", 0f)
        paint.shader = s
        paint.blendMode = android.graphics.BlendMode.DST_OUT
        canvas.drawRect(0f, 0f, view.width.toFloat(), view.height.toFloat(), paint)
        paint.blendMode = null
        paint.shader = null
    }

    /** The wallpaper with its subject layer, null when there is none to draw. */
    fun subject(): LoxyGlassBackdrop.State? {
        val st = LoxyGlassBackdrop.get(view.context).state ?: return null
        val depth = st.depth ?: return null
        return if (st.sharp.isRecycled || depth.isRecycled || view.width <= 0 || view.height <= 0) null else st
    }

    /**
     * Screen -> view-local coordinates (includes translation, scale and every parent). The screen is the root of the
     * window without its own transform: in SystemUI's remote preview the root is scaled down into the preview surface,
     * the wallpaper is not.
     */
    private fun toLocal(canvas: Canvas): Boolean {
        if (!canvas.isHardwareAccelerated) return false
        toGlobal.reset()
        view.transformMatrixToGlobal(toGlobal)
        var root: View = view
        while (root.parent is View) root = root.parent as View
        if (root !== view) {
            rootM.set(root.matrix)
            rootM.postTranslate(root.left.toFloat(), root.top.toFloat())
            if (rootM.invert(rootInv)) toGlobal.postConcat(rootInv)
        }
        return toGlobal.invert(toLocal)
    }

    fun release() {
        cover?.recycle()
        height?.recycle()
        cover = null
        height = null
        maskKey = null
    }

    /** The numeral coverage (sharp) and its reach with the glass shadow (blurred) at view size. */
    private fun ensureMasks(
        path: android.graphics.Path,
        pathKey: String,
        w: Int,
        h: Int,
        stretch: Float,
        stretchTop: Float,
    ): Boolean {
        // The vertical stretch (adaptive time) is baked into the masks, as the glass view is scaled the same way;
        // quantised so a settling spring rebuilds them rarely.
        val st = Math.round(stretch * 200f) / 200f
        val key = "$w x $h|$st@$stretchTop|$pathKey"
        if (key == maskKey && cover?.isRecycled == false && height?.isRecycled == false) return true
        release()
        return try {
            val c = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            val hb = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            maskPaint.shader = null
            maskPaint.style = Paint.Style.FILL
            maskPaint.color = Color.WHITE
            maskPaint.maskFilter = null
            val cc = Canvas(c)
            cc.scale(1f, st, 0f, stretchTop)
            cc.drawPath(path, maskPaint)
            maskPaint.maskFilter = BlurMaskFilter(5f * density, BlurMaskFilter.Blur.NORMAL)
            val hc = Canvas(hb)
            hc.scale(1f, st, 0f, stretchTop)
            hc.drawPath(path, maskPaint)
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
        LoxyGlassBackdrop.pictureToScreen(b.width, b.height, st, m, view)
        m.postConcat(toLocal)
        return BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            setLocalMatrix(m)
        }
    }

    companion object {
        private const val TAG = "LoxyGlassNumerals"


        private const val AGSL =
            """
            uniform shader uSharp;   // sharp lock wallpaper
            uniform shader uCover;   // numerals, sharp (alpha)
            uniform shader uHeight;  // numerals, blurred (alpha): the reach of the glass shadow
            uniform shader uDepth;   // subject layer (r: 1 = in front of the clock)
            uniform float uAlpha;
            uniform float uDim;

            half4 main(float2 p) {
              float c = clamp(max(uCover.eval(p).a, uHeight.eval(p).a * 2.0), 0.0, 1.0);
              if (c < 0.003) return half4(0.0);
              float d = clamp(uDepth.eval(p).r, 0.0, 1.0);
              float a = c * d * uAlpha;
              if (a < 0.002) return half4(0.0);
              half3 col = half3(uSharp.eval(p).rgb) * half(1.0 - uDim);
              return half4(col * half(a), half(a));
            }
            """
    }
}
