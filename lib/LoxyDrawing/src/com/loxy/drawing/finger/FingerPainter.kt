/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.finger

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** One accepted finger as movement: something springs out where it is, holds for a moment and is let go. */
class FingerMotion(val kind: String, speed: Float = 1f, bounce: Float = 0f) {
    private val stiffness: Float
    private val damping: Float
    private val hold: Float
    private val travel: Float

    init {
        val s = when (kind) {
            FingerPainter.PRESS -> floatArrayOf(520f, 0.46f, 0.20f, 34f)
            FingerPainter.PRINT -> floatArrayOf(520f, 0.60f, 0.42f, 70f)
            FingerPainter.RING -> floatArrayOf(520f, 0.55f, 0.38f, 190f)
            FingerPainter.GLASS -> floatArrayOf(300f, 0.52f, 0.42f, 34f)
            FingerPainter.REAR -> floatArrayOf(300f, 1f, 0.10f, 20f)
            FingerPainter.DOTS -> floatArrayOf(300f, 1f, 0.10f, 18f)
            else -> floatArrayOf(300f, 1f, 0.10f, 24f)
        }
        stiffness = s[0] * speed * speed
        damping = (s[1] - bounce).coerceIn(0.35f, 1.2f)
        hold = s[2] / speed
        travel = s[3] * speed * speed
    }

    /** How far out it is [t] seconds after the finger was known: 0 = nothing, 1 = there; it may pass 1. */
    fun out(t: Float) = max(0f, Springs.at(t, stiffness, damping) - Springs.at(t - hold, stiffness * 0.6f, 1f))

    /** The way of what leaves the finger, from 0 to 1. */
    fun way(t: Float, after: Float = 0f) = Springs.at(t - after, travel, 1f)

    /** Nothing is left to see. */
    fun over(t: Float) = t > hold && way(t, 0.16f) > 0.985f && out(t) < 0.004f && out(t + 0.05f) < 0.004f
}

/**
 * Item 317.13b: what the glass does over the finger the phone has just known. Light and black hairlines only, in the
 * accent colour with a white core; nothing is blurred. The home screen comes up below it, so all of it is over within
 * the time an app takes to open.
 */
class FingerPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val light = Paint()
    private val piece = Path()
    private val box = RectF()
    private val place = Matrix()
    private val spot = RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, 0xB3FFFFFF.toInt(), 0x47FFFFFF, 0), floatArrayOf(0f, 0.3f, 0.65f, 1f), Shader.TileMode.CLAMP)
    private val shaders = HashMap<String, RuntimeShader?>()

    /**
     * [t] seconds after the finger was known, at [x], [y] of a screen of [w] x [h]; [unit] = a dp, [tint] = the accent.
     * [GLASS] draws only its light here: the lens itself ([lens]) is the system's glass.
     */
    fun draw(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, w: Float, h: Float, unit: Float, tint: Int) {
        if (t <= 0f) return
        when (m.kind) {
            PRESS -> press(c, m, t, x, y, unit, tint)
            PRINT -> print(c, m, t, x, y, unit, tint)
            RING -> ring(c, m, t, x, y, unit, tint)
            REAR, DOTS, PRISM -> shone(c, m, t, x, y, w, h, unit, tint)
            GLASS -> waves(c, m, t, x, y, unit, 43f, 120f, 1)
        }
    }

    /** The glass gives way under the finger and sends the press on. */
    private fun press(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, u: Float, tint: Int) {
        val p = m.out(t)
        val a = min(1f, p)
        glow(c, x, y, 62f * u * (0.5f + 0.5f * p), tint, 0.62f * a)
        glow(c, x, y, 30f * u * (0.4f + 0.6f * p), Color.WHITE, 0.85f * a)
        waves(c, m, t, x, y, u, 26f, 150f, 3)
        circle(c, x, y, 36f * u * p, u * 2.4f, a)
    }

    /** [count] thin rings that leave the finger one after the other. */
    private fun waves(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, u: Float, from: Float, far: Float, count: Int) {
        for (i in 0 until count) {
            val w = m.way(t, 0.05f + i * 0.08f)
            if (w <= 0.001f || w >= 0.995f) continue
            circle(c, x, y, u * (from + far * w), u * (0.8f + 1.8f * (1f - w)), (1f - w).pow(1.5f) * (0.9f - 0.24f * i))
        }
    }

    /** A white ring that can be told apart on any ground. */
    private fun circle(c: Canvas, x: Float, y: Float, r: Float, width: Float, alpha: Float) {
        if (r < 0.5f || alpha <= 0.004f) return
        line.strokeWidth = width
        line.color = LoxyDesign.withAlpha(Color.BLACK, 0.18f * alpha)
        c.drawCircle(x, y, r + width * 0.8f, line)
        line.color = LoxyDesign.withAlpha(Color.WHITE, alpha)
        c.drawCircle(x, y, r, line)
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (r < 0.5f || alpha <= 0.004f) return
        place.setScale(r, r)
        place.postTranslate(x, y)
        spot.setLocalMatrix(place)
        fill.shader = spot
        fill.color = Color.BLACK
        fill.alpha = (255 * alpha).toInt()
        fill.colorFilter = filter(color)
        c.drawCircle(x, y, r, fill)
        fill.colorFilter = null
        fill.shader = null
    }

    private var filterOf = 0
    private var filter: android.graphics.ColorFilter? = null

    private fun filter(color: Int): android.graphics.ColorFilter? {
        if (color == Color.WHITE) return null
        if (filter == null || filterOf != color) {
            filterOf = color
            filter = android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        return filter
    }

    /** The finger's own lines light up from the core outwards (the lines of Android's fingerprint sign). */
    private fun print(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, u: Float, tint: Int) {
        val p = m.out(t)
        if (p < 0.004f) return
        val a = min(1f, p * 1.4f)
        glow(c, x, y, 104f * u * min(1.1f, p), tint, 0.38f * min(1f, p))
        val s = SIGN * u / BOX * (0.82f + 0.18f * p)
        c.save()
        c.translate(x, y)
        c.scale(s, s)
        c.translate(-CORE_X, -CORE_Y)
        for (pass in 0..1) for (i in LINES.indices) {
            val on = Springs.at(t - i * 0.03f, 300f, 1f)
            if (on < 0.004f) continue
            val all = LINES[i]
            all.getSegment(0f, all.length * on, piece.apply { rewind() }, true)
            line.strokeWidth = if (pass == 0) 4.6f else 2.7f
            line.color = if (pass == 0) LoxyDesign.withAlpha(Color.BLACK, 0.16f * a)
            else LoxyDesign.withAlpha(LoxyDesign.tint(tint, Color.WHITE, 0.55f + 0.45f * on), a)
            c.drawPath(piece, line)
        }
        c.restore()
    }

    /** A thread of light closes around the finger; the moment it is whole it springs open. */
    private fun ring(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, u: Float, tint: Int) {
        val round = m.way(t)
        val p = m.out(t)
        val a = min(1f, p)
        val open = Springs.at(t - CLOSED, 420f, 0.5f)
        val r = u * (44f + 8f * open)
        glow(c, x, y, u * 74f * open.coerceIn(0f, 1.2f), tint, 0.55f * a * min(1f, open))
        line.strokeWidth = u * 4.4f
        line.color = LoxyDesign.withAlpha(Color.BLACK, 0.18f * a)
        c.drawCircle(x, y, r, line)
        line.strokeWidth = u * 3.2f
        line.color = LoxyDesign.withAlpha(Color.WHITE, 0.22f * a)
        c.drawCircle(x, y, r, line)
        box.set(x - r, y - r, x + r, y + r)
        line.color = LoxyDesign.withAlpha(LoxyDesign.tint(tint, Color.WHITE, 0.35f + 0.65f * min(1f, open)), a)
        c.drawArc(box, -90f, 360f * min(1f, round * 1.02f), false, line)
        val w = Springs.at(t - CLOSED, 60f, 1f)
        if (w > 0.001f && w < 0.995f) circle(c, x, y, r + 96f * u * w, u * (0.8f + 1.6f * (1f - w)), (1f - w).pow(1.6f) * 0.8f)
    }

    /** Light worked out for every pixel: through the back of the phone, over a field of dots, or broken into its colours. */
    private fun shone(c: Canvas, m: FingerMotion, t: Float, x: Float, y: Float, w: Float, h: Float, u: Float, tint: Int) {
        val s = shaders.getOrPut(m.kind) { runCatching { RuntimeShader(HEAD + BODIES.getValue(m.kind)) }.getOrNull() } ?: return
        val way = m.way(t)
        if (way > 0.997f) return
        s.setFloatUniform("uAt", x, y)
        s.setFloatUniform("uDp", u)
        s.setFloatUniform("uW", way)
        s.setFloatUniform("uIn", Springs.at(t, 900f, 1f))
        s.setFloatUniform("uTint", Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f)
        light.shader = s
        val r = u * REACH.getValue(m.kind)
        box.set(max(0f, x - r), max(0f, y - r), min(w, x + r), min(h, y + r))
        c.drawRect(box, light)
    }

    companion object {
        const val PRESS = "pressure_ripple"
        const val REAR = "rear"
        const val PRINT = "print"
        const val RING = "ring"
        const val PRISM = "prism"
        const val DOTS = "dotscan"
        const val GLASS = "glass"
        const val ANDROID = "aosp"
        const val OFF = "off"
        private val ALL = setOf(PRESS, REAR, PRINT, RING, PRISM, DOTS, GLASS, ANDROID, OFF)

        /** Where a finger on the back of the phone is, as parts of the screen, unless the device says otherwise. */
        const val REAR_X = 0.5f
        const val REAR_Y = 0.28f

        /** The kind to play for the setting's [value]; [behind] = the sensor is on the back of the phone. */
        fun kind(value: String?, behind: Boolean): String = when {
            value == null || value !in ALL -> if (behind) REAR else PRESS
            else -> value
        }

        /** Where the lens of [GLASS] is, around the finger. */
        fun lens(m: FingerMotion, t: Float, x: Float, y: Float, unit: Float, r: RectF) {
            val half = LENS * unit * m.out(t)
            r.set(x - half, y - half, x + half, y + half)
        }

        /** Half the size of the lens at rest, dp. */
        const val LENS = 42f

        private const val CLOSED = 0.24f
        private const val SIGN = 156f
        private const val BOX = 72f
        private const val CORE_X = 35.6f
        private const val CORE_Y = 37f

        /** The lines of SystemUI's ic_kg_fingerprint, from the core outwards. */
        private val LINES = listOf<Path.() -> Unit>(
            {
                moveTo(35.291f, 50.6487f)
                cubicTo(29.846f, 49.1087f, 26.5826f, 36.0002f, 34.5027f, 36.0002f)
                cubicTo(36.7027f, 36.0002f, 38.591f, 37.5953f, 38.9577f, 39.7769f)
                lineTo(39.471f, 42.857f)
                cubicTo(39.8744f, 45.2403f, 41.9461f, 47.0003f, 44.3661f, 47.0003f)
                cubicTo(47.1161f, 47.0003f, 49.3344f, 44.7636f, 49.3344f, 42.0319f)
                cubicTo(49.3341f, 34.4051f, 43.4308f, 28.6667f, 35.5841f, 28.6667f)
                cubicTo(27.7374f, 28.6667f, 21.834f, 34.4051f, 21.834f, 41.5002f)
                cubicTo(21.834f, 41.5002f, 21.834f, 44.3235f, 22.8607f, 47.0002f)
            },
            {
                moveTo(44.9713f, 54.6267f)
                cubicTo(42.5513f, 56.7167f, 39.2879f, 58.0001f, 35.5846f, 58.0001f)
                cubicTo(32.2296f, 58.0001f, 29.2229f, 56.9551f, 26.8945f, 55.195f)
            },
            {
                moveTo(20f, 28.6669f)
                cubicTo(22.7683f, 24.3402f, 28.7084f, 21.3335f, 35.5834f, 21.3335f)
                cubicTo(42.4585f, 21.3335f, 48.3985f, 24.3402f, 51.1669f, 28.6669f)
            },
            {
                moveTo(45.6668f, 16.3283f)
                cubicTo(42.6968f, 14.8433f, 39.2501f, 14f, 35.5834f, 14f)
                cubicTo(31.9167f, 14f, 28.47f, 14.8433f, 25.5f, 16.3283f)
            },
        ).map { PathMeasure(Path().apply(it), false) }

        private val REACH = mapOf(REAR to 430f, DOTS to 210f, PRISM to 330f)

        private const val HEAD =
            """
            uniform float2 uAt;
            uniform float uDp;
            uniform float uW;
            uniform float uIn;
            uniform float3 uTint;

            float hash(float2 p) {
                p = fract(p * float2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }
            // light that can also be told apart on a white ground: a breath of black goes with it
            half4 lit(float3 c, float shade, float2 p) {
                c = clamp(c, 0.0, 1.0);
                float a = clamp(max(max(c.r, max(c.g, c.b)), shade), 0.0, 1.0);
                c += (hash(p) - 0.5) / 255.0 * step(0.004, a);
                return half4(half3(clamp(c, 0.0, a)), half(a));
            }
            """

        private val BODIES = mapOf(
            // light from behind: a hot core, a wide bloom in the accent, and soft rays that turn a little as they fade
            REAR to
                """
                half4 main(float2 p) {
                    float2 d = (p - uAt) / uDp;
                    float r = length(d);
                    float out_ = (1.0 - uW) * uIn;
                    float a = atan(d.y, d.x) + uW * 0.35;
                    float rays = 0.62 + 0.20 * sin(a * 5.0 + 1.3) + 0.12 * sin(a * 9.0 - 2.1) + 0.06 * sin(a * 17.0 + 0.7);
                    float wide = 60.0 + 190.0 * uW;
                    float far = exp((22.0 - sqrt(r * r + 484.0)) / wide * 1.5) * smoothstep(420.0, 150.0, r);
                    float bloom = far * mix(1.0, rays * 1.35, smoothstep(14.0, 90.0, r)) * pow(out_, 1.25);
                    float hot = 30.0 + 60.0 * uW;
                    float core = exp(-r * r / (hot * hot)) * pow(out_, 1.6);
                    float a_ = bloom + (1.0 - bloom) * core;
                    return lit(mix(uTint, float3(1.0), core / max(a_, 0.001) * 0.96) * a_, 0.0, p);
                }
                """,
            // round dots that light up as the wave of the press passes them
            DOTS to
                """
                half4 main(float2 p) {
                    float2 d = (p - uAt) / uDp;
                    float2 m = floor(d / 13.0 + 0.5) * 13.0;
                    float r = length(m);
                    float R = 215.0 * uW;
                    float x = (r - R) / 34.0;
                    float wave = x > 0.0 ? exp(-x * x * 5.0) : exp(-x * x * 0.55);
                    float own = 0.72 + 0.28 * hash(m + 3.7);
                    float on = wave * own * uIn * (1.0 - smoothstep(0.45, 1.0, uW)) * smoothstep(205.0, 120.0, r);
                    float size = 1.0 + 3.4 * on;
                    float dot_ = 1.0 - smoothstep(size - 0.6, size + 0.6, length(d - m));
                    float3 c = mix(uTint, float3(1.0), smoothstep(0.35, 0.95, wave));
                    return lit(c * dot_ * smoothstep(0.02, 0.3, on), 0.0, p);
                }
                """,
            // white light that goes through the edge of a glass: each colour runs a little faster than the last
            PRISM to
                """
                half4 main(float2 p) {
                    float r = length(p - uAt) / uDp;
                    float R = 24.0 + 300.0 * uW;
                    float thin = 3.0 + 9.0 * uW;
                    float apart = thin * (0.30 + 0.38 * uW);
                    float3 c = float3(0.0);
                    float3 x = (float3(r) - float3(R) - float3(-apart, 0.0, apart)) / thin;
                    c = exp(-x * x);
                    float3 y = (float3(r) - float3(R * 0.72) - 0.6 * float3(-apart, 0.0, apart)) / (thin * 0.7);
                    c += 0.42 * exp(-y * y);
                    float out_ = uIn * pow(1.0 - uW, 1.15);
                    float hot = 26.0;
                    c += float3(exp(-r * r / (hot * hot)) * pow(1.0 - uW, 5.0));
                    c *= out_;
                    return lit(c, 0.0, p);
                }
                """,
        )
    }
}
