/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.ai

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SweepGradient
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.pick.PickSpring
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Item 351.1: the mark of Loxy AI: the Loxy crystal, leaning the same way, but with every corner round and made of
 * light instead of glass. At rest it stands still. While Loxy AI thinks the light runs through it, while it listens it
 * breathes with the voice, and when an answer begins it opens once.
 *
 * Three ways of drawing it ([style]); the user chooses one.
 */
class AiMark(var style: Int = STONE) {
    /** 0 at rest, 1 while the light runs. */
    private val run = PickSpring(0f, 60f, 1f)

    /** How loud it is, or how far it is pressed in; at rest 0. */
    private val swell = PickSpring(0f, 420f, 0.62f)

    /** A new answer: opens and settles. */
    private val beat = PickSpring(0f, 260f, 0.42f)

    private var turn = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweep = SweepGradient(0f, 0f, AiTone.ROUND, AiTone.STOPS)
    private val spin = Matrix()
    private val shape = Path()

    fun think(on: Boolean) {
        run.target = if (on) 1f else 0f
    }

    /** 0..1: how loud the voice is. */
    fun voice(level: Float) {
        swell.target = level
    }

    fun answer() {
        beat.value = max(beat.value, 1f)
        beat.target = 0f
    }

    fun step(dt: Float): Boolean {
        run.step(dt)
        swell.step(dt)
        beat.step(dt)
        turn = (turn + dt * run.value * 0.62f) % 1f
        return run.moving || swell.moving || beat.moving || run.value > 0.002f
    }

