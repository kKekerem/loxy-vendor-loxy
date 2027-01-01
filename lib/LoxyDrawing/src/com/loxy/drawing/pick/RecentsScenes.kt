/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.window.RecentsPlan
import kotlin.math.floor
import kotlin.math.round

/** Recents: the launcher's own places of the cards ([RecentsPlan]), two swipes and the way back. */
class RecentsScene : PhoneScene() {
    override val cycle = 5.4f
    override fun pose(value: String) = 3.1f
    private val r = RectF()
    private val a = RecentsPlan()
    private val b = RecentsPlan()
    private val pages = AppPages()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, s)
        k.fill.shader = null
        k.fill.color = 0x59000000
        c.drawRect(s, k.fill)
        val at = 2f + Springs.at(t - 0.7f, 90f, 0.95f) + Springs.at(t - 2f, 90f, 0.95f) - 2f * Springs.at(t - 3.7f, 60f, 1f)
        val w = s.width() * 0.70f
        val h = w * s.height() / s.width() * 0.96f
        for (i in 0 until CARDS) {
            place(a, from, i, at, w, h, k)
            place(b, to, i, at, w, h, k)
            val size = lerp(a.scale, b.scale, p)
            val cx = s.centerX() + lerp(a.x, b.x, p)
            val cy = s.centerY() - k.dp(6f) + lerp(a.y, b.y, p)
            r.set(cx - w * size / 2f, cy - h * size / 2f, cx + w * size / 2f, cy + h * size / 2f)
            if (!RectF.intersects(r, s)) continue
            // the card stays where it is and the canvas moves: its outline is worked out once, not in every frame
            c.save()
            c.translate(round(cx), round(cy))
            c.scale(size, size)
            r.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
            val corner = w * 0.10f
            k.clipped(c, r, corner) { pages.draw(c, s, i, 0f, r.top, w / s.width(), 1f, k) }
            k.line.strokeWidth = k.dp(0.7f) / size
            k.line.color = LoxyDesign.withAlpha(k.ink, 0.16f)
            c.drawPath(k.outline(r, corner), k.line)
            c.restore()
        }
    }

    private fun place(o: RecentsPlan, style: String, i: Int, at: Float, w: Float, h: Float, k: PickKit) {
        val gap = k.dp(16f)
        if (style != RecentsPlan.GRID) return o.place(style, i - at, w, h, gap)
        // two rows, the strip runs sideways
        val column = floor(i / 2f) - at / 2f
        o.scale = 0.60f
        o.x = -0.18f * w + column * (0.60f * w + gap)
        o.y = (if (i % 2 == 0) -0.5f else 0.5f) * (0.60f * h + gap)
    }

    private companion object {
        const val CARDS = 7
    }
}
