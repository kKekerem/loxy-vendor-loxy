/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.island

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.drawing.Springs
import kotlin.math.max

/**
 * A short message of the island (the charge, a level): the capsule opens out of the camera, shows a picture on its left
 * and a value on its right, and goes back into it. The measures are IslandController's.
 */
class IslandAlert {
    private val body = IslandBody()
    private val r = RectF()

    /** Where the picture and the value go, and how much of them is seen, after [draw]. */
    val icon = RectF()
    val value = RectF()
    var seen = 0f
        private set

    /**
     * On a screen [width] px wide whose dp is [u] px, [t] seconds after it was called and gone after [until]. [camera] in
     * px (empty = none), [notch]: it touches the upper edge.
     */
    fun draw(c: Canvas, width: Float, camera: RectF, notch: Boolean, t: Float, until: Float, u: Float) {
        seen = 0f
        val none = camera.isEmpty
        val low = max(32f * u, if (none) 0f else if (notch) camera.bottom else camera.height() + 10f * u)
        val gap = if (none) 0f else camera.width() + 12f * u
        val full = if (none) 220f * u else gap + 160f * u
        val from = if (none) 0f else camera.width() * 0.7f
        val wide = Springs.at(t, IslandBody.WIDEN[0], IslandBody.WIDEN[1]) - Springs.at(t - until, IslandBody.CLOSE[0], IslandBody.CLOSE[1])
        val tall = Springs.at(t, IslandBody.DEEPEN[0], IslandBody.DEEPEN[1]) - Springs.at(t - until, IslandBody.CLOSE[0], IslandBody.CLOSE[1])
        if (wide <= 0.01f) return
        val w = Springs.lerp(from, full, wide)
        val h = Springs.lerp(if (none) 0f else camera.height() * 0.8f, low, tall)
        val x = if (none) width / 2f else camera.centerX()
        val mid = if (none) 6f * u + low / 2f else camera.centerY()
        val top = if (notch) 0f else mid - h / 2f
        r.set(x - w / 2f, top, x + w / 2f, top + h)
        body.draw(c, r, IslandBody.corner(h, notch, h), if (notch) IslandBody.SHOULDERS * u else 0f, null, 0f, 0.1f, u)
        seen = Springs.smooth(0.68f, 0.96f, wide)
        val cy = r.centerY()
        icon.set(r.left + 10f * u, cy - 9f * u, r.left + 28f * u, cy + 9f * u)
        value.set(if (none) r.centerX() else x + gap / 2f, cy - 9f * u, r.right - 12f * u, cy + 9f * u)
    }
}
