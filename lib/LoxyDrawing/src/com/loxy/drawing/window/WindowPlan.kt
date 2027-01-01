/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.window

import android.graphics.RectF
import com.loxy.common.LoxyKeys
import com.loxy.drawing.Springs.clamp
import com.loxy.drawing.Springs.lerp
import com.loxy.drawing.Springs.smooth
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** One moment of an app opening or closing: the window, its icon, and what lies behind them. */
class WindowFrame {
    /** What is seen of the window, in pixels of the screen. */
    @JvmField val window = RectF()
    @JvmField var radius = 0f
    @JvmField var alpha = 1f

    /**
     * How much the window is still the app's icon: 1 = it is the icon, whose plate fills it and whose picture is as wide as
     * it, 0 = the app's page covers that. With [rides] false the icon stays in its place on the home screen.
     */
    @JvmField var icon = 0f
    @JvmField var rides = true

    /** The home screen: its size around the middle of the screen, how far it is pushed aside, how much of it is seen. */
    @JvmField var home = 1f
    @JvmField var homeX = 0f
    @JvmField var homeY = 0f
    @JvmField var homeAlpha = 1f

    /** Black over the home screen. */
    @JvmField var dim = 0f

    /** Size of the wallpaper around the middle of the screen, never below 1. */
    @JvmField var wall = 1f

    /** How far in front of the home screen the app is, 0..1. */
    @JvmField var front = 0f

    /** Scale of the app's picture ([w] x [h] pixels at rest) that fills [window]. */
    fun scale(w: Float, h: Float) = max(window.width() / w, window.height() / h)

    /**
     * Size of the picture when it has an app icon of [mark] pixels in its middle: the icon on the home screen, [side]
     * pixels wide, and this one are the same size at first, so one icon is seen and not two.
     */
    fun scale(w: Float, h: Float, side: Float, mark: Float): Float {
        val fit = scale(w, h)
        if (!rides || mark <= 0f || w <= side) return fit
        return max(fit, lerp(side / mark, 1f, clamp((window.width() - side) / (w - side))))
    }

    internal fun reset() {
        alpha = 1f
        icon = 0f
        rides = true
        home = 1f
        homeX = 0f
        homeY = 0f
        homeAlpha = 1f
        dim = 0f
        wall = 1f
        front = 0f
    }
}

/**
 * Items 309, 317.1, 317.2, 342: how an app opens out of its icon and goes back into it, fourteen ways each. Everything on the screen
 * comes from one plan, so the window, its icon, the home screen and the wallpaper cannot drift apart, and the choice page
 * shows the very motion the launcher plays.
 */
class WindowPlan(@JvmField val style: Int, private val tuning: WindowTuning, private val opening: Boolean) {
    private val move = if (opening) tuning.move else tuning.move.times(1f, tuning.move.damping - HOMEWARD_MOVE)
    private val size = if (opening) tuning.size else tuning.size.times(1f, tuning.size.damping - HOMEWARD_SIZE)

    @JvmField val x: Curve
    @JvmField val y: Curve
    @JvmField val wide: Curve
    @JvmField val high: Curve
    private val back = Curve(size.stiffness, max(size.damping, 0.9f))

    init {
        when (style) {
            ARC -> {
                x = move.times(0.40f, 1f)
                y = move.times(1.7f, 0.92f)
                wide = size
                high = size.times(0.85f)
            }
            ELASTIC -> {
                x = move.times(1.1f, if (opening) 0.8f else 0.60f)
                y = move.times(1.1f, if (opening) 0.8f else 0.56f)
                wide = size.times(1.15f, 0.62f)
                high = size.times(0.8f, 0.58f)
            }
            DROP -> {
                x = move.times(0.9f)
                y = move
                wide = size.times(0.75f, 0.92f)
                high = size.times(1.7f, 0.95f)
            }
            PLAIN -> {
                x = move.times(1.5f, 1f)
                y = x
                wide = size.times(1.5f, 1f)
                high = wide
            }
            DIVE -> {
                x = move.times(0.85f, 1f)
                y = x
                wide = size.times(0.75f, 1f)
                high = wide
            }
            SHEET, SIDE -> {
                x = move.times(1.05f, max(move.damping, 0.94f))
                y = x
                wide = x
                high = x
            }
            CARD -> {
                x = move.times(1.1f)
                y = x
                wide = size.times(0.95f, if (opening) 1f else size.damping)
                high = wide
            }
            FLOW -> {
                // the edge that has furthest to go runs ahead, the one at the icon comes after it
                x = if (opening) move.times(0.7f) else move.times(1.7f)
                y = x
                wide = if (opening) size.times(1.9f, 0.92f) else size.times(0.8f)
                high = if (opening) size.times(0.62f, 1f) else size.times(0.8f)
            }
            CAPSULE -> {
                x = move.times(1.8f, 1f)
                y = move.times(0.9f)
                wide = size.times(2.4f, 0.9f)
                high = size.times(0.60f, 1f)
            }
            else -> {
                x = move
                y = move
                wide = size.times(1.12f)
                high = size.times(0.86f)
            }
        }
    }

