/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassShader
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxySquircle

/**
 * Item 404.5, "Berrak": the clear icons as the launcher makes them (LoxyIconStyle). Each one is a piece of the system's
 * glass, dyed a little, and the app's sign on it is as light or dark as the names under the icons. What the icons stand on
 * has to be drawn with [PickKit.behind] first.
 */
internal object ClearIcons {
    private const val PLACE = "simge"

    /** The row of Settings that says how see-through they are. */
    const val THROUGH = LoxyCam.KEY + "parca." + PLACE + ".saydamlik"

    /** Whether the clear icons are the dark ones; null when [mode] (as set, if nothing is said) has no clear icons. */
    fun dark(k: PickKit, mode: String = k.choice(LoxyKeys.ICON_MODE, LoxyGlassShader.MODE_DEFAULT)): Boolean? {
        val shown = LoxyGlassShader.settled(mode, light(k), k.dark)
        return if (LoxyGlassShader.isClear(shown)) shown == LoxyGlassShader.MODE_CLEAR_DARK else null
    }

    /** The same for the page of the glass itself, where the icons are clear whatever their look is. */
    fun darkAlways(k: PickKit): Boolean = dark(k) ?: LoxyGlassShader.dark(light(k), k.dark)

    private fun light(k: PickKit) = k.choice(LoxyKeys.ICON_LIGHT, LoxyGlassShader.LIGHT_AUTO)

    fun ink(dark: Boolean, k: PickKit): Int = if (dark || k.wallDark) Color.WHITE else LoxyColors.INK

    /** The glass of one icon on [r]. */
    fun plate(c: Canvas, r: RectF, dark: Boolean, k: PickKit, alpha: Float = 1f) {
        val half = r.width() / 2f
        val tone = if (dark) LoxyColors.CELL_DARK else if (k.wallDark) Color.BLACK else Color.WHITE
        val dye = LoxyDesign.withAlpha(tone, LoxyGlassShader.clearTone(k.cam, dark))
        if (k.kind(PLACE) != 0) return k.placed(c, r, half, PLACE, alpha, tint = dye, n = LoxySquircle.N_ICON)
        k.body(c, r, half, LoxyDesign.withAlpha(dye, Color.alpha(dye) / 255f * alpha), LoxySquircle.N_ICON)
    }

    /** App [i] on [r]: its glass and its sign. */
    fun icon(c: Canvas, r: RectF, i: Int, dark: Boolean, k: PickKit, alpha: Float = 1f) {
        plate(c, r, dark, k, alpha)
        k.icon(c, r, i, LoxyKeys.ICON_MODE, GLYPH + String.format("#%08X", ink(dark, k)), alpha)
    }

    /** What [PickKit.iconPainter] is asked for when only the app's sign in one colour is wanted. */
    const val GLYPH = "glyph:"
}
