/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.power

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import com.loxy.drawing.Springs
import com.loxy.drawing.screen.CurtainPainter
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Item 317.22: the way between the picture on the screen and the crystal of the boot animation. Switching off or
 * restarting draws the picture into the crystal, which stands exactly where the shutdown animation has it; after the boot
 * animation the lock screen comes out of the same crystal. Other kinds go dark with a [CurtainPainter] and light the
 * crystal in the dark.
 */
class CrossingPainter(crystal: Bitmap?) {
    private val curtain = CurtainPainter()
    private val shader: RuntimeShader? = crystal?.let { b ->
        runCatching {
            RuntimeShader(CODE).apply {
                val s = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                s.filterMode = BitmapShader.FILTER_MODE_LINEAR
                setInputShader("uGem", s)
            }
        }.getOrNull()
    }
    private val paint = Paint()

    /**
     * The picture going into the crystal, [t] seconds after it began, as an effect on that picture ([w] x [h]).
     * [px]: how large a pixel of the boot animation is here. Null = this phone cannot.
     */
    fun closing(t: Float, w: Float, h: Float, unit: Float, px: Float, restart: Boolean): RenderEffect? {
        val s = shader ?: return null
        val p = Springs.at(t, CLOSE_K, CLOSE_Z)
        place(s, p, w, h, unit, px)
        light(s, 9f, 1f, -9f, t - CLOSED_AT, restart)
        return RenderEffect.createRuntimeShaderEffect(s, "uScreen")
    }

    /** Black with a crystal in it that opens until the screen is free; false when it is. */
    fun opening(c: Canvas, t: Float, w: Float, h: Float, unit: Float, px: Float): Boolean {
        val p = OPEN_FROM + (OPEN_TO - OPEN_FROM) * Springs.at(t, OPEN_K, 1f)
        if (p <= 0f) return false
        val s = shader ?: return false
        place(s, p, w, h, unit, px)
        light(s, 9f, 1f, -9f, -1f, false)
        draw(c, s, w, h)
        return true
    }

    /** The screen goes dark in the way [kind] does it and the crystal lights up; drawn over the picture. */
    fun dark(c: Canvas, kind: String, t: Float, w: Float, h: Float, unit: Float, px: Float, restart: Boolean) {
        val closed = CurtainPainter.settle(t / DARK_TIME)
        if (!curtain.draw(c, w, h, unit, kind, closed, w / 2f, 20f * unit, w, h * 0.38f)) c.drawColor(Color.argb((255 * closed).toInt(), 0, 0, 0))
        crystal(c, t - DARK_TIME, w, h, unit, px, restart)
    }

    /** The reverse of [dark], without a crystal; false when the screen is free. */
    fun bright(c: Canvas, kind: String, t: Float, w: Float, h: Float, unit: Float): Boolean {
        val closed = 1f - CurtainPainter.settle(t / DARK_TIME)
        if (closed <= 0.0005f) return false
        if (!curtain.draw(c, w, h, unit, kind, closed, w / 2f, 20f * unit, w, h * 0.38f)) c.drawColor(Color.argb((255 * closed).toInt(), 0, 0, 0))
        return true
    }

    /** The crystal alone on black, lit from its upper point [t] seconds ago; [out]: when it began to go out, or -1. */
    fun crystal(c: Canvas, t: Float, w: Float, h: Float, unit: Float, px: Float, restart: Boolean, out: Float = -1f) {
        val s = shader ?: return
        if (t <= 0f) return
        place(s, 1f, w, h, unit, px)
        val o = if (out >= 0f) t - out else -1f
        val body = Springs.smooth(0.30f, 0.88f, t) * (1f - Springs.smooth(0f, 0.42f, o))
        val gone = if (o <= 0f) -9f else -0.10f + 1.25f * Springs.at(o - 0.16f, 40f, 1f)
        light(s, -0.08f + 1.50f * Springs.at(t, 42f, 1f), body, gone, if (o > 0f) -1f else t - 0.9f, restart)
        draw(c, s, w, h)
    }

    private fun draw(c: Canvas, s: RuntimeShader, w: Float, h: Float) {
        s.setInputShader("uScreen", NOTHING)
        paint.shader = s
        c.drawRect(0f, 0f, w, h, paint)
    }

