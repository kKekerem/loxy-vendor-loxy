/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassShape
import com.loxy.drawing.edge.EdgeLightPainter
import com.loxy.drawing.notification.ArrivalPlan
import com.loxy.drawing.notification.DropPainter
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.pick.PickKit.Companion.lerp
import com.loxy.parca.ParcaBildirimKarti
import kotlin.math.max

/** Notification cards as LoxyNotifStyle measures them. */
internal object NotificationScenes {
    const val HEIGHT = 84f
    private val r = RectF()

    fun radius(style: String) = when (style) {
        "ios" -> 40f
        "minimal" -> 22f
        else -> 28f
    }

    fun gap(style: String) = when (style) {
        "ios" -> 16f
        "minimal" -> 4f
        else -> 6f
    }

    /** How far a card stands from the edges of the screen, beyond the system's own margin. */
    fun inset(style: String) = when (style) {
        "ios" -> 8f
        "minimal" -> -6f
        else -> 0f
    }

    fun stack(c: Canvas, s: RectF, top: Float, n: Int, style: String, alpha: Float, k: PickKit) {
        var y = top
        for (i in 0 until n) {
            val m = k.dp(16f + inset(style))
            r.set(s.left + m, y, s.right - m, y + k.dp(HEIGHT))
            card(c, r, k.dp(radius(style)), i, k, alpha)
            y = r.bottom + k.dp(gap(style))
        }
    }

    /** A card of the system's own ([ParcaBildirimKarti]) from one of the phone's apps; its words say that it is an example. */
    fun card(c: Canvas, r: RectF, radius: Float, i: Int, k: PickKit, alpha: Float = 1f, toScene: Matrix? = null) {
        if (alpha <= 0.01f) return
        k.placed(c, r, radius, "bildirim", alpha, toScene = toScene, app = hueOf(i, k))
        says(c, r, i, k, alpha)
    }

    /** What a card says, on a card of the place [r] that the picture has painted. */
    fun says(c: Canvas, r: RectF, i: Int, k: PickKit, on: Float) {
        if (on <= 0.01f || k.icons.isEmpty()) return
        val n = (i + 3) % k.icons.size
        val v = k.parts.of("notification $n", glass = true) {
            ParcaBildirimKarti(it).koyu(k.dark).veri(
                ParcaBildirimKarti.Veri().apply {
                    ikon = IconPicture(k, n)
                    baslik = k.icons[n].label
                    metin = "Örnek bildirim"
                    zaman = "şimdi"
                },
            )
        }
        // the part keeps a margin around its card
        k.parts.row(c, v, r.left - k.dp(MARGIN), r.top + k.dp(HEIGHT) / 2f, r.width() + k.dp(2f * MARGIN), on)
    }

    /** The colour of the app of card [i]. */
    fun hueOf(i: Int, k: PickKit): Int = if (k.icons.isEmpty()) 0 else k.icons[(i + 3) % k.icons.size].hue

    private const val MARGIN = 6f
}

/** How the cards of the shade look. */
class NotificationCardScene : ScreenScene(0f) {
    override val stageHeight = 316f
    private val r = RectF()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) { PanelScene.ground(it, s, k) }
        var y = s.top + k.dp(40f)
        val radius = lerp(NotificationScenes.radius(from), NotificationScenes.radius(to), p)
        val gap = lerp(NotificationScenes.gap(from), NotificationScenes.gap(to), p)
        val m = k.dp(16f + lerp(NotificationScenes.inset(from), NotificationScenes.inset(to), p))
        for (i in 0..5) {
            r.set(s.left + m, y, s.right - m, y + k.dp(NotificationScenes.HEIGHT))
            NotificationScenes.card(c, r, k.dp(radius), i, k)
            y = r.bottom + k.dp(gap)
        }
    }
}

