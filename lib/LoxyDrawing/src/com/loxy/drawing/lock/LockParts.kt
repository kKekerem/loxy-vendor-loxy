/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.lock

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyCanvasLayout
import com.loxy.common.LoxyCanvasRenderer
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxySquircle
import com.loxy.drawing.matrix.DotFaces
import com.loxy.drawing.matrix.DotPanel
import com.loxy.drawing.matrix.DotRing
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Item 399: the small pieces and the live matrix of the lock screen and the AOD, for whoever shows them: the lock screen
 * itself and the editor. It keeps what moves (the rings that fill, the lights of the matrix) and says when it has to be
 * drawn again: [step] while something moves, [next] for when something will. In between nothing is computed.
 */
class LockParts : LoxyCanvasRenderer.Parts {
    val facts = LockFacts()
    /** What is written on the picture itself while the screen is on, where the user chose no colour: dark on a light one. */
    var ink = Color.WHITE
    private val piece = LockPiece()
    private val boards = HashMap<String, Board>()
    private val ring = DotRing()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    private var grown = 1f
    private var grow = 0f

    /** What comes over the time for a moment: its face, from when and until when (uptime, ms). */
    private class Visit(val face: String, val from: Long, val until: Long)

    private val visits = ArrayList<Visit>()
    private var known = false
    private var charging = false
    private var waiting = 0
    private var track: String? = null
    private var quiet = 0L

    /** The lights of one matrix; the lock screen's and the AOD's are the same ones when they are the same size. */
    private class Board(val cols: Int, val rows: Int, val round: Boolean) {
        val panel = DotPanel(cols, rows, if (round) DotPanel.ROUND else DotPanel.CAPSULE)
        var says: String? = null
        var face = ""
        var seen = false
    }

    // ------------------------------------------------------------------ what happens

    /** The screen came on at [at]: the rings fill up. */
    fun wake(at: Long) {
        grown = 0f
        grow = 0f
        quiet = at + QUIET_MS
    }

    /** The phone went to the AOD at [at]: the weather shows itself once, if a matrix may show it. */
    fun sleep(at: Long) {
        visits.clear()
        quiet = at + QUIET_MS
        if (facts.weather != null) visits.add(Visit(DotFaces.WEATHER, at + 2500L, at + 6500L))
    }

    /** [facts] changed at [at] (uptime): what has just happened comes to the matrix, unless it is no [news]. */
    fun heard(at: Long, news: Boolean = true) {
        val playing = facts.music?.takeIf { it.playing }?.title
        if (known && news) {
            if (facts.charging && !charging) come(DotFaces.CHARGE, at, 4000L)
            // on the way to another screen the list of notifications is only filled again: nothing came
            if (facts.waiting > waiting && at >= quiet) come(DotFaces.NOTICE, at, 4000L)
            if (playing != null && playing != track) come(DotFaces.MUSIC, at, 5000L)
        }
        known = true
        charging = facts.charging
        waiting = facts.waiting
        track = playing
    }

    private fun come(face: String, at: Long, long: Long) {
        visits.clear()
        visits.add(Visit(face, at, at + long))
    }

    // ------------------------------------------------------------------ time passes

    /** Brings the matrices of [l]'s [canvas] to what they show at [at] (uptime). [still]: without a way there. */
    fun prepare(l: LoxyCanvasLayout, canvas: String, at: Long, still: Boolean = false) {
        visits.removeAll { it.until <= at }
        for (e in l.canvas(canvas)) {
            if (!LoxyCanvasLayout.live(e)) continue
            val b = board(e)
            val visit = visits.lastOrNull { it.from <= at && shows(e, it.face) && DotFaces.says(it.face, facts) != null }
            val face = visit?.face ?: DotFaces.TIME
            val says = face + "/" + DotFaces.says(face, facts) + if (b.round) "/${facts.battery}" else ""
            if (says == b.says) continue
            val other = face != b.face
            b.says = says
            b.face = face
            // a new face grows out of the middle; within one only what changes changes
            b.panel.show(b.cols / 2f, b.rows / 2f, if (other) SPREAD else 0f) { DotFaces.draw(it, face, facts, b.cols, b.rows, b.round) }
            if (still || !b.seen) b.panel.settle()
            b.seen = true
        }
    }

    /** [dt] seconds later. False = everything stands. */
    fun step(dt: Float): Boolean {
        var moving = false
        if (grown != 1f || grow != 0f) {
            val h = min(dt, 0.05f)
            grow += ((1f - grown) * GROW_K - grow * 2f * 0.86f * sqrt(GROW_K)) * h
            grown += grow * h
            if (abs(1f - grown) < 0.002f && abs(grow) < 0.01f) {
                grown = 1f
                grow = 0f
            } else moving = true
        }
        for (b in boards.values) if (b.panel.step(dt)) moving = true
        return moving
    }

    /** Milliseconds after [at] at which [prepare] has something new, without news from the phone; -1 = not before the next minute. */
    fun next(l: LoxyCanvasLayout, canvas: String, at: Long): Long {
        val live = l.canvas(canvas).filter { LoxyCanvasLayout.live(it) }
        if (live.isEmpty()) return -1L
        var soon = Long.MAX_VALUE
        for (v in visits) {
            if (live.none { shows(it, v.face) }) continue
            if (v.from > at) soon = min(soon, v.from - at)
            if (v.until > at) soon = min(soon, v.until - at)
            // the seconds of what plays
            if (v.face == DotFaces.MUSIC && v.from <= at && v.until > at && facts.music?.playing == true) {
                soon = min(soon, 1000L - (facts.music?.now() ?: 0L) % 1000L)
            }
        }
        return if (soon == Long.MAX_VALUE) -1L else max(16L, soon)
    }

