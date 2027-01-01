/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import com.loxy.drawing.pick.PickKit.Companion.spring
import kotlin.math.max
import kotlin.math.min

/** The lower half of the home screen: the dock's ground and the names under the icons. */
class HomeBottomScene(private val key: String) : ScreenScene(1f) {
    override val stageHeight = 262f

    // a dock's shape is its ends
    override val cellZoom = if (key == LoxyKeys.DOCK_STYLE) 1.9f else 1f
    private val dock = RectF()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) { k.wall(it, s) }
        val docks = if (key == LoxyKeys.DOCK_STYLE) from to to else k.choice(LoxyKeys.DOCK_STYLE, "none").let { it to it }
        val names = if (key == LoxyKeys.ICON_LABELS) from to to else k.choice(LoxyKeys.ICON_LABELS, "show").let { it to it }
        if (docks.first == docks.second) {
            ground(c, s, docks.first, 1f, k)
        } else {
            ground(c, s, docks.first, 1f - clamp(p), k)
            ground(c, s, docks.second, clamp(p), k)
        }
        val large = if (key == LoxyKeys.ICON_BIG) lerp(if (from == "1") 1f else 0f, if (to == "1") 1f else 0f, p)
            else if (Home.large(k)) 1f else 0f
        val size = Home.iconSize(s, k, large)
        val cw = s.width() / Home.COLUMNS
        val cy = s.bottom - k.dp(92f)
        for (x in 0 until Home.COLUMNS) Home.icon(c, s.left + cw * (x + 0.5f), cy, size, x, k)
        val shown = lerp(if (names.first == "hide") 0f else 1f, if (names.second == "hide") 0f else 1f, clamp(p)) * (1f - clamp(large * 1.6f))
        for (row in 0..1) {
            val y = s.bottom - k.dp(216f + 132f * row)
            for (x in 0 until Home.COLUMNS) {
                val i = (row + 1) * Home.COLUMNS + x
                val cx = s.left + cw * (x + 0.5f)
                Home.icon(c, cx, y, size, i, k)
                name(c, cx, y + size / 2f + k.dp(5f), cw - k.dp(8f), i, names.second == "single" || names.first == "single" && shown < 1f, shown, k)
            }
        }
        Home.bar(c, s, k)
    }

    private fun name(c: Canvas, cx: Float, top: Float, w: Float, i: Int, single: Boolean, alpha: Float, k: PickKit) {
        if (alpha <= 0f || k.icons.isEmpty()) return
        val label = k.icons[i % k.icons.size].label
        val cut = label.indexOf(' ')
        if (single || cut < 0 || k.textWidth(label, Home.LABEL, 500) <= w) {
            Home.label(c, cx, top, w, i, k, alpha)
        } else {
            val ink = LoxyDesign.withAlpha(if (k.wallDark) Color.WHITE else Color.BLACK, alpha)
            k.label(c, label.substring(0, cut), cx, top + k.dp(12f), Home.LABEL, 500, ink, maxWidth = w)
            k.label(c, label.substring(cut + 1), cx, top + k.dp(27f), Home.LABEL, 500, ink, maxWidth = w)
        }
    }

    private fun ground(c: Canvas, s: RectF, style: String, alpha: Float, k: PickKit) {
        if (style == "none" || alpha <= 0.01f) return
        val r = Home.iconSize(s, k) / 2f + k.dp(13f)
        val cy = s.bottom - k.dp(92f)
        val radius: Float
        if (style == "edge") {
            radius = k.dp(LoxyDesign.RADIUS_XL)
            dock.set(s.left, cy - r - k.dp(3f), s.right, s.bottom + radius)
        } else {
            radius = r
            dock.set(s.left + k.dp(9f), cy - r, s.right - k.dp(9f), cy + r)
        }
        k.placed(c, dock, radius, "dock", alpha)
    }
}

/** How many apps the home screen holds: the icons glide to their places in the new grid. */
class HomeGridScene : PhoneScene() {
    override val still = true

    private fun grid(v: String): Pair<Int, Int> {
        val x = v.indexOf('x')
        if (x <= 0) return 4 to 5
        return (v.substring(0, x).toIntOrNull() ?: 4) to (v.substring(x + 1).toIntOrNull() ?: 5)
    }

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, s)
        val (ca, ra) = grid(from)
        val (cb, rb) = grid(to)
        val top = s.top + k.dp(64f)
        val bottom = s.bottom - k.dp(152f)
        val base = Home.iconSize(s, k)
        for (y in 0 until max(ra, rb)) for (x in 0 until max(ca, cb)) {
            val inA = x < ca && y < ra
            val inB = x < cb && y < rb
            if (!inA && !inB) continue
            val a = if (inA && inB) 1f else if (inB) clamp(p) else 1f - clamp(p)
            if (a <= 0.01f) continue
            val cx = lerp(s.width() / ca * (x + 0.5f), s.width() / cb * (x + 0.5f), p)
            val cy = lerp((bottom - top) / ra * (y + 0.5f), (bottom - top) / rb * (y + 0.5f), p)
            val size = lerp(fit(base, s, ca, ra, top, bottom), fit(base, s, cb, rb, top, bottom), p)
            Home.icon(c, s.left + cx, top + cy, size, y * 7 + x + 5, k, a)
        }
        for (x in 0 until max(ca, cb)) {
            val a = if (x < ca && x < cb) 1f else if (x < cb) clamp(p) else 1f - clamp(p)
            val cx = lerp(s.width() / ca * (x + 0.5f), s.width() / cb * (x + 0.5f), p)
            val size = lerp(fit(base, s, ca, ra, top, bottom), fit(base, s, cb, rb, top, bottom), p)
            Home.icon(c, s.left + cx, s.bottom - k.dp(92f), size, x, k, a)
        }
        Home.bar(c, s, k)
    }

    private fun fit(base: Float, s: RectF, cols: Int, rows: Int, top: Float, bottom: Float) =
        min(base, min(s.width() / cols, (bottom - top) / rows) * Home.ROOM)
}

