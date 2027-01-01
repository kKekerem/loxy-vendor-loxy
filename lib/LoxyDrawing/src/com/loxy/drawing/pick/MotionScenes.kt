/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyKeys
import com.loxy.drawing.LoxyBatteryMotion
import com.loxy.drawing.LoxyBatteryStyle
import com.loxy.drawing.Springs
import com.loxy.drawing.charge.ChargePainter
import com.loxy.drawing.charge.ChargeSetup
import com.loxy.drawing.pick.PickKit.Companion.clamp

/** Items 317.8, 317.9: the charger goes in. What plays is the system's own [ChargePainter], on the phone's own screen. */
class ChargeScene : PhoneScene() {
    override val cycle = 5.6f
    private val painter = ChargePainter()
    private val setup = ChargeSetup()
    private val bar = StatusBarDrawing()
    private val row = RectF()
    private val lens = RectF()
    private val styles = arrayOf(LoxyBatteryStyle.PILL, LoxyBatteryStyle.PILL)

    override fun pose(value: String) = PLUG + 1.1f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val at = t - PLUG
        val radius = if (to == ChargePainter.CRYSTAL && at > 0f) ChargePainter.lens(at, s.height()) else 0f
        if (radius > 1f && radius < s.height() * 1.2f) {
            k.behind(c, s) { back(it, s, at, k) }
            lens.set(s.centerX() - radius, s.bottom - radius, s.centerX() + radius, s.bottom + radius)
            k.glass(c, lens, radius, GLASS_CLEAR, n = 2f)
        } else {
            back(c, s, at, k)
        }
        with(setup) {
            mode = to
            locked = to != ChargePainter.CAPSULE && to != ChargePainter.NOTCH
            onLight = locked && !k.wallDark
            reach = k.number("loxy_charge_height", 35) / 100f
            level = k.level
            barHeight = 12.5f * StatusBarDrawing.size(k)
            barMiddle = BAR / 2f
            camera.set(k.cutout)
            notch = k.cameraOnEdge
        }
        c.save()
        c.translate(s.left, s.top)
        painter.draw(c, s.width(), s.height(), k.unit, at, setup)
        c.restore()
    }

    private fun back(c: Canvas, s: RectF, at: Float, k: PickKit) {
        k.wall(c, s)
        row.set(s.left, s.top, s.right, s.top + k.dp(BAR))
        styles[0] = k.choice(LoxyKeys.SB_BATTERY_STYLE, LoxyBatteryStyle.PILL)
        styles[1] = styles[0]
        val on = Springs.at(at, 420f, 0.55f) - Springs.at(at - UNPLUG, 420f, 0.62f)
        bar.row(c, row, 1f, k, 0f, LoxyBatteryMotion(k.level.toFloat(), on, 1f), clamp(on) > 0.5f, styles, 1f)
        k.camera(c, s)
    }

    private companion object {
        const val PLUG = 0.5f
        const val UNPLUG = 4.4f
        const val BAR = 40f
        const val GLASS_CLEAR = 1
    }
}
