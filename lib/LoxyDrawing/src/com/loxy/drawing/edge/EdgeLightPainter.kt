/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.edge

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import com.loxy.drawing.Springs.at
import com.loxy.drawing.Springs.push
import com.loxy.drawing.Springs.smooth
import kotlin.math.max

/**
 * The light that runs along the edge of the screen when a notification comes (item 317.7). It starts at the camera and
 * goes down both sides; every way of it is one light on the glass's edge, not a drawn frame: bright on the very edge and
 * fading into the screen. Only the four strips along the edge are painted.
 */
class EdgeLightPainter {
    private val shaders = HashMap<String, RuntimeShader>()
    private val paint = Paint()
    private val strip = RectF()

    /**
     * [r]: the screen, [corner] its corner radius, [width] of the light in pixels, [t] seconds since it began, [off]
     * seconds since it was sent away (negative = not yet).
     */
    fun draw(c: Canvas, r: RectF, corner: Float, width: Float, unit: Float, style: String, color: Int, t: Float, off: Float) {
        if (t <= 0f || off >= LEAVING || r.width() < 2f) return
        val way = if (style in PROGRAMS) style else LINE
        val s = shaders.getOrPut(way) { RuntimeShader(COMMON + PROGRAMS.getValue(way)) }
        val gone = if (off > 0f) at(off, 60f, 1f) else 0f
        var size = width
        var reach = width * 2.6f + 13f * unit
        var strength = smooth(0f, 0.18f, t) * (1f - smooth(0.3f, 0.97f, gone))
        when (way) {
            LINE -> {
                // it is drawn from the camera to the bottom, and leaves the same way
                s.setFloatUniform("uHead", 1.12f * at(t, 24f, 1f))
                s.setFloatUniform("uTail", 1.12f * gone - 0.06f)
                strength = 1f - smooth(0.93f, 1f, gone)
            }
            WAVE -> {
                val n = t % WAVE_CYCLE
                s.setFloatUniform("uHead", 1.55f * at(n, 13f, 1f))
                s.setFloatUniform("uMeet", max(0f, push(n - 0.62f, 34f, 0.55f)))
                strength *= 1f - smooth(WAVE_CYCLE - 0.25f, WAVE_CYCLE, n)
            }
            SHIMMER -> s.setFloatUniform("uTurn", t * 0.36f)
            PULSE -> {
                val n = t % PULSE_CYCLE
                val beat = max(0f, push(n, 190f, 0.42f)) + 0.62f * max(0f, push(n - 0.26f, 190f, 0.42f))
                size *= 0.55f + 0.95f * beat
                reach *= 0.55f + 0.85f * beat
                strength *= 0.35f + 0.65f * smooth(0f, 0.8f, beat)
            }
            PRISM -> {
                s.setFloatUniform("uTurn", t * 0.2f)
                s.setFloatUniform("uFlow", t)
                reach *= 1.45f
            }
        }
        if (strength <= 0.004f) return
        s.setFloatUniform("uAt", r.left, r.top)
        s.setFloatUniform("uSize", r.width(), r.height())
        s.setFloatUniform("uCorner", corner)
        s.setFloatUniform("uWidth", size)
        s.setFloatUniform("uReach", reach)
        s.setFloatUniform("uStrength", strength)
        // a light has no dark colours: an app's navy shines as blue
        val top = max(24, max(Color.red(color), max(Color.green(color), Color.blue(color)))).toFloat()
        s.setFloatUniform("uColor", Color.red(color) / top, Color.green(color) / top, Color.blue(color) / top)
        paint.shader = s
        val b = reach + size + corner * 0.3f + unit
        rect(c, r.left, r.top, r.right, r.top + b)
        rect(c, r.left, r.bottom - b, r.right, r.bottom)
        rect(c, r.left, r.top + b, r.left + b, r.bottom - b)
        rect(c, r.right - b, r.top + b, r.right, r.bottom - b)
    }

