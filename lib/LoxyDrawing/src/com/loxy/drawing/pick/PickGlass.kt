/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyGlassHue
import com.loxy.common.LoxyGlassShape
import com.loxy.common.LoxyLine
import com.loxy.common.LoxySquircle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Item 318: the system's glass in the scenes. What lies behind is recorded once ([behind]) and every glass bends that
 * very picture: the wallpaper, the icons, whatever the scene drew there. The shader is the system's (LoxyGlassShape) and
 * its numbers the glass file's (LoxyCam): one of the three kinds and the thin line, nothing else.
 */
internal class PickGlass {
    private var pool = ArrayList<RenderNode>()
    private var used = 0
    private val kept = LinkedHashMap<String, RenderNode>(16, 0.75f, true)
    private var scene: RenderNode? = null

    /** [scene] blurred by so many tenths of a pixel, made at the first glass that asks and shared by the others. */
    private var soft = HashMap<Int, RenderNode>()

    /** [scene] as the inside of a glass shows it, in the light theme and in the dark one: what is too small to bend is cut out of it. */
    private var flat = HashMap<LoxyCam.Glass, Array<RenderNode?>>()
    private val cut = Path()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The line's light on something light and on something dark. */
    private val light = HashMap<LoxyCam.Line, Array<Shader>>()
    private val place = Matrix()
    private val whole = RectF()
    private val inner = RectF()
    private var pieces = 0
    private var many = false
    private val shader by lazy { RuntimeShader(LoxyGlassShape.GLASS_BOX) }
    private val back = Matrix()
    private val seen = Rect()

    /** A new frame: last frame's nodes may be recorded again. */
    fun frame() {
        used = 0
        many = pieces >= MANY
        pieces = 0
        ground(null)
    }

    private fun ground(n: RenderNode?) {
        scene = n
        soft.clear()
        flat.clear()
    }

    private fun softened(what: RenderNode, blur: Float): RenderNode = soft.getOrPut((blur * 10f).roundToInt()) {
        node().also {
            it.setPosition(what.left, what.top, what.right, what.bottom)
            it.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
            it.alpha = 1f
            val rc = it.beginRecording()
            rc.translate(-what.left.toFloat(), -what.top.toFloat())
            rc.drawRenderNode(what)
            it.endRecording()
        }
    }

