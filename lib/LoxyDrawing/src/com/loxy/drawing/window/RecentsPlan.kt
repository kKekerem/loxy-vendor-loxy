/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.window

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Item 317.4: where the cards of recents lie while they scroll. The cards of a style are one line of places along which
 * every card moves; the launcher scrolls the strip, the choice page draws the same places.
 */
class RecentsPlan {
    /** The card's middle, from the middle of the screen. */
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var scale = 1f

    /** Larger = nearer to the eye; 0 = the cards do not lie on each other. */
    @JvmField var z = 0f

    /** The card [d] pages from the middle one (older ones are to the left, below 0); cards are [w] x [h] with [gap] between them. */
    fun place(style: String?, d: Float, w: Float, h: Float, gap: Float) {
        val page = w + gap
        x = d * page
        y = 0f
        scale = 1f
        z = 0f
        when (style) {
            CURVED -> {
                // a wheel of cards seen from the front
                val turn = (0.5f * d).coerceIn(-1.35f, 1.35f)
                x = 0.93f * page * sin(turn) / SIN
                scale = 1f - min(0.5f, 0.13f * (1f - cos(turn)) / COS)
                y = 0.10f * h * (1f - scale)
            }
            STACK -> {
                // each older card shows less of itself beside the newer one that lies on it
                if (d < 0f) {
                    x = -1.24f * w * (1f - exp(0.69f * d))
                    scale = 1f - 0.16f * (1f - exp(0.45f * d))
                } else {
                    x = 0.856f * w * d + 0.30f * w * d * d
                }
                z = 0.5f + 0.01f * d.coerceIn(-20f, 20f)
            }
            DECK -> {
                x = 0f
                if (d < 0f) {
                    y = -0.34f * h * (1f - exp(0.42f * d))
                    scale = 1f - 0.34f * (1f - exp(0.30f * d))
                    z = 0.5f + 0.01f * d.coerceIn(-20f, 0f)
                } else {
                    y = 1.02f * h * d
                    z = 0.5f + 0.01f * min(d, 20f)
                }
            }
            SMALL -> {
                scale = 0.80f - 0.05f * min(1f, abs(d))
                x = d * (0.80f * w + gap)
            }
        }
    }

    companion object {
        const val KEY = "loxy_recents_style"
        const val STRIP = "duz"
        const val CURVED = "egri"
        const val STACK = "yigin"
        const val DECK = "dikey"
        const val SMALL = "kucuk"
        const val GRID = "izgara"

        private val SIN = sin(0.5f)
        private val COS = 1f - cos(0.5f)
    }
}
