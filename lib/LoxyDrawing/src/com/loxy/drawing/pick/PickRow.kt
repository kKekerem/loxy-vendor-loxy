/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyHaptics
import com.loxy.common.LoxySpringValue
import com.loxy.parca.ParcaCip
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaRenkNoktasi
import com.loxy.parca.ParcaSatir
import com.loxy.parca.ParcaSembol
import com.loxy.parca.ParcaVurgu
import com.loxy.parca.ParcaYay
import com.loxy.parca.ParcaYazi
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A choice as one row of a list (item 409): its name and, under it, what is chosen. A tap opens it where it stands: the
 * options as small buttons with their names, a few words about the chosen one and the way [back]. There is no picture in
 * it: the only one is at the top of the page and plays what is chosen here.
 */
@SuppressLint("ViewConstructor")
class PickRow(context: Context, back: () -> Unit) : LinearLayout(context) {
    /**
     * [waits]: behind "… tane daha". [face]: the letters its name is written in. [color]: the dot in front of it, 0 = the
     * colour the phone picks by itself.
     */
    class Option(val value: String, val name: String, val waits: Boolean = false, val face: Typeface? = null, val color: Int? = null)

    private val dark = LoxyDesign.theme(context) != LoxyDesign.THEME_LIGHT
    private val ramp = LoxyColors.ramp(dark)
    private val d = resources.displayMetrics.density
    private val arrow = Arrow()
    private val head = ParcaSatir(context).ferah(true).koyu(dark).ozel(arrow)
    private val chips = ParcaCip.Grup(context)
    private val foot = PickFoot(context, back)
    private val inside = LinearLayout(context)
    private val fold = Fold()
    private var options: List<Option> = emptyList()
    private var buttons: List<ParcaCip> = emptyList()
    private var more: ParcaCip? = null
    private var all = false
    private var now = ""

    /** Whether the options show. */
    var open = false
        private set