    // ------------------------------------------------------------------ drawing

    override fun draws(e: LoxyCanvasLayout.Element): Boolean = LoxyCanvasLayout.PIECE == e.type || LoxyCanvasLayout.live(e)

    override fun draw(c: Canvas, e: LoxyCanvasLayout.Element, cells: RectF, s: LoxyCanvasRenderer.State, color: Int, night: Float) {
        if (e.type == LoxyCanvasLayout.PIECE) {
            piece.draw(c, what(e), cells, e.w > 1, facts, s.density, inked(e, color, night), NIGHT, night, grown.coerceIn(0f, 1.04f))
            return
        }
        val b = board(e)
        body(e, cells, s.density, box)
        val ground = if (e.props.optString(GROUND, DARK) == DARK) 1f - night else 0f
        val see = Color.alpha(color) / 255f
        if (ground > 0.004f) {
            // a device of its own on the picture; on the AOD its lights stand in the dark
            fill.color = Color.argb((255 * BODY * ground * min(1f, see * 1.2f)).roundToInt(), 8, 8, 10)
            LoxySquircle.draw(c, box, box.height() / 2f, fill)
            LoxyEdge.draw(c, box, box.height() / 2f, NIGHT, ground * see, s.density)
        }
        val lit = if (e.props.optString(GROUND, DARK) == DARK) color else inked(e, color, night)
        val inner = box
        if (b.round) {
            val r = box.width() / 2f
            val light = r * 0.045f
            ring.draw(c, box.centerX(), box.centerY(), r - light * 1.6f, light, minute() + 1f, lit)
            inner.inset(light * 3.4f, light * 3.4f)
        } else inner.inset(box.height() * 0.045f, box.height() * 0.045f)
        b.panel.draw(c, inner, lit)
    }

    /** [color], or [ink] where the user chose none; on the AOD it is always the light one. */
    private fun inked(e: LoxyCanvasLayout.Element, color: Int, night: Float): Int {
        if (ink == Color.WHITE || night >= 0.999f || e.props.optString("color", "").isNotEmpty()) return color
        fun way(a: Int, b: Int) = (a + (b - a) * night).roundToInt()
        return Color.argb(Color.alpha(color), way(Color.red(ink), Color.red(color)), way(Color.green(ink), Color.green(color)),
            way(Color.blue(ink), Color.blue(color)))
    }

    /** Where the body of [e] is in [cells]: what the host lays its glass under. */
    fun body(e: LoxyCanvasLayout.Element, cells: RectF, unit: Float, out: RectF): RectF {
        if (e.type == LoxyCanvasLayout.PIECE) return piece.body(what(e), cells, e.w > 1, unit, out)
        val gap = 4f * unit
        val b = board(e)
        if (b.round) {
            val r = min(cells.width(), cells.height()) / 2f - gap
            out.set(cells.centerX() - r, cells.centerY() - r, cells.centerX() + r, cells.centerY() + r)
        } else out.set(cells.left + gap, cells.top + gap, cells.right - gap, cells.bottom - gap)
        return out
    }

    /** Whether [e] lies on the system's glass while the screen is on. */
    fun glass(e: LoxyCanvasLayout.Element): Boolean =
        if (e.type == LoxyCanvasLayout.PIECE) e.props.optString(GROUND, GLASS) == GLASS
        else LoxyCanvasLayout.live(e) && e.props.optString(GROUND, DARK) == GLASS

    private fun what(e: LoxyCanvasLayout.Element) = e.props.optString(LoxyCanvasLayout.WHAT, LockPiece.BATTERY)

    private fun shows(e: LoxyCanvasLayout.Element, face: String) = !e.props.optString(HIDDEN, "").split(',').contains(face)

    private fun board(e: LoxyCanvasLayout.Element): Board {
        val round = e.props.optString(LoxyCanvasLayout.FACE, LoxyCanvasLayout.CAPSULE) == LoxyCanvasLayout.ROUND
        val fine = e.props.optInt(LIGHTS, LIGHTS_DEFAULT).coerceIn(LIGHTS_MIN, LIGHTS_MAX)
        // a small one gets smaller lights: under 21 of them no time can be read
        val across = if (round) min(e.w, e.h) else e.w
        val cols = max(21, across * fine) or 1
        val rows = if (round) cols else max(13, (cols * e.h / e.w.toFloat()).roundToInt()) or 1
        // two that do not tell the same things have lights of their own
        val key = "$cols $rows $round ${e.props.optString(HIDDEN, "")}"
        return boards.getOrPut(key) {
            // sizes tried while an element was pulled larger are not kept
            if (boards.size > 6) boards.clear()
            Board(cols, rows, round)
        }
    }

    private fun minute() = Calendar.getInstance().apply { timeInMillis = facts.now }.get(Calendar.MINUTE)

    companion object {
        /** props: what lies under it, [DARK], [GLASS] or [NONE]. */
        const val GROUND = "ground"
        const val DARK = "dark"
        const val GLASS = "glass"
        const val NONE = "none"
        /** props of a matrix: how many lights a cell is wide. */
        const val LIGHTS = "lights"
        const val LIGHTS_MIN = 6
        const val LIGHTS_MAX = 14
        const val LIGHTS_DEFAULT = 10
        /** props of a matrix: the faces of [DotFaces.EVENTS] that do not come, with commas between them. */
        const val HIDDEN = "hidden"

        private const val NIGHT = 0xFF0A0A0C.toInt()
        private const val BODY = 0.94f
        private const val QUIET_MS = 1500L
        private const val SPREAD = 0.28f
        private const val GROW_K = 130f
    }
}
