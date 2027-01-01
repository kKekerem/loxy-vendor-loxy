/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.typing

import android.graphics.Color
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign

/**
 * The colours of the Loxy keyboard for a theme and the user's own colours; the keyboard and the choice pages share them.
 *
 * Glass is not a theme but how the keyboard is made (item 322): on glass the letters lie on the glass itself, the ground's
 * colour is the colour inside the glass and only keys with a colour of their own have a plate.
 */
class KeyboardLook {
    /** A dark keyboard: light letters, and dark glass. */
    @JvmField var night = true
    @JvmField var glass = false

    /** The ground, one even colour. On glass 0. */
    @JvmField var ground = 0

    /** On glass: the colour inside it (0 = neutral). */
    @JvmField var tint = 0

    // plates; 0 = none, the letter stands on the ground
    @JvmField var key = 0
    @JvmField var keyPressed = 0
    @JvmField var function = 0
    @JvmField var functionPressed = 0
    @JvmField var action = 0
    @JvmField var actionPressed = 0
    @JvmField var stickyOn = 0
    @JvmField var space = 0

    /** A pressed key that stands over the others, opaque; the panel of further letters and the letter chosen in it. */
    @JvmField var cap = 0
    @JvmField var panel = 0
    @JvmField var panelPressed = 0

    @JvmField var ink = 0
    @JvmField var ink2 = 0
    @JvmField var inkOnAction = 0

    /** The suggestions, which stand on the ground. */
    @JvmField var inkOnGround = 0

