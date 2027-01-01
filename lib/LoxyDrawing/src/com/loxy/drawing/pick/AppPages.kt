/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.loxy.common.LoxyColorTheme
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.drawing.Springs.lerp
import com.loxy.parca.ParcaSembol
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.round

/**
 * What an app shows when it opens, for scenes in which one does: chats, photos, a dial pad, a month, a player, a search page
 * or a list of settings, by what the app is. Photos are pieces of the phone's own wallpaper, the month is the one it is;
 * where words would be there are bars, nobody's words are made up.
 */
internal class AppPages {
    private val r = RectF()
    private val place = RectF()
    private val shape = Path()

    /**
     * The page of app [app], [scale] times the size of the screen [s], its upper edge at [top] and its middle at [cx]. It is
     * drawn once and only placed after that.
     */
    fun draw(c: Canvas, s: RectF, app: Int, cx: Float, top: Float, scale: Float, alpha: Float, k: PickKit) {
        if (alpha <= 0.003f || scale <= 0f) return
        c.save()
        c.translate(round(cx), round(top))
        c.scale(scale, scale)
        place.set(-s.width() / 2f, 0f, s.width() / 2f, s.height())
        if (!k.still(c, place, "app page $app", alpha, { _, _ -> }, { on, all -> page(on, all, app, k) })) {
            c.translate(place.left, place.top)
            page(c, RectF(0f, 0f, place.width(), place.height()), app, k)
        }
        c.restore()
    }

    /** The page [kind] of an app called [name] over all of [s], with the accent for the app's own colour (item 424). */
    fun show(c: Canvas, s: RectF, kind: Int, name: String, k: PickKit) {
        k.fill.shader = null
        k.fill.color = LoxyDesign.bg(k.theme)
        c.drawRect(s, k.fill)
        val p = Page(c, s, k, name, k.accent)
        when (kind) {
            DIAL -> p.dial()
            MONTH -> p.month()
            else -> p.chats()
        }
    }

    private fun page(c: Canvas, s: RectF, app: Int, k: PickKit) {
        val icon = if (k.icons.isEmpty()) null else k.icons[app % k.icons.size]
        val name = icon?.label ?: "Uygulama"
        val color = icon?.color ?: k.accent
        val p = Page(c, s, k, name, color)
        k.fill.shader = null
        k.fill.color = LoxyDesign.bg(k.theme)
        c.drawRect(s, k.fill)
        when (kind(name, app)) {
            PHOTOS -> p.photos()
            DIAL -> p.dial()
            MONTH -> p.month()
            PLAYER -> p.player()
            SEARCH -> p.search()
            // a settings page is the real one
            ROWS -> k.settings.draw(c, s, SettingsPages.LIST, k.settings.own())
            else -> p.chats()
        }
    }

    private fun kind(name: String, app: Int): Int {
        val n = name.lowercase(Locale("tr"))
        for ((words, kind) in KINDS) if (words.any { it in n }) return kind
        return app % ROWS_AND_CHATS + CHATS
    }

