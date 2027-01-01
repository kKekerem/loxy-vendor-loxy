/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxySquircle
import com.loxy.drawing.typing.KeyPress
import com.loxy.drawing.typing.KeyboardLook
import com.loxy.drawing.typing.TypingPainter
import kotlin.math.min

/** The Loxy keyboard with the user's colours and height, typing a word (item 317.18). */
abstract class KeyboardScene : ScreenScene(1f) {
    override val stageHeight = 250f
    override val cycle = 3.4f

    private class Key(val label: String, val function: Boolean) {
        val cell = RectF()
        val plate = RectF()
    }

    private val rows = arrayOf(
        "qwertyuıopğü".map { Key(it.toString(), false) },
        "asdfghjklşi".map { Key(it.toString(), false) },
        listOf(Key(SHIFT, true)) + "zxcvbnmöç".map { Key(it.toString(), false) } + Key(DELETE, true),
        listOf(Key("?123", true), Key(",", false), Key("", false), Key(".", false), Key(ENTER, true)),
    )
    private val panel = RectF()
    private val r = RectF()
    private val press = KeyPress()
    private val painter = TypingPainter()

    abstract fun look(value: String, k: PickKit): KeyboardLook
    abstract fun effect(value: String, k: PickKit): String

    protected fun look(theme: String, bg: String, k: PickKit): KeyboardLook =
        KeyboardLook.of(theme, k.theme, k.accent, bg, k.color("loxy_kb_bg_color"), k.color("loxy_kb_key_color"), k.color("loxy_kb_text_color"),
            k.kind(PLACE) != LoxyCam.NONE)

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val look = look(to, k)
        val effect = effect(to, k)
        lay(s, look.glass, k)
        val typed = TIMES.count { t > it }
        if (look.glass) {
            k.behind(c, s) { app(it, s, typed, k) }
            k.glass(c, panel, k.dp(30f), k.kind(PLACE), 1f, look.tint, dark = look.night, place = PLACE)
        } else {
            app(c, s, typed, k)
            k.fill.shader = null
            k.fill.color = look.ground
            c.drawRect(panel, k.fill)
        }
        for (row in rows) for (key in row) {
            val i = WORD.indexOf(key.label)
            plate(c, key, look, i >= 0 && key.label.isNotEmpty() && t > TIMES[i] && t < TIMES[i] + HELD, k)
        }
        for (row in rows) for (key in row) sign(c, key, look, k)
        // the light first, the risen letters above all of it
        for (kind in arrayOf(TypingPainter.effect(effect), TypingPainter.LIFT)) for (i in WORD.indices) {
            val at = t - TIMES[i]
            if (at < 0f) continue
            val key = find(WORD[i])
            press.key.set(key.plate)
            press.radius = round(key.plate)
            press.touchX = key.plate.centerX() + key.plate.width() * 0.1f
            press.touchY = key.plate.centerY() + key.plate.height() * 0.08f
            press.cap = look.cap
            press.ink = look.ink
            press.label = key.label
            press.size = k.dp(LETTER)
            press.face = k.face(500)
            press.light = k.accent
            press.seed = i + 3
            painter.draw(c, kind, press, at, if (at > HELD) at - HELD else -1f, k.unit)
        }
    }

    private fun find(label: String): Key = rows.firstNotNullOf { row -> row.firstOrNull { it.label == label } }

    private fun round(r: RectF) = min(r.width(), r.height()) * 0.42f

    private fun plate(c: Canvas, key: Key, look: KeyboardLook, down: Boolean, k: PickKit) {
        val color = when {
            key.label == ENTER -> look.action
            key.label.isEmpty() -> look.space
            key.function -> look.function
            else -> if (down) look.keyPressed else look.key
        }
        if (Color.alpha(color) != 0) k.body(c, key.plate, round(key.plate), color, LoxySquircle.N_CARD)
    }

    private fun sign(c: Canvas, key: Key, look: KeyboardLook, k: PickKit) {
        if (key.label.isEmpty()) return
        val ink = if (key.label == ENTER) look.inkOnAction else look.ink
        if (key.function && key.label.length == 1) return picture(c, key.label, key.plate.centerX(), key.plate.centerY(), ink, k)
        val size = if (key.label.length > 1) 14f else LETTER
        k.label(c, key.label, key.plate.centerX(), key.plate.centerY() + k.dp(size * 0.35f), size, 500, ink)
    }

    private val shape = android.graphics.Path()

    /** Shift, delete and enter as the keyboard has them: one even line in a box of 24. */
    private fun picture(c: Canvas, name: String, x: Float, y: Float, ink: Int, k: PickKit) {
        val u = k.dp(1f)
        shape.rewind()
        when (name) {
            SHIFT -> shape.trace(x, y, u, true, 0f, -8f, 8f, 0.6f, 4f, 0.6f, 4f, 7.4f, -4f, 7.4f, -4f, 0.6f, -8f, 0.6f)
            DELETE -> {
                shape.trace(x, y, u, true, -10f, 0f, -4.4f, -6.8f, 9.6f, -6.8f, 9.6f, 6.8f, -4.4f, 6.8f)
                shape.trace(x, y, u, false, -0.4f, -2.6f, 4.8f, 2.6f)
                shape.trace(x, y, u, false, 4.8f, -2.6f, -0.4f, 2.6f)
            }
            else -> {
                shape.trace(x, y, u, false, 8.2f, -5.4f, 8.2f, 1.4f, -8f, 1.4f)
                shape.trace(x, y, u, false, -3.4f, -3.2f, -8f, 1.4f, -3.4f, 6f)
            }
        }
        k.line.strokeWidth = k.dp(1.9f)
        k.line.color = ink
        c.drawPath(shape, k.line)
    }

    private fun android.graphics.Path.trace(x: Float, y: Float, u: Float, close: Boolean, vararg p: Float) {
        moveTo(x + p[0] * u, y + p[1] * u)
        for (i in 2 until p.size step 2) lineTo(x + p[i] * u, y + p[i + 1] * u)
        if (close) close()
    }

    /** What is behind: a conversation (no words of anybody, only lines) and the field with what was typed. */
    private fun app(c: Canvas, s: RectF, typed: Int, k: PickKit) {
        val light = k.theme == LoxyDesign.THEME_LIGHT
        val ramp = LoxyColors.ramp(!light)
        k.fill.shader = null
        k.fill.color = LoxyDesign.BG[k.theme]
        c.drawRect(s, k.fill)
        val field = panel.top - k.dp(52f)
        var y = field - k.dp(22f)
        for ((i, w) in LINES.withIndex()) {
            val mine = i % 2 == 0
            val h = k.dp(38f)
            y -= h + k.dp(8f)
            if (mine) r.set(s.right - k.dp(14f + w), y, s.right - k.dp(14f), y + h) else r.set(s.left + k.dp(14f), y, s.left + k.dp(14f + w), y + h)
            k.body(c, r, h / 2f, if (mine) k.accent else ramp.raised)
        }
        r.set(s.left + k.dp(14f), field, s.right - k.dp(14f), field + k.dp(42f))
        k.body(c, r, k.dp(21f), ramp.cell)
        val ink = if (light) Color.BLACK else Color.WHITE
        val word = WORD.take(typed).joinToString("").replaceFirstChar { it.uppercase() }
        k.label(c, word, r.left + k.dp(18f), r.centerY() + k.dp(6f), 17f, 400, ink, Paint.Align.LEFT)
        val x = r.left + k.dp(19f) + (if (word.isEmpty()) 0f else k.textWidth(word, 17f, 400))
        r.set(x, r.centerY() - k.dp(10f), x + k.dp(2f), r.centerY() + k.dp(10f))
        k.body(c, r, k.dp(1f), k.accent)
    }

    private fun lay(s: RectF, floating: Boolean, k: PickKit) {
        val inset = if (floating) k.dp(6f) else 0f
        val h = k.dp(205.6f) * k.number("loxy_kb_height", 100).coerceIn(60, 140) / 100f
        val bottom = s.bottom - k.dp(26f)
        panel.set(s.left + inset, bottom - h - k.dp(40f), s.right - inset, s.bottom - inset)
        val rh = h / 4f
        val w = s.width()
        var y = bottom - h
        for ((j, row) in rows.withIndex()) {
            var x = s.left + if (j == 1) w * 0.04167f else 0f
            for (key in row) {
                val share = when (key.label) {
                    SHIFT, DELETE -> 0.125f
                    "?123", ENTER -> 0.15f
                    ",", "." -> 0.1f
                    "" -> 0.5f
                    else -> 0.08333f
                }
                key.cell.set(x, y, x + w * share, y + rh)
                key.plate.set(key.cell)
                key.plate.inset(k.dp(3f), k.dp(3f))
                x += w * share
            }
            y += rh
        }
    }

    protected companion object {
        const val SHIFT = "⇧"
        const val DELETE = "⌫"
        const val ENTER = "⏎"
        const val PLACE = "klavye"
        const val LETTER = 21f
        const val HELD = 0.11f
        val WORD = listOf("l", "o", "x", "y")
        val TIMES = floatArrayOf(0.45f, 0.85f, 1.25f, 1.65f)
        val LINES = floatArrayOf(190f, 240f, 130f, 210f, 170f)
    }
}

/** loxy_kb_anim: the light around the letter that rises. */
class TypingScene : KeyboardScene() {
    override fun pose(value: String) = TIMES[2] + 0.12f
    override val still = false
    override fun look(value: String, k: PickKit) =
        look(k.values("loxy_kb_theme") ?: KeyboardLook.AUTO, k.values("loxy_kb_bg") ?: KeyboardLook.BG_THEME, k)
    override fun effect(value: String, k: PickKit) = value
}

/** loxy_kb_theme: the keyboard's colours. */
class KeyboardThemeScene : KeyboardScene() {
    override fun look(value: String, k: PickKit) = look(value, k.values("loxy_kb_bg") ?: KeyboardLook.BG_THEME, k)
    override fun effect(value: String, k: PickKit) = k.values(TypingPainter.KEY) ?: TypingPainter.SPARKS
}

/** loxy_kb_bg: the ground under the keys. */
class KeyboardGroundScene : KeyboardScene() {
    override fun look(value: String, k: PickKit) = look(k.values("loxy_kb_theme") ?: KeyboardLook.AUTO, value, k)
    override fun effect(value: String, k: PickKit) = k.values(TypingPainter.KEY) ?: TypingPainter.SPARKS
}
