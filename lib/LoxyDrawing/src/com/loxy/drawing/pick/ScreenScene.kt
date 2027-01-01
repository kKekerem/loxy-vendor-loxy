/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyColorTheme
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.drawing.pick.PickKit.Companion.clamp
import kotlin.math.max
import kotlin.math.min

/**
 * A choice shown on a piece of the phone's own screen, in the screen's proportions: nearly life size on the stage, small
 * on the cards. [anchor] 0 = the top of the screen, 1 = the bottom.
 */
abstract class ScreenScene(private val anchor: Float) : PickScene() {
    private val screen = RectF()
    private val box = RectF()
    override val still = true

    /** How much closer a card looks than the screen's whole width: at its left side then. */
    open val cellZoom = 1f

    /** Draws the screen [s]; [PickKit.dp] is a dp of that screen here. */
    abstract fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit)

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        if (k.bare) return window(c, r, value, value, 1f, t, k, cellZoom)
        box.set(r.left + k.dp(9f), r.top + k.dp(1f), r.right - k.dp(9f), r.bottom)
        k.framed(c, box, k.dp(21f)) { window(c, box, value, value, 1f, t, k, cellZoom) }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) =
        window(c, r, from, to, p, t % cycle, k)

    private fun window(c: Canvas, b: RectF, from: String, to: String, p: Float, t: Float, k: PickKit, zoom: Float = 1f) {
        val u = b.width() / k.screenWidth * zoom
        val h = k.screenHeight * u
        val top = b.top + (b.height() - h) * anchor
        screen.set(b.left, top, b.left + b.width() * zoom, top + h)
        k.windowBottom = b.bottom
        k.at(u) { paint(c, screen, from, to, p, t, k) }
    }
}

/** A choice that needs the whole screen: a small phone on every card, a larger one on the stage. */
abstract class PhoneScene : PickScene() {
    private val screen = RectF()
    private val box = RectF()

    /** Above 0 a card shows the screen's upper left corner, this much closer than its whole width, instead of a phone. */
    open val cellZoom = 0f

    /** Where on the screen such a card begins, in dp. */
    open val cellTop = 0f
    override val stageHeight = 316f

    /** The card is the phone's screen itself, in its own proportions. */
    override val cardWidth get() = if (cellZoom <= 0f) 64f else super.cardWidth
    override val cardHeight get() = if (cellZoom <= 0f) 138f else super.cardHeight

    abstract fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit)

    /** Names the picture of [value] at [t] when nothing in it moves then: it is drawn once and only placed. */
    open fun rest(value: String, t: Float): String? = null

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        if (cellZoom <= 0f && k.bare) {
            // as wide as the card; what is left over of the height hangs out below
            val u = r.width() / k.screenWidth
            screen.set(r.left, r.top, r.right, r.top + k.screenHeight * u)
            return k.at(u) { paint(c, screen, value, value, 1f, t, k) }
        }
        if (cellZoom <= 0f) return phone(c, r.centerX(), r.top + k.dp(3f), r.height() - k.dp(3f), value, value, 1f, t, k)
        if (k.bare) box.set(r) else box.set(r.left + k.dp(9f), r.top + k.dp(1f), r.right - k.dp(9f), r.bottom)
        val u = box.width() / k.screenWidth * cellZoom
        screen.set(box.left, box.top - cellTop * u, box.left + k.screenWidth * u, box.top + (k.screenHeight - cellTop) * u)
        if (k.bare) return k.at(u) { paint(c, screen, value, value, 1f, t, k) }
        k.framed(c, box, k.dp(21f)) { k.at(u) { paint(c, screen, value, value, 1f, t, k) } }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = k.card
        c.drawRect(r, k.fill)
        phone(c, r.centerX(), r.top + k.dp(14f), r.height() - k.dp(28f), from, to, p, t % cycle, k)
    }

    private fun phone(c: Canvas, cx: Float, top: Float, h: Float, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val u = h / k.screenHeight
        val w = k.screenWidth * u
        screen.set(cx - w / 2f, top, cx + w / 2f, top + h)
        val edge = k.dp(1f)
        k.at(u) {
            val radius = k.dp(SCREEN_RADIUS)
            val rest = if (from == to || p == 1f) rest(to, t) else null
            k.framed(c, screen, radius) {
                if (rest == null || !k.still(c, screen, "$to $rest", 1f, { _, _ -> }, { on, at -> paint(on, at, to, to, 1f, t, k) })) {
                    paint(c, screen, from, to, p, t, k)
                }
            }
            k.line.strokeWidth = edge
            k.line.color = LoxyDesign.withAlpha(k.ink, 0.22f)
            c.drawPath(k.outline(screen, radius), k.line)
        }
    }

    companion object {
        const val SCREEN_RADIUS = 46f
    }
}

/** Things of the home screen that several scenes share, in the sizes the launcher gives them. */
internal object Home {
    const val COLUMNS = 4
    const val LABEL = 13f
    private const val ICON = 0.178f
    private val r = RectF()

