/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.weather

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * New Year's night over a wallpaper (item 403.9): [LENGTH] seconds of fireworks, once. Drawn in the wallpaper, so that a
 * clock of glass bends their light. As the weather, a function of the time alone: a late frame shows what belongs there.
 */
class FireworkPainter {
    private val mesh = SpriteMesh(MOST, light = true)
    private val at = FloatArray(2)
    private val was = FloatArray(2)

    /**
     * The night they need, to be laid over the picture with [android.graphics.BlendMode.MULTIPLY]: blue and deep, the
     * picture's own light and dark stay in it. [bright] = how bright the picture is, 0..1.
     */
    fun night(t: Float, bright: Float): Int {
        val k = smooth(0f, 1.1f, t) * (1f - smooth(LENGTH - 2.2f, LENGTH, t)) * (0.46f + 0.44f * bright)
        return Color.rgb((255 * (1f - 0.94f * k)).toInt(), (255 * (1f - 0.91f * k)).toInt(), (255 * (1f - 0.76f * k)).toInt())
    }

    /** Draws the moment [t] on [s]. [unit] = pixels in a dp, [lean] = how the phone is held, -1..1. */
    fun draw(c: Canvas, s: RectF, t: Float, unit: Float, lean: Float = 0f) {
        if (s.isEmpty || t < 0f || t > LENGTH) return
        mesh.clear()
        for (n in SHOW.indices) {
            val shell = SHOW[n]
            val since = t - shell.at
            if (since < 0f) continue
            val x = s.left + shell.x * s.width() + lean * 14f * unit
            val y = s.top + shell.y * s.height()
            if (since < RISE) rocket(s, shell, n, since, x, y, unit)
            else burst(shell, n, since - RISE, x, y, min(shell.size * unit, s.width() * 0.62f))
        }
        mesh.flush(c)
    }

    /** On its way up: slower and slower, a thin tail of gold behind it. */
    private fun rocket(s: RectF, shell: Shell, n: Int, since: Float, x: Float, y: Float, u: Float) {
        val from = s.bottom + 12f * u
        val side = (hash(n, 3) - 0.5f) * 46f * u
        fun place(p: Float, out: FloatArray) {
            val left = (1f - p) * (1f - p)
            out[0] = x + side * left + 1.6f * u * sin(p * 21f + n)
            out[1] = y + (from - y) * left
        }
        val p = since / RISE
        place(p, at)
        val fade = 1f - smooth(0.82f, 1f, p)
        for (k in 1..5) {
            place(max(0f, p - 0.05f * k), was)
            mesh.line(at[0], at[1], was[0], was[1], (3.4f - 0.4f * (k - 1)) * u, (3.4f - 0.4f * k) * u,
                SpriteMesh.tint(GOLD, (210 * fade * (1f - (k - 1) / 5f)).toInt()), SpriteMesh.tint(GOLD, (210 * fade * (1f - k / 5f)).toInt()))
            at[0] = was[0]
            at[1] = was[1]
        }
        place(p, at)
        halo(at[0], at[1], 11f * u, GOLD, 96 * fade)
        val r = 1.7f * u
        mesh.quad(at[0] - r, at[1] - r, at[0] + r, at[1] + r, SpriteMesh.DOT, SpriteMesh.tint(WARM, (240 * fade).toInt()))
        // sparks that stay behind
        for (k in 0 until 9) {
            val born = hash(n * 31 + k, 5) * 0.8f
            val age = p - born
            if (age < 0f || age > 0.3f) continue
            place(born, was)
            val gone = 1f - age / 0.3f
            val dx = (hash(n * 31 + k, 6) - 0.5f) * 26f * u * age
            val q = 0.8f * u
            mesh.quad(was[0] + dx - q, was[1] + 40f * u * age - q, was[0] + dx + q, was[1] + 40f * u * age + q, SpriteMesh.DOT,
                SpriteMesh.tint(GOLD, (150 * gone).toInt()))
        }
    }

