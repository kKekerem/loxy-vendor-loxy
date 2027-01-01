/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.drawing.island.IslandAlert
import com.loxy.common.LoxyGlassShape
import com.loxy.drawing.key.KeyMotion
import com.loxy.drawing.Springs
import com.loxy.drawing.key.KeyPainter
import com.loxy.drawing.power.PowerPainter
import com.loxy.drawing.power.PowerPlan
import com.loxy.drawing.power.PowerPose
import com.loxy.drawing.power.PowerSlot
import com.loxy.drawing.volume.VolumePainter
import com.loxy.drawing.volume.VolumePlan
import kotlin.math.max
import kotlin.math.min

/**
 * Item 317.16: the side of the phone with a key; it goes in and the screen answers, drawn by the system's own
 * [KeyPainter].
 */
class KeyScene : PickScene() {
    override val stageHeight = 262f
    override val cycle = 2.8f
    override fun pose(value: String) = PRESS + 0.16f
    private val painter = KeyPainter()
    private val box = RectF()
    private val screen = RectF()
    private val lens = RectF()

    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        box.set(r.left + k.dp(9f), r.top + k.dp(1f), r.right - k.dp(9f), r.bottom)
        k.framed(c, box, k.dp(21f)) { side(c, box, value, t, 0.9f, k) }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) = side(c, r, to, t % cycle, 1.7f, k)

    private fun side(c: Canvas, b: RectF, kind: String, t: Float, scale: Float, k: PickKit) = k.at(k.unit * scale) {
        val u = k.unit
        // the key stands well inside the picture, so that the screen's answer is in the middle of it
        val edge = b.right - b.width() * 0.24f
        val y = b.centerY()
        val h = k.screenHeight * u
        screen.set(edge - k.screenWidth * u, y - h * AT, edge, y + h * (1f - AT))
        k.fill.shader = null
        k.fill.color = k.ground
        c.drawRect(b, k.fill)
        val whole = c.save()
        c.clipRect(b.left, b.top, edge, b.bottom)
        k.behind(c, screen) {
            // mirrored past the edge: a lens that is half outside has something to bend there
            it.save()
            it.scale(-1f, 1f, edge, 0f)
            k.wall(it, screen)
            it.restore()
            k.wall(it, screen)
            Home.grid(it, screen, k, named = false)
        }
        val m = KeyMotion(kind)
        m.press(PRESS)
        val half = KeyPainter.half(true) * u
        val down = if (t < PRESS) 0f else 1f - PickKit.clamp((t - PRESS - 0.14f) / 0.12f)
        if (kind == KeyPainter.GLASS) {
            val out = m.out(t)
            if (out > 0.004f) {
                KeyPainter.lens(out, u, half, lens)
                lens.set(edge - lens.right, y - lens.bottom, edge - lens.left, y - lens.top)
                k.glass(c, lens, lens.width() / 2f, LoxyGlassShape.LIGHT)
            }
        } else if (kind != KeyPainter.OFF) {
            c.save()
            c.translate(edge, y)
            c.rotate(180f)
            painter.draw(c, kind, u, half, m, t, screen.bottom - y, y - screen.top, screen.width())
            c.restore()
        }
        c.restoreToCount(whole)
        // the frame and its key
        k.fill.shader = null
        k.fill.color = Color.BLACK
        c.drawRect(edge, b.top, edge + k.dp(5f), b.bottom, k.fill)
        k.fill.color = METAL
        c.drawRect(edge + k.dp(5f), b.top, edge + k.dp(9f), b.bottom, k.fill)
        val x = edge + k.dp(9f) - k.dp(2.4f) * down
        k.fill.color = LoxyDesign.tint(METAL, Color.WHITE, 0.28f)
        c.save()
        c.clipRect(edge + k.dp(9f), b.top, b.right, b.bottom)
        c.drawRoundRect(x - k.dp(4f), y - half, x + k.dp(4.4f), y + half, k.dp(3.4f), k.dp(3.4f), k.fill) // parca: telefonun kendi tuşu
        c.restore()
    }

    private companion object {
        const val PRESS = 0.45f
        const val AT = 0.42f
        const val METAL = 0xFF55575E.toInt() // parca: telefonun metal kenarı
    }
}

/**
 * Item 317.15: the power menu over the home screen, laid out and moved by the system's own [PowerPlan] and drawn by its
 * [PowerPainter]: it comes out of the key, does what it is for, and goes back.
 */
