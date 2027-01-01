/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * What a moving scene shows again and again, drawn once: the app icons of one look and size on one sheet ([icon]), and
 * whole groups that do not change ([still]). A frame then only places pictures (item 307: 750 ms a frame before).
 */
internal class PickSheets {
    private class Sheet(val bitmap: Bitmap, val side: Int, val pad: Int, val columns: Int)

    private class Asked(var frame: Int, var times: Int)

    private val sheets = HashMap<String, ArrayList<Sheet>>()
    private val asked = HashMap<String, Asked>()
    private val stills = LinkedHashMap<String, Bitmap>(16, 0.75f, true)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()
    private var frame = 0

    fun frame() {
        frame++
    }

    /** The icons, the theme or a value changed: everything is drawn anew. */
    fun forget() {
        sheets.clear()
        asked.clear()
        stills.clear()
    }

    /**
     * Draws icon [i] of [count] on [r] from the sheet of [look]; [draw] paints one icon when the sheet is made. While the
     * size moves, the nearest larger sheet is scaled; a size that stays gets its own, so a resting icon is never soft.
     */
    fun icon(c: Canvas, r: RectF, i: Int, count: Int, look: String, alpha: Float, draw: (Canvas, RectF, Int) -> Unit) {
        val side = r.width().roundToInt()
        if (side < 1) return
        val of = sheets.getOrPut(look) { ArrayList() }
        var sheet = of.firstOrNull { it.side == side }
        if (sheet == null) {
            val near = of.filter { it.side >= side * 0.98f && it.side <= side * 2.2f }.minByOrNull { it.side }
            sheet = if (near != null && !stays("$look $side")) near else make(side, count, draw).also {
                of += it
                if (of.size > SIZES) of.removeAt(0)
            }
        }
        val cell = sheet.side + 2 * sheet.pad
        val x = i % sheet.columns * cell
        val y = i / sheet.columns * cell
        src.set(x, y, x + cell, y + cell)
        val pad = sheet.pad * r.width() / sheet.side
        dst.set(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad)
        // pixel on pixel while it rests
        if (sheet.side == side) dst.offsetTo(dst.left.roundToInt().toFloat(), dst.top.roundToInt().toFloat())
        paint.alpha = (255 * alpha).roundToInt()
        c.drawBitmap(sheet.bitmap, src, dst, paint)
    }

    /** True once the same size was wanted in several frames running. */
    private fun stays(key: String): Boolean {
        val a = asked.getOrPut(key) { Asked(frame, 1) }
        if (a.frame == frame) return a.times >= RESTS
        a.times = if (a.frame == frame - 1) a.times + 1 else 1
        a.frame = frame
        return a.times >= RESTS
    }

    private fun make(side: Int, count: Int, draw: (Canvas, RectF, Int) -> Unit): Sheet {
        val pad = ceil(side * PAD).toInt() + 1
        val cell = side + 2 * pad
        val rows = (count + COLUMNS - 1) / COLUMNS
        val at = RectF()
        val b = picture(COLUMNS * cell, rows * cell) { c ->
            for (i in 0 until count) {
                val x = (i % COLUMNS * cell + pad).toFloat()
                val y = (i / COLUMNS * cell + pad).toFloat()
                at.set(x, y, x + side, y + side)
                c.save()
                c.clipRect(x - pad, y - pad, x + side + pad, y + side + pad)
                draw(c, at, i)
                c.restore()
            }
        }
        return Sheet(b, side, pad, COLUMNS)
    }

    /** A group that never changes while [id] and its size stay the same; [draw] paints it with [s] at its own origin. */
    fun still(c: Canvas, s: RectF, id: String, alpha: Float, draw: (Canvas, RectF) -> Unit) {
        val w = ceil(s.width()).toInt()
        val h = ceil(s.height()).toInt()
        if (w < 1 || h < 1 || alpha <= 0f) return
        val key = "$id $w $h"
        val b = stills[key] ?: picture(w, h) { draw(it, RectF(0f, 0f, s.width(), s.height())) }.also {
            stills[key] = it
            if (stills.size > STILLS) stills.remove(stills.keys.first())
        }
        paint.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        c.drawBitmap(b, snap(s.left), snap(s.top), paint)
    }

    private fun snap(v: Float) = v.roundToInt().toFloat().takeIf { abs(it - v) <= 0.5f } ?: v

    private inline fun picture(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap {
        val p = Picture()
        draw(p.beginRecording(w, h))
        p.endRecording()
        // null when the graphics memory has no room for it: the same picture in ordinary memory
        val b: Bitmap? = Bitmap.createBitmap(p, w, h, Bitmap.Config.HARDWARE)
        return b ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    private companion object {
        const val COLUMNS = 7
        const val PAD = 0.14f
        const val SIZES = 4
        const val STILLS = 12
        const val RESTS = 5
    }
}
