/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxySquircle
import com.loxy.drawing.pick.PickKit.Companion.lerp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Item 391: the shape of all widgets. The clock and the battery on square widgets and the day on a wide one, as the
 * launcher cuts them (LoxyWidgetShape); the outline itself grows from the old shape into the new one.
 */
class WidgetShapeScene : PickScene() {
    override val stageHeight = 300f
    override val still = true
    private val r = RectF()
    private val ring = RectF()
    private val shape = Path()

    /** How far each outline is from the widget's middle in [RAYS] directions, for a widget of [WIDE] : 1 or a square one. */
    private val seen = HashMap<String, FloatArray>()

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        k.wall(c, r, 1.6f)
        val side = min(r.width() * 0.58f, r.height() * 0.46f)
        val gap = (r.height() - side - side * 0.62f) / 3f
        this.r.set(r.centerX() - side / 2f, r.top + gap, r.centerX() + side / 2f, r.top + gap + side)
        widget(c, 0, false, value, value, 1f, k)
        val w = min(side * 0.62f * WIDE, r.width() - gap * 1.4f)
        this.r.set(r.centerX() - w / 2f, r.bottom - gap - w / WIDE, r.centerX() + w / 2f, r.bottom - gap)
        widget(c, 2, true, value, value, 1f, k)
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, r, 1.1f)
        val gap = k.dp(16f)
        val low = k.dp(92f)
        val side = min(r.height() - low - 3f * gap, (r.width() - 3f * gap) / 2f)
        val left = r.centerX() - side - gap / 2f
        for (i in 0..1) {
            this.r.set(left + i * (side + gap), r.top + gap, left + i * (side + gap) + side, r.top + gap + side)
            widget(c, i, false, from, to, p, k)
        }
        this.r.set(left, r.bottom - gap - low, left + 2f * side + gap, r.bottom - gap)
        widget(c, 2, true, from, to, p, k)
    }

    /** Widget [i] on [r]. */
    private fun widget(c: Canvas, i: Int, wide: Boolean, from: String, to: String, p: Float, k: PickKit) {
        val a = rays(from, wide)
        val b = rays(to, wide)
        val half = r.height() / 2f
        val inset = LoxyEdge.inset(k.unit)
        val body = LoxyColors.ramp(k.dark).cell
        for (edge in 0..1) {
            shape.rewind()
            for (n in 0 until RAYS) {
                val d = lerp(a[n], b[n], p) * half - if (edge == 1) inset else 0f
                val angle = 2f * PI.toFloat() * n / RAYS
                val x = r.centerX() + cos(angle) * d
                val y = r.centerY() + sin(angle) * d
                if (n == 0) shape.moveTo(x, y) else shape.lineTo(x, y)
            }
            shape.close()
            if (edge == 0) {
                k.fill.shader = null
                k.fill.color = body
                c.drawPath(shape, k.fill)
            } else {
                LoxyEdge.draw(c, shape, r, half, body, 1f, k.unit)
            }
        }
        val u = r.height() / k.unit
        when (i) {
            0 -> k.label(c, k.time, r.centerX(), r.centerY() + r.height() * 0.105f, u * 0.3f, 600, k.ink, maxWidth = r.width() * 0.86f)
            1 -> {
                val d = r.height() * 0.29f
                k.line.strokeWidth = r.height() * 0.07f
                k.line.color = LoxyDesign.withAlpha(k.ink, 0.14f)
                c.drawCircle(r.centerX(), r.centerY(), d, k.line)
                k.line.color = LoxyColors.pick(LoxyColors.GREEN, k.dark)
                ring.set(r.centerX() - d, r.centerY() - d, r.centerX() + d, r.centerY() + d)
                c.drawArc(ring, -90f, 3.6f * k.level, false, k.line)
                k.label(c, k.level.toString(), r.centerX(), r.centerY() + r.height() * 0.067f, u * 0.19f, 620, k.ink)
            }
            else -> {
                val now = Date()
                val day = SimpleDateFormat("d", Locale.getDefault()).format(now)
                val size = u * 0.46f
                val x = r.left + r.height() * 0.52f
                k.label(c, day, x, r.centerY() + r.height() * 0.165f, size, 640, k.ink)
                val words = x + r.height() * 0.42f
                val room = r.right - words - r.height() * 0.3f
                k.label(c, SimpleDateFormat("EEEE", Locale.getDefault()).format(now), words, r.centerY() - r.height() * 0.03f, u * 0.2f, 600,
                    k.ink, Paint.Align.LEFT, room)
                k.label(c, SimpleDateFormat("MMMM", Locale.getDefault()).format(now), words, r.centerY() + r.height() * 0.21f, u * 0.17f, 450,
                    k.ink2, Paint.Align.LEFT, room)
            }
        }
    }

    /** Measured from the outline the launcher uses, in halves of the widget's height. */
    private fun rays(value: String, wide: Boolean): FloatArray = seen.getOrPut("$value $wide") {
        val w = if (wide) WIDE else 1f
        val box = RectF(0f, 0f, 200f * w, 200f)
        val points = outline(value, wide, box).approximate(0.05f)
        val n = points.size / 3
        FloatArray(RAYS) { i ->
            val angle = 2f * PI.toFloat() * i / RAYS
            val dx = cos(angle)
            val dy = sin(angle)
            var far = 0f
            for (j in 0 until n) {
                val m = (j + 1) % n
                val ax = points[3 * j + 1] - box.centerX()
                val ay = points[3 * j + 2] - box.centerY()
                val ex = points[3 * m + 1] - box.centerX() - ax
                val ey = points[3 * m + 2] - box.centerY() - ay
                val cross = dx * ey - dy * ex
                if (abs(cross) < 1e-6f) continue
                val along = (ax * ey - ay * ex) / cross
                val on = (ax * dy - ay * dx) / cross
                if (on in -0.001f..1.001f && along > far) far = along
            }
            far / 100f
        }
    }

    /** What the launcher cuts a widget on [box] to; a shape that does not suit a wide widget leaves it the usual corner. */
    private fun outline(value: String, wide: Boolean, box: RectF): Path {
        val low = min(box.width(), box.height())
        val p = Path()
        when {
            value == PILL -> LoxySquircle.addRect(p, box, low / 2f, 2f)
            value == ROUND -> LoxySquircle.addRect(p, box, low * 0.4f, LoxySquircle.N_CARD)
            value == ARCH -> return library(p, ARCH_LINES, box)
            value == COOKIE && !wide -> return library(p, COOKIE_LINES, box)
            else -> LoxySquircle.addRect(p, box, low * USUAL, LoxySquircle.N_CARD)
        }
        return p
    }

    /** A shape of the launcher's library (ShapesProvider): its start, then curves, in a box of 100 x 100. */
    private fun library(p: Path, at: FloatArray, box: RectF): Path {
        val x = box.width() / 100f
        val y = box.height() / 100f
        p.moveTo(at[0] * x, at[1] * y)
        var i = 2
        while (i + 5 < at.size) {
            p.cubicTo(at[i] * x, at[i + 1] * y, at[i + 2] * x, at[i + 3] * y, at[i + 4] * x, at[i + 5] * y)
            i += 6
        }
        p.close()
        return p
    }

    private companion object {
        const val ROUND = "round"
        const val PILL = "pill"
        const val ARCH = "arch"
        const val COOKIE = "four_sided_cookie"
        const val RAYS = 240
        const val WIDE = 2.6f
        /** The system's corner for widgets, as a share of a small square one's side. */
        const val USUAL = 0.19f

        val ARCH_LINES = floatArrayOf(50f, 0f, 77.614f, 0f, 100f, 22.386f, 100f, 50f, 100f, 85.471f, 100f, 86.476f, 99.9f, 87.321f,
            99.116f, 93.916f, 93.916f, 99.116f, 87.321f, 99.9f, 86.476f, 100f, 85.471f, 100f, 83.46f, 100f,
            60f, 100f, 40f, 100f, 16.54f, 100f, 14.529f, 100f, 13.524f, 100f, 12.679f, 99.9f, 6.084f, 99.116f, 0.884f, 93.916f, 0.1f, 87.321f,
            0f, 86.476f, 0f, 85.471f, 0f, 83.46f, 0f, 72f, 0f, 61f, 0f, 50f, 0f, 22.386f, 22.386f, 0f, 50f, 0f)
        val COOKIE_LINES = floatArrayOf(39.888f, 4.517f, 46.338f, 7.319f, 53.662f, 7.319f, 60.112f, 4.517f, 61.276f, 4.011f, 62.44f, 3.506f, 63.605f, 3f,
            84.733f, -6.176f, 106.176f, 15.268f, 97f, 36.395f, 96.494f, 37.559f, 95.989f, 38.724f, 95.483f, 39.888f,
            92.681f, 46.338f, 92.681f, 53.662f, 95.483f, 60.112f, 95.989f, 61.276f, 96.494f, 62.44f, 97f, 63.605f,
            106.176f, 84.732f, 84.733f, 106.176f, 63.605f, 97f, 62.44f, 96.494f, 61.276f, 95.989f, 60.112f, 95.483f,
            53.662f, 92.681f, 46.338f, 92.681f, 39.888f, 95.483f, 38.724f, 95.989f, 37.559f, 96.494f, 36.395f, 97f,
            15.267f, 106.176f, -6.176f, 84.732f, 3f, 63.605f, 3.506f, 62.44f, 4.011f, 61.276f, 4.517f, 60.112f,
            7.319f, 53.662f, 7.319f, 46.338f, 4.517f, 39.888f, 4.011f, 38.724f, 3.506f, 37.559f, 3f, 36.395f,
            -6.176f, 15.268f, 15.267f, -6.176f, 36.395f, 3f, 37.559f, 3.506f, 38.724f, 4.011f, 39.888f, 4.517f)
    }
}