    /** [p] 0 = the window is the screen, 1 = it is the crystal, above 1 it is smaller still. */
    private fun place(s: RuntimeShader, p: Float, w: Float, h: Float, unit: Float, px: Float) {
        val gw = HALF_W * px
        val gh = HALF_H * px
        val hw = w / 2f * exp(p * ln(gw / (w / 2f)))
        val hh = h / 2f * exp(p * ln(gh / (h / 2f)))
        val far = Springs.clamp(p)
        val mx = w / 2f + (MID_X - CrystalPicture.FRAME_W / 2f) * px * far
        val my = h / 2f + (MID_Y - CrystalPicture.FRAME_H / 2f) * px * far
        s.setFloatUniform("uRes", w, h)
        s.setFloatUniform("uMid", mx, my)
        s.setFloatUniform("uHalf", hw, hh)
        s.setFloatUniform("uDp", unit)
        s.setFloatUniform("uR", min(min(hw, hh), 38f * unit))
        s.setFloatUniform("uShape", Springs.smooth(0.10f, 0.72f, p))
        s.setFloatUniform("uGemS", hh / HALF_H)
        s.setFloatUniform("uZoom", maxOf(hw / (w / 2f), hh / (h / 2f)))
        s.setFloatUniform("uGemA", Springs.smooth(0.25f, 0.95f, p))
        s.setFloatUniform("uFade", Springs.smooth(0.50f, 0.98f, p))
    }

    /** [idle]: seconds the crystal has been standing there, below 0 = it is not. */
    private fun light(s: RuntimeShader, head: Float, body: Float, gone: Float, idle: Float, restart: Boolean) {
        s.setFloatUniform("uHead", head)
        s.setFloatUniform("uBody", body)
        s.setFloatUniform("uGone", gone)
        val on = Springs.smooth(0f, 0.5f, idle)
        s.setFloatUniform("uBand", if (restart || idle <= 0f) -9f else (idle / BAND_TIME) % 1f * 1.9f - 0.45f)
        s.setFloatUniform("uTurn", if (restart && idle > 0f) (idle / TURN_TIME * 2 * PI).toFloat() else 0f, if (restart) on else 0f)
    }