    /** Seconds until nothing moves that could be seen. */
    @JvmField val length = maxOf(x.rest(REST), y.rest(REST), max(wide.rest(REST), high.rest(REST))).coerceIn(0.2f, 1.2f)
    private val endX = x.at(length)
    private val endY = y.at(length)
    private val endWide = wide.at(length)
    private val endHigh = high.at(length)
    private val endBack = back.at(length)

    /** The spring a closing window shrinks with; [shape] makes width and height of it. */
    val sizeSpring get() = size

    /** The window does not come out of its icon. */
    val apart get() = style == CENTRE || style == SHEET || style == SIDE

    /** The app is opening since [t] seconds: from [icon] (its shape has the radius [iconRadius]) to the whole [screen]. */
    fun open(t: Float, icon: RectF, iconRadius: Float, screen: RectF, screenRadius: Float, out: WindowFrame) {
        out.reset()
        val px = if (t >= length) 1f else x.at(t) / endX
        val py = if (t >= length) 1f else y.at(t) / endY
        val pw = if (t >= length) 1f else wide.at(t) / endWide
        val ph = if (t >= length) 1f else high.at(t) / endHigh
        val pb = if (t >= length) 1f else back.at(t) / endBack
        val r = out.window
        val start = (screenRadius + (iconRadius - screenRadius) * tuning.corner) / icon.width()
        val rest = screenRadius / screen.width()
        when (style) {
            SHEET -> {
                r.set(screen)
                r.offset(0f, (1f - py) * screen.height())
                out.radius = screenRadius
                out.rides = false
                out.icon = 1f
                out.homeY = -0.03f * screen.height() * pb
            }
            SIDE -> {
                val from = if (icon.centerX() < screen.centerX()) -1f else 1f
                r.set(screen)
                r.offset(from * (1f - px) * screen.width(), 0f)
                out.radius = screenRadius
                out.rides = false
                out.icon = 1f
                out.homeX = -from * BEHIND * screen.width() * px
            }
            CENTRE -> {
                val side = screen.width() * SEED
                place(r, screen.centerX(), screen.centerY(), grow(side, screen.width(), pw), grow(side, screen.height(), ph))
                out.radius = lerp(side / 2f, screenRadius, clamp(min(pw, ph)))
                out.alpha = smooth(0f, 0.16f, pw)
                out.rides = false
                out.icon = 1f - smooth(0f, 0.3f, pw)
            }
            CARD -> {
                // a small screen right away, and only then a large one
                val w = grow(icon.width(), screen.width(), pw)
                val tall = lerp(icon.height() / icon.width(), screen.height() / screen.width(), smooth(0f, CARD_TILL, pw))
                place(r, lerp(icon.centerX(), screen.centerX(), px), lerp(icon.centerY(), screen.centerY(), py), w, w * tall)
                out.radius = corner(r, start, rest, pw)
                out.icon = 1f - smooth(0.02f, 0.34f, pw)
            }
            FLOW -> {
                val across = ahead(icon.left - screen.left, screen.right - icon.right)
                val down = ahead(icon.top - screen.top, screen.bottom - icon.bottom)
                r.set(edge(icon.left, screen.left, lerp(ph, pw, across)), edge(icon.top, screen.top, lerp(ph, pw, down)),
                    edge(icon.right, screen.right, lerp(pw, ph, across)), edge(icon.bottom, screen.bottom, lerp(pw, ph, down)))
                out.radius = corner(r, start, rest, min(pw, ph))
                out.icon = 1f - smooth(0.05f, 0.36f, pw)
            }
            CAPSULE -> {
                place(r, lerp(icon.centerX(), screen.centerX(), px), lerp(icon.centerY(), screen.centerY(), py),
                    grow(icon.width(), screen.width(), pw), grow(icon.height(), screen.height(), ph))
                out.radius = lerp(min(r.width(), r.height()) / 2f, screenRadius, smooth(0f, 0.7f, ph))
                out.icon = 1f - smooth(0.02f, 0.40f, pw)
            }
            else -> {
                place(r, lerp(icon.centerX(), screen.centerX(), px), lerp(icon.centerY(), screen.centerY(), py),
                    grow(icon.width(), screen.width(), pw), grow(icon.height(), screen.height(), ph))
                out.icon = 1f - smooth(0.06f, 0.38f, max(pw, ph))
                if (style == DROP) {
                    // only the icon is a drop: the page that comes over it is seen from edge to edge
                    val least = r.height() * screen.width() / screen.height() * lerp(DROP_ICON, DROP_PAGE, 1f - out.icon)
                    if (r.width() < least) place(r, r.centerX(), r.centerY(), least, r.height())
                }
                out.radius = corner(r, start, rest, if (style == DROP) pw else min(pw, ph))
                if (style == DIVE) into(icon, screen, r, out)
            }
        }
        round(out)
        behind(pb, out)
        // the icons draw back and give way before the window covers them
        if (style in RECEDES) out.homeAlpha = 1f - smooth(0.10f, 0.85f, pb)
        if (style == SPREAD) spread(icon, screen, pb, out)
    }

