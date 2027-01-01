/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.typing

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One press of a key: where the key and the finger are (px of the canvas) and what it looks like. */
class KeyPress {
    val key = RectF()
    var radius = 0f
    var touchX = 0f
    var touchY = 0f

    /** The key as it looks while pressed, opaque; the letter on it and its look. */
    var cap = 0
    var ink = 0
    var label: String? = null
    var size = 0f
    var face: Typeface? = null

    /** The colour of the light and the sparks. */
    var light = 0
    var seed = 0
}

/**
 * Item 317.18: what a key does when it is pressed. The keyboard and its choice page draw the same thing: everything is a
 * function of the seconds since the press [t] and since the release (negative while it is held), and moves on springs.
 *
 * Item 344: the letter rises out of its key ([LIFT]) with every press; what the user chooses is the light around it.
 */
class TypingPainter {
    private val skin by lazy { RuntimeShader(SKIN) }
    private val skinPaint = Paint()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val box = RectF()

    fun draw(c: Canvas, kind: String, k: KeyPress, t: Float, released: Float, u: Float) {
        if (t < 0f || over(kind, t, released)) return
        when (kind) {
            LIFT -> lift(c, k, t, released, u)
            WAVE -> wave(c, k, t, u)
            SPARKS -> sparks(c, k, t, u)
        }
    }

