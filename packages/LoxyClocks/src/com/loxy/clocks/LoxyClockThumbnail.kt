/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/** Picker thumbnail: "12:45" drawn in the clock's style on a dark squircle. */
class LoxyClockThumbnail(private val style: LoxyClockStyle) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        paint.typeface = when (style) {
            LoxyClockStyle.SERIF -> Typeface.create(Typeface.SERIF, 300, false)
            LoxyClockStyle.CURSIVE -> Typeface.create("cursive", Typeface.NORMAL)
            LoxyClockStyle.CYBER, LoxyClockStyle.DOTS -> Typeface.MONOSPACE
            LoxyClockStyle.HAIRLINE -> Typeface.create(Typeface.DEFAULT, 100, false)
            else -> Typeface.create(Typeface.DEFAULT, 600, false)
        }
        paint.textSize = b.height() * 0.32f
        paint.alpha = if (style == LoxyClockStyle.GLASS) 170 else 255
        canvas.drawText("12:45", b.exactCenterX(), b.exactCenterY() + paint.textSize / 3, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth() = 300

    override fun getIntrinsicHeight() = 300
}
