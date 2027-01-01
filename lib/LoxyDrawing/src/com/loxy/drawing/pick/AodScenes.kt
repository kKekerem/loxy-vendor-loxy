/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyAodLook
import com.loxy.drawing.Springs
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp

/**
 * Item 317.13: the lock screen falls asleep and wakes again. The user's own lock screen: its clock and elements travel
 * to their always-on places, the clock takes the chosen look, the wallpaper goes or stays dimmed.
 */
class AodScene : PhoneScene() {
    override val cycle = 6.2f
    override val lock = true
    private val content = LockClockScene()
    private val night = LockClockScene.Night()
    private val black = Paint()

    override fun pose(value: String) = if (value == LoxyAodLook.FULL) SLEEP + 1.3f else SLEEP + 3.2f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val down = Springs.smooth(0f, 1f, clamp((t - SLEEP) / TIME))
        val up = Springs.smooth(0f, 1f, clamp((t - WAKE) / RISE))
        night.style = to
        night.asleep = t >= SLEEP && t < WAKE
        night.doze = down * (1f - up)
        night.turn = Springs.at(t - SLEEP, PLACE[0], PLACE[1]) - Springs.at(t - WAKE, PLACE[0], PLACE[1])
        // the phone waits five seconds; the picture does not
        night.thin = clamp(Springs.at(t - SLEEP - FULL, THIN[0], THIN[1])) * (1f - up)
        val dark = when (to) {
            LoxyAodLook.WALLPAPER -> LoxyAodLook.WALLPAPER_DIM
            LoxyAodLook.FULL -> lerp(LoxyAodLook.WALLPAPER_DIM, 1f, night.thin)
            else -> 1f
        } * night.doze
        k.wall(c, s)
        if (dark > 0f) {
            black.color = Color.argb((255 * clamp(dark)).toInt(), 0, 0, 0)
            c.drawRect(s, black)
        }
        content.content(c, s, k, night)
        val cards = 1f - clamp(night.doze * 2f)
        if (cards <= 0f) return
        if (!k.still(c, s, "cards", cards, { on, at -> k.wall(on, at) }, { on, at -> cards(on, at, k) })) {
            val n = if (cards < 0.999f) c.saveLayerAlpha(s, (255 * cards).toInt()) else c.save()
            cards(c, s, k)
            c.restoreToCount(n)
        }
    }

    private fun cards(c: Canvas, s: RectF, k: PickKit) =
        NotificationScenes.stack(c, s, s.top + s.height() * 0.60f, 2, "ios", 1f, k)

    private companion object {
        const val SLEEP = 0.9f
        const val WAKE = 5.2f
        /** Seconds SystemUI takes to doze and to wake. */
        const val TIME = 0.75f
        const val RISE = 0.45f
        const val FULL = 1.9f
        /** LoxyClockView: the glide between the places, and the numerals growing thin. */
        val PLACE = floatArrayOf(420f, 0.82f)
        val THIN = floatArrayOf(60f, 1f)
    }
}
