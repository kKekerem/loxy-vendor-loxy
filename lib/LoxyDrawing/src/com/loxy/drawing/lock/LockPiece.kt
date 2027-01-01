/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.lock

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import com.loxy.common.LoxyEdge
import com.loxy.parca.ParcaSembol
import com.loxy.parca.ParcaYazi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 399: the small pieces under the clock, the system's own: one colour, one shape, real values ([LockFacts]).
 *
 * A round piece is a thin ring with a gap at the top; its sign sits in the gap, its value in the middle, and how much
 * of the ring is lit says the same as the value. A wide piece is a capsule: its ring on the left, two lines beside it.
 *
 * Awake a piece lies on the system's glass, which its host puts there. Asleep the glass goes out and what is left is
 * what it says and its edge: the razor-thin line of a wide piece, the ring of a round one ([night] 0..1): nothing moves away and nothing jumps.
 */
class LockPiece {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val box = RectF()
    private val arc = RectF()
    private val signs = HashMap<Int, ParcaSembol>()
    private var u = 1f
    private var ink = Color.WHITE

    /** Where the body of [id] in the cells [cells] is: what the host lays its glass under. */
    fun body(id: String, cells: RectF, wide: Boolean, unit: Float, out: RectF): RectF {
        val gap = GAP * unit
        val h = min(cells.height(), MAX_HEIGHT * unit) - 2f * gap
        if (wide) {
            out.set(cells.left + gap, cells.centerY() - h / 2f, cells.right - gap, cells.centerY() + h / 2f)
        } else {
            val r = min(h, cells.width() - 2f * gap) / 2f
            out.set(cells.centerX() - r, cells.centerY() - r, cells.centerX() + r, cells.centerY() + r)
        }
        return out
    }

    /**
     * Draws [id] into the cells [cells]. [color]: the ink. [ground]: the colour that lies under the piece, for its edge
     * line. [night]: 0 awake .. 1 asleep. [grown]: 0..1, how far its value has come up (the ring fills on a spring).
     */
    fun draw(
        c: Canvas, id: String, cells: RectF, wide: Boolean, facts: LockFacts, unit: Float, color: Int, ground: Int,
        night: Float, grown: Float = 1f,
    ) {
        u = unit
        ink = color
        body(id, cells, wide, unit, box)
        if (wide && night > 0.01f) LoxyEdge.draw(c, box, box.height() / 2f, ground, NIGHT_LINE * night, unit)
        if (wide) wide(c, id, facts, grown) else round(c, box, id, facts, grown, true)
    }

    // ------------------------------------------------------------------ round

    private fun round(c: Canvas, b: RectF, id: String, f: LockFacts, grown: Float, words: Boolean) {
        val w = (if (words) RING else RING_SMALL) * u
        val inset = (if (words) INSET else 0f) * u + w / 2f
        arc.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val cx = b.centerX()
        val cy = b.centerY()
        val part = share(id, f)
        ring.strokeWidth = w
        if (words && wide(id) && id != EVENT) {
            // what is only read needs the width; in one cell its sign stands for it
            ring.color = tone(TRACK)
            c.drawArc(arc, 0f, 360f, false, ring)
            sign(c, sign(id, f), cx, cy, b.width() * 0.42f, ink)
            return
        }
        if (words) {
            // the gap for the sign, the same on every piece
            val r = arc.width() / 2f
            val day = if (id == DATE) SimpleDateFormat("EEE", Locale.getDefault()).format(Date(f.now)).uppercase() else ""
            val sign = if (id == DATE) wide(day, 9.5f, 700) else SIGN * u
            val half = Math.toDegrees((sign * 0.5f + 4.2f * u) / r.toDouble()).toFloat()
            val from = -90f + half
            val sweep = 360f - 2f * half
            ring.color = tone(TRACK)
            c.drawArc(arc, from, sweep, false, ring)
            if (part > 0.004f) {
                ring.color = ink
                c.drawArc(arc, from, max(0.5f, sweep * part * grown), false, ring)
            }
            val top = arc.top
            if (id == DATE) {
                text(c, day, cx, top + 3.6f * u, 9.5f, 700, ink)
            } else sign(c, sign(id, f), cx, top, SIGN * u, ink)
            val v = value(id, f)
            val size = if (v.length > 4) 12.5f else if (v.length > 3) 14.5f else 20f
            text(c, v, cx + if (v.endsWith("°")) 2.4f * u else 0f, cy + 1.2f * u + size * 0.36f * u, size, 600, if (known(id, f)) ink else tone(SECOND))
        } else {
            ring.color = tone(TRACK)
            c.drawArc(arc, 0f, 360f, false, ring)
            if (part > 0.004f) {
                ring.color = ink
                c.drawArc(arc, -90f, 360f * part * grown, false, ring)
            }
            sign(c, sign(id, f), cx, cy, b.width() * 0.46f, ink)
        }
    }

    // ------------------------------------------------------------------ wide

