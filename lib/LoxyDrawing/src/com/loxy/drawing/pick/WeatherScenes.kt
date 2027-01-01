/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.drawing.weather.WeatherPainter

/** loxy_wall_effect: the user's own wallpaper with the weather over it, by the painter the wallpaper itself uses. */
class WeatherScene : PhoneScene() {
    override val cycle = 24f
    private val weather = WeatherPainter()
    private val at = RectF()

    override fun pose(value: String) = 8f

    override fun rest(value: String, t: Float): String? = if (value == WeatherPainter.NONE) "none" else null

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, s)
        k.wallpaper?.let {
            weather.setPicture(it)
            weather.fill(s, it, at)
            // on a small card everything that falls is larger, or it could not be told apart
            val near = (NEAR * k.density / s.width()).coerceIn(1f, 2.4f)
            weather.draw(c, s, at, if (p < 0.5f) from else to, t, k.unit * near)
        }
        if (s.width() >= BIG * k.density) Home.grid(c, s, k)
    }

    private companion object {
        /** A phone narrower than this, in dp, shows larger drops. */
        const val NEAR = 200f

        /** Narrower than this it is a card: the weather alone. */
        const val BIG = 110f
    }
}
