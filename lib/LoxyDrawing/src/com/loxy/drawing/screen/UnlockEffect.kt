/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.screen

import android.graphics.RenderEffect
import android.graphics.RuntimeShader

/**
 * Item 317.12: how the lock screen gives way. What it bends is what the lock screen's window really holds: the clock,
 * the notifications, the buttons. The wallpaper is a window of its own and stays; the home screen shows behind.
 * Nothing is blurred. At 0 every kind is the untouched lock screen, at 1 nothing is left of it.
 */
class UnlockEffect private constructor(val kind: String, private val shader: RuntimeShader) {
    /** [x], [y]: where it starts from, in px of the [w] x [h] layer; [unit]: px of a dp. */
    fun at(p: Float, w: Float, h: Float, unit: Float, x: Float = w / 2f, y: Float = h * from(kind)): RenderEffect {
        shader.setFloatUniform("uRes", w, h)
        shader.setFloatUniform("uFrom", x, y)
        shader.setFloatUniform("uDp", unit)
        shader.setFloatUniform("uP", p.coerceIn(0f, 1f))
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }

    companion object {
        const val AKIS = "akis"
        const val NONE = "none"

        /** "akis" as numbers, for views that move themselves: how much smaller, how far up, around which height. */
        const val AKIS_SHRINK = 0.14f
        const val AKIS_RISE = 0.10f
        const val AKIS_PIVOT = 0.32f

        fun has(kind: String) = kind in KINDS

        /** Null when there is no such kind, or this phone cannot draw it. */
        fun of(kind: String): UnlockEffect? {
            val body = KINDS[kind] ?: return null
            return runCatching { UnlockEffect(kind, RuntimeShader(HEAD + body)) }.getOrNull()
        }

        /** The height it starts from: where the finger is for the water, the middle for the rest. */
        private fun from(kind: String) = if (kind == "ripple" || kind == "mosaic") 0.84f else 0.46f

        private const val HEAD =
            """
            uniform shader uContent;
            uniform float2 uRes;
            uniform float2 uFrom;
            uniform float uP;
            uniform float uDp;

            float hash(float2 p) {
                p = fract(p * float2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }
            float noise(float2 q) {
                float2 i = floor(q);
                float2 f = fract(q);
                f = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
                           mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
            }
            // the content with light (white) or shade (black) of its own over whatever is behind it
            half4 lit(half4 c, float light, float shade) {
                light = clamp(light, 0.0, 1.0);
                shade = clamp(shade, 0.0, 1.0);
                c = half4(c.rgb * half(1.0 - shade), c.a + half(shade) * (1.0 - c.a));
                return half4(c.rgb * half(1.0 - light) + half3(light), c.a + half(light) * (1.0 - c.a));
            }
            """

        private val KINDS = mapOf(
            // One Take: a single layer that recedes towards the clock and rises
            AKIS to
                """
                half4 main(float2 p) {
                    float2 o = float2(uRes.x * 0.5, uRes.y * 0.32);
                    float2 q = o + (p - o + float2(0.0, uRes.y * 0.10 * uP)) / (1.0 - 0.14 * uP);
                    return uContent.eval(q) * half(1.0 - smoothstep(0.30, 0.95, uP));
                }
                """,
            "fade" to
                """
                half4 main(float2 p) {
                    float2 q = uRes * 0.5 + (p - uRes * 0.5) * (1.0 + 0.10 * uP);
                    return uContent.eval(q) * half(1.0 - smoothstep(0.0, 0.8, uP));
                }
                """,
            // everything is drawn into one point, turning faster the nearer it gets
            "swirl" to
                """
                half4 main(float2 p) {
                    float2 d = p - uFrom;
                    float r = length(d) / uRes.y;
                    float a = uP * uP * 6.5 * exp(-r * 3.2);
                    float s = sin(a);
                    float c = cos(a);
                    d = float2(c * d.x - s * d.y, s * d.x + c * d.y) / pow(max(1.0 - uP, 0.02), 1.15);
                    return uContent.eval(uFrom + d) * half(1.0 - smoothstep(0.72, 1.0, uP));
                }
                """,
            // two cloths are gathered to the sides; the hem trails behind
            "curtain" to
                """
                half4 main(float2 p) {
                    float mid = uRes.x * 0.5;
                    float side = p.x < mid ? -1.0 : 1.0;
                    float lag = 0.22 * p.y / uRes.y;
                    float open = clamp(uP * 1.25 - lag * (1.0 - uP), 0.0, 1.0);
                    float from_wall = side < 0.0 ? p.x : uRes.x - p.x;
                    float wide = mid * (1.0 - open);
                    if (from_wall > wide) return half4(0.0);
                    float x = from_wall / max(1.0 - open, 0.02);
                    float fold = sin(x / (17.0 * uDp));
                    x += fold * 7.0 * uDp * open;
                    half4 c = uContent.eval(float2(side < 0.0 ? x : uRes.x - x, p.y));
                    // where the two part the cloth thins out: nothing is cut with a knife
                    float gone = (1.0 - smoothstep(0.80, 1.0, uP)) * mix(1.0, smoothstep(0.0, 46.0 * uDp, wide - from_wall), smoothstep(0.0, 0.12, uP));
                    return lit(c, 0.0, 0.42 * open * (0.5 - 0.5 * fold) * c.a) * half(gone);
                }
                """,
            // water: two rings run out from the finger, the lock screen is gone behind them
            "ripple" to
                """
                half4 main(float2 p) {
                    float2 d = p - uFrom;
                    float r = length(d);
                    float2 way = d / max(r, 0.001);
                    float R = uP * length(uRes) * 1.02;
                    float calm = smoothstep(0.0, 0.10, uP) * (1.0 - smoothstep(0.55, 1.0, uP));
                    float x = (r - R) / (30.0 * uDp);
                    float y = (r - R * 0.78) / (22.0 * uDp);
                    float first = exp(-x * x);
                    float second = 0.45 * exp(-y * y);
                    float slope = -2.0 * (x * first + y * second);
                    half4 c = uContent.eval(p + way * slope * 30.0 * uDp * calm);
                    c *= half(smoothstep(R - 40.0 * uDp, R + 10.0 * uDp, r) * (uP < 0.001 ? 0.0 : 1.0) + (uP < 0.001 ? 1.0 : 0.0));
                    // light falls from above left: one side of the wave shines, the other is in its own shade
                    float face = slope * abs(slope) * dot(way, float2(-0.45, -0.89));
                    return lit(c, max(face, 0.0) * 0.22 * calm, max(-face, 0.0) * 0.14 * calm);
                }
                """,
            // round tiles let go one after the other, the nearest to the finger first
            "mosaic" to
                """
                half4 main(float2 p) {
                    float2 s = float2(34.0, 34.0 * 1.7320508) * uDp;
                    float2 a = (floor(p / s) + 0.5) * s;
                    float2 b = (floor(p / s + 0.5)) * s;
                    float2 m = length(p - a) < length(p - b) ? a : b;
                    float far = length(m - uFrom) / length(uRes);
                    float x = clamp(uP * 2.0 - far * 0.85 - hash(m / uDp) * 0.15, 0.0, 1.0);
                    x = x * x * (3.0 - 2.0 * x);
                    float size = 21.5 * uDp * (1.0 - x);
                    float inside = x < 0.001 ? 1.0 : 1.0 - smoothstep(size - 0.8 * uDp, size + 0.8 * uDp, length(p - m));
                    return uContent.eval(m + (p - m) / max(1.0 - 0.6 * x, 0.1)) * half(inside * (1.0 - smoothstep(0.9, 1.0, x)));
                }
                """,
            // a cloth that is pulled up by its middle
            "wave" to
                """
                half4 main(float2 p) {
                    float u = p.x / uRes.x - 0.5;
                    float e = clamp(uP * (1.0 + 0.9 * u * u) - 0.9 * u * u * 0.9 * (1.0 - uP) * uP, 0.0, 1.0);
                    float swing = sin(3.14159 * uP);
                    float bend = sin(p.y / (74.0 * uDp) + uP * 9.0 + u * 2.0);
                    float2 q = p + float2(bend * 9.0 * uDp * swing, uRes.y * 1.05 * e * e);
                    half4 c = uContent.eval(q);
                    float fall = cos(p.y / (74.0 * uDp) + uP * 9.0 + u * 2.0);
                    return lit(c, 0.0, 0.22 * swing * (0.5 + 0.5 * fall) * c.a) * half(1.0 - smoothstep(0.75, 1.0, uP));
                }
                """,
            // an opening grows; what was there is pushed aside, never cut
            "iris" to
                """
                half4 main(float2 p) {
                    float2 d = p - uFrom;
                    float r = length(d);
                    float R = uP * uP * length(uRes) * 0.62;
                    if (r < R - 1.5 * uDp) return half4(0.0);
                    float was = max(r - R * exp(-(r - R) / (110.0 * uDp)), 0.0);
                    half4 c = uContent.eval(uFrom + d / max(r, 0.001) * was);
                    c *= half(smoothstep(R - uDp, R + uDp, r) * (1.0 - smoothstep(0.70, 1.0, uP)));
                    float edge = 1.0 - smoothstep(0.35 * uDp, 1.1 * uDp, abs(r - R));
                    return lit(c, edge * 0.75 * smoothstep(0.0, 0.08, uP) * (1.0 - smoothstep(0.55, 0.95, uP)), 0.0);
                }
                """,
            // it turns to dust that the air carries up
            "dissolve" to
                """
                half4 main(float2 p) {
                    float x = clamp(uP * 1.9 - 0.45 * (1.0 - p.y / uRes.y) - 0.45 * noise(p / (64.0 * uDp)), 0.0, 1.0);
                    if (x <= 0.0) return uContent.eval(p);
                    float2 air = float2(noise(p / (46.0 * uDp) + 7.0) - 0.5, 0.55 + 0.45 * noise(p / (30.0 * uDp)));
                    float2 q = p + air * float2(120.0, 130.0) * uDp * x * x;
                    float cell = 3.4 * uDp;
                    float2 m = (floor(q / cell) + 0.5) * cell;
                    float late = 0.5 + 0.5 * hash(m / uDp);
                    float size = cell * 0.76 * (1.0 - smoothstep(0.0, late, x));
                    float grain = 1.0 - smoothstep(size - 0.5 * uDp, size + 0.5 * uDp, length(q - m));
                    return uContent.eval(mix(q, m, x)) * half(grain * (1.0 - smoothstep(0.85, 1.0, x)));
                }
                """,
            // through it: the middle comes nearer first and opens
            "zoom_blur" to
                """
                half4 main(float2 p) {
                    float2 d = p - uFrom;
                    float r = length(d) / uRes.y;
                    float near = 1.0 + uP * (0.35 + 0.75 * exp(-r * 4.0));
                    float x = clamp(uP * 1.7 - r * 0.9, 0.0, 1.0);
                    return uContent.eval(uFrom + d / near) * half(1.0 - x * x * (3.0 - 2.0 * x));
                }
                """,
        )
    }
}
