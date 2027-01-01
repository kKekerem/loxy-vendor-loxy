/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Springs as functions of time: a drawing made of them is the same at any frame rate and can start anywhere. */
object Springs {
    /** Where a spring that starts at 0 stands on its way to 1 after [t] seconds. */
    fun at(t: Float, k: Float, z: Float): Float {
        if (t <= 0f) return 0f
        val w = sqrt(k)
        if (z >= 1f) return 1f - exp(-w * t) * (1f + w * t)
        val wd = w * sqrt(1f - z * z)
        return 1f - exp(-z * w * t) * (cos(wd * t) + z * w / wd * sin(wd * t))
    }

    /** How a spring at rest swings [t] seconds after a push: out to about 1, back past 0, still. */
    fun push(t: Float, k: Float, z: Float): Float {
        if (t <= 0f) return 0f
        val w = sqrt(k)
        return exp(-z * w * t) * sin(w * sqrt(1f - z * z) * t)
    }

    fun clamp(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v

    /** 0..1 between [a] and [b], flat at both ends. */
    fun smooth(a: Float, b: Float, v: Float): Float {
        val x = clamp((v - a) / (b - a))
        return x * x * (3f - 2f * x)
    }

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
