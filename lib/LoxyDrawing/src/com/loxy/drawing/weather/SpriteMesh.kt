/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.weather

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Many small things of one frame in one call: one mesh, one small texture of four pictures side by side. [light] = what
 * is drawn shines, it is added to what lies under it.
 */
internal class SpriteMesh(private val most: Int, private val light: Boolean = false) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val verts = FloatArray(most * 8)
    private val texs = FloatArray(most * 8)
    private val colors = IntArray(most * 4)
    private val order = ShortArray(most * 6)
    private var quads = 0

    init {
        for (i in 0 until most) {
            val v = 4 * i
            val o = 6 * i
            order[o] = v.toShort()
            order[o + 1] = (v + 1).toShort()
            order[o + 2] = (v + 2).toShort()
            order[o + 3] = (v + 1).toShort()
            order[o + 4] = (v + 3).toShort()
            order[o + 5] = (v + 2).toShort()
        }
    }

    fun clear() {
        quads = 0
    }

    fun quad(l: Float, t: Float, r: Float, b: Float, of: Int, color: Int) {
        if (quads >= most || color ushr 24 == 0) return
        val i = 8 * quads
        verts[i] = l; verts[i + 1] = t
        verts[i + 2] = r; verts[i + 3] = t
        verts[i + 4] = l; verts[i + 5] = b
        verts[i + 6] = r; verts[i + 7] = b
        texture(i, of)
        colors.fill(color, 4 * quads, 4 * quads + 4)
        quads++
    }

    /** From its head to its tail. */
    fun streak(hx: Float, hy: Float, tx: Float, ty: Float, w: Float, alpha: Int, color: Int) {
        if (quads >= most || alpha <= 0) return
        val dx = hx - tx
        val dy = hy - ty
        val l = max(1e-3f, sqrt(dx * dx + dy * dy))
        val nx = -dy / l * w / 2f
        val ny = dx / l * w / 2f
        val i = 8 * quads
        verts[i] = tx + nx; verts[i + 1] = ty + ny
        verts[i + 2] = tx - nx; verts[i + 3] = ty - ny
        verts[i + 4] = hx + nx; verts[i + 5] = hy + ny
        verts[i + 6] = hx - nx; verts[i + 7] = hy - ny
        texture(i, STREAK)
        colors.fill(tint(color, alpha), 4 * quads, 4 * quads + 4)
        quads++
    }

    /** A piece of a longer trail: even from end to end, each end with its own colour. */
    fun line(ax: Float, ay: Float, bx: Float, by: Float, aw: Float, bw: Float, a: Int, b: Int) {
        if (quads >= most || (a ushr 24 == 0 && b ushr 24 == 0)) return
        val dx = ax - bx
        val dy = ay - by
        val l = max(1e-3f, sqrt(dx * dx + dy * dy))
        val nx = -dy / l / 2f
        val ny = dx / l / 2f
        val i = 8 * quads
        verts[i] = bx + nx * bw; verts[i + 1] = by + ny * bw
        verts[i + 2] = bx - nx * bw; verts[i + 3] = by - ny * bw
        verts[i + 4] = ax + nx * aw; verts[i + 5] = ay + ny * aw
        verts[i + 6] = ax - nx * aw; verts[i + 7] = ay - ny * aw
        val left = STREAK * CELL + 1f
        val right = (STREAK + 1) * CELL - 1f
        val row = 0.88f * CELL
        for (k in 0..3) {
            texs[i + 2 * k] = if (k and 1 == 0) left else right
            texs[i + 2 * k + 1] = row
        }
        colors[4 * quads] = b
        colors[4 * quads + 1] = b
        colors[4 * quads + 2] = a
        colors[4 * quads + 3] = a
        quads++
    }

    private fun texture(i: Int, of: Int) {
        val l = of * CELL + 1f
        val r = (of + 1) * CELL - 1f
        texs[i] = l; texs[i + 1] = 1f
        texs[i + 2] = r; texs[i + 3] = 1f
        texs[i + 4] = l; texs[i + 5] = CELL - 1f
        texs[i + 6] = r; texs[i + 7] = CELL - 1f
    }

    fun flush(c: Canvas) {
        if (quads == 0) return
        if (paint.shader == null) {
            paint.shader = BitmapShader(sprites, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
            paint.blendMode = if (light) BlendMode.PLUS else BlendMode.SRC_OVER
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, 8 * quads, verts, 0, texs, 0, colors, 0, order, 0, 6 * quads, paint)
        quads = 0
    }

    companion object {
        const val STREAK = 0
        const val DOT = 1
        const val SOFT = 2
        const val RING = 3
        private const val CELL = 64

        fun tint(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha.coerceIn(0, 255) shl 24)

        private val sprites by lazy {
            val px = IntArray(4 * CELL * CELL)
            for (y in 0 until CELL) for (x in 0 until CELL) {
                val u = ((x + 0.5f) / CELL) * 2f - 1f
                val v = ((y + 0.5f) / CELL) * 2f - 1f
                val r = sqrt(u * u + v * v)
                val way = (v + 1f) / 2f
                var along = way.pow(1.8f)
                if (way > 0.9f) along *= 1f - (way - 0.9f) / 0.1f * 0.75f
                val at = y * 4 * CELL
                put(px, at + STREAK * CELL + x, along * exp(-u * u * 5f))
                put(px, at + DOT * CELL + x, 1f - smooth(0.55f, 0.98f, r))
                put(px, at + SOFT * CELL + x, (exp(-r * r * 3.2f) - 0.04f) / 0.96f)
                put(px, at + RING * CELL + x, exp(-((r - 0.78f) / 0.12f).pow(2)) * (1f - smooth(0.92f, 1f, r)))
            }
            Bitmap.createBitmap(px, 4 * CELL, CELL, Bitmap.Config.ARGB_8888)
        }

        private fun put(px: IntArray, at: Int, a: Float) {
            px[at] = ((255 * a.coerceIn(0f, 1f)).roundToInt() shl 24) or 0xFFFFFF
        }

        private fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