    /** Whether the icons are the large ones without names (item 347). */
    fun large(k: PickKit) = k.choice(LoxyKeys.ICON_BIG, "0") == "1"

    /** Side of an app icon on [s], as the size setting has it; [large] 0..1 on the way to the large ones. */
    fun iconSize(s: RectF, k: PickKit, large: Float = if (large(k)) 1f else 0f): Float {
        val wanted = k.number(LoxyKeys.ICON_SIZE, LoxyKeys.ICON_USUAL).coerceIn(LoxyKeys.ICON_LEAST, LoxyKeys.ICON_MOST)
        val room = s.width() / COLUMNS * ROOM
        val small = min(s.width() * ICON * wanted / LoxyKeys.ICON_USUAL, room)
        return small + (max(small, min(small * 1.16f, room)) - small) * large
    }

    /** However large the icons are set, two of them never touch: the launcher's own limit (LoxyLauncherSettings). */
    const val ROOM = 0.92f

    fun icon(c: Canvas, cx: Float, cy: Float, size: Float, i: Int, k: PickKit, alpha: Float = 1f) {
        if (k.icons.isEmpty() || alpha <= 0f) return
        r.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        if (LoxyColorTheme.marking()) {
            // only where it is counts (ThemeStage)
            k.fill.shader = null
            k.fill.color = ThemeStage.ICON_MARK
            c.drawPath(k.iconOutline(r), k.fill)
            return
        }
        k.icon(c, r, i % k.icons.size, alpha = alpha)
    }

    /** The name under an icon; [lines] 1 or 2. */
    fun label(c: Canvas, cx: Float, top: Float, width: Float, i: Int, k: PickKit, alpha: Float = 1f, ink: Int = 0) {
        if (k.icons.isEmpty() || alpha <= 0f) return
        val color = if (ink != 0) ink else if (k.wallDark) Color.WHITE else Color.BLACK
        k.label(c, k.icons[i % k.icons.size].label, cx, top + k.dp(LABEL * 0.95f), LABEL, 500,
            LoxyDesign.withAlpha(color, alpha), Paint.Align.CENTER, width)
    }

    fun bar(c: Canvas, s: RectF, k: PickKit, dark: Boolean = k.wallDark) {
        r.set(s.centerX() - k.dp(85f), s.bottom - k.dp(14f), s.centerX() + k.dp(85f), s.bottom - k.dp(8.5f))
        k.body(c, r, k.dp(3f), if (dark) 0xE6FFFFFF.toInt() else 0xCC000000.toInt())
    }

    /** The home screen as set: rows of apps above the dock; the icon of app [away] is in the air. */
    fun grid(c: Canvas, s: RectF, k: PickKit, rows: Int = 5, alpha: Float = 1f, away: Int = -1, named: Boolean = true) {
        if (k.icons.isEmpty()) return
        val names = named && !large(k) && k.choice(LoxyKeys.ICON_LABELS, "show") != "hide"
        val n = c.save()
        if (away >= 0) {
            // its place is left out of the sheet: drawing all the others again for it cost the first frame
            place(s, k, away, at, rows)
            at.inset(-at.width() * 0.05f, -at.height() * 0.05f)
            c.clipOutRect(at)
        }
        if (c.isHardwareAccelerated) k.sheets.still(c, s, "grid$rows$names${iconSize(s, k).toInt()}", alpha) { on, r -> apps(on, r, k, rows, 1f, names) }
        else apps(c, s, k, rows, alpha, names)
        c.restoreToCount(n)
    }

    private fun apps(c: Canvas, s: RectF, k: PickKit, rows: Int, alpha: Float, names: Boolean) {
        val size = iconSize(s, k)
        val cw = s.width() / COLUMNS
        for (i in 0 until (rows + 1) * COLUMNS) {
            place(s, k, i, at, rows)
            icon(c, at.centerX(), at.centerY(), size, i, k, alpha)
            if (names && i >= COLUMNS) label(c, at.centerX(), at.bottom + k.dp(4f), cw - k.dp(8f), i, k, alpha)
        }
    }

    private val at = RectF()

    /** Where the icon of app [i] is: the first [COLUMNS] stand in the dock, the others above it from the top. */
    fun place(s: RectF, k: PickKit, i: Int, out: RectF, rows: Int = 5) {
        val half = iconSize(s, k) / 2f
        val cx = s.left + s.width() / COLUMNS * (i % COLUMNS + 0.5f)
        val top = s.top + k.dp(70f)
        val cy = if (i < COLUMNS) s.bottom - k.dp(92f) else top + (s.bottom - k.dp(150f) - top) / rows * (i / COLUMNS - 1) + half
        out.set(cx - half, cy - half, cx + half, cy + half)
    }

    fun mix(p: Float) = max(0f, min(1f, clamp(p)))
}
