/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.loxy.common.LoxyKeys
import com.loxy.drawing.power.CrossingPainter
import com.loxy.drawing.power.CrystalPicture

/**
 * Item 317.22: switching off and on again, with the painter the power menu and the first lock screen use. The crystal is
 * the one of this phone's own boot animation.
 */
class CrossingScene : PhoneScene() {
    override val cycle = 8.2f
    private val painter by lazy { CrossingPainter(CrystalPicture.load()) }
    private val locked = LockClockScene()

    override fun pose(value: String) = AWAY + if (value == CrossingPainter.CRYSTAL) 0.17f else 0.27f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val w = s.width()
        val h = s.height()
        val px = w / 1080f
        if (t < AWAY) return home(c, s, k)
        if (t >= BACK + 1.2f) return lock(c, s, k)
        c.save()
        c.translate(s.left, s.top)
        c.clipRect(0f, 0f, w, h)
        val gone = t - AWAY
        when {
            t >= BACK -> {
                c.translate(-s.left, -s.top)
                lock(c, s, k)
                c.translate(s.left, s.top)
                if (to == CrossingPainter.CRYSTAL) painter.opening(c, t - BACK, w, h, k.unit, px)
                else if (to != CrossingPainter.OFF) painter.bright(c, to, t - BACK, w, h, k.unit)
            }
            to == CrossingPainter.OFF -> c.drawColor(Color.BLACK)
            t >= AGAIN -> {
                c.drawColor(Color.BLACK)
                painter.crystal(c, t - AGAIN, w, h, k.unit, px, false, LIT - AGAIN)
            }
            to == CrossingPainter.CRYSTAL && gone < OUT -> {
                val effect = painter.closing(gone, w, h, k.unit, px, false)
                c.translate(-s.left, -s.top)
                if (effect == null || !k.layer(c, s, effect) { home(it, s, k) }) c.drawColor(Color.BLACK)
            }
            else -> {
                if (gone < CrossingPainter.DARK_TIME) {
                    c.translate(-s.left, -s.top)
                    home(c, s, k)
                    c.translate(s.left, s.top)
                } else {
                    c.drawColor(Color.BLACK)
                }
                // from here the shutdown animation has the crystal
                if (gone < OUT) painter.dark(c, to, gone, w, h, k.unit, px, false)
                else painter.crystal(c, gone, w, h, k.unit, px, false, OUT)
            }
        }
        c.restore()
    }

    private fun home(c: Canvas, s: RectF, k: PickKit) {
        k.wall(c, s)
        Home.grid(c, s, k)
    }

    private fun lock(c: Canvas, s: RectF, k: PickKit) {
        k.behind(c, s) { k.wall(it, s) }
        locked.content(c, s, k)
    }

    companion object {
        const val KEY = LoxyKeys.POWER_ANIM
        private const val AWAY = 0.8f
        private const val OUT = 1.9f
        private const val AGAIN = 3.8f
        private const val LIT = 5.2f
        private const val BACK = 6.2f
    }
}
