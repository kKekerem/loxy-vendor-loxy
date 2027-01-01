/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyKeys
import com.loxy.drawing.panel.ControlBoard
import com.loxy.drawing.panel.PanelPlan
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import com.loxy.drawing.pick.PickKit.Companion.spring
import com.loxy.parca.ParcaBaglantiGrubu
import com.loxy.parca.ParcaDenetimKontrolu
import com.loxy.parca.ParcaDenetimTahtasi
import com.loxy.parca.ParcaMedyaKutusu
import com.loxy.parca.ParcaSembol
import com.loxy.parca.ParcaSutunKaydirici
import com.loxy.parca.ParcaTahta
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The control panel in a picture: the very parts of the panel (LoxyParca), in the places the panel gives them
 * ([ControlBoard], ParcaTahta). Between two options every part glides to its new place and size.
 */
internal class PanelPainter {
    class Look(
        val corner: Float, val upright: Boolean, val below: Boolean, val media: String, val net: Boolean, val columns: Int,
        /** A picture without room for the whole board shows as many whole rows as this; 0 = all. */
        val rows: Int = 0,
    )

    private class Part(val id: String, val r: RectF, val radius: Float)

    /** The real controls, never in a window: they are measured and drawn where the picture wants them. */
    private class Controls(k: PickKit) {
        private val context = k.context
        private val accent = k.accent
        private val media = ParcaMedyaKutusu(context).calan("Şarkı", "Sanatçı", true).also { m ->
            // buttons that lead somewhere are not pale
            for (i in intArrayOf(ParcaMedyaKutusu.GERI, ParcaMedyaKutusu.OYNAT, ParcaMedyaKutusu.ILERI, ParcaMedyaKutusu.CIKIS)) m.dugme(i) {}
        }
        private val net = ParcaBaglantiGrubu(context).sayi(NET.size).also { g ->
            NET.forEachIndexed { i, spec -> g.kontrol(i).look(spec, spec == "internet" || spec == "bt") }
        }
        private val light = ParcaSutunKaydirici(context)
            .semboller(ParcaSembol.GUNES_KUCUK, ParcaSembol.GUNES_KUCUK, ParcaSembol.GUNES).seviye(k.parts.brightness())
        private val sound = ParcaSutunKaydirici(context)
            .semboller(ParcaSembol.HOPARLOR_KAPALI, ParcaSembol.HOPARLOR_1, ParcaSembol.HOPARLOR_2, ParcaSembol.HOPARLOR_3).seviye(k.parts.volume())
        private val tiles = HashMap<String, ParcaDenetimKontrolu>()
        private var cover: Bitmap? = null

        fun of(id: String): View = when (id) {
            ControlBoard.NET -> net
            ControlBoard.MEDIA -> media
            ControlBoard.LIGHT -> light
            ControlBoard.SOUND -> sound
            else -> tiles.getOrPut(id) { ParcaDenetimKontrolu(context).pay(0f).look(id, id in ON) }
        }

        /** A piece of the wallpaper stands for the album's picture. */
        fun cover(wall: Bitmap?) {
            if (wall === cover) return
            cover = wall
            media.kapak(wall, null)
        }

        private fun ParcaDenetimKontrolu.look(spec: String, on: Boolean) =
            sembol(ControlBoard.symbol(spec)).renk(ControlBoard.color(spec) ?: accent).acik(on)
    }

    private var controls: Controls? = null
    private var madeFor = 0
    private val r = RectF()

    fun look(k: PickKit, key: String = "", value: String = "", rows: Int = 0): Look {
        fun v(name: String, def: String) = if (name == key) value else k.choice(name, def)
        // where the sliders stand is only asked when they lie
        val upright = key != LoxyKeys.QS_SLIDER_POSITION && v(SLIDERS, "vertical") != "horizontal"
        return Look(
            if (v(LoxyKeys.QS_TILE_SHAPE, "ios") == "rounded") ControlBoard.SOFT else ControlBoard.ROUND, upright,
            v(LoxyKeys.QS_SLIDER_POSITION, "top") == "bottom", v(MEDIA, "large"), v(CONNECTED, "1") != "0",
            k.number(COLUMNS, 4).coerceIn(2, 6), rows,
        )
    }

