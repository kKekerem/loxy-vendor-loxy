/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.media.AudioManager
import android.provider.Settings
import android.view.View
import android.view.View.MeasureSpec
import com.loxy.parca.ParcaMercek
import com.loxy.parca.ParcaResim
import com.loxy.parca.ParcaVurgu
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Item 363.3: the controls in a picture are the system's own parts (LoxyParca), never in a window: each is made once,
 * laid out in the phone's dp and drawn where the picture wants it, as large as the picture's dp is. What the user is
 * choosing right now (accent, switches, sliders) reaches them through their context, stored or not.
 */
internal class PickParts(private val k: PickKit) {
    /** The last ones in use; while a colour is being chosen (item 424) every step of it makes parts of its own. */
    private val made = object : LinkedHashMap<String, View>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, View>?) = size > KEEPS
    }

    /** What lies around a control whose held knob is glass: the glass bends it. */
    var floor = 0

    /** From a part's pixels to the picture's, while it is drawn. */
    private val inner = Matrix()
    private val out = Matrix()
    private val air = RectF()
    private val knob = RectF()

    /** Settings, theme or pictures changed: the parts are made anew. */
    fun forget() = made.clear()

    /**
     * The part [id], made by [make] the first time. [glass]: the picture paints its body (PickKit.placed) before it is
     * drawn. [accent]: for a page that shows another accent than the chosen one.
     */
    @Suppress("UNCHECKED_CAST")
    fun <V : View> of(id: String, glass: Boolean = false, accent: Int = 0, make: (Context) -> V): V =
        made.getOrPut("$id $glass $accent ${k.mark}") {
            ParcaResim.koy(make(ParcaVurgu.Secim(k.context, { if (accent != 0) accent else k.accent }, { k.values(it) })), glass, ::lens)
        } as V

    /** Lays [v] out, [w] x [h] pixels of the phone (h 0 = as high as it wants to be); true when its size is new. */
    fun lay(v: View, w: Int, h: Int): Boolean {
        val same = abs(v.width - w) <= 1 && (h == 0 || abs(v.height - h) <= 1) && v.width > 0
        if (same && !v.isLayoutRequested) return false
        v.measure(
            MeasureSpec.makeMeasureSpec(w, if (w == 0) MeasureSpec.UNSPECIFIED else MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, if (h == 0) MeasureSpec.UNSPECIFIED else MeasureSpec.EXACTLY),
        )
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        return !same
    }

    /** How many of the phone's pixels one pixel of the picture is. */
    val more get() = k.density / k.unit

    /** [v] over all of [r]. */
    fun draw(c: Canvas, v: View, r: RectF, alpha: Float = 1f) {
        if (r.width() < 1f || r.height() < 1f) return
        lay(v, (r.width() * more).roundToInt(), (r.height() * more).roundToInt())
        put(c, v, r.left, r.top, r.width() / v.width, r.height() / v.height, alpha)
    }

    /** [v] in its own size with its middle at [cx], [cy]. */
    fun middle(c: Canvas, v: View, cx: Float, cy: Float, alpha: Float = 1f) {
        lay(v, 0, 0)
        val z = 1f / more
        put(c, v, cx - v.width * z / 2f, cy - v.height * z / 2f, z, z, alpha)
    }

    /** [v] as wide as [w] and as high as it wants to be, from [y] down; returns its lower end. */
    fun column(c: Canvas, v: View, x: Float, y: Float, w: Float, alpha: Float = 1f): Float {
        lay(v, (w * more).roundToInt(), 0)
        val z = 1f / more
        put(c, v, x, y, z, z, alpha)
        return y + v.height * z
    }

    /** As [column], with the middle of its height at [cy]. */
    fun row(c: Canvas, v: View, x: Float, cy: Float, w: Float, alpha: Float = 1f) {
        lay(v, (w * more).roundToInt(), 0)
        column(c, v, x, cy - v.height / more / 2f, w, alpha)
    }

    /** [r], measured in the pixels of a part that lies over all of [s], as it lies in the picture. */
    fun scene(r: RectF, s: RectF) {
        val z = 1f / more
        r.set(s.left + r.left * z, s.top + r.top * z, s.left + r.right * z, s.top + r.bottom * z)
    }

    private fun put(c: Canvas, v: View, x: Float, y: Float, zx: Float, zy: Float, alpha: Float) {
        if (alpha <= 0.01f) return
        val n = c.save()
        if (alpha < 0.99f) {
            air.set(x, y, x + v.width * zx, y + v.height * zy)
            c.saveLayerAlpha(air, (255 * alpha).roundToInt())
        }
        inner.setScale(zx, zy)
        inner.postTranslate(x, y)
        c.concat(inner)
        v.draw(c)
        c.restoreToCount(n)
    }

    /** The knob under a finger is the system's glass of the place "tutamak", over what the part draws beneath it. */
    private fun lens(c: Canvas, r: RectF, radius: Float, t: Float, under: ParcaMercek.Icerik): Boolean {
        val kind = k.kind("tutamak")
        if (kind == 0 || !inner.invert(out)) return false
        val to = Matrix(inner)
        inner.mapRect(knob, r)
        val n = c.save()
        c.concat(out)
        air.set(knob)
        air.inset(-knob.width(), -knob.height())
        k.behind(c, air) {
            k.fill.shader = null
            k.fill.color = floor
            it.drawRect(air, k.fill)
            it.concat(to)
            under.ciz(it)
        }
        k.glass(c, knob, min(knob.width(), knob.height()) / 2f, kind, t, n = 2f, place = "tutamak")
        c.restoreToCount(n)
        return true
    }

    /** The phone's own levels: a slider in a picture stands where the phone's stands. */
    fun volume(): Float = runCatching {
        val a = k.context.getSystemService(AudioManager::class.java)!!
        a.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }.getOrDefault(MIDDLE)

    fun brightness(): Float = runCatching {
        // the slider's scale is the eye's (BrightnessUtils), the setting's is the light's
        val x = 12f * Settings.System.getInt(k.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        if (x <= 1f) sqrt(x) * 0.5f else 0.17883277f * ln(x - 0.28466892f) + 0.55991073f
    }.getOrDefault(MIDDLE)

    /** One of the phone's own numbers (Settings.System), [def] when it cannot be told. */
    fun system(name: String, def: Int): Int = runCatching { Settings.System.getInt(k.context.contentResolver, name) }.getOrDefault(def)

    private companion object {
        const val MIDDLE = 0.6f
        const val KEEPS = 180
    }
}
