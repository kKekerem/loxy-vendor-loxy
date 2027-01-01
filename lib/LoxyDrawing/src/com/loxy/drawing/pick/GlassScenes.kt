/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.parca.ParcaAramaAlani
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaSatir
import com.loxy.parca.ParcaSekmeCubugu
import com.loxy.parca.ParcaSembol
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.volume.VolumePlan
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 318: which glass a thing is made of, chosen on the thing itself. [thing] is the scene that shows it, with [value] as
 * its own option; whatever that scene draws at [place] (a part of the glass file) it draws in the kind of the card.
 */
class GlassScene(private val place: String, private val thing: PickScene, private val value: String, private val when_: String = value) : PickScene() {
    private val key = key(place)
    override val stageHeight = thing.stageHeight
    override val cycle = thing.cycle
    override val still = thing.still
    override val lock = thing.lock

    override fun pose(value: String) = thing.pose(when_)

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) =
        k.glassed(key, value) { thing.cell(c, r, this.value, t, k) }

    /** The new glass comes over the old one: the thing itself stays where it is. */
    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val q = clamp(p)
        if (from == to || q >= 1f) return k.glassed(key, to) { thing.stage(c, r, value, value, 1f, t, k) }
        k.glassed(key, from) { thing.stage(c, r, value, value, 1f, t, k) }
        if (q <= 0.01f) return
        val n = c.saveLayerAlpha(r, (255 * q).toInt())
        k.glassed(key, to) { thing.stage(c, r, value, value, 1f, t, k) }
        c.restoreToCount(n)
    }

    companion object {
        /** The row of Settings that says which glass [place] is. */
        fun key(place: String) = LoxyCam.KEY + "parca." + place + ".tur"

        /** The things that have a glass of their own to choose. */
        val PLACES: Map<String, () -> PickScene> = linkedMapOf(
            "kilit_dugme" to { of("kilit_dugme") },
            "medya_kontrol" to { of("medya_kontrol") },
            "tutamak" to { GlassScene("tutamak", SliderScene(), "loxy") },
            "dock" to { GlassScene("dock", HomeBottomScene(LoxyKeys.DOCK_STYLE), "float") },
            "klasor" to { of("klasor") },
            "simge" to { of("simge") },
            "sekme_cubugu" to { of("sekme_cubugu") },
            "arama" to { of("arama") },
            "dugme" to { of("dugme") },
            "ses_paneli" to { GlassScene("ses_paneli", CloseUp(VolumeScene(), 0.22f), VolumePlan.STREAMS) },
            "denetim_merkezi" to { GlassScene("denetim_merkezi", PanelScene(LoxyKeys.QS_TILE_SHAPE), "ios") },
            "widget" to { of("widget") },
            "bildirim" to { GlassScene("bildirim", NotificationCardScene(), "pixel") },
            "menu" to { GlassScene("menu", MenuScene(), "loxy") },
            "popover" to { of("popover") },
            "alt_sayfa" to { of("alt_sayfa") },
            "uyari" to { GlassScene("uyari", AlertScene(), "loxy") },
            "klavye" to { GlassScene("klavye", KeyboardGroundScene(), "theme") },
        )

        private fun of(place: String): PickScene = GlassScene(place, GlassThing(place), "")
    }
}

/** The part of [whole]'s screen where its thing is, nearly life size. */
internal class CloseUp(private val whole: PhoneScene, anchor: Float) : ScreenScene(anchor) {
    override val stageHeight = 316f
    override val cycle = whole.cycle
    override val still = whole.still
    override val lock = whole.lock

    override fun pose(value: String) = whole.pose(value)

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) = whole.paint(c, s, from, to, p, t, k)
}