/** How a notification arrives and leaves again: the plan the real row follows ([ArrivalPlan]). */
class NotificationArrivalScene : ScreenScene(0f) {
    override val stageHeight = 236f
    override val cycle = 3.4f
    override fun pose(value: String) = COMES + 0.9f
    override val still = false
    private val place = ArrivalPlan.Place()
    private val pose = ArrivalPlan.Pose()
    private val body = RectF()
    private val card = RectF()
    private val moved = Matrix()
    private val camera = Camera()
    private val drop = DropPainter()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.behind(c, s) {
            k.wall(it, s)
            Home.grid(it, s, k)
        }
        k.label(c, k.time, s.left + k.dp(30f), s.top + k.dp(25f), 14f, 600, if (k.wallDark) Color.WHITE else Color.BLACK, Paint.Align.LEFT)
        if (k.icons.isNotEmpty()) {
            place.unit = k.unit
            place.left = k.dp(16f)
            place.top = k.dp(44f)
            place.width = s.width() - k.dp(32f)
            place.height = k.dp(NotificationScenes.HEIGHT)
            place.radius = k.dp(28f)
            if (k.hasCamera) {
                val cut = k.cameraRect(s, body)
                place.camX = cut.centerX() - s.left
                place.camY = cut.centerY() - s.top
                place.camR = minOf(cut.width(), cut.height()) / 2f
            } else {
                place.camX = s.width() / 2f
                place.camR = 0f
            }
            place.edge = s.width()
            val n = c.save()
            c.translate(s.left, s.top)
            if (t >= COMES && t < GOES + ArrivalPlan.LEAVING) draw(c, s, to, t, k)
            c.restoreToCount(n)
        }
        k.camera(c, s)
    }

    private fun draw(c: Canvas, s: RectF, style: String, t: Float, k: PickKit) {
        if (t < GOES) ArrivalPlan.arrive(pose, style, t - COMES, place) else ArrivalPlan.leave(pose, style, t - GOES, place)
        if (style == ArrivalPlan.STOCK && t < GOES) stock(t - COMES)
        if (pose.alpha <= 0.01f) return
        drop.draw(c, pose, place)
        body.set(pose.cx - pose.width / 2f, pose.cy - pose.height / 2f, pose.cx + pose.width / 2f, pose.cy + pose.height / 2f)
        val n = c.save()
        moved.reset()
        if (pose.tilt != 0f) {
            camera.save()
            camera.setLocation(0f, 0f, DISTANCE)
            camera.rotateX(pose.tilt)
            camera.getMatrix(moved)
            camera.restore()
            moved.preTranslate(-pose.cx, -body.top)
            moved.postTranslate(pose.cx, body.top)
            c.concat(moved)
        }
        moved.postTranslate(s.left, s.top)
        if (pose.black < 1f) k.glass(c, body, pose.radius, LoxyGlassShape.HEAVY, pose.alpha, n = ROUND, toScene = moved)
        if (pose.black > 0f) k.body(c, body, pose.radius, LoxyDesign.withAlpha(Color.BLACK, pose.black * pose.alpha), ROUND)
        val on = pose.content * pose.alpha
        if (on > 0.01f) {
            c.clipPath(k.outline(body, pose.radius, ROUND))
            val z = pose.width / place.width
            c.translate(body.left + pose.slide, body.top + (pose.height - place.height * z) / 2f)
            c.scale(z, z)
            card.set(0f, 0f, place.width, place.height)
            NotificationScenes.says(c, card, 0, k, on)
        }
        c.restoreToCount(n)
    }

    /** Android's: down from the edge while it uncovers. */
    private fun stock(t: Float) {
        val q = PickKit.spring(t, 300f, 1f)
        pose.cy = PickKit.lerp(-place.height / 2f, place.cy, q)
        pose.content = clamp(q * 2f - 1f)
    }

    private companion object {
        const val COMES = 0.35f
        const val GOES = 2.6f
        /** Far enough that a card hanging back keeps nearly straight sides. */
        const val DISTANCE = -30f
        /** The row draws plain arcs, and so does the drop. */
        const val ROUND = 2f
    }
}

/** The light along the edge of the screen in the colour of the app that calls ([EdgeLightPainter]). */
class EdgeLightScene : PhoneScene() {
    override val cellZoom = 1.5f
    override val cycle = 4.2f
    override fun pose(value: String) = 2f
    override val still = false
    private val painter = EdgeLightPainter()
    private var hue = 0

    private fun colorful(c: Int): Int {
        val top = max(Color.red(c), max(Color.green(c), Color.blue(c)))
        return top - minOf(Color.red(c), Color.green(c), Color.blue(c))
    }

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, s)
        Home.grid(c, s, k)
        // the screen steps back a little, as it does at night: the light is what there is to see
        k.fill.shader = null
        k.fill.color = if (k.theme == LoxyDesign.THEME_LIGHT) 0x33000000 else 0x59000000
        c.drawRect(s, k.fill)
        if (hue == 0) hue = k.icons.take(12).maxByOrNull { colorful(it.color) }?.color ?: k.accent
        val width = k.dp(k.number("loxy_edge_width", 4).coerceIn(1, 24).toFloat())
        painter.draw(c, s, k.dp(SCREEN_RADIUS), width, k.unit, to, hue, t - 0.25f, t - 3.2f)
    }
}