    private fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float) {
        strip.set(l, t, r, b)
        c.drawRect(strip, paint)
    }

    companion object {
        const val KEY = "loxy_edge_style"
        const val LINE = "line"
        const val WAVE = "wave"
        const val SHIMMER = "shimmer"
        const val PULSE = "pulse"
        const val PRISM = "prism"
        /** Seconds the light needs to go. */
        const val LEAVING = 0.75f
        private const val WAVE_CYCLE = 1.9f
        private const val PULSE_CYCLE = 1.3f

        /** Place on the edge: x = 0 at the camera .. 1 at the bottom middle, the same on both sides; y = depth in pixels. */
        private const val COMMON = """
            uniform float2 uAt;
            uniform float2 uSize;
            uniform float uCorner;
            uniform float uWidth;
            uniform float uReach;
            uniform float uStrength;
            uniform float3 uColor;

            float2 place(float2 p) {
              float2 h = uSize * 0.5;
              float2 k = h - uCorner;
              float2 q = abs(p) - k;
              float depth = uCorner - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
              float bend = 1.5708 * uCorner;
              float whole = 2.0 * (k.x + k.y + bend);
              float s;
              if (q.x > 0.0 && q.y > 0.0) {
                float a = atan(q.x, q.y);
                s = k.x + uCorner * a;
                if (p.y > 0.0) { s = whole - s; }
              } else if (q.x > q.y) {
                s = k.x + bend + p.y + k.y;
              } else {
                s = p.y < 0.0 ? abs(p.x) : whole - abs(p.x);
              }
              return float2(s / whole, depth);
            }
            // the light itself: full on the edge, then fading into the screen
            half4 light(float depth, float3 tone, float power, float wide) {
              float core = 1.0 - smoothstep(wide * 0.45, wide + 0.6, depth);
              float f = clamp(1.0 - (depth - wide * 0.4) / uReach, 0.0, 1.0);
              float veil = f * f * f * 0.62;
              float a = clamp(max(core, veil) * power * uStrength, 0.0, 1.0);
              float3 c = mix(tone, float3(1.0), core * 0.45 * power);
              return half4(half3(c * a), a);
            }
        """

        private val PROGRAMS = mapOf(
            LINE to """
                uniform float uHead;
                uniform float uTail;
                half4 main(float2 p) {
                  float2 e = place(p - uAt - uSize * 0.5);
                  float on = smoothstep(uHead, uHead - 0.09, e.x) * smoothstep(uTail - 0.05, uTail + 0.05, e.x);
                  if (on <= 0.0) { return half4(0.0); }
                  float tip = exp(-pow((e.x - uHead + 0.07) / 0.06, 2.0)) * step(uHead, 1.06);
                  return light(e.y, uColor, on * (0.86 + 0.14 * tip), uWidth * (1.0 + 0.7 * tip));
                }
            """,
            WAVE to """
                uniform float uHead;
                uniform float uMeet;
                half4 main(float2 p) {
                  float2 e = place(p - uAt - uSize * 0.5);
                  float back = uHead - e.x;
                  float on = back > 0.0 ? pow(clamp(1.0 - back / 0.5, 0.0, 1.0), 1.7) : 1.0 - smoothstep(0.0, 0.018, -back);
                  float low = (1.0 - e.x) / 0.13;
                  float meet = uMeet * exp(-low * low);
                  float power = max(on, meet);
                  if (power <= 0.004) { return half4(0.0); }
                  return light(e.y, uColor, power, uWidth * (0.55 + 0.75 * on + 0.9 * meet));
                }
            """,
            SHIMMER to """
                uniform float uTurn;
                half4 main(float2 p) {
                  float2 q = p - uAt - uSize * 0.5;
                  float2 e = place(q);
                  float u = q.x >= 0.0 ? e.x * 0.5 : 1.0 - e.x * 0.5;
                  // two glints opposite each other, sharp in front and long behind
                  float n = fract((u - uTurn) * 2.0);
                  float back = 1.0 - n;
                  float glint = pow(clamp(1.0 - back / 0.62, 0.0, 1.0), 2.2) * smoothstep(0.0, 0.05, back) + 0.0;
                  float3 tone = mix(uColor, float3(1.0), glint * 0.35);
                  return light(e.y, tone, 0.3 + 0.7 * glint, uWidth * (0.55 + 0.75 * glint));
                }
            """,
            PULSE to """
                half4 main(float2 p) {
                  float2 e = place(p - uAt - uSize * 0.5);
                  return light(e.y, uColor, 1.0, uWidth);
                }
            """,
            PRISM to """
                uniform float uTurn;
                uniform float uFlow;
                float3 tone(float v) {
                  float n = fract(v) * 5.0;
                  float3 a = float3(1.00, 0.56, 0.24);
                  float3 b = float3(0.98, 0.32, 0.55);
                  float3 c = float3(0.68, 0.40, 0.98);
                  float3 d = float3(0.28, 0.55, 1.00);
                  float3 e = float3(0.32, 0.86, 0.90);
                  float f = smoothstep(0.0, 1.0, fract(n));
                  if (n < 1.0) { return mix(a, b, f); }
                  if (n < 2.0) { return mix(b, c, f); }
                  if (n < 3.0) { return mix(c, d, f); }
                  if (n < 4.0) { return mix(d, e, f); }
                  return mix(e, a, f);
                }
                half4 main(float2 p) {
                  float2 q = p - uAt - uSize * 0.5;
                  float2 e = place(q);
                  float u = q.x >= 0.0 ? e.x * 0.5 : 1.0 - e.x * 0.5;
                  // the light swells and thins as it flows round
                  float swell = 0.5 + 0.3 * sin(u * 18.85 + uFlow * 2.3) + 0.2 * sin(u * 31.42 - uFlow * 1.7);
                  return light(e.y * mix(1.55, 0.8, swell), tone(u + uTurn), 0.95, uWidth * mix(0.7, 1.25, swell));
                }
            """,
        )
    }
}