    companion object {
        const val CRYSTAL = "crystal"
        const val OFF = "off"

        /** When the picture is all crystal; what is to happen in the dark can start then. */
        const val CLOSED_AT = 0.62f
        const val DARK_TIME = 0.62f
        private const val CLOSE_K = 74f
        private const val CLOSE_Z = 0.86f
        private const val OPEN_K = 30f
        private const val OPEN_FROM = 1.9f
        private const val OPEN_TO = -0.22f
        private const val BAND_TIME = 2.4f
        private const val TURN_TIME = 1.5f

        private val NOTHING = android.graphics.LinearGradient(0f, 0f, 1f, 0f, 0, 0, Shader.TileMode.CLAMP)

        private val XS = CrystalPicture.CORNERS.filterIndexed { i, _ -> i % 2 == 0 }
        private val YS = CrystalPicture.CORNERS.filterIndexed { i, _ -> i % 2 == 1 }
        private val MID_X = (XS.min() + XS.max()) / 2f
        private val MID_Y = (YS.min() + YS.max()) / 2f
        private val HALF_W = (XS.max() - XS.min()) / 2f
        private val HALF_H = (YS.max() - YS.min()) / 2f

        /** Every side of the crystal as a line: how far a point lies outside it. */
        private val SIDES = XS.indices.joinToString("\n") { i ->
            val j = (i + 1) % XS.size
            val ax = XS[i] - MID_X
            val ay = YS[i] - MID_Y
            val dx = XS[j] - XS[i]
            val dy = YS[j] - YS[i]
            val l = sqrt(dx * dx + dy * dy)
            "d = smax(d, dot(g - float2($ax, $ay), float2(${dy / l}, ${-dx / l})), 7.0);"
        }

        private val CODE =
            """
            uniform shader uScreen;
            uniform shader uGem;
            uniform float2 uRes;
            uniform float2 uMid;
            uniform float2 uHalf;
            uniform float uDp;
            uniform float uR;
            uniform float uShape;
            uniform float uGemS;
            uniform float uZoom;
            uniform float uGemA;
            uniform float uFade;
            uniform float uHead;
            uniform float uBody;
            uniform float uGone;
            uniform float uBand;
            uniform float2 uTurn;

            float smax(float a, float b, float k) {
                float x = max(k - abs(a - b), 0.0) / k;
                return max(a, b) + x * x * k * 0.25;
            }

            float box(float2 p, float2 half_, float r) {
                float2 q = abs(p) - half_ + r;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }

            // in the pixels of the boot animation, from the crystal's middle
            float crystal(float2 g) {
                float d = -1.0e4;
                $SIDES
                return d;
            }

            float3 gem(float2 g) { return float3(uGem.eval(g + float2(${MID_X - CrystalPicture.PIECE.left}, ${MID_Y - CrystalPicture.PIECE.top})).rgb); }
            float lum(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }

            // the fine lines alone: what is brighter than its surroundings
            float fine(float2 g, float3 c) {
                float a = lum(gem(g + float2(6.0, 0.0))) + lum(gem(g - float2(6.0, 0.0))) + lum(gem(g + float2(0.0, 6.0)))
                    + lum(gem(g - float2(0.0, 6.0))) + lum(gem(g + float2(4.2, 4.2))) + lum(gem(g - float2(4.2, 4.2)))
                    + lum(gem(g + float2(4.2, -4.2))) + lum(gem(g - float2(4.2, -4.2)));
                return smoothstep(0.02, 0.12, lum(c) - (a + lum(c)) / 9.0);
            }

            half4 main(float2 p) {
                float2 at = p - uMid;
                float2 g = at / uGemS;
                float d = box(at, uHalf, uR);
                float dg = crystal(g) * uGemS;
                d = mix(d, dg, uShape);
                float in_ = 1.0 - smoothstep(-0.8, 0.8, d);
                float3 lit = float3(0.0);
                float3 c = float3(0.0);
                if (d < 14.0 * uDp && uGemA > 0.0) {
                    c = gem(g);
                    float along = dot(g - float2(${XS[0] - MID_X}, ${YS[0] - MID_Y}), float2(${XS[3] - XS[0]}, ${YS[3] - YS[0]}))
                        / ${(XS[3] - XS[0]) * (XS[3] - XS[0]) + (YS[3] - YS[0]) * (YS[3] - YS[0])};
                    float3 v = c;
                    if (uHead < 8.0) {
                        float l = fine(g, c);
                        float passed = 1.0 - smoothstep(uHead - 0.09, uHead + 0.03, along);
                        float far = along - uHead;
                        float w = far > 0.0 ? 0.022 : 0.16;
                        float glow = exp(-(far / w) * (far / w));
                        float fill = uHead < 1.3 ? uBody * (1.0 - smoothstep(uHead - 0.35, uHead + 0.05, along)) : uBody;
                        v = c * (l * passed * (1.0 - fill) * 0.95 + fill) + l * glow * float3(0.64, 0.70, 0.75) * (1.0 - uBody * 0.8);
                        float keep = smoothstep(uGone - 0.02, uGone + 0.05, along);
                        float end = (along - uGone) / 0.09;
                        v = v * keep + l * keep * exp(-end * end) * float3(0.68, 0.74, 0.80);
                    }
                    // a calm light goes through it while the phone works
                    float b = (along - uBand + g.x * 0.0009) / 0.15;
                    v *= 1.0 + 0.85 * exp(-b * b);
                    // restarting: the light runs round the rim
                    if (uTurn.y > 0.0) {
                        float a = fract((uTurn.x - atan(g.x, -g.y)) / 6.2831853);
                        float run = pow(1.0 - a, 5.0) * smoothstep(0.0, 0.02, a);
                        float rim = exp(-abs(dg) / (1.1 * uDp)) + 0.22 * exp(-abs(dg) / (6.0 * uDp));
                        v += float3(0.86, 0.94, 1.0) * run * rim * uTurn.y;
                    }
                    lit = v * uGemA;
                }
                // the picture, small enough for the window and broken by the facets it is seen through
                float2 q = at / uZoom + uRes * 0.5 + (c.rb - 0.30) * 210.0 * uShape * uDp / 2.475;
                half4 s = uScreen.eval(clamp(q, float2(0.5), uRes - 0.5));
                float edge = exp(-abs(d) / (0.55 * uDp)) * uShape * (1.0 - uGemA) * in_;
                float dark = in_ * uFade;
                float3 rgb = float3(s.rgb) * in_ * (1.0 - uFade) + lit + float3(edge * 0.8);
                float a = 1.0 - in_ * (1.0 - float(s.a)) * (1.0 - uFade);
                return half4(half3(min(rgb, float3(a))), half(a));
            }
            """
    }
}
