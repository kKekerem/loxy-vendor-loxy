/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.matrix

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 399.2: the LED matrix. Hundreds of fine round lights instead of a 10 x 10 grid, each of them a light with a
 * springy will of its own: it comes on quickly and goes out slowly, and a new picture spreads from where it starts.
 *
 * Whatever is to be seen is drawn as usual, a unit being one light ([show]); how much of a light it covers is how
 * bright that light gets, so a numeral has round corners here too. Nothing is computed while nothing changes.
 */
class DotPanel(val cols: Int, val rows: Int, private val shape: Int = CAPSULE) {
    private val count = cols * rows
    private val now = FloatArray(count)
    private val goal = FloatArray(count)
    private val speed = FloatArray(count)
    private val wait = FloatArray(count)
    /** 0..1: how much of the panel is there; it thins out towards its edge, so it ends without a border. */
    private val there = FloatArray(count) { i -> edge(i % cols, i / cols) }
    private val fine = Bitmap.createBitmap(cols * FINE, rows * FINE, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(cols * FINE * rows * FINE)
    private val into = Canvas(fine)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val points = Array(STEPS + 1) { FloatArray(count * 2) }
    private val filled = IntArray(STEPS + 1)

    /**
     * The panel shall show what [draw] draws, a light being 1 x 1. The change spreads from [x], [y] (in lights);
     * [spread]: seconds from there to the far end, 0 = everywhere at once.
     */
    fun show(x: Float = cols / 2f, y: Float = rows / 2f, spread: Float = 0f, draw: (Canvas) -> Unit) {
        into.drawColor(0, PorterDuff.Mode.CLEAR)
        val n = into.save()
        into.scale(FINE.toFloat(), FINE.toFloat())
        draw(into)
        into.restoreToCount(n)
        fine.getPixels(pixels, 0, cols * FINE, 0, 0, cols * FINE, rows * FINE)
        val far = hypot(max(x, cols - x), max(y, rows - y))
        for (r in 0 until rows) for (q in 0 until cols) {
            var sum = 0
            for (b in 0 until FINE) {
                val line = (r * FINE + b) * cols * FINE + q * FINE
                for (a in 0 until FINE) sum += pixels[line + a] ushr 24
            }
            val i = r * cols + q
            val v = crisp(sum / (255f * FINE * FINE)) * min(1f, there[i] * 3f)
            if (abs(v - goal[i]) > 0.01f) {
                goal[i] = v
                wait[i] = if (spread > 0f) spread * hypot(q + 0.5f - x, r + 0.5f - y) / far else 0f
            }
        }
    }

    /** The lights are where they should be, without a way there. */
    fun settle() {
        goal.copyInto(now)
        speed.fill(0f)
        wait.fill(0f)
    }

    /** [dt] seconds later. False = every light has arrived and nothing has to be drawn again. */
    fun step(dt: Float): Boolean {
        var moving = false
        val h = min(dt, 0.05f)
        for (i in 0 until count) {
            if (wait[i] > 0f) {
                wait[i] -= h
                moving = true
                continue
            }
            val way = goal[i] - now[i]
            if (way == 0f && speed[i] == 0f) continue
            // on in a blink, out like a glowing wire
            val k = if (way > 0f) ON else OFF
            val c = 2f * kotlin.math.sqrt(k)
            // two half steps keep the quick spring steady at 60 frames a second
            repeat(2) {
                speed[i] += ((goal[i] - now[i]) * k - speed[i] * c) * h / 2f
                now[i] += speed[i] * h / 2f
            }
            if (abs(goal[i] - now[i]) < 0.003f && abs(speed[i]) < 0.02f) {
                now[i] = goal[i]
                speed[i] = 0f
            } else moving = true
        }
        return moving
    }

    /** The side of the square a light has in [r]. */
    fun pitch(r: RectF) = min(r.width() / cols, r.height() / rows)

    /** [color]: the lights. [ghost]: how much of a light that is out can be seen. [strength] 0..1: all of them. */
    fun draw(c: Canvas, r: RectF, color: Int, ghost: Float = GHOST, strength: Float = 1f) {
        val p = pitch(r)
        val left = r.centerX() - p * cols / 2f + p / 2f
        val top = r.centerY() - p * rows / 2f + p / 2f
        filled.fill(0)
        for (i in 0 until count) {
            val x = left + p * (i % cols)
            val y = top + p * (i / cols)
            // step 0: the light is out; its place shows as faintly as the panel is there
            val v = now[i].coerceIn(0f, 1f)
            val s = if (v < 0.03f) { if (there[i] < 0.12f) continue else 0 } else max(1, (v * STEPS).roundToInt())
            val at = filled[s]
            points[s][at] = x
            points[s][at + 1] = y
            filled[s] = at + 2
        }
        if (ghost > 0f && filled[0] > 0) {
            pen.color = Color.WHITE
            pen.strokeWidth = p * 0.36f
            // the ghost thins out to the edge: three depths are enough for the eye
            for (depth in 1..3) {
                pen.alpha = (255 * ghost * strength * depth / 3f).roundToInt()
                var n = 0
                var q = 0
                while (q < filled[0]) {
                    val i = ((points[0][q + 1] - top) / p).roundToInt() * cols + ((points[0][q] - left) / p).roundToInt()
                    val d = if (there[i] > 0.75f) 3 else if (there[i] > 0.4f) 2 else 1
                    if (d == depth) {
                        spare[n] = points[0][q]
                        spare[n + 1] = points[0][q + 1]
                        n += 2
                    }
                    q += 2
                }
                if (n > 0) c.drawPoints(spare, 0, n, pen)
            }
        }
        pen.color = color
        for (s in 1..STEPS) {
            if (filled[s] == 0) continue
            val v = s / STEPS.toFloat()
            if (v > 0.6f) {
                // the light around a bright light, drawn as a second, larger one
                pen.strokeWidth = p * 1.5f
                pen.alpha = (Color.alpha(color) * strength * 0.10f * v).roundToInt()
                c.drawPoints(points[s], 0, filled[s], pen)
            }
            pen.strokeWidth = p * (0.44f + 0.34f * v)
            pen.alpha = (Color.alpha(color) * strength * (0.20f + 0.80f * v)).roundToInt()
            c.drawPoints(points[s], 0, filled[s], pen)
        }
    }

    private val spare = FloatArray(count * 2)

    private fun crisp(v: Float): Float {
        val t = ((v - 0.22f) / 0.56f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** How far inside the panel's shape a light is, over the last three lights before its edge. */
    private fun edge(q: Int, r: Int): Float {
        val x = q + 0.5f - cols / 2f
        val y = r + 0.5f - rows / 2f
        val w = cols / 2f
        val h = rows / 2f
        val inside = when (shape) {
            ROUND -> min(w, h) - hypot(x, y)
            FREE -> 0f
            else -> {
                val radius = min(h, w) * CORNER
                val dx = max(0f, abs(x) - (w - radius))
                val dy = max(0f, abs(y) - (h - radius))
                radius - hypot(dx, dy)
            }
        }
        return if (shape == FREE) 1f else (inside / 4f).coerceIn(0f, 1f)
    }

    companion object {
        const val CAPSULE = 0
        const val ROUND = 1
        /** No panel to be seen: only the lights that are on. */
        const val FREE = 2
        const val GHOST = 0.13f

        private const val FINE = 4
        private const val STEPS = 12
        private const val CORNER = 0.62f
        private const val ON = 900f
        private const val OFF = 120f
    }
}
