/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.key

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Item 317.16: the presses of one hardware key as movement. A press pushes a spring out and [hold] seconds after the
 * last one it is let go; springs add up, so a key that is held or pressed again carries on from where it is.
 */
class KeyMotion(kind: String, speed: Float = 1f, bounce: Float = 0f) {
    private val stiffness: Float
    private val damping: Float
    private val travel: Float
    private val hold: Float
    private val pushes = ArrayList<Float>()
    private val lets = ArrayList<Float>()
    private val waves = ArrayList<Float>()

    init {
        val s = when (kind) {
            KeyPainter.EDGE -> floatArrayOf(300f, 0.55f, 0.16f, 0f)
            KeyPainter.PULSE -> floatArrayOf(420f, 0.42f, 0.34f, 0f)
            KeyPainter.GLASS -> floatArrayOf(260f, 0.62f, 0.55f, 0f)
            KeyPainter.RIPPLE -> floatArrayOf(300f, 1f, 0.1f, 22f)
            KeyPainter.SWEEP -> floatArrayOf(300f, 1f, 0.1f, 12f)
            KeyPainter.SPARK -> floatArrayOf(300f, 1f, 0.1f, 26f)
            else -> floatArrayOf(260f, 0.9f, 0.2f, 0f)
        }
        stiffness = s[0] * speed * speed
        damping = (s[1] - bounce).coerceIn(0.35f, 1.2f)
        hold = s[2]
        travel = s[3] * speed * speed
    }

    fun press(now: Float) {
        val last = lets.lastOrNull()
        if (last != null && last > now) {
            lets[lets.lastIndex] = now + hold
        } else {
            pushes += now
            lets += now + hold
        }
        if (waves.isEmpty() || now - waves.last() > 0.14f) waves += now
        forget(now)
    }

    private fun forget(now: Float) {
        while (lets.size > 1 && now - lets[0] > LONG) {
            lets.removeAt(0)
            pushes.removeAt(0)
        }
        while (waves.size > 1 && now - waves[0] > LONG) waves.removeAt(0)
    }

    /** How far out the effect is: 0 = in the edge, 1 = there; it may pass 1. */
    fun out(now: Float): Float {
        var v = 0f
        for (t in pushes) v += Springs.at(now - t, stiffness, damping)
        for (t in lets) v -= Springs.at(now - t, stiffness, damping)
        return max(0f, v)
    }

    /** Every press sends one wave: calls [draw] with its way from 0 to 1. */
    inline fun each(now: Float, after: Float = 0f, draw: (Float) -> Unit) {
        for (i in 0 until count()) {
            val w = way(i, now - after)
            if (w > 0.001f && w < 0.995f) draw(w)
        }
    }

    fun count() = waves.size

    fun way(i: Int, now: Float) = if (travel == 0f) 0f else Springs.at(now - waves[i], travel, 1f)

    /** Nothing is left to see. */
    fun over(now: Float): Boolean {
        val let = lets.lastOrNull() ?: return true
        if (now < let + 0.2f) return false
        if (travel > 0f) return (0 until count()).all { way(it, now - 0.2f) > 0.985f }
        return now - let > LONG || out(now) < 0.004f && out(now + 0.05f) < 0.004f && out(now + 0.1f) < 0.004f
    }

    private companion object {
        const val LONG = 1.6f
    }
}

/**
 * What the screen does beside a hardware key when it is pressed. Drawn in the key's own space: the origin is the middle
 * of the key on the edge of the screen, x runs into the screen, y along the edge. White light and black only: the key
 * belongs to the phone, not to the theme (items 34, 52); nothing is blurred.
 */
class KeyPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val piece = Path()
    private val round = Path()
    private val measure = PathMeasure()
    private val box = RectF()
    private val place = Matrix()
    private val at = FloatArray(2)
    private val white = RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, 0x8CFFFFFF.toInt(), 0x33FFFFFF, 0), floatArrayOf(0f, 0.32f, 0.66f, 1f), Shader.TileMode.CLAMP)
    private val dark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.BLACK, 0x66000000, 0), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)

    /**
     * [unit] = a dp, [half] = half the key's length. [up] and [down]: how far the corners of the screen are along the
     * edge (towards -y and +y), [deep]: how far the screen goes in (for the light that runs around it).
     */
    fun draw(c: Canvas, kind: String, unit: Float, half: Float, m: KeyMotion, now: Float, up: Float, down: Float, deep: Float) {
        val p = m.out(now)
        when (kind) {
            EDGE -> bulge(c, unit, half, p)
            GLOW -> glow(c, unit, half, p)
            PULSE -> bar(c, unit, half, p)
            RIPPLE -> for (i in 0..2) m.each(now, i * 0.085f) { w ->
                val r = half * 0.5f + w * 120f * unit
                val a = (1f - w).pow(1.4f) * (1f - 0.25f * i)
                line.strokeWidth = unit * (1.1f + 2.4f * (1f - w))
                line.color = LoxyDesign.withAlpha(Color.BLACK, 0.16f * a)
                c.drawCircle(0f, 0f, r + unit, line)
                line.color = LoxyDesign.withAlpha(Color.WHITE, 0.92f * a)
                c.drawCircle(0f, 0f, r, line)
            }
            SWEEP -> m.each(now) { w -> run(c, unit, half, w, up, down, deep) }
            SPARK -> {
                m.each(now) { w -> rays(c, unit, half, w) }
                glow(c, unit, half * 0.7f, p * 0.6f)
            }
        }
    }

    /** The edge of the screen swells inwards, as on an iPhone: the frame itself gives way under the finger. */
    private fun bulge(c: Canvas, unit: Float, half: Float, p: Float) {
        if (p < 0.004f) return
        val d = 13f * unit * p
        val l = half * (1.55f + 0.2f * min(1f, p))
        curve(d, l)
        fill.shader = null
        fill.color = Color.BLACK
        c.drawPath(path, fill)
        // on a black screen only this hair of light tells the shape
        line.strokeWidth = 0.75f * unit
        line.color = LoxyDesign.withAlpha(Color.WHITE, 0.26f * min(1f, p))
        round.rewind()
        round.moveTo(0f, -l)
        round.cubicTo(0f, -l * 0.5f, d, -l * 0.62f, d, 0f)
        round.cubicTo(d, l * 0.62f, 0f, l * 0.5f, 0f, l)
        c.drawPath(round, line)
    }

    private fun curve(d: Float, l: Float) {
        path.rewind()
        path.moveTo(-d - 4f, -l)
        path.lineTo(0f, -l)
        path.cubicTo(0f, -l * 0.5f, d, -l * 0.62f, d, 0f)
        path.cubicTo(d, l * 0.62f, 0f, l * 0.5f, 0f, l)
        path.lineTo(-d - 4f, l)
        path.close()
    }

    /** Light that lies on the edge and grows out of the middle of the key. */
    private fun glow(c: Canvas, unit: Float, half: Float, p: Float) {
        if (p < 0.004f) return
        val a = min(1f, p)
        spot(c, dark, 40f * unit * a, half * (1.4f + 1.1f * p), 0.20f * a)
        spot(c, white, 30f * unit * p, half * (1.1f + 0.9f * p), 0.42f * a)
        spot(c, white, 10f * unit * p, half * (0.8f + 0.5f * p), 0.9f * a)
        val h = half * (0.35f + 0.65f * p)
        box.set(-3f * unit, -h, 1.6f * unit, h)
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(Color.WHITE, a)
        c.drawRoundRect(box, 2.3f * unit, 2.3f * unit, fill)
    }

    private fun spot(c: Canvas, of: RadialGradient, rx: Float, ry: Float, alpha: Float) {
        if (rx < 0.5f || ry < 0.5f) return
        place.setScale(rx, ry)
        of.setLocalMatrix(place)
        fill.shader = of
        fill.color = LoxyDesign.withAlpha(Color.BLACK, alpha)
        c.drawOval(-rx, -ry, rx, ry, fill)
        fill.shader = null
    }

    /** A bar beside the key that beats as it comes out. */
    private fun bar(c: Canvas, unit: Float, half: Float, p: Float) {
        if (p < 0.004f) return
        val a = min(1f, p)
        val w = 5.5f * unit * (0.6f + 0.4f * p)
        val h = half * (0.3f + 0.75f * p)
        val x = -w + (w + 7f * unit) * p
        box.set(x - 0.75f * unit, -h - 0.75f * unit, x + w + 0.75f * unit, h + 0.75f * unit)
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(Color.BLACK, 0.22f * a)
        c.drawRoundRect(box, box.width() / 2f, box.width() / 2f, fill)
        box.inset(0.75f * unit, 0.75f * unit)
        fill.color = LoxyDesign.withAlpha(Color.WHITE, a)
        c.drawRoundRect(box, w / 2f, w / 2f, fill)
    }

    /** Two threads of light leave the key and run around the screen, tapering behind them. */
    private fun run(c: Canvas, unit: Float, half: Float, w: Float, up: Float, down: Float, deep: Float) {
        val inset = 1.6f * unit
        val bend = min(CORNER * unit, deep / 2f)
        for (side in intArrayOf(-1, 1)) {
            val to = if (side < 0) up else down
            path.rewind()
            path.moveTo(inset, 0f)
            path.lineTo(inset, side * (to - bend))
            path.cubicTo(inset, side * (to - bend * 0.36f), bend * 0.36f, side * (to - inset), bend, side * (to - inset))
            path.lineTo(deep - bend, side * (to - inset))
            measure.setPath(path, false)
            val all = min(measure.length, 520f * unit)
            val head = all * w
            val tail = (half * 1.2f + 150f * unit * sin(Math.PI.toFloat() * min(1f, w * 1.15f)).coerceAtLeast(0f)).coerceAtMost(head)
            val out = (1f - w).pow(0.6f)
            // butt ends: rounded ones would lie on each other and show as beads
            line.strokeCap = Paint.Cap.BUTT
            for (i in PARTS - 1 downTo 0) {
                val from = head - tail * (i + 1.04f) / PARTS
                piece.rewind()
                if (!measure.getSegment(max(0f, from), head - tail * i / PARTS, piece, true)) continue
                val a = (1f - i.toFloat() / PARTS).pow(1.5f) * out
                line.strokeWidth = unit * (4.8f - 2.6f * i / PARTS)
                line.color = LoxyDesign.withAlpha(Color.BLACK, 0.2f * a)
                c.drawPath(piece, line)
                line.strokeWidth = unit * (3.4f - 2.2f * i / PARTS)
                line.color = LoxyDesign.withAlpha(Color.WHITE, a)
                c.drawPath(piece, line)
            }
            line.strokeCap = Paint.Cap.ROUND
            if (measure.getPosTan(head, at, null)) {
                fill.shader = null
                fill.color = LoxyDesign.withAlpha(Color.WHITE, out)
                c.drawCircle(at[0], at[1], 1.7f * unit, fill)
            }
        }
    }

    /** Short rays of light that shoot out of the key like a clap, and shrink into nothing. */
    private fun rays(c: Canvas, unit: Float, half: Float, w: Float) {
        for (i in 0 until RAYS) {
            val f = 2f * i / (RAYS - 1) - 1f
            val a = 1.16f * f
            val x = cos(a)
            val y = sin(a)
            val own = 1f - 0.16f * (i % 2)
            // the far end leads, the near end catches up
            val far = unit * (12f + 62f * own * Springs.clamp(w * 1.25f))
            val near = unit * (12f + 62f * own * w * w)
            val h = half * 0.72f * f
            val out = Springs.clamp((1f - w) * 2.2f)
            line.strokeWidth = unit * (4.4f - 1.6f * w)
            line.color = LoxyDesign.withAlpha(Color.BLACK, 0.16f * out)
            c.drawLine(x * near, h + y * near, x * far, h + y * far, line)
            line.strokeWidth = unit * (3.2f - 1.6f * w)
            line.color = LoxyDesign.withAlpha(Color.WHITE, out)
            c.drawLine(x * near, h + y * near, x * far, h + y * far, line)
        }
    }

    companion object {
        const val GLOW = "edge_glow"
        const val RIPPLE = "ripple"
        const val EDGE = "liquid_drop"
        const val SWEEP = "line_sweep"
        const val PULSE = "pulse"
        const val SPARK = "spark"
        const val GLASS = "glass"
        const val OFF = "off"
        private const val CORNER = 34f
        private const val PARTS = 28
        private const val RAYS = 7
        private const val LENS = 30f

        /** Where the lens of [GLASS] is (a capsule of the system's own glass), in the key's space. */
        fun lens(p: Float, unit: Float, half: Float, r: RectF) {
            val w = LENS * unit
            val h = half * 1.05f * (0.82f + 0.18f * min(1.2f, p))
            val x = -w - 4f * unit + (w + 11f * unit) * p
            r.set(x, -h, x + w, h)
        }

        /** Length of half a key in dp. */
        fun half(power: Boolean) = if (power) 30f else 26f
    }
}