    /** The key flows upwards into a drop that carries its letter over the finger, and sinks back when it is let go. */
    private fun lift(c: Canvas, k: KeyPress, t: Float, released: Float, u: Float) {
        val p = Springs.at(t, 560f, 0.62f) - if (released >= 0f) Springs.at(t - max(HOLD, t - released), 420f, 0.95f) else 0f
        if (p <= 0.01f) return
        val r = k.key
        val w = r.width()
        val h = r.height()
        val cx = r.centerX()
        val tall = h * Springs.lerp(0.72f, 1.12f, p)
        val wide = max(w * 1.62f, h * 1.06f) * Springs.lerp(0.6f, 1f, p)
        val cy = Springs.lerp(r.centerY(), r.top - 0.58f * h, p)
        box.set(cx - wide / 2f, cy - tall / 2f, cx + wide / 2f, cy + tall / 2f)
        val s = skin
        s.setFloatUniform("uKey", cx, r.centerY(), w / 2f, h / 2f)
        s.setFloatUniform("uDrop", box.centerX(), box.centerY(), box.width() / 2f, box.height() / 2f)
        s.setFloatUniform("uRadius", k.radius, min(box.width(), box.height()) / 2f)
        s.setFloatUniform("uJoin", h * 0.42f)
        s.setFloatUniform("uEdge", max(1f, 0.5f * u))
        s.setColorUniform("uColor", k.cap or (0xFF shl 24))
        skinPaint.shader = s
        val m = h * 0.2f
        // the key belongs to the skin too: while the letter is still inside it, the key is what reaches highest
        c.drawRect(min(r.left, box.left) - m, min(r.top, box.top) - m, max(r.right, box.right) + m, max(r.bottom, box.bottom) + m, skinPaint)
        val label = k.label ?: return
        text.typeface = k.face
        text.textSize = k.size * Springs.lerp(1f, 1.85f, p)
        text.color = k.ink
        c.drawText(label, cx, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    /** Light runs from the finger over the keys around it and dies away. */
    private fun wave(c: Canvas, k: KeyPress, t: Float, u: Float) {
        val far = max(k.key.width(), k.key.height()) * 2.9f
        val p = Springs.at(t, 42f, 1f)
        val on = Springs.smooth(0f, 0.12f, p) * (1f - Springs.smooth(0.35f, 0.97f, p))
        if (on <= 0.004f) return
        val r = max(1f, far * p)
        val a = LoxyDesign.withAlpha(k.light, 0.62f * on)
        val none = LoxyDesign.withAlpha(k.light, 0f)
        // a crest with a soft trail behind it
        fill.shader = RadialGradient(k.touchX, k.touchY, r, intArrayOf(LoxyDesign.withAlpha(k.light, 0.16f * on), LoxyDesign.withAlpha(k.light, 0.20f * on), a, none),
            floatArrayOf(0f, 0.55f, 0.86f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(k.touchX, k.touchY, r, fill)
        fill.shader = null
    }

    /** Sparks leave the key's edge, thin out with their speed and fall. */
    private fun sparks(c: Canvas, k: KeyPress, t: Float, u: Float) {
        val r = k.key
        val reach = max(r.width(), r.height()) * 1.3f
        // the key itself flashes and gives the light away
        val flash = 1f - Springs.smooth(0f, 1f, Springs.at(t, 160f, 1f))
        if (flash > 0.01f) {
            fill.shader = null
            fill.color = LoxyDesign.withAlpha(k.light, 0.30f * flash)
            c.drawRoundRect(r, k.radius, k.radius, fill)
        }
        val left = 1f - Springs.smooth(0.45f, 1f, Springs.at(t, 46f, 1f))
        if (left <= 0.01f) return
        for (i in 0 until SPARKS_N) {
            // a fan over the upper half, a little uneven, never the same twice
            val v = noise(k.seed * 31 + i)
            val a = -PI.toFloat() / 2f + (i - (SPARKS_N - 1) / 2f) / SPARKS_N * 3.5f + (v - 0.5f) * 0.3f
            val far = reach * (0.62f + 0.5f * noise(k.seed * 17 + i * 7))
            val now = spot(t, far)
            val was = spot(t - TAIL, far)
            val dx = cos(a)
            val dy = sin(a)
            val x0 = r.centerX() + dx * (r.width() * 0.34f + now)
            val y0 = r.centerY() + dy * (r.height() * 0.34f + now) + fall(t, reach)
            val x1 = r.centerX() + dx * (r.width() * 0.34f + was)
            val y1 = r.centerY() + dy * (r.height() * 0.34f + was) + fall(t - TAIL, reach)
            stroke.strokeWidth = u * (2.8f + 1.6f * v) * (0.35f + 0.65f * left)
            stroke.color = LoxyDesign.withAlpha(if (i % 3 == 0) LoxyDesign.tint(k.light, 0xFFFFFFFF.toInt(), 0.55f) else k.light, left)
            c.drawLine(x1, y1, x0, y0 + 0.01f, stroke)
        }
    }

    private fun spot(t: Float, far: Float) = far * Springs.at(max(0f, t), 95f, 1f)

    private fun fall(t: Float, reach: Float) = reach * 1.5f * max(0f, t) * max(0f, t)

    private fun noise(i: Int): Float {
        val v = sin(i * 12.9898f) * 43758.547f
        return v - kotlin.math.floor(v)
    }

    companion object {
        const val KEY = "loxy_kb_anim"

        /** The rising letter. It was a value of loxy_kb_anim once; stored there it means: nothing besides it. */
        const val LIFT = "pop"

        /** The values of loxy_kb_anim. */
        const val WAVE = "ripple"
        const val SPARKS = "particles"
        const val NONE = "none"

        /** A quick tap still shows its letter this long. */
        const val HOLD = 0.085f
        private const val SPARKS_N = 9
        private const val TAIL = 0.045f

        /** The effect that belongs to a stored value of loxy_kb_anim. */
        @JvmStatic
        fun effect(value: String?): String = if (value == WAVE || value == SPARKS) value else NONE

        /** Whether nothing of the press is left on the screen. */
        @JvmStatic
        fun over(kind: String, t: Float, released: Float): Boolean =
            when (kind) {
                LIFT -> released >= 0f && released > 0.45f + max(0f, HOLD - (t - released))
                WAVE -> t > 0.95f
                SPARKS -> t > 0.9f
                else -> true
            }

        private const val SKIN = """
            uniform float4 uKey;
            uniform float4 uDrop;
            uniform float2 uRadius;
            uniform float uJoin;
            uniform float uEdge;
            layout(color) uniform half4 uColor;
            float box(float2 p, float2 size, float r) {
              float2 q = abs(p) - size + r;
              return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }
            float skin(float2 p) {
              float a = box(p - uKey.xy, uKey.zw, uRadius.x);
              float b = box(p - uDrop.xy, uDrop.zw, uRadius.y);
              float h = max(uJoin - abs(a - b), 0.0) / uJoin;
              return min(a, b) - h * h * uJoin * 0.25;
            }
            half4 main(float2 p) {
              float d = skin(p);
              float on = clamp(0.5 - d, 0.0, 1.0);
              float3 c = float3(uColor.rgb);
              float line = on - clamp(0.5 - d - uEdge, 0.0, 1.0);
              if (line > 0.0) {
                // the razor-thin line every part has (LoxyEdge), lit from the top left
                float2 n = float2(skin(p + float2(1.0, 0.0)) - d, skin(p + float2(0.0, 1.0)) - d);
                float f = dot(n / max(length(n), 0.001), float2(-0.70710678));
                float g = 0.45 * pow(max(0.0, f), 1.6) + 0.225 * pow(max(0.0, -f), 1.6);
                float3 e = dot(c, float3(0.2126, 0.7152, 0.0722)) > 0.78 ? c * (1.0 - 0.154 * (1.0 - g)) : c + (1.0 - c) * (0.07 + g);
                c = mix(c, e, line / max(on, 0.001));
              }
              return half4(half3(c * on), half(on));
            }
        """
    }
}