    /** The row was opened or closed by a tap. */
    var turned: ((Boolean) -> Unit)? = null

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        head.setOnClickListener {
            LoxyHaptics.tick(head)
            open(!open, true)
            turned?.invoke(open)
        }
        addView(head, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        inside.orientation = VERTICAL
        inside.clipChildren = false
        inside.clipToPadding = false
        // a button's own room (4 dp) lies outside of the line the names begin on
        val side = px(LoxyDesign.ROW_SIDE - 4f)
        inside.setPadding(side, 0, side, px(BELOW))
        inside.addView(chips, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        inside.addView(foot, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        fold.addView(inside, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(fold, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        said()
    }

    private fun px(v: Float) = (v * d).roundToInt()

    fun show(title: CharSequence, options: List<Option>, chosen: String, choose: (String) -> Unit) {
        head.baslik(title.toString())
        this.options = options
        chips.removeAllViews()
        buttons = options.map { o ->
            val c = ParcaCip(context).metin(o.name).dolu(true).boy(HIGH).koyu(dark).secilebilir(false)
            if (o.face != null) c.yuz(o.face)
            if (o.color != null) c.simge(ParcaRenkNoktasi(context, 22f, if (o.color == 0) ParcaVurgu.renk(context) else o.color, o.color == 0))
            c.setOnClickListener {
                if (o.value.equals(now, ignoreCase = true)) return@setOnClickListener
                choose(o.value)
            }
            chips.addView(c)
            c
        }
        val hidden = options.count { it.waits }
        more = if (hidden == 0) null else ParcaCip(context).metin("").dolu(true).boy(HIGH).koyu(dark).secilebilir(false).also {
            it.setOnClickListener { unfold() }
            chips.addView(it)
        }
        all = more == null
        now = chosen
        follow(false)
    }

    /** What is chosen now, a few words [about] it, and whether that is [changed] since the page was opened. */
    fun select(value: String, about: CharSequence?, changed: Boolean) {
        val moves = !value.equals(now, ignoreCase = true)
        now = value
        foot.show(about, changed)
        follow(moves)
        if (open) fold.aim(true)
    }

    /** A choice that has nothing to do now is pale and stays closed. */
    fun usable(yes: Boolean) {
        if (head.isEnabled == yes) return
        head.isEnabled = yes
        alpha = if (yes) 1f else PALE
        if (!yes) open(false, isAttachedToWindow)
    }

    fun open(yes: Boolean, moves: Boolean) {
        if (open == yes) return
        open = yes
        arrow.turn(yes, moves)
        fold.aim(moves)
        said()
    }

    private fun said() {
        head.stateDescription = if (open) "Açık, kapatmak için dokun" else "Kapalı, seçenekler için dokun"
    }

    private fun follow(moves: Boolean) {
        var hidden = 0
        for ((o, c) in options.zip(buttons)) {
            val on = o.value.equals(now, ignoreCase = true)
            if (c.secili() != on) c.secili(on, moves && !ParcaYay.hareketAzalt(context))
            c.isSelected = on
            // the chosen one always shows
            c.visibility = if (all || !o.waits || on) VISIBLE else GONE
            if (c.visibility == GONE) hidden++
        }
        more?.visibility = if (hidden > 0) VISIBLE else GONE
        more?.metin("$hidden tane daha")
        val name = options.firstOrNull { it.value.equals(now, ignoreCase = true) }?.name
        head.alt(name ?: "Kendi seçimin").altRengi(LoxyColors.words(intArrayOf(ParcaVurgu.renk(context), ParcaVurgu.renk(context)), dark))
    }

    private fun unfold() {
        LoxyHaptics.tick(this)
        all = true
        val new = buttons.filter { it.visibility == GONE }
        follow(true)
        fold.aim(true)
        if (ParcaYay.hareketAzalt(context)) return
        new.forEachIndexed { i, c ->
            val there = LoxySpringValue(0f, ParcaYay.UYARI) { v, _, _ ->
                c.alpha = v.coerceIn(0f, 1f)
                c.scaleX = 0.8f + 0.2f * v
                c.scaleY = 0.8f + 0.2f * v
            }
            there.snapTo(0f)
            c.postDelayed({ there.animateTo(1f) }, 22L * i)
        }
    }

    /** The options, as high as they are open. */
    private inner class Fold : FrameLayout(context) {
        private var moving = false
        private val seen = Rect()
        private val tall = LoxySpringValue(0f, FOLD) { _, _, settled ->
            if (settled) {
                moving = false
                // the options of a row at the lower end of the screen come into sight
                if (open) post { requestRectangleOnScreen(Rect(0, 0, width, height), false) }
            }
            requestLayout()
        }

        init {
            clipChildren = false
            clipToPadding = false
        }

        /** What is inside changed, or the row turned: to the new height. */
        fun aim(moves: Boolean) {
            if (width == 0 || !moves || ParcaYay.hareketAzalt(context)) {
                tall.stop()
                moving = false
                requestLayout()
                return
            }
            val from = height
            inside.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val to = if (open) inside.measuredHeight else 0
            if (!moving && from == to) return requestLayout()
            if (!moving) tall.snapTo(from.toFloat())
            moving = true
            tall.animateTo(to.toFloat())
        }

        override fun onMeasure(w: Int, h: Int) {
            inside.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val full = inside.measuredHeight
            val high = if (moving) max(0, tall.value().roundToInt()) else if (open) full else 0
            inside.alpha = if (full == 0) 0f else (high / full.toFloat()).coerceIn(0f, 1f)
            // what cannot be seen cannot be read out or reached
            inside.visibility = if (high == 0) INVISIBLE else VISIBLE
            setMeasuredDimension(MeasureSpec.getSize(w), high)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = inside.layout(0, 0, r - l, inside.measuredHeight)

        override fun dispatchDraw(c: Canvas) {
            if (moving) {
                seen.set(0, 0, width, height)
                c.clipRect(seen)
            }
            super.dispatchDraw(c)
        }

        override fun onDetachedFromWindow() {
            tall.stop()
            moving = false
            super.onDetachedFromWindow()
        }
    }

    /** Down while the row is closed, up while it is open. */
    private inner class Arrow : View(context) {
        private val symbol = ParcaSembol.of(ParcaSembol.ASAGI, ParcaSembol.Agirlik.YARI_KALIN)
        private val way = LoxySpringValue(0f, ParcaYay.SECIM) { v, _, _ -> rotation = 180f * v }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun turn(up: Boolean, moves: Boolean) {
            val to = if (up) 1f else 0f
            if (moves && isAttachedToWindow && !ParcaYay.hareketAzalt(context)) way.animateTo(to) else way.snapTo(to)
        }

        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(px(ARROW), px(ARROW))

        override fun onDraw(c: Canvas) {
            symbol.setBounds(0, 0, width, height)
            symbol.setTint(ramp.labelTertiary)
            symbol.draw(c)
        }

        override fun onDetachedFromWindow() {
            way.snapTo(if (open) 1f else 0f)
            super.onDetachedFromWindow()
        }
    }

    private companion object {
        /** dp: a button, the room under the last line, the arrow. */
        const val HIGH = 38f
        const val BELOW = 10f
        const val ARROW = 18f
        const val PALE = 0.4f
        val FOLD = floatArrayOf(420f, 0.94f)
    }
}

/** Under the options: a few words about the chosen one, and the way back to the one the page was opened with. */
private class PickFoot(context: Context, back: () -> Unit) : LinearLayout(context) {
    private val words = TextView(context)
    private val undo = ParcaDugme(context).tur(ParcaDugme.Tur.DUZ).boy(ParcaDugme.Boy.KUCUK).sembol(ParcaSembol.GERI_AL).yazi("Geri al")
    private val there = LoxySpringValue(0f, ParcaYay.UYARI) { v, _, settled ->
        undo.alpha = v.coerceIn(0f, 1f)
        undo.scaleX = 0.86f + 0.14f * v
        undo.scaleY = 0.86f + 0.14f * v
        if (settled && !changed) undo.visibility = GONE
    }
    private var changed = false

    init {
        val d = resources.displayMetrics.density
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        minimumHeight = (44f * d).roundToInt()
        setPaddingRelative((4f * d).roundToInt(), (2f * d).roundToInt(), 0, 0)
        ParcaYazi.uygula(words, ParcaYazi.Stil.DIPNOT)
        words.maxLines = 2
        words.ellipsize = TextUtils.TruncateAt.END
        words.setTextColor(LoxyColors.ramp(LoxyDesign.theme(context) != LoxyDesign.THEME_LIGHT).labelSecondary)
        addView(words, LayoutParams(0, WRAP_CONTENT, 1f))
        undo.visibility = GONE
        undo.setOnClickListener { if (changed) back() }
        addView(undo, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        visibility = GONE
    }

    fun show(about: CharSequence?, changed: Boolean) {
        words.text = about ?: ""
        visibility = if (about.isNullOrEmpty() && !changed) GONE else VISIBLE
        if (changed == this.changed) return
        this.changed = changed
        if (changed) undo.visibility = VISIBLE
        val to = if (changed) 1f else 0f
        if (ParcaYay.hareketAzalt(context) || !isAttachedToWindow) there.snapTo(to) else there.animateTo(to)
    }

    override fun onDetachedFromWindow() {
        there.snapTo(if (changed) 1f else 0f)
        super.onDetachedFromWindow()
    }
}
