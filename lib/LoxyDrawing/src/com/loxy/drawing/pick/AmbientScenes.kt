/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxyUnlockMotion
import com.loxy.drawing.Springs
import com.loxy.drawing.pick.PickKit.Companion.clamp
import com.loxy.drawing.screen.CurtainPainter
import com.loxy.drawing.screen.UnlockEffect

/**
 * Items 317.10, 317.11: the screen goes dark and comes back, with the lock screen's own [CurtainPainter]. The side that is
 * being chosen plays the chosen kind; the other side is a plain, quick fade.
 */
class CurtainScene(private val on: Boolean) : PhoneScene() {
    override val cycle = 4.2f
    private val painter = CurtainPainter()

    override fun pose(value: String) = (if (on) BACK else AWAY) + TIME * 0.42f

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        k.wall(c, s)
        Home.grid(c, s, k)
        val opened = CurtainPainter.settle((t - BACK) / TIME)
        val closed = if (t < BACK) CurtainPainter.settle((t - AWAY) / TIME) else 1f - opened
        val chosen = (t >= BACK) == on
        val amount = if (chosen) closed else Springs.smooth(0f, 1f, clamp(if (t < BACK) (t - AWAY) / 0.3f else 1f - (t - BACK) / 0.3f))
        c.save()
        c.translate(s.left, s.top)
        c.clipRect(0f, 0f, s.width(), s.height())
        painter.draw(c, s.width(), s.height(), k.unit, if (chosen) to else "fade", amount, s.width() / 2f, k.dp(20f), s.width(), s.height() * 0.38f)
        c.restore()
    }

    private companion object {
        const val AWAY = 0.7f
        const val BACK = 2.3f
        const val TIME = 0.75f
    }
}

/**
 * Item 317.12: the lock screen gives way to the home screen, bent by the lock screen's own [UnlockEffect]. The wallpaper
 * is a window of its own, as on the phone: it only settles to its place (item 281), the clock and the notifications go.
 */
open class UnlockScene : PhoneScene() {
    /** The kind of [UnlockEffect] the lock screen goes with while the option [to] is shown. */
    protected open fun effect(to: String, k: PickKit) = to

    /** True while somebody else keeps the picture for a glass above all of it. */
    protected var bare = false

    override val cycle = 4.4f
    override val lock = true
    private val content = LockClockScene()

    override fun pose(value: String) = OPEN + TIME * 0.40f

    private val effects = HashMap<String, UnlockEffect?>()

    override fun paint(c: Canvas, s: RectF, from: String, to: String, p: Float, t: Float, k: PickKit) {
        val near = wall(t, k)
        if (bare) k.wall(c, s, near) else k.behind(c, s) { k.wall(it, s, near) }
        val gone = CurtainPainter.settle((t - OPEN) / TIME)
        val back = Springs.smooth(0f, 1f, clamp((t - LOCK) / 0.35f))
        val since = t - OPEN - LoxyUnlockMotion.WAIT_S
        val home = clamp(Springs.at(since, LoxyUnlockMotion.APPEAR[0], LoxyUnlockMotion.APPEAR[1])) * (1f - back)
        if (home > 0.01f) {
            val arrive = Springs.at(since, LoxyUnlockMotion.MOVE[0], LoxyUnlockMotion.MOVE[1])
            c.save()
            if (k.choice(LoxyKeys.UNLOCK_ANIM, "zoom") == "slide") {
                c.translate(0f, k.dp(LoxyUnlockMotion.SLIDE_DP) * (1f - arrive))
            } else {
                val z = LoxyUnlockMotion.ZOOM + (1f - LoxyUnlockMotion.ZOOM) * arrive
                c.scale(z, z, s.centerX(), s.centerY())
            }
            Home.grid(c, s, k, alpha = home)
            c.restore()
        }
        if (gone >= 0.999f && back <= 0f) return
        if (back > 0f) return faded(c, s, back, k)
        val effect = if (gone <= 0.0005f) null else effect(to, k).let { kind -> effects.getOrPut(kind) { UnlockEffect.of(kind) } }?.at(gone, s.width(), s.height(), k.unit)
        if (effect == null || !k.layer(c, s, effect) { faded(it, s, 1f, k) }) faded(c, s, 1f - gone, k)
    }

    /** How near the wallpaper is, on the spring the phone moves it with. */
    protected fun wall(t: Float, k: PickKit): Float {
        if (k.choice(LoxyKeys.WALL_FLOW, "1") == "0") return 1f
        val spring = LoxyUnlockMotion.WALL
        val far = Springs.at(t - OPEN, spring[0], spring[1]) - Springs.at(t - LOCK, spring[0], spring[1])
        return LoxyUnlockMotion.WALL_LOCK + (1f - LoxyUnlockMotion.WALL_LOCK) * far
    }

    private fun faded(c: Canvas, s: RectF, alpha: Float, k: PickKit) {
        if (k.still(c, s, "locked", alpha, { on, at -> k.wall(on, at, wall(0f, k)) }, { on, at -> locked(on, at, k) })) return
        val n = if (alpha < 0.999f) c.saveLayerAlpha(s, (255 * clamp(alpha)).toInt()) else c.save()
        locked(c, s, k)
        c.restoreToCount(n)
    }

    private fun locked(c: Canvas, s: RectF, k: PickKit) {
        content.content(c, s, k)
        NotificationScenes.stack(c, s, s.top + s.height() * 0.60f, 2, "ios", 1f, k)
    }

    protected companion object {
        const val OPEN = 0.9f
        const val LOCK = 3.7f
        const val TIME = 0.85f
    }
}
