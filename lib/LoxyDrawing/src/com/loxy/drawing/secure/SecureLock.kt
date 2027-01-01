/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.secure

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxySquircle
import com.loxy.drawing.Springs
import com.loxy.drawing.pick.PickSpring
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Item 349.4: the padlock of Loxy Secure, the one sign for everything that locks: the page in Settings, the lock screen,
 * a locked app, the question before the phone turns off. Its outline is the Studio's lock symbol with rounder corners;
 * it is green, solid, with the thin lit edge of every object.
 *
 * It moves only when something happens. Locking: the bow swings back over the body, drops in and the body takes the
 * knock, then a light runs once along the edge. Unlocking is the same way back. Everything is on springs, so a change of
 * mind half way just turns round.
 */
class SecureLock(locked: Boolean) {
    /** 0 = the bow is out and swung aside, 1 = it is shut. */
    private val shut = PickSpring(if (locked) 1f else 0f, 210f, 0.92f)

    /** How far the body gives way under the bow; at rest 0. */
    private val knock = PickSpring(0f, 620f, 0.42f)

    /** Sideways, when something is refused; at rest 0. */
    private val shake = PickSpring(0f, 900f, 0.22f)

    private val held = PickSpring(0f, 900f, 0.85f)
    private var light = OUT
    private var landed = locked

    private val body = RectF()
    private val inner = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val way = Path()
    private val hole = Path()

    var locked = locked
        private set

    /** The bow has just dropped in: the moment for the haptic tick. */
    var onLanded: (() -> Unit)? = null

    fun set(on: Boolean, animate: Boolean = true) {
        if (on == locked && animate) return
        locked = on
        shut.target = if (on) 1f else 0f
        if (!animate) {
            shut.snap(shut.target)
            landed = on
        }
    }

    /** One more thing is protected: the closed lock is knocked once and the light runs along it. */
    fun confirm() {
        knock.value = max(knock.value, 0.55f)
        light = 0f
    }

    fun refuse() {
        shake.value = 1f
    }

    fun hold(on: Boolean) {
        held.target = if (on) 1f else 0f
    }

    /** One frame on; true while something still moves. */
    fun step(dt: Float): Boolean {
        shut.step(dt)
        if (locked && !landed && shut.value > 0.965f) {
            landed = true
            knock.value = 1f
            light = 0f
            onLanded?.invoke()
        } else if (!locked && landed && shut.value < 0.9f) {
            landed = false
        }
        knock.step(dt)
        shake.step(dt)
        held.step(dt)
        if (light < OUT) light = min(OUT, light + dt)
        return shut.moving || knock.moving || shake.moving || held.moving || light < OUT
    }