    private fun inside(what: RenderNode, glass: LoxyCam.Glass, unit: Float, dark: Boolean): RenderNode {
        val both = flat.getOrPut(glass) { arrayOfNulls(2) }
        val at = if (dark) 1 else 0
        return both[at] ?: node().also {
            it.setPosition(what.left, what.top, what.right, what.bottom)
            // the system's own shader, its edges far outside the picture
            val far = 80f + 60f * unit
            val s = shader
            s.setFloatUniform("uOx", -far)
            s.setFloatUniform("uOy", -far)
            s.setFloatUniform("uW", what.width + 2f * far)
            s.setFloatUniform("uH", what.height + 2f * far)
            s.setFloatUniform("uRadius", 1f)
            s.setFloatUniform("uN", 2f)
            s.setFloatUniform("uSeen", -far, -far, what.width + far, what.height + far)
            LoxyGlassShape.numbers(s, glass.box(30f * unit, unit, dark, LoxyCam.GROUND_NONE, 0, LoxyGlassHue.NEUTRAL), unit)
            val lens = RenderEffect.createRuntimeShaderEffect(s, "backdrop")
            val blur = glass.blur * unit
            it.setRenderEffect(if (blur < 0.3f) lens else RenderEffect.createChainEffect(lens, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)))
            it.alpha = 1f
            val rc = it.beginRecording()
            rc.translate(-what.left.toFloat(), -what.top.toFloat())
            rc.drawRenderNode(what)
            it.endRecording()
            both[at] = it
        }
    }

    /**
     * A piece so small that the glass would bend by less than a pixel (a panel on a card): cut out of the shared inside,
     * with the thin line around it. One layer for all of them instead of one each.
     */
    private fun small(
        c: Canvas, r: RectF, radius: Float, glass: LoxyCam.Glass, unit: Float, dark: Boolean, tint: Int, alpha: Float,
        toScene: Matrix?, what: RenderNode,
    ) {
        val ground = inside(what, glass, unit, dark)
        val g = node()
        g.setRenderEffect(null)
        g.setPosition(what.left, what.top, what.right, what.bottom)
        g.setHasOverlappingRendering(false)
        g.alpha = alpha
        val rc = g.beginRecording()
        rc.translate(-what.left.toFloat(), -what.top.toFloat())
        rc.drawRenderNode(ground)
        g.endRecording()
        cut.rewind()
        cut.addRoundRect(r, radius, radius, Path.Direction.CW) // parca: camın kendisi
        val n = c.save()
        c.clipPath(cut)
        if (toScene != null && toScene.invert(back)) c.concat(back)
        c.drawRenderNode(g)
        c.restoreToCount(n)
        if (tint != 0) {
            // 414: the colour at its full strength, 419: one even tone
            body.color = tint
            body.alpha = (Color.alpha(tint) * alpha).toInt()
            c.drawRoundRect(r, radius, radius, body) // parca: camın kendisi
        }
        // a part this small has no room for more than one pixel of it
        val wide = min(1f, glass.line.px(unit))
        if (wide <= 0f) return
        if (light.size > 16) light.clear()
        val lit = light.getOrPut(glass.line) { arrayOf(LoxyLine.light(glass.line, false), LoxyLine.light(glass.line, true)) }[if (dark || tint != 0) 1 else 0]
        inner.set(r)
        inner.inset(wide / 2f, wide / 2f)
        place.setScale(1f, max(1f, radius))
        place.postTranslate(0f, r.top)
        lit.setLocalMatrix(place)
        line.strokeWidth = wide
        line.shader = lit
        // and would be all line: it gets as much of it as there is part
        line.alpha = (255 * alpha * min(1f, min(r.width(), r.height()) / SMALL + 0.25f)).toInt()
        c.drawRoundRect(inner, max(0f, radius - wide / 2f), max(0f, radius - wide / 2f), line) // parca: camın kendisi
    }

    private fun node(): RenderNode {
        if (used == pool.size) pool += RenderNode("LoxyPickGlass")
        return pool[used++].also { it.setHasOverlappingRendering(true) }
    }

    /** What was drawn once ([still]) is drawn anew. */
    fun forget() = kept.clear()

    /**
     * Something that stays as it is while [id] and its size do, glass included: drawn once into a layer of its own, then
     * only placed at [s] with [alpha]. [under] paints what its glass bends (it is not shown); [draw] gets the rectangle.
     */
    fun still(c: Canvas, s: RectF, id: String, alpha: Float, under: (Canvas, RectF) -> Unit, draw: (Canvas, RectF) -> Unit): Boolean {
        if (!c.isHardwareAccelerated) return false
        val w = ceil(s.width()).toInt()
        val h = ceil(s.height()).toInt()
        val key = "$id $w $h"
        // a node that was out of the window for a frame has lost its picture
        if (kept[key]?.hasDisplayList() == false) kept.remove(key)
        val n = kept.getOrPut(key) {
            val at = RectF(0f, 0f, s.width(), s.height())
            val shared = pool
            val count = used
            val before = scene
            val softBefore = soft
            val flatBefore = flat
            val manyBefore = many
            // the nodes of the glass inside belong to this picture, the next frame must not record them again
            pool = ArrayList()
            used = 0
            val ground = RenderNode("LoxyPickUnder")
            ground.setPosition(0, 0, w, h)
            under(ground.beginRecording(), at)
            ground.endRecording()
            soft = HashMap()
            flat = HashMap()
            scene = ground
            many = true
            RenderNode("LoxyPickStill").also {
                it.setPosition(0, 0, w, h)
                it.setUseCompositingLayer(true, null)
                draw(it.beginRecording(), at)
                it.endRecording()
                pool = shared
                used = count
                scene = before
                soft = softBefore
                flat = flatBefore
                many = manyBefore
            }
        }
        if (kept.size > KEEPS) kept.remove(kept.keys.first())
        val put = node()
        put.setRenderEffect(null)
        put.setPosition(0, 0, w, h)
        put.setHasOverlappingRendering(false)
        put.alpha = max(0f, min(1f, alpha))
        put.beginRecording().drawRenderNode(n)
        put.endRecording()
        val back = c.save()
        c.translate(Math.round(s.left).toFloat(), Math.round(s.top).toFloat())
        c.drawRenderNode(put)
        c.restoreToCount(back)
        return true
    }

    /** Keeps what was drawn once alive: a node that no frame draws is emptied by the system. */
    fun hold(c: Canvas) {
        if (kept.isEmpty() || !c.isHardwareAccelerated) return
        val back = c.save()
        c.clipRect(0f, 0f, 0f, 0f)
        for (n in kept.values) if (n.hasDisplayList()) c.drawRenderNode(n)
        c.restoreToCount(back)
    }

    fun behind(c: Canvas, s: RectF, draw: (Canvas) -> Unit) {
        ground(null)
        if (!c.isHardwareAccelerated) return draw(c)
        val n = node()
        val l = floor(s.left).toInt()
        val t = floor(s.top).toInt()
        n.setPosition(l, t, ceil(s.right).toInt(), ceil(s.bottom).toInt())
        n.setRenderEffect(null)
        n.alpha = 1f
        val rc = n.beginRecording()
        rc.translate(-l.toFloat(), -t.toFloat())
        draw(rc)
        n.endRecording()
        c.drawRenderNode(n)
        // [draw] may have had a ground of its own
        ground(n)
    }

    /** Draws [draw] as one layer with [effect] on it; false when this canvas cannot. */
    fun layer(c: Canvas, s: RectF, effect: RenderEffect, draw: (Canvas) -> Unit): Boolean {
        if (!c.isHardwareAccelerated) return false
        val n = node()
        n.setPosition(floor(s.left).toInt(), floor(s.top).toInt(), ceil(s.right).toInt(), ceil(s.bottom).toInt())
        n.alpha = 1f
        n.setRenderEffect(effect)
        val rc = n.beginRecording()
        rc.translate(-floor(s.left), -floor(s.top))
        draw(rc)
        n.endRecording()
        c.drawRenderNode(n)
        return true
    }

    /**
     * False when this canvas shows no glass (the caller paints a plain body). [toScene]: from [c]'s space to the scene's.
     * [hue]: the colour of a card ([LoxyGlassHue.of]).
     */
    fun draw(
        c: Canvas, box: RectF, radius: Float, glass: LoxyCam.Glass, unit: Float, dark: Boolean, tint: Int, alpha: Float, n: Float,
        toScene: Matrix?, hue: Int = LoxyGlassHue.NEUTRAL,
    ): Boolean {
        val what = scene ?: return false
        if (!c.isHardwareAccelerated || box.width() < 2f || box.height() < 2f) return false
        // 419: on whole pixels, as every view of the system is, so that its line is one pixel and not two half ones
        val r = whole
        r.set(Math.round(box.left).toFloat(), Math.round(box.top).toFloat(), 0f, 0f)
        r.right = r.left + Math.round(box.width())
        r.bottom = r.top + Math.round(box.height())
        if (hue == LoxyGlassHue.NEUTRAL && min(r.width(), r.height()) < SMALL) {
            small(c, r, min(radius, min(r.width(), r.height()) / 2f), glass, unit, dark, tint, max(0f, min(1f, alpha)), toScene, what)
            return true
        }
        pieces++
        val blur = glass.blur * unit
        val shared = many && blur >= 0.5f
        val pad = if (shared) 2f else 2f + 2f * blur
        val ground = if (shared) softened(what, blur) else what
        val l = floor(r.left - pad).toInt()
        val t = floor(r.top - pad).toInt()
        val g = node()
        g.setRenderEffect(null)
        g.setPosition(l, t, ceil(r.right + pad).toInt(), ceil(r.bottom + pad).toInt())
        val rc = g.beginRecording()
        rc.translate(-l.toFloat(), -t.toFloat())
        if (toScene != null && toScene.invert(back)) rc.concat(back)
        rc.drawRenderNode(ground)
        g.endRecording()
        val half = min(r.width(), r.height()) / 2f
        val round = min(radius, half)
        // LoxySquircle's corner: a longer curve than the circle's, a capsule keeps its half circles
        val reach = min(LoxySquircle.extent(round, n), half)
        val s = shader
        s.setFloatUniform("uOx", r.left - l)
        s.setFloatUniform("uOy", r.top - t)
        s.setFloatUniform("uW", r.width())
        s.setFloatUniform("uH", r.height())
        s.setFloatUniform("uRadius", reach)
        s.setFloatUniform("uN", LoxySquircle.exponent(round, reach, n))
        LoxyGlassShape.numbers(s, glass.box(half, unit, dark, LoxyCam.GROUND_NONE, tint, hue), unit)
        // half outside the stage: what the glass bends in from there is the last row that is still seen, not black
        if (!c.getClipBounds(seen)) seen.set(l, t, l + g.width, t + g.height)
        s.setFloatUniform("uSeen", seen.left - l + 1f, seen.top - t + 1f, seen.right - l - 1f, seen.bottom - t - 1f)
        val lens = RenderEffect.createRuntimeShaderEffect(s, "backdrop")
        g.setRenderEffect(
            if (shared || blur < 0.5f) lens
            else RenderEffect.createChainEffect(lens, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)),
        )
        g.alpha = max(0f, min(1f, alpha))
        c.drawRenderNode(g)
        return true
    }

    companion object {
        private const val KEEPS = 24

        /** From this many pieces of glass a frame on, one blurred picture for all costs less than one each. */
        private const val MANY = 3

        /** Pixels: lower than this a piece shows no bending. */
        private const val SMALL = 30f

        /** A colour inside the glass, as strong as the system's coloured glass (LoxyButton). */
        fun inside(color: Int) = color or (0xFF shl 24)

        val NEUTRAL = Color.TRANSPARENT
    }
}
