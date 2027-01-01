package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyDesign
import kotlin.math.min

/** Item 404.2: what gives a glass card its colour, on notifications over the user's own wallpaper. */
class CardHueScene : PickScene() {
    override val stageHeight = 330f
    override val still = true
    private val r = RectF()

    /** Three cards in the glass of [value]. */
    private fun cards(c: Canvas, s: RectF, k: PickKit) {
        val high = k.dp(NotificationScenes.HEIGHT)
        val gap = k.dp(8f)
        var y = s.centerY() - (3f * high + 2f * gap) / 2f
        for (i in APPS) {
            r.set(s.left + k.dp(16f), y, s.right - k.dp(16f), y + high)
            NotificationScenes.card(c, r, k.dp(NotificationScenes.radius("pixel")), i, k)
            y += high + gap
        }
    }

    override fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val s = RectF(r)
        k.behind(c, s) { k.wall(it, s) }
        val q = PickKit.clamp(p)
        if (from == to || q >= 1f) return within(k, to) { cards(c, s, k) }
        within(k, from) { cards(c, s, k) }
        if (q <= 0.01f) return
        val n = c.saveLayerAlpha(s, (255 * q).toInt())
        within(k, to) { cards(c, s, k) }
        c.restoreToCount(n)
    }

    /** One card, so near that its glass is seen: the app's icon and the place of its words. */
    override fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit) {
        val s = RectF(r)
        k.behind(c, s) { k.wall(it, s, 1.1f) }
        val h = s.width() * 0.44f
        val m = k.dp(8f)
        within(k, value) {
            for (i in 0..1) {
                val y = s.centerY() + (i - 0.5f) * (h + k.dp(6f))
                val at = RectF(s.left + m, y - h / 2f, s.right - m, y + h / 2f)
                k.placed(c, at, h * 0.42f, "bildirim", app = NotificationScenes.hueOf(APPS[i], k))
                val icon = h * 0.52f
                val x = at.left + (h - icon) / 2f
                if (k.icons.isNotEmpty()) {
                    val b = k.icons[(APPS[i] + 3) % k.icons.size].bitmap
                    c.drawBitmap(b, null, RectF(x, y - icon / 2f, x + icon, y + icon / 2f), smooth)
                }
                k.fill.shader = null
                k.fill.color = LoxyDesign.withAlpha(if (k.dark) Color.WHITE else Color.BLACK, 0.72f)
                line(c, x + icon + k.dp(7f), y - k.dp(5f), at.right - k.dp(12f), k)
                k.fill.color = LoxyDesign.withAlpha(if (k.dark) Color.WHITE else Color.BLACK, 0.36f)
                line(c, x + icon + k.dp(7f), y + k.dp(5f), at.right - k.dp(20f), k)
            }
        }
    }

    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun line(c: Canvas, x: Float, y: Float, to: Float, k: PickKit) {
        val h = min(k.dp(4f), to - x) / 2f
        c.drawRoundRect(x, y - h, to, y + h, h, h, k.fill) // parca: küçük resimde yazının yeri
    }

    private inline fun within(k: PickKit, source: String, draw: () -> Unit) = k.glassed(KEY, source, draw)

    companion object {
        const val KEY = LoxyCam.KEY + "renk.kaynak"
        /** The colour of its own. */
        const val OWN = LoxyCam.KEY + "renk.secilen"
        private val APPS = intArrayOf(0, 2, 4)
    }
}