    /** A few controls alone, large enough to tell their shape: three in a row, two rows. */
    fun tiles(c: Canvas, b: RectF, l: Look, k: PickKit) {
        val gap = k.dp(9f)
        val side = min((b.height() - k.dp(22f) - gap) / 2f, (b.width() - k.dp(28f) - 2 * gap) / 3f)
        SAMPLE.take(6).forEachIndexed { i, id ->
            val x = b.centerX() + (i % 3 - 1f) * (side + gap)
            val y = b.centerY() + (i / 3 - 0.5f) * (side + gap)
            r.set(x - side / 2f, y - side / 2f, x + side / 2f, y + side / 2f)
            // the inside of a control is measured in dp of its cell
            k.at(k.unit * side / k.dp(ParcaTahta.HUCRE)) { part(c, id, r, side * l.corner, 1f, k) }
        }
    }

    /** The panel at rest, [top] dp below the top of the screen [s]; [p] 0..1 on the way from one look to the other. */
    fun draw(c: Canvas, s: RectF, a: Look, b: Look, p: Float, k: PickKit, top: Float = 84f, alpha: Float = 1f) {
        if (alpha <= 0.01f) return
        val pa = parts(s, a, top, k)
        val pb = if (a === b) pa else parts(s, b, top, k)
        val q = clamp(p)
        for (y in pb) {
            val x = pa.firstOrNull { it.id == y.id }
            if (x == null) {
                part(c, y.id, y.r, y.radius, alpha * clamp(2f * q - 1f), k)
            } else {
                r.set(lerp(x.r.left, y.r.left, p), lerp(x.r.top, y.r.top, p), lerp(x.r.right, y.r.right, p), lerp(x.r.bottom, y.r.bottom, p))
                part(c, y.id, r, lerp(x.radius, y.radius, q), alpha, k)
            }
        }
        for (x in pa) if (pb.none { it.id == x.id }) part(c, x.id, x.r, x.radius, alpha * clamp(1f - 2f * q), k)
    }

    /** Lower end of the board on the screen [s]. */
    fun bottom(s: RectF, l: Look, k: PickKit, top: Float = 84f): Float = parts(s, l, top, k).maxOf { it.r.bottom }

    private val pose = PanelPlan.Pose()

    /** The panel on its way: every part where [PanelPlan] has it at [q]. */
    fun opening(c: Canvas, s: RectF, l: Look, style: String, q: Float, side: Int, k: PickKit, top: Float = 84f) {
        if (q <= 0.001f) return
        val all = parts(s, l, top, k)
        val hang = s.top + k.dp(top)
        val tall = all.maxOf { it.r.bottom } - s.top
        val unit = k.unit
        for (x in all) {
            PanelPlan.pose(pose, style, q, x.r.left - s.left, x.r.top - s.top, x.r.width(), x.r.height(), s.width(), tall, hang - s.top, side)
            if (pose.alpha <= 0.01f) continue
            val cx = x.r.centerX() + pose.x
            val cy = x.r.centerY() + pose.y
            val w = x.r.width() * pose.scale / 2f
            val h = x.r.height() * pose.scale / 2f
            r.set(cx - w, cy - h, cx + w, cy + h)
            // the inside of a part is measured in dp: a smaller dp is a smaller part
            k.at(unit * pose.scale) { part(c, x.id, r, x.radius * pose.scale, pose.alpha, k) }
        }
    }

    /** The user's own controls, as many as a picture has room for; an app's own has no symbol here and is left out. */
    private fun tiles(k: PickKit, net: Boolean): List<Pair<String, Boolean>> {
        val own = k.choice(TILES, "").split(',').filter { ControlBoard.symbol(it) != 0 && !(net && it in NET) }.distinct()
        return (own + SAMPLE.filterNot { it in own }).take(8).map { it to false }
    }

    private fun parts(s: RectF, l: Look, top: Float, k: PickKit): List<Part> {
        val own = tiles(k, l.net)
        var n = own.size
        var order: List<ControlBoard.Piece>
        var plan: ParcaTahta
        do {
            order = ControlBoard.order(l.net, l.media, l.upright, l.below, true, l.columns, own.take(n))
            val o = order
            plan = ParcaTahta(IntArray(o.size) { o[it].w }, IntArray(o.size) { o[it].h }, BooleanArray(o.size) { o[it].end }, l.columns)
        } while (l.rows > 0 && plan.satirSayisi() > l.rows && n-- > 0)
        // on a narrow screen or with more columns cells and gaps shrink together, as in ParcaDenetimTahtasi
        val whole = k.dp(l.columns * ParcaTahta.HUCRE + (l.columns - 1) * ParcaTahta.ARA)
        val f = min(1f, (s.width() - 2 * k.dp(SIDE)) / whole)
        val cell = k.dp(ParcaTahta.HUCRE) * f
        val step = cell + k.dp(ParcaTahta.ARA) * f
        val left = s.centerX() - whole * f / 2f
        val y0 = s.top + k.dp(top)
        return order.mapIndexed { i, p ->
            val x = left + plan.sutun(i) * step
            val y = y0 + plan.satir(i) * step
            Part(p.id, RectF(x, y, x + (min(p.w, l.columns) - 1) * step + cell, y + (p.h - 1) * step + cell), cell * l.corner)
        }
    }

