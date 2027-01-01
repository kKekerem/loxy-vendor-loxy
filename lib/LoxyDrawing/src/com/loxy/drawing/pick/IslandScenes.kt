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
import com.loxy.drawing.Springs
import com.loxy.drawing.island.IslandBody
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.parca.ParcaSembol
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the island lives (loxy_island_mode): something plays, a second activity splits off, the island opens and closes
 * again. The measures are IslandController's.
 */
class IslandScene : ScreenScene(0f) {
    override val stageHeight = 236f
    override val cycle = 6f
    override fun pose(value: String) = 2.3f
    override val still = false
    private val body = IslandBody()
    private val r = RectF()
    private val side = RectF()
    private val card = RectF()
    private val box = RectF()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val mode = if (to != "auto") to else if (!k.hasCamera) "pill" else if (k.cameraOnEdge) "notch" else "island"
        val n = c.save()
        // the lower strip lives at the other end of the screen
        if (mode == "nowbar" && k.windowBottom > 0f) c.translate(0f, k.windowBottom - s.bottom)
        k.wall(c, s)
        Home.grid(c, s, k)
        if (mode == "nowbar") Home.bar(c, s, k)
        else k.camera(c, s)
        r.setEmpty()
        if (mode != "off" && k.icons.size > 1) island(c, s, mode, t, k)
        if (mode != "nowbar") clock(c, s, k)
        if (mode != "nowbar") k.camera(c, s)
        c.restoreToCount(n)
    }

    /** The status bar's clock makes room for the island (359): it draws aside and is gone before the body reaches it. */
    private fun clock(c: Canvas, s: RectF, k: PickKit) {
        val x = s.left + k.dp(30f)
        val room = if (r.isEmpty) 1f else clamp((r.left - x - k.textWidth(k.time, 14f, 600)) / k.dp(16f))
        if (room <= 0.01f) return
        val ink = LoxyDesign.withAlpha(if (k.wallDark) Color.WHITE else Color.BLACK, room)
        k.label(c, k.time, x - k.dp(10f) * (1f - room), s.top + k.dp(25f), 14f, 600, ink, Paint.Align.LEFT)
    }

    /** What a value does that is sent to [to] at each of the [TIMES]: springs add up. */
    private fun run(t: Float, start: Float, to: FloatArray, open: FloatArray): Float {
        var v = start
        var last = start
        for (i in to.indices) {
            val spring = if (to[i] >= last) open else IslandBody.CLOSE
            v += (to[i] - last) * Springs.at(t - TIMES[i], spring[0], spring[1])
            last = to[i]
        }
        return v
    }

    private fun island(c: Canvas, s: RectF, mode: String, t: Float, k: PickKit) {
        val holds = mode == "notch" || mode == "island"
        val cut = k.cameraRect(s, box)
        val gap = if (holds && k.hasCamera) cut.width() + k.dp(12f) else 0f
        val bare = if (gap > 0f) cut.width() * 0.7f else 0f
        val low = when {
            mode == "notch" -> max(cut.bottom - s.top, k.dp(32f))
            mode == "island" && k.hasCamera -> max(k.dp(32f), cut.height() + k.dp(10f))
            else -> k.dp(32f)
        }
        val compact = if (gap > 0f) gap + k.dp(140f) else k.dp(172f)
        val full = s.width() - k.dp(if (mode == "notch") 52f else 20f)
        val head = if (mode == "notch") cut.bottom - s.top + k.dp(4f) else k.dp(12f)
        val tall = head + k.dp(118f)
        val w = run(t, bare, floatArrayOf(compact, full, compact, bare), IslandBody.WIDEN)
        val h = run(t, if (holds) low * 0.72f else 0f, floatArrayOf(low, tall, low, if (holds) low * 0.72f else 0f), IslandBody.DEEPEN)
        if (w < 2f || h < 2f) return
        val open = clamp((h - low) / (tall - low))
        val top = when {
            mode == "notch" -> s.top
            mode == "nowbar" -> s.bottom - k.dp(30f) - h
            mode == "island" && k.hasCamera -> max(s.top + k.dp(2f), cut.centerY() - low / 2f) + (if (h < low) (low - h) / 2f else 0f)
            else -> s.top + k.dp(6f)
        }
        r.set(s.centerX() - w / 2f, top, s.centerX() + w / 2f, top + h)
        // the second activity
        val apart = Springs.at(t - SPLITS, IslandBody.SPLIT[0], IslandBody.SPLIT[1]) - Springs.at(t - TIMES[1] + 0.05f, 420f, 1f)
        val neck = IslandBody.split(side, r, apart, low, k.dp(6f), false)
        val n = c.save()
        c.translate(0f, s.top)
        r.offset(0f, -s.top)
        side.offset(0f, -s.top)
        val radius = IslandBody.corner(h, mode == "notch", k.dp(34f))
        body.draw(c, r, radius, if (mode == "notch") k.dp(IslandBody.SHOULDERS) else 0f, side, neck, 0.1f + 0.12f * open, k.unit)
        val seen = Springs.smooth(0.72f, 0.98f, (w - bare) / max(1f, compact - bare))
        large(c, Springs.smooth(0.12f, 0.6f, open), clamp(w / full), head, t, k)
        both(c, seen, open, low, head, t, k)
        val on = Springs.smooth(0.4f, 0.85f, apart)
        if (on > 0.01f) Home.icon(c, side.centerX(), side.centerY(), side.width() * 0.68f, 6, k, on)
        c.restoreToCount(n)
    }

    /**
     * The app and its sound are the same two things in both sizes: from the two sides of the camera they travel to
     * their place in the open island, with the body, and back.
     */
    private fun both(c: Canvas, on: Float, open: Float, h: Float, head: Float, t: Float, k: PickKit) {
        if (on <= 0.01f) return
        val n = c.save()
        c.clipRect(r)
        val o = Springs.smooth(0f, 1f, open)
        val pad = k.dp(20f)
        val d = k.dp(46f)
        val y = PickKit.lerp(min(r.centerY(), r.top + h / 2f), r.top + head + d / 2f, o)
        Home.icon(c, r.left + PickKit.lerp(h * 0.6f, pad + d / 2f, o), y, PickKit.lerp(h * 0.64f, d, o), 4, k, on)
        sound(c, r.right - PickKit.lerp(h * 0.62f, pad + k.dp(10f), o), y, PickKit.lerp(h * 0.42f, k.dp(20f), o), on, t, k)
        c.restoreToCount(n)
    }

    private fun sound(c: Canvas, cx: Float, cy: Float, size: Float, on: Float, t: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(LoxyDesign.tint(k.icons[4].color, Color.WHITE, 0.35f), on)
        val w = size / 7f
        for (i in 0 until 4) {
            val v = 0.36f + 0.32f * (1f + sin(t * (7.1f + 1.7f * i) + i * 1.9f))
            val x = cx + (i - 1.5f) * w * 2f
            c.drawRoundRect(x - w / 2f, cy - size * v / 2f, x + w / 2f, cy + size * v / 2f, w / 2f, w / 2f, k.fill) // parca: ses dalgası
        }
    }

    /** Open: the app's lines as bars, how far it is and its three buttons. They grow with the body ([size], 0..1). */
    private fun large(c: Canvas, on: Float, size: Float, head: Float, t: Float, k: PickKit) {
        if (on <= 0.01f) return
        val n = c.save()
        c.clipRect(r)
        val z = max(0.7f, size)
        c.scale(z, z, r.centerX(), r.top)
        val pad = k.dp(20f)
        val y = r.top + head
        val d = k.dp(46f)
        val x = r.left + pad + d + k.dp(12f)
        k.label(c, k.icons[4].label, x, y + k.dp(20f), 15f, 600, LoxyDesign.withAlpha(Color.WHITE, on), Paint.Align.LEFT, k.dp(150f))
        bar(c, x, y + k.dp(30f), x + k.dp(96f), k.dp(8f), 0.32f * on, k)
        val at = y + d + k.dp(14f)
        val end = r.right - pad
        bar(c, r.left + pad, at, end, k.dp(6f), 0.26f * on, k)
        bar(c, r.left + pad, at, PickKit.lerp(r.left + pad, end, 0.3f + 0.012f * t), k.dp(6f), on, k)
        val cy = at + k.dp(32f)
        val cx = r.centerX()
        val white = LoxyDesign.withAlpha(Color.WHITE, on)
        k.symbol(c, ParcaSembol.GERI_SAR, cx - k.dp(64f), cy, 26f, white)
        k.symbol(c, ParcaSembol.DURAKLAT, cx, cy, 30f, white)
        k.symbol(c, ParcaSembol.ILERI, cx + k.dp(64f), cy, 26f, white)
        c.restoreToCount(n)
    }

    private fun bar(c: Canvas, x0: Float, y: Float, x1: Float, h: Float, on: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(Color.WHITE, on)
        card.set(x0, y, max(x0 + h, x1), y + h)
        c.drawRoundRect(card, h / 2f, h / 2f, k.fill) // parca: yazının yeri
    }

    private companion object {
        /** When it appears, opens, closes and goes. */
        val TIMES = floatArrayOf(0.35f, 2.5f, 4.5f, 5.4f)
        const val SPLITS = 1.35f
    }
}