    /**
     * The app goes home since [t] seconds: from [from], where the finger left it, into [icon]; [vx], [vy] = the finger's
     * speed in pixels a second.
     */
    fun close(
        t: Float, from: RectF, fromRadius: Float, vx: Float, vy: Float, icon: RectF, iconRadius: Float, screen: RectF, out: WindowFrame,
    ) {
        target(icon, screen, goal)
        val p = min(1f, size.at(t))
        shape(p, both)
        val w = lerp(from.width(), goal.width(), both[0])
        val h = lerp(from.height(), goal.height(), both[1])
        place(out.window, x.from(t, from.centerX(), goal.centerX(), vx), y.from(t, from.centerY(), goal.centerY(), vy), w, h)
        land(p, fromRadius, icon, iconRadius, screen, out)
    }

    private val goal = RectF()
    private val both = FloatArray(2)

    /** Where a closing window goes. */
    fun target(icon: RectF, screen: RectF, out: RectF) {
        when (style) {
            CENTRE -> place(out, screen.centerX(), screen.centerY(), screen.width() * 0.5f, screen.height() * 0.5f)
            SHEET -> {
                out.set(screen)
                out.offset(0f, screen.height() * 1.02f)
            }
            SIDE -> {
                out.set(screen)
                out.offset((if (icon.centerX() < screen.centerX()) -1.02f else 1.02f) * screen.width(), 0f)
            }
            else -> out.set(icon)
        }
    }

    /** How far the width and the height are when the window is [p] of the way: one leads, the other follows. */
    fun shape(p: Float, out: FloatArray) {
        val q = 1f - clamp(p)
        when (style) {
            DROP -> {
                out[1] = clamp(p).pow(1.35f)
                val least = lerp(A_SCREEN, AN_ICON, out[1]) / A_SCREEN * lerp(DROP_PAGE, DROP_ICON, smooth(0.38f, 0.75f, p))
                out[0] = min(1f - q.pow(2.1f), (1f - least) / (1f - AN_ICON))
            }
            CARD -> {
                // it stays a small screen until it is nearly there
                val w = lerp(1f, AN_ICON, 1f - q)
                out[0] = 1f - q
                out[1] = (A_SCREEN - w * lerp(A_SCREEN, 1f, smooth(1f - CARD_TILL, 1f, 1f - q))) / (A_SCREEN - AN_ICON)
            }
            CAPSULE -> {
                out[0] = clamp(p).pow(1.35f)
                out[1] = 1f - q.pow(2.2f)
            }
            PLAIN, DIVE, CENTRE, SHEET, SIDE -> {
                out[0] = 1f - q
                out[1] = 1f - q
            }
            else -> {
                out[0] = 1f - q
                out[1] = 1f - q.pow(1.35f)
            }
        }
    }