class PowerScene : PhoneScene() {
    override val cycle = 5.2f
    override fun pose(value: String) = 2f
    private val pose = PowerPose()
    private val r = RectF()
    private var painter: PowerPainter? = null
    private val plans = HashMap<String, List<PowerSlot>>()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val art = painter ?: PowerPainter { k.face(it) }.also {
            painter = it
            it.picture = { on, item, at, color -> k.system(on, PICTURES[item], at, color) }
        }
        val dim = Springs.at(t - SHOW, 170f, 1f) - Springs.at(t - HIDE, 260f, 1f)
        k.behind(c, s) {
            k.wall(it, s)
            Home.grid(it, s, k)
            k.fill.shader = null
            k.fill.color = LoxyDesign.withAlpha(Color.BLACK, PowerPlan.DIM * PickKit.clamp(dim))
            it.drawRect(s, k.fill)
        }
        if (to == PowerPlan.PILLS) return android(c, s, t, k, art)
        val w = k.screenWidth
        val h = k.screenHeight
        val key = h * KEY
        val plan = plans.getOrPut(to) { PowerPlan.of(to, KINDS, w, h, key) { art.rowWidth(NAMES[it]) } }
        val chosen = if (to == PowerPlan.CIRCLES) Springs.at(t - ACT, 260f, 0.8f) else 0f
        plan.forEachIndexed { i, slot ->
            val spring = PowerPlan.coming(i)
            val at = Springs.at(t - SHOW, spring[0], spring[1]) - Springs.at(t - HIDE, PowerPlan.GOING[0], PowerPlan.GOING[1])
            if (at <= 0.002f) return@forEachIndexed
            PowerPlan.pose(slot, at, h, w + 26f, key, pose)
            one(c, s, slot, i, t, chosen, k, art)
        }
    }

    private fun one(c: Canvas, s: RectF, slot: PowerSlot, order: Int, t: Float, chosen: Float, k: PickKit, art: PowerPainter) {
        val first = slot.role == PowerPlan.LARGE && order == 0
        var x = pose.x
        var y = pose.y
        var size = pose.scale
        var alpha = pose.alpha
        if (chosen > 0f) {
            if (first) {
                y = PickKit.lerp(y, k.screenHeight * 0.42f, chosen)
                size *= 1f + 0.2f * chosen
            } else {
                alpha *= 1f - PickKit.clamp(chosen * 1.6f)
                size *= 1f - 0.2f * PickKit.clamp(chosen)
            }
        }
        if (alpha <= 0.01f) return
        k.at(k.unit * size) {
            val u = k.unit
            val cx = s.left + x * u / size
            val cy = s.top + y * u / size
            val open = PickKit.clamp(Springs.at(t - SHOW - 0.05f, PowerPlan.OPENING[0], PowerPlan.OPENING[1]))
            var w = slot.w
            var h = slot.h
            if (slot.role == PowerPlan.TRACK) w = PickKit.lerp(h, w, open)
            if (slot.role == PowerPlan.UPRIGHT) h = PickKit.lerp(w, h, open)
            r.set(cx - w * u / 2f, cy - h * u / 2f, cx + w * u / 2f, cy + h * u / 2f)
            k.glass(c, r, min(r.width(), r.height()) / 2f, LoxyGlassShape.HEAVY, alpha)
            val pull = Springs.at(t - ACT, 60f, 1f)
            when (slot.role) {
                PowerPlan.TRACK -> art.track(c, r, u, pull, open, t - SHOW, "kapatmak için kaydırın", 0, alpha)
                PowerPlan.UPRIGHT -> art.upright(c, r, u, pull, open, t - SHOW, 0, 1, alpha)
                PowerPlan.LARGE -> {
                    art.circle(c, r, slot.item, PowerPainter.ink(KINDS[slot.item]), alpha)
                    val swap = if (first) PickKit.clamp(chosen * 2f) else 0f
                    if (swap < 1f) art.name(c, NAMES[slot.item], cx, r.bottom + 10f * u, 190f * u, 16f * u, 500, alpha * (1f - swap))
                    if (swap > 0f) art.name(c, "Kapatmak için yeniden dokun", cx, r.bottom + 10f * u, 190f * u, 16f * u, 500, alpha * swap)
                }
                PowerPlan.SMALL -> {
                    art.circle(c, r, slot.item, Color.WHITE, alpha)
                    art.name(c, NAMES[slot.item], cx, r.bottom + 7f * u, 88f * u, 12.5f * u, 500, 0.86f * alpha)
                }
                PowerPlan.ROW -> art.row(c, r, u, NAMES[slot.item], slot.item, PowerPainter.ink(KINDS[slot.item]), alpha)
                else -> art.words(c, "İptal", cx, cy, 16.5f * u, 500, android.graphics.Paint.Align.CENTER, alpha)
            }
        }
    }

    /** Android's own menu: a card with a round button for every action. */
    private fun android(c: Canvas, s: RectF, t: Float, k: PickKit, art: PowerPainter) {
        val at = PickKit.clamp(Springs.at(t - SHOW, 420f, 1f) - Springs.at(t - HIDE, 520f, 1f))
        if (at <= 0.01f) return
        val card = if (k.theme == LoxyDesign.THEME_LIGHT) 0xFFF3F1F5.toInt() else 0xFF1F1F22.toInt() // parca: Android'in kendi görünümü
        val side = PickKit.lerp(0.94f, 1f, at) * k.dp(290f)
        r.set(s.centerX() - side / 2f, s.centerY() - side / 2f, s.centerX() + side / 2f, s.centerY() + side / 2f)
        k.body(c, r, k.dp(34f), LoxyDesign.withAlpha(card, at))
        val order = intArrayOf(2, 3, 0, 1)
        for (i in 0 until 4) {
            val x = s.centerX() + (i % 2 - 0.5f) * side * 0.46f
            val y = s.centerY() + (i / 2 - 0.5f) * side * 0.46f - k.dp(10f)
            val d = side * 0.27f
            box.set(x - d / 2f, y - d / 2f, x + d / 2f, y + d / 2f)
            k.body(c, box, d / 2f, LoxyDesign.withAlpha(if (i == 0) PowerPainter.RED else LoxyDesign.tint(card, k.ink, 0.12f), at))
            art.circle(c, box, order[i], if (i == 0) Color.WHITE else k.ink, at)
            k.label(c, NAMES[order[i]], x, box.bottom + k.dp(21f), 13f, 500, LoxyDesign.withAlpha(k.ink, at), maxWidth = side * 0.44f)
        }
    }

    private val box = RectF()

    private companion object {
        const val SHOW = 0.5f
        const val ACT = 2.3f
        const val HIDE = 3.8f
        const val KEY = 0.42f
        val KINDS = intArrayOf(PowerPlan.KIND_POWER_OFF, PowerPlan.KIND_RESTART, PowerPlan.KIND_OTHER, PowerPlan.KIND_OTHER)
        val NAMES = arrayOf("Kapat", "Yeniden başlat", "Acil durum", "Kilitle")
        val PICTURES = arrayOf("ic_lock_power_off_round", "ic_restart_round", "ic_faster_emergency", "ic_lock_lockdown_round")
    }
}

