/*
 * Copyright (C) 2026 Loxy OS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.loxy.drawing

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.loxy.common.LoxySquircle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Style ids of [com.loxy.common.LoxyKeys.SB_BATTERY_STYLE]. */
object LoxyBatteryStyle {
    const val ICON = "icon"
    const val PILL = "pill"
    const val CIRCLE = "circle"
    const val BAR = "bar"
    const val DOTS = "dots"
    const val TEXT = "text"

    private const val RED = 0xFFFF453A.toInt()
    private const val YELLOW = 0xFFFFD60A.toInt()
    private const val GREEN_ON_DARK = 0xFF30D158.toInt()
    private const val GREEN_ON_LIGHT = 0xFF34C759.toInt()

    fun isCustom(style: String): Boolean =
        style == PILL || style == CIRCLE || style == BAR || style == DOTS || style == TEXT

    /**
     * One colour for the whole status bar (item 282): the battery is the icons' own colour. Only a state that needs
     * the user's eye has a colour of its own — charging green, battery saver yellow, 20 % and below red.
     */
    fun levelColor(
        level: Int,
        charging: Boolean,
        powerSave: Boolean,
        darkBackground: Boolean,
        tint: Int,
    ): Int =
        when {
            charging -> if (darkBackground) GREEN_ON_DARK else GREEN_ON_LIGHT
            powerSave -> YELLOW
            level <= 20 -> RED
            else -> tint
        }
}

/**
 * Where the battery's springs are: [level] the shown charge (0..100), [charge] the change to the charging look (0..1,
 * may pass 1 while the bolt settles), [sheen] the one pass of light after plugging in (0..1, still at both ends).
 */
class LoxyBatteryMotion(val level: Float, val charge: Float, val sheen: Float) {
    /** True while the light is on its way. */
    val shining: Boolean
        get() = sheen > 0f && sheen < 1f

    companion object {
        fun still(level: Int, charging: Boolean) =
            LoxyBatteryMotion(level.toFloat(), if (charging) 1f else 0f, 1f)
    }
}