    /** One page being drawn on [s]; everything in dp of the scene. */
    private inner class Page(val c: Canvas, val s: RectF, val k: PickKit, val name: String, val color: Int) {
        val light = k.theme == LoxyDesign.THEME_LIGHT
        val ink = LoxyDesign.textPrimary(k.theme)
        val notes = LoxyColors.ramp(!light).labelSecondary
        val card = LoxyColors.ramp(!light).cell
        val edge = s.left + k.dp(EDGE)
        val far = s.right - k.dp(EDGE)
        val end = s.bottom - k.dp(34f)

        fun title(y: Float = 96f) = k.label(c, name, edge, s.top + k.dp(y), LoxyDesign.TYPE_VIEWING_TITLE, 700, ink, Paint.Align.LEFT)

        fun bar(x: Float, y: Float, w: Float, h: Float, a: Float, tint: Int = ink) {
            // what is faint is the small print under a name
            val of = if (tint == ink && a < 0.5f) notes else tint
            k.fill.shader = null
            k.fill.color = if (LoxyColorTheme.marking()) of or (0xFF shl 24) else LoxyDesign.withAlpha(of, a)
            c.drawRoundRect(x, y - k.dp(h) / 2f, x + k.dp(w), y + k.dp(h) / 2f, k.dp(h) / 2f, k.dp(h) / 2f, k.fill) // parca: uygulamanın kendi satırı
        }

        fun disc(x: Float, y: Float, d: Float, tint: Int) {
            k.fill.shader = null
            k.fill.color = tint
            c.drawCircle(x, y, k.dp(d) / 2f, k.fill)
        }

        fun sheet(l: Float, t: Float, right: Float, b: Float, radius: Float, tint: Int) {
            r.set(l, t, right, b)
            k.body(c, r, radius, tint)
        }

        /** A piece of the phone's own picture, [at] = which. */
        fun photo(l: Float, t: Float, w: Float, h: Float, radius: Float, at: Int) {
            val b = k.wallpaper
            r.set(l, t, l + w, t + h)
            if (b == null) return k.body(c, r, radius, LoxyDesign.tint(card, color, 0.4f))
            val n = c.save()
            shape.rewind()
            shape.addRoundRect(r, radius, radius, Path.Direction.CW) // parca: resmin kesiti
            c.clipPath(shape)
            // the picture three to six times as large as the piece, moved to another place each time
            val zoom = 3f + at % 4
            val o = maxOf(w * zoom / b.width, h * zoom / b.height)
            val dx = (b.width * o - w) * ((at * 0.381966f) % 1f)
            val dy = (b.height * o - h) * ((at * 0.236068f + 0.13f) % 1f)
            c.translate(l - dx, t - dy)
            c.scale(o, o)
            k.fill.shader = null
            k.fill.color = Color.BLACK
            c.drawBitmap(b, 0f, 0f, k.fill)
            c.restoreToCount(n)
        }

        fun searchField(top: Float) {
            sheet(edge, top, far, top + k.dp(LoxyDesign.SEARCH_HEIGHT), k.dp(LoxyDesign.SEARCH_HEIGHT) / 2f, card)
            val y = top + k.dp(LoxyDesign.SEARCH_HEIGHT) / 2f
            k.symbol(c, ParcaSembol.ARA, edge + k.dp(27f), y, 20f, LoxyDesign.withAlpha(ink, 0.5f))
            bar(edge + k.dp(48f), y, 96f, 10f, 0.22f)
        }

        fun chats() {
            title()
            searchField(s.top + k.dp(116f))
            var y = s.top + k.dp(216f)
            var i = 0
            while (y < end) {
                val tint = LoxyDesign.tint(LoxyDesign.bg(k.theme), if (i % 3 == 1) k.accent else color, SHADES[i % SHADES.size])
                disc(edge + k.dp(28f), y, 56f, tint)
                // the head and shoulders of somebody without a picture
                val n = c.save()
                shape.rewind()
                shape.addCircle(edge + k.dp(28f), y, k.dp(28f), Path.Direction.CW)
                c.clipPath(shape)
                disc(edge + k.dp(28f), y - k.dp(6f), 20f, 0xB3FFFFFF.toInt())
                disc(edge + k.dp(28f), y + k.dp(28f), 42f, 0xB3FFFFFF.toInt())
                c.restoreToCount(n)
                val x = edge + k.dp(74f)
                bar(x, y - k.dp(11f), NAMES[i % NAMES.size], 12f, 0.78f)
                bar(x, y + k.dp(11f), LINES[i % LINES.size], 10f, 0.24f)
                bar(far - k.dp(34f), y - k.dp(11f), 34f, 8f, 0.2f)
                if (i < 2) disc(far - k.dp(9f), y + k.dp(11f), 18f, k.accent)
                y += k.dp(LoxyDesign.ROW_TWO_LINE + 6f)
                i++
            }
        }

        fun photos() {
            title()
            var y = s.top + k.dp(124f)
            val gap = k.dp(4f)
            val wide = far - edge
            photo(edge, y, wide, k.dp(230f), k.dp(28f), 1)
            y += k.dp(230f) + gap
            val side = (wide - 2 * gap) / 3f
            var i = 2
            while (y < end) {
                for (j in 0..2) photo(edge + j * (side + gap), y, side, side, k.dp(18f), i++)
                y += side + gap
            }
        }

        fun dial() {
            val rowTop = s.top + s.height() * 0.40f
            bar(s.centerX() - k.dp(90f), s.top + s.height() * 0.24f, 180f, 18f, 0.7f)
            val d = 84f
            for (i in 0 until 12) {
                val x = s.centerX() + (i % 3 - 1) * k.dp(d + 26f)
                val y = rowTop + (i / 3) * k.dp(d + 16f)
                disc(x, y, d, card)
                k.label(c, KEYS[i], x, y + k.dp(12f), 34f, 400, ink)
            }
            val y = rowTop + 4 * k.dp(d + 16f)
            disc(s.centerX(), y, d, LoxyColors.pick(LoxyColors.GREEN, !light))
            r.set(s.centerX() - k.dp(20f), y - k.dp(20f), s.centerX() + k.dp(20f), y + k.dp(20f))
            k.system(c, "ic_phone", r, Color.WHITE)
        }

        fun month() {
            val now = Calendar.getInstance()
            val today = now.get(Calendar.DAY_OF_MONTH)
            val tr = Locale("tr")
            k.label(c, now.getDisplayName(Calendar.MONTH, Calendar.LONG_STANDALONE, tr) ?: name, edge, s.top + k.dp(96f),
                LoxyDesign.TYPE_VIEWING_TITLE, 700, ink, Paint.Align.LEFT)
            val days = now.getActualMaximum(Calendar.DAY_OF_MONTH)
            now.set(Calendar.DAY_OF_MONTH, 1)
            val first = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
            val step = (far - edge) / 7f
            for (i in 0..6) k.label(c, WEEK[i], edge + step * (i + 0.5f), s.top + k.dp(140f), LoxyDesign.TYPE_LABEL, 600, LoxyDesign.withAlpha(ink, 0.45f))
            for (day in 1..days) {
                val at = first + day - 1
                val x = edge + step * (at % 7 + 0.5f)
                val y = s.top + k.dp(178f + at / 7 * 56f)
                if (day == today) disc(x, y, 42f, color)
                k.label(c, day.toString(), x, y + k.dp(6.5f), 19f, if (day == today) 700 else 400,
                    if (day == today) Color.WHITE else if (at % 7 > 4) LoxyDesign.withAlpha(ink, 0.45f) else ink)
            }
            var y = s.top + k.dp(178f + ceil((first + days) / 7f) * 56f)
            for (i in 0..5) {
                if (y + k.dp(64f) > end) break
                sheet(edge, y, far, y + k.dp(64f), k.dp(26f), LoxyDesign.tint(card, color, 0.16f))
                sheet(edge + k.dp(16f), y + k.dp(16f), edge + k.dp(21f), y + k.dp(48f), k.dp(2.5f), color)
                bar(edge + k.dp(36f), y + k.dp(24f), NAMES[i], 12f, 0.72f)
                bar(edge + k.dp(36f), y + k.dp(43f), 72f, 9f, 0.28f)
                y += k.dp(74f)
            }
        }

        fun player() {
            val side = s.width() - k.dp(72f)
            val top = s.top + k.dp(104f)
            photo(s.centerX() - side / 2f, top, side, side, k.dp(40f), 3)
            var y = top + side + k.dp(48f)
            bar(edge + k.dp(16f), y, 176f, 16f, 0.85f)
            bar(edge + k.dp(16f), y + k.dp(26f), 112f, 12f, 0.35f)
            y += k.dp(76f)
            val l = edge + k.dp(16f)
            val w = far - edge - k.dp(32f)
            sheet(l, y - k.dp(3f), l + w, y + k.dp(3f), k.dp(3f), LoxyDesign.withAlpha(ink, 0.2f))
            sheet(l, y - k.dp(3f), l + w * 0.38f, y + k.dp(3f), k.dp(3f), ink)
            y += k.dp(84f)
            if (y > end) return
            k.symbol(c, ParcaSembol.DURAKLAT, s.centerX(), y, 46f, ink)
            k.symbol(c, ParcaSembol.GERI_SAR, s.centerX() - k.dp(104f), y, 34f, ink)
            k.symbol(c, ParcaSembol.ILERI, s.centerX() + k.dp(104f), y, 34f, ink)
        }

        fun search() {
            val y = s.top + s.height() * 0.24f
            for (i in 0..3) disc(s.centerX() + (i - 1.5f) * k.dp(34f), y, 26f, LoxyColors.pick(DOTS[i], !light))
            searchField(y + k.dp(48f))
            val side = (far - edge - 3 * k.dp(14f)) / 4f
            var top = y + k.dp(136f)
            for (i in 0..7) {
                val x = edge + (i % 4) * (side + k.dp(14f)) + side / 2f
                if (i == 4) top += k.dp(104f)
                disc(x, top + k.dp(29f), 58f, card)
                disc(x, top + k.dp(29f), 26f, LoxyColors.pick(HUES[i % HUES.size], !light))
                bar(x - k.dp(20f), top + k.dp(74f), 40f, 8f, 0.28f)
            }
            top += k.dp(116f)
            var i = 5
            while (top < end) {
                sheet(edge, top, far, top + k.dp(212f), k.dp(30f), card)
                photo(edge, top, far - edge, k.dp(136f), k.dp(30f), i++)
                bar(edge + k.dp(20f), top + k.dp(160f), lerp(200f, 290f, (i % 3) / 2f), 12f, 0.72f)
                bar(edge + k.dp(20f), top + k.dp(184f), 120f, 10f, 0.28f)
                top += k.dp(228f)
            }
        }
    }