    /**
     * Draws it with its middle at [x], [y] in a square of [size]. [dark] chooses the shade of the green; [ground] is what
     * lies behind it, for the keyhole.
     */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, dark: Boolean, ground: Int, unit: Float, alpha: Float = 1f) {
        if (alpha <= 0.004f) return
        val g = LoxyColors.pick(LoxyColors.GREEN, dark)
        draw(c, x, y, size, g, bowOf(g, dark), ground, unit, alpha)
    }

    /** The same in one's own colours. */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, color: Int, bowColor: Int, ground: Int, unit: Float, alpha: Float) {
        val u = size / 24f
        val s = 1f - 0.05f * held.value
        c.save()
        c.translate(x + shake.value * 1.6f * u, y)
        c.scale(s, s)
        val open = 1f - shut.value
        val dip = knock.value
        bow(c, u, open, dip, bowColor, unit, alpha)
        // the body gives way downwards and gets a little wider, its foot stays where it is
        val wide = 0.022f * dip
        val low = 0.045f * dip
        val top = Springs.lerp(-1.7f, 9.2f, low)
        body.set(-7.1f * (1f + wide) * u, top * u, 7.1f * (1f + wide) * u, 9.4f * u)
        fill.color = color
        fill.alpha = (255 * alpha).toInt()
        val r = 4.3f * u
        LoxySquircle.draw(c, body, r, fill)
        if (size >= HOLE * unit) hole(c, u, ground, alpha, (body.top + body.bottom) / 2)
        LoxyEdge.row(c, body, r, true, true, color, alpha, unit)
        run(c, r, color, alpha, unit, u)
        c.restore()
    }

    /** The bow: out of the body first, then round its right leg to the other side. */
    private fun bow(c: Canvas, u: Float, open: Float, dip: Float, color: Int, unit: Float, alpha: Float) {
        val up = Springs.clamp(open / 0.45f) * 3.1f + min(0f, open) * 4f
        val round = Springs.smooth(0.32f, 1f, open)
        val leg = 4.15f
        val turn = cos(round * PI.toFloat())
        val left = leg - 2 * leg * turn
        val foot = 0.2f - up + 0.25f * dip
        val shoulder = -5.35f - up + 0.35f * dip
        val half = (leg - left) / 2
        val high = 4.35f
        way.rewind()
        // the free leg ends above the body as soon as the bow is out of it
        way.moveTo(left * u, (foot - if (open > 0f) 1.9f * Springs.smooth(0.1f, 0.5f, open) else 0f) * u)
        way.lineTo(left * u, shoulder * u)
        val k = 0.5523f
        val mid = (leg + left) / 2
        way.cubicTo(left * u, (shoulder - high * k) * u, (mid - half * k) * u, (shoulder - high) * u, mid * u, (shoulder - high) * u)
        way.cubicTo((mid + half * k) * u, (shoulder - high) * u, leg * u, (shoulder - high * k) * u, leg * u, shoulder * u)
        way.lineTo(leg * u, (foot + 3.4f) * u)
        val thin = 0.62f + 0.38f * abs(turn)
        val w = 2.7f * u * thin
        val line = 2 * LoxyEdge.inset(unit)
        // its edge: the same tone as on the body, then the bow itself a line's width inside
        bow.strokeWidth = w
        bow.color = Color.BLACK
        inner.set(min(left, leg) * u - w / 2, (shoulder - high) * u - w / 2, max(left, leg) * u + w / 2, foot * u)
        bow.alpha = (255 * alpha).toInt()
        bow.shader = LoxyEdge.light(inner, color)
        c.drawPath(way, bow)
        bow.shader = null
        bow.strokeWidth = max(1f, w - 2 * line)
        bow.color = color
        bow.alpha = (255 * alpha).toInt()
        c.drawPath(way, bow)
    }

    private fun hole(c: Canvas, u: Float, ground: Int, alpha: Float, y: Float) {
        // it turns with the key: upright when locked
        val turned = 90f * Springs.smooth(0f, 1f, 1f - shut.value)
        hole.rewind()
        hole.addCircle(0f, -1.15f * u, 1.55f * u, Path.Direction.CW)
        inner.set(-0.72f * u, -1.15f * u, 0.72f * u, 2.5f * u)
        hole.addRoundRect(inner, 0.72f * u, 0.72f * u, Path.Direction.CW)
        c.save()
        c.translate(0f, y)
        c.rotate(turned)
        fill.color = ground
        fill.alpha = (Color.alpha(ground) * alpha).toInt()
        c.drawPath(hole, fill)
        c.restore()
    }

    /** The light that runs along the edge once: a short piece of the line, brighter than the rest. */
    private fun run(c: Canvas, r: Float, color: Int, alpha: Float, unit: Float, u: Float) {
        if (light >= OUT) return
        val t = light / OUT
        val at = Springs.lerp(-0.35f, 1.35f, Springs.at(light, 34f, 1f))
        val a = alpha * Springs.smooth(0f, 0.12f, t) * (1f - Springs.smooth(0.72f, 1f, t))
        if (a <= 0.01f) return
        val w = 2 * LoxyEdge.inset(unit)
        val reach = 5.2f * u
        val along = Springs.lerp(body.left, body.right, at)
        inner.set(body)
        inner.inset(w * 0.75f, w * 0.75f)
        bow.strokeWidth = w * 1.5f
        bow.color = Color.WHITE
        bow.alpha = 255
        bow.shader = android.graphics.LinearGradient(
            along - reach, body.top, along + reach, body.top + reach,
            intArrayOf(0x00FFFFFF, ((225 * a).toInt() shl 24) or 0xFFFFFF, 0x00FFFFFF), null, android.graphics.Shader.TileMode.CLAMP
        )
        way.rewind()
        LoxySquircle.addRect(way, inner, r - w * 0.75f, LoxySquircle.N_CARD)
        c.drawPath(way, bow)
        bow.shader = null
    }

    companion object {
        /** Seconds the light needs to be gone. */
        private const val OUT = 1.1f

        /** From this size (dp) on the lock has a keyhole; a small one stays a plain sign. */
        private const val HOLE = 40f

        /** The bow is the body's green, a shade deeper; on black a shade paler, or it would be lost. */
        @JvmStatic
        fun bowOf(color: Int, dark: Boolean): Int =
            if (dark) LoxyColors.mix(color, Color.WHITE, 0.34f) else LoxyColors.mix(color, Color.BLACK, 0.24f)
    }
}