    private fun wide(c: Canvas, id: String, f: LockFacts, grown: Float) {
        if (id == DEVICES) return devices(c, f, grown)
        val pad = PAD * u
        val h = box.height() - 2f * pad
        val left = RectF(box.left + pad, box.top + pad, box.left + pad + h, box.bottom - pad)
        val bare = id == MUSIC || id == EVENT || id == WEATHER
        if (bare) sign(c, sign(id, f), box.left + 30f * u, box.centerY(), 27f * u, ink)
        else round(c, left, id, f, grown, false)
        val x = if (bare) box.left + 52f * u else left.right + 9f * u
        val room = box.right - 14f * u - x
        val two = lines(id, f)
        // a long name gets a little smaller before it is cut
        val size = (15.5f * room / max(room, wide(two.first, 15.5f, 600))).coerceAtLeast(13f)
        text(c, two.first, x, box.centerY() - 2.4f * u, size, 600, ink, room)
        text(c, two.second, x, box.centerY() + 14.6f * u, 12.5f, 500, tone(SECOND), room)
    }

    /** The phone and what is connected to it, a ring each. */
    private fun devices(c: Canvas, f: LockFacts, grown: Float) {
        val pad = PAD * u
        val h = box.height() - 2f * pad
        val all = ArrayList<LockFacts.Device>()
        if (f.battery >= 0) all.add(LockFacts.Device("", ParcaSembol.AKILLI_TELEFON, f.battery))
        all.addAll(f.devices)
        val n = min(all.size, max(1, ((box.width() - 2f * pad + 8f * u) / (h + 8f * u)).toInt()))
        val step = if (n > 1) min(h + 16f * u, (box.width() - 2f * pad - h) / (n - 1)) else 0f
        var x = box.centerX() - (step * (n - 1)) / 2f
        ring.strokeWidth = RING_SMALL * u
        for (i in 0 until n) {
            val r = h / 2f - ring.strokeWidth / 2f
            arc.set(x - r, box.centerY() - r, x + r, box.centerY() + r)
            ring.color = tone(TRACK)
            c.drawArc(arc, 0f, 360f, false, ring)
            ring.color = ink
            c.drawArc(arc, -90f, 360f * all[i].level / 100f * grown, false, ring)
            sign(c, all[i].symbol, x, box.centerY(), h * 0.46f, ink)
            x += step
        }
    }

    // ------------------------------------------------------------------ what a piece says

    private fun known(id: String, f: LockFacts) = value(id, f) != NOTHING

    private fun value(id: String, f: LockFacts): String = when (id) {
        BATTERY -> if (f.battery >= 0) f.battery.toString() else NOTHING
        DATE -> Calendar.getInstance().apply { timeInMillis = f.now }.get(Calendar.DAY_OF_MONTH).toString()
        ALARM -> f.alarm?.let { clock(it, f) } ?: NOTHING
        STEPS -> f.steps?.let { if (it < 10000) it.toString() else String.format(Locale.getDefault(), "%.1fb", it / 1000f) } ?: NOTHING
        WEATHER -> f.weather?.let { "${it.now}°" } ?: NOTHING
        SUN -> next(f)?.let { clock(it, f) } ?: NOTHING
        EVENT -> f.event?.let { clock(it.begin, f) } ?: NOTHING
        else -> NOTHING
    }

