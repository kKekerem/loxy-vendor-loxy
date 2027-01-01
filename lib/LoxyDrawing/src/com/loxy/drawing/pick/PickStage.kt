/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.RectF
import com.loxy.common.LoxyDesign
import kotlin.math.min

/** What one choice looks like: large on the stage of its own page, small at the top of the pages that lead there. */
abstract class PickScene {
    /** dp */
    open val stageHeight = 224f

    /** A small picture of an option beside others (the pages that lead to a choice), dp. */
    open val cardWidth = 92f
    open val cardHeight = 116f

    /** Seconds until the movement starts over. */
    open val cycle = 6f

    /** True when nothing in the scene moves by itself (only the choosing does). */
    open val still = false

    /** The moment (seconds into the [cycle]) that tells [value] from the others best, for a picture that stands still. */
    open fun pose(value: String): Float = 0.4f * cycle

    /** True when it shows the lock screen: over that one's wallpaper. */
    open val lock = false

    abstract fun cell(c: Canvas, r: RectF, value: String, t: Float, k: PickKit)

    /**
     * The stage, [p] of the way (may pass 1) from the option [from] to [to], [t] seconds after choosing.
     */
    abstract fun stage(c: Canvas, r: RectF, from: String, to: String, p: Float, t: Float, k: PickKit)
}

/**
 * The one picture of a choice's page (item 340.3): it stays at the top while the options pass below it as plain rows, and
 * shows the chosen one. Choosing another carries the picture over to it on a spring.
 */
class PickStage(val k: PickKit, val scene: PickScene, chosen: String) {
    var value = chosen
        private set

    private var from = chosen
    private val swap = PickSpring(1f, 260f, 0.9f)
    private val area = RectF()
    private var clock = 0f
    private var chosenAt = 0f

    /** Lays the picture out in [width]; it is never higher than [most] px. Returns the height it takes with its margins. */
    fun layout(width: Float, most: Float): Float {
        val high = k.dp(ABOVE) + min(k.dp(scene.stageHeight), most) + k.dp(BELOW)
        fill(width, high)
        return high
    }

    /** Lays the picture out in [width] by [height] px, margins and all: where the choices of a page take turns in one place. */
    fun fill(width: Float, height: Float) {
        val m = k.dp(LoxyDesign.PAGE_MARGIN)
        area.set(m, k.dp(ABOVE), width - m, height - k.dp(BELOW))
    }

    fun select(to: String) {
        if (to.equals(value, ignoreCase = true)) return
        from = value
        value = to
        swap.snap(0f)
        swap.target = 1f
        chosenAt = clock
    }

    /** [to] is still changing under a finger: the picture is it at once. */
    fun follow(to: String) {
        from = to
        value = to
        swap.snap(1f)
    }

    /** The movement from its beginning. */
    fun replay() {
        chosenAt = clock
    }

    /** One frame on; true while something still moves. */
    fun step(dt: Float): Boolean {
        clock += dt
        swap.step(dt)
        return swap.moving || !scene.still
    }

    fun draw(c: Canvas) {
        k.frame()
        val radius = k.dp(CORNER)
        k.clipped(c, area, radius) {
            k.ground = k.card
            scene.stage(c, area, from, value, swap.value, clock - chosenAt, k)
        }
        k.edge(c, area, radius, k.card)
        k.hold(c)
    }

    companion object {
        /** dp */
        private const val ABOVE = 4f
        private const val BELOW = 10f
        private const val CORNER = 34f

        /** Height in dp (margins and all) of the one place where the choices [keys] of a page or tab take turns. */
        fun height(keys: Collection<String>): Float =
            ABOVE + BELOW + (keys.mapNotNull { PickScenes.of(it)?.stageHeight }.maxOrNull() ?: 0f).coerceIn(LOW, HIGH)

        /** A whole phone needs more height than a part of a screen; the options below need their room too. */
        private const val LOW = 216f
        private const val HIGH = 288f
    }
}
