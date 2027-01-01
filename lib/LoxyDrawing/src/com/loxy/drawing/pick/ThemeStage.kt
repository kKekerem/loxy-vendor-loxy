/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.loxy.common.LoxyColorTheme
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 424: screens of the phone side by side, whose parts are given a colour by touching them. They are made of the real
 * parts, in the colours of [theme]. What lies under a finger is asked from the same screen, painted unseen with a colour of
 * its own for every role ([LoxyColorTheme.MARKS]), so no screen has to know where its parts are.
 */
class ThemeStage(private val k: PickKit, val screens: List<Screen>) {
    /** A screen of the app [app] (its package); [kind]: what is on it. */
    class Screen(val kind: Int, val name: String, val app: String)

    var theme: LoxyColorTheme = LoxyColorTheme.now()

    /** The screen in the middle; between two of them while a finger moves them. */
    var at = 0f
    val middle get() = at.roundToInt().coerceIn(0, screens.lastIndex)

    /** The role whose places are shown, and how much of everything else is taken back for it, 0..1. */
    var lit: String? = null
    var light = 0f

    private val pages = AppPages()
    private val panel = PanelPainter()
    private val keyboard = KeyboardThemeScene()
    private val phone = RectF()
    private val marks = HashMap<Int, Bitmap>()
    private var mask: Bitmap? = null
    private var maskOf = ""
    private val stamp = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

    /** The phone's settings, its theme or its wallpaper changed: the parts may be in other places. */
    fun forget() {
        marks.clear()
        mask = null
        maskOf = ""
    }

    /**
     * The screens in [r], on a page of the colour [ground]. [full]: how high [r] is when nothing else needs its room; they
     * are drawn for that height and only made smaller, so they need not be drawn anew while the room changes.
     */
    fun draw(c: Canvas, r: RectF, full: Float, ground: Int) {
        val z = r.height() / full
        for (i in screens.indices) {
            val away = abs(i - at)
            if (away > 1.9f) continue
            base(i, r, full)
            val s = z * (1f - 0.07f * min(1f, away))
            val n = c.save()
            c.translate(r.centerX() + (phone.centerX() - r.centerX()) * z, r.centerY())
            c.scale(s, s)
            c.translate(-phone.centerX(), -phone.centerY())
            screen(c, i, ground)
            c.restoreToCount(n)
        }
    }

    /** Puts [phone] where screen [i] is when it is drawn for the height [full]. */
    private fun base(i: Int, r: RectF, full: Float) {
        val w = full * k.screenWidth / k.screenHeight
        val cx = (r.centerX() + (i - at) * (w + k.dp(GAP))).roundToInt().toFloat()
        phone.set(cx - w / 2f, r.centerY() - full / 2f, cx + w / 2f, r.centerY() + full / 2f)
    }

    /** How far the finger moves for one screen, [height] = the height of the room. */
    fun step(height: Float) = height * k.screenWidth / k.screenHeight + k.dp(GAP)

    private fun screen(c: Canvas, i: Int, ground: Int) {
        val s = screens[i]
        k.at(phone.width() / k.screenWidth) {
            val radius = k.dp(PhoneScene.SCREEN_RADIUS)
            k.ground = ground
            k.framed(c, phone, radius) {
                k.dressed(theme, s.app) {
                    if (!k.still(c, phone, "theme ${s.kind}", 1f, { _, _ -> }, { on, all -> paint(on, all, s) })) paint(c, phone, s)
                }
                if (i == middle && light > 0.01f) lit?.let { shine(c, i, it) }
            }
            k.edge(c, phone, radius, ground)
        }
    }

    private fun paint(c: Canvas, s: RectF, screen: Screen) {
        when (screen.kind) {
            SETTINGS -> k.settings.draw(c, s, SettingsPages.LIST, k.settings.own())
            SETTINGS_PAGE -> k.settings.draw(c, s, SettingsPages.COLORED, k.settings.own())
            PHONE -> pages.show(c, s, AppPages.DIAL, screen.name, k)
            MESSAGES -> pages.show(c, s, AppPages.CHATS, screen.name, k)
            CALENDAR -> pages.show(c, s, AppPages.MONTH, screen.name, k)
            HOME -> {
                k.wall(c, s)
                Home.grid(c, s, k)
                Home.bar(c, s, k)
                return
            }
            PANEL -> {
                k.behind(c, s) { PanelScene.ground(it, s, k) }
                val look = panel.look(k)
                panel.draw(c, s, look, look, 1f, k)
            }
            KEYBOARD -> {
                val look = k.choice("loxy_kb_theme", "auto")
                keyboard.paint(c, s, look, look, 1f, 0f, k)
            }
        }
        k.label(c, k.time, s.left + k.dp(30f), s.top + k.dp(36f), 15f, 600, k.ink, Paint.Align.LEFT)
    }

