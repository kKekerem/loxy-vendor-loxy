/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.screen

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import com.loxy.drawing.Springs
import kotlin.math.exp

/**
 * Items 317.10, 317.11: how the screen goes dark and comes back. Each kind is one shape of darkness, drawn over the
 * picture; the same drawing runs on the lock screen and on the choice page.
 */
class CurtainPainter {
    private val shaders = HashMap<String, RuntimeShader>()
    private val paint = Paint()

    /**
     * [closed] 0 = the picture, 1 = dark ([color]). ([topX], [topY]): the camera; ([sideX], [sideY]): the power button.
     * False when this phone cannot draw the kind.
     */
    fun draw(
        c: Canvas, w: Float, h: Float, unit: Float, kind: String, closed: Float, topX: Float, topY: Float, sideX: Float,
        sideY: Float, color: Int = Color.BLACK,
    ): Boolean {
        if (closed <= 0.0005f) return true
        if (closed >= 0.9995f) {
            c.drawColor(color)
            return true
        }
        val body = KINDS[kind] ?: return false
        val s = shaders[kind] ?: runCatching { RuntimeShader(HEAD + body) }.getOrNull()?.also { shaders[kind] = it } ?: return false
        s.setFloatUniform("uRes", w, h)
        s.setFloatUniform("uT", closed)
        s.setFloatUniform("uDp", unit)
        s.setFloatUniform("uTop", topX, topY)
        s.setFloatUniform("uSide", sideX, sideY)
        s.setFloatUniform("uColor", Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        paint.shader = s
        c.drawRect(0f, 0f, w, h, paint)
        return true
    }

    companion object {
        /** A spring without overshoot squeezed into 0..1: leaves at once, comes to rest. */
        fun settle(v: Float): Float {
            val x = Springs.clamp(v)
            return (1f - (1f + STIFF * x) * exp(-STIFF * x)) / END
        }

        private const val STIFF = 5.6f
        private val END = 1f - (1f + STIFF) * exp(-STIFF)

        fun has(kind: String) = kind in KINDS

        private const val HEAD =
            """
            uniform float2 uRes;
            uniform float uT;
            uniform float uDp;
            uniform float2 uTop;
            uniform float2 uSide;
            uniform float3 uColor;

            float hash(float2 p) {
                p = fract(p * float2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            // distance to a rounded box: negative inside
            float box(float2 p, float2 middle, float2 half_, float r) {
                float2 q = abs(p - middle) - half_ + r;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }

            // dark where [cover] is 1, [light] white on top of it
            half4 show(float cover, float light) {
                cover = clamp(cover, 0.0, 1.0);
                light = clamp(light, 0.0, 1.0);
                return half4(half3(mix(uColor * cover, float3(1.0), light)), half(cover + light * (1.0 - cover)));
            }

            // 1 outside a shape of distance d, softened over [soft] px
            float outside(float d, float soft) { return smoothstep(-soft, soft, d); }
            """

        private val KINDS = mapOf(
            // the light sinks from the edges towards the middle
            "fade" to
                """
                half4 main(float2 p) {
                    float far = length((p - uRes * 0.5) / (uRes * 0.5)) * 0.7071;
                    float x = clamp(uT * 1.55 - (1.0 - far) * 0.55, 0.0, 1.0);
                    return show(x * x * (3.0 - 2.0 * x), 0.0);
                }
                """,
            // an old tube: the picture falls together into a white line, the line into a point
            "crt" to
                """
                half4 main(float2 p) {
                    float v = smoothstep(0.0, 0.58, uT);
                    float z = smoothstep(0.50, 1.0, uT);
                    float2 h = float2(mix(uRes.x * 0.5, 1.5 * uDp, z), mix(uRes.y * 0.5, 1.3 * uDp, v * (2.0 - v)));
                    float r = min(h.y, 28.0 * uDp * smoothstep(0.0, 0.1, v));
                    float d = box(p, uRes * 0.5, h, min(r, h.x));
                    float white = smoothstep(0.25, 1.0, v);
                    float glow = exp(-max(d, 0.0) / (9.0 * uDp)) * 0.55 * white * (1.0 - z);
                    float lit = 1.0 - outside(d, 0.8 * uDp);
                    float gone = 1.0 - smoothstep(0.88, 1.0, uT);
                    return show(1.0 - lit * gone, (lit * white + glow * (1.0 - lit)) * gone);
                }
                """,
            // facets: every piece of the crystal closes on itself, from the rim inwards, and flashes as it turns away
            "crystal" to
                """
                half4 main(float2 p) {
                    float size = 92.0 * uDp;
                    float2 q = float2(p.x - p.y * 0.57735, p.y * 1.1547) / size;
                    float2 i = floor(q);
                    float2 f = q - i;
                    float up = step(1.0, f.x + f.y);
                    float2 g = mix(f, 1.0 - f, up);
                    float inner = min(min(g.x, g.y), 1.0 - g.x - g.y) * 3.0;
                    float2 mq = i + mix(float2(0.3333), float2(0.6667), up);
                    float2 m = float2(mq.x + mq.y * 0.5, mq.y * 0.86603) * size;
                    float far = clamp(length((m - uRes * 0.5) / (uRes * 0.5)) * 0.7071, 0.0, 1.0);
                    float n = hash(i + up * 17.0);
                    float x = clamp(uT * 2.1 - (1.0 - far) * 0.75 - n * 0.35, 0.0, 1.0);
                    x = x * x * (3.0 - 2.0 * x);
                    float aa = 2.6 * uDp / size;
                    float cover = smoothstep(x * 1.04 + aa, x * 1.04 - aa, inner + 0.0001) * step(0.001, x);
                    return show(cover, (1.0 - cover) * (0.05 + 0.22 * n) * sin(3.14159 * x));
                }
                """,
            // two lids meet, like an eye that closes
            "sweep" to
                """
                half4 main(float2 p) {
                    float2 m = uRes * 0.5;
                    float x = (p.x - m.x) / m.x;
                    float open = 1.0 - uT;
                    float lid = (m.y + 70.0 * uDp) * open * (1.0 - (0.10 + 0.62 * uT) * x * x);
                    float soft = (3.0 + 12.0 * open) * uDp;
                    return show(smoothstep(lid - soft, lid + 2.0 * uDp, abs(p.y - m.y)) , 0.0);
                }
                """,
            // the picture becomes a rounded card and is drawn into the camera
            "notch" to
                """
                half4 main(float2 p) {
                    float e = uT;
                    float2 half0 = uRes * 0.5;
                    float2 h = float2(mix(half0.x, 9.0 * uDp, 1.0 - pow(1.0 - e, 1.7)), mix(half0.y, 9.0 * uDp, e));
                    float2 m = mix(half0, uTop, 1.0 - pow(1.0 - e, 1.25));
                    m.y = max(m.y, mix(h.y, uTop.y, smoothstep(0.7, 1.0, e)));
                    float r = min(min(h.x, h.y), mix(34.0, 90.0, smoothstep(0.0, 0.5, e)) * uDp);
                    float d = box(p, m, h, r);
                    float gone = smoothstep(0.93, 1.0, e);
                    return show(max(outside(d, 0.8 * uDp), max(gone, 0.55 * smoothstep(0.3, 1.0, e))), 0.0);
                }
                """,
            // seven round blades turn shut
            "iris" to
                """
                half4 main(float2 p) {
                    float2 d = p - uRes * 0.5;
                    float r = length(d);
                    float R = length(uRes) * 0.58 * (1.0 - uT);
                    float seg = 6.2831853 / 7.0;
                    float a = atan(d.y, d.x) + uT * 1.9;
                    float k = a / seg;
                    float f = (fract(k) - 0.5) * seg;
                    // a blade's edge is an arc, not a straight line
                    float edge = R * (0.93 + 0.07 * cos(f * 3.5) / cos(1.57));
                    edge = R * mix(1.0, cos(seg * 0.5) / cos(f), 0.75);
                    float cover = outside(r - edge, 0.8 * uDp);
                    // blades lie on each other: each is a shade lighter along its leading edge
                    float turn = fract(k + 0.18 + 0.10 * (r - edge) / (120.0 * uDp));
                    float lip = smoothstep(0.10, 0.0, turn) * cover * exp(-(r - edge) / (150.0 * uDp));
                    return show(cover, lip * 0.13 * (1.0 - uT));
                }
                """,
            // the light runs together behind a thin bright ring, a weaker one ahead of it
            "pulse_ring" to
                """
                half4 main(float2 p) {
                    float r = length(p - uRes * 0.5);
                    float R = length(uRes) * 0.54 * (1.0 - uT);
                    float live = smoothstep(0.0, 0.05, uT) * (1.0 - smoothstep(0.90, 1.0, uT));
                    float ring = exp(-abs(r - R) / (1.6 * uDp)) * 0.9 + exp(-abs(r - R) / (20.0 * uDp)) * 0.16;
                    float ahead = exp(-abs(r - R * 0.68) / (1.2 * uDp)) * 0.30 * uT;
                    return show(max(outside(r - R, 0.8 * uDp), 0.45 * uT), (ring + ahead) * live);
                }
                """,
            // something dark is poured over it, in runs of different length
            "liquid_curtain" to
                """
                half4 main(float2 p) {
                    float x = p.x / uRes.x;
                    float swing = sin(3.14159 * uT);
                    // each run hangs down round; between two runs the liquid is pulled up
                    float sum = 0.0;
                    for (int i = 0; i < 6; i++) {
                        float n = float(i);
                        float at = (n + 0.5 + 0.55 * (hash(float2(n, 3.0)) - 0.5)) / 6.0;
                        float q = (x - at) / (0.10 + 0.05 * hash(float2(n, 7.0)));
                        sum += exp(11.0 * (0.25 + 0.75 * hash(float2(n, 11.0))) * (1.0 - q * q));
                    }
                    float runs = log(sum + 1.0) / 11.0;
                    float edge = uT * (uRes.y + 90.0 * uDp) - 60.0 * uDp + (runs - 0.45) * uRes.y * 0.26 * swing;
                    float d = (p.y - edge) / 1.6;
                    float skin = exp(-abs(d + 5.0 * uDp) / (2.2 * uDp)) * 0.20 * swing;
                    return show(1.0 - outside(d, 0.8 * uDp), skin);
                }
                """,
            // a screen of dots that grow from the rim inwards until they touch
            "dots" to
                """
                half4 main(float2 p) {
                    float cell = 20.0 * uDp;
                    float row = floor(p.y / (cell * 0.866));
                    float dark_ = 0.0;
                    for (int j = -1; j <= 1; j++) {
                        float y = row + float(j);
                        float shift = 0.5 * mod(y, 2.0);
                        float2 m = float2((floor(p.x / cell - shift) + 0.5 + shift) * cell, (y + 0.5) * cell * 0.866);
                        for (int i = -1; i <= 1; i++) {
                            float2 o = m + float2(float(i) * cell, 0.0);
                            float far = clamp(length((o - uRes * 0.5) / (uRes * 0.5)) * 0.7071, 0.0, 1.0);
                            float x = clamp(uT * 1.8 - (1.0 - far) * 0.8, 0.0, 1.0);
                            float r = cell * 0.62 * x;
                            dark_ = max(dark_, step(0.004, x) * (1.0 - outside(length(p - o) - r, 0.6 * uDp)));
                        }
                    }
                    return show(dark_, 0.0);
                }
                """,
            // slats turn shut one after the other; light catches the one that is turning
            "blinds" to
                """
                half4 main(float2 p) {
                    float n = 15.0;
                    float slat = uRes.y / n;
                    float i = floor(p.y / slat);
                    float f = p.y / slat - i;
                    float x = clamp(uT * 1.75 - i / n * 0.75, 0.0, 1.0);
                    x = x * x * (3.0 - 2.0 * x);
                    float aa = 0.8 * uDp / slat;
                    float half_ = 0.5 * (1.0 - x) - 2.0 * aa * x;
                    float cover = smoothstep(half_ - aa, half_ + aa, abs(f - 0.5)) * step(0.001, x);
                    float turning = sin(3.14159 * x);
                    return show(max(cover, 0.35 * x), cover * turning * 0.16 * smoothstep(0.0, 1.0, abs(f - 0.5) * 2.0));
                }
                """,
            // the picture becomes one of the phone's own icons and shrinks away
            "squircle" to
                """
                half4 main(float2 p) {
                    float open = 1.0 - uT;
                    float2 h = mix(float2(min(uRes.x, uRes.y) * 0.62), uRes * 0.5 * 1.25, smoothstep(0.45, 1.0, open)) * smoothstep(0.0, 0.85, open);
                    float n = mix(3.0, 7.0, smoothstep(0.5, 1.0, open));
                    float2 q = abs(p - uRes * 0.5) / max(h, float2(0.01));
                    float v = pow(pow(q.x, n) + pow(q.y, n), 1.0 / n);
                    float d = (v - 1.0) * min(h.x, h.y);
                    return show(max(outside(d, 0.8 * uDp), 0.35 * uT), 0.0);
                }
                """,
            // Android's own: a circle that closes on the power button
            "off" to
                """
                half4 main(float2 p) {
                    float R = length(uRes) * 1.05 * (1.0 - uT);
                    float soft = 40.0 * uDp + 0.30 * R;
                    float r = length(p - uSide);
                    return show(smoothstep(R - soft, R, r), 0.0);
                }
                """,
        )
    }
}
