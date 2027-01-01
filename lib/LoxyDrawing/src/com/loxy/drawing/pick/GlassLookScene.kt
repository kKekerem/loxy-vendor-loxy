/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.parca.ParcaSembol

/**
 * Item 415: what the glass is made of ([malzeme.…] in the glass file), on the things that are glass all day: a notification, two buttons, round
 * buttons and the dock with the phone's own apps, over the user's own wallpaper.
 */
class GlassLookScene : PickScene() {
    override val stageHeight = 342f
    override val still = true
    private val r = RectF()

    private fun things(c: Canvas, s: RectF, k: PickKit) {
        val m = k.dp(16f)
        r.set(s.left + m, s.top + k.dp(18f), s.right - m, s.top + k.dp(18f + NotificationScenes.HEIGHT))
        NotificationScenes.card(c, r, k.dp(NotificationScenes.radius("pixel")), 0, k)
        val row = r.bottom + k.dp(14f)
        val high = k.dp(50f)
        val half = (s.width() - 2f * m - k.dp(12f)) / 2f
        r.set(s.left + m, row, s.left + m + half, row + high)
        k.placed(c, r, high / 2f, "dugme", tint = k.accent or (0xFF shl 24))
        k.label(c, "Seçili", r.centerX(), r.centerY() + k.dp(5.5f), 16f, 600, LoxyColors.onColor(k.accent), Paint.Align.CENTER)
        r.offset(half + k.dp(12f), 0f)
        k.placed(c, r, high / 2f, "dugme")
        k.label(c, "Diğer", r.centerX(), r.centerY() + k.dp(5.5f), 16f, 600, k.ink, Paint.Align.CENTER)
        val round = k.dp(56f)
        val gap = (s.width() - 2f * m - SYMBOLS.size * round) / (SYMBOLS.size - 1)
        val y = row + high + k.dp(14f)
        for ((i, id) in SYMBOLS.withIndex()) {
            val x = s.left + m + i * (round + gap)
            r.set(x, y, x + round, y + round)
            k.placed(c, r, round / 2f, "dugme")
            k.symbol(c, id, r.centerX(), r.centerY(), 25f, k.ink)
        }
        val dock = k.dp(80f)
        r.set(s.left + k.dp(10f), s.bottom - k.dp(12f) - dock, s.right - k.dp(10f), s.bottom - k.dp(12f))
        k.placed(c, r, dock * 0.42f, "dock")
        val n = minOf(4, k.icons.size)
        for (i in 0 until n) {
            val cx = r.left + r.width() * (i + 0.5f) / n
            val icon = k.dp(54f)
            k.icon(c, RectF(cx - icon / 2f, r.centerY() - icon / 2f, cx + icon / 2f, r.centerY() + icon / 2f), i)
        }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val s = RectF(r)
        k.behind(c, s) { k.wall(it, s) }
        val q = PickKit.clamp(p)
        if (from == to || q >= 1f) return within(k, to) { things(c, s, k) }
        within(k, from) { things(c, s, k) }
        if (q <= 0.01f) return
        val n = c.saveLayerAlpha(s, (255 * q).toInt())
        within(k, to) { things(c, s, k) }
        c.restoreToCount(n)
    }

    /** One round button of it. */
    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val s = RectF(r)
        k.behind(c, s) { k.wall(it, s, 1.1f) }
        within(k, value) {
            val d = minOf(s.width(), s.height()) * 0.62f
            this.r.set(s.centerX() - d / 2f, s.centerY() - d / 2f, s.centerX() + d / 2f, s.centerY() + d / 2f)
            k.placed(c, this.r, d / 2f, "dugme")
        }
    }

    private inline fun within(k: PickKit, material: String, draw: () -> Unit) = k.glassed(KEY, material, draw)

    companion object {
        const val KEY = LoxyCam.KEY + "cam.malzeme"
        private val SYMBOLS = intArrayOf(ParcaSembol.WIFI, ParcaSembol.BLUETOOTH, ParcaSembol.FENER, ParcaSembol.ZIL, ParcaSembol.KAMERA)
    }
}