/** Plain android.graphics painter, so the same code can be reused by View based surfaces. */
class LoxyBatteryPainter {
    private val textPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
        }
    private val numberPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, 700, false)
            letterSpacing = -0.03f
        }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val body = Path()
    private val nub = Path()
    private val bolt = Path()
    private val matrix = Matrix()
    private val rect = RectF()
    private val digits = Rect()
    private val sheenPaint = Paint()
    private var sheen: LinearGradient? = null
    private var sheenBand = 0f

    /** Width in px needed for [style] at [h] px height; the room for the bolt opens with [charge] (0..1). */
    fun measure(style: String, h: Float, text: String, showPercent: Boolean, charge: Float): Float {
        val gap = h * 0.22f
        val plugged = charge.coerceIn(0f, 1f)
        return when (style) {
            LoxyBatteryStyle.PILL -> h * (BODY_W + NUB_GAP + NUB_W)
            LoxyBatteryStyle.CIRCLE -> {
                val ring = h * 1.04f
                if (showPercent) ring + gap + textWidth(text, h * 0.9f) else ring
            }
            LoxyBatteryStyle.BAR -> {
                val bar = h * 1.9f
                var w = bar
                if (showPercent) w += gap + textWidth(text, h * 0.9f)
                w += (gap * 0.6f + boltWidth(h * 0.72f)) * plugged
                w
            }
            LoxyBatteryStyle.DOTS -> {
                val dot = h * 0.34f
                var w = dot * 5 + dot * 0.5f * 4
                if (showPercent) w += gap + textWidth(text, h * 0.9f)
                w += (gap * 0.6f + boltWidth(h * 0.72f)) * plugged
                w
            }
            else -> {
                var w = textWidth(text, h * 0.98f)
                w += (boltWidth(h * 0.8f) + gap * 0.4f) * plugged
                w
            }
        } + 1f
    }

    fun draw(
        canvas: Canvas,
        style: String,
        width: Float,
        height: Float,
        level: Int,
        text: String,
        showPercent: Boolean,
        charging: Boolean,
        powerSave: Boolean,
        darkBackground: Boolean,
        rtl: Boolean,
        motion: LoxyBatteryMotion = LoxyBatteryMotion.still(level, charging),
    ) {
        val tint = if (darkBackground) Color.WHITE else Color.BLACK
        val color =
            mix(
                LoxyBatteryStyle.levelColor(level, false, powerSave, darkBackground, tint),
                LoxyBatteryStyle.levelColor(level, true, powerSave, darkBackground, tint),
                motion.charge,
            )
        canvas.save()
        if (rtl) {
            // Mirror the geometry but not the glyphs: everything below is laid out LTR, text and
            // the bolt are drawn un-mirrored by flipping back locally.
            canvas.scale(-1f, 1f, width / 2f, height / 2f)
        }
        when (style) {
            LoxyBatteryStyle.PILL ->
                drawPill(canvas, height, level, showPercent, powerSave, tint, color, motion, rtl)
            LoxyBatteryStyle.CIRCLE ->
                drawCircle(canvas, height, text, showPercent, tint, color, motion, rtl)
            LoxyBatteryStyle.BAR ->
                drawBar(canvas, height, text, showPercent, tint, color, motion, rtl)
            LoxyBatteryStyle.DOTS ->
                drawDots(canvas, height, text, showPercent, tint, color, motion, rtl)
            else -> drawText(canvas, height, text, color, motion, rtl)
        }
        canvas.restore()
    }

    /**
     * The default: a solid battery without an outline. The charge is the full-strength part, the rest of the body the
     * same colour at a third; the number is cut into both, with the bolt behind it while charging.
     */
    private fun drawPill(
        c: Canvas,
        h: Float,
        level: Int,
        showPercent: Boolean,
        powerSave: Boolean,
        tint: Int,
        color: Int,
        motion: LoxyBatteryMotion,
        rtl: Boolean,
    ) {
        val plugged = motion.charge.coerceIn(0f, 1f)
        val w = h * BODY_W
        rect.set(0f, 0f, w, h)
        body.reset()
        LoxySquircle.addRect(body, rect, h * 0.48f, LoxySquircle.N_ICON)
        val restAlpha = 0x80

        // the contact at the end, part of the uncharged body until the battery is full
        val nx = w + h * NUB_GAP
        rect.set(nx - h * NUB_W, h * 0.31f, nx + h * NUB_W, h * 0.69f)
        nub.reset()
        nub.addRoundRect(rect, h * NUB_W, h * 0.19f, Path.Direction.CW)
        c.save()
        c.clipRect(nx, 0f, nx + h, h)
        fillPaint.color = if (level >= 100) color else withAlpha(tint, restAlpha)
        c.drawPath(nub, fillPaint)
        c.restore()

        val split = w * motion.level.coerceIn(0f, 100f) / 100f
        c.save()
        c.clipPath(body)
        fillPaint.color = withAlpha(tint, restAlpha)
        c.drawRect(split, 0f, w, h, fillPaint)
        fillPaint.color = color
        c.drawRect(0f, 0f, split, h, fillPaint)
        if (motion.shining) {
            sheenPaint.shader = sheenAt(0f, split, h * 1.1f, motion.sheen)
            c.drawRect(0f, 0f, split, h, sheenPaint)
        }
        c.restore()

        // one colour across the charged and the uncharged part: a number cut in two halves is hard to read
        val ink =
            mix(
                when {
                    level <= 20 && !powerSave -> Color.WHITE
                    powerSave || tint == Color.WHITE -> Color.BLACK
                    else -> Color.WHITE
                },
                Color.WHITE,
                plugged,
            )
        val number = if (showPercent) level.toString() else ""
        numberPaint.textSize = h * if (level >= 100) 0.80f - 0.10f * plugged else 0.80f
        val boltH = h * if (showPercent) 0.56f else 0.74f
        val boltGap = if (showPercent) h * 0.05f else 0f
        val numberW = if (showPercent) numberPaint.measureText(number) else 0f
        // the number makes room as the bolt grows out of its centre
        val total = numberW + (boltGap + boltWidth(boltH)) * plugged
        if (total == 0f) return
        val x = (w - total) / 2f
        if (showPercent) {
            numberPaint.color = ink
            // centre the digits themselves, not the font's line box
            numberPaint.getTextBounds(number, 0, number.length, digits)
            c.save()
            if (rtl) c.scale(-1f, 1f, x + numberW / 2f, 0f)
            c.drawText(number, x, h / 2f - digits.exactCenterY(), numberPaint)
            c.restore()
        }
        growBolt(c, x + numberW + boltGap * plugged + boltWidth(boltH) * plugged / 2f, h / 2f, boltH, ink, motion, rtl)
    }

    /** The bolt centred on ([cx], [cy]), as large as the charge spring says (it passes its size and settles). */
    private fun growBolt(
        c: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        motion: LoxyBatteryMotion,
        rtl: Boolean,
    ) {
        if (motion.charge <= 0.01f) return
        val grown = size * motion.charge.coerceIn(0f, 1.25f)
        drawBolt(c, cx - boltWidth(grown) / 2f, cy - grown / 2f, grown, color, rtl)
    }

    /** The pass of light between [from] and [to]: just before it at [t] = 0, just past it at 1. */
    private fun sheenAt(from: Float, to: Float, band: Float, t: Float): LinearGradient {
        matrix.setTranslate(from - band + (to - from + band) * t, 0f)
        return sheenShader(band).apply { setLocalMatrix(matrix) }
    }

    private fun sheenShader(band: Float): LinearGradient {
        if (sheen == null || sheenBand != band) {
            sheenBand = band
            sheen =
                LinearGradient(0f, 0f, band, 0f, intArrayOf(0x00FFFFFF, 0x8CFFFFFF.toInt(), 0x00FFFFFF), null,
                    Shader.TileMode.CLAMP)
        }
        return sheen!!
    }

    private fun mix(a: Int, b: Int, t: Float): Int =
        if (t <= 0f) a else if (t >= 1f) b else Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t + 0.5f).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t + 0.5f).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t + 0.5f).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t + 0.5f).toInt(),
        )

    private fun drawCircle(
        c: Canvas,
        h: Float,
        text: String,
        showPercent: Boolean,
        tint: Int,
        color: Int,
        motion: LoxyBatteryMotion,
        rtl: Boolean,
    ) {
        val d = h * 1.04f
        val stroke = max(1.5f, h * 0.15f)
        val sweep = 360f * motion.level.coerceIn(0f, 100f) / 100f
        rect.set(stroke / 2f, (h - d) / 2f + stroke / 2f, d - stroke / 2f, (h + d) / 2f - stroke / 2f)
        strokePaint.strokeWidth = stroke
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.color = withAlpha(tint, 0x40)
        c.drawOval(rect, strokePaint)
        strokePaint.color = color
        if (sweep > 0f) c.drawArc(rect, -90f, sweep, false, strokePaint)
        if (motion.shining && sweep > 0f) {
            // the light runs along the ring, fading in at the top and out at the end of the charge
            val length = min(56f, sweep)
            strokePaint.color = withAlpha(Color.WHITE, (0xB0 * sin(PI.toFloat() * motion.sheen)).toInt())
            c.drawArc(rect, -90f + (sweep - length) * motion.sheen, length, false, strokePaint)
        }
        strokePaint.strokeCap = Paint.Cap.BUTT
        growBolt(c, d / 2f, h / 2f, h * 0.5f, tint, motion, rtl)
        if (showPercent) drawTextLtr(c, text, d + h * 0.22f, h / 2f, h * 0.9f, tint, rtl)
    }

    private fun drawBar(
        c: Canvas,
        h: Float,
        text: String,
        showPercent: Boolean,
        tint: Int,
        color: Int,
        motion: LoxyBatteryMotion,
        rtl: Boolean,
    ) {
        val gap = h * 0.22f
        var x = 0f
        if (showPercent) {
            val size = h * 0.9f
            drawTextLtr(c, text, x, h / 2f, size, tint, rtl)
            x += textWidth(text, size) + gap
        }
        val barW = h * 1.9f
        val barH = max(2f, h * 0.36f)
        rect.set(x, (h - barH) / 2f, x + barW, (h + barH) / 2f)
        body.reset()
        body.addRoundRect(rect, barH / 2f, barH / 2f, Path.Direction.CW)
        fillPaint.color = withAlpha(tint, 0x40)
        c.drawPath(body, fillPaint)
        // the charge ends round like the bar itself
        val end = x + max(barH, barW * motion.level.coerceIn(0f, 100f) / 100f)
        if (motion.level > 0f) {
            c.save()
            c.clipPath(body)
            fillPaint.color = color
            c.drawRoundRect(x, rect.top, end, rect.bottom, barH / 2f, barH / 2f, fillPaint)
            if (motion.shining) {
                sheenPaint.shader = sheenAt(x, end, h * 0.8f, motion.sheen)
                c.drawRoundRect(x, rect.top, end, rect.bottom, barH / 2f, barH / 2f, sheenPaint)
            }
            c.restore()
        }
        growBolt(c, x + barW + gap * 0.6f + boltWidth(h * 0.72f) / 2f, h / 2f, h * 0.72f, tint, motion, rtl)
    }

    private fun drawDots(
        c: Canvas,
        h: Float,
        text: String,
        showPercent: Boolean,
        tint: Int,
        color: Int,
        motion: LoxyBatteryMotion,
        rtl: Boolean,
    ) {
        val dot = h * 0.34f
        val spacing = dot * 0.5f
        val filled = motion.level.coerceIn(0f, 100f) / 20f
        for (i in 0 until 5) {
            val cx = dot / 2f + i * (dot + spacing)
            val amount = (filled - i).coerceIn(0f, 1f)
            // plugging in sends a wave through the dots: each one swells as the light reaches it
            val near = if (motion.shining) 1f - abs(motion.sheen * 7f - 1f - i) else 0f
            val swell = 1f + 0.34f * smooth(near)
            fillPaint.color = withAlpha(tint, 0x40)
            c.drawCircle(cx, h / 2f, dot / 2f * swell, fillPaint)
            if (amount > 0f) {
                fillPaint.color = mix(color, Color.WHITE, 0.45f * smooth(near))
                fillPaint.alpha = (255 * (0.35f + 0.65f * amount)).toInt()
                c.drawCircle(cx, h / 2f, dot / 2f * (0.55f + 0.45f * amount) * swell, fillPaint)
                fillPaint.alpha = 255
            }
        }
        var x = dot * 5 + spacing * 4
        val gap = h * 0.22f
        if (showPercent) {
            val size = h * 0.9f
            drawTextLtr(c, text, x + gap, h / 2f, size, tint, rtl)
            x += gap + textWidth(text, size)
        }
        growBolt(c, x + gap * 0.6f + boltWidth(h * 0.72f) / 2f, h / 2f, h * 0.72f, tint, motion, rtl)
    }

    private fun drawText(c: Canvas, h: Float, text: String, color: Int, motion: LoxyBatteryMotion, rtl: Boolean) {
        val bolt = boltWidth(h * 0.8f)
        val x = (bolt + h * 0.22f * 0.4f) * motion.charge.coerceIn(0f, 1f)
        val size = h * 0.98f
        growBolt(c, bolt / 2f, h / 2f, h * 0.8f, color, motion, rtl)
        drawTextLtr(c, text, x, h / 2f, size, color, rtl)
        if (motion.shining) {
            textPaint.shader = sheenAt(x, x + textWidth(text, size), h * 0.9f, motion.sheen)
            drawTextLtr(c, text, x, h / 2f, size, Color.WHITE, rtl)
            textPaint.shader = null
        }
    }

    /** 0..1 eased at both ends; anything below 0 is 0. */
    private fun smooth(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Draws [text] starting at [x] (LTR geometry), vertically centred on [cy]. */
    private fun drawTextLtr(c: Canvas, text: String, x: Float, cy: Float, size: Float, color: Int, rtl: Boolean) {
        textPaint.textSize = size
        textPaint.color = color
        val w = textPaint.measureText(text)
        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        c.save()
        // Undo the global mirror for glyphs.
        if (rtl) c.scale(-1f, 1f, x + w / 2f, cy)
        c.drawText(text, x, baseline, textPaint)
        c.restore()
    }

    private fun drawBolt(c: Canvas, x: Float, y: Float, h: Float, color: Int, rtl: Boolean) {
        val k = h / BOLT_H
        matrix.setScale(k, k)
        matrix.postTranslate(x, y)
        BOLT.transform(matrix, bolt)
        fillPaint.color = color
        c.save()
        if (rtl) c.scale(-1f, 1f, x + boltWidth(h) / 2f, y + h / 2f)
        c.drawPath(bolt, fillPaint)
        c.restore()
    }

    private fun boltWidth(h: Float): Float = h * BOLT_W / BOLT_H

    private fun textWidth(text: String, size: Float): Float {
        textPaint.textSize = size
        return ceil(textPaint.measureText(text))
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    companion object {
        private const val BODY_W = 1.98f
        private const val NUB_GAP = 0.09f
        private const val NUB_W = 0.13f

        /** Width of the bolt for a height of 1. */
        const val BOLT_ASPECT = 8f / 9f

        /** The bolt [h] high with its box at ([x], [y]). */
        fun bolt(x: Float, y: Float, h: Float): Path {
            val m = Matrix()
            m.setScale(h / BOLT_H, h / BOLT_H)
            m.postTranslate(x, y)
            return Path().also { BOLT.transform(m, it) }
        }

        // AOSP's own battery bolt (BatteryGlyph.Bolt, Apache 2.0): rounded, drawn for this size
        private const val BOLT_W = 8f
        private const val BOLT_H = 9f
        private val BOLT: Path =
            glyphPath(
                "M7.672,3.375L4.302,3.375L5.038,0.563C5.113,0.281 4.91,0 4.633,0C4.515,0 4.398,0.056 4.324,0.146" +
                    "L0.09,5.051C-0.102,5.276 0.047,5.625 0.335,5.625L3.705,5.625L2.969,8.438C2.895,8.719 3.097,9 " +
                    "3.374,9C3.492,9 3.609,8.944 3.684,8.854L7.917,3.949C8.109,3.724 7.96,3.375 7.672,3.375Z"
            )
    }
}
