/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyColors
import com.loxy.drawing.Springs
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.parca.ParcaAnahtar
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaKaydirici
import com.loxy.parca.ParcaMenu
import com.loxy.parca.ParcaOnay
import com.loxy.parca.ParcaSembol
import com.loxy.parca.ParcaUyari
import com.loxy.parca.ParcaYay
import kotlin.math.roundToInt

/**
 * Items 317.20, 363.3: a control in use, larger than life on the stage. It is the system's own part, posed for the picture;
 * only Android's look, the last option of each choice, is drawn here ([StockLook]).
 */
abstract class ControlScene : PickScene() {
    override val stageHeight = 188f

    abstract fun paint(c: Canvas, r: RectF, value: String, t: Float, k: PickKit)

    /** Times the control is drawn larger than it is. */
    open val large = 2.1f
    open val small = 1.15f

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        k.parts.floor = k.ground
        k.at(k.unit * small) { paint(c, r, value, t, k) }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.fill.shader = null
        k.fill.color = k.card
        c.drawRect(r, k.fill)
        k.parts.floor = k.card
        val q = clamp(p)
        // the old one goes, the new one comes, on the same spot
        if (from != to && q < 0.5f) shown(c, r, 1f - q * 2f) { k.at(k.unit * large) { paint(c, r, from, 0f, k) } }
        else shown(c, r, if (from == to) 1f else q * 2f - 1f) { k.at(k.unit * large) { paint(c, r, to, t % cycle, k) } }
    }

    private inline fun shown(c: Canvas, r: RectF, a: Float, draw: () -> Unit) {
        val n = if (a < 0.999f) c.saveLayerAlpha(r, (255 * clamp(a)).toInt()) else c.save()
        c.scale(0.92f + 0.08f * a, 0.92f + 0.08f * a, r.centerX(), r.centerY())
        draw()
        c.restoreToCount(n)
    }

    protected fun hold(t: Float) = Springs.at(t, 700f, 0.74f)
}

/** loxy_switch_style, loxy_switch_color: a tap switches it on, then the finger takes the knob and pulls it back. */
class SwitchScene(private val key: String) : ControlScene() {
    override val cycle = 4.2f

    override fun pose(value: String) = LAND + 0.7f

    private fun on(t: Float) = if (t < TAKE) Springs.at(t - TAP - 0.06f, 800f, 0.78f) else 1f - Springs.smooth(PULL, DROP, t)

    override fun paint(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val style = if (key == STYLE) value else k.choice(STYLE, "standart")
        val accent = (if (key == COLOR) value else k.choice(COLOR, "yesil")) == "vurgu"
        val at = on(t)
        val held = hold(t - TAP) - hold(t - LAND) + hold(t - TAKE) - hold(t - DROP)
        if (style == "aosp") return StockLook.switch(c, r.centerX(), r.centerY(), at, held, k)
        val v = k.parts.of("switch $style $accent") {
            ParcaAnahtar(it).apply {
                setBicim(
                    when (style) {
                        "etiketli" -> ParcaAnahtar.Bicim.ETIKETLI
                        "cerceveli" -> ParcaAnahtar.Bicim.CERCEVELI
                        else -> ParcaAnahtar.Bicim.STANDART
                    },
                )
                setAcikRenk(if (accent) k.accent else LoxyColors.pick(LoxyColors.GREEN, k.dark))
                setKoyu(k.dark)
            }
        }
        v.resimde(at, (at - on(t - 0.008f)) / 0.008f, held)
        k.parts.middle(c, v, r.centerX(), r.centerY())
    }

    companion object {
        const val STYLE = "loxy_switch_style"
        const val COLOR = "loxy_switch_color"
        private const val TAP = 0.6f
        private const val LAND = TAP + 0.15f
        private const val TAKE = 2.2f
        private const val PULL = 2.5f
        private const val DROP = 3.1f
    }
}