    /** The real control over the glass that the panel has under it. */
    private fun part(c: Canvas, id: String, r: RectF, radius: Float, alpha: Float, k: PickKit) {
        if (alpha <= 0.01f || r.width() < 1f || r.height() < 1f) return
        val made = k.mark.hashCode() * 31 + k.accent
        val have = controls?.takeIf { madeFor == made } ?: Controls(k).also { controls = it; madeFor = made }
        if (id == ControlBoard.MEDIA) have.cover(k.wallpaper)
        k.placed(c, r, radius, "denetim_merkezi", alpha)
        val v = have.of(id)
        val f = k.parts.more
        k.parts.lay(v, (r.width() * f).roundToInt(), (r.height() * f).roundToInt())
        ParcaDenetimTahtasi.resimde(v, radius * f, k.dark)
        k.parts.draw(c, v, r, alpha)
    }

    companion object {
        const val SLIDERS = "loxy_qs_slider_style"
        const val MEDIA = "loxy_qs_media_size"
        const val LAYOUT = "loxy_qs_layout"
        const val CONNECTED = "loxy_qs_connectivity"
        const val COLUMNS = "loxy_qs_columns"
        /** The system's own list of the user's controls. */
        private const val TILES = "sysui_qs_tiles"
        /** Room beside the board (QuickSettingsShade.Dimensions). */
        private const val SIDE = 16f
        private val NET = listOf("internet", "bt", "airplane", "hotspot")
        private val SAMPLE = listOf("flashlight", "rotation", "dnd", "battery", "location", "dark", "screenrecord", "qr_code_scanner")
        /** What is on in the picture: the state of the phone at this moment is not what is chosen here. */
        private val ON = setOf("flashlight", "location")
    }
}

/** The panel over the home screen, as the choice makes it. */
class PanelScene(private val key: String) : ScreenScene(0f) {
    override val stageHeight = 392f
    private val panel = PanelPainter()
    private val card = RectF()

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        if (key != LoxyKeys.QS_TILE_SHAPE) return super.cell(c, r, value, t, k)
        card.set(r.left + k.dp(9f), r.top + k.dp(1f), r.right - k.dp(9f), r.bottom)
        k.framed(c, card, k.dp(21f)) {
            k.behind(c, card) { ground(it, card, k) }
            panel.tiles(c, card, panel.look(k, key, value), k)
        }
    }

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) { ground(it, s, k) }
        // whole rows with room under them: a control never ends on the picture's edge
        val a = panel.look(k, key, from, ROWS)
        val b = if (from == to) a else panel.look(k, key, to, ROWS)
        val whole = ROWS * ParcaTahta.HUCRE + (ROWS - 1) * ParcaTahta.ARA
        val f = min(1f, ((k.windowBottom - s.top) / k.dp(1f) - TOP - UNDER) / whole)
        k.at(k.unit * f) { panel.draw(c, s, a, b, p, k, top = TOP / f) }
        k.label(c, k.time, s.left + k.dp(28f), s.top + k.dp(42f), 20f, 600, k.ink, Paint.Align.LEFT)
    }

    companion object {
        private const val ROWS = 4
        private const val TOP = 62f
        private const val UNDER = 24f

        fun ground(c: Canvas, s: RectF, k: PickKit, alpha: Float = 1f) {
            k.wall(c, s)
            k.fill.shader = null
            k.fill.color = LoxyDesign.withAlpha(if (k.theme == LoxyDesign.THEME_LIGHT) Color.WHITE else Color.BLACK, 0.5f * alpha)
            c.drawRect(s, k.fill)
        }
    }
}

/** One panel, or two: pulled down on the left it is the notifications, on the right the controls. */
class PanelLayoutScene : PhoneScene() {
    override val cycle = 6f
    override fun pose(value: String) = 4.5f
    private val panel = PanelPainter()
    private val r = RectF()