    companion object {
        const val EDGE = 20f
        const val CHATS = 0
        const val ROWS = 1
        const val PHOTOS = 2
        const val DIAL = 3
        const val MONTH = 4
        const val PLAYER = 5
        const val SEARCH = 6
        const val ROWS_AND_CHATS = 2

        val KINDS = listOf(
            listOf("galeri", "foto", "gallery", "photo", "instagram", "pinterest", "duvar", "wallpaper", "kamera", "camera") to PHOTOS,
            listOf("telefon", "phone", "arama", "dialer", "hesap mak", "calculator") to DIAL,
            listOf("takvim", "calendar", "ajanda") to MONTH,
            listOf("müzik", "music", "spotify", "podcast", "ses kayd") to PLAYER,
            listOf("chrome", "google", "tarayıcı", "haber", "browser", "internet", "store", "mağaza", "youtube") to SEARCH,
            listOf("ayar", "setting", "dosya", "files", "güvenlik", "stüdyo", "saat", "clock") to ROWS,
            listOf("mesaj", "message", "whatsapp", "telegram", "gmail", "posta", "kişi", "contact") to CHATS,
        )
        val SHADES = floatArrayOf(0.95f, 0.75f, 0.60f, 0.85f)
        val NAMES = floatArrayOf(128f, 92f, 150f, 108f, 82f, 136f)
        val LINES = floatArrayOf(216f, 184f, 232f, 160f, 204f)
        val HUES = arrayOf(LoxyColors.BLUE, LoxyColors.GREEN, LoxyColors.ORANGE, LoxyColors.PINK, LoxyColors.INDIGO, LoxyColors.CYAN, LoxyColors.GRAY)
        val DOTS = arrayOf(LoxyColors.BLUE, LoxyColors.PINK, LoxyColors.ORANGE, LoxyColors.GREEN)
        val KEYS = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "∗", "0", "#")
        val WEEK = arrayOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")
    }
}
