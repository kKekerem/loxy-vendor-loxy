/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.provider.Settings
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.parca.ParcaAyarSimgesi
import com.loxy.parca.ParcaBolum
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaIkonKutusu
import com.loxy.parca.ParcaKaydirici
import com.loxy.parca.ParcaSatir
import com.loxy.parca.ParcaSembol

/**
 * Pages of Settings in a picture (item 363.3): the rows, cards, switches and sliders are the very parts the real pages
 * are made of, their names, symbols and colours those of the real rows.
 */
internal class SettingsPages(private val k: PickKit) {
    /** What the page is seen in. [tint]: how the symbols are coloured (loxy_settings_icon_tint). */
    data class Look(val theme: Int, val accent: Int, val tint: String) {
        val dark get() = theme != LoxyDesign.THEME_LIGHT
    }

    private val back = RectF()

    fun own() = Look(k.theme, k.accent, k.choice(TINT, "category"))

    /** The middle of the row that opens the page "Ekran", down from the top of a screen [width] wide. */
    fun entry(width: Float): Float {
        val more = k.parts.more
        val rows = group(1, own())
        k.parts.lay(group(0, own()), (width * more).toInt(), 0)
        k.parts.lay(rows, (width * more).toInt(), 0)
        val row = rows.satirlar()[GROUPS[1].indexOfFirst { it.first == DISPLAY }]
        return k.dp(TOP) + (group(0, own()).height + row.top + row.height / 2f) / more
    }

    /** The page [page] over all of [s], drawn once and then only placed; [round]: the corner of its ground. */
    fun show(c: Canvas, s: RectF, page: Int, l: Look, alpha: Float = 1f, round: Float = 0f) {
        if (alpha <= 0.003f) return
        if (k.still(c, s, "settings $page $l", alpha, { _, _ -> }) { on, all -> draw(on, all, page, l, round) }) return
        val n = if (alpha < 0.997f) c.saveLayerAlpha(s, (255 * alpha).toInt()) else c.save()
        draw(c, s, page, l, round)
        c.restoreToCount(n)
    }

    fun draw(c: Canvas, s: RectF, page: Int, l: Look, round: Float = 0f) {
        val before = LoxyColors.extraDark()
        LoxyColors.extraDark(l.theme == LoxyDesign.THEME_EXTRA_DARK)
        try {
            k.behind(c, s) {
                k.fill.shader = null
                k.fill.color = LoxyDesign.BG[l.theme]
                it.drawRoundRect(s, round, round, k.fill) // parca: ekranın kendi köşesi
            }
            when (page) {
                LIST -> list(c, s, l)
                APPS -> apps(c, s, l)
                else -> display(c, s, l, page == COLORED)
            }
        } finally {
            LoxyColors.extraDark(before)
        }
    }

    private fun title(c: Canvas, s: RectF, text: String, x: Float, l: Look) =
        k.label(c, text, s.left + k.dp(x), s.top + k.dp(TITLE), if (x > 40f) 26f else LoxyDesign.TYPE_VIEWING_TITLE, 700, LoxyDesign.TEXT_PRIMARY[l.theme], Paint.Align.LEFT)

    private fun list(c: Canvas, s: RectF, l: Look) {
        title(c, s, "Ayarlar", 28f, l)
        var y = s.top + k.dp(TOP)
        for (g in GROUPS.indices) {
            if (y > s.bottom) return
            y = k.parts.column(c, group(g, l), s.left, y, s.width())
        }
    }

    private fun section(id: String, l: Look, make: ParcaBolum.() -> Unit): ParcaBolum =
        k.parts.of("$id ${l.theme} ${l.tint}", accent = l.accent) { ParcaBolum(it).koyu(l.dark).apply(make) }

    private fun group(g: Int, l: Look) = section("settings $g", l) {
        for ((key, name) in GROUPS[g]) satir(name).aksesuar(ParcaSatir.Aksesuar.OK).also { icon(it, key, l) }
    }

    /** The symbol in front of a row, as LoxyHomeRow puts it there. */
    private fun icon(row: ParcaSatir, key: String, l: Look) {
        val hue = LoxyColors.pick(ParcaAyarSimgesi.renk(key), l.dark)
        if (l.tint == "aosp") {
            row.simge(StockPlate(ParcaAyarSimgesi.sembol(key), hue))
            return
        }
        val ink = LoxyDesign.TEXT_PRIMARY[l.theme]
        val color = when (l.tint) {
            "accent" -> l.accent
            "mono" -> ink
            "gray" -> LoxyDesign.withAlpha(ink, 0.6f)
            else -> hue
        }
        row.kutu(ParcaIkonKutusu(ParcaAyarSimgesi.sembol(key), intArrayOf(color, color)).setStil(ParcaIkonKutusu.Stil.YALIN))
    }

