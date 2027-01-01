/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.charge

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxySquircle
import com.loxy.drawing.LoxyBatteryMotion
import com.loxy.drawing.LoxyBatteryPainter
import com.loxy.drawing.LoxyBatteryStyle
import com.loxy.drawing.Springs
import com.loxy.drawing.Springs.clamp
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.Springs.smooth
import com.loxy.drawing.island.IslandAlert
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** What is charging, and where on the screen things are. */
class ChargeSetup {
    /** One of [ChargePainter.MODES]. */
    var mode = ChargePainter.ENERGY

    /** On the lock screen the charge is shown in the middle; over an app only the motion itself. */
    var locked = true

    /** It stands on a light wallpaper: what is written straight on it is dark. */
    var onLight = false

    /** The charging port, as shares of the screen. */
    var portX = 0.5f
    var portY = 1f

    /** How high the energy may rise over an app, as a share of the screen. */
    var reach = 0.35f
    var level = 64

    /** The measured power, 0 while it is not known; [wattsAt] is when it became known. */
    var watts = 0f
    var wattsAt = 0f

    /** The status bar's battery: its right end, middle and height in dp ([ChargePainter.CAPSULE] opens out of it). */
    var barEnd = 22f
    var barMiddle = 20f
    var barHeight = 12.5f

    /** The camera in the screen, in dp (empty = none); [notch]: it touches the upper edge ([ChargePainter.NOTCH]). */
    val camera = RectF()
    var notch = false
}

/**
 * Items 317.8, 317.9: the charging animations. One drawing for the lock screen, an app and the choice page: everything
 * is a function of the time since the charger went in, all motion is springs, and the battery is the status bar's own.
 */
