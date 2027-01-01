/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.power

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.drawing.Springs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What stands on the bodies of the power menu ([PowerPlan]): knobs, words, pictures. The bodies themselves are the
 * system's glass, or [matte] where glass is off.
 */
class PowerPainter(private val face: (Int) -> Typeface) {
    /** The picture of an action: its number, where, which colour (the alpha in it counts). */
    var picture: (Canvas, Int, RectF, Int) -> Unit = { _, _, _, _ -> }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val box = RectF()
    private val chevron = Path()
    private val place = Matrix()
    private var light: LinearGradient? = null
    private val names = HashMap<String, StaticLayout>()

    /** A body where buttons are not glass in Loxy UI, with the line and the light on its edge; [u] is one dp. */
    fun matte(c: Canvas, r: RectF, color: Int, alpha: Float, u: Float) {
        val round = min(r.width(), r.height()) / 2f
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(color, alpha)
        c.drawRoundRect(r, round, round, fill)
        LoxyEdge.draw(c, r, round, color or OPAQUE, alpha, u)
    }

    /**
     * The track [r]: a knob that is [at] of the way (may pass 0 and 1), and [words] over which a light runs. [open]: how
     * far the track has opened, the words are there only when it is.
     */
    fun track(c: Canvas, r: RectF, u: Float, at: Float, open: Float, t: Float, words: String, item: Int, alpha: Float) {
        val inset = 5f * u
        val d = r.height() - 2f * inset
        val x = r.left + inset + (r.width() - 2f * inset - d) * at
        val left = r.left + inset + d
        val a = alpha * Springs.smooth(0.7f, 1f, open) * (1f - Springs.smooth(0.55f, 0.95f, at))
        if (a > 0.01f) {
            text.typeface = face(500)
            text.textSize = 17.5f * u
            text.textAlign = Paint.Align.CENTER
            val room = r.right - left - 18f * u
            val wide = text.measureText(words)
            if (wide > room) text.textSize *= room / wide
            val cx = (left + r.right - 10f * u) / 2f
            val base = r.centerY() - (text.ascent() + text.descent()) / 2f
            text.shader = null
            text.color = LoxyDesign.withAlpha(Color.WHITE, 0.62f * a)
            c.save()
            c.clipRect(x + d + 4f * u, r.top, r.right, r.bottom)
            c.drawText(words, cx, base, text)
            // the light passes the words, as light on a real edge would, and waits a little
            val way = (t % LIGHT_EVERY) / LIGHT_TIME
            if (way < 1f) {
                val g = light ?: LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(0x00FFFFFF, Color.WHITE, 0x00FFFFFF), null, Shader.TileMode.CLAMP).also { light = it }
                val half = 58f * u
                place.setScale(half, 1f)
                place.postTranslate(Springs.lerp(cx - wide / 2f - half, cx + wide / 2f + half, Springs.smooth(0f, 1f, way)), 0f)
                g.setLocalMatrix(place)
                text.color = LoxyDesign.withAlpha(Color.WHITE, a)
                text.shader = g
                c.drawText(words, cx, base, text)
                text.shader = null
            }
            c.restore()
        }
        knob(c, x + d / 2f, r.centerY(), d, u, Color.WHITE, item, RED, 1f, alpha)
    }

    /**
     * The upright track: [at] -1 = up (restart), 1 = down (power off). [open] as in [track].
     */
    fun upright(c: Canvas, r: RectF, u: Float, at: Float, open: Float, t: Float, off: Int, restart: Int, alpha: Float) {
        val inset = 6f * u
        val d = r.width() - 2f * inset
        val travel = (r.height() - 2f * inset - d) / 2f
        val y = r.centerY() + travel * at
        val there = alpha * Springs.smooth(0.7f, 1f, open)
        for (side in intArrayOf(-1, 1)) {
            val item = if (side < 0) restart else off
            if (item < 0) continue
            val near = Springs.clamp(at * side)
            val a = there * (1f - Springs.clamp(-at * side * 1.6f)) * (1f - Springs.smooth(0.72f, 0.95f, near))
            if (a <= 0.01f) continue
            val cy = r.centerY() + side * travel
            val s = 29f * u * (1f + 0.16f * near)
            box.set(r.centerX() - s / 2f, cy - s / 2f, r.centerX() + s / 2f, cy + s / 2f)
            picture(c, item, box, LoxyDesign.withAlpha(Color.WHITE, 0.94f * a))
            // three arrows that light up one after another, away from the knob
            line.strokeWidth = 2.6f * u
            val from = d / 2f + 13f * u
            for (i in 0 until 3) {
                val wave = Springs.clamp(1f - abs(((t * 0.9f - i * 0.17f) % 1f + 1f) % 1f - 0.25f) * 4f)
                val b = a * (0.22f + 0.7f * wave) * (1f - Springs.smooth(0f, 0.35f, abs(at)))
                if (b <= 0.01f) continue
                val ay = r.centerY() + side * (from + i * 9.5f * u)
                val w = 7f * u
                chevron.rewind()
                chevron.moveTo(r.centerX() - w, ay)
                chevron.lineTo(r.centerX(), ay + side * 4.6f * u)
                chevron.lineTo(r.centerX() + w, ay)
                line.color = LoxyDesign.withAlpha(Color.WHITE, b)
                c.drawPath(chevron, line)
            }
        }
        val near = Springs.smooth(0.25f, 0.85f, abs(at))
        val color = LoxyDesign.tint(Color.WHITE, if (at < 0f) GREEN else RED, near)
        val item = if (at < 0f && near > 0.5f && restart >= 0) restart else off
        val ink = LoxyDesign.tint(if (item == restart) GREEN else RED, Color.WHITE, near)
        knob(c, r.centerX(), y, d, u, color, item, ink, 1f - 0.5f * (1f - abs(2f * near - 1f)) * (if (at < 0f) 1f else 0f), alpha)
    }

    private fun knob(c: Canvas, cx: Float, cy: Float, d: Float, u: Float, color: Int, item: Int, ink: Int, size: Float, alpha: Float) {
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(color, alpha)
        c.drawCircle(cx, cy, d / 2f, fill)
        box.set(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f)
        LoxyEdge.draw(c, box, d / 2f, color or OPAQUE, alpha, u)
        val s = d * 0.48f * size
        box.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
        if (item >= 0) picture(c, item, box, LoxyDesign.withAlpha(ink, alpha))
    }

    /** The picture in a circle; [ink] says what it does: red ends, green begins again. */
    fun circle(c: Canvas, r: RectF, item: Int, ink: Int, alpha: Float) {
        val s = r.width() * 0.42f
        box.set(r.centerX() - s / 2f, r.centerY() - s / 2f, r.centerX() + s / 2f, r.centerY() + s / 2f)
        picture(c, item, box, LoxyDesign.withAlpha(ink, alpha))
    }

    /** A name below a circle, on two lines at most. */
    fun name(c: Canvas, words: String, cx: Float, top: Float, width: Float, size: Float, weight: Int, alpha: Float) {
        if (alpha <= 0.01f || words.isEmpty()) return
        val l = names.getOrPut("$words $width $size $weight") {
            val p = TextPaint(text)
            p.shader = null
            p.typeface = face(weight)
            p.textSize = size
            p.textAlign = Paint.Align.LEFT
            StaticLayout.Builder.obtain(words, 0, words.length, p, max(1, width.toInt()))
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false).build()
        }
        l.paint.color = LoxyDesign.withAlpha(Color.WHITE, alpha)
        c.save()
        c.translate(cx - l.width / 2f, top)
        l.draw(c)
        c.restore()
    }

    /** The picture and the name of a [PowerPlan.ROW]. */
    fun row(c: Canvas, r: RectF, u: Float, words: String, item: Int, ink: Int, alpha: Float) {
        val s = 26f * u
        box.set(r.left + 20f * u, r.centerY() - s / 2f, r.left + 20f * u + s, r.centerY() + s / 2f)
        picture(c, item, box, LoxyDesign.withAlpha(ink, alpha))
        words(c, words, r.left + 60f * u, r.centerY(), ROW_TEXT * u, 500, Paint.Align.LEFT, alpha)
    }

    fun words(c: Canvas, s: String, x: Float, cy: Float, size: Float, weight: Int, align: Paint.Align, alpha: Float) {
        text.shader = null
        text.typeface = face(weight)
        text.textSize = size
        text.textAlign = align
        text.color = LoxyDesign.withAlpha(Color.WHITE, alpha)
        c.drawText(s, x, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    /** Width of a name in a [PowerPlan.ROW], in dp. */
    fun rowWidth(s: String): Float {
        text.shader = null
        text.typeface = face(500)
        text.textSize = ROW_TEXT * 4f
        return text.measureText(s) / 4f
    }

    companion object {
        const val RED = 0xFFFF453A.toInt()
        const val GREEN = 0xFF30D158.toInt()

        /** A circle or a capsule in dark grey, for when buttons are matte. */
        const val MATTE = 0xFF2C2C2E.toInt()
        private const val OPAQUE = 0xFF000000.toInt()
        private const val ROW_TEXT = 16f
        private const val LIGHT_EVERY = 2.6f
        private const val LIGHT_TIME = 1.7f

        fun ink(kind: Int) = when (kind) {
            PowerPlan.KIND_POWER_OFF -> RED
            PowerPlan.KIND_RESTART -> GREEN
            else -> Color.WHITE
        }
    }
}
