/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.drawing.Springs.clamp
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.Springs.smooth
import com.loxy.drawing.window.WindowFrame
import com.loxy.drawing.window.WindowPlan
import com.loxy.drawing.window.WindowTuning

/**
 * An app is tapped, opens, and a swipe from the bottom sends it home. What moves is the launcher's own [WindowPlan];
 * [opening] says which half of it is being chosen, the other half is the one that is set.
 */
class AppWindowScene(private val opening: Boolean) : PhoneScene() {
    override val cycle = 3.9f
    private val painter = AppWindowPainter()
    private val frame get() = painter.frame
    private val icon = RectF()
    private val held = RectF()
    private var plans = HashMap<Int, WindowPlan>()

    override fun pose(value: String) = if (opening) TAP + 0.13f else LET_GO + 0.13f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val chosen = to.toIntOrNull() ?: WindowPlan.ICON
        val other = k.choice(if (opening) LoxyKeys.MOTION_APP_CLOSE else LoxyKeys.MOTION_APP_OPEN, "0").toIntOrNull() ?: 0
        Home.place(s, k, APP, icon)
        val size = icon.width()
        val corner = k.dp(SCREEN_RADIUS)
        // the finger takes the window by its lower edge and lets go of it on the way up
        val pull = smooth(LIFT, LET_GO + 0.08f, t)
        val scale = lerp(1f, 0.70f, pull)
        val y = s.centerY() - s.height() * 0.06f * pull
        held.set(s.centerX() - s.width() * scale / 2f, y - s.height() * scale / 2f, s.centerX() + s.width() * scale / 2f, y + s.height() * scale / 2f)
        when {
            t < TAP -> return painter.home(c, s, k)
            t < LIFT -> plan(if (opening) chosen else other, true, k).open(t - TAP + WindowPlan.AHEAD, icon, size * AppWindowPainter.ICON_RADIUS, s, corner, frame)
            t < LET_GO -> {
                val plan = plan(if (opening) other else chosen, false, k)
                frame.window.set(held)
                plan.land(0f, corner, icon, size * AppWindowPainter.ICON_RADIUS, s, frame)
            }
            else -> plan(if (opening) other else chosen, false, k)
                .close(t - LET_GO, held, corner, 0f, -s.height() * SPEED, icon, size * AppWindowPainter.ICON_RADIUS, s, frame)
        }
        painter.draw(c, s, APP, icon, k)
        if (t in LIFT - 0.15f..LET_GO + 0.2f) {
            val on = smooth(LIFT - 0.15f, LIFT, t) * (1f - smooth(LET_GO, LET_GO + 0.2f, t))
            k.fill.color = LoxyDesign.withAlpha(Color.WHITE, 0.34f * on)
            c.drawCircle(s.centerX(), lerp(s.bottom - k.dp(12f), s.top + s.height() * 0.60f, pull), k.dp(26f), k.fill)
        }
    }

    private fun plan(style: Int, open: Boolean, k: PickKit): WindowPlan =
        plans.getOrPut(style * 2 + if (open) 1 else 0) { WindowPlan(style, WindowTuning(k.values), open) }

    private companion object {
        const val TAP = 0.45f
        const val LIFT = 1.75f
        const val LET_GO = 2.15f
        const val SPEED = 1.1f
        const val APP = 15
    }
}

/** The home screen with one app's window over it, as a [WindowFrame] says. */
class AppWindowPainter {
    val frame = WindowFrame()

    /** Where the icon of app [app] is on the home screen [s]. */
    fun place(s: RectF, k: PickKit, app: Int, out: RectF) = Home.place(s, k, app, out)

    /** The app whose icon is at [x], [y]; -1 = none. */
    fun hit(s: RectF, k: PickKit, x: Float, y: Float): Int {
        val r = RectF()
        for (i in 0 until 6 * Home.COLUMNS) {
            Home.place(s, k, i, r)
            r.inset(-r.width() * 0.12f, -r.height() * 0.12f)
            if (r.contains(x, y)) return i
        }
        return -1
    }