    /** What goes with a closing window that is [p] of the way home; its springs have set [WindowFrame.window] already. */
    fun land(p: Float, fromRadius: Float, icon: RectF, iconRadius: Float, screen: RectF, out: WindowFrame) {
        out.reset()
        behind(1f - p, out)
        if (style == SPREAD) spread(icon, screen, 1f - p, out)
        if (!apart) goOn(p, out)
        if (!apart && (style != DIVE || kept != null)) {
            // the home screen is still coming forward, and the icon with it: the window aims at where the icon is now
            val q = clamp(p)
            val near = (out.home - 1f) * q
            out.window.offset((icon.centerX() - screen.centerX()) * near + out.homeX * q, (icon.centerY() - screen.centerY()) * near + out.homeY * q)
        }
        when (style) {
            CENTRE -> {
                out.radius = fromRadius
                out.alpha = 1f - smooth(0.25f, 0.85f, p)
                out.rides = false
            }
            SHEET -> {
                out.radius = fromRadius
                out.rides = false
                out.homeY = -0.03f * screen.height() * (1f - p)
            }
            SIDE -> {
                out.radius = fromRadius
                out.rides = false
                val to = if (icon.centerX() < screen.centerX()) -1f else 1f
                out.homeX = -to * BEHIND * screen.width() * (1f - p)
            }
            CAPSULE -> {
                out.radius = lerp(fromRadius, max(iconRadius, min(out.window.width(), out.window.height()) / 2f), smooth(0.15f, 0.65f, p))
                out.icon = smooth(0.66f, 0.94f, p)
                out.alpha = 1f - smooth(0.84f, 0.99f, p)
            }
            else -> {
                out.radius = lerp(fromRadius, min(out.window.width(), out.window.height()) * iconRadius / icon.width(), clamp(p))
                out.icon = smooth(if (style == DROP) 0.38f else 0.46f, 0.88f, p)
                out.alpha = 1f - smooth(0.88f, 0.99f, p)
                if (style == DIVE && kept == null) into(icon, screen, out.window, out)
            }
        }
        // under the finger only the wallpaper is seen; the home screen comes back once the window is let go
        if (kept != null) out.homeAlpha = 1f else if (style != DIVE) out.homeAlpha = smooth(0f, 0.30f, p)
        if (apart) goOn(p, out)
        round(out)
    }

    private var kept: WindowFrame? = null

    /** The home screen was seen already when the app was let go (the back gesture): it goes on from where [last] shows it. */
    fun carry(last: WindowFrame) {
        kept = WindowFrame().apply {
            home = last.home
            homeX = last.homeX
            homeY = last.homeY
            dim = last.dim
        }
    }

    private fun goOn(p: Float, out: WindowFrame) {
        val from = kept ?: return
        val a = 1f - smooth(0f, 0.75f, p)
        out.home = lerp(out.home, from.home, a)
        out.homeX = lerp(out.homeX, from.homeX, a)
        out.homeY = lerp(out.homeY, from.homeY, a)
        out.dim = lerp(out.dim, from.dim, a)
    }

    /** The home screen, the shade over it and the wallpaper, with the app [q] of the way in front. */
    private fun behind(q: Float, out: WindowFrame) {
        val a = clamp(q)
        out.front = a
        out.wall = lerp(1f, tuning.wall, a)
        when (style) {
            DEPTH -> {
                out.home = lerp(1f, tuning.home * DEEP, a)
                out.dim = 0.5f * a
            }
            ELASTIC -> {
                out.home = lerp(1f, tuning.home, q)
                out.dim = 0.25f * a
            }
            CARD -> {
                out.home = lerp(1f, tuning.home * CARD_HOME, a)
                out.dim = 0.10f * a
            }
            PLAIN -> out.dim = 0.12f * a
            SPREAD -> out.dim = 0.12f * a
            SIDE -> out.dim = 0.35f * a
            DIVE -> Unit
            else -> {
                out.home = lerp(1f, tuning.home, a)
                out.dim = 0.25f * a
            }
        }
    }

