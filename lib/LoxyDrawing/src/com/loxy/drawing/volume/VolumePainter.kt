/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.volume

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.drawing.Springs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Item 317.14: the volume indicator beside the key, for the system and for the choice page: the shape of its glass at
 * every moment, and what stands on it. [u] is a 393rd of the screen's width.
 */
object VolumePlan {
    const val CAPSULE = "kapsul"
    const val DROP = "damla"
    const val STREAMS = "sesler"
    const val HEIGHT = 196f
    const val WIDTH = 56f
    private const val SLIM = 12f
    private const val BORN = 58f

    /**
     * The capsule. [show]: 0 = inside the edge [edge] at the key [y], 1 = there (may pass 1); [full]: 0 = slimmed to a
     * sliver; [rubber]: pushed past the top (+) or the bottom (-).
     */
    @JvmStatic
    fun capsule(out: RectF, show: Float, full: Float, rubber: Float, u: Float, edge: Float, y: Float) {
        // it is born as a drop no longer than the key and stretches to its length while it leaves the edge
        val grown = Springs.smooth(0f, 0.8f, show) + max(0f, show - 1f)
        val w = max(4f * u, Springs.lerp(SLIM, WIDTH, full) * u * (0.55f + 0.45f * min(1f, show)) - abs(rubber) * 0.9f * u)
        val h = Springs.lerp(BORN, HEIGHT, grown) * u + abs(rubber) * 5f * u
        val gap = Springs.lerp(6f, 14f, full) * u
        val right = Springs.lerp(edge + w + 3f * u, edge - gap, show)
        val cy = y - rubber * 2.6f * u
        out.set(right - w, cy - h / 2f, right, cy + h / 2f)
    }

    /** A capsule centred on the edge: the half on the screen is the drop. */
    @JvmStatic
    fun drop(out: RectF, show: Float, rubber: Float, u: Float, edge: Float, y: Float) {
        val depth = 50f * u * max(0f, show)
        val h = Springs.lerp(BORN, 190f, Springs.smooth(0f, 0.8f, show) + max(0f, show - 1f)) * u + abs(rubber) * 5f * u
        val cy = y - rubber * 2.6f * u
        out.set(edge - depth, cy - h / 2f, edge + depth, cy + h / 2f)
    }

    /** The card of all streams, growing out of the [capsule]. */
    @JvmStatic
    fun card(out: RectF, capsule: RectF, open: Float, u: Float) {
        val w = Springs.lerp(capsule.width(), CARD_WIDTH * u, open)
        val h = Springs.lerp(capsule.height(), (HEIGHT + 64f) * u, open)
        val top = capsule.top - (h - capsule.height()) * 0.3f
        out.set(capsule.right - w, top, capsule.right, top + h)
    }

    @JvmStatic
    fun cardRadius(card: RectF, open: Float, u: Float) =
        min(Springs.lerp(card.width() / 2f, 34f * u, Springs.clamp(open)), card.width() / 2f)

    /** The small circle under the capsule that opens the card; its size also says whether it is there. */
    @JvmStatic
    fun more(out: RectF, capsule: RectF, show: Float, open: Float, full: Float, u: Float) {
        val k = max(0f, 1f - open * 1.5f) * full * Springs.smooth(0.55f, 1f, show)
        if (k <= 0.05f) {
            out.setEmpty()
            return
        }
        val d = 40f * u * k
        val top = capsule.bottom + 12f * u
        out.set(capsule.centerX() - d / 2f, top, capsule.centerX() + d / 2f, top + d)
    }

    /** The track of stream [i] of [n] in the open card. */
    @JvmStatic
    fun column(out: RectF, card: RectF, i: Int, n: Int, u: Float) {
        val gap = (card.width() - n * WIDTH * u) / (n + 1f)
        val x = card.left + gap + i * (WIDTH * u + gap)
        out.set(x, card.top + 18f * u, x + WIDTH * u, card.bottom - 46f * u)
    }

    private const val CARD_WIDTH = 4f * WIDTH + 5f * 14f
}

/** Draws the levels on the glass. */
class VolumePainter(private val picture: Picture) {
    /** The system's own pictures: [step] 0 = silent, 1 = low, 2 = loud. */
    interface Picture {
        fun draw(c: Canvas, stream: Int, step: Int, r: RectF, color: Int)
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val bar = RectF()
    private val at = RectF()

    /** The light theme: what stands on the glass is dark, and the empty part of a level is a shade deeper. */
    @JvmField var light = false

    /** What stands on the glass itself. */
    fun ink(alpha: Float) = LoxyDesign.withAlpha(if (light) DARK else Color.WHITE, alpha)

    /** The empty part of a level. */
    fun groove(alpha: Float) = if (light) LoxyDesign.withAlpha(Color.BLACK, 0.15f * alpha) else LoxyDesign.withAlpha(Color.WHITE, 0.16f * alpha)