/** loxy_slider_style: the finger takes the thumb, pulls it far and half back, and a tap sends it to where it was. */
class SliderScene : ControlScene() {
    override val cycle = 4.8f
    override val large = 1.35f
    override val small = 0.72f

    override fun pose(value: String) = 2.05f

    private fun at(t: Float) = 0.28f + 0.50f * Springs.smooth(TAKE + 0.25f, 1.35f, t) - 0.26f * Springs.smooth(1.5f, LEAVE - 0.2f, t) -
        0.24f * Springs.at(t - TAP, 900f, 0.85f)

    override fun paint(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val held = hold(t - TAKE) - hold(t - LEAVE) + hold(t - TAP) - hold(t - TAP - 0.12f)
        if (value == "m3") return StockLook.slider(c, r.left + k.dp(34f), r.right - k.dp(34f), r.centerY(), at(t), held, k)
        val v = k.parts.of("slider $value") {
            ParcaKaydirici(it).apply {
                setBicim(
                    when (value) {
                        "thick" -> ParcaKaydirici.Bicim.KALIN
                        "thin" -> ParcaKaydirici.Bicim.INCE
                        else -> ParcaKaydirici.Bicim.STANDART
                    },
                )
                setKoyu(k.dark)
            }
        }
        v.resimde(at(t), held)
        k.parts.row(c, v, r.left, r.centerY(), r.width())
    }

    private companion object {
        const val TAKE = 0.5f
        const val LEAVE = 2.5f
        const val TAP = 3.5f
    }
}

/** loxy_check_style: a check, a choice and a line of a list are ticked one after another, and let go again. */
class CheckScene : ControlScene() {
    override val cycle = 3.8f
    override val large = 2f
    override val small = 1.05f

    override fun pose(value: String) = 2f

    override fun paint(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        for ((i, kind) in KINDS.withIndex()) {
            val q = Springs.at(t - ON - i * 0.28f, 520f, 0.62f) - Springs.at(t - OFF - i * 0.2f, 520f, 0.62f)
            val x = r.centerX() + (i - 1) * k.dp(44f)
            if (value == "aosp") {
                if (i == 0) StockLook.box(c, x, r.centerY(), clamp(q), k) else StockLook.choice(c, x, r.centerY(), clamp(q), k)
                continue
            }
            val v = k.parts.of("check $kind") { ParcaOnay(it).apply { setBicim(kind); setKoyu(k.dark) } }
            v.resimde(q)
            k.parts.middle(c, v, x, r.centerY())
        }
    }

    private companion object {
        const val ON = 0.5f
        const val OFF = 2.5f
        val KINDS = arrayOf(ParcaOnay.Bicim.DAIRE_ONAY, ParcaOnay.Bicim.RADYO, ParcaOnay.Bicim.TIK)
    }
}

/** loxy_alert_style: an alert comes over a page of Settings, its button is pressed, it goes. */
class AlertScene : ScreenScene(0.5f) {
    override val stageHeight = 262f
    override val cycle = 4f
    override val still = false
    private val card = RectF()

    override fun pose(value: String) = 1.5f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) { k.settings.show(it, s, SettingsPages.APPS, k.settings.own()) }
        val gone = Springs.at(t - HIDE, 900f, 1f)
        if (to == "aosp") {
            val seen = clamp(Springs.at(t - SHOW, 600f, 1f)) * (1f - clamp(gone))
            if (seen > 0.01f) StockLook.alert(c, s, TITLE, TEXT, Springs.at(t - SHOW, 700f, 1f), seen, k)
            return
        }
        val leaves = t >= HIDE
        val at = if (leaves) 1f - clamp(gone) else Springs.at(t - SHOW, ParcaYay.UYARI[0], ParcaYay.UYARI[1])
        if (at <= 0.01f) return
        val v = k.parts.of("alert", glass = true) {
            ParcaUyari(it).apply {
                setKoyu(k.dark)
                onizleme(
                    TITLE, TEXT,
                    listOf(
                        ParcaUyari.Dugme(StockLook.word(android.R.string.cancel), ParcaUyari.DugmeTuru.IPTAL, null),
                        ParcaUyari.Dugme(StockLook.word(android.R.string.ok), ParcaUyari.DugmeTuru.BIRINCIL, null),
                    ),
                    null, null,
                )
            }
        }
        val more = k.parts.more
        k.parts.lay(v, (s.width() * more).roundToInt(), (s.height() * more).roundToInt())
        val pressed = Springs.at(t - PRESS, 500f, 0.6f) - Springs.at(t - PRESS - 0.14f, 500f, 0.6f)
        val corner = v.resimde(at, leaves, 1, pressed, card)
        k.parts.scene(card, s)
        k.placed(c, card, corner / more, "uyari", clamp(at))
        k.parts.draw(c, v, s)
    }

    private companion object {
        const val SHOW = 0.45f
        const val PRESS = 2.4f
        const val HIDE = 2.65f
        const val TITLE = "Örnek uyarı"
        const val TEXT = "Uyarılar böyle görünür."
    }
}

