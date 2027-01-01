/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.loxy.common.LoxyCanvasRenderer

/**
 * The battery element of the lock screen and the AOD: the battery the user chose for the status bar, in the element's
 * colour. While it charges, and at 20 % and below, it has the colour it has in the status bar.
 */
class LoxyCanvasBattery : LoxyCanvasRenderer.BatteryArt {
    /** [LoxyBatteryStyle]; Android's own drawing has none here and is shown as the filled one. */
    var style = LoxyBatteryStyle.PILL
    var showPercent = true
    private val painter = LoxyBatteryPainter()
    private val ink = Paint()

    private fun shown() = if (LoxyBatteryStyle.isCustom(style)) style else LoxyBatteryStyle.PILL

    override fun width(h: Float, level: Int, charging: Boolean): Float =
        painter.measure(shown(), h, "%$level", showPercent, if (charging) 1f else 0f)

    override fun draw(c: Canvas, x: Float, cy: Float, h: Float, level: Int, charging: Boolean, color: Int) {
        val w = width(h, level, charging)
        // drawn in white and then given the element's colour; what carries a meaning of its own keeps its colour
        val own = charging || level <= 20 || color and 0xFFFFFF == 0xFFFFFF
        ink.alpha = if (own) Color.alpha(color) else 255
        ink.colorFilter = if (own) null else BlendModeColorFilter(color, BlendMode.SRC_IN)
        val save = c.saveLayer(x - h * 0.2f, cy - h, x + w + h * 0.2f, cy + h, ink)
        c.translate(x, cy - h / 2f)
        painter.draw(c, shown(), w, h, level, "%$level", showPercent, charging, powerSave = false, darkBackground = true, rtl = false)
        c.restoreToCount(save)
    }
}
