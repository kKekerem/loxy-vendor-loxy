/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import com.loxy.common.LoxyDesign
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import com.loxy.parca.ParcaSembol

/**
 * Android's own controls, for the option "Android" of each choice: that is Material's look, not a part of Loxy's, and the
 * only place of the pictures where a control is drawn by hand. Sizes and tones are those of Material 3.
 */
internal object StockLook {
    private val track = RectF()
    private val knob = RectF()
    private val r = RectF()
    private val shape = Path()
    private val whole = Path()
    private val measure = PathMeasure()

    /** Material's neutral tones {light, dark}. */
    private val OUTLINE = intArrayOf(0xFF79747E.toInt(), 0xFF938F99.toInt()) // parca: Android'in kendi görünümü
    private val EMPTY = intArrayOf(0xFFE6E0E9.toInt(), 0xFF36343B.toInt()) // parca: Android'in kendi görünümü
    private val MARK = intArrayOf(0xFF49454F.toInt(), 0xFFCAC4D0.toInt()) // parca: Android'in kendi görünümü
    private val DIALOG = intArrayOf(0xFFECE6F0.toInt(), 0xFF2B2930.toInt()) // parca: Android'in kendi görünümü
    private val MENU = intArrayOf(0xFFF3EDF7.toInt(), 0xFF2B2930.toInt()) // parca: Android'in kendi görünümü

    private fun tone(pair: IntArray, k: PickKit) = pair[if (k.dark) 1 else 0]

    private fun on(accent: Int) = com.loxy.common.LoxyColors.onColor(accent)

    private fun capsule(c: Canvas, b: RectF, color: Int, k: PickKit) {
        k.fill.shader = null
        k.fill.color = color
        val q = minOf(b.width(), b.height()) / 2f
        c.drawRoundRect(b, q, q, k.fill) // parca: Android'in kendi görünümü
    }

