/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.drawing.AndroidBatteryPainter
import com.loxy.drawing.LoxyBatteryMotion
import com.loxy.drawing.LoxyBatteryPainter
import com.loxy.drawing.LoxyBatteryStyle
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import com.loxy.drawing.pick.PickKit.Companion.spring
import kotlin.math.max
import kotlin.math.min

/** The status bar as it stands on this phone: clock, mobile, Wi-Fi and the battery of a style. */
internal class StatusBarDrawing {
    private val loxy = LoxyBatteryPainter()
    private val android = AndroidBatteryPainter()
    private val r = RectF()

    fun batteryWidth(style: String, h: Float, level: Float, charge: Float, k: PickKit): Float =
        if (LoxyBatteryStyle.isCustom(style)) loxy.measure(style, h, "${level.toInt()}%", percent(style, k), charge)
        else android.measure(h, charge)

    fun battery(c: Canvas, x: Float, y: Float, h: Float, style: String, m: LoxyBatteryMotion, plugged: Boolean, dark: Boolean, k: PickKit) {
        c.save()
        c.translate(x, y)
        val level = (m.level + 0.5f).toInt().coerceIn(0, 100)
        if (LoxyBatteryStyle.isCustom(style)) {
            val text = "$level%"
            val pct = percent(style, k)
            loxy.draw(
                c, style, loxy.measure(style, h, text, pct, m.charge), h, level, text, pct, plugged, false, dark, false, m,
            )
        } else {
            android.draw(c, h, m.level, k.flag("status_bar_show_battery_percent", false), m.charge, dark)
        }
        c.restore()
    }

    private fun percent(style: String, k: PickKit) =
        style == LoxyBatteryStyle.TEXT || k.flag(LoxyKeys.SB_BATTERY_PERCENT, true)

    /** The row in the real proportions (24 dp high at [s] = 1); [clock] 0 = left, 0.5 = middle, 1 = right. */
    fun row(
        c: Canvas,
        bar: RectF,
        s: Float,
        k: PickKit,
        clock: Float,
        m: LoxyBatteryMotion,
        plugged: Boolean,
        styles: Array<String>,
        mix: Float,
        signals: Boolean = true,
    ) {
        val u = k.dp(s)
        val cy = bar.centerY()
        val pad = (if (signals) 22f else 14f) * u
        val h = 12.5f * u * size(k)
        val ink = if (k.wallDark) Color.WHITE else Color.BLACK
        val wa = batteryWidth(styles[0], h, m.level, m.charge, k)
        val wb = batteryWidth(styles[1], h, m.level, m.charge, k)
        val time = k.time
        val tw = k.textWidth(time, 14f * s, 600)
        // a clock on the right stands last, after the battery
        val end = bar.right - pad - max(0f, clock * 2f - 1f) * (tw + 7f * u)
        val left = end - lerp(wa, wb, mix)
        for (i in 0..1) {
            val a = if (i == 0) 1f - clamp(mix * 1.6f) else clamp((mix - 0.2f) * 1.6f)
            if (a <= 0.01f) continue
            val z = if (i == 0) 1f else lerp(0.92f, 1f, clamp(mix))
            val x = end - (if (i == 0) wa else wb)
            val n = c.saveLayerAlpha(null, (255 * a).toInt())
            c.scale(z, z, end, cy)
            battery(c, x, cy - h / 2f, h, styles[i], m, plugged, k.wallDark, k)
            c.restoreToCount(n)
        }
        if (signals) {
            val icon = 15f * u
            r.set(left - 5f * u - icon, cy - icon / 2f, left - 5f * u, cy + icon / 2f)
            k.system(c, "ic_wifi_signal_4", r, ink)
            r.offset(-icon - 3f * u, 0f)
            k.system(c, "ic_signal_cellular_4_4_bar", r, ink)
        }
        val x =
            if (clock <= 0.5f) lerp(bar.left + pad, bar.centerX() - tw / 2f, clock * 2f)
            else lerp(bar.centerX() - tw / 2f, bar.right - pad - tw, clock * 2f - 1f)
        k.label(c, time, x, cy + 5f * u, 14f * s, 600, ink, Paint.Align.LEFT)
    }

