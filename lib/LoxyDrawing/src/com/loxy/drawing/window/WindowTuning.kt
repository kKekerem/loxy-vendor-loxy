/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.window

import com.loxy.common.LoxyKeys
import com.loxy.drawing.Springs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** One spring: how stiff it is and how much it swings (1 = not at all). */
class Curve(k: Float, z: Float) {
    @JvmField val stiffness = k.coerceIn(40f, 4000f)
    @JvmField val damping = z.coerceIn(0.35f, 1f)

    /** On its way from 0 to 1. */
    fun at(t: Float) = Springs.at(t, stiffness, damping)

    /** On its way from [a] to [b], let go with the speed [v] (units a second). */
    fun from(t: Float, a: Float, b: Float, v: Float): Float {
        if (t <= 0f) return a
        val w = sqrt(stiffness)
        val d = a - b
        if (damping >= 0.999f) return b + exp(-w * t) * (d + (v + w * d) * t)
        val wd = w * sqrt(1f - damping * damping)
        val zw = damping * w
        return b + exp(-zw * t) * (d * cos(wd * t) + (v + zw * d) / wd * sin(wd * t))
    }

    fun times(k: Float, z: Float = damping) = Curve(stiffness * k, z)

    /** The last moment it is further than [off] from its end. */
    fun rest(off: Float): Float {
        var last = 0f
        for (i in 1..REACH) if (kotlin.math.abs(1f - at(i * STEP)) > off) last = i * STEP
        return last + STEP
    }

    private companion object {
        const val STEP = 0.004f
        const val REACH = 750
    }
}

/**
 * The values of the page "Hareket ayarı": how fast and how lively windows move, how far the home screen and the wallpaper
 * go back behind them. A missing or broken value is the default.
 */
class WindowTuning(values: (String) -> String?) {
    @JvmField val move: Curve
    @JvmField val size: Curve

    /** Size of the home screen behind an open app. */
    @JvmField val home = values.float(LoxyKeys.MOTION_HOME_SCALE, HOME, 0.8f, 1f)

    /** How far the wallpaper zooms behind an open app. */
    @JvmField val wall = values.float(LoxyKeys.MOTION_WALL_SCALE, WALL, 1f, 1.4f)

    /** How much of the icon's roundness the window starts with; 0 = the screen's corners all the way. */
    @JvmField val corner = values.float(LoxyKeys.MOTION_CORNER, 100f, 0f, 100f) / 100f

    init {
        val speed = values.float(LoxyKeys.MOTION_SPEED, SPEED, 30f, 300f) / SPEED
        val calm = (values.float(LoxyKeys.MOTION_BOUNCE, BOUNCE, 0f, 100f) - BOUNCE) / 250f
        val k = speed * speed
        move = Curve(values.float(LoxyKeys.MOTION_MOVE_STIFFNESS, MOVE_K, 100f, 1500f) * k,
            values.float(LoxyKeys.MOTION_MOVE_DAMPING, MOVE_Z, 0.5f, 1f) - calm)
        size = Curve(values.float(LoxyKeys.MOTION_SCALE_STIFFNESS, SIZE_K, 100f, 1500f) * k,
            values.float(LoxyKeys.MOTION_SCALE_DAMPING, SIZE_Z, 0.5f, 1f) - calm)
    }

    private fun ((String) -> String?).float(key: String, def: Float, min: Float, max: Float): Float {
        val v = invoke(key)?.trim()?.replace(',', '.')?.toFloatOrNull() ?: return def
        return if (v.isNaN() || v.isInfinite()) def else v.coerceIn(min, max)
    }

    companion object {
        const val MOVE_K = 300f
        const val MOVE_Z = 1f
        const val SIZE_K = 340f
        const val SIZE_Z = 0.95f
        const val HOME = 0.92f
        const val WALL = 1.12f
        const val SPEED = 115f
        const val BOUNCE = 50f
    }
}
