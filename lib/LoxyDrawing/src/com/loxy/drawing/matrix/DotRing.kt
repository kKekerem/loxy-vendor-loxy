/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.matrix

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Item 399.2: sixty lights in a ring around a round [DotPanel], one for each minute of the hour. */
class DotRing(private val lights: Int = 60) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)

    /** [lit]: how many of them are on; its fraction is the light that is just coming on. */
    fun draw(c: Canvas, x: Float, y: Float, radius: Float, light: Float, lit: Float, color: Int, strength: Float = 1f) {
        for (i in 0 until lights) {
            val a = 2.0 * PI * i / lights - PI / 2.0
            val px = x + radius * cos(a).toFloat()
            val py = y + radius * sin(a).toFloat()
            val v = (lit - i).coerceIn(0f, 1f)
            val hour = i % 5 == 0
            pen.color = color
            pen.alpha = (Color.alpha(color) * strength * ((if (hour) 0.34f else 0.16f) * (1f - v) + v)).roundToInt()
            c.drawCircle(px, py, light * (if (hour) 0.5f else 0.36f) * (1f - v) + light * 0.5f * v, pen)
            // the last one lit is where the hour stands
            if (v > 0f && lit - i <= 1f) {
                pen.alpha = (Color.alpha(color) * strength * 0.22f * v).roundToInt()
                c.drawCircle(px, py, light * 1.15f, pen)
            }
        }
    }
}