/** loxy_menu_style: the round button is tapped; the menu flows out of it and back. */
class MenuScene : ScreenScene(0f) {
    override val stageHeight = 262f
    override val cycle = 3.6f
    override val still = false
    private val card = RectF()

    override fun pose(value: String) = SHOW + 0.7f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) { k.settings.show(it, s, SettingsPages.APPS, k.settings.own()) }
        val half = k.dp(SettingsPages.BUTTON / 2f)
        val x = s.right - k.dp(16f) - half
        val y = s.top + k.dp(SettingsPages.TITLE - 10f)
        val down = clamp(Springs.at(t - SHOW + 0.1f, 900f, 0.8f) - Springs.at(t - SHOW - 0.05f, 900f, 0.8f))
        if (to == "aosp") {
            k.symbol(c, ParcaSembol.DAHA, x, y, 24f + 3f * down, k.ink)
            // Android's: the finished card fades in, a little smaller at first
            val q = Springs.at(t - SHOW, 700f, 1f)
            val seen = clamp(q) * (1f - clamp(Springs.at(t - HIDE, 1200f, 1f)))
            if (seen > 0.01f) StockLook.menu(c, s.right - k.dp(16f), s.top + k.dp(56f), ROWS.map { it.first }, q, seen, k)
            return
        }
        val q = Springs.at(t - SHOW, ParcaYay.MENU[0], ParcaYay.MENU[1]) - Springs.at(t - HIDE, 520f, 1f)
        // the button becomes the menu: there is never one behind the other
        val seen = clamp(q / 0.10f)
        if (seen < 1f) k.at(k.unit * (1f + 0.08f * down)) { k.settings.button(c, x, y, k.parts.of("more", glass = true) { ParcaDugme.dahaFazla(it) }, k.settings.own(), 1f - seen) }
        if (q <= 0.002f) return
        val v = k.parts.of("menu", glass = true) { ParcaMenu(it).apply { setKoyu(k.dark) } }
        val more = k.parts.more
        if (k.parts.lay(v, (s.width() * more).roundToInt(), (s.height() * more).roundToInt())) {
            card.set(x - half - s.left, y - half - s.top, x + half - s.left, y + half - s.top)
            v.onizleme(RectF(card.left * more, card.top * more, card.right * more, card.bottom * more), ROWS.map { (name, symbol) -> ParcaMenu.Oge(name).sembol(symbol).yikici(symbol == ParcaSembol.COP) }, null)
        }
        val corner = v.resimde(q, card)
        k.parts.scene(card, s)
        k.placed(c, card, corner / more, "menu", seen)
        k.parts.draw(c, v, s)
    }

    private companion object {
        const val SHOW = 0.55f
        const val HIDE = 2.5f
        val ROWS = listOf("Paylaş" to ParcaSembol.PAYLAS, "Düzenle" to ParcaSembol.KALEM, "Kopyala" to ParcaSembol.KOPYALA, "Sil" to ParcaSembol.COP)
    }
}
