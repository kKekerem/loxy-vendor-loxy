/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.animation.PathInterpolator
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.Springs.smooth
import com.loxy.drawing.window.BackPlan
import com.loxy.drawing.window.Curve
import com.loxy.drawing.window.PageFrame
import com.loxy.drawing.window.PagePlan
import com.loxy.drawing.window.WindowFrame
import com.loxy.drawing.window.WindowPlan
import com.loxy.drawing.window.WindowTuning
import kotlin.math.round

/**
 * The back gesture, the way it looks everywhere: an entry of an app's page is tapped and its own page comes ([PagePlan]); a
 * finger from the left side takes it back ([BackPlan]) to the page before; the next one takes the app home the way that is
 * set for closing, and it opens again.
 */
class BackScene : PhoneScene() {
    override val cycle = 8f
    private val painter = AppWindowPainter()
    private val pages = PagePainter()
    private val icon = RectF()
    private val held = RectF()
    private val out = RectF()
    private val at = WindowFrame()
    private val over = PageFrame()
    private val under = PageFrame()
    private val plans = HashMap<String, BackPlan>()
    private val changes = HashMap<String, PagePlan>()
    private var home: WindowPlan? = null
    private var open: WindowPlan? = null
    private var curve: Curve? = null

    override fun pose(value: String) = APART + LET_GO - 0.05f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        if (t < APART) inApp(c, s, to, t, k) else toHome(c, s, to, t - APART, k)
    }

    /** How far the finger has come [t] seconds after it touched the screen, as a share of the screen's width. */
    private fun finger(t: Float) = smooth(0f, SWIPE + 0.25f, t.coerceAtMost(SWIPE)) / smooth(0f, SWIPE + 0.25f, SWIPE)

    private fun spring(k: PickKit) = curve ?: PagePlan.curve(WindowTuning(k.values)).also { curve = it }

    private fun back(style: String, k: PickKit) = plans.getOrPut(style) { BackPlan(style, WindowTuning(k.values)) }

    /** From the list to the page behind an entry, and back with a finger. */
    private fun inApp(c: Canvas, s: RectF, style: String, t: Float, k: PickKit) {
        val change = changes.getOrPut(style) { PagePlan(style) }
        val corner = k.dp(SCREEN_RADIUS)
        k.fill.shader = null
        k.fill.color = Color.BLACK
        c.drawRect(s, k.fill)
        val f = finger(t - TAKE)
        val dx = WAY * s.width() * f
        val dy = 0.05f * s.height() * f
        var seen = 1f
        var share = 0f
        when {
            t < TAP -> Unit
            t < TAKE -> {
                val e = spring(k).at(t - TAP)
                change.top(e, 1, s.width(), over)
                seen = over.alpha
                share = e
                val w = s.width() * over.scale
                val h = s.height() * over.scale
                out.set(s.centerX() + over.x - w / 2f, s.centerY() + over.y - h / 2f, s.centerX() + over.x + w / 2f, s.centerY() + over.y + h / 2f)
            }
            else -> {
                val reach = dx / s.width()
                val q = EASE.getInterpolation(reach)
                back(style, k).at(q, reach, 1, dx, dy, s, corner, k.unit, at)
                out.set(at.window)
                share = change.share(q, reach, 1)
                if (t > TAKE + SWIPE) {
                    held.set(out)
                    change.gone(held, s, 1, k.dp(8f), out)
                    val room = out.centerX() - held.centerX()
                    val e = spring(k).from(t - TAKE - SWIPE, 0f, 1f, if (room > 1f) SPEED * s.width() / room else 0f).coerceIn(0f, 1f)
                    seen = change.leaving(e)
                    share *= 1f - e
                    out.set(lerp(held.left, out.left, e), lerp(held.top, out.top, e), lerp(held.right, out.right, e), lerp(held.bottom, out.bottom, e))
                }
            }
        }
        change.under(share, 1, s.width(), under)
        pages.draw(c, s, 0, s.centerX() + under.x, s.centerY() + under.y, under.scale, 1f, k)
        if (under.dim > 0.003f) {
            k.fill.color = LoxyDesign.withAlpha(Color.BLACK, under.dim)
            c.drawRect(s, k.fill)
        }
        if (share > 0f && out.left < s.right) pages.draw(c, s, 1, out.centerX(), out.centerY(), out.width() / s.width(), seen, k)
        Home.bar(c, s, k, k.theme != LoxyDesign.THEME_LIGHT)
        val tap = smooth(TAP - 0.18f, TAP - 0.04f, t) * (1f - smooth(TAP, TAP + 0.18f, t))
        if (tap > 0f) dot(c, s.left + 0.42f * s.width(), s.top + k.settings.entry(s.width()), tap, k)
        val on = smooth(TAKE - 0.15f, TAKE, t) * (1f - smooth(TAKE + SWIPE, TAKE + SWIPE + 0.2f, t))
        if (on > 0f) dot(c, s.left + k.dp(10f) + dx, s.top + s.height() * 0.56f + dy, on, k)
    }

    /** From the app to the home screen. */
    private fun toHome(c: Canvas, s: RectF, style: String, t: Float, k: PickKit) {
        val f = painter.frame
        val corner = k.dp(SCREEN_RADIUS)
        Home.place(s, k, APP, icon)
        val round = icon.width() * AppWindowPainter.ICON_RADIUS
        val far = finger(t)
        val dx = WAY * s.width() * far
        val dy = 0.05f * s.height() * far
        if (t >= BACK) {
            val plan = open ?: WindowPlan.of(k.values, true).also { open = it }
            plan.open(t - BACK, icon, round, s, corner, f)
        } else {
            val reach = dx / s.width()
            back(style, k).at(EASE.getInterpolation(reach), reach, 1, dx, dy, s, corner, k.unit, f)
            if (t > SWIPE) {
                held.set(f.window)
                val close = home ?: WindowPlan.of(k.values, false).also { home = it }
                close.carry(f)
                close.close(t - SWIPE, held, f.radius, SPEED * s.width(), 0f, icon, round, s, f)
            }
        }
        painter.draw(c, s, APP, icon, k) { x, top, scale, seen -> pages.draw(c, s, 0, x, top + s.height() * scale / 2f, scale, seen, k) }
        val on = smooth(-0.15f, 0f, t) * (1f - smooth(SWIPE, SWIPE + 0.2f, t))
        if (on > 0f) dot(c, s.left + k.dp(10f) + dx, s.top + s.height() * 0.56f + dy, on, k)
    }

    private fun dot(c: Canvas, x: Float, y: Float, on: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = if (k.theme == LoxyDesign.THEME_LIGHT) LoxyDesign.withAlpha(Color.BLACK, 0.22f * on) else LoxyDesign.withAlpha(Color.WHITE, 0.34f * on)
        c.drawCircle(x, y, k.dp(26f), k.fill)
    }

    private companion object {
        /** In the app: the entry is tapped, the finger comes for the new page. */
        const val TAP = 0.6f
        const val TAKE = 1.95f
        /** The finger's way until it lets go. */
        const val SWIPE = 0.95f
        /** When the app's own way home begins. */
        const val APART = 4f
        const val LET_GO = SWIPE
        const val BACK = 2.75f
        const val WAY = 0.62f
        const val SPEED = 0.5f
        const val APP = 14

        /** The launcher's Interpolators.BACK_GESTURE. */
        val EASE = PathInterpolator(0.1f, 0.1f, 0f, 1f)
    }
}

/** Two pages of Settings ([SettingsPages]): the list, and the page behind its row "Ekran". */
internal class PagePainter {
    private val r = RectF()

    /** Page [n], [scale] times the size of the screen [s], with its middle at [cx], [cy]. */
    fun draw(c: Canvas, s: RectF, n: Int, cx: Float, cy: Float, scale: Float, alpha: Float, k: PickKit) {
        if (alpha <= 0.003f || scale <= 0f) return
        c.save()
        c.translate(round(cx), round(cy))
        c.scale(scale, scale)
        r.set(-s.width() / 2f, -s.height() / 2f, s.width() / 2f, s.height() / 2f)
        k.settings.show(c, r, n, k.settings.own(), alpha, k.dp(PhoneScene.SCREEN_RADIUS))
        c.restore()
    }
}