    private fun burst(shell: Shell, n: Int, age: Float, x: Float, y: Float, radius: Float) {
        val kind = shell.kind
        val life = LIFE[kind]
        if (age > life) return
        val u = radius / shell.size
        // the flash, and the haze its colour leaves
        val flash = exp(-age * 7f)
        val glow = radius * (0.55f + 0.75f * (1f - exp(-3f * age)))
        mesh.quad(x - glow, y - glow, x + glow, y + glow, SpriteMesh.SOFT,
            SpriteMesh.tint(mix(shell.first, Color.WHITE, 0.55f * flash), (150 * flash + 38 * (1f - age / life).pow(1.5f)).toInt()))
        val count = COUNT[kind]
        for (i in 0 until count) spark(shell, n, i, count, age, life, x, y, radius, u)
        // the heart: a smaller ball in the other colour
        if (kind != WILLOW) for (i in 0 until HEART) spark(shell, n + 97, i, HEART, age, life * 0.8f, x, y, radius * 0.40f, u)
    }

    private fun halo(x: Float, y: Float, r: Float, color: Int, alpha: Float) =
        mesh.quad(x - r, y - r, x + r, y + r, SpriteMesh.SOFT, SpriteMesh.tint(color, alpha.toInt()))

    private fun spark(shell: Shell, n: Int, i: Int, count: Int, age: Float, life: Float, x: Float, y: Float, radius: Float, u: Float) {
        val id = n * 211 + i
        val own = life * (0.78f + 0.22f * hash(id, 1))
        if (age > own) return
        val dx: Float
        val dy: Float
        if (shell.kind == RING && count != HEART) {
            val a = TAU * i / count
            val tilt = (hash(n, 9) - 0.5f) * 1.1f
            val ex = cos(a)
            val ey = sin(a) * 0.42f
            dx = ex * cos(tilt) - ey * sin(tilt)
            dy = ex * sin(tilt) + ey * cos(tilt)
        } else {
            // evenly over a ball, seen from the side
            val z = 1f - 2f * (i + 0.5f) / count
            val flat = sqrt(1f - z * z)
            val a = i * GOLDEN + n
            val far = 0.9f + 0.2f * hash(id, 2)
            dx = cos(a) * flat * far
            dy = sin(a) * flat * far
        }
        val drag = DRAG[shell.kind]
        val fall = FALL[shell.kind] * u
        fun place(a: Float, out: FloatArray) {
            val gone = 1f - exp(-drag * a)
            out[0] = x + dx * radius * gone
            out[1] = y + dy * radius * gone + fall * (a - gone / drag)
        }
        val left = 1f - age / own
        var light = min(1f, left * 1.7f).pow(1.35f)
        // before they go out they twinkle
        if (shell.kind != WILLOW && left < 0.45f) light *= 0.45f + 0.55f * (0.5f + 0.5f * sin(age * 34f + hash(id, 4) * TAU))
        val hot = exp(-age * 5.5f)
        val inner = count == HEART
        val body = if (inner) mix(shell.second, Color.WHITE, 0.25f) else mix(shell.first, shell.second, smooth(0.25f, 0.8f, age / own))
        val color = mix(body, Color.WHITE, 0.7f * hot)
        place(age, at)
        val parts = PARTS[shell.kind]
        val back = TAIL[shell.kind]
        val wide = (if (inner) 1.9f else 2.7f) * u
        val strong = 235f * light
        var hx = at[0]
        var hy = at[1]
        for (k in 1..parts) {
            val a = age - back * k / parts
            place(max(0f, a), was)
            val here = 1f - (k - 1f) / parts
            val there = 1f - k.toFloat() / parts
            // the older a piece of the trail, the further it has cooled
            mesh.line(hx, hy, was[0], was[1], wide * (0.35f + 0.65f * here), wide * (0.35f + 0.65f * there),
                SpriteMesh.tint(color, (strong * here * here).toInt()), SpriteMesh.tint(body, (strong * there * there).toInt()))
            hx = was[0]
            hy = was[1]
            if (a <= 0f) break
        }
        if (!inner) halo(at[0], at[1], 6.5f * u, body, 92 * light)
        val r = (1.15f + 0.6f * hot) * u
        mesh.quad(at[0] - r, at[1] - r, at[0] + r, at[1] + r, SpriteMesh.DOT, SpriteMesh.tint(mix(color, Color.WHITE, 0.38f), (255 * light).toInt()))
    }

