/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.icon

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The clock's and the calendar's face as the layers of an icon, at the time it is now: for pictures of the home screen, so
 * that they show the icon the home screen shows and not the one the app was shipped with.
 */
object LiveIconLayers {
    const val NONE = 0
    const val CLOCK = 1
    const val CALENDAR = 2

    private val CLOCKS = setOf("com.android.deskclock", "com.google.android.deskclock")
    private val CALENDARS = setOf("com.android.calendar", "com.google.android.calendar", "com.loxy.calendar")

    /** Which live face the app [pkg] has. */
    @JvmStatic
    fun kindOf(pkg: String?): Int = when (pkg) {
        in CLOCKS -> CLOCK
        in CALENDARS -> CALENDAR
        else -> NONE
    }

    /** All as large as the visible icon: its plate, the face on it, and the face as a one colour glyph. */
    class Layers(@JvmField val back: Bitmap, @JvmField val fore: Bitmap, @JvmField val glyph: Bitmap)

    @JvmStatic
    fun of(kind: Int, px: Int, dark: Boolean, accent: Int): Layers {
        val own = LiveIconPainter.own(kind == CLOCK, dark, accent)
        val back = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { eraseColor(own.plate) }
        return Layers(back, face(kind, px, own), face(kind, px, LiveIconPainter.Look(0, Color.WHITE, 0)))
    }

    private fun face(kind: Int, px: Int, look: LiveIconPainter.Look): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val r = RectF(0f, 0f, px.toFloat(), px.toFloat())
        val now = Calendar.getInstance()
        val painter = LiveIconPainter()
        if (kind == CLOCK) {
            val minute = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f
            painter.clock(c, r, look, now.get(Calendar.HOUR) + minute / 60f, minute, now.get(Calendar.SECOND).toFloat())
        } else {
            val name = SimpleDateFormat("EEE", Locale.getDefault()).format(now.time).uppercase(Locale.getDefault())
            painter.calendar(c, r, look, name, now.get(Calendar.DAY_OF_MONTH))
        }
        return b
    }
}