    fun switch(c: Canvas, x: Float, y: Float, at: Float, held: Float, k: PickKit) {
        val q = clamp(at)
        val w = k.dp(52f)
        val h = k.dp(32f)
        track.set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f)
        val grey = tone(OUTLINE, k)
        capsule(c, track, LoxyDesign.tint(tone(EMPTY, k), k.accent, q), k)
        k.line.strokeWidth = k.dp(2f)
        k.line.color = LoxyDesign.withAlpha(grey, 1f - q)
        knob.set(track)
        knob.inset(k.dp(1f), k.dp(1f))
        c.drawRoundRect(knob, h / 2f, h / 2f, k.line) // parca: Android'in kendi görünümü
        k.fill.color = LoxyDesign.tint(grey, on(k.accent), q)
        c.drawCircle(lerp(track.left + h / 2f, track.right - h / 2f, at), y, k.dp(lerp(lerp(8f, 12f, q), 14f, clamp(held))), k.fill)
    }

    fun slider(c: Canvas, l: Float, e: Float, y: Float, v: Float, held: Float, k: PickKit) {
        val x = lerp(l, e, v)
        val gap = k.dp(6f + 2f)
        val h = k.dp(16f)
        val q = k.dp(3f)
        track.set(l - k.dp(10f), y - h / 2f, x - gap, y + h / 2f)
        piece(c, k.accent, h / 2f, q, k)
        track.set(x + gap, y - h / 2f, e + k.dp(10f), y + h / 2f)
        piece(c, LoxyDesign.withAlpha(k.accent, 0.28f), q, h / 2f, k)
        val w = k.dp(4f - 2f * clamp(held))
        knob.set(x - w / 2f, y - k.dp(22f), x + w / 2f, y + k.dp(22f))
        capsule(c, knob, k.accent, k)
    }

    /** One of the slider's two halves: round at the outside, nearly straight at the gap. */
    private fun piece(c: Canvas, color: Int, a: Float, b: Float, k: PickKit) {
        if (track.width() < 1f) return
        shape.rewind()
        shape.addRoundRect(track, floatArrayOf(a, a, b, b, b, b, a, a), Path.Direction.CW) // parca: Android'in kendi görünümü
        k.fill.shader = null
        k.fill.color = color
        c.drawPath(shape, k.fill)
    }

    fun box(c: Canvas, x: Float, y: Float, on: Float, k: PickKit) {
        r.set(x - k.dp(8f), y - k.dp(8f), x + k.dp(8f), y + k.dp(8f))
        k.line.strokeWidth = k.dp(2f)
        k.line.color = LoxyDesign.tint(tone(MARK, k), k.accent, on)
        c.drawRoundRect(r, k.dp(2f), k.dp(2f), k.line) // parca: Android'in kendi görünümü
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(k.accent, on)
        c.drawRoundRect(r, k.dp(2f), k.dp(2f), k.fill) // parca: Android'in kendi görünümü
        val h = k.dp(8f)
        whole.rewind()
        whole.moveTo(x - h * 0.72f, y + h * 0.04f)
        whole.lineTo(x - h * 0.22f, y + h * 0.52f)
        whole.lineTo(x + h * 0.78f, y - h * 0.52f)
        measure.setPath(whole, false)
        shape.rewind()
        measure.getSegment(0f, measure.length * on, shape, true)
        k.line.color = on(k.accent)
        c.drawPath(shape, k.line)
    }

    fun choice(c: Canvas, x: Float, y: Float, on: Float, k: PickKit) {
        k.line.strokeWidth = k.dp(2f)
        k.line.color = LoxyDesign.tint(tone(MARK, k), k.accent, on)
        c.drawCircle(x, y, k.dp(9f), k.line)
        k.fill.shader = null
        k.fill.color = k.accent
        c.drawCircle(x, y, k.dp(5f) * on, k.fill)
    }

    fun word(id: Int): String = Resources.getSystem().getString(id)

    /** Material's dialog in the middle of [s], [at] on its spring, [seen] 0..1. */
    fun alert(c: Canvas, s: RectF, title: String, text: String, at: Float, seen: Float, k: PickKit) {
        val w = k.dp(312f)
        val h = k.dp(172f)
        r.set(s.centerX() - w / 2f, s.centerY() - h / 2f, s.centerX() + w / 2f, s.centerY() + h / 2f)
        val n = c.saveLayerAlpha(s, (255 * seen).toInt())
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(Color.BLACK, 0.32f)
        c.drawRect(s, k.fill)
        c.scale(0.92f + 0.08f * at, 0.92f + 0.08f * at, s.centerX(), s.centerY())
        k.fill.color = tone(DIALOG, k)
        c.drawRoundRect(r, k.dp(28f), k.dp(28f), k.fill) // parca: Android'in kendi görünümü
        k.label(c, title, r.left + k.dp(24f), r.top + k.dp(48f), 24f, 400, k.ink, Paint.Align.LEFT)
        k.label(c, text, r.left + k.dp(24f), r.top + k.dp(82f), 14f, 400, k.ink2, Paint.Align.LEFT)
        val y = r.bottom - k.dp(32f)
        val ok = word(android.R.string.ok)
        k.label(c, ok, r.right - k.dp(28f), y, 14f, 600, k.accent, Paint.Align.RIGHT)
        k.label(c, word(android.R.string.cancel), r.right - k.dp(52f) - k.textWidth(ok, 14f, 600), y, 14f, 600, k.accent, Paint.Align.RIGHT)
        c.restoreToCount(n)
    }

    /** Material's menu, its upper right corner at [x], [y]. */
    fun menu(c: Canvas, x: Float, y: Float, rows: List<String>, grown: Float, seen: Float, k: PickKit) {
        r.set(x - k.dp(200f), y, x, y + k.dp(16f + 48f * rows.size))
        val n = c.saveLayerAlpha(r.left - 1f, r.top - 1f, r.right + 1f, r.bottom + 1f, (255 * seen).toInt())
        c.scale(0.9f + 0.1f * grown, 0.9f + 0.1f * grown, x, y)
        k.fill.shader = null
        k.fill.color = tone(MENU, k)
        c.drawRoundRect(r, k.dp(16f), k.dp(16f), k.fill) // parca: Android'in kendi görünümü
        rows.forEachIndexed { i, name ->
            k.label(c, name, r.left + k.dp(16f), r.top + k.dp(8f + 48f * i + 30f), 16f, 400, k.ink, Paint.Align.LEFT)
        }
        c.restoreToCount(n)
    }
}

/** The symbol of a row on a round plate, as Android's own Settings shows it. */
internal class StockPlate(symbol: Int, private val color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = ParcaSembol.of(symbol, ParcaSembol.Agirlik.ORTA)

    override fun draw(c: Canvas) {
        val b = bounds
        paint.color = color
        c.drawCircle(b.exactCenterX(), b.exactCenterY(), b.width() * 0.62f, paint)
        val h = (b.width() * 0.36f).toInt()
        glyph.setBounds(b.centerX() - h, b.centerY() - h, b.centerX() + h, b.centerY() + h)
        glyph.setTint(Color.WHITE)
        glyph.draw(c)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** One of the phone's app icons in the look the user has chosen for them, for the parts that show an app. */
internal class IconPicture(private val k: PickKit, private val i: Int) : Drawable() {
    private val r = RectF()

    override fun draw(c: Canvas) {
        r.set(bounds)
        k.icon(c, r, i)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
