/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import com.loxy.common.LoxyAodLook
import com.loxy.common.LoxyCanvasLayout
import com.loxy.common.LoxyCanvasRenderer
import com.loxy.common.LoxyClockFace
import com.loxy.common.LoxyNumerals
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import kotlin.math.max
import kotlin.math.min
import org.json.JSONObject

/**
 * Items 311-314: the lock screen's clock. The stage is the lock screen itself around its clock: the same document, the
 * same numerals and glass as on the lock screen; a card shows the same place with another design.
 */
class LockClockScene : PickScene() {
    override val stageHeight = 330f
    override val still = true
    override val lock = true

    private class Face {
        val face = LoxyClockFace()
        val env = LoxyClockFace.Env()
    }

    private val faces = HashMap<String, Face>()
    private val screen = RectF()
    private val box = RectF()
    private val place = RectF()
    private val area = Rect()
    private val rest = LoxyCanvasRenderer()
    private val state = LoxyCanvasRenderer.State()
    private val toScreen = Matrix()

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val b = RectF(r.left + k.dp(9f), r.top + k.dp(1f), r.right - k.dp(9f), r.bottom)
        k.clipped(c, b, k.dp(21f)) {
            screen(c, b, k) { clock -> numerals(c, clock, style(clock, value, true), value, true, 1f, 1f, k) }
        }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) =
        screen(c, r, k) { clock ->
            k.lock?.let {
                state.density = k.density
                state.now = System.currentTimeMillis()
                state.batteryPct = k.level
                rest.draw(c, it, LoxyCanvasLayout.LOCK, area, state)
            }
            val q = clamp(p)
            if (from == to) {
                numerals(c, clock, style(clock, to, false), "on", false, 1f, 1f, k)
            } else {
                numerals(c, clock, style(clock, from, false), "off", false, 1f - 2f * q, 1f, k)
                numerals(c, clock, style(clock, to, false), "on", false, clamp(1.6f * q - 0.6f), lerp(0.95f, 1f, p), k)
            }
        }

    /** The clock and the elements of the lock screen as they are set, on the whole screen [s]; no wallpaper. */
    fun content(c: Canvas, s: RectF, k: PickKit) {
        val w = k.screenWidth * k.density
        val h = k.screenHeight * k.density
        screen.set(0f, 0f, w, h)
        area.set(0, (k.barsTop * k.density).toInt(), w.toInt(), h.toInt())
        val clock = k.lock?.canvas(LoxyCanvasLayout.LOCK)?.firstOrNull { it.type == LoxyCanvasLayout.CLOCK } ?: standard
        LoxyCanvasRenderer.cellRect(clock, area, LoxyCanvasLayout.LOCK, box)
        val n = c.save()
        c.translate(s.left, s.top)
        c.scale(s.width() / w, s.width() / w)
        k.lock?.let {
            state.density = k.density
            state.now = System.currentTimeMillis()
            state.batteryPct = k.level
            rest.draw(c, it, LoxyCanvasLayout.LOCK, area, state)
        }
        numerals(c, clock, LoxyClockFace.Style.fromProps(clock.props), "on", false, 1f, 1f, k)
        c.restoreToCount(n)
    }

    /** Item 317.13: the lock screen on its way to the AOD, or on it. */
    class Night {
        /** loxy_aod_style. */
        var style = LoxyAodLook.LOCK
        /** SystemUI's doze fraction: 0 awake .. 1 asleep. */
        var doze = 0f
        /** How far the elements are on their way to their AOD places, and the clock on its way to its AOD size. */
        var turn = 0f
        /** [LoxyAodLook.FULL]: how far the numerals have grown thin after the wallpaper has gone. */
        var thin = 0f
        var asleep = false
    }

    /** [content] on its way to the AOD: every element goes to its place there, the clock takes the AOD's look. */
    fun content(c: Canvas, s: RectF, k: PickKit, night: Night) {
        val w = k.screenWidth * k.density
        val h = k.screenHeight * k.density
        screen.set(0f, 0f, w, h)
        area.set(0, (k.barsTop * k.density).toInt(), w.toInt(), h.toInt())
        val clock = k.lock?.canvas(LoxyCanvasLayout.LOCK)?.firstOrNull { it.type == LoxyCanvasLayout.CLOCK } ?: standard
        val there = k.lock?.canvas(LoxyCanvasLayout.AOD)?.firstOrNull { it.type == LoxyCanvasLayout.CLOCK } ?: clock
        LoxyCanvasRenderer.cellRect(there, area, LoxyCanvasLayout.AOD, away)
        if (night.style == LoxyAodLook.CENTER) away.offset(0f, h / 2f - away.centerY())
        LoxyCanvasRenderer.cellRect(clock, area, LoxyCanvasLayout.LOCK, box)
        val m = night.turn
        val n = c.save()
        c.translate(s.left, s.top)
        c.scale(s.width() / w, s.width() / w)
        k.lock?.let {
            state.density = k.density
            state.now = System.currentTimeMillis()
            state.batteryPct = k.level
            // "orta" is the clock alone
            if (night.style != LoxyAodLook.CENTER) rest.draw(c, it, area, state, clamp(m))
            else if (m < 0.5f) {
                val l = c.saveLayerAlpha(null, (255 * (1f - 2f * clamp(m))).toInt())
                rest.draw(c, it, LoxyCanvasLayout.LOCK, area, state)
                c.restoreToCount(l)
            }
        }
        val style = LoxyClockFace.Style.fromProps((if (night.asleep) there else clock).props)
        // The canvas travels, not the clock's box: the outline, the glass's mask and the dots are worked out once for
        // their place, and working them out takes the phone several frames.
        val size = lerp(1f, min(away.width() / box.width(), away.height() / box.height()), m)
        way.setScale(size, size, box.centerX(), box.centerY())
        way.postTranslate((away.centerX() - box.centerX()) * m, (away.centerY() - box.centerY()) * m)
        c.concat(way)
        numerals(c, clock, style, "night", false, 1f, lerp(1f, 0.9f, m), k, night)
        c.restoreToCount(n)
    }

    private val away = RectF()
    private val way = Matrix()
    private val back = Matrix()

    /** Puts the screen's own pixels under [draw], with the clock in the middle of [b] when there is room for it. */
    private inline fun screen(c: Canvas, b: RectF, k: PickKit, draw: (LoxyCanvasLayout.Element) -> Unit) {
        val w = k.screenWidth * k.density
        val h = k.screenHeight * k.density
        screen.set(0f, 0f, w, h)
        area.set(0, (k.barsTop * k.density).toInt(), w.toInt(), h.toInt())
        val clock = k.lock?.canvas(LoxyCanvasLayout.LOCK)?.firstOrNull { it.type == LoxyCanvasLayout.CLOCK } ?: standard
        LoxyCanvasRenderer.cellRect(clock, area, LoxyCanvasLayout.LOCK, box)
        val s = b.width() / w
        val seen = b.height() / s
        val top = min(max(0f, box.centerY() - seen / 2f), h - seen)
        val n = c.save()
        c.translate(b.left, b.top)
        c.scale(s, s)
        c.translate(0f, -top)
        k.wall(c, screen)
        draw(clock)
        c.restoreToCount(n)
    }

    /** The clock as it is set; another design comes with the numbers it was drawn for, as choosing it does. */
    private fun style(clock: LoxyCanvasLayout.Element, design: String, card: Boolean): LoxyClockFace.Style {
        val set = LoxyClockFace.Style.fromProps(clock.props)
        val s = if (set.design.id == design) set else {
            val p = JSONObject()
            LoxyClockFace.Style.choose(p, LoxyNumerals.design(design))
            LoxyClockFace.Style.fromProps(p).also {
                it.glass = set.glass
                it.kind = set.kind
                it.color = set.color
                it.size = set.size
                it.hour24 = set.hour24
                it.seconds = set.seconds
            }
        }
        if (card) {
            s.size = 100
            s.seconds = false
        }
        return s
    }

    private fun numerals(c: Canvas, clock: LoxyCanvasLayout.Element, style: LoxyClockFace.Style, slot: String,
            card: Boolean, alpha: Float, scale: Float, k: PickKit, night: Night? = null) {
        if (alpha <= 0.01f) return
        val f = faces.getOrPut(slot) { Face() }
        val e = f.env
        e.density = k.density
        e.system24 = k.hours24
        e.lightWallpaper = !k.wallDark
        e.ink = if (k.wallDark) k.wallInkDark else k.wallInkLight
        e.doze = night?.doze ?: 0f
        e.sleeping = night?.asleep
        e.aodLook = LoxyAodLook.of(night?.style, false)
        e.aodForm = if (night?.style == LoxyAodLook.FULL) night.thin else -1f
        e.screenW = screen.width().toInt()
        e.screenH = screen.height().toInt()
        val w = k.wallpaper
        e.sharpWallpaper = w
        if (w != null) {
            val z = max(screen.width() / w.width, screen.height() / w.height)
            toScreen.setScale(z, z)
            toScreen.postTranslate((screen.width() - w.width * z) / 2f, (screen.height() - w.height * z) / 2f)
            // what is behind the clock stays where it is while the clock travels over it
            if (night != null && way.invert(back)) toScreen.postConcat(back)
            e.sharpToScreen = toScreen
        }
        place.set(box)
        if (card) {
            // small: the numerals take the width of the screen there
            val m = screen.width() * 0.09f
            val h = screen.width() * 0.36f
            place.set(m, box.centerY() - h, screen.width() - m, box.centerY() + h)
        }
        val n = if (alpha < 0.999f) c.saveLayerAlpha(null, (255 * alpha).toInt()) else c.save()
        if (scale != 1f) c.scale(scale, scale, place.centerX(), place.centerY())
        f.face.draw(c, place, System.currentTimeMillis(), style, e, if (card) "center" else clock.align ?: "center")
        c.restoreToCount(n)
    }

    /** A document without a clock shows where the first one would go. */
    private val standard: LoxyCanvasLayout.Element by lazy {
        LoxyCanvasLayout.defaults().canvas(LoxyCanvasLayout.LOCK).first { it.type == LoxyCanvasLayout.CLOCK }
    }
}
