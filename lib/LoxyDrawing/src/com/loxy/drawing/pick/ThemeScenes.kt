/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.loxy.common.LoxyDesign
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp

/**
 * The theme, the accent and the colour of the settings' symbols, each on a real page of Settings ([SettingsPages]): the
 * parts, the colours and the names the system itself uses. One choice fades into the next.
 */
class ThemeScene(private val key: String) : ScreenScene(0f) {
    override val stageHeight = 316f
    private val half = Path()

    private fun look(k: PickKit, value: String): SettingsPages.Look {
        val own = k.settings.own()
        return when (key) {
            ACCENT -> own.copy(accent = k.colors(value).let { if (it == 0) k.accent else it or (0xFF shl 24) })
            ICONS -> own.copy(tint = value)
            else -> when (value) {
                "light" -> own.copy(theme = LoxyDesign.THEME_LIGHT)
                "dark" -> own.copy(theme = LoxyDesign.THEME_DARK)
                "extra_dark" -> own.copy(theme = LoxyDesign.THEME_EXTRA_DARK)
                else -> own
            }
        }
    }

    /** The symbols are in the list of Settings, everything else is seen best where the controls are. */
    private val page = if (key == ICONS) SettingsPages.LIST else SettingsPages.COLORED

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val q = clamp(p)
        if (from != to && q < 1f) k.settings.show(c, s, page, look(k, from))
        k.settings.show(c, s, page, look(k, to), if (from == to) 1f else q)
        // by the sun: the other half of the day over the same page, along a soft diagonal
        val sun = if (key != MODE) 0f else lerp(if (from == "solar") 1f else 0f, if (to == "solar") 1f else 0f, q)
        if (sun <= 0.01f) return
        half.rewind()
        half.moveTo(s.left + s.width() * 0.66f, s.top)
        half.lineTo(s.right, s.top)
        half.lineTo(s.right, s.bottom)
        half.lineTo(s.left + s.width() * 0.66f - s.height() * 0.30f, s.bottom)
        half.close()
        val n = c.save()
        c.clipPath(half)
        k.settings.show(c, s, page, look(k, if (k.dark) "light" else "dark"), sun)
        c.restoreToCount(n)
    }

    companion object {
        const val MODE = "loxy_theme_mode"
        const val ACCENT = "loxy_v_accent"
        const val ICONS = SettingsPages.TINT
    }
}

/** The system's typeface: the time of day and the names of the user's own apps in it. */
class FontScene : PickScene() {
    override val stageHeight = 236f
    override val still = true
    private val faces = HashMap<String, Typeface>()

    private fun face(k: PickKit, value: String, weight: Int): Typeface =
        faces.getOrPut("$value/$weight") { Typeface.create(k.fonts(value) ?: Typeface.DEFAULT, weight, false) }

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        k.text.textAlign = Paint.Align.CENTER
        k.text.color = k.ink
        k.text.typeface = face(k, value, 500)
        k.text.textSize = k.dp(34f)
        c.drawText("Aağ", r.centerX(), r.top + r.height() * 0.50f, k.text)
        k.text.typeface = face(k, value, 400)
        k.text.textSize = k.dp(15f)
        k.text.color = k.ink2
        c.drawText(k.time, r.centerX(), r.top + r.height() * 0.76f, k.text)
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = k.card
        c.drawRect(r, k.fill)
        val q = clamp(p)
        if (from == to || q >= 1f) return words(c, r, to, 1f, 0f, k)
        // the old words leave upwards, the new ones come from below; never both at full strength
        words(c, r, from, 1f - clamp(q * 2.2f), -k.dp(16f) * q, k)
        words(c, r, to, clamp(q * 1.8f - 0.8f), k.dp(18f) * (1f - p), k)
    }

    private fun words(c: Canvas, r: RectF, value: String, a: Float, dy: Float, k: PickKit) {
        if (a <= 0.01f) return
        k.text.textAlign = Paint.Align.LEFT
        val x = r.left + k.dp(28f)
        fun line(s: String, y: Float, size: Float, weight: Int, color: Int) {
            k.text.typeface = face(k, value, weight)
            k.text.textSize = k.dp(size)
            val wide = k.text.measureText(s)
            val room = r.width() - k.dp(56f)
            if (wide > room) k.text.textSize *= room / wide
            k.text.color = LoxyDesign.withAlpha(color, a * Color.alpha(color) / 255f)
            c.drawText(s, x, r.top + k.dp(y) + dy, k.text)
        }
        line(k.time, 78f, 58f, 300, k.ink)
        for ((i, name) in k.icons.take(3).map { it.label }.withIndex()) line(name, 122f + 34f * i, 24f - 4f * i, 700 - 150 * i, k.ink)
        line("ABCÇDEFGĞHIİ abcçdefgğhıi 0123456789", 216f, 14f, 400, k.ink2)
    }
}
