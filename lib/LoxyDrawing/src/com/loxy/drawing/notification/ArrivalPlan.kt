/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.notification

import com.loxy.drawing.Springs.at
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.Springs.push
import com.loxy.drawing.Springs.smooth
import kotlin.math.max
import kotlin.math.min

/**
 * How a notification comes over what is on the screen, and how it goes again (item 317.6). A card has a body and
 * contents: the body takes any size on its way, the contents only grow with its width and fade in once there is room for
 * them, so no word is ever squeezed. Everything is a spring in time. SystemUI places the real row with it, the choice in
 * Settings the drawn one.
 */
object ArrivalPlan {
    const val KEY = "loxy_notif_anim"
    /** A black drop lets go of the camera, falls and opens into the card. */
    const val CAMERA = "notch_detach"
    /** The dynamic island shows it (LoxyServices); here only for the drawing of it. */
    const val ISLAND = "island"
    const val FALL = "spring_drop"
    const val SIDE = "slide_side"
    const val GROW = "pop"
    /** A drop of clear glass falls in and spreads. */
    const val DROP = "droplet"
    const val RISE = "fade_rise"
    const val FLAP = "flip"
    /** Android's own way. */
    const val STOCK = "aosp"

    /** Where the card rests, in the pixels of the surface that shows it, and where the camera is ([camR] 0 = none). */
    class Place {
        @JvmField var left = 0f
        @JvmField var top = 0f
        @JvmField var width = 0f
        @JvmField var height = 0f
        @JvmField var radius = 0f
        @JvmField var camX = 0f
        @JvmField var camY = 0f
        @JvmField var camR = 0f
        /** Right edge of the screen. */
        @JvmField var edge = 0f
        /** One dp. */
        @JvmField var unit = 1f

        val cx get() = left + width / 2f
        val cy get() = top + height / 2f
    }

    class Pose {
        /** Middle and size of the body. */
        @JvmField var cx = 0f
        @JvmField var cy = 0f
        @JvmField var width = 0f
        @JvmField var height = 0f
        @JvmField var radius = 0f
        /** Strength of all of it. */
        @JvmField var alpha = 1f
        /** How much of the body is still the camera's black. */
        @JvmField var black = 0f
        /** Strength of what the card says, and how far it still lies to the right. */
        @JvmField var content = 1f
        @JvmField var slide = 0f
        /** Degrees the card hangs back around its upper edge. */
        @JvmField var tilt = 0f
        /** Reach of the black skin between the camera and the body, and depth of its foot at the screen's edge. */
        @JvmField var neck = 0f
        @JvmField var foot = 0f

        fun rest(p: Place) {
            cx = p.cx
            cy = p.cy
            width = p.width
            height = p.height
            alpha = 1f
            black = 0f
            content = 1f
            slide = 0f
            tilt = 0f
            neck = 0f
            foot = 0f
        }

        internal fun scaled(p: Place, s: Float) {
            width = p.width * s
            height = p.height * s
        }

        internal fun done(p: Place) {
            width = max(1f, width)
            height = max(1f, height)
            radius = min(p.radius, min(width, height) / 2f)
        }
    }

    /** Styles whose motion is played with the real row; the others belong to the island and to Android. */
    fun moves(style: String?) = when (style) {
        CAMERA, FALL, SIDE, GROW, DROP, RISE, FLAP -> true
        else -> false
    }

    /** Seconds until everything rests (or is gone). */
    fun seconds(style: String, leaving: Boolean): Float = when {
        leaving -> LEAVING
        style == CAMERA || style == FALL || style == DROP -> 1.1f
        style == FLAP -> 1.2f
        style == RISE -> 0.75f
        else -> 0.95f
    }

    const val LEAVING = 0.4f

