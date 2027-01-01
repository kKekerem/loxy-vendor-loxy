/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.matrix

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.loxy.parca.ParcaSembol
import com.loxy.parca.ParcaYazi
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Item 399.2: writing and signs for a [DotPanel]. Every numeral is fitted to whole lights, so its top, foot and sides
 * are fully lit; a font laid on the lights as it is leaves a half-lit row on one side of each letter.
 */
object DotType {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val box = RectF()
    private val fit = Matrix()

    /** The lights [s] is wide when it is [height] lights high. */
    fun width(s: String, height: Int, weight: Int = 500): Int {
        var w = 0
        for ((i, ch) in s.withIndex()) w += across(ch, height, weight) + if (i > 0) gap(height) else 0
        return w
    }

    /** The greatest height up to [most] at which [s] is not wider than [room] lights. */
    fun fit(s: String, room: Int, most: Int, weight: Int = 500): Int {
        var h = most
        while (h > 7 && width(s, h, weight) > room) h--
        return h
    }

    /** Writes [s] from the light [left], [top] on. */
    fun write(c: Canvas, s: String, left: Int, top: Int, height: Int, weight: Int = 500) {
        var x = left
        for (ch in s) {
            val w = across(ch, height, weight)
            when (ch) {
                ':' -> {
                    val r = w / 2f
                    c.drawCircle(x + r, top + (height * 0.30f).roundToInt() + (w % 2) * 0.5f, r, pen)
                    c.drawCircle(x + r, top + (height * 0.74f).roundToInt() + (w % 2) * 0.5f, r, pen)
                }
                '°' -> {
                    line.strokeWidth = max(1f, w * 0.28f)
                    c.drawCircle(x + w / 2f, top + w / 2f, (w - line.strokeWidth) / 2f, line)
                }
                else -> {
                    outline(ch, weight)
                    if (box.height() > 0f) {
                        fit.setTranslate(-box.left, -box.top)
                        fit.postScale(w / box.width(), height / box.height())
                        fit.postTranslate(x.toFloat(), top.toFloat())
                        path.transform(fit)
                        c.drawPath(path, pen)
                    }
                }
            }
            x += w + gap(height)
        }
    }

    fun centered(c: Canvas, s: String, middle: Float, top: Int, height: Int, weight: Int = 500) =
        write(c, s, (middle - width(s, height, weight) / 2f).roundToInt(), top, height, weight)

    /** A sign of the Stüdyo's; under 13 lights it cannot be told from a blot. */
    fun sign(c: Canvas, id: Int, x: Float, y: Float, size: Float) {
        val p = ParcaSembol.of(id, ParcaSembol.Agirlik.KALIN)
        p.setBounds(0, 0, 200, 200)
        p.setTint(Color.WHITE)
        val n = c.save()
        c.translate(x - size / 2f, y - size / 2f)
        c.scale(size / 200f, size / 200f)
        p.draw(c)
        c.restoreToCount(n)
    }

    /** A bar of lights, [share] of it lit. */
    fun bar(c: Canvas, r: RectF, share: Float) {
        val round = r.height() / 2f
        pen.alpha = 78
        c.drawRoundRect(r, round, round, pen)
        pen.alpha = 255
        if (share > 0f) c.drawRoundRect(r.left, r.top, r.left + max(r.height(), r.width() * share), r.bottom, round, round, pen)
    }

    /** An open ring, [share] of it lit. */
    fun ring(c: Canvas, x: Float, y: Float, radius: Float, thick: Float, share: Float) {
        line.strokeWidth = thick
        box.set(x - radius, y - radius, x + radius, y + radius)
        line.alpha = 78
        c.drawArc(box, 0f, 360f, false, line)
        line.alpha = 255
        if (share > 0f) c.drawArc(box, -90f, 360f * share, false, line)
    }

    private fun gap(height: Int) = if (height >= 14) 2 else 1

    private fun across(ch: Char, height: Int, weight: Int): Int = when (ch) {
        ':' -> if (height >= 14) 3 else 2
        '°' -> max(3, (height * 0.34f).roundToInt())
        ' ' -> height / 3
        else -> {
            outline(ch, weight)
            max(1, (box.width() * height / box.height()).roundToInt())
        }
    }

    private fun outline(ch: Char, weight: Int) {
        pen.typeface = ParcaYazi.yuz(weight)
        pen.textSize = 200f
        path.rewind()
        pen.getTextPath(ch.toString(), 0, 1, 0f, 0f, path)
        path.computeBounds(box, true)
    }
}
