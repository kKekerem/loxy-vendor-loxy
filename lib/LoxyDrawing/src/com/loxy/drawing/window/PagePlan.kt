/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.window

import android.graphics.RectF
import com.loxy.drawing.Springs.clamp
import com.loxy.drawing.Springs.lerp

/** Where one of two pages lies: how far its middle is from the screen's, how big, how visible and how dark it is. */
class PageFrame {
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var scale = 1f
    @JvmField var alpha = 1f
    @JvmField var dim = 0f

    fun reset() {
        x = 0f
        y = 0f
        scale = 1f
        alpha = 1f
        dim = 0f
    }
}

/**
 * Item 339: one page over another, inside an app or from one app to the next. Coming and going are the same way in both
 * directions, and the way is the mirror of the chosen back gesture ([BackPlan]): what leaves as a card comes as a card.
 */
class PagePlan(style: String?) {
    @JvmField val style = if (style == BackPlan.CARD || style == BackPlan.CENTRE || style == BackPlan.FINGER) style else BackPlan.PAGE

    /** The page goes off at the side of the screen; otherwise it goes in the middle. */
    @JvmField val slides = this.style == BackPlan.PAGE || this.style == BackPlan.CARD

    /**
     * The page on top.
     *
     * @param p 1 = it covers the screen, 0 = it is gone
     * @param way 1 = it comes from the right and goes to the right, -1 = the left
     */
    fun top(p: Float, way: Int, w: Float, out: PageFrame) {
        out.reset()
        val on = clamp(p)
        when (style) {
            BackPlan.PAGE -> out.x = way * w * (1f - on)
            BackPlan.CARD -> {
                out.scale = lerp(CARD, 1f, on)
                out.x = way * w * (1f + CARD) / 2f * (1f - on)
            }
            else -> {
                out.scale = lerp(SMALL, 1f, on)
                out.alpha = clamp(on / SEEN)
            }
        }
    }

    /** The page under it. It always covers the screen, or the page on top covers what it leaves free. */
    fun under(p: Float, way: Int, w: Float, out: PageFrame) {
        out.reset()
        val on = clamp(p)
        out.dim = DIM * on
        when (style) {
            BackPlan.PAGE -> out.x = -way * BEHIND * w * on
            BackPlan.CARD -> {
                // its edge on the page's side stays where it is, the other one goes further out
                out.scale = 1f + DEEP * on
                out.x = -way * DEEP / 2f * w * on
            }
            else -> out.scale = 1f + DEEP * on
        }
    }

    /**
     * How much of a page still lies over the one before it while a finger moves it: a page that slides uncovers the other
     * one as far as it has gone, a card half of the way.
     *
     * @param q the gesture's way, eased; [reach] how much of the screen the finger has crossed; [side] 0 = no finger
     */
    fun share(q: Float, reach: Float, side: Int) = if (side != 0 && style == BackPlan.PAGE) 1f - clamp(reach) else 1f - 0.5f * clamp(q)

    /** Where a page let go at [held] is out of sight. */
    fun gone(held: RectF, screen: RectF, way: Int, margin: Float, out: RectF) {
        val s = if (slides) 1f else SMALLER
        val cx = if (slides) screen.centerX() + way * ((screen.width() + held.width()) / 2f + margin) else held.centerX()
        val w = held.width() * s / 2f
        val h = held.height() * s / 2f
        out.set(cx - w, held.centerY() - h, cx + w, held.centerY() + h)
    }

    /** What is seen of a page [e] of the way from where it was let go to where it is gone. */
    fun leaving(e: Float) = if (slides) 1f else 1f - clamp(e / SEEN)

    companion object {
        /** A page never swings past its place: it would show what is behind it. */
        @JvmStatic
        fun curve(tuning: WindowTuning) = Curve(tuning.move.stiffness * 1.2f, 1f)

        /** How far a page is from its place when it counts as still: less than a pixel on this kind of screen. */
        const val STILL = 0.0008f

        private const val CARD = 0.86f
        private const val SMALL = 0.80f
        private const val SMALLER = 0.86f
        private const val SEEN = 0.35f
        private const val BEHIND = 0.28f
        private const val DEEP = 0.07f
        private const val DIM = 0.32f
    }
}