    fun arrive(o: Pose, style: String, t: Float, p: Place) {
        val d = p.unit
        o.rest(p)
        when (style) {
            CAMERA, ISLAND -> {
                val island = style == ISLAND
                val from = if (p.camR > 0f) p.camY else -9f * d
                val bud = max(p.camR, 9f * d)
                val swell = at(t, 420f, 0.82f)
                val fall = if (island) at(t - 0.12f, 300f, 0.78f) else at(t - 0.13f, 290f, 0.8f)
                val open = if (island) at(t - 0.12f, 300f, 0.76f) else at(t - 0.31f, 310f, 0.76f)
                // while it falls the drop is longer than wide
                val haste = if (island) 0f else 4f * fall * (1f - fall)
                o.width = lerp(2f * lerp(bud, (if (island) 74f else 36f) * d, swell) - 8f * d * haste, p.width, tame(open))
                o.height = lerp(2f * lerp(bud, (if (island) 17f else 18f) * d, swell) + 12f * d * haste, p.height, open)
                o.cy = lerp(from + (if (island) 3f else 8f) * d * swell, p.cy, fall)
                o.cx = lerp(p.camX, p.cx, fall)
                skin(o, p, from + bud, if (island) 0f else swell)
                o.black = 1f - smooth(0.12f, 0.72f, open)
                o.content = smooth(0.66f, 0.98f, open)
            }
            FALL -> {
                o.scaled(p, 0.92f + 0.08f * at(t - 0.13f, 300f, 0.55f))
                o.cy = lerp(-p.height / 2f - 12f * d, p.cy, at(t, 250f, 0.62f))
            }
            SIDE -> {
                val q = at(t, 300f, 0.82f)
                o.scaled(p, 0.94f + 0.06f * at(t - 0.06f, 260f, 0.9f))
                o.cx = p.cx + (p.edge - p.left + 12f * d) * (1f - q)
                // what it says comes a little behind the card
                o.slide = 44f * d * (1f - at(t - 0.07f, 210f, 0.88f))
                o.content = smooth(0.3f, 0.85f, q)
            }
            GROW -> {
                val a = at(t, 460f, 0.6f)
                val b = at(t - 0.05f, 400f, 0.62f)
                o.width = lerp(46f * d, p.width, tame(a))
                o.height = lerp(46f * d, p.height, b)
                o.alpha = smooth(0f, 0.22f, a)
                o.content = smooth(0.6f, 1f, a)
            }
            DROP -> {
                val fall = at(t, 270f, 0.9f)
                val wide = at(t - 0.19f, 330f, 0.7f)
                val high = at(t - 0.24f, 380f, 0.62f)
                val haste = 4f * fall * (1f - fall)
                o.width = lerp(44f * d - 8f * d * haste, p.width, tame(wide))
                // it lands: flatter for a moment, then it takes its height
                o.height = lerp((44f + 14f * haste) * d - 12f * d * push(t - 0.17f, 420f, 0.5f), p.height, high)
                o.cy = lerp(-30f * d, p.cy, fall)
                o.content = smooth(0.66f, 0.98f, wide)
            }
            RISE -> {
                val q = at(t, 230f, 0.86f)
                o.scaled(p, 0.92f + 0.08f * q)
                o.cy = p.cy + 34f * d * (1f - q)
                o.alpha = smooth(0f, 0.75f, q)
            }
            FLAP -> {
                val q = at(t, 220f, 0.6f)
                o.tilt = -86f * (1f - q)
                o.alpha = smooth(0f, 0.28f, q)
            }
        }
        o.done(p)
    }

    /** The way back: the same thing the other way round, quicker and without a swing. */
    fun leave(o: Pose, style: String, t: Float, p: Place) {
        val d = p.unit
        o.rest(p)
        val q = at(t, 420f, 1f)
        when (style) {
            CAMERA, ISLAND -> {
                val island = style == ISLAND
                val from = if (p.camR > 0f) p.camY else -9f * d
                val bud = max(p.camR, 9f * d)
                val shut = at(t, 620f, 1f)
                val rise = at(t - 0.06f, 560f, 1f)
                val gone = at(t - 0.19f, 900f, 1f)
                o.width = lerp(p.width, 2f * lerp((if (island) 74f else 36f) * d, bud, gone), shut)
                o.height = lerp(p.height, 2f * lerp((if (island) 17f else 18f) * d, bud, gone), shut)
                o.cy = lerp(p.cy, from + 8f * d * (1f - gone), rise)
                o.cx = lerp(p.cx, p.camX, rise)
                skin(o, p, from + bud, if (island) 0f else shut * (1f - gone))
                o.black = smooth(0.2f, 0.8f, shut)
                o.content = 1f - smooth(0f, 0.34f, shut)
                // where there is no camera nothing stays behind
                if (p.camR <= 0f || island) o.alpha = 1f - smooth(0.75f, 1f, gone)
            }
            FALL, STOCK -> {
                o.scaled(p, 1f - 0.06f * q)
                o.cy = lerp(p.cy, -p.height / 2f - 12f * d, q)
            }
            SIDE -> {
                o.scaled(p, 1f - 0.05f * q)
                o.cx = p.cx + (p.edge - p.left + 12f * d) * q
            }
            GROW -> {
                val a = at(t, 560f, 1f)
                o.width = lerp(p.width, 46f * d, a)
                o.height = lerp(p.height, 46f * d, a)
                o.alpha = 1f - smooth(0.6f, 0.97f, a)
                o.content = 1f - smooth(0f, 0.4f, a)
            }
            DROP -> {
                val a = at(t, 600f, 1f)
                o.width = lerp(p.width, 44f * d, a)
                o.height = lerp(p.height, 44f * d, a)
                o.cy = lerp(p.cy, -30f * d, at(t - 0.08f, 560f, 1f))
                o.content = 1f - smooth(0f, 0.36f, a)
            }
            RISE -> {
                o.scaled(p, 1f - 0.05f * q)
                o.cy = p.cy + 16f * d * q
                o.alpha = 1f - smooth(0f, 0.8f, q)
            }
            FLAP -> {
                o.tilt = -86f * q
                o.alpha = 1f - smooth(0.55f, 0.95f, q)
            }
        }
        o.done(p)
    }

    /** The black skin between the camera and the drop: it thins with the distance and lets go. */
    private fun skin(o: Pose, p: Place, under: Float, strength: Float) {
        if (strength <= 0f || o.width <= 0f) return
        val far = o.cy - o.height / 2f - under
        val d = p.unit
        o.neck = 26f * d * strength * (1f - smooth(2f * d, 30f * d, far))
        o.foot = 8f * d * strength * (1f - smooth(-6f * d, 24f * d, far))
    }

    /** A card is nearly as wide as the screen: it may only swing a little past its width. */
    private fun tame(v: Float) = if (v > 1f) 1f + (v - 1f) * 0.3f else v
}