    /** Drawn in a square of [size] round ([x], [y]). */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, alpha: Float = 1f) {
        if (size < 1f || alpha <= 0.003f) return
        val s = c.save()
        c.translate(x, y)
        val z = size / 100f * (1f + 0.10f * swell.value + 0.12f * beat.value)
        c.scale(z, z)
        val a = (255 * min(1f, alpha)).toInt()
        when (style) {
            RING -> ring(c, a)
            CROSS -> cross(c, a)
            else -> stone(c, a)
        }
        c.restoreToCount(s)
    }

    /** The crystal in its three faces. The light goes from face to face: each opens a little as it passes. */
    private fun stone(c: Canvas, a: Int) {
        val g = faces
        for (i in 0 until 3) {
            val near = lift(i)
            val out = 1.4f + 5.2f * near + 3f * swell.value + 5f * beat.value
            val s = c.save()
            c.translate(OUT_X[i] * out, OUT_Y[i] * out)
            fill.shader = g[i]
            fill.alpha = a
            c.drawPath(facePath(i), fill)
            // the light on the face itself
            val white = 0.42f * near
            if (white > 0.004f) {
                fill.shader = null
                fill.color = 0xFFFFFFFF.toInt()
                fill.alpha = (a * white).toInt()
                c.drawPath(facePath(i), fill)
            }
            c.restoreToCount(s)
        }
    }

    /** How near the running light is to face [i], 0..1. */
    private fun lift(i: Int): Float {
        val d = abs(((turn * 1.5f - i / 3f) % 1f + 1.5f) % 1f - 0.5f)
        val k = max(0f, 1f - d / 0.34f)
        return k * k * (3f - 2f * k) * run.value
    }

    /** The outline only: a band of light of one width; while it thinks it swells where the light is. */
    private fun ring(c: Canvas, a: Int) {
        spin.setRotate(-20f + turn * 360f)
        sweep.setLocalMatrix(spin)
        fill.shader = sweep
        fill.alpha = a
        shape.rewind()
        shape.fillType = Path.FillType.EVEN_ODD
        add(shape, 0f, 0f, 47f, 0.5f)
        val u = turn * 2f * PI.toFloat()
        val off = 2.6f * run.value + 1.2f * swell.value
        add(shape, off * cos(u), off * 1.4f * sin(u), 31f - 3f * swell.value, 0.5f)
        c.drawPath(shape, fill)
        shape.fillType = Path.FillType.WINDING
    }

    /** Two crystals through each other, a cold and a warm one: where they cross it is light. */
    private fun cross(c: Canvas, a: Int) {
        val u = turn * 2f * PI.toFloat()
        val open = 27f + 7f * swell.value + 16f * beat.value + 9f * sin(u) * run.value
        spin.setRotate(open + turn * 360f)
        add(one.also { it.rewind() }, 0f, 0f, 49f, 0.44f)
        // slim ones: the light in the middle stays small and the four ends long
        spin.setScale(0.74f, 1f)
        one.transform(spin)
        two.set(one)
        one.transform(spin)
        spin.setRotate(-open - 34f + turn * 360f)
        two.transform(spin)
        both.op(one, two, Path.Op.INTERSECT)
        fill.shader = cold
        fill.alpha = a
        c.drawPath(one, fill)
        fill.shader = warm
        fill.alpha = a
        c.drawPath(two, fill)
        fill.shader = heart
        fill.alpha = a
        c.drawPath(both, fill)
    }

    private val one = Path()
    private val two = Path()
    private val both = Path()
    private val cold by lazy { LinearGradient(20f, -40f, -16f, 44f, AiTone.VIOLET, AiTone.AQUA, Shader.TileMode.CLAMP) }
    private val warm by lazy { LinearGradient(-20f, -40f, 24f, 40f, AiTone.AMBER, AiTone.ROSE, Shader.TileMode.CLAMP) }

    private val heart by lazy { LinearGradient(-14f, -20f, 14f, 20f, 0xFFFFF1E6.toInt(), 0xFFE6E0FF.toInt(), Shader.TileMode.CLAMP) }

    private val facePaths = arrayOfNulls<Path>(3)
    private val faces by lazy {
        arrayOf(
            LinearGradient(16f, -44f, -26f, 0f, AiTone.AMBER, AiTone.ROSE, Shader.TileMode.CLAMP),
            LinearGradient(16f, -44f, 4f, 40f, AiTone.VIOLET, AiTone.BLUE, Shader.TileMode.CLAMP),
            LinearGradient(-28f, -8f, -8f, 44f, AiTone.AQUA, AiTone.BLUE, Shader.TileMode.CLAMP),
        )
    }

    private fun facePath(i: Int) = facePaths[i] ?: Path().also {
        rounded(it, FACES[i], 1.7f, if (i == 1) 13f else 9.5f)
        facePaths[i] = it
    }

    companion object {
        const val STONE = 0
        const val RING = 1
        const val CROSS = 2

        /** The crystal of the logo reduced to its four corners, 1 = half its height; clockwise from the top. */
        private val KX = floatArrayOf(0.30f, 0.60f, -0.30f, -0.60f)
        private val KY = floatArrayOf(-1f, 0.30f, 1f, -0.30f)

        /** The faces of the logo's crystal: over the left shoulder, the long one on the right, the lower left. */
        private val FACES = arrayOf(
            floatArrayOf(17f, -54f, -5f, -7f, -36f, -14f),
            floatArrayOf(17f, -54f, 34f, 15f, -15f, 54f, -5f, -7f),
            floatArrayOf(-36f, -14f, -5f, -7f, -15f, 54f),
        )
        private val OUT_X = floatArrayOf(-0.62f, 0.86f, -0.88f)
        private val OUT_Y = floatArrayOf(-0.78f, 0.10f, 0.46f)

        /** A polygon drawn in by [gap] on every side, its corners round with [r]: the bend grows and goes gently. */
        fun rounded(p: Path, at: FloatArray, gap: Float, r: Float) {
            val n = at.size / 2
            val q = FloatArray(at.size)
            for (i in 0 until n) {
                val a = (i + n - 1) % n
                val b = (i + 1) % n
                var ux = at[2 * a] - at[2 * i]
                var uy = at[2 * a + 1] - at[2 * i + 1]
                var vx = at[2 * b] - at[2 * i]
                var vy = at[2 * b + 1] - at[2 * i + 1]
                val lu = hypot(ux, uy)
                val lv = hypot(vx, vy)
                ux /= lu; uy /= lu; vx /= lv; vy /= lv
                val sin = abs(ux * vy - uy * vx)
                q[2 * i] = at[2 * i] + (ux + vx) * gap / sin
                q[2 * i + 1] = at[2 * i + 1] + (uy + vy) * gap / sin
            }
            p.rewind()
            for (i in 0 until n) {
                val a = (i + n - 1) % n
                val b = (i + 1) % n
                val x = q[2 * i]
                val y = q[2 * i + 1]
                var ux = q[2 * a] - x
                var uy = q[2 * a + 1] - y
                var vx = q[2 * b] - x
                var vy = q[2 * b + 1] - y
                val lu = hypot(ux, uy)
                val lv = hypot(vx, vy)
                ux /= lu; uy /= lu; vx /= lv; vy /= lv
                // the sharper the corner, the longer the bend; never past the middle of a side
                val half = kotlin.math.acos((ux * vx + uy * vy).coerceIn(-1f, 1f)) / 2f
                val t = min(r * 1.25f / kotlin.math.tan(half), 0.5f * min(lu, lv))
                val h = 0.38f * t
                if (i == 0) p.moveTo(x + ux * t, y + uy * t) else p.lineTo(x + ux * t, y + uy * t)
                p.cubicTo(x + ux * h, y + uy * h, x + vx * h, y + vy * h, x + vx * t, y + vy * t)
            }
            p.close()
        }

        /** [round]: how much of each side a corner takes (0.5 = no straight piece left). */
        private fun add(p: Path, x: Float, y: Float, r: Float, round: Float) {
            for (i in 0..3) {
                val a = (i + 3) % 4
                val b = (i + 1) % 4
                val ix = x + r * lerp(KX[i], KX[a], round)
                val iy = y + r * lerp(KY[i], KY[a], round)
                val ox = x + r * lerp(KX[i], KX[b], round)
                val oy = y + r * lerp(KY[i], KY[b], round)
                if (i == 0) p.moveTo(ix, iy) else p.lineTo(ix, iy)
                // handles a good way to the corner: the bend grows and goes gently, not a piece of a circle
                val h = 0.62f
                p.cubicTo(
                    lerp(ix, x + r * KX[i], h), lerp(iy, y + r * KY[i], h),
                    lerp(ox, x + r * KX[i], h), lerp(oy, y + r * KY[i], h),
                    ox, oy,
                )
            }
            p.close()
        }
    }
}
