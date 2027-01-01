/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.ai

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import com.loxy.drawing.Springs.smooth
import com.loxy.drawing.pick.PickSpring
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Item 351.2: the light of Loxy AI round the screen. It is born where the finger is (the key that was pressed, the bar at
 * the bottom), runs along the edge of the screen both ways until the ends meet, and a faint ring of light crosses the
 * screen at the same time. Then it stays as a slow, living edge: wider with the voice, quicker and thinner while Loxy AI
 * thinks. Sent away it goes back into the place it came from.
 *
 * Everything hangs on springs, so opening, closing and turning round half way are one motion. Only the strips along the
 * edge are painted; the whole screen just while the ring crosses it.
 */
class AiLight {
    /** How far the light has run round: 0 at its place of birth .. 1 where the two ends meet. */
    private val head = PickSpring(0f, 26f, 1f)

    /** The ring that crosses the screen, 0..1 of the way. */
    private val ring = PickSpring(0f, 15f, 1f)
    private val there = PickSpring(0f, 90f, 1f)
    private val voice = PickSpring(0f, 240f, 0.7f)
    private val busy = PickSpring(0f, 40f, 1f)

    private var flow = 0f
    private var x = 1f
    private var y = 0.5f
    private val paint = Paint()
    private val strip = RectF()
    private var shader: RuntimeShader? = null

    var open = false
        private set

    /** Where it is born, as a share of the screen (the power key: right edge, about a third down). */
    fun from(px: Float, py: Float) {
        x = px
        y = py
    }

    fun set(on: Boolean) {
        if (on == open) return
        open = on
        if (on && there.value < 0.02f) {
            head.snap(0f)
            ring.snap(0f)
        }
        head.target = if (on) 1f else 0f
        there.target = if (on) 1f else 0f
        if (on) ring.target = 1f
    }

    fun voice(level: Float) {
        voice.target = level
    }

    fun think(on: Boolean) {
        busy.target = if (on) 1f else 0f
    }

    /** 0..1: how much of it is there; whatever comes with it (the field, the answer) follows this. */
    val shown: Float
        get() = there.value

    fun step(dt: Float): Boolean {
        head.step(dt)
        ring.step(dt)
        there.step(dt)
        voice.step(dt)
        busy.step(dt)
        flow += dt * (0.55f + 1.5f * busy.value)
        return open || there.value > 0.004f
    }

    fun draw(c: Canvas, r: RectF, corner: Float, unit: Float) {
        val on = there.value
        if (on <= 0.004f || r.width() < 2f) return
        val s = shader ?: RuntimeShader(PROGRAM).also { shader = it }
        val loud = voice.value
        val width = unit * (3.2f + 3.4f * loud - 0.7f * busy.value)
        val reach = unit * (34f + 46f * loud - 8f * busy.value)
        s.setFloatUniform("uAt", r.left, r.top)
        s.setFloatUniform("uSize", r.width(), r.height())
        s.setFloatUniform("uCorner", corner)
        s.setFloatUniform("uWidth", width)
        s.setFloatUniform("uReach", reach)
        s.setFloatUniform("uFlow", flow)
        s.setFloatUniform("uHead", head.value * 1.16f)
        s.setFloatUniform("uStrength", smooth(0f, 0.5f, on))
        val kx = r.width() * x
        val ky = r.height() * y
        s.setFloatUniform("uFrom", kx, ky)
        // the farthest corner is where the ring ends
        val far = hypot(max(kx, r.width() - kx), max(ky, r.height() - ky))
        val way = ring.value
        val glow = if (open) (1f - smooth(0.30f, 0.86f, way)) * smooth(0f, 0.05f, way) else 0f
        s.setFloatUniform("uRing", far * way, unit * (26f + 60f * way), glow)
        paint.shader = s
        if (glow > 0.004f) {
            c.drawRect(r, paint)
            return
        }
        val b = min(reach * 1.7f + width + corner * 0.3f + unit, min(r.width(), r.height()) / 2f)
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
        private const val PROGRAM = """
            uniform float2 uAt;
            uniform float2 uSize;
            uniform float uCorner;
            uniform float uWidth;
            uniform float uReach;
            uniform float uFlow;
            uniform float uHead;
            uniform float uStrength;
            uniform float2 uFrom;
            uniform float3 uRing;
        """ + AiTone.PROGRAM + """
            // x: once round the screen, 0..1 clockwise from the top middle; y: depth from the edge in pixels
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
              float u = s / whole * 0.5;
              return float2(p.x >= 0.0 ? u : 1.0 - u, depth);
            }
            half4 main(float2 p) {
              float2 at = p - uAt;
              float2 m = at - uSize * 0.5;
              float2 e = place(m);
              float2 born = place(uFrom - uSize * 0.5);
              float d = abs(e.x - born.x);
              d = 2.0 * min(d, 1.0 - d);
              float on = 1.0 - smoothstep(uHead - 0.16, uHead, d);
              // two slow waves against each other: the light swells and thins and never repeats itself in view
              float swell = 0.5 + 0.30 * sin(e.x * 18.85 + uFlow * 1.7) + 0.20 * sin(e.x * 37.70 - uFlow * 1.1);
              float wide = uWidth * mix(0.62, 1.30, swell);
              float reach = uReach * mix(0.60, 1.70, swell);
              float core = 1.0 - smoothstep(wide * 0.4, wide + 0.6, e.y);
              float f = clamp(1.0 - (e.y - wide * 0.4) / reach, 0.0, 1.0);
              float veil = f * f * f;
              float3 c = tone(e.x * 1.0 + uFlow * 0.085 + 0.04 * sin(e.x * 12.57 - uFlow * 0.9));
              float a = max(core, veil * 0.74) * on;
              float3 lit = mix(c, float3(1.0), core * 0.42);
              // the ring that crosses the screen
              if (uRing.z > 0.0) {
                float far = length(at - uFrom);
                float w = (far - uRing.x) / uRing.y;
                float g = exp(-w * w * (w > 0.0 ? 9.0 : 1.6)) * uRing.z * 0.34;
                float3 t = tone(atan(at.y - uFrom.y, at.x - uFrom.x) / 6.2832 + 0.25 + uFlow * 0.05);
                lit = (lit * a + t * g * (1.0 - a)) / max(a + g * (1.0 - a), 0.0001);
                a = a + g * (1.0 - a);
              }
              a = clamp(a * uStrength, 0.0, 1.0);
              return half4(half3(lit * a), a);
            }
        """
    }
}
