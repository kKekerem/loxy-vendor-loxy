/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.ai

/**
 * Item 351.1: the colours of Loxy AI, taken from the light the Loxy crystal splits: violet, blue and aqua on its cold side,
 * rose and amber on its warm one. Everything of Loxy AI (its mark,
 * the light round the screen, the field it writes in) uses these five and nothing else.
 */
object AiTone {
    const val VIOLET = 0xFF9B7BFF.toInt()
    const val BLUE = 0xFF4C8DFF.toInt()
    const val AQUA = 0xFF4FD8E0.toInt()
    const val AMBER = 0xFFFFB35C.toInt()
    const val ROSE = 0xFFFF6FA8.toInt()

    /**
     * Once round, closed. The cold half and the warm half meet only in violet: amber beside aqua would be mud. It runs out
     * and back, so nowhere is there a jump.
     */
    val ROUND = intArrayOf(VIOLET, BLUE, AQUA, BLUE, VIOLET, ROSE, AMBER, ROSE, VIOLET)
    val STOPS = floatArrayOf(0f, 0.13f, 0.25f, 0.37f, 0.5f, 0.63f, 0.75f, 0.87f, 1f)

    /** The same round as a function for a shader: tone(v), v wraps at 1. */
    const val PROGRAM = """
        float3 tone(float v) {
          float n = 1.0 - abs(fract(v) * 4.0 - 2.0);
          float3 a = float3(0.608, 0.482, 1.000);
          float3 mid = n > 0.0 ? float3(0.298, 0.553, 1.000) : float3(1.000, 0.435, 0.659);
          float3 end = n > 0.0 ? float3(0.310, 0.847, 0.878) : float3(1.000, 0.702, 0.361);
          float m = abs(n);
          return mix(mix(a, mid, smoothstep(0.0, 0.52, m)), end, smoothstep(0.46, 1.0, m));
        }
    """
}