/** Item 317.14: the volume keys are pressed twice; each kind answers as the system does ([VolumePlan], [VolumePainter]). */
class VolumeScene : PhoneScene() {
    override val cycle = 5f
    override fun pose(value: String) = 2.3f
    private val r = RectF()
    private val base = RectF()
    private val col = RectF()
    private val dots = RectF()
    private var art: VolumePainter? = null

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val a = art ?: VolumePainter(object : VolumePainter.Picture {
            override fun draw(c: Canvas, stream: Int, step: Int, r: RectF, color: Int) = k.system(c, PICTURES[stream][step], r, color)
        }).also { art = it }
        a.light = k.theme == LoxyDesign.THEME_LIGHT
        k.behind(c, s) {
            // mirrored past the edges, for the glass that is half outside
            for (x in floatArrayOf(s.left, s.right)) {
                it.save()
                it.scale(-1f, 1f, x, 0f)
                k.wall(it, s)
                it.restore()
            }
            k.wall(it, s)
            Home.grid(it, s, k)
        }
        val u = s.width() / 393f
        val y = s.top + s.height() * KEY
        val level = 0.24f + 0.13f * Springs.at(t - PRESS - 0.1f, 900f, 0.85f) + 0.13f * Springs.at(t - AGAIN, 900f, 0.85f)
        val show = Springs.at(t - PRESS, 158f, 0.7f) - Springs.at(t - HIDE, 158f, 1f)
        when (to) {
            VolumePlan.CAPSULE, VolumePlan.STREAMS -> {
                if (show <= 0.01f) return
                val streams = to == VolumePlan.STREAMS
                val full = if (streams) 1f else 1f - Springs.at(t - 2.5f, 158f, 0.9f)
                val open = if (streams) Springs.at(t - 1.7f, 158f, 0.7f) - Springs.at(t - HIDE + 0.25f, 158f, 1f) else 0f
                VolumePlan.capsule(base, show, full, 0f, u, s.right, y)
                VolumePlan.card(r, base, open, u)
                k.placed(c, r, VolumePlan.cardRadius(r, open, u), "ses_paneli")
                if (!streams) return a.level(c, r, u, level, 0, full, 1f)
                VolumePlan.more(dots, base, show, open, full, u)
                if (!dots.isEmpty) {
                    k.placed(c, dots, dots.width() / 2f, "ses_paneli")
                    a.more(c, dots, dots.width() / (40f * u))
                }
                val others = PickKit.clamp(open)
                if (others < 0.02f) return a.level(c, r, u, level, 0, full, 1f)
                for (i in 0 until 4) {
                    VolumePlan.column(col, r, i, 4, u)
                    a.stream(c, col, u, if (i == 0) level else LEVELS[i], i, NAMES[i], k.face(600), others)
                }
            }
            VolumePlan.DROP -> {
                if (show <= 0.01f) return
                VolumePlan.drop(r, show, 0f, u, s.right, y)
                k.placed(c, r, r.width() / 2f, "ses_paneli")
                a.drop(c, r, u, s.right, level, 0, show)
            }
            "left", "right" -> panel(c, s, t, to == "left", level, k, a)
            else -> island(c, s, t, level, k, a)
        }
    }

    /** The panel at the edge: the ringer's button, the level, the settings. */
    private fun panel(c: Canvas, s: RectF, t: Float, left: Boolean, level: Float, k: PickKit, a: VolumePainter) {
        val at = Springs.at(t - PRESS, 380f, 0.78f) - Springs.at(t - HIDE, 420f, 1f)
        if (at <= 0.01f) return
        val dir = if (left) -1f else 1f
        val edge = if (left) s.left else s.right
        val w = k.dp(64f)
        val h = k.dp(392f)
        val y = s.top + s.height() * 0.45f
        val cx = edge - dir * (w / 2f + k.dp(12f)) + dir * (w + k.dp(16f)) * (1f - at)
        r.set(cx - w / 2f, y - h / 2f, cx + w / 2f, y + h / 2f)
        k.placed(c, r, k.dp(32f), "ses_paneli")
        val b = k.dp(48f)
        col.set(cx - b / 2f, r.top + k.dp(8f), cx + b / 2f, r.top + k.dp(8f) + b)
        a.body(c, col, b / 2f, a.groove(1f), k.unit)
        col.inset(k.dp(13f), k.dp(13f))
        k.system(c, "ic_audio_ring_notif", col, a.ink(1f))
        col.set(cx - b / 2f, r.top + k.dp(64f), cx + b / 2f, r.bottom - k.dp(60f))
        a.body(c, col, b / 2f, a.groove(1f), k.unit)
        a.level(c, col, k.unit, level, 0, 1f, 1f, false)
        dots.set(cx - b / 2f, r.bottom - k.dp(54f), cx + b / 2f, r.bottom - k.dp(6f))
        a.more(c, dots, 1f)
    }

    /** The island beside the camera shows it. */
    private fun island(c: Canvas, s: RectF, t: Float, level: Float, k: PickKit, a: VolumePainter) {
        k.camera(c, s)
        k.cameraRect(s, col)
        col.offset(-s.left, -s.top)
        c.save()
        c.translate(s.left, s.top)
        alert.draw(c, s.width(), col, k.cameraOnEdge, t - PRESS, HIDE - PRESS, k.unit)
        val on = alert.seen
        if (on > 0.01f) {
            a.symbol(c, 0, level, alert.icon, LoxyDesign.withAlpha(Color.WHITE, on))
            val v = alert.value
            val bar = k.dp(6f)
            col.set(v.left, v.centerY() - bar / 2f, v.right, v.centerY() + bar / 2f)
            a.body(c, col, bar / 2f, LoxyDesign.withAlpha(Color.WHITE, 0.26f * on), k.unit)
            col.right = col.left + max(bar, v.width() * level)
            a.body(c, col, bar / 2f, LoxyDesign.withAlpha(Color.WHITE, on), k.unit)
        }
        c.restore()
    }

    private val alert = IslandAlert()

    private companion object {
        const val PRESS = 0.5f
        const val AGAIN = 1.15f
        const val HIDE = 4f
        const val KEY = 0.29f
        val LEVELS = floatArrayOf(0f, 0.7f, 0.55f, 0.85f)
        val NAMES = arrayOf("Medya", "Zil", "Bildirim", "Alarm")
        val PICTURES = arrayOf(
            arrayOf("ic_audio_media_mute", "ic_audio_media", "ic_audio_media"),
            arrayOf("ic_audio_ring_notif_mute", "ic_audio_ring_notif", "ic_audio_ring_notif"),
            arrayOf("ic_notifications", "ic_notifications", "ic_notifications"),
            arrayOf("ic_audio_alarm_mute", "ic_audio_alarm", "ic_audio_alarm"),
        )
    }
}
