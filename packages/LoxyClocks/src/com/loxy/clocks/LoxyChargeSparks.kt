/*
 * Copyright (C) 2026 Loxy OS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.loxy.clocks

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Item 23 (AOD / lock screen while charging): tiny glowing motes drift down from the top of the screen (the
 * notch) and gather into the charging line under the clock.
 *
 * The look follows the user's words for the charging light (9 Dec, notes 55 / 66 on the "sarj" round: "havadan
 * hafif minik parlayan şeyler"): no fired sparks, but motes light as dust in the air. Each mote is a small body
 * with air drag, a slow wander and a weak pull towards the line that tightens with its age, so it floats first and
 * gathers later; it twinkles on the way and fades as it merges. A white heart in a pale halo of the charging
 * colour, stamped from one sprite. No durations, no interpolators, no allocation per frame: one physics step per
 * frame (item 244f: the first version used the app-launch spring, which flung bright green dots like a cheap
 * particle effect).
 */
internal class LoxyChargeSparks(private val density: Float) {
    private class Mote {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var age = 0f
        var size = 1f
        var phase = 0f
        var twinkle = 4f
        var near = 1f
        var alive = false
    }

    private val motes = Array(MAX) { Mote() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private var sprite: Bitmap? = null
    private var spriteColor = 0
    private var rnd = 0x2545F491L
    private var spawnDebt = 0f
    private var clock = 0f

    /** How many motes may float at once (fewer on the AOD). */
    var count = MAX

    private fun random(): Float {
        // xorshift: no allocation, deterministic per process
        rnd = rnd xor (rnd shl 13)
        rnd = rnd xor (rnd ushr 7)
        rnd = rnd xor (rnd shl 17)
        return ((rnd ushr 11) and 0xFFFFFF).toFloat() / 0xFFFFFF.toFloat()
    }

    /** Advances every mote by [dt] seconds towards ([tx], [ty]) in a view of [width]. */
    fun step(dt: Float, width: Float, tx: Float, ty: Float) {
        val h = min(dt, 1f / 30f) // a long frame must not fling the motes
        clock += h
        spawnDebt += h * SPAWN_PER_SECOND
        var alive = 0
        for (m in motes) if (m.alive) alive++
        val u = density
        for (m in motes) {
            if (!m.alive) {
                if (spawnDebt >= 1f && alive < count) {
                    spawnDebt -= 1f
                    alive++
                    m.alive = true
                    m.age = 0f
                    // a band at the top around the centre (where the notch is)
                    m.x = width / 2f + (random() - 0.5f) * width * 0.62f
                    m.y = -6f * u + random() * 10f * u
                    m.vx = (random() - 0.5f) * 16f * u
                    m.vy = (10f + random() * 26f) * u
                    m.size = 0.55f + random() * random() * 1.3f
                    m.phase = random() * 6.283f
                    m.twinkle = 2.5f + random() * 5f
                    m.near = 1f
                }
                continue
            }
            m.age += h
            // the pull of the line: a weak spring that tightens with the mote's age (float first, gather later)
            val pull = smooth((m.age - PULL_START) / PULL_RAMP)
            val k = PULL_K * pull
            val dx = tx - m.x
            val dy = ty - m.y
            var ax = k * dx
            var ay = k * dy
            // air: drag (stronger as the pull grows, so they settle instead of overshooting), a light fall, a slow wander
            val drag = AIR_DRAG + 1.1f * sqrt(max(k, 0f))
            ax -= drag * m.vx
            ay -= drag * m.vy
            ay += FALL * u * (1f - pull)
            val wander = WANDER * u * (1f - 0.7f * pull)
            ax += sin(clock * 1.3f + m.phase) * wander + sin(clock * 2.9f + m.phase * 2.1f) * wander * 0.4f
            ay += cos(clock * 1.1f + m.phase * 1.7f) * wander * 0.6f
            m.vx += ax * h
            m.vy += ay * h
            m.x += m.vx * h
            m.y += m.vy * h
            val d = hypot(tx - m.x, ty - m.y)
            m.near = min(1f, d / (28f * u))
            // merged into the line, or floating too long
            if ((d < 6f * u && pull > 0.2f) || m.age > MAX_AGE) m.alive = false
        }
        spawnDebt = min(spawnDebt, 2f)
    }

    /** Draws the motes with a halo of [color]; [alpha] 0..1 (the AOD is dimmer). */
    fun draw(canvas: Canvas, color: Int, alpha: Float, tx: Float, ty: Float) {
        val s = sprite(color)
        for (m in motes) {
            if (!m.alive) continue
            val born = min(1f, m.age / 0.45f)
            val glint = 0.55f + 0.45f * sin(clock * m.twinkle + m.phase)
            val a = (alpha * born * glint * (0.35f + 0.65f * m.near)).coerceIn(0f, 1f)
            if (a <= 0.01f) continue
            val r = m.size * (0.65f + 0.35f * m.near) * 6.5f * density
            rect.set(m.x - r, m.y - r, m.x + r, m.y + r)
            paint.alpha = (255 * a).toInt()
            canvas.drawBitmap(s, null, rect, paint)
        }
        paint.alpha = 255
    }

    /** One soft glowing dot (white heart, pale halo of [color]), drawn once and stamped for every mote. */
    private fun sprite(color: Int): Bitmap {
        sprite?.let { if (spriteColor == color) return it }
        val n = 64
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // the halo is the charging colour lifted towards white: light, never a saturated dot
        val pale = mix(color, Color.WHITE, 0.55f)
        val r = Color.red(pale)
        val g = Color.green(pale)
        val bl = Color.blue(pale)
        p.shader = RadialGradient(n / 2f, n / 2f, n / 2f,
            intArrayOf(Color.WHITE, Color.argb(242, 250, 255, 250), Color.argb(150, r, g, bl),
                Color.argb(51, r, g, bl), Color.argb(16, r, g, bl), Color.argb(0, r, g, bl)),
            floatArrayOf(0f, 0.07f, 0.16f, 0.34f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(n / 2f, n / 2f, n / 2f, p)
        sprite?.recycle()
        sprite = b
        spriteColor = color
        return b
    }

    fun clear() {
        for (m in motes) m.alive = false
        spawnDebt = 0f
    }

    private companion object {
        const val MAX = 22
        const val SPAWN_PER_SECOND = 9f
        /** Seconds a mote floats before the pull starts, and how long the pull takes to reach full strength. */
        const val PULL_START = 0.6f
        const val PULL_RAMP = 1.6f
        /** Full strength of the pull (1/s^2): a weak spring, the air does the rest. */
        const val PULL_K = 7.5f
        const val AIR_DRAG = 1.15f
        /** A light downward drift (dp/s^2) while the pull is weak: the motes sink like dust. */
        const val FALL = 22f
        /** Sideways wander (dp/s^2). */
        const val WANDER = 26f
        const val MAX_AGE = 5f

        fun smooth(x: Float): Float {
            val t = x.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    }
}