/** The things of glass no other choice shows: at their own size and place on the screen, over what lies under them there. */
internal class GlassThing(private val place: String) : ScreenScene(
    when (place) {
        "kilit_dugme", "sekme_cubugu", "alt_sayfa", "dugme" -> 1f
        "klasor", "simge" -> 0.5f
        else -> 0f
    },
) {
    override val stageHeight = if (place == "klasor") 392f else 300f
    override val lock = place == "kilit_dugme"
    private val r = RectF()
    private val at = RectF()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) {
            when (place) {
                "kilit_dugme", "klasor", "simge", "medya_kontrol", "widget", "arama", "dugme" -> k.wall(it, s)
                // the long page: these stand at the bottom, over rows
                "sekme_cubugu", "alt_sayfa" -> k.settings.show(it, s, SettingsPages.LIST, k.settings.own())
                else -> k.settings.show(it, s, SettingsPages.APPS, k.settings.own())
            }
        }
        when (place) {
            "kilit_dugme" -> for (i in 0..1) {
                val x = if (i == 0) s.left + k.dp(62f) else s.right - k.dp(62f)
                round(c, x, s.bottom - k.dp(78f), 29f, arrayOf("ic_qs_flashlight", "ic_camera")[i], if (k.wallDark) Color.WHITE else Color.BLACK, k)
            }
            "medya_kontrol" -> media(c, s, k)
            "klasor" -> folder(c, s, k)
            "simge" -> clear(c, s, k)
            "sekme_cubugu" -> tabs(c, s, k)
            "arama" -> drawer(c, s, k)
            "dugme" -> for (i in 0..1) {
                val w = (s.width() - k.dp(44f)) / 2f
                r.set(s.left + k.dp(16f) + i * (w + k.dp(12f)), s.bottom - k.dp(48f + BUTTON), 0f, s.bottom - k.dp(48f))
                r.right = r.left + w
                button(c, r, BUTTONS[i], i == 1, k)
            }
            "widget" -> widget(c, s, k)
            "popover" -> {
                r.set(s.right - k.dp(16f + 268f), s.top + k.dp(100f), s.right - k.dp(16f), s.top + k.dp(100f + 176f))
                k.placed(c, r, k.dp(32f), place)
                words(c, r.left + k.dp(24f), r.top + k.dp(42f), "İpucu", "İpuçları böyle görünür.", k)
                at.set(r.left + k.dp(20f), r.bottom - k.dp(20f + BUTTON), r.right - k.dp(20f), r.bottom - k.dp(20f))
                button(c, at, "Tamam", true, k)
            }
            "alt_sayfa" -> sheet(c, s, k)
        }
    }

    /** The top of the app list: the field over the wallpaper, the apps under it. */
    private fun drawer(c: Canvas, s: RectF, k: PickKit) {
        r.set(s.left + k.dp(20f), s.top + k.dp(60f), s.right - k.dp(20f), s.top + k.dp(60f + SEARCH))
        k.placed(c, r, r.height() / 2f, place)
        val v = k.parts.of("search ${k.wallDark}", glass = true) { ParcaAramaAlani(it).koyu(k.wallDark) }
        k.parts.row(c, v, r.left - k.dp(4f), r.centerY(), r.width() + k.dp(8f))
        val size = Home.iconSize(s, k)
        val column = s.width() / Home.COLUMNS
        for (i in 0 until 2 * Home.COLUMNS) {
            val x = s.left + column * (i % Home.COLUMNS + 0.5f)
            val y = r.bottom + k.dp(28f) + size / 2f + (size + k.dp(38f)) * (i / Home.COLUMNS)
            Home.icon(c, x, y, size, i, k)
            if (!Home.large(k)) Home.label(c, x, y + size / 2f + k.dp(4f), column - k.dp(8f), i, k)
        }
    }

    private fun round(c: Canvas, x: Float, y: Float, radius: Float, name: String, ink: Int, k: PickKit) {
        val d = k.dp(radius)
        r.set(x - d, y - d, x + d, y + d)
        k.placed(c, r, d, place, n = 2f)
        picture(c, name, x, y, radius * 0.92f, ink, k)
    }

    private fun picture(c: Canvas, name: String, x: Float, y: Float, size: Float, ink: Int, k: PickKit) {
        val h = k.dp(size) / 2f
        at.set(x - h, y - h, x + h, y + h)
        k.system(c, name, at, ink)
    }

    /** The player on the lock screen: the cover is the player's own for a song without one, the controls are the glass. */
    private fun media(c: Canvas, s: RectF, k: PickKit) {
        val ink = if (k.wallDark) Color.WHITE else Color.BLACK
        at.set(s.left + k.dp(24f), s.top + k.dp(56f), s.left + k.dp(88f), s.top + k.dp(120f))
        k.body(c, at, at.width() * 0.26f, LoxyDesign.withAlpha(ink, if (k.wallDark) 0.18f else 0.1f))
        k.symbol(c, ParcaSembol.MUZIK, at.centerX(), at.centerY(), 29f, LoxyDesign.withAlpha(ink, 0.6f))
        words(c, at.right + k.dp(16f), at.top + k.dp(29f), "Şarkı", "Sanatçı", k, ink)
        for (i in -1..1) {
            val d = k.dp(if (i == 0) 38f else 29f)
            val x = s.centerX() + i * k.dp(96f)
            val y = s.top + k.dp(182f)
            r.set(x - d, y - d, x + d, y + d)
            k.placed(c, r, d, place, n = 2f)
            k.symbol(c, PLAYER[i + 1], x, y, if (i == 0) 34f else 26f, ink)
        }
    }

    /** An open folder: nine of the user's own apps. */
    private fun folder(c: Canvas, s: RectF, k: PickKit) {
        val w = k.dp(364f)
        r.set(s.centerX() - w / 2f, s.centerY() - w / 2f, s.centerX() + w / 2f, s.centerY() + w / 2f)
        k.placed(c, r, k.dp(64f), place)
        val size = Home.iconSize(s, k)
        for (i in 0 until 9) {
            val x = r.left + w * (i % 3 * 2 + 1) / 6f + (1 - i % 3) * k.dp(9f)
            val y = r.top + w * (i / 3 * 2 + 1) / 6f + (1 - i / 3) * k.dp(7f) - k.dp(9f)
            Home.icon(c, x, y, size, i + 4, k)
            Home.label(c, x, y + size / 2f + k.dp(3f), w / 3f - k.dp(20f), i + 4, k, ink = k.ink)
        }
    }

    /**
     * The clear icons of a home page, two rows at their own size, as the launcher makes them: each one's glass is dyed a
     * little and its glyph is as light or dark as the names under it (LoxyIconStyle).
     */
    private fun clear(c: Canvas, s: RectF, k: PickKit) {
        val size = Home.iconSize(s, k)
        val half = size / 2f
        val dark = ClearIcons.darkAlways(k)
        for (i in GLYPHS.indices) {
            val x = s.left + s.width() * (i % 4 + 0.5f) / 4f
            val y = s.centerY() + (if (i < 4) -1 else 1) * size * 0.8f
            r.set(x - half, y - half, x + half, y + half)
            ClearIcons.plate(c, r, dark, k)
            picture(c, GLYPHS[i], x, y, size * 0.5f / k.unit, ClearIcons.ink(dark, k), k)
        }
    }

    /** A tab bar over an app's page, the first tab chosen. */
    /** The app's bar: the part draws its tabs and the glass under the chosen one, the picture the glass of the bar. */
    private fun tabs(c: Canvas, s: RectF, k: PickKit) {
        val v = k.parts.of("tabs", glass = true) {
            ParcaSekmeCubugu(it).apply {
                setKoyu(k.dark)
                setSekmeler(TABS, TAB_SIGNS)
            }
        }
        val more = k.parts.more
        k.parts.lay(v, (s.width() * more).roundToInt(), 0)
        v.cubukAlani(r)
        val top = s.bottom - k.dp(12f) - v.height / more
        r.set(s.left + r.left / more, top + r.top / more, s.left + r.right / more, top + r.bottom / more)
        k.placed(c, r, r.height() / 2f, place)
        k.parts.column(c, v, s.left, top, s.width())
    }

    /** A button of the system, its body the picture's glass. */
    private fun button(c: Canvas, at: RectF, text: String, main: Boolean, k: PickKit) {
        k.placed(c, at, at.height() / 2f, "dugme", tint = if (main) PickGlass.inside(k.accent) else 0)
        val v = k.parts.of("button $text $main", glass = true) {
            ParcaDugme(it).tur(if (main) ParcaDugme.Tur.BIRINCIL else ParcaDugme.Tur.IKINCIL).boy(ParcaDugme.Boy.BUYUK)
                .yazi(text).tamGenislik(true).koyu(k.dark)
        }
        k.parts.row(c, v, at.left - k.dp(AIR), at.centerY(), at.width() + k.dp(2f * AIR))
    }

    private fun words(c: Canvas, x: Float, y: Float, title: String, more: String, k: PickKit, ink: Int = k.ink) {
        k.label(c, title, x, y, LoxyDesign.TYPE_ROW, 600, ink, Paint.Align.LEFT)
        k.label(c, more, x, y + k.dp(22f), LoxyDesign.TYPE_BODY, 400, LoxyDesign.withAlpha(ink, 0.62f), Paint.Align.LEFT)
    }

    /** The clock and the battery, the two things a widget can tell without anybody's data. */
    private fun widget(c: Canvas, s: RectF, k: PickKit) {
        Home.place(s, k, 4, at)
        val l = at.left
        val top = at.top
        Home.place(s, k, 9, at)
        r.set(l, top, at.right, top + at.right - l)
        for (i in 0..1) {
            if (i == 1) r.offset(s.right - l - r.right + s.left, 0f)
            k.placed(c, r, k.dp(44f), place)
            if (i == 0) {
                k.label(c, k.time, r.centerX(), r.centerY() + k.dp(17f), 46f, 560, k.ink, maxWidth = r.width() - k.dp(24f))
            } else {
                val d = min(r.width(), r.height()) * 0.34f
                k.line.strokeWidth = k.dp(12f)
                k.line.color = LoxyDesign.withAlpha(k.ink, 0.16f)
                c.drawCircle(r.centerX(), r.centerY(), d, k.line)
                k.line.color = LoxyColors.pick(LoxyColors.GREEN, k.dark)
                at.set(r.centerX() - d, r.centerY() - d, r.centerX() + d, r.centerY() + d)
                c.drawArc(at, -90f, 3.6f * k.level, false, k.line)
                k.label(c, k.level.toString(), r.centerX(), r.centerY() + k.dp(10f), 28f, 620, k.ink)
            }
        }
        val size = Home.iconSize(s, k)
        for (i in 0 until 4) Home.icon(c, s.left + s.width() * (i + 0.5f) / 4f, r.bottom + k.dp(30f) + size / 2f, size, i + 4, k)
    }

    private fun sheet(c: Canvas, s: RectF, k: PickKit) {
        r.set(s.left + k.dp(8f), s.bottom - k.dp(276f), s.right - k.dp(8f), s.bottom - k.dp(8f))
        k.placed(c, r, k.dp(44f), place)
        at.set(r.centerX() - k.dp(18f), r.top + k.dp(8f), r.centerX() + k.dp(18f), r.top + k.dp(13f))
        k.body(c, at, at.height() / 2f, LoxyDesign.withAlpha(k.ink, 0.3f), 2f)
        k.label(c, "Şununla aç", r.left + k.dp(24f), r.top + k.dp(50f), LoxyDesign.TYPE_TITLE, 700, k.ink, Paint.Align.LEFT)
        var y = r.top + k.dp(70f)
        for (i in 0 until min(3, k.icons.size)) {
            val n = (i + 8) % k.icons.size
            val v = k.parts.of("app row $n", glass = true) {
                ParcaSatir(it).koyu(k.dark).baslik(k.icons[n].label).uygulamaSimgesi(IconPicture(k, n)).aksesuar(ParcaSatir.Aksesuar.OK)
            }
            y = k.parts.column(c, v, r.left + k.dp(8f), y, r.width() - k.dp(16f))
        }
    }

    private companion object {
        val PLAYER = intArrayOf(ParcaSembol.GERI_SAR, ParcaSembol.DURAKLAT, ParcaSembol.ILERI)
        val GLYPHS = arrayOf("ic_camera", "ic_audio_media", "ic_signal_location", "ic_audio_alarm",
            "ic_qs_flashlight", "ic_notifications", "ic_wifi_signal_4", "ic_qs_night_display_on")
        val TABS = arrayOf("Bugün", "Yerler", "Uyku", "Alarm")
        val TAB_SIGNS = intArrayOf(ParcaSembol.TAKVIM, ParcaSembol.KONUM, ParcaSembol.AY, ParcaSembol.ALARM)
        val BUTTONS = arrayOf("Vazgeç", "Kaydet")
        const val SEARCH = 44f
        const val BUTTON = 50f
        /** What the button's part keeps free around its body. */
        const val AIR = 8f
    }
}
