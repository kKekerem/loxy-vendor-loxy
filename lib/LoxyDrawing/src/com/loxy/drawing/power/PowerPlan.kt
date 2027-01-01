/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.power

import com.loxy.drawing.Springs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** One object of the power menu and its place on the screen, in dp ([x], [y] = its middle). */
class PowerSlot(val role: Int, val item: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/** Where an object is on its way out of the key. */
class PowerPose {
    var x = 0f
    var y = 0f
    var scale = 1f
    var alpha = 1f
}

/**
 * Item 317.15: the power menu as the system and the choice page both show it: which object stands where, and how it comes
 * out of the power key and goes back into it. Lengths in dp.
 */
object PowerPlan {
    const val SLIDE = "slide"
    const val PULL = "cek"
    const val CIRCLES = "daire"
    const val SIDE = "side"
    const val PILLS = "pills"

    /** The track that is slid along to power off. */
    const val TRACK = 0

    /** The upright track: pulled up to restart, down to power off. */
    const val UPRIGHT = 1

    /** A large circle with its name below; pressed twice. */
    const val LARGE = 2

    /** A small circle with its name below. */
    const val SMALL = 3

    /** A capsule with the picture and the name side by side. */
    const val ROW = 4

    /** The capsule that closes the menu. */
    const val CANCEL = 5

    /** How dark it gets behind the menu: names stand on the bare screen, so they need a quiet ground. */
    const val DIM = 0.74f

    const val KIND_OTHER = 0
    const val KIND_POWER_OFF = 1
    const val KIND_RESTART = 2

    const val CIRCLE_SMALL = 68f
    const val CIRCLE_LARGE = 96f

    /** Room below a circle for its name. */
    const val NAME_SMALL = 36f
    const val NAME_LARGE = 34f
    private const val PER_ROW = 4

    /** [kinds]: the actions in their order; [nameWidth]: how wide the name of an action is in a [ROW], dp. */
    fun of(style: String, kinds: IntArray, w: Float, h: Float, keyY: Float, nameWidth: (Int) -> Float): List<PowerSlot> {
        val out = ArrayList<PowerSlot>()
        val off = kinds.indexOf(KIND_POWER_OFF)
        val restart = kinds.indexOf(KIND_RESTART)
        val rest = kinds.indices.filter { it != off && !(style != SLIDE && it == restart) }
        when (style) {
            SIDE -> {
                val order = listOf(off, restart).filter { it >= 0 } + rest
                val all = order.size * ROW_H + (order.size - 1) * ROW_GAP
                val top = (keyY - all / 2f).coerceIn(56f, max(56f, h - 40f - all))
                order.forEachIndexed { i, item ->
                    val width = min(w - 32f, 62f + nameWidth(item) + 24f)
                    out += PowerSlot(ROW, item, w - 14f - width / 2f, top + ROW_H / 2f + i * (ROW_H + ROW_GAP), width, ROW_H)
                }
                return out
            }
            PULL -> if (off >= 0 && w > h) {
                // a wide screen: the track and the rest side by side
                out += PowerSlot(UPRIGHT, off, w * 0.34f, h / 2f, 94f, min(318f, h - 56f))
                row(out, rest, w * 1.26f, h * 0.36f)
                out += PowerSlot(CANCEL, -1, w * 0.63f, h - 76f, 136f, 54f)
                return out
            } else if (off >= 0) {
                out += PowerSlot(UPRIGHT, off, w / 2f, h * 0.40f, 94f, 318f)
                row(out, rest, w, h * 0.40f + 159f + 92f)
            } else {
                row(out, rest, w, h * 0.45f)
            }
            CIRCLES -> {
                val main = listOf(off, restart).filter { it >= 0 }
                if (w > h) {
                    main.forEachIndexed { i, item ->
                        out += PowerSlot(LARGE, item, w / 2f + (i - (main.size - 1) / 2f) * 210f, h * 0.32f, CIRCLE_LARGE, CIRCLE_LARGE)
                    }
                    row(out, rest, w, h * 0.32f + CIRCLE_LARGE / 2f + NAME_LARGE + 62f)
                    return out
                }
                val pitch = CIRCLE_LARGE + NAME_LARGE + 34f
                val top = h * 0.40f - (main.size - 1) * pitch / 2f
                main.forEachIndexed { i, item -> out += PowerSlot(LARGE, item, w / 2f, top + i * pitch, CIRCLE_LARGE, CIRCLE_LARGE) }
                row(out, rest, w, top + (main.size - 1) * pitch + CIRCLE_LARGE / 2f + NAME_LARGE + 82f)
                return out
            }
            else -> {
                val y = h * 0.17f + 34f
                if (off >= 0) out += PowerSlot(TRACK, off, w / 2f, y, min(w - 60f, 348f), 68f)
                row(out, rest, w, y + 34f + 44f + CIRCLE_SMALL / 2f)
            }
        }
        out += PowerSlot(CANCEL, -1, w / 2f, h - 92f, 136f, 54f)
        return out
    }

    private fun row(out: ArrayList<PowerSlot>, items: List<Int>, w: Float, y: Float) {
        items.chunked(PER_ROW).forEachIndexed { r, line ->
            val pitch = min(92f, (w - 32f) / line.size)
            line.forEachIndexed { i, item ->
                out += PowerSlot(SMALL, item, w / 2f + (i - (line.size - 1) / 2f) * pitch,
                    y + r * (CIRCLE_SMALL + NAME_SMALL + 20f), CIRCLE_SMALL, CIRCLE_SMALL)
            }
        }
    }

    // ---- the way out of the key and back

    /** {stiffness, damping} for the object that comes [order]th: later ones are lazier, not delayed. */
    fun coming(order: Int) = floatArrayOf(300f / (1f + 0.24f * order), 0.74f)

    val GOING = floatArrayOf(520f, 1f)

    /** A track opens out of its knob a little behind the way there. */
    val OPENING = floatArrayOf(150f, 0.78f)

    /** Something held swells, and springs back past its size (the system button's press). */
    const val PRESS_SCALE = 1.085f
    val PRESS = floatArrayOf(700f, 0.56f)

    /** The knob back to where it was, when it was let go too early. */
    val BACK = floatArrayOf(320f, 0.62f)

    /** How far a knob has to be brought. */
    const val ENOUGH = 0.82f

    /** The object [s] at [p] (0 = in the key at [keyX], [keyY], 1 = in its place, may pass 1) on a screen [h] high. */
    fun pose(s: PowerSlot, p: Float, h: Float, keyX: Float, keyY: Float, out: PowerPose) {
        val fromKey = s.role != CANCEL
        val x0 = if (fromKey) keyX else s.x
        val y0 = if (fromKey) keyY else h + 40f
        // it leaves the key's edge first and then turns to its own line
        val q = if (p < 1f) max(0f, p).pow(1.5f) else 1f + (p - 1f) * 1.2f
        val across = keyY > 0f && keyY < h
        out.x = Springs.lerp(x0, s.x, if (across || !fromKey) p else q)
        out.y = Springs.lerp(y0, s.y, if (across && fromKey) q else p)
        out.scale = max(0.05f, Springs.lerp(if (fromKey) 0.2f else 0.7f, 1f, p))
        out.alpha = Springs.clamp(p * 4f)
    }

    private const val ROW_H = 60f
    private const val ROW_GAP = 10f
}
