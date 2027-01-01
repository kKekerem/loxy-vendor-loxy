/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.notification

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import kotlin.math.max
import kotlin.math.min

/**
 * The black drop while it still hangs on the camera: camera, foot at the screen's edge and body under one skin. It is
 * drawn only as long as there is a neck; before and after it the body alone is the same shape.
 */
class DropPainter {
    private val shader = RuntimeShader(SKIN)
    private val paint = Paint().also { it.shader = shader }

    fun draw(c: Canvas, o: ArrivalPlan.Pose, p: ArrivalPlan.Place) {
        if (!hangs(o)) return
        shader.setFloatUniform("uCamera", p.camX, if (p.camR > 0f) p.camY else -9f * p.unit, max(p.camR, 1f))
        shader.setFloatUniform("uFoot", p.camX, 0f, 34f * p.unit, o.foot)
        shader.setFloatUniform("uBody", o.cx, o.cy, o.width / 2f, o.height / 2f)
        shader.setFloatUniform("uRadius", o.radius)
        shader.setFloatUniform("uNeck", max(0.01f, o.neck))
        shader.setFloatUniform("uAlpha", o.black * o.alpha)
        val reach = o.neck / 2f + 2f
        val half = max(o.width / 2f + reach, 60f * p.unit)
        val x = min(o.cx, p.camX)
        val y = max(o.cx, p.camX)
        c.drawRect(x - half, 0f, y + half, max(o.cy + o.height / 2f, p.camY + p.camR) + reach, paint)
    }

    companion object {
        fun hangs(o: ArrivalPlan.Pose) = o.neck > 0.5f && o.black > 0.01f

        private const val SKIN = """
            uniform float3 uCamera;
            uniform float4 uFoot;
            uniform float4 uBody;
            uniform float uRadius;
            uniform float uNeck;
            uniform float uAlpha;

            float box(float2 p, float2 size, float r) {
              float2 q = abs(p) - size + r;
              return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }
            float join(float a, float b, float k) {
              float h = max(k - abs(a - b), 0.0) / k;
              return min(a, b) - h * h * k * 0.25;
            }
            half4 main(float2 p) {
              float d = length(p - uCamera.xy) - uCamera.z;
              if (uFoot.w > 0.5) {
                // a low mound on the screen's edge, flat to both sides
                float x = clamp(abs(p.x - uFoot.x) / uFoot.z, 0.0, 1.0);
                float e = 1.0 - x * x;
                d = join(d, p.y - uFoot.w * e * e, uNeck * 0.6 + 0.01);
              }
              d = join(d, box(p - uBody.xy, uBody.zw, uRadius), uNeck);
              float a = clamp(0.5 - d, 0.0, 1.0) * uAlpha;
              return half4(0.0, 0.0, 0.0, a);
            }
        """
    }
}
