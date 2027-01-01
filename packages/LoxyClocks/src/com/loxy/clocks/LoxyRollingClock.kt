/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.view.View
import com.loxy.common.LoxyRollingText

/**
 * Item 308 (22 Dec): the lock clock's numerals roll upwards when the time changes (the approved movement:
 * [LoxyRollingText]). Plain numerals are drawn by it; the numerals of the system glass become pieces of the glass's
 * own shape ([View.setLoxyGlassPieces]), so they stay real glass while they move.
 */
internal class LoxyRollingClock(private val glass: View) {

    /** One roll per line of the clock. */
    val rolls = Array(MAX_LINES) { LoxyRollingText() }

    private val x = FloatArray(MAX_LINES)
    private val y = FloatArray(MAX_LINES)
    private val right = FloatArray(MAX_LINES)
    private var count = 0
    private var fontKey = ""

    private var paths: Array<Path>? = null
    private var state = FloatArray(0)
    /** Piece of (line, id + 1), or -1. */
    private val piece = IntArray(MAX_LINES * (LoxyRollingText.IDS + 1))
    private var askedAt = 0L

    /** This frame's outline of the moving numerals (for what stands in front of them). */
    val outline = Path()
    private val one = Path()
    private val widths = FloatArray(16)
    private val matrix = Matrix()

    val rolling: Boolean
        get() = (0 until count).any { rolls[it].isRolling }

    /**
     * The clock's lines as they are at rest now. A new text rolls in when [animate] is set and nothing else about
     * the clock changed ([font]: another design or size simply appears).
     */
    fun lay(
        p: LoxyRollingText.Glyphs,
        font: String,
        lines: List<String>,
        xs: FloatArray,
        ys: FloatArray,
        animate: Boolean,
        now: Long,
    ) {
        val n = minOf(lines.size, MAX_LINES)
        val same = font == fontKey && n == count
        fontKey = font
        for (i in 0 until n) {
            var end = xs[i]
            if (lines[i].length <= widths.size) {
                p.widths(lines[i], widths)
                for (k in lines[i].indices) end += widths[k]
            }
            val sameLine = same && kotlin.math.abs(ys[i] - y[i]) < 0.5f
            if (rolls[i].setText(lines[i], animate && sameLine, now)) {
                release()
                if (rolls[i].isRolling) rolls[i].shiftFrom(right[i] - end, now)
            } else if (!sameLine || !animate) {
                if (rolls[i].isRolling) {
                    rolls[i].finish()
                    release()
                }
            }
            x[i] = xs[i]
            y[i] = ys[i]
            right[i] = end
        }
        count = n
    }

    /**
     * Item 404.6: every character of the clock at rest, as [p] draws it: the character, its outline (a new path) and the
     * middle of its line's figures.
     */
    fun each(p: LoxyRollingText.Glyphs, give: (Char, Path, Float) -> Unit) {
        for (l in 0 until count) {
            val text = rolls[l].text()
            if (text.length > widths.size) continue
            p.widths(text, widths)
            var at = x[l]
            for (i in text.indices) {
                val shape = Path()
                p.outline(text[i], text.length - 1 - i, at, y[l], shape)
                give(text[i], shape, y[l] + p.centre())
                at += widths[i]
            }
        }
    }

    /** Ends the roll and gives the glass back to its outline. */
    fun release() {
        if (paths == null) return
        paths = null
        glass.setLoxyGlassPieces(null, null)
    }

    fun draw(canvas: Canvas, p: android.graphics.Paint, line: Int, now: Long) =
        rolls[line].draw(canvas, p, x[line], y[line], now)

    /**
     * The glass takes this frame of the roll. True while it goes on: the caller then leaves the glass's outline as
     * it was before the roll. The first frames only wait for the pieces' masks, with the old time still standing.
     */
    fun drawGlass(p: LoxyRollingText.Glyphs, now: Long): Boolean {
        if (!rolling) {
            release()
            return false
        }
        val shapes = paths ?: cast(p).also {
            paths = it
            askedAt = now
        }
        state.fill(0f)
        outline.rewind()
        for (l in 0 until count) {
            rolls[l].pieces(p, x[l], y[l], now) { c, slot, id, px, cx, cy, dx, dy, scale, alpha ->
                val k = piece[l * (LoxyRollingText.IDS + 1) + id + 1]
                if (k >= 0) {
                    val o = k * FLOATS
                    state[o] = cx
                    state[o + 1] = cy
                    state[o + 2] = dx
                    state[o + 3] = dy
                    state[o + 4] = scale
                    state[o + 5] = alpha
                }
                p.outline(c, slot, px, y[l], one)
                matrix.setScale(scale, scale, cx, cy)
                matrix.postTranslate(dx, dy)
                one.transform(matrix)
                outline.addPath(one)
            }
        }
        if (glass.setLoxyGlassPieces(shapes, state)) return true
        if (now - askedAt > WAIT_NS) {
            // no glass that can move here: the new time simply appears
            for (l in 0 until count) rolls[l].finish()
            release()
            return false
        }
        for (l in 0 until count) rolls[l].holdAtStart(now)
        return true
    }

    /** The outlines of every numeral that takes part, at rest; the ones that stay are one piece per line. */
    private fun cast(p: LoxyRollingText.Glyphs): Array<Path> {
        val out = ArrayList<Path>()
        piece.fill(-1)
        for (l in 0 until count) {
            rolls[l].cast(p, x[l], y[l]) { c, slot, id, px, _, _, _, _, _, _ ->
                val at = l * (LoxyRollingText.IDS + 1) + id + 1
                p.outline(c, slot, px, y[l], one)
                if (piece[at] < 0) {
                    piece[at] = out.size
                    out.add(Path())
                }
                out[piece[at]].addPath(one)
            }
        }
        state = FloatArray(out.size * FLOATS)
        return out.toTypedArray()
    }

    private companion object {
        const val MAX_LINES = 2
        /** LoxyMaterial.PIECE_FLOATS. */
        const val FLOATS = 6
        const val WAIT_NS = 400_000_000L
    }
}
