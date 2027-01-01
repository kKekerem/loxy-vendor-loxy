/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGround
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxyMaterial
import com.loxy.drawing.pick.PickKit.Companion.clamp
import kotlin.math.roundToInt

/**
 * What the pulled down panel, or the app drawer, lays over the home screen ([LoxyGround], as the panel and the launcher
 * read it): the home screen seen through one of the kinds of glass or through none, and the ground's colour over it.
 */
class GroundScene(private val drawer: Boolean) : ScreenScene(0f) {
    override val stageHeight = 330f
    private val surface = if (drawer) LoxyMaterial.DRAWER else LoxyMaterial.SHADE
    private val key = LoxyGround.key(surface, LoxyGround.KIND)
    private val panel = PanelPainter()
    private val list = DrawerScene()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val q = clamp(p)
        k.behind(c, s) {
            if (q < 1f) ground(it, s, from, k)
            if (q > 0.01f) {
                val n = if (q < 1f) it.saveLayerAlpha(s, (255 * q).roundToInt()) else it.save()
                ground(it, s, to, k)
                it.restoreToCount(n)
            }
        }
        if (drawer) {
            val layout = k.choice(LoxyKeys.DRAWER_LAYOUT, "vertical")
            return list.front(c, s, layout, layout, 1f, 0f, k)
        }
        val look = panel.look(k)
        panel.draw(c, s, look, look, 1f, k, top = 62f)
        k.label(c, k.time, s.left + k.dp(28f), s.top + k.dp(42f), 20f, 600, k.ink, Paint.Align.LEFT)
    }

    internal fun ground(c: Canvas, s: RectF, value: String, k: PickKit) {
        val cam = k.other(key, value)
        val ground = LoxyGround.read(cam, surface)
        val dark = k.theme != LoxyDesign.THEME_LIGHT
        if (!ground.isOpaque) {
            val blur = if (ground.kind == LoxyCam.NONE) 0f else cam.glass(null, ground.kind).blur * k.unit
            if (blur <= 0f || !k.layer(c, s, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)) { home(it, s, k) }) home(c, s, k)
        }
        val own = if (ground.color.isEmpty()) 0 else k.colors(ground.color)
        val color = ground.paint(own, LoxyColors.ramp(dark).groupedBackground, k.accent, dark)
        fill(c, s, LoxyDesign.withAlpha(color, ground.cover), k)
    }

    private fun fill(c: Canvas, s: RectF, color: Int, k: PickKit) {
        if (Color.alpha(color) == 0) return
        k.fill.shader = null
        k.fill.color = color
        c.drawRect(s, k.fill)
    }

    private fun home(c: Canvas, s: RectF, k: PickKit) {
        k.wall(c, s)
        Home.grid(c, s, k)
    }
}

/** The home screen as the user has it, from below its top on and as wide as the place it is given: ground for real glass. */
class HomePiece {
    private val screen = RectF()

    fun draw(c: Canvas, r: RectF, k: PickKit) {
        val u = r.width() / k.screenWidth
        val top = r.top - HIDDEN * u
        screen.set(r.left, top, r.right, top + k.screenHeight * u)
        k.at(u) {
            k.wall(c, screen)
            Home.grid(c, screen, k)
        }
    }

    private companion object {
        /** What of the screen's top is left out, in dp. */
        const val HIDDEN = 44f
    }
}