class ChargePainter {
    private val battery = LoxyBatteryPainter()
    private val island = IslandAlert()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val face = Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY, Typeface.NORMAL), 700, false)
    private val soft = Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY, Typeface.NORMAL), 600, false)
    private val shape = Path()
    private val liquid = Path()
    private val box = RectF()
    private var field: RuntimeShader? = null
    private val fieldPaint = Paint()
    private val drops = FloatArray(4 * DROPS)
    private var u = 1f

    private fun dp(v: Float) = v * u

    /** Seconds until nothing is left on the screen. */
    fun length(s: ChargeSetup): Float =
        when (s.mode) {
            ENERGY -> if (s.locked) LEAVE + 0.75f else 2.9f
            CAPSULE, NOTCH -> 3.3f
            LIQUID, BOLT -> 3.9f
            WAVE -> 4.4f
            RINGS -> if (s.locked) 3.7f else 2.2f
            CRYSTAL -> if (s.locked) 3.7f else 1.9f
            else -> 0f
        }

    /** [t] seconds after plugging in, on a screen of [w] x [h] px whose dp is [unit] px. */
    fun draw(c: Canvas, w: Float, h: Float, unit: Float, t: Float, s: ChargeSetup) {
        u = unit
        when (s.mode) {
            ENERGY -> energy(c, w, h, t, s)
            CAPSULE -> capsule(c, w, t, s)
            NOTCH -> notch(c, w, t, s)
            LIQUID -> vessel(c, w, h, t, s)
            WAVE -> wave(c, w, h, t, s)
            RINGS -> {
                rings(c, w, h, t, s)
                if (s.locked) middle(c, w, h, t, s, 0.45f, 3.1f)
            }
            BOLT -> bolt(c, w, h, t, s)
            CRYSTAL -> if (s.locked) middle(c, w, h, t, s, 0.45f, 3.1f)
        }
    }

    // ------------------------------------------------------------------ energy

    /** The pool at the port swells, drops leave it and run together into the battery (or rise and are used up). */
    private fun energy(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup) {
        val px = w * s.portX
        val py = h * s.portY
        val cy = h * MIDDLE
        val n = if (s.locked) DROPS_LOCKED else if (s.reach > 0.02f) DROPS else 0
        val gap = if (s.locked) 0.15f else 0.14f
        val sink = if (n == 0) 1.1f else FIRST + n * gap + 0.35f
        val pool = Springs.at(t, 60f, 0.72f) - Springs.at(t - sink, 34f, 1f)
        var top = py - dp(POOL + GLOW * 3f) * max(0f, pool)
        for (i in 0 until DROPS) {
            val at = t - FIRST - i * gap
            if (i >= n || at <= 0f) {
                drops[4 * i + 2] = 0f
                continue
            }
            // the battery takes a drop while it is still on its way: it aims at a point beyond it
            val aim = if (s.locked) BEYOND else 1f
            val q = Springs.at(at, RISE, 1f) * aim
            val before = Springs.at(at - 0.07f, RISE, 1f) * aim
            val from = py - dp(6f)
            val to = if (s.locked) cy else py - h * s.reach * (0.62f + 0.38f * SHARE[i])
            val side = dp(OFF[i]) * (if (s.locked) max(0f, 1f - q) else 0.5f + 0.9f * q)
            val sway = dp(7f) * sin(at * 3.4f + i * 2.1f) * 4f * q * max(0f, 1f - q)
            val y = lerp(from, to, q)
            val gone = if (s.locked) 1f - smooth(0.90f, 0.99f, q) else 1f - smooth(0.30f, 0.97f, q)
            val r = dp(SIZE[i]) * gone * Springs.at(at + 0.10f, 160f, 0.75f)
            drops[4 * i] = px + side + sway
            drops[4 * i + 1] = y
            drops[4 * i + 2] = if (r < 0.5f) 0f else r
            drops[4 * i + 3] = max(y, lerp(from, to, before))
            top = min(top, y - r - dp(GLOW * 3f))
        }
        field(px, py, POOL * pool, w * 0.30f, t, py - (if (s.locked) cy else py - h * max(0.2f, s.reach)))
        if (pool > 0.002f || top < py - dp(1f)) c.drawRect(0f, max(0f, top), w, h, fieldPaint)
        if (!s.locked) return

        // every drop that arrives pushes the battery and fills it a little more
        var push = 0f
        var filled = 0f
        for (i in 0 until n) {
            val at = t - FIRST - i * gap - TRAVEL
            push += Springs.push(at, 330f, 0.30f)
            filled += Springs.at(at, 80f, 1f) / n
        }
        val born = Springs.at(t - FIRST - TRAVEL + 0.10f, 260f, 0.60f)
        val gone = Springs.at(t - LEAVE, 170f, 1f)
        battery(c, w / 2f, cy, born, gone, push, filled, t - FIRST - TRAVEL, s, t)
    }

    /** What is left of the energy while the charger stays in: a low glow at the port, still. */
    fun ember(c: Canvas, w: Float, h: Float, unit: Float, portX: Float, alpha: Float) {
        if (alpha <= 0.004f) return
        u = unit
        drops.fill(0f)
        field(w * portX, h, 9f * alpha, w * 0.13f, 0f, dp(100f))
        c.drawRect(0f, 0f, w, h, fieldPaint)
    }

    private fun field(px: Float, py: Float, pool: Float, wide: Float, t: Float, reach: Float) {
        val f = field ?: RuntimeShader(FIELD).also { field = it; fieldPaint.shader = it }
        f.setFloatUniform("uPort", px, py)
        f.setFloatUniform("uPool", dp(pool), wide)
        f.setFloatUniform("uDp", u)
        f.setFloatUniform("uTime", t)
        f.setFloatUniform("uReach", max(1f, reach))
        f.setFloatUniform("uDrops", drops)
    }

    /**
     * The battery as it stands on the always-on display: centred on ([cx], [cy]), [height] px high, with the measured
     * power below it. [born]: 0..1 as it appears.
     */
    fun still(c: Canvas, cx: Float, cy: Float, height: Float, level: Int, watts: Float, born: Float, alpha: Float) {
        u = height / BATTERY
        resting.level = level
        resting.watts = watts
        resting.wattsAt = -10f
        val n = c.saveLayerAlpha(cx - height * 1.4f, cy - height, cx + height * 1.4f, cy + height * 1.6f, (255 * alpha).toInt())
        battery(c, cx, cy, born, 0f, 0f, 1f, 0f, resting, 0f)
        c.restoreToCount(n)
    }

    private val resting = ChargeSetup().apply { mode = RINGS }

    /** The battery alone in the middle, for the kinds that only spread out from the port. */
    private fun middle(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup, at: Float, until: Float) =
        battery(c, w / 2f, h * MIDDLE, Springs.at(t - at, 260f, 0.62f), Springs.at(t - until, 170f, 1f), 0f,
            Springs.at(t - at - 0.1f, 22f, 1f), t - at, s, t)

    /** The status bar's battery, large; [push] squeezes it, [filled] is how much of its charge it already shows. */
    private fun battery(
        c: Canvas, cx: Float, cy: Float, born: Float, gone: Float, push: Float, filled: Float, age: Float,
        s: ChargeSetup, t: Float,
    ) {
        val alpha = clamp(born * 2.2f) * clamp(1f - gone)
        if (alpha <= 0.01f) return
        val bh = dp(BATTERY)
        val m = LoxyBatteryMotion(s.level * clamp(filled), 1f, sheen(age - 1.2f))
        val shown = m.level.roundToInt()
        val bw = battery.measure(LoxyBatteryStyle.PILL, bh, "", true, 1f)
        val z = born * (1f - 0.14f * gone)
        val n = if (alpha < 0.995f) c.saveLayerAlpha(cx - bw, cy - bh * 1.6f, cx + bw, cy + bh * 2f, (255 * alpha).toInt()) else c.save()
        c.save()
        c.translate(cx, cy - dp(5f) * push)
        c.scale(z * (1f + 0.055f * push), z * (1f - 0.055f * push))
        // the contact at its end does not count for the middle
        c.translate(-bh * 0.99f, -bh / 2f)
        battery.draw(c, LoxyBatteryStyle.PILL, bw, bh, shown, "", true, true, false, !s.onLight, false, m)
        c.restore()
        power(c, cx, cy + bh / 2f + dp(30f), t, s, if (s.mode == ENERGY) FIRST + 0.9f + TRAVEL else 1.2f)
        c.restoreToCount(n)
    }

    /** The measured power, once it is known. */
    private fun power(c: Canvas, x: Float, baseline: Float, t: Float, s: ChargeSetup, from: Float = 1.2f) {
        if (s.watts < 0.5f) return
        val a = Springs.at(t - max(from, s.wattsAt), 90f, 1f)
        text.typeface = soft
        text.textSize = dp(17f)
        text.color = LoxyDesign.withAlpha(ink(s), 0.86f * a)
        c.drawText(watts(s), x, baseline + dp(6f) * (1f - a), text)
    }

    private fun ink(s: ChargeSetup) = if (s.onLight) DARK_INK else Color.WHITE

    private fun watts(s: ChargeSetup) = "${s.watts.roundToInt()} W"

    private fun sheen(t: Float): Float {
        if (t <= 0f) return 1f
        val v = Springs.at(t, 14f, 1f)
        return if (v > 0.995f) 1f else v
    }

    // ------------------------------------------------------------------ capsule

    /** The status bar's battery steps out of the bar into a black capsule, with the power beside it. */
    private fun capsule(c: Canvas, w: Float, t: Float, s: ChargeSetup) {
        val open = Springs.at(t, 210f, 0.72f) - Springs.at(t - 2.5f, 190f, 0.92f)
        if (open <= 0.004f) return
        val a = clamp(open)
        val small = dp(s.barHeight)
        val bh = lerp(small, dp(25f), open)
        val bw = battery.measure(LoxyBatteryStyle.PILL, bh, "", true, 1f)
        text.typeface = face
        text.textSize = dp(18f)
        val label = if (s.watts >= 0.5f) watts(s) else ""
        val seen = if (label.isEmpty()) 0f else Springs.at(t - max(0.12f, s.wattsAt), 170f, 0.9f)
        val wide = (text.measureText(label) + dp(13f)) * seen
        val pad = lerp(0f, dp(12f), open)
        val right = w - lerp(dp(s.barEnd), dp(12f), open)
        val y = lerp(dp(s.barMiddle), dp(s.barMiddle + 8f), open)
        val hh = lerp(small, dp(46f), open)
        box.set(right - bw - 2f * pad - wide * a, y - hh / 2f, right, y + hh / 2f)
        shape.rewind()
        LoxySquircle.addRect(shape, box, hh / 2f, LoxySquircle.N_CARD)
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(Color.BLACK, smooth(0f, 0.25f, a))
        c.drawPath(shape, fill)
        c.save()
        c.clipPath(shape)
        if (label.isNotEmpty()) {
            text.color = LoxyDesign.withAlpha(Color.WHITE, clamp(seen) * a)
            text.textAlign = Paint.Align.LEFT
            c.drawText(label, box.left + pad, y + dp(6.4f), text)
            text.textAlign = Paint.Align.CENTER
        }
        c.translate(right - pad - bw, y - bh / 2f)
        val m = LoxyBatteryMotion(s.level * Springs.at(t - 0.1f, 40f, 1f), 1f, sheen(t - 0.9f))
        battery.draw(c, LoxyBatteryStyle.PILL, bw, bh, m.level.roundToInt(), "", true, true, false, true, false, m)
        c.restore()
    }

    /** The island opens out of the camera: the bolt on the left, the charge and its bar on the right. */
    private fun notch(c: Canvas, w: Float, t: Float, s: ChargeSetup) {
        box.set(dp(s.camera.left), dp(s.camera.top), dp(s.camera.right), dp(s.camera.bottom))
        island.draw(c, w, box, s.notch, t, 2.5f, u)
        val seen = island.seen
        if (seen <= 0.01f) return
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(GREEN, seen)
        val r = island.icon
        val bh = r.height() * Springs.at(t - 0.16f, 300f, 0.5f)
        if (bh > 1f) c.drawPath(LoxyBatteryPainter.bolt(r.centerX() - bh * LoxyBatteryPainter.BOLT_ASPECT / 2f, r.centerY() - bh / 2f, bh), fill)
        val v = island.value
        val rise = clamp(Springs.at(t - 0.2f, 40f, 1f))
        text.typeface = face
        text.textSize = dp(14f)
        text.textAlign = Paint.Align.LEFT
        text.color = LoxyDesign.withAlpha(GREEN, seen)
        c.drawText("%" + (s.level * rise).roundToInt(), v.left, v.centerY() - (text.ascent() + text.descent()) / 2f, text)
        // the bar starts where the widest number would end, so it stays while the number counts
        val x = v.left + text.measureText("%" + if (s.level > 99) "100" else "88") + dp(8f)
        text.textAlign = Paint.Align.CENTER
        val bar = dp(5f)
        if (v.right - x < bar * 2f) return
        fill.color = LoxyDesign.withAlpha(GREEN, 0.28f * seen)
        c.drawRoundRect(x, v.centerY() - bar / 2f, v.right, v.centerY() + bar / 2f, bar / 2f, bar / 2f, fill)
        fill.color = LoxyDesign.withAlpha(GREEN, seen)
        c.drawRoundRect(x, v.centerY() - bar / 2f, x + max(bar, (v.right - x) * s.level / 100f * rise), v.centerY() + bar / 2f, bar / 2f, bar / 2f, fill)
    }

    // ------------------------------------------------------------------ liquid in a vessel

    private fun vessel(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup) {
        val born = Springs.at(t, 240f, 0.62f)
        val gone = Springs.at(t - 3.2f, 170f, 1f)
        val alpha = clamp(born * 2f) * clamp(1f - gone)
        if (alpha <= 0.01f) return
        val r = dp(82f) * born * (1f - 0.14f * gone)
        val cx = w / 2f
        val cy = h * MIDDLE
        val rise = Springs.at(t - 0.15f, 13f, 0.80f)
        val level = cy + r - 2f * r * s.level / 100f * rise
        val n = if (alpha < 0.995f) c.saveLayerAlpha(cx - r, cy - r, cx + r, cy + r + dp(60f), (255 * alpha).toInt()) else c.save()
        shape.rewind()
        shape.addCircle(cx, cy, r, Path.Direction.CW)
        fill.shader = null
        fill.color = if (s.onLight) REST_ON_LIGHT else REST
        c.drawPath(shape, fill)
        c.save()
        c.clipPath(shape)
        // poured in, it swings from side to side and comes to rest
        val swing = Springs.push(t - 0.15f, 34f, 0.11f)
        surface(cx - r, cx + r, cy + r, level, r * 0.20f * Springs.push(t - 0.32f, 34f, 0.11f), dp(2.5f), t, 1.3f)
        fill.color = LoxyDesign.withAlpha(TOP, 0.45f)
        c.drawPath(liquid, fill)
        surface(cx - r, cx + r, cy + r, level, r * 0.26f * swing, dp(2.5f), t, 0f)
        paint(level, cy + r)
        c.drawPath(liquid, fill)
        fill.shader = null
        c.restore()
        number(c, "%" + (s.level * clamp(rise)).roundToInt(), cx, cy, dp(50f), ink(s))
        power(c, cx, cy + r + dp(34f), t, s)
        c.restoreToCount(n)
    }

    /** The liquid between [l] and [r]: tilted by [tilt] px, with a small [ripple] running over it. */
    private fun surface(l: Float, r: Float, bottom: Float, y: Float, tilt: Float, ripple: Float, t: Float, phase: Float) {
        liquid.rewind()
        liquid.moveTo(l, bottom)
        val step = max(1f, dp(4f))
        var x = l
        while (true) {
            val q = (x - l) / (r - l)
            val swell = tilt * sin(PI.toFloat() * (q - 0.5f))
            liquid.lineTo(x, y + swell + ripple * sin(q * 7.2f + t * 2.6f + phase) + ripple * 0.5f * sin(q * 12.4f - t * 1.9f + phase))
            if (x >= r) break
            x = min(r, x + step)
        }
        liquid.lineTo(r, bottom)
        liquid.close()
    }

    private fun paint(top: Float, bottom: Float, alpha: Float = 1f) {
        fill.color = Color.BLACK
        fill.shader = LinearGradient(0f, top, 0f, max(top + 1f, bottom), LoxyDesign.withAlpha(TOP, alpha), LoxyDesign.withAlpha(DEEP, alpha), Shader.TileMode.CLAMP)
    }

    /** One colour, wherever the liquid stands: a number cut in two halves is hard to read. */
    private fun number(c: Canvas, s: String, x: Float, cy: Float, size: Float, ink: Int = Color.WHITE) {
        text.typeface = face
        text.textSize = size
        text.color = ink
        c.drawText(s, x, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    // ------------------------------------------------------------------ wave

    /** The screen itself fills up to the charge; the number swims below the surface. */
    private fun wave(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup) {
        val gone = Springs.at(t - 3.1f, 26f, 1f)
        val rise = Springs.at(t, 9f, 0.74f) - gone
        if (rise <= 0.002f) return
        val high = h * (0.10f + 0.52f * s.level / 100f)
        val y = h + dp(20f) - (high + dp(20f)) * rise
        val rough = dp(7f) + dp(20f) * exp(-1.1f * t)
        surface(0f, w, h, y - dp(8f), dp(16f) * Springs.push(t - 0.2f, 12f, 0.12f), rough, t, 2.2f)
        fill.shader = null
        fill.color = LoxyDesign.withAlpha(TOP, 0.42f)
        c.drawPath(liquid, fill)
        surface(0f, w, h, y, dp(24f) * Springs.push(t, 12f, 0.12f), rough * 0.8f, t, 0f)
        paint(y, y + high, 0.94f)
        c.drawPath(liquid, fill)
        fill.shader = null
        if (s.locked) number(c, "%" + (s.level * clamp(rise + gone)).roundToInt(), w / 2f, y + dp(76f), dp(84f))
    }

    // ------------------------------------------------------------------ rings

    /** Three pulses from the port: each opens as a disc and thins out into a line while it runs. */
    private fun rings(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup) {
        val px = w * s.portX
        val py = h * s.portY
        for (i in 0 until 3) {
            val at = t - 0.24f * i
            if (at <= 0f) continue
            val q = Springs.at(at, 7.5f, 1f)
            val hollow = Springs.at(at - 0.16f, 11f, 1f)
            val out = w * (1.02f - 0.17f * i) * q
            val inner = out * hollow
            val a = 0.62f * (1f - smooth(0.55f, 1f, q))
            if (a <= 0.01f || out - inner < 0.5f) continue
            ring.strokeWidth = out - inner
            ring.shader =
                RadialGradient(px, py, out, intArrayOf(LoxyDesign.withAlpha(GREEN, a * 0.10f), LoxyDesign.withAlpha(TOP, a)),
                    floatArrayOf(clamp(inner / out), 1f), Shader.TileMode.CLAMP)
            c.drawCircle(px, py, (out + inner) / 2f, ring)
        }
        ring.shader = null
    }

    // ------------------------------------------------------------------ bolt

    private fun bolt(c: Canvas, w: Float, h: Float, t: Float, s: ChargeSetup) {
        val born = Springs.at(t, 250f, 0.55f)
        val gone = Springs.at(t - 3.2f, 170f, 1f)
        val alpha = clamp(born * 2f) * clamp(1f - gone)
        if (alpha <= 0.01f) return
        val bh = dp(150f) * born * (1f - 0.14f * gone)
        val bw = bh * LoxyBatteryPainter.BOLT_ASPECT
        val cx = w / 2f
        val cy = h * MIDDLE
        val rise = Springs.at(t - 0.18f, 15f, 0.82f)
        val n = if (alpha < 0.995f) c.saveLayerAlpha(cx - bw, cy - bh, cx + bw, cy + bh + dp(30f), (255 * alpha).toInt()) else c.save()
        shape.set(LoxyBatteryPainter.bolt(cx - bw / 2f, cy - bh / 2f, bh))
        fill.shader = null
        fill.color = if (s.onLight) REST_ON_LIGHT else REST
        c.drawPath(shape, fill)
        c.save()
        c.clipPath(shape)
        val y = cy + bh / 2f - bh * s.level / 100f * rise
        surface(cx - bw / 2f, cx + bw / 2f, cy + bh / 2f, y, bh * 0.05f * Springs.push(t - 0.18f, 40f, 0.12f), dp(1.6f), t, 0f)
        paint(y, cy + bh / 2f)
        c.drawPath(liquid, fill)
        fill.shader = null
        c.restore()
        text.typeface = face
        text.textSize = dp(34f)
        text.color = ink(s)
        val base = cy + bh / 2f + dp(48f)
        c.drawText("%" + (s.level * clamp(rise)).roundToInt(), cx, base, text)
        power(c, cx, base + dp(28f), t, s)
        c.restoreToCount(n)
    }

    companion object {
        const val ENERGY = "energy"
        const val CAPSULE = "capsule"

        /** Shown by the island itself; drawn here only for the choice page. */
        const val NOTCH = "notch"
        const val CRYSTAL = "crystal"
        const val LIQUID = "liquid"
        const val WAVE = "wave"
        const val RINGS = "rings"
        const val BOLT = "bolt"
        val MODES = listOf(ENERGY, CAPSULE, CRYSTAL, LIQUID, WAVE, RINGS, BOLT)

        /** [CRYSTAL]: radius of the glass lens that runs over a screen of [h] px [t] seconds after plugging in. */
        fun lens(t: Float, h: Float) = h * 1.30f * Springs.at(t, 6.5f, 1f)

        /** Height of the charge on the screen, and of the battery in dp. */
        private const val MIDDLE = 0.5f
        private const val BATTERY = 66f

        private const val POOL = 46f
        private const val GLOW = 34f
        private const val DROPS = 7
        private const val DROPS_LOCKED = 7
        private const val FIRST = 0.34f
        private const val RISE = 15f

        /** Seconds a drop needs from the pool to the battery's edge. */
        private const val TRAVEL = 0.75f
        private const val BEYOND = 1.22f
        private const val LEAVE = 3.5f
        private val SIZE = floatArrayOf(14f, 8.5f, 12f, 7f, 13f, 9f, 11f)
        private val OFF = floatArrayOf(-4f, 26f, -30f, 14f, -16f, 38f, -8f)
        private val SHARE = floatArrayOf(1f, 0.55f, 0.8f, 0.2f, 0.95f, 0.4f, 0f)

        private val GREEN = Color.rgb(48, 209, 88)
        private val TOP = Color.rgb(66, 216, 102)
        private val DEEP = Color.rgb(14, 138, 64)
        private const val REST = 0x38FFFFFF
        private const val REST_ON_LIGHT = 0x29000000
        private const val DARK_INK = 0xFF1C1C1E.toInt()

        /** One body of liquid: the pool and the drops run into each other. y grows downwards. */
        private const val FIELD =
            """
            uniform float2 uPort;
            uniform float2 uPool;
            uniform float uDp;
            uniform float uTime;
            uniform float uReach;
            uniform float4 uDrops[7];

            float join(float a, float b, float k) {
                float h = max(k - abs(a - b), 0.0) / k;
                return min(a, b) - h * h * k * 0.25;
            }

            float body(float2 p) {
                float x = (p.x - uPort.x) / uPool.y;
                float bell = exp(-x * x);
                float ripple = uDp * 1.6 * bell * (sin(p.x / (uDp * 40.0) + uTime * 2.1) + 0.6 * sin(p.x / (uDp * 23.0) - uTime * 1.6));
                float slope = 2.0 * x * bell * uPool.x / uPool.y;
                float d = (uPort.y + uDp * 9.0 - (uPool.x + uDp * 9.0) * bell + ripple - p.y) / sqrt(1.0 + slope * slope);
                for (int i = 0; i < 7; i++) {
                    float4 o = uDrops[i];
                    if (o.z > 0.0) {
                        // round, drawn out a little by its own speed
                        float2 size = float2(o.z, o.z + min((o.w - o.y) * 0.20, o.z * 0.28));
                        float2 q = (p - float2(o.x, o.y + size.y - size.x)) / size;
                        float n = length(q);
                        d = join(d, n < 0.001 ? -o.z : n * (n - 1.0) / length(q / size), uDp * 18.0);
                    }
                }
                return d;
            }

            half4 main(float2 p) {
                float d = body(p);
                float x = (p.x - uPort.x) / uPool.y;
                float up = clamp((uPort.y - p.y) / uReach, 0.0, 1.0);
                // light, not paint: brightest at its skin, clearer inside the pool and towards the sides
                float skin = exp(min(d, 0.0) / (uDp * 9.0));
                float3 col = mix(float3(0.10, 0.74, 0.35), float3(0.47, 0.97, 0.56), max(skin, sqrt(up)));
                float low = 1.0 - smoothstep(0.0, uDp * 60.0, uPort.y - p.y);
                // the pool's skin glows; a drop keeps its own colour, or it is lost on a light wallpaper
                col = mix(col, float3(0.90, 1.0, 0.91), 0.55 * skin * skin * skin * low);
                col = mix(mix(float3(0.10, 0.74, 0.35), float3(0.27, 0.88, 0.43), up), col, low);
                float solid = mix(1.0, (0.40 + 0.60 * skin) * exp(-0.9 * x * x), low);
                float a = clamp(0.5 - d, 0.0, 1.0) * solid;
                float near = exp(-max(d, 0.0) / (uDp * 10.0));
                float far = exp(-max(d, 0.0) / (uDp * 34.0));
                float glow = (0.26 * near + 0.24 * far) * exp(-0.35 * x * x);
                float3 rgb = col * a + float3(0.19, 0.82, 0.35) * glow * (1.0 - a);
                return half4(half3(rgb), half(a + glow * (1.0 - a)));
            }
            """
    }
}