    /** Everything that does not have the role [role] steps back. */
    private fun shine(c: Canvas, i: Int, role: String) {
        val m = mask(i, role)
        val n = c.saveLayer(phone, null)
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(Color.BLACK, (if (k.dark) 0.62f else 0.46f) * min(1f, light))
        c.drawRect(phone, k.fill)
        c.drawBitmap(m, null, phone, stamp)
        c.restoreToCount(n)
    }

    /** Screen [i] with every role in its mark, a pixel for a dp. */
    private fun marks(i: Int): Bitmap = marks.getOrPut(i) {
        val w = k.screenWidth.roundToInt()
        val h = k.screenHeight.roundToInt()
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            k.at(w / k.screenWidth) {
                k.dressed(LoxyColorTheme.MARKS, screens[i].app) { paint(Canvas(b), RectF(0f, 0f, w.toFloat(), h.toFloat()), screens[i]) }
            }
        }
    }

    private fun mask(i: Int, role: String): Bitmap {
        val of = "$i $role"
        mask?.let { if (maskOf == of) return it }
        val b = marks(i)
        val at = IntArray(b.width * b.height)
        b.getPixels(at, 0, b.width, 0, 0, b.width, b.height)
        for (j in at.indices) at[j] = if (roleOf(at[j]) == role) Color.BLACK else 0
        return Bitmap.createBitmap(at, b.width, b.height, Bitmap.Config.ARGB_8888).extractAlpha().also {
            mask = it
            maskOf = of
        }
    }

    private fun roleOf(color: Int): String? = if (color == ICON_MARK) ICONS else LoxyColorTheme.marked(color)

    /** Whether the screen in the middle has anything with the role [role]. */
    fun has(role: String): Boolean {
        val b = marks(middle)
        for (y in 0 until b.height step 3) for (x in 0 until b.width step 2) if (roleOf(b.getPixel(x, y)) == role) return true
        return false
    }

    /**
     * What is under a finger at [x], [y] of the room [r]: a role ([LoxyColorTheme.ROLES], [ICONS]), [BESIDE] for one of the
     * other screens, null for what has no colour of its own (glass, a picture).
     */
    fun touched(x: Float, y: Float, r: RectF, full: Float): String? {
        base(middle, r, full)
        val z = r.height() / full
        val px = ((x - r.centerX()) / z + phone.width() / 2f) / phone.width() * k.screenWidth
        val py = ((y - r.centerY()) / z + full / 2f) / full * k.screenHeight
        if (px < 0 || px >= k.screenWidth || py < 0 || py >= k.screenHeight) return BESIDE
        val b = marks(middle)
        // the thing nearest to the finger, if there is one within its reach; the page and the card are what is left
        var near: String? = null
        var least = REACH * REACH + 1
        var ground: String? = null
        for (dy in -REACH..REACH) for (dx in -REACH..REACH) {
            val d = dx * dx + dy * dy
            if (d >= least) continue
            val u = px.toInt() + dx
            val v = py.toInt() + dy
            if (u < 0 || v < 0 || u >= b.width || v >= b.height) continue
            val role = roleOf(b.getPixel(u, v)) ?: continue
            if (role == LoxyColorTheme.PAGE || role == LoxyColorTheme.CARD) {
                if (ground == null || d == 0) ground = role
            } else {
                near = role
                least = d
            }
        }
        return near ?: ground
    }

    /** The colour [role] has on the screen in the middle now. */
    fun colorOf(role: String): Int {
        val dark = k.dark
        return LoxyColorTheme.inside(theme, screens[middle].app) {
            val ramp = LoxyColors.ramp(dark)
            when (role) {
                LoxyColorTheme.PAGE -> ramp.groupedBackground
                LoxyColorTheme.CARD -> ramp.cell
                LoxyColorTheme.WORDS -> ramp.labelPrimary or OPAQUE
                LoxyColorTheme.NOTES -> over(ramp.labelSecondary, ramp.cell)
                LoxyColorTheme.ACCENT -> LoxyColorTheme.accent(k.accent)
                LoxyColorTheme.SWITCH -> LoxyColorTheme.switched(LoxyColors.pick(LoxyColors.GREEN, dark))
                LoxyColorTheme.TRACK -> over(ramp.fill, ramp.cell)
                LoxyColorTheme.SYMBOLS -> LoxyColors.pick(LoxyColors.BLUE, dark)
                else -> 0
            }
        }
    }

    private fun over(color: Int, ground: Int) = LoxyColors.mix(ground or OPAQUE, color or OPAQUE, Color.alpha(color) / 255f)

    companion object {
        const val SETTINGS = 0
        const val SETTINGS_PAGE = 1
        const val PHONE = 2
        const val MESSAGES = 3
        const val HOME = 4
        const val CALENDAR = 5
        const val PANEL = 6
        const val KEYBOARD = 7

        /** The app icons of the home screen: their colours are settings of their own, not a role of the file. */
        const val ICONS = "ikon"
        const val BESIDE = "yan"
        internal const val ICON_MARK = 0xFF8000FF.toInt()
        private const val OPAQUE = 0xFF shl 24
        private const val GAP = 20f

        /** What a finger covers, in dp of the screen it touches. */
        private const val REACH = 11
    }
}
