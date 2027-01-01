/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.matrix

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.drawing.lock.LockFacts
import com.loxy.parca.ParcaSembol
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 399.2: what the live matrix shows. The time is its rest; the others come for a moment when they happen, and each
 * of them says something the phone really knows ([LockFacts]).
 */
object DotFaces {
    const val TIME = "time"
    const val CHARGE = "charge"
    const val WEATHER = "weather"
    const val MUSIC = "music"
    const val NOTICE = "notice"

    /** What can be turned off, and what it is called. */
    val EVENTS = listOf(CHARGE to "Şarj", NOTICE to "Bildirim", MUSIC to "Müzik", WEATHER to "Hava")

    /** What [face] says now; the picture changes when this changes. Null = the phone does not know it. */
    fun says(face: String, f: LockFacts): String? = when (face) {
        CHARGE -> if (f.battery >= 0) "${f.battery} ${f.charging}" else null
        WEATHER -> f.weather?.let { "${it.now} ${it.symbol}" }
        MUSIC -> f.music?.let { if (it.length > 0L) "${it.now() / 1000L}" else it.title }
        NOTICE -> if (f.waiting > 0) "${f.waiting}" else null
        else -> time(f)
    }

    /** Draws [face] into a panel of [cols] x [rows] lights. [round]: a round one, narrow at its top and foot. */
    fun draw(c: Canvas, face: String, f: LockFacts, cols: Int, rows: Int, round: Boolean) {
        when (face) {
            CHARGE -> with(c, ParcaSembol.SIMSEK, "${max(0, f.battery)}", cols, rows, round, f.battery / 100f)
            WEATHER -> f.weather?.let { with(c, it.symbol, "${it.now}°", cols, rows, round, -1f) }
            MUSIC -> f.music?.let {
                val at = it.now()
                if (it.length > 0L) with(c, ParcaSembol.MUZIK, clock(at), cols, rows, round, at / it.length.toFloat())
                else with(c, ParcaSembol.MUZIK, "", cols, rows, round, -1f)
            }
            NOTICE -> with(c, ParcaSembol.ZIL, if (f.waiting > 99) "99" else "${f.waiting}", cols, rows, round, -1f)
            else -> time(c, f, cols, rows, round)
        }
    }

    private fun time(c: Canvas, f: LockFacts, cols: Int, rows: Int, round: Boolean) {
        val s = time(f)
        val room = cols - max(4, cols / 6)
        // a round panel carries the battery under the time
        val foot = round && rows >= 31 && f.battery >= 0
        val h = DotType.fit(s, room, min(17, rows - 6))
        if (DotType.width(s, h) <= room) {
            val top = ((rows - h) * (if (foot) 0.44f else 0.5f)).roundToInt()
            DotType.centered(c, s, cols / 2f, top, h)
            if (foot) DotType.bar(c, RectF(cols * 0.30f, rows * 0.72f, cols * 0.70f, rows * 0.72f + 2f), f.battery / 100f)
            return
        }
        // too narrow for one line: the hours stand on the minutes
        val two = s.split(':')
        val line = min((rows - 4) / 2, 13)
        val top = (rows - 2 * line - 1) / 2
        DotType.centered(c, two[0], cols / 2f, top, line)
        DotType.centered(c, two[1], cols / 2f, top + line + 1, line)
    }

    /** A sign, a word beside it, and a bar of lights below when [share] says one. */
    private fun with(c: Canvas, sign: Int, word: String, cols: Int, rows: Int, round: Boolean, share: Float) {
        val bar = share >= 0f && rows >= 19
        val body = if (bar) rows - 6 else rows
        val high = min(15, body - 6).coerceAtLeast(7)
        val side = min(cols * 0.36f, body * 0.72f).coerceAtMost(22f)
        // under 13 lights a sign cannot be told from a blot
        val shown = side >= 13f
        var h = high
        val room = cols - (if (round) cols / 4 else 6) - if (shown) side.roundToInt() + 3 else 0
        h = DotType.fit(word, room, h)
        val w = if (word.isEmpty()) 0 else DotType.width(word, h)
        val all = (if (shown) side else 0f) + (if (shown && w > 0) 3f else 0f) + w
        var x = (cols - all) / 2f
        val middle = body / 2f
        if (shown) {
            DotType.sign(c, sign, x + side / 2f, middle, side)
            x += side + 3f
        }
        if (w > 0) DotType.write(c, word, x.roundToInt(), (middle - h / 2f).roundToInt(), h)
        if (bar) {
            val part = if (round) 0.27f else 0.20f
            DotType.bar(c, RectF(cols * part, rows - 8f, cols * (1f - part), rows - 5f), share)
        }
    }

    private fun time(f: LockFacts): String = SimpleDateFormat(if (f.hours24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(f.now))

    private fun clock(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60_000L, ms / 1000L % 60L)
}