    override fun rest(value: String, t: Float): String? = when {
        t < 0.3f || t > 5.95f -> "shut"
        value == "dual" -> if (t > 1.15f && t < 2.5f) "news" else if (t > 3.95f && t < 5.3f) "controls" else null
        else -> if (t > 1.15f && t < 5.3f) "open" else null
    }

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val dual = to == "dual"
        val first = spring(t - 0.5f, 200f, 0.95f) - spring(t - 2.5f, 260f, 1f)
        val second = spring(t - 3.3f, 200f, 0.95f) - spring(t - 5.3f, 260f, 1f)
        val shown = clamp(if (dual) first + second else spring(t - 0.5f, 200f, 0.95f) - spring(t - 5.3f, 260f, 1f))
        k.behind(c, s) {
            k.wall(it, s)
            Home.grid(it, s, k, alpha = 1f - 0.85f * shown)
            if (shown > 0.01f) {
                k.fill.shader = null
                k.fill.color = LoxyDesign.withAlpha(if (k.theme == LoxyDesign.THEME_LIGHT) Color.WHITE else Color.BLACK, 0.5f * shown)
                it.drawRect(s, k.fill)
            }
        }
        val look = panel.look(k)
        if (dual) {
            down(c, s, first) { NotificationScenes.stack(c, s, s.top + k.dp(84f), 5, "pixel", clamp(first), k) }
            down(c, s, second) { panel.draw(c, s, look, look, 1f, k, alpha = clamp(second)) }
            finger(c, s, s.left + s.width() * 0.2f, t - 0.3f, k)
            finger(c, s, s.right - s.width() * 0.2f, t - 3.1f, k)
        } else {
            down(c, s, shown) {
                panel.draw(c, s, look, look, 1f, k, alpha = shown)
                NotificationScenes.stack(c, s, panel.bottom(s, look, k) + k.dp(24f), 3, "pixel", shown, k)
            }
            finger(c, s, s.centerX(), t - 0.3f, k)
        }
    }

    private inline fun down(c: Canvas, s: RectF, q: Float, draw: () -> Unit) {
        if (q <= 0.01f) return
        c.save()
        c.translate(0f, -(1f - q) * s.height() * 0.16f)
        draw()
        c.restore()
    }

    private fun finger(c: Canvas, s: RectF, x: Float, t: Float, k: PickKit) {
        if (t <= 0f || t > 0.7f) return
        val on = clamp(t / 0.12f) * clamp((0.7f - t) / 0.2f)
        k.fill.shader = null
        k.fill.color = LoxyDesign.withAlpha(k.ink, 0.35f * on)
        c.drawCircle(x, s.top + k.dp(20f) + s.height() * 0.3f * spring(t - 0.1f, 120f, 1f), k.dp(30f), k.fill)
    }
}

/** How the panel opens: pulled down by a finger, let go halfway, and pushed up again. */
class PanelOpeningScene : PhoneScene() {
    override val cycle = 4.4f
    override fun pose(value: String) = LET_GO + 0.04f
    private val panel = PanelPainter()

    override fun rest(value: String, t: Float): String? =
        if (t < DOWN || t > UP + 0.75f) "shut" else if (t > LET_GO + 1.1f && t < UP) "open" else null

    private fun progress(style: String, t: Float): Float {
        val k = PanelPlan.stiffness(style)
        val z = PanelPlan.damping(style)
        val pulled = HALF * (1f - (1f - clamp((t - DOWN) / (LET_GO - DOWN))).let { it * it })
        if (t < LET_GO) return pulled
        // the finger's speed carries on: the spring starts a moment inside its way
        val open = lerp(HALF, 1f, spring(t - LET_GO + 0.02f, k, z))
        return if (t < UP) open else 1f - spring(t - UP, k * 1.2f, 1f)
    }

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val q = progress(to, t)
        val dim = clamp(q / 0.32f)
        k.behind(c, s) {
            k.wall(it, s)
            Home.grid(it, s, k, alpha = 1f - 0.9f * dim)
            if (dim > 0.01f) {
                k.fill.shader = null
                k.fill.color = LoxyDesign.withAlpha(if (k.theme == LoxyDesign.THEME_LIGHT) Color.WHITE else Color.BLACK, 0.5f * dim)
                it.drawRect(s, k.fill)
            }
        }
        val one = k.choice(PanelPainter.LAYOUT, "dual") != "dual"
        panel.opening(c, s, panel.look(k), to, q, if (one) 0 else 1, k)
        if (t > DOWN - 0.1f && t < LET_GO + 0.2f) {
            val on = clamp((t - DOWN + 0.1f) / 0.1f) * clamp((LET_GO + 0.2f - t) / 0.2f)
            k.fill.shader = null
            k.fill.color = LoxyDesign.withAlpha(k.ink, 0.3f * on)
            c.drawCircle(if (one) s.centerX() else s.right - s.width() * 0.2f, s.top + k.dp(24f) + k.dp(620f) * min(q, HALF), k.dp(30f), k.fill)
        }
    }

    private companion object {
        const val DOWN = 0.5f
        const val LET_GO = 1.05f
        const val UP = 3.3f
        const val HALF = 0.46f
    }
}