    /** An object of the gauge, with the razor-thin line and the light on its edge; [u] is one dp. */
    fun body(c: Canvas, r: RectF, radius: Float, color: Int, u: Float) {
        fill.color = color
        LoxyEdge.body(c, r, radius, fill, u)
    }

    /**
     * A level that stands in [r]: white from the bottom; the picture at the foot is white on the glass and dark where the
     * level covers it, cut exactly at the level. [full] 0 = slimmed to a sliver: the level alone.
     */
    fun level(c: Canvas, r: RectF, u: Float, level: Float, stream: Int, full: Float, alpha: Float, alone: Boolean = true) {
        val inset = Springs.lerp(3f, 5f, full) * u
        val wide = r.width() - 2f * inset
        if (wide <= 0f || r.height() <= 2f * inset) return
        if (light && alone) {
            // white on a light glass: the level needs a groove to stand in
            bar.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
            body(c, bar, wide / 2f, groove(alpha), u)
        }
        val high = max(wide, (r.height() - 2f * inset) * Springs.clamp(level))
        bar.set(r.left + inset, r.bottom - inset - high, r.right - inset, r.bottom - inset)
        body(c, bar, wide / 2f, LoxyDesign.withAlpha(Color.WHITE, 0.95f * alpha), u)
        val a = alpha * Springs.smooth(0.4f, 0.8f, full)
        if (a <= 0.01f) return
        val size = 23f * u * min(1f, wide / (40f * u))
        val cy = r.bottom - inset - wide / 2f
        at.set(r.centerX() - size / 2f, cy - size / 2f, r.centerX() + size / 2f, cy + size / 2f)
        // the lowest level is a whole circle, so the picture is always on white
        symbol(c, stream, level, at, LoxyDesign.withAlpha(DARK, a))
    }

    /** The level inside the drop: a slim track, and the picture below it. */
    fun drop(c: Canvas, r: RectF, u: Float, edge: Float, level: Float, stream: Int, show: Float) {
        val a = Springs.smooth(0.35f, 0.9f, show)
        val depth = edge - r.left
        val w = 18f * u * min(1f, show)
        val h = r.height() - 74f * u
        if (a <= 0.01f || h < w) return
        val cx = edge - depth * 0.52f
        val cy = r.centerY() - 11f * u
        bar.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        body(c, bar, w / 2f, if (light) groove(1.2f * a) else LoxyDesign.withAlpha(Color.WHITE, 0.24f * a), u)
        val foot = bar.bottom
        bar.top = foot - max(w, h * Springs.clamp(level))
        body(c, bar, w / 2f, LoxyDesign.withAlpha(Color.WHITE, 0.96f * a), u)
        val s = 19f * u
        at.set(cx - s / 2f, foot + 8f * u, cx + s / 2f, foot + 8f * u + s)
        symbol(c, stream, level, at, ink(a))
    }

    /** One stream of the open card. */
    fun stream(c: Canvas, r: RectF, u: Float, level: Float, stream: Int, name: String, face: Typeface, alpha: Float) {
        if (alpha <= 0.01f) return
        body(c, r, r.width() / 2f, groove(alpha), u)
        level(c, r, u, level, stream, 1f, alpha, false)
        text.typeface = face
        text.textSize = 12.5f * u
        text.color = ink(alpha)
        c.drawText(name, r.centerX(), r.bottom + 26f * u, text)
    }

    /** The three dots. */
    fun more(c: Canvas, r: RectF, alpha: Float) {
        if (r.isEmpty) return
        fill.color = ink(alpha)
        for (i in -1..1) c.drawCircle(r.centerX() + i * r.width() * 0.2f, r.centerY(), r.width() * 0.062f, fill)
    }

    /** The pictures melt into each other as the level passes their borders, instead of jumping. */
    fun symbol(c: Canvas, stream: Int, level: Float, r: RectF, color: Int) {
        val silent = 1f - Springs.smooth(0f, 0.035f, level)
        val loud = Springs.smooth(0.29f, 0.41f, level)
        step(c, stream, 0, silent, r, color)
        step(c, stream, 1, 1f - max(silent, loud), r, color)
        step(c, stream, 2, loud, r, color)
    }

    private fun step(c: Canvas, stream: Int, n: Int, a: Float, r: RectF, color: Int) {
        if (a <= 0.01f) return
        val s = 0.82f + 0.18f * a
        c.save()
        c.scale(s, s, r.centerX(), r.centerY())
        picture.draw(c, stream, n, r, LoxyDesign.withAlpha(color, Color.alpha(color) / 255f * a))
        c.restore()
    }

    private companion object {
        const val DARK = 0xFF1C1C1E.toInt()
    }
}