    private fun lines(id: String, f: LockFacts): Pair<String, String> = when (id) {
        BATTERY -> (if (f.battery >= 0) "%${f.battery}" else NOTHING) to
            if (!f.charging) "Pil" else if (f.fullIn > 0) "${long(f.fullIn)} sonra dolu" else "Şarj oluyor"
        ALARM -> f.alarm?.let { clock(it, f) to ahead(it - f.now) } ?: ("Alarm yok" to "Bugün kurulu alarm yok")
        STEPS -> f.steps?.let { String.format(Locale.getDefault(), "%,d adım", it) to String.format(Locale.getDefault(), "Hedef %,d", f.goal) }
            ?: ("Adım" to if (f.counts) "Henüz sayılmadı" else "Bu telefonda adım sayar yok")
        WEATHER -> f.weather?.let { "${it.now}° ${it.words}" to "Gün içinde ${it.low}° – ${it.high}°" } ?: ("Hava" to "Henüz okunmadı")
        SUN -> next(f)?.let { clock(it, f) to if (it == f.sunset) "Gün batımı" else "Gün doğumu" } ?: ("Güneş" to "Konum kapalı")
        EVENT -> f.event?.let { it.title to if (it.allDay) "Tüm gün" else "${clock(it.begin, f)} – ${clock(it.end, f)}" } ?: ("Etkinlik yok" to "Takvim bugün boş")
        MUSIC -> f.music?.let { it.title to it.artist } ?: ("Müzik" to "Çalan bir şey yok")
        else -> SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date(f.now)) to SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(f.now))
    }

    /** How much of the ring is lit. */
    private fun share(id: String, f: LockFacts): Float = when (id) {
        BATTERY -> f.battery / 100f
        DATE -> part(f.now, day(f.now), day(f.now) + DAY)
        // twelve hours before it rings the ring starts to fill
        ALARM -> f.alarm?.let { 1f - (it - f.now) / (DAY / 2f) } ?: 0f
        STEPS -> (f.steps ?: 0) / f.goal.toFloat()
        WEATHER -> f.weather?.let { if (it.high > it.low) (it.now - it.low) / (it.high - it.low).toFloat() else 0f } ?: 0f
        SUN -> if (f.sunrise == 0L) 0f else if (f.now in f.sunrise..f.sunset) part(f.now, f.sunrise, f.sunset) else 0f
        else -> 0f
    }.coerceIn(0f, 1f)

    private fun sign(id: String, f: LockFacts): Int = when (id) {
        BATTERY -> if (f.charging) ParcaSembol.SIMSEK else ParcaSembol.AKILLI_TELEFON
        ALARM -> ParcaSembol.ALARM
        STEPS -> ParcaSembol.ADIM
        WEATHER -> f.weather?.symbol ?: ParcaSembol.TERMOMETRE
        SUN -> ParcaSembol.GUNES
        EVENT, DATE -> ParcaSembol.TAKVIM
        else -> ParcaSembol.MUZIK
    }

    private fun next(f: LockFacts): Long? =
        if (f.sunrise == 0L) null else if (f.now < f.sunrise) f.sunrise else if (f.now < f.sunset) f.sunset else f.sunrise + DAY

    private fun clock(at: Long, f: LockFacts) = SimpleDateFormat(if (f.hours24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(at))

    private fun ahead(ms: Long): String = "${long((ms / 60_000L).toInt())} sonra"

    private fun long(minutes: Int): String =
        if (minutes < 60) "$minutes dk" else if (minutes % 60 == 0) "${minutes / 60} sa" else "${minutes / 60} sa ${minutes % 60} dk"

    private fun day(at: Long): Long = Calendar.getInstance().apply {
        timeInMillis = at
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun part(at: Long, from: Long, to: Long) = (at - from) / max(1f, (to - from).toFloat())

    // ------------------------------------------------------------------ pens

    private fun tone(share: Float) = (Color.alpha(ink) * share).roundToInt() shl 24 or (ink and 0xFFFFFF)

    private fun sign(c: Canvas, id: Int, x: Float, y: Float, size: Float, color: Int) {
        val s = signs.getOrPut(id) { ParcaSembol.of(id, ParcaSembol.Agirlik.YARI_KALIN).optik() }
        val h = size / 2f
        s.setBounds((x - h).roundToInt(), (y - h).roundToInt(), (x + h).roundToInt(), (y + h).roundToInt())
        s.setTint(color)
        s.draw(c)
    }

    private fun wide(s: String, size: Float, weight: Int): Float {
        type.typeface = ParcaYazi.yuz(weight)
        type.textSize = size * u
        return type.measureText(s)
    }

    private fun text(c: Canvas, s: String, x: Float, base: Float, size: Float, weight: Int, color: Int, room: Float = 0f) {
        type.typeface = ParcaYazi.yuz(weight)
        type.textSize = size * u
        type.color = color
        type.textAlign = if (room > 0f) Paint.Align.LEFT else Paint.Align.CENTER
        var t = s
        if (room > 0f && type.measureText(t) > room) {
            t = t.substring(0, type.breakText(t, true, room - type.measureText("…"), null)).trimEnd() + "…"
        }
        c.drawText(t, x, base, type)
    }

    companion object {
        const val BATTERY = "battery"
        const val DATE = "date"
        const val ALARM = "alarm"
        const val STEPS = "steps"
        const val WEATHER = "weather"
        const val SUN = "sun"
        const val EVENT = "event"
        const val MUSIC = "music"
        const val DEVICES = "devices"
        /** In the order they are offered; "to" what they are called. */
        val ALL = listOf(
            BATTERY to "Pil", WEATHER to "Hava", EVENT to "Etkinlik", STEPS to "Adım", ALARM to "Alarm", MUSIC to "Müzik",
            DATE to "Tarih", SUN to "Güneş", DEVICES to "Cihazlar",
        )
        fun name(id: String) = ALL.firstOrNull { it.first == id }?.second ?: "Parça"
        /** Pieces that say nothing in a ring: they need the width. */
        fun wide(id: String) = id == EVENT || id == MUSIC || id == DEVICES

        private const val NOTHING = "–"
        private const val DAY = 86_400_000L
        private const val GAP = 4f
        private const val MAX_HEIGHT = 72f
        private const val PAD = 9f
        private const val INSET = 5.5f
        private const val RING = 3.6f
        private const val RING_SMALL = 3.2f
        private const val SIGN = 12.5f
        private const val TRACK = 0.24f
        private const val SECOND = 0.66f
        /** The edge line of a piece on the AOD: there, and no brighter than what it says. */
        private const val NIGHT_LINE = 0.9f
    }
}
