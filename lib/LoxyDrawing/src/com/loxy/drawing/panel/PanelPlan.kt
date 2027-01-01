/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.panel

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * How the panel's parts come while it is pulled down (item 317.5). Everything is a function of the panel's progress: it
 * stays under the finger, turns back wherever the finger turns back, and past 1 it stretches a little. SystemUI places the
 * real parts with it, the choice in Settings the drawn ones.
 *
 * No part ever rises above the top it hangs from: a list that clips its content cuts nothing.
 */
object PanelPlan {
    const val KEY = "loxy_shade_anim"
    /** The rows lie folded at the top and open out under the finger. */
    const val CURTAIN = "perde"
    /** One after the other the parts jump up to their size. */
    const val BOUNCY = "yay"
    /** All of it grows out of the corner that was pulled. */
    const val CORNER = "cam"
    const val QUICK = "hizli"

    /** Shift of a part in pixels, its scale about its own middle, its strength. */
    class Pose {
        @JvmField var x = 0f
        @JvmField var y = 0f
        @JvmField var scale = 1f
        @JvmField var alpha = 1f

        fun rest() {
            x = 0f
            y = 0f
            scale = 1f
            alpha = 1f
        }
    }

    fun known(style: String?) = if (style == BOUNCY || style == CORNER || style == QUICK) style else CURTAIN

    /** The panel's lower edge runs with the finger; the other ways bring the ground as a whole. */
    fun follows(style: String) = known(style) == CURTAIN

    /** The spring a panel settles with when the finger lets go. */
    fun stiffness(style: String) = when (known(style)) {
        BOUNCY -> 260f
        CORNER -> 340f
        QUICK -> 1400f
        else -> 380f
    }

    fun damping(style: String) = when (known(style)) {
        BOUNCY -> 1f
        CORNER -> 0.8f
        QUICK -> 1f
        else -> 0.84f
    }

    /** Strength of the panel's own ground. */
    fun ground(style: String, p: Float) = if (follows(style)) 1f else clamp(p / 0.45f)

    /**
     * Places the part ([left], [top], [width], [height]) of a panel [panelWidth] x [panelHeight] at progress [p].
     * [hang] is the top of the list the part lies in; [side] the corner that was pulled: 1 right, -1 left, 0 the middle.
     */
    fun pose(
        out: Pose, style: String, p: Float, left: Float, top: Float, width: Float, height: Float,
        panelWidth: Float, panelHeight: Float, hang: Float, side: Int,
    ) {
        if (p == 1f || panelWidth <= 0f || panelHeight <= 0f) return out.rest()
        val cx = left + width / 2f
        val cy = top + height / 2f
        val down = clamp(cy / panelHeight)
        when (known(style)) {
            BOUNCY -> {
                val across = clamp(if (side < 0) cx / panelWidth else 1f - cx / panelWidth)
                val late = 0.42f * (0.78f * down + 0.22f * across)
                val t = clamp((p - late) / (1f - 0.42f))
                val s = bounce(t)
                out.scale = 0.6f + 0.4f * s
                out.x = 0f
                out.y = -max(0f, top - hang) * 0.24f * (1f - s)
                out.alpha = clamp(t * 4f)
            }
            CORNER -> {
                val from = panelWidth * (side + 1) / 2f
                val far = min(1f, hypot((cx - from) / panelWidth, cy / panelHeight) / 1.25f)
                val late = 0.26f * far
                val t = (p - late) / (1f - late)
                val s = if (t > 1f) 1f + (t - 1f) * 0.45f else 1f - 0.7f * (1f - max(0f, t)) * (1f - max(0f, t))
                out.scale = s
                out.x = (from - cx) * (1f - s)
                out.y = (hang - cy) * (1f - s)
                out.alpha = clamp(t * 2.6f)
            }
            QUICK -> {
                val s = 0.95f + 0.05f * clamp(p)
                out.scale = s
                out.x = (panelWidth / 2f - cx) * (1f - s)
                out.y = (hang - cy) * (1f - s)
                out.alpha = clamp(p * 1.5f)
            }
            else -> {
                // the parts shrink a little less than their distances: folded rows touch and never cover each other
                out.scale = 1f - 0.24f * clamp(1f - p)
                out.x = 0f
                out.y = -max(0f, cy - hang) * 0.3f * (1f - p)
                out.alpha = clamp((p - 0.6f * down) / 0.2f)
            }
        }
    }

    /** A spring over 0..1 that passes its end by a tenth and is at rest there at 1. */
    private fun bounce(t: Float): Float =
        if (t >= 1f) 1f else 1f - exp(-6.2f * t) * (cos(8.2f * t) + 0.756f * sin(8.2f * t))

    private fun clamp(v: Float) = max(0f, min(1f, v))
}