/** The app drawer: a list, pages, or letters; each moves the way it is used. */
class DrawerScene : PhoneScene() {
    override val cycle = 5f
    private val r = RectF()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) {
            k.wall(it, s)
            k.fill.shader = null
            k.fill.color = if (k.theme == LoxyDesign.THEME_LIGHT) 0xC8F4F4F7.toInt() else 0xC8000000.toInt()
            it.drawRect(s, k.fill)
        }
        front(c, s, from, to, p, t, k)
    }

    /** The app drawer without what lies behind it: the search field and the apps. */
    internal fun front(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        r.set(s.left + k.dp(18f), s.top + k.dp(52f), s.right - k.dp(18f), s.top + k.dp(104f))
        k.placed(c, r, k.dp(26f), "arama")
        k.line.strokeWidth = k.dp(2.4f)
        k.line.color = LoxyDesign.withAlpha(k.ink, 0.7f)
        c.drawCircle(r.left + k.dp(28f), r.centerY() - k.dp(1.5f), k.dp(7f), k.line)
        c.drawLine(r.left + k.dp(33f), r.centerY() + k.dp(3.5f), r.left + k.dp(38.5f), r.centerY() + k.dp(9f), k.line)
        val q = clamp(p)
        r.set(s.left, s.top + k.dp(118f), s.right, s.bottom)
        c.save()
        c.clipRect(r)
        if (from != to && q < 1f) layer(c, 1f - clamp(q * 2f)) { list(c, r, from, t, k) }
        layer(c, if (from == to) 1f else clamp(q * 2f - 0.6f)) { list(c, r, to, t, k) }
        c.restore()
        Home.bar(c, s, k, k.theme != LoxyDesign.THEME_LIGHT)
    }

    private inline fun layer(c: Canvas, alpha: Float, draw: () -> Unit) {
        if (alpha <= 0.01f) return
        val n = if (alpha < 1f) c.saveLayerAlpha(null, (255 * alpha).toInt()) else c.save()
        draw()
        c.restoreToCount(n)
    }

    /** One pull and its way back, on the springs a list settles with. */
    private fun pull(t: Float) = spring(t - 0.8f, 40f, 1f) - spring(t - 3f, 40f, 1f)

    private fun list(c: Canvas, a: RectF, style: String, t: Float, k: PickKit) {
        val size = a.width() * 0.165f
        val cw = (a.width() - k.dp(20f)) / 4f
        val row = k.dp(112f)
        val n = k.icons.size
        if (n == 0) return
        fun cell(x: Int, top: Float, i: Int, dx: Float = 0f) {
            val cx = a.left + k.dp(10f) + cw * (x + 0.5f) + dx
            Home.icon(c, cx, top + size / 2f, size, i, k)
            Home.label(c, cx, top + size + k.dp(5f), cw - k.dp(8f), i, k, ink = k.ink)
        }
        when (style) {
            "paged" -> {
                val go = -pull(t) * a.width()
                for (page in 0..1) for (y in 0..4) for (x in 0..3) {
                    cell(x, a.top + k.dp(12f) + row * 1.12f * y, page * 20 + y * 4 + x, go + page * a.width())
                }
                for (d in 0..1) {
                    val on = if (d == 0) 1f - pull(t) else pull(t)
                    k.fill.color = LoxyDesign.withAlpha(k.ink, 0.3f + 0.7f * clamp(on))
                    c.drawCircle(a.centerX() + k.dp(if (d == 0) -9f else 9f), a.bottom - k.dp(48f), k.dp(4.5f), k.fill)
                }
            }
            "alpha" -> {
                var y = a.top - pull(t) * row * 1.6f
                var i = 0
                val order = k.icons.indices.sortedBy { k.icons[it].label.lowercase() }
                while (i < n && y < a.bottom) {
                    val letter = k.icons[order[i]].label.take(1).uppercase()
                    k.label(c, letter, a.left + k.dp(26f), y + k.dp(26f), 17f, 700, k.accent, android.graphics.Paint.Align.LEFT)
                    y += k.dp(38f)
                    var x = 0
                    while (i < n && k.icons[order[i]].label.take(1).uppercase() == letter) {
                        if (x == 4) {
                            x = 0
                            y += row
                        }
                        cell(x++, y, order[i++])
                    }
                    y += row
                }
            }
            else -> {
                val go = -pull(t) * row * 1.6f
                for (y in 0..8) for (x in 0..3) cell(x, a.top + k.dp(12f) + row * y + go, y * 4 + x)
            }
        }
    }
}