    /** The eye flies into the icon: the home screen grows with the window that comes out of it. */
    private fun into(icon: RectF, screen: RectF, w: RectF, out: WindowFrame) {
        val s = max(1f, w.width() / icon.width())
        out.home = s
        out.homeX = w.centerX() - (screen.centerX() + (icon.centerX() - screen.centerX()) * s)
        out.homeY = w.centerY() - (screen.centerY() + (icon.centerY() - screen.centerY()) * s)
        out.homeAlpha = 1f - smooth(1.6f, 3.6f, s)
    }

    /** The app pushes its neighbours aside: the home screen grows around the icon, which stays where it is. */
    private fun spread(icon: RectF, screen: RectF, q: Float, out: WindowFrame) {
        val s = lerp(1f, APART, clamp(q))
        out.home = s
        out.homeX = (icon.centerX() - screen.centerX()) * (1f - s)
        out.homeY = (icon.centerY() - screen.centerY()) * (1f - s)
        out.homeAlpha = 1f - smooth(0.12f, 0.72f, q)
    }

    /** 1 = the edge that goes the way [a] runs ahead, 0 = the other one does, 0.5 = both go alike. */
    private fun ahead(a: Float, b: Float) = smooth(0f, 1f, max(0f, a) / max(1f, max(0f, a) + max(0f, b)))

    /** Corners in proportion to the window: a share [from] of its width like the icon's at first, [to] like the screen's at last. */
    private fun corner(w: RectF, from: Float, to: Float, p: Float) = min(w.width(), w.height()) * lerp(from, to, clamp(p))

    private fun edge(a: Float, b: Float, p: Float) = if (p <= 1f) lerp(a, b, p) else b + (b - a) * (p - 1f) * PAST

    /** From [a] to [b]; what swings past the end shows only as a hint of it. */
    private fun grow(a: Float, b: Float, p: Float) = if (p <= 1f) lerp(a, b, p) else b * (1f + (p - 1f) * PAST)

    private fun place(r: RectF, cx: Float, cy: Float, w: Float, h: Float) = r.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

    private fun round(o: WindowFrame) {
        o.radius = min(o.radius, min(o.window.width(), o.window.height()) / 2f)
    }

    companion object {
        const val ICON = 0
        const val ARC = 1
        const val ELASTIC = 2
        const val DEPTH = 3
        const val CENTRE = 4
        const val SHEET = 5
        const val SIDE = 6
        const val DROP = 7
        const val PLAIN = 8
        const val DIVE = 9
        const val CARD = 10
        const val FLOW = 11
        const val SPREAD = 12
        const val CAPSULE = 13

        /**
         * Item 393: an opening starts this many seconds down its way. On the iPhone the window is 45 % of the screen wide
         * 33 ms after the tap, 62 % after 66 ms and 78 % after 100 ms: this spring, a little later on its way.
         */
        const val AHEAD = 0.028f

        /** Ways of opening behind which the home screen goes back and fades. */
        private val RECEDES = setOf(ICON, ARC, ELASTIC, DEPTH, DROP, CARD, FLOW, CAPSULE)

        private const val REST = 0.003f
        private const val HOMEWARD_MOVE = 0.15f
        private const val HOMEWARD_SIZE = 0.08f
        private const val PAST = 0.35f
        private const val BEHIND = 0.28f
        private const val SEED = 0.34f
        private const val DEEP = 0.85f

        /** Up to here a card grows from square to the shape of the screen. */
        private const val CARD_TILL = 0.42f
        private const val CARD_HOME = 0.94f
        private const val APART = 1.45f

        /** Height of a screen and width of an icon, in widths of a screen: only the pace of a closing card needs them. */
        private const val A_SCREEN = 2.17f
        private const val AN_ICON = 0.17f
        /** How narrow a drop may be next to its height, as a share of the screen's shape: the icon, and the page over it. */
        private const val DROP_ICON = 0.5f
        private const val DROP_PAGE = 0.97f

        /** The way chosen in Loxy UI; [values] reads a setting. */
        @JvmStatic
        fun of(values: (String) -> String?, opening: Boolean): WindowPlan {
            val style = values(if (opening) LoxyKeys.MOTION_APP_OPEN else LoxyKeys.MOTION_APP_CLOSE)?.trim()?.toIntOrNull() ?: ICON
            return WindowPlan(if (style in ICON..CAPSULE) style else ICON, WindowTuning(values), opening)
        }
    }
}