    /** The home screen at rest. */
    fun home(c: Canvas, s: RectF, k: PickKit) {
        k.wall(c, s, 1f)
        Home.grid(c, s, k)
        Home.bar(c, s, k)
    }

    /**
     * [frame] of the app [app], whose icon belongs at [icon]. [page] draws what the app shows in place of its first page; it
     * gets the middle and the upper edge of the page, its scale and how much is seen of it.
     */
    fun draw(c: Canvas, s: RectF, app: Int, icon: RectF, k: PickKit, page: ((Float, Float, Float, Float) -> Unit)? = null) {
        val f = frame
        k.wall(c, s, f.wall)
        if (f.homeAlpha > 0.01f) {
            c.save()
            c.translate(f.homeX, f.homeY)
            c.scale(f.home, f.home, s.centerX(), s.centerY())
            Home.grid(c, s, k, alpha = f.homeAlpha, away = if (f.rides) app else -1)
            c.restore()
        }
        if (f.dim > 0f) {
            k.fill.shader = null
            k.fill.color = LoxyDesign.withAlpha(Color.BLACK, f.dim)
            c.drawRect(s, k.fill)
        }
        window(c, s, app, icon, k, page)
        if (f.front < 0.5f) Home.bar(c, s, k) else Home.bar(c, s, k, k.theme != LoxyDesign.THEME_LIGHT)
    }

    private val pages = AppPages()
    private val clip = Path()
    private val at = RectF()

    /**
     * The window is the app's icon first: its plate goes on to the window's edges and its picture is as wide as the window.
     * The page lies over it, as wide as the window and held at its upper edge, so there is never an empty sheet.
     */
    private fun window(c: Canvas, s: RectF, app: Int, icon: RectF, k: PickKit, page: ((Float, Float, Float, Float) -> Unit)?) {
        val f = frame
        val w = f.window
        if (w.width() < 1f || !RectF.intersects(w, s)) return
        val cover = if (f.rides) clamp(f.icon) else 0f
        val round = minOf(f.radius, w.width() / 2f, w.height() / 2f)
        if (cover > 0f) {
            val side = minOf(w.width(), w.height())
            val grown = side / icon.width()
            // the resting icon has its own outline; the plate behind it is only for the part the window is larger
            val plate = smooth(1.02f, 1.20f, maxOf(w.width(), w.height()) / icon.width())
            if (plate > 0f) {
                k.fill.shader = null
                k.fill.color = k.plate(app)
                k.fill.alpha = (255 * plate).toInt()
                c.drawRoundRect(w, round, round, k.fill) // parca: açılan pencerenin levhası
                k.fill.alpha = 255
            }
            at.set(w.centerX() - side / 2f, w.centerY() - side / 2f, w.centerX() + side / 2f, w.centerY() + side / 2f)
            if (grown <= 1.02f) Home.icon(c, at.centerX(), at.centerY(), side, app, k) else k.large(c, at, app % maxOf(1, k.icons.size), icon.width())
        }
        val seen = f.alpha * (1f - cover)
        if (seen <= 0.003f) return
        val scale = f.scale(s.width(), s.height())
        val n = c.save()
        // a plain round rectangle: the GPU cuts it by itself, whatever size it has
        clip.rewind()
        clip.addRoundRect(w, round, round, Path.Direction.CW) // parca: pencerenin kesiti
        c.clipPath(clip)
        if (page != null) page(w.centerX(), w.top, scale, seen) else pages.draw(c, s, app, w.centerX(), w.top, scale, seen, k)
        c.restoreToCount(n)
    }

    companion object {
        /** Corner radius of an icon as a share of its size. */
        const val ICON_RADIUS = 0.5f
        const val SCREEN_RADIUS = PhoneScene.SCREEN_RADIUS
    }
}
