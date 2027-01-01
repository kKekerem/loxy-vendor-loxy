/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.window

import android.graphics.RectF
import com.loxy.drawing.Springs.clamp
import com.loxy.drawing.Springs.lerp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Item 317.3: the app under a finger that comes in from the side of the screen, four ways. Everything is a function of how
 * far the gesture is, so letting go without going back runs the same way back; going back hands the last [WindowFrame] to
 * the [WindowPlan] of the way home ([WindowPlan.carry]).
 */
class BackPlan(style: String?, private val tuning: WindowTuning) {
    @JvmField val style = if (style == CARD || style == CENTRE || style == FINGER) style else PAGE

    /**
     * @param q how far the gesture is, 0..1, slower towards its end
     * @param reach how much of the screen's width the finger has crossed, 0..1
     * @param side the way the finger goes: 1 = to the right, -1 = to the left, 0 = the back key, no finger
     * @param dx the finger's way since it touched the screen; [dy] the same up and down
     * @param unit pixels in a dp
     */
    fun at(q: Float, reach: Float, side: Int, dx: Float, dy: Float, screen: RectF, screenRadius: Float, unit: Float, out: WindowFrame) {
        out.reset()
        val a = clamp(q)
        val w = screen.width()
        val h = screen.height()
        val margin = MARGIN * unit
        out.front = 1f - 0.5f * a
        out.dim = lerp(0.30f, 0.14f, a)
        out.home = lerp(tuning.home, 1f, 0.45f * a)
        out.radius = screenRadius
        when {
            style == PAGE && side != 0 -> {
                // a page under the finger: the home screen comes along behind it, slower
                val r = clamp(reach)
                place(out.window, screen.centerX() + side * r * w, screen.centerY(), w, h)
                out.home = 1f
                out.homeX = -side * BEHIND * w * (1f - r)
                out.dim = 0.30f * (1f - r)
            }
            style == CENTRE || side == 0 -> {
                val s = lerp(1f, 0.80f, a)
                place(out.window, screen.centerX() + 0.06f * w * a * give(dx / w), screen.centerY() + 0.05f * h * a * give(2f * dy / h), w * s, h * s)
            }
            style == FINGER -> {
                // a small card that goes wherever the finger goes; it stays on the screen
                val s = lerp(1f, 0.54f, a)
                val halfW = w * s / 2f + margin * a
                val halfH = h * s / 2f + margin * a
                val cx = screen.centerX() + 0.55f * dx * a
                val cy = screen.centerY() + 0.75f * dy * a
                place(out.window, cx.coerceIn(screen.left + halfW, max(screen.left + halfW, screen.right - halfW)),
                    cy.coerceIn(screen.top + halfH, max(screen.top + halfH, screen.bottom - halfH)), w * s, h * s)
            }
            else -> {
                // the window gives way to the finger: to the other side, and a little up and down with it
                val s = lerp(1f, 0.80f, a)
                val aside = w * (1f - s) / 2f - margin * a
                val room = max(0f, h * (1f - s) / 2f - margin * a)
                place(out.window, screen.centerX() + side * aside, screen.centerY() + room * give(2f * dy / h), w * s, h * s)
            }
        }
    }

    /** Follows at first and less and less: -1..1. */
    private fun give(v: Float): Float {
        val r = 1f - min(1f, abs(v))
        return if (v < 0f) r * r - 1f else 1f - r * r
    }

    private fun place(r: RectF, cx: Float, cy: Float, w: Float, h: Float) = r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

    companion object {
        /** Unset = [PAGE] (the user's choice, item 346.5). */
        const val KEY = "loxy_back_anim"
        const val CARD = "kart"
        const val PAGE = "sayfa"
        const val CENTRE = "orta"
        const val FINGER = "parmak"

        private const val MARGIN = 8f
        private const val BEHIND = 0.28f
    }
}