    companion object {
        /** Values of loxy_kb_theme ([AUTO] follows the system, [STOCK] = Android's own look). */
        const val AUTO = "auto"
        const val DARK = "dark"
        const val LIGHT = "light"
        const val AMOLED = "amoled"
        const val ACCENT = "accent"
        const val STOCK = "aosp"

        /** Values of loxy_kb_bg. No surface runs from one colour into another (item 419). */
        const val BG_THEME = "theme"
        const val BG_SOLID = "solid"

        private const val WHITE = Color.WHITE
        private const val BLACK = Color.BLACK
        private const val OPAQUE = 0xFF shl 24

        /** Light through a plate that has its own colour and stands on glass. */
        private const val PLATE = 0.72f

        /** Black or white, whichever is read on [color]. */
        @JvmStatic
        fun inkOn(color: Int): Int = if (Color.luminance(color or OPAQUE) > 0.36f) BLACK else WHITE

        /**
         * [system]: the system's theme, LoxyDesign.THEME_* (for [AUTO]). [ownGround], [ownKey], [ownInk]: the user's
         * colours, 0 = none; [ownGround] counts when [bg] is not [BG_THEME].
         */
        @JvmStatic
        fun of(
            theme: String, system: Int, accent: Int, bg: String, ownGround: Int, ownKey: Int, ownInk: Int, glass: Boolean,
        ): KeyboardLook {
            val style = when (theme) {
                DARK, LIGHT, AMOLED, ACCENT, STOCK -> theme
                else -> when (system) {
                    LoxyDesign.THEME_LIGHT -> LIGHT
                    LoxyDesign.THEME_EXTRA_DARK -> if (glass) DARK else AMOLED
                    else -> DARK
                }
            }
            if (style == STOCK) return stock()
            val o = KeyboardLook()
            val chosen = if (bg != BG_THEME) ownGround else 0
            // the letters lie on the ground when there are no plates, or when the theme has nothing to say
            o.night = if (chosen != 0 && (glass || theme == AUTO)) inkOn(chosen) == WHITE else style != LIGHT
            if (glass) onGlass(o, style, accent, chosen) else onGround(o, style, accent, chosen)
            o.inkOnAction = o.ink
            if (style == ACCENT) {
                o.action = accent or OPAQUE
                o.actionPressed = LoxyDesign.withAlpha(accent, 0.78f)
                o.stickyOn = o.action
                o.inkOnAction = inkOn(accent)
            }
            if (ownKey != 0) {
                val t = if (glass) PLATE else 1f
                val to = inkOn(ownKey)
                o.ink = to
                o.key = LoxyDesign.withAlpha(ownKey, t)
                o.keyPressed = LoxyDesign.withAlpha(LoxyDesign.tint(ownKey, to, 0.16f), t)
                o.function = LoxyDesign.withAlpha(LoxyDesign.tint(ownKey, to, 0.08f), t)
                o.functionPressed = LoxyDesign.withAlpha(LoxyDesign.tint(ownKey, to, 0.22f), t)
                o.space = o.key
                o.cap = LoxyDesign.tint(ownKey, to, 0.10f) or OPAQUE
                o.panel = ownKey or OPAQUE
                o.panelPressed = LoxyDesign.tint(ownKey, to, 0.22f) or OPAQUE
                if (style != ACCENT) {
                    o.action = o.function
                    o.actionPressed = o.functionPressed
                    o.stickyOn = o.functionPressed
                    o.inkOnAction = to
                }
            }
            if (ownInk != 0) {
                o.ink = ownInk
                if (style != ACCENT) o.inkOnAction = ownInk
            }
            o.ink2 = LoxyDesign.withAlpha(o.ink, 0.6f)
            return o
        }

        private fun onGlass(o: KeyboardLook, style: String, accent: Int, chosen: Int) {
            o.glass = true
            o.tint = if (chosen != 0) chosen or OPAQUE else if (style == AMOLED) BLACK else 0
            o.ink = if (o.night) WHITE else BLACK
            o.inkOnGround = o.ink
            // only the space bar has nothing on it that would show where it is
            o.space = LoxyDesign.withAlpha(o.ink, 0.10f)
            o.stickyOn = LoxyDesign.withAlpha(o.ink, 0.22f)
            o.cap = if (o.night) 0xFF4E4E52.toInt() else WHITE
            o.panel = if (o.night) 0xFF2E2E30.toInt() else WHITE
            o.panelPressed = LoxyDesign.tint(o.panel, accent, 0.55f)
        }

        private fun onGround(o: KeyboardLook, style: String, accent: Int, chosen: Int) {
            val t = if (o.night) LoxyDesign.THEME_DARK else LoxyDesign.THEME_LIGHT
            val tint = LoxyDesign.SURFACE_TINT[t]
            o.ink = LoxyDesign.textPrimary(t)
            val themed = LoxyColors.themed(o.night)
            if (themed != null) {
                // item 424: the user's theme: letters stand on a raised part, function keys on a card
                o.ground = themed.groupedBackground
                o.key = if (o.night) themed.raised else themed.cell
                o.keyPressed = LoxyDesign.tint(o.key, o.ink, 0.18f)
                o.function = if (o.night) LoxyDesign.tint(themed.cell, themed.raised, 0.4f) else themed.raised
                o.functionPressed = LoxyDesign.tint(o.function, o.ink, 0.14f)
            } else if (style == AMOLED && o.night) {
                // letters a lighter tone, function keys a darker one, all over true black
                o.ground = BLACK
                o.key = 0x2EFFFFFF
                o.keyPressed = 0x57FFFFFF
                o.function = 0x17FFFFFF
                o.functionPressed = 0x3DFFFFFF
            } else {
                // neutral surfaces take a little of the accent
                o.ground = LoxyDesign.tint(LoxyDesign.BG[t], accent, tint * 0.5f)
                if (o.night) {
                    o.key = LoxyDesign.tint(0xFF2E2E30.toInt(), accent, tint)
                    o.keyPressed = LoxyDesign.tint(0xFF555558.toInt(), accent, tint)
                    o.function = LoxyDesign.tint(0xFF19191A.toInt(), accent, tint)
                    o.functionPressed = LoxyDesign.tint(0xFF3C3C3F.toInt(), accent, tint)
                } else {
                    o.key = LoxyDesign.tint(LoxyDesign.CARD[t], accent, tint)
                    o.keyPressed = LoxyDesign.tint(LoxyDesign.CARD_PRESSED[t], accent, tint)
                    o.function = o.keyPressed
                    o.functionPressed = LoxyDesign.tint(o.keyPressed, o.ink, 0.10f)
                }
            }
            if (chosen != 0) o.ground = chosen or OPAQUE
            o.inkOnGround = inkOn(o.ground)
            o.action = o.function
            o.actionPressed = o.functionPressed
            o.stickyOn = o.functionPressed
            o.space = o.key
            o.cap = LoxyDesign.tint(o.ground, o.keyPressed, Color.alpha(o.keyPressed) / 255f) or OPAQUE
            o.panel = LoxyDesign.tint(o.ground, o.key, Color.alpha(o.key) / 255f) or OPAQUE
            o.panelPressed = o.cap
        }

        /** Android's own keyboard ("Material Dark"): no plates. */
        private fun stock() = KeyboardLook().apply {
            ground = 0xFF263238.toInt()
            keyPressed = 0xFF37474F.toInt()
            functionPressed = keyPressed
            space = 0x26FFFFFF
            action = 0xFF80CBC4.toInt()
            actionPressed = action
            cap = keyPressed
            panel = keyPressed
            panelPressed = 0xFF546E7A.toInt()
            ink = WHITE
            ink2 = 0x99FFFFFF.toInt()
            inkOnGround = WHITE
            inkOnAction = 0xFF263238.toInt()
        }
    }
}