    companion object {
        /** The battery's size as set (1 = the status bar's own icon height). */
        fun size(k: PickKit) = (k.number(LoxyKeys.SB_BATTERY_SIZE, 100) / 100f).coerceIn(0.8f, 1.4f)

        /** The story of a charge: rest, plugged in, climbing, unplugged. */
        fun story(t: Float, level: Float): LoxyBatteryMotion {
            val on = spring(t - PLUG, 420f, 0.55f) - spring(t - UNPLUG, 420f, 0.62f)
            val sheen = if (t < PLUG) 1f else spring(t - PLUG, 22f, 1f)
            val up = min(100f, level + 14f) - level
            val shown = level + up * (spring(t - CLIMB, 60f, 1f) - spring(t - UNPLUG - 0.2f, 60f, 1f))
            return LoxyBatteryMotion(shown, on, if (sheen > 0.995f) 1f else sheen)
        }

        fun plugged(t: Float) = t in PLUG..UNPLUG

        const val PLUG = 0.7f
        const val CLIMB = 1.7f
        const val UNPLUG = 4.2f
    }
}

/** The wallpaper steps back a little behind what is being chosen. */
internal fun shade(k: PickKit, alpha: Int) = (alpha shl 24) or if (k.wallDark) 0 else 0xFFFFFF

/** Status bar battery: the very painter of the status bar, charging on the stage and on every card. */
class BatteryScene : PickScene() {
    private val bar = StatusBarDrawing()
    private val row = RectF()

    private fun level(k: PickKit) = k.level.toFloat()

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val h = k.dp(25f) * StatusBarDrawing.size(k)
        val m = StatusBarDrawing.story(t, level(k))
        val w = bar.batteryWidth(value, h, m.level, m.charge, k)
        val dark = k.theme != LoxyDesign.THEME_LIGHT
        bar.battery(c, r.centerX() - w / 2f, r.centerY() - h / 2f + k.dp(3f), h, value, m, StatusBarDrawing.plugged(t), dark, k)
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, r)
        k.fill.color = shade(k, 0x26)
        c.drawRect(r, k.fill)
        val u = t % cycle
        val m = StatusBarDrawing.story(u, level(k))
        val on = StatusBarDrawing.plugged(u)
        row.set(r.left, r.top + k.dp(10f), r.right, r.top + k.dp(38f))
        bar.row(c, row, 1f, k, 0f, m, on, arrayOf(from, to), p)
        val h = k.dp(58f) * StatusBarDrawing.size(k)
        val cy = r.centerY() + k.dp(14f)
        for (i in 0..1) {
            val a = if (i == 0) 1f - clamp(p * 3.2f) else clamp((p - 0.12f) * 2f)
            if (a <= 0.01f || (i == 0 && from == to)) continue
            val z = if (i == 0) lerp(1f, 0.96f, clamp(p)) else lerp(0.94f, 1f, clamp(p))
            val style = if (i == 0) from else to
            val w = bar.batteryWidth(style, h, m.level, m.charge, k)
            val n = c.saveLayerAlpha(null, (255 * a).toInt())
            c.scale(z, z, r.centerX(), cy)
            bar.battery(c, r.centerX() - w / 2f, cy - h / 2f, h, style, m, on, k.wallDark, k)
            c.restoreToCount(n)
        }
    }
}

/** Where the clock stands in the status bar: it glides there. */
class ClockPlaceScene : PickScene() {
    private val bar = StatusBarDrawing()
    private val row = RectF()
    private val box = RectF()
    override val stageHeight = 150f
    override val still = true

    private fun place(v: String) = when (v) { "center" -> 0.5f; "right" -> 1f; else -> 0f }

    private fun rest(k: PickKit) = LoxyBatteryMotion.still(k.level, false)

    private fun style(k: PickKit) = k.values(LoxyKeys.SB_BATTERY_STYLE)?.ifEmpty { null } ?: LoxyBatteryStyle.PILL

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        box.set(r.left + k.dp(12f), r.centerY() - k.dp(12f), r.right - k.dp(12f), r.centerY() + k.dp(16f))
        k.clipped(c, box, k.dp(14f)) {
            k.wall(c, box)
            k.fill.color = shade(k, 0x40)
            c.drawRect(box, k.fill)
            val s = style(k)
            bar.row(c, box, 0.62f, k, place(value), rest(k), false, arrayOf(s, s), 1f, signals = false)
        }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, r)
        k.fill.color = shade(k, 0x26)
        c.drawRect(r, k.fill)
        row.set(r.left, r.centerY() - k.dp(20f), r.right, r.centerY() + k.dp(20f))
        val s = style(k)
        bar.row(c, row, 1.25f, k, lerp(place(from), place(to), p), rest(k), false, arrayOf(s, s), 1f)
    }
}
