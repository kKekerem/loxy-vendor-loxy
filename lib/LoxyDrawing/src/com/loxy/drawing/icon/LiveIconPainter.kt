/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.icon

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.loxy.common.LoxyNumerals
import com.loxy.drawing.Springs
import kotlin.math.cos
import kotlin.math.sin

/**
 * What is alive on the clock's and the calendar's icon (item 317.24, 66): the dial with its hands, the day with its
 * number. Only the glyph is drawn here; the plate under it is the icon look's own, the same as under every other icon.
 *
 * One solid disc with the hands cut out of it instead of a dozen thin lines: at the size of an icon it reads at a
 * glance, and in the one, two and three colour looks it stands beside the other glyphs as one of them.
 */
class LiveIconPainter {
    /**
     * The look's colours. [plate] is what shows through the cuts, 0 = whatever is under the icon (real glass);
     * [detail] is the second hand and the weekday, 0 = the look has no third colour. [shade]: the hard second tone the
     * three colour look puts under its glyphs.
     */
    class Look(val plate: Int, val ink: Int, val detail: Int, val dial: Float = FLAT, val shade: Int = 0)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.05f
    }
    private val cut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private val numerals = LoxyNumerals()
    private val advances = FloatArray(4)
    private val one = Path()
    private val number = Path()
    private val area = RectF()
    private var numberKey = ""

    /** The typeface of the weekday. */
    var typeface: Typeface = Typeface.DEFAULT_BOLD

    /**
     * The dial on the icon whose shape fills [r]. [hour] 0..12, [minute] 0..60, [second] 0..60 or below 0 for none; all
     * three with their fractions.
     */
    fun clock(c: Canvas, r: RectF, look: Look, hour: Float, minute: Float, second: Float, alpha: Float = 1f) {
        val x = r.centerX()
        val y = r.centerY()
        val d = r.width() * look.dial
        val through = Color.alpha(look.plate) < 255
        val n = if (through || alpha < 1f) {
            area.set(x - d * 1.2f, y - d * 1.2f, x + d * 1.2f, y + d * 1.2f)
            c.saveLayerAlpha(area, (255 * alpha).toInt())
        } else {
            c.save()
        }
        if (look.shade != 0) {
            fill.color = look.shade
            c.drawCircle(x + r.width() * SHADE, y + r.width() * SHADE, d, fill)
        }
        fill.color = look.ink
        c.drawCircle(x, y, d, fill)

        val ground = if (through) Color.BLACK else look.plate
        fill.xfermode = if (through) cut else null
        hand.xfermode = fill.xfermode
        // the hours: four strokes, the others only where there is room for them
        fill.color = fade(ground, 0.42f)
        hand.color = fade(ground, 0.62f)
        hand.strokeWidth = d * 0.075f
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            val sx = sin(a).toFloat()
            val sy = -cos(a).toFloat()
            if (i % 3 == 0) c.drawLine(x + sx * d * 0.76f, y + sy * d * 0.76f, x + sx * d * 0.85f, y + sy * d * 0.85f, hand)
            else c.drawCircle(x + sx * d * 0.82f, y + sy * d * 0.82f, d * 0.032f, fill)
        }
        hand.color = ground
        hand.strokeWidth = d * 0.15f
        ray(c, x, y, hour * 30f, 0f, d * 0.42f)
        hand.strokeWidth = d * 0.105f
        ray(c, x, y, minute * 6f, 0f, d * 0.70f)

        val own = look.detail != 0
        if (own) {
            fill.xfermode = null
            hand.xfermode = null
        }
        fill.color = if (own) look.detail else ground
        c.drawCircle(x, y, d * 0.115f, fill)
        if (second >= 0f) {
            hand.color = if (own) look.detail else fade(ground, 0.7f)
            hand.strokeWidth = d * 0.045f
            ray(c, x, y, second * 6f, d * 0.2f, d * 0.8f)
        }
        fill.xfermode = null
        hand.xfermode = null
        fill.color = look.ink
        c.drawCircle(x, y, d * 0.045f, fill)
        c.restoreToCount(n)
    }

    private fun ray(c: Canvas, x: Float, y: Float, degrees: Float, back: Float, out: Float) {
        val a = Math.toRadians(degrees.toDouble())
        val sx = sin(a).toFloat()
        val sy = -cos(a).toFloat()
        c.drawLine(x - sx * back, y - sy * back, x + sx * out, y + sy * out, hand)
    }

    /**
     * The weekday over the day's number. A new day rolls in from below while the old one leaves at the top: [day] is on
     * its way from [before] by [p], 0..1 (it may swing past).
     */
    fun calendar(c: Canvas, r: RectF, look: Look, weekday: String, day: Int, before: Int = day, p: Float = 1f,
            alpha: Float = 1f) {
        val s = r.width()
        val x = r.centerX()
        val n = if (alpha < 1f) c.saveLayerAlpha(r, (255 * alpha).toInt()) else c.save()
        text.typeface = typeface
        text.textSize = s * 0.145f
        val room = s * 0.62f
        val wide = text.measureText(weekday)
        if (wide > room) text.textSize *= room / wide
        val head = r.top + s * 0.315f
        text.color = if (look.detail != 0) look.detail else fade(look.ink, 0.72f)
        c.drawText(weekday, x, head, text)
        val top = r.top + s * 0.375f
        val height = s * 0.41f
        val middle = top + height / 2f
        if (p >= 0.999f && p <= 1.001f || before == day) {
            digits(c, day, x, middle, s, look, 1f)
        } else {
            // both fade on the way: nothing is cut off at an edge
            digits(c, before, x, middle - p * height * 0.5f, s, look, 1f - Springs.clamp(p * 2.4f))
            digits(c, day, x, middle + (1f - p) * height * 0.6f, s, look, Springs.clamp(p * 1.5f - 0.25f))
        }
        c.restoreToCount(n)
    }

    private fun digits(c: Canvas, day: Int, x: Float, middle: Float, s: Float, look: Look, alpha: Float) {
        if (alpha <= 0f) return
        val key = day.toString() + "@" + s
        if (key != numberKey) {
            numberKey = key
            number.rewind()
            numerals.set(LoxyNumerals.design(LoxyNumerals.SOFT), 620, 96, 700)
            numerals.setSize(100f)
            numerals.setSize(100f * s * 0.385f / numerals.figure())
            val t = day.toString()
            numerals.widths(t, advances)
            var at = 0f
            for (i in t.indices) {
                numerals.outline(t[i], t.length - 1 - i, at, 0f, one)
                number.addPath(one)
                at += advances[i]
            }
            number.computeBounds(area, true)
            number.offset(-area.centerX(), -area.centerY())
        }
        val n = c.save()
        c.translate(x, middle)
        if (look.shade != 0) {
            c.translate(s * SHADE, s * SHADE)
            fill.color = fade(look.shade, alpha)
            c.drawPath(number, fill)
            c.translate(-s * SHADE, -s * SHADE)
        }
        fill.color = fade(look.ink, alpha)
        c.drawPath(number, fill)
        c.restoreToCount(n)
    }

    private fun fade(color: Int, alpha: Float) =
        (color and 0xFFFFFF) or ((Color.alpha(color) * Springs.clamp(alpha)).toInt() shl 24)

    companion object {
        /** Radius of the dial against the icon: beside the glyphs of the flat looks, and as an icon of its own. */
        const val FLAT = 0.315f
        const val OWN = 0.40f
        private const val SHADE = 0.03f

        /**
         * Where the second hand stands [millis] into the minute: it steps like a quartz clock's, a little too far and
         * back. After [TICK] of each second it is at rest.
         */
        fun second(millis: Long): Float {
            val whole = (millis / 1000L).toInt()
            return whole - 1f + Springs.at((millis % 1000L) / 1000f, 1300f, 0.42f)
        }

        const val TICK = 340L

        /** The icons in colours of their own: a white dial on black, the day on the theme's ground. */
        fun own(clock: Boolean, dark: Boolean, accent: Int): Look =
            if (clock) Look(0xFF121215.toInt(), 0xFFF6F6F8.toInt(), accent, OWN)
            else if (dark) Look(0xFF1C1C1F.toInt(), 0xFFF6F6F8.toInt(), accent, OWN)
            else Look(0xFFFCFCFE.toInt(), 0xFF17171A.toInt(), accent, OWN)
    }
}
