/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.island

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.view.DisplayCutout
import com.loxy.drawing.Springs
import kotlin.math.max
import kotlin.math.min

/**
 * The black body of the island (item 317.17): the capsule, the second activity that splits off it and the upper edge of
 * the screen a notch hangs from are one skin. A part that comes close flows into the other instead of overlapping it, so
 * the split and the way back look like a drop and the shoulders of a notch need no drawing of their own.
 */
class IslandBody {
    private val shader = RuntimeShader(SKIN)
    private val paint = Paint().also { it.shader = shader }

    /**
     * [r]: the capsule with corners of [radius]. [hang]: how far its shoulders reach along the upper edge at y = 0, 0 = it
     * floats. [side]: the second body (a circle in this square) or null, [neck] the reach of the skin between the two.
     * [line]: strength of the hairline that tells the body from a black screen.
     */
    fun draw(c: Canvas, r: RectF, radius: Float, hang: Float, side: RectF?, neck: Float, line: Float, unit: Float) {
        if (r.width() < 1f || r.height() < 1f) return
        val h = r.height()
        if (hang > 0f) {
            // it goes on above the edge: no upper corners
            shader.setFloatUniform("uBox", r.centerX(), (r.bottom - 3f * h) / 2f, r.width() / 2f, (r.bottom + 3f * h) / 2f)
        } else {
            shader.setFloatUniform("uBox", r.centerX(), r.centerY(), r.width() / 2f, h / 2f)
        }
        shader.setFloatUniform("uRadius", min(radius, min(r.width(), h * if (hang > 0f) 2f else 1f) / 2f))
        shader.setFloatUniform("uHang", hang * 2f)
        val two = side != null && side.width() > 1f
        if (two) shader.setFloatUniform("uSide", side!!.centerX(), side.centerY(), side.width() / 2f)
        else shader.setFloatUniform("uSide", 0f, 0f, 0f)
        shader.setFloatUniform("uNeck", max(0.01f, neck))
        shader.setFloatUniform("uLine", max(1f, 0.5f * unit), line)
        val m = 2f * hang + 2f
        var left = r.left - m
        var right = r.right + m
        var bottom = r.bottom + 2f
        var top = if (hang > 0f) 0f else r.top - 2f
        if (two) {
            left = min(left, side!!.left - m)
            right = max(right, side.right + m)
            bottom = max(bottom, side.bottom + 2f)
            top = min(top, side.top - 2f)
        }
        c.drawRect(left, top, right, bottom, paint)
    }

    companion object {
        /** Width leads and height follows when the island opens; it closes quicker and does not swing. {stiffness, damping} */
        @JvmField val WIDEN = floatArrayOf(300f, 0.70f)
        @JvmField val DEEPEN = floatArrayOf(240f, 0.74f)
        @JvmField val CLOSE = floatArrayOf(360f, 0.90f)
        @JvmField val SPLIT = floatArrayOf(210f, 0.72f)

        /**
         * Reach of the shoulders of a notch, in dp (343, user: "çentik yuvarlat kenarları, şuanki iyi"): short enough
         * that the sides still go straight down like the camera's own, longer ones turn the notch into a trapeze.
         */
        const val SHOULDERS = 8f

        /** Corners of a body [height] px tall, at most [most]: a floating one is a capsule, a notch swings wider below. */
        @JvmStatic
        fun corner(height: Float, hangs: Boolean, most: Float): Float = min(height * if (hangs) 0.62f else 0.48f, most)

        /**
         * Places the second body of [size] for a split at [p] (0 = inside the capsule, 1 = beside it with [gap] between
         * them) and returns the reach of the skin. [left]: it leaves to the left.
         */
        @JvmStatic
        fun split(out: RectF, r: RectF, p: Float, size: Float, gap: Float, left: Boolean): Float {
            if (p <= 0.004f) {
                out.setEmpty()
                return 0f
            }
            val rest = r.right + gap + size / 2f
            val from = r.right - r.height() / 2f
            var x = Springs.lerp(from, rest, p)
            if (left) x = r.left + r.right - x
            val half = size / 2f * Springs.lerp(0.72f, 1f, Springs.clamp(p))
            out.set(x - half, r.centerY() - half, x + half, r.centerY() + half)
            return size * 0.9f * (1f - Springs.smooth(0.5f, 0.98f, p))
        }

        /**
         * Puts the camera at the top of the screen in [out] (pixels; empty = none) and tells whether it is a notch. The
         * bounding box may only approximate the hole and reach the edge anyway: the real path decides.
         */
        @JvmStatic
        fun camera(cutout: DisplayCutout?, out: RectF): Boolean {
            out.setEmpty()
            val top = cutout?.boundingRectTop ?: return false
            if (top.isEmpty) return false
            out.set(top)
            val real = cutout.cutoutPath
            if (real != null) {
                val near = Path()
                near.addRect(top.left - 2f, top.top - 2f, top.right + 2f, top.bottom + 2f, Path.Direction.CW)
                val b = RectF()
                if (near.op(real, Path.Op.INTERSECT)) near.computeBounds(b, true)
                if (!b.isEmpty) out.set(b)
            }
            return out.top <= 1f
        }

        private const val SKIN = """
            uniform float4 uBox;
            uniform float uRadius;
            uniform float uHang;
            uniform float3 uSide;
            uniform float uNeck;
            uniform float2 uLine;

            float box(float2 p, float2 size, float r) {
              float2 q = abs(p) - size + r;
              float2 m = max(q, 0.0);
              // the corners of a notch bend in gently instead of starting as an arc
              float far = uHang > 0.0 ? pow(pow(m.x, 2.3) + pow(m.y, 2.3), 1.0 / 2.3) : length(m);
              return far + min(max(q.x, q.y), 0.0) - r;
            }
            float join(float a, float b, float k) {
              float h = max(k - abs(a - b), 0.0) / k;
              return min(a, b) - h * h * k * 0.25;
            }
            half4 main(float2 p) {
              float d = box(p - uBox.xy, uBox.zw, uRadius);
              if (uSide.z > 0.0) { d = join(d, length(p - uSide.xy) - uSide.z, uNeck); }
              if (uHang > 0.0) { d = join(d, p.y, uHang); }
              float a = clamp(0.5 - d, 0.0, 1.0);
              float inner = (1.0 - smoothstep(uLine.x * 0.5, uLine.x * 1.5, abs(d + uLine.x))) * uLine.y;
              // the hairline ends where the body meets the screen's edge
              if (uHang > 0.0) { inner *= smoothstep(uHang * 0.1, uHang * 0.6, p.y); }
              return half4(half3(inner * a), a);
            }
        """
    }
}
