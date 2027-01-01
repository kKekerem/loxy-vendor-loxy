/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyGlassShape
import com.loxy.common.LoxyKeys
import com.loxy.drawing.finger.FingerMotion
import com.loxy.drawing.finger.FingerPainter

/**
 * Item 317.13b: a finger on the back of the phone is known; the lock screen gives way as set, and over it plays the
 * system's own [FingerPainter].
 */
class FingerScene : UnlockScene() {
    private val painter = FingerPainter()
    private val motions = HashMap<String, FingerMotion>()
    private val lens = RectF()

    override fun pose(value: String) = OPEN + when (value) {
        FingerPainter.PRINT -> 0.44f
        FingerPainter.RING -> 0.40f
        FingerPainter.GLASS -> 0.24f
        else -> 0.17f
    }

    override fun effect(to: String, k: PickKit) = k.choice(LoxyKeys.UNLOCK_EFFECT, "akis")

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val since = t - OPEN
        if (to == FingerPainter.GLASS) {
            // the lens has the lock screen and the home screen behind it, not the wallpaper alone
            bare = true
            k.behind(c, s) { super.paint(it, s, from, to, p, t, k) }
            bare = false
        } else {
            super.paint(c, s, from, to, p, t, k)
        }
        if (since <= 0f || to == FingerPainter.OFF) return
        val m = motions.getOrPut(to) { FingerMotion(to) }
        if (m.over(since)) return
        val x = s.left + s.width() * FingerPainter.REAR_X
        val y = s.top + s.height() * FingerPainter.REAR_Y
        if (to == FingerPainter.GLASS) {
            FingerPainter.lens(m, since, x, y, k.unit, lens)
            if (lens.width() > k.dp(2f)) k.glass(c, lens, lens.width() / 2f, LoxyGlassShape.CLEAR)
        }
        c.save()
        c.translate(s.left, s.top)
        painter.draw(c, m, since, x - s.left, y - s.top, s.width(), s.height(), k.unit, k.accent)
        c.restore()
    }
}