    /** One rocket: when it leaves, where it opens (parts of the screen), how far it opens (dp), what it is. */
    private class Shell(val at: Float, val x: Float, val y: Float, val size: Float, val kind: Int, val first: Int, val second: Int)

    companion object {
        /** Seconds from the first rocket to the last spark. */
        const val LENGTH = 17.5f

        private const val TAU = (2 * PI).toFloat()
        private const val GOLDEN = 2.3999632f
        private const val RISE = 1.15f
        private const val MOST = 3600
        private const val HEART = 18

        private const val BALL = 0
        private const val RING = 1
        private const val WILLOW = 2

        private val COUNT = intArrayOf(88, 54, 60)
        private val LIFE = floatArrayOf(2.1f, 1.9f, 3.8f)
        private val DRAG = floatArrayOf(2.7f, 2.9f, 2.1f)
        private val FALL = floatArrayOf(34f, 26f, 62f)
        private val TAIL = floatArrayOf(0.46f, 0.36f, 1.25f)
        private val PARTS = intArrayOf(3, 3, 6)

        private val GOLD = Color.rgb(255, 184, 84)
        private val WARM = Color.rgb(255, 236, 204)
        private val BLUE = Color.rgb(48, 120, 255)
        private val ICE = Color.rgb(132, 204, 255)
        private val ROSE = Color.rgb(255, 58, 112)
        private val VIOLET = Color.rgb(148, 84, 255)
        private val MINT = Color.rgb(52, 226, 150)
        private val AMBER = Color.rgb(255, 128, 32)

        // calm at first, one after the other; then more at once; at the end gold that rains down
        private val SHOW = arrayOf(
            Shell(0.0f, 0.50f, 0.24f, 150f, BALL, ICE, BLUE),
            Shell(1.5f, 0.24f, 0.36f, 118f, BALL, ROSE, VIOLET),
            Shell(2.4f, 0.77f, 0.30f, 126f, RING, MINT, ICE),
            Shell(3.9f, 0.46f, 0.42f, 138f, WILLOW, GOLD, AMBER),
            Shell(5.2f, 0.80f, 0.19f, 112f, BALL, VIOLET, BLUE),
            Shell(5.7f, 0.20f, 0.22f, 122f, BALL, AMBER, ROSE),
            Shell(7.2f, 0.58f, 0.31f, 146f, RING, BLUE, VIOLET),
            Shell(8.2f, 0.28f, 0.45f, 108f, BALL, MINT, BLUE),
            Shell(8.7f, 0.74f, 0.41f, 116f, BALL, ROSE, AMBER),
            Shell(10.1f, 0.50f, 0.20f, 160f, BALL, ICE, VIOLET),
            Shell(11.2f, 0.18f, 0.30f, 112f, RING, AMBER, ROSE),
            Shell(11.5f, 0.82f, 0.32f, 112f, RING, ICE, MINT),
            Shell(12.2f, 0.34f, 0.18f, 128f, BALL, ROSE, VIOLET),
            Shell(12.5f, 0.68f, 0.23f, 128f, BALL, BLUE, ICE),
            Shell(12.9f, 0.50f, 0.27f, 184f, WILLOW, WARM, GOLD),
        )

        private fun mix(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            return Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
                (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
                (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
        }

        private fun hash(i: Int, k: Int): Float {
            var h = i * 374761393 + k * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16777216f
        }

        private fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