    /** "Ekran"; [colored]: what carries the accent comes first. */
    private fun display(c: Canvas, s: RectF, l: Look, colored: Boolean) {
        button(c, s.left + k.dp(16f + BUTTON / 2f), s.top + k.dp(TITLE - 10f), k.parts.of("back", glass = true) { ParcaDugme.geri(it) }, l)
        title(c, s, "Ekran", 16f + BUTTON + 14f, l)
        val light = section("display light", l) {
            baslik("Parlaklık")
            addView(ParcaKaydirici(context).apply {
                setKoyu(l.dark)
                setUcSemboller(ParcaSembol.GUNES_KUCUK, ParcaSembol.GUNES)
                setDeger(k.parts.brightness(), false)
            })
            switch("Otomatik parlaklık", k.parts.system(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1)
        }
        val time = section("display time", l) {
            baslik("Ekran zaman aşımı")
            val now = k.parts.system(Settings.System.SCREEN_OFF_TIMEOUT, 60_000)
            for ((name, _) in TIMES) satir(name)
            tekSecim(TIMES.indexOfFirst { it.second == now }, null)
        }
        val look = section("display look", l) {
            baslik("Görünüm")
            switch("Koyu tema", l.dark)
            satir("Görüntü ve metin boyutu").aksesuar(ParcaSatir.Aksesuar.OK)
        }
        var y = s.top + k.dp(TOP)
        for (v in if (colored) listOf(light, time, look) else listOf(light, look, time)) {
            if (y > s.bottom) return
            y = k.parts.column(c, v, s.left, y, s.width())
        }
    }

    private fun ParcaBolum.switch(name: String, on: Boolean) =
        satir(name).aksesuar(ParcaSatir.Aksesuar.ANAHTAR).also { it.anahtar().setChecked(on, false) }

    /** "Uygulamalar": the phone's own apps. */
    private fun apps(c: Canvas, s: RectF, l: Look) {
        title(c, s, "Uygulamalar", 28f, l)
        k.parts.column(c, section("apps", l) {
            for (i in k.icons.take(MOST)) {
                satir(i.label).uygulamaSimgesi(IconPicture(k, k.icons.indexOf(i))).aksesuar(ParcaSatir.Aksesuar.OK)
            }
        }, s.left, s.top + k.dp(TOP), s.width())
    }

    /** The round button [v] on its glass, over the page. */
    fun button(c: Canvas, x: Float, y: Float, v: ParcaDugme, l: Look, alpha: Float = 1f) {
        val h = k.dp(BUTTON / 2f)
        back.set(x - h, y - h, x + h, y + h)
        k.placed(c, back, h, "dugme", alpha, n = 2f)
        v.koyu(l.dark)
        k.parts.middle(c, v, x, y, alpha)
    }

    companion object {
        const val TINT = "loxy_settings_icon_tint"
        /** The pages. */
        const val LIST = 0
        const val SCREEN = 1
        const val APPS = 2
        const val COLORED = 3
        /** Base line of the title and the top of the cards, dp from the top of the screen. */
        const val TITLE = 84f
        const val TOP = 100f
        const val BUTTON = 44f
        private const val MOST = 16
        private const val DISPLAY = "top_level_display"

        /** The rows as the real page has them (top_level_settings_expressive.xml). */
        private val GROUPS = listOf(
            listOf("top_level_network" to "Ağ ve internet", "top_level_connected_devices" to "Bağlı cihazlar"),
            listOf(
                "top_level_sound" to "Ses ve titreşim", "top_level_notifications" to "Bildirimler", "top_level_priority_modes" to "Modlar",
                DISPLAY to "Ekran", "top_level_wallpaper" to "Duvar kağıdı", "top_level_loxy" to "Loxy UI", "top_level_apps" to "Uygulamalar",
            ),
            listOf("top_level_safety_center" to "Loxy Secure", "top_level_location" to "Konum", "top_level_accounts" to "Hesaplar"),
            listOf(
                "top_level_storage" to "Depolama", "top_level_battery" to "Pil", "top_level_system" to "Sistem",
                "top_level_about_device" to "Telefon hakkında",
            ),
            listOf("top_level_accessibility" to "Erişilebilirlik", "top_level_support" to "İpuçları ve destek"),
        )
        private val TIMES = listOf("30 saniye" to 30_000, "1 dakika" to 60_000, "2 dakika" to 120_000, "5 dakika" to 300_000, "10 dakika" to 600_000, "30 dakika" to 1_800_000)
    }
}
