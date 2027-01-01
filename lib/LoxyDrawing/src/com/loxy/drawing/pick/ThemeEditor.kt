/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.loxy.common.LoxyColorTheme
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyHaptics
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxySpringValue
import com.loxy.parca.ParcaCip
import com.loxy.parca.ParcaDugme
import com.loxy.parca.ParcaKaydirici
import com.loxy.parca.ParcaRenkNoktasi
import com.loxy.parca.ParcaRenkPaneli
import com.loxy.parca.ParcaSegment
import com.loxy.parca.ParcaYay
import com.loxy.parca.ParcaYazi
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Tema oluştur" (item 424). Above, the phone's own screens; a finger on a part of one brings the colour picker up, and the
 * colour goes to everything that is the same kind of part: a pink page is pink on every page of the app, or of all apps. The
 * simple way is one colour for the whole phone, its app icons too. Nothing is stored before "Uygula".
 */
class ThemeEditor(
    context: Context,
    private val k: PickKit,
    screens: List<ThemeStage.Screen>,
    start: LoxyColorTheme,
    /** The settings a theme made before has changed (the app icons'), as they are now. */
    startSettings: Map<String, String?>,
    private val host: Host,
) : FrameLayout(context) {
    interface Host {
        /** Settings (the app icons') the pictures are to be drawn with; they are not stored. */
        fun staged(values: Map<String, String?>)

        /** Stores the theme and the settings that go with it. */
        fun apply(theme: LoxyColorTheme, settings: Map<String, String?>)

        fun close()
    }

    /** A part that can have a colour. [key]: the setting it is kept in, for what is not in the colour file. */
    private class Role(val id: String, val name: String, val about: String, val key: String? = null)

    private class Step(val theme: LoxyColorTheme, val settings: Map<String, String?>, val one: Boolean)

    private val stage = ThemeStage(k, screens)
    private val dark get() = k.dark

    private var theme = start
    private val settings = LinkedHashMap(startSettings)
    private val past = ArrayDeque<Step>()

    /** All of one colour; else part by part. */
    private var one = start.way() != LoxyColorTheme.PARTS
    private var role: Role? = null
    private var onlyHere = false

    /** A finger is still on the picker: its steps are one change. */
    private var choosing = false

    private val picture = Picture(context)
    private val title = TextView(context)
    private val undo = ParcaDugme(context).tur(ParcaDugme.Tur.DUZ).boy(ParcaDugme.Boy.KUCUK).yazi("Geri al")
    private val done = ParcaDugme(context).tur(ParcaDugme.Tur.BIRINCIL).boy(ParcaDugme.Boy.KUCUK).yazi("Uygula")
    private val bar = LinearLayout(context)
    private val name = TextView(context)
    private val about = TextView(context)
    private val way = ParcaSegment(context)
    private val chips = ParcaCip.Grup(context).tekSecim(true)
    private val chipRow = HorizontalScrollView(context)
    private val where = ParcaSegment(context)
    private val picker = ParcaRenkPaneli(context)
    private val strengthName = TextView(context)
    private val strength = ParcaKaydirici(context)
    private val own = ParcaDugme(context).tur(ParcaDugme.Tur.DUZ).boy(ParcaDugme.Boy.ORTA)
    private val head = LinearLayout(context)
    private val tools = LinearLayout(context)
    private val sheet = LinearLayout(context)
    private val scroll = ScrollView(context)

    /** What the names below show now: the colour in front of each, and the app in "Yalnız …". */
    private val dots = IntArray(ROLES.size)
    private var place = ""

    private var top = 0
    private var bottom = 0

    /** 0 = the screens have the room, 1 = the picker is up. */
    private val open = LoxySpringValue(0f, ParcaYay.SAYFA) { _, _, _ -> settle() }

    init {
        clipChildren = false
        setBackgroundColor(LoxyDesign.bg(k.theme))
        buildBar()
        buildSheet()
        addView(picture)
        addView(scroll)
        addView(bar)
        show(false)
    }

    /** The room the system's bars take. */
    fun insets(top: Int, bottom: Int) {
        if (top == this.top && bottom == this.bottom) return
        this.top = top
        this.bottom = bottom
        requestLayout()
    }

    /** The wallpaper, the icons or the phone's theme changed. */
    fun refresh() {
        stage.forget()
        picture.invalidate()
    }

    private fun px(v: Float) = (v * k.density).roundToInt()

    private fun buildBar() {
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.clipChildren = false
        bar.setPadding(px(16f), 0, px(16f), 0)
        val leave = ParcaDugme.geri(context)
        leave.setOnClickListener { host.close() }
        ParcaYazi.uygula(title, ParcaYazi.Stil.BASLIK3)
        title.text = "Tema oluştur"
        title.setTextColor(LoxyDesign.textPrimary(k.theme))
        title.isSingleLine = true
        title.isAccessibilityHeading = true
        undo.setOnClickListener { back() }
        done.setOnClickListener {
            LoxyHaptics.toggle(it)
            host.apply(result(), settings)
        }
        bar.addView(leave)
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(12f) })
        bar.addView(undo)
        bar.addView(done, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(8f) })
    }

    private fun buildSheet() {
        for (l in listOf(head, tools, sheet)) {
            l.orientation = LinearLayout.VERTICAL
            l.clipChildren = false
            l.clipToPadding = false
        }
        ParcaYazi.uygula(name, ParcaYazi.Stil.GOVDE_KALIN)
        name.setTextColor(LoxyDesign.textPrimary(k.theme))
        name.gravity = Gravity.CENTER
        ParcaYazi.uygula(about, ParcaYazi.Stil.DIPNOT)
        about.setTextColor(LoxyColors.ramp(dark).labelSecondary)
        about.gravity = Gravity.CENTER
        about.minLines = 1
        about.maxLines = 2
        about.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        head.addView(name, line(0f))
        head.addView(about, line(2f))

        way.setOgeler("Tek renk", "Parça parça")
        way.setSecili(if (one) 0 else 1)
        way.setDinleyici { _, i, user -> if (user) turn(i == 0) }
        head.addView(way, line(12f))

        for (r in ROLES) chips.ekle(r.name, 0).also { chip ->
            chip.dinleyici(object : ParcaCip.Dinleyici {
                override fun secimDegisti(c: ParcaCip, secili: Boolean) {
                    // the chosen part stays chosen when its name is tapped once more
                    if (secili && role !== r) choose(r, true) else if (!secili && role === r) c.secili(true, false)
                }
            })
        }
        chipRow.isHorizontalScrollBarEnabled = false
        chipRow.clipToPadding = false
        chipRow.setPadding(px(SIDE), px(4f), px(SIDE), px(4f))
        chipRow.addView(chips)
        head.addView(chipRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(10f) })

        where.setOgeler("Her yerde", "Yalnız burada")
        where.setDinleyici { _, i, user -> if (user) here(i == 1) }
        tools.addView(where, line(8f))
        picker.dinleyici { _, _, color, settled -> color(color, settled) }
        tools.addView(picker, line(16f))

        ParcaYazi.uygula(strengthName, ParcaYazi.Stil.DIPNOT)
        strengthName.setTextColor(LoxyColors.ramp(dark).labelSecondary)
        strengthName.text = "Rengin gücü"
        strength.setAralik(0f, 100f)
        strength.contentDescription = "Rengin gücü"
        strength.setDinleyici(object : ParcaKaydirici.Dinleyici {
            override fun degisti(s: ParcaKaydirici, value: Float, user: Boolean) {
                if (user) strong(value.roundToInt(), false)
            }

            override fun bitti(s: ParcaKaydirici) = strong(s.deger.roundToInt(), true)
        })
        tools.addView(strengthName, line(16f))
        tools.addView(strength, line(4f))
        own.setOnClickListener { reset() }
        tools.addView(own, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = px(12f)
        })

        sheet.addView(head)
        sheet.addView(tools)
        scroll.isVerticalScrollBarEnabled = false
        scroll.clipToPadding = false
        scroll.addView(sheet)
    }

    private fun line(above: Float) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = px(above)
            marginStart = px(SIDE)
            marginEnd = px(SIDE)
        }

    // ------------------------------------------------------------------ what is chosen

    /** The theme as it stands on the screen: what was made the other way is kept, but does not count. */
    private fun result(): LoxyColorTheme {
        val any = if (one) theme.tint() != 0 else LoxyColorTheme.ROLES.any { r -> theme.role(null, r) != 0 || theme.apps().any { theme.role(it, r) != 0 } }
        return theme.with("tema.yol", if (!any) LoxyColorTheme.OFF else if (one) LoxyColorTheme.ONE else LoxyColorTheme.PARTS)
    }

    private fun remember() {
        if (choosing) return
        past.addLast(Step(theme, LinkedHashMap(settings), one))
        if (past.size > STEPS) past.removeFirst()
    }

    private fun back() {
        val to = past.removeLastOrNull() ?: return
        LoxyHaptics.tick(this)
        theme = to.theme
        settings.clear()
        settings.putAll(to.settings)
        one = to.one
        if (one) role = null
        host.staged(settings)
        way.setSecili(if (one) 0 else 1)
        show(true)
    }

    /** From one way to the other. */
    private fun turn(toOne: Boolean) {
        if (one == toOne) return
        remember()
        one = toOne
        role = null
        light(null)
        if (one) iconsOf(theme.tint()) else settings.clear()
        host.staged(settings)
        show(true)
    }

    private fun here(only: Boolean) {
        onlyHere = only
        show(true)
    }

    /** A part was touched or its name was tapped. [byName]: the screens go to one that has it. */
    private fun choose(r: Role, byName: Boolean) {
        role = r
        LoxyHaptics.tick(this)
        if (byName && !stage.has(r.id)) {
            val there = stage.screens.indices.sortedBy { abs(it - stage.middle) }.firstOrNull { i ->
                val before = stage.at
                stage.at = i.toFloat()
                stage.has(r.id).also { stage.at = before }
            }
            if (there != null) picture.go(there)
        }
        light(r.id)
        show(true)
    }

    private fun touched(what: String?) {
        if (what == null) {
            about.text = "Burada cam ya da resim var. Camın rengi Cam sayfasında, resim duvar kâğıdında."
            return
        }
        // in the simple way every part leads to the one colour
        if (one) return open.animateTo(1f)
        ROLES.firstOrNull { it.id == what || what == ThemeStage.ICONS && it.key == LoxyKeys.ICON_COLOR_GLYPH }?.let { choose(it, false) }
    }

    private fun color(color: Int, settled: Boolean) {
        remember()
        choosing = !settled
        light(null)
        val word = LoxyColorTheme.word(color)
        val r = role
        when {
            one -> {
                theme = theme.with("tek_renk.renk", word)
                // the icons are pictures that are made anew: once, when the finger lets go
                if (settled) {
                    iconsOf(color)
                    host.staged(settings)
                }
            }
            r == null -> return
            r.key != null -> {
                settings[LoxyKeys.ICON_MODE] = "tinted"
                settings[r.key] = word
                if (settled) host.staged(settings)
            }
            else -> theme = theme.with(section(r), word)
        }
        show(true)
    }

    private fun section(r: Role) = "${if (onlyHere) stage.screens[stage.middle].app else LoxyColorTheme.EVERYWHERE}.${r.id}"

    private fun strong(value: Int, settled: Boolean) {
        remember()
        choosing = !settled
        theme = theme.with("tek_renk.guc", value.toString())
        show(true)
    }

    /** App icons all of one colour, as on the home screen when they are tinted: dark plates, the signs in the colour. */
    private fun iconsOf(color: Int) {
        settings.clear()
        if (color == 0) return
        settings[LoxyKeys.ICON_MODE] = "tinted"
        settings[LoxyKeys.ICON_COLOR_BG] = LoxyColorTheme.word(LoxyColors.mix(LoxyColors.CELL_DARK, color, 0.10f))
        settings[LoxyKeys.ICON_COLOR_GLYPH] = LoxyColorTheme.word(color)
        settings[LoxyKeys.ICON_COLOR_DETAIL] = LoxyColorTheme.word(LoxyColors.mix(color, -1, 0.35f))
    }

    /** The part gets back what it had before any theme; in the simple way the whole phone does. */
    private fun reset() {
        remember()
        LoxyHaptics.tick(this)
        val r = role
        if (one) {
            theme = theme.with("tek_renk.renk", null)
            settings.clear()
            host.staged(settings)
        } else if (r != null && r.key != null) {
            settings.remove(r.key)
            host.staged(settings)
        } else if (r != null) {
            theme = theme.with(section(r), null)
        }
        show(true)
    }

    // ------------------------------------------------------------------ what is seen

    private val lamp = LoxySpringValue(0f, ParcaYay.SAYFA) { v, _, _ ->
        stage.light = v.coerceIn(0f, 1f)
        picture.invalidate()
    }
    private val dim = Runnable { lamp.animateTo(0f) }

    /** Shows for a moment where the role [of] is, by taking everything else back. */
    private fun light(of: String?) {
        removeCallbacks(dim)
        if (of == null) return lamp.animateTo(0f)
        stage.lit = of
        lamp.animateTo(1f)
        postDelayed(dim, LIT)
    }

    private fun show(moves: Boolean) {
        val shown = result()
        stage.theme = shown
        picture.invalidate()
        val r = role
        val screen = stage.screens[stage.middle]
        val parts = !one
        name.text = if (parts && r != null) r.name else screen.name
        about.text = when {
            !shown.readable(screen.app, dark) -> "Yazı bu renklerin üstünde zor okunuyor."
            one -> "Bütün telefon bu rengin tonlarında: simgeler, Ayarlar, uygulamalar."
            r != null -> r.about
            else -> "Bir yere dokun, rengini seç."
        }
        chipRow.visibility = if (parts) VISIBLE else GONE
        if (parts) ROLES.forEachIndexed { i, each ->
            val chip = chips.getChildAt(i) as ParcaCip
            val color = colorOf(each)
            if (dots[i] != color) {
                dots[i] = color
                chip.simge(ParcaRenkNoktasi(context, 16f, color, false))
            }
            if (chip.secili() != (each === r)) chip.secili(each === r, moves)
        }
        where.visibility = if (parts && r != null && r.key == null) VISIBLE else GONE
        if (place != screen.name) {
            place = screen.name
            where.setOgeler("Her yerde", "Yalnız $place")
        }
        if (where.secili != (if (onlyHere) 1 else 0)) where.setSecili(if (onlyHere) 1 else 0)
        strengthName.visibility = if (one) VISIBLE else GONE
        strength.visibility = strengthName.visibility
        strength.setDeger(theme.strength().toFloat(), false)
        if (!choosing) picker.renk(if (one) theme.tint().takeIf { it != 0 } ?: k.accent else r?.let(::colorOf) ?: k.accent)
        own.yazi(if (one) "Telefonun kendi renkleri" else "Eski rengine döndür")
        own.visibility = if (one && theme.tint() != 0 || parts && r != null && given(r)) VISIBLE else INVISIBLE
        undo.visibility = if (past.isEmpty()) GONE else VISIBLE
        done.isEnabled = past.isNotEmpty()
        picture.contentDescription = "Önizleme: ${screen.name}"
        val to = if (one || r != null) 1f else 0f
        if (moves && isLaidOut && !ParcaYay.hareketAzalt(context)) open.animateTo(to) else open.snapTo(to)
        settle()
    }

    private fun colorOf(r: Role): Int {
        if (r.key == null) return stage.colorOf(r.id)
        return (settings[r.key] ?: k.values(r.key))?.takeIf { it.isNotEmpty() }?.let(k.colors) ?: LoxyColors.pick(LoxyColors.GRAY, dark)
    }

    private fun given(r: Role) = if (r.key != null) settings[r.key] != null else theme.values()[section(r)] != null

    // ------------------------------------------------------------------ where it is

    private val closed get() = head.height + px(14f) + bottom

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val height = MeasureSpec.getSize(h)
        bar.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(px(BAR), MeasureSpec.EXACTLY))
        sheet.setPadding(0, 0, 0, bottom + px(16f))
        scroll.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((height * MOST).roundToInt(), MeasureSpec.AT_MOST),
        )
        picture.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(max(0, height - top - px(BAR)), MeasureSpec.EXACTLY),
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        bar.layout(0, top, w, top + bar.measuredHeight)
        picture.layout(0, top + bar.measuredHeight, w, h)
        scroll.layout(0, h - scroll.measuredHeight, w, h)
        settle()
    }

    /** Everything where [open] has it: the picker below the screen's edge or up, the screens as high as what is left. */
    private fun settle() {
        if (scroll.height == 0) return
        val p = open.value()
        val down = max(0, scroll.height - closed)
        scroll.translationY = down * (1f - p)
        tools.alpha = p.coerceIn(0f, 1f)
        picture.room = picture.height - closed - down * p
        picture.full = (picture.height - closed).toFloat()
        picture.invalidate()
    }

    /** The screens; a finger moves them sideways or touches a part. */
    private inner class Picture(context: Context) : View(context) {
        var room = 0f
        var full = 0f
        private val r = RectF()
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var speed: VelocityTracker? = null
        private var downX = 0f
        private var downY = 0f
        private var from = 0f
        private var drags = false
        private val move = LoxySpringValue(0f, ParcaYay.APPLE_SNAPPY) { v, _, settled ->
            val before = stage.middle
            stage.at = v
            if (stage.middle != before || settled) show(true)
            invalidate()
        }

        fun go(i: Int) = move.animateTo(i.toFloat())

        override fun onDraw(c: Canvas) {
            if (room < 2f || full < 2f) return
            place()
            k.unit = k.density
            k.frame()
            stage.draw(c, r, full - px(20f), LoxyDesign.bg(k.theme))
            k.hold(c)
        }

        private fun place() = r.set(0f, px(10f).toFloat(), width.toFloat(), room - px(10f))

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val v = speed ?: VelocityTracker.obtain().also { speed = it }
            v.addMovement(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (e.y > room) return false
                    move.stop()
                    downX = e.x
                    downY = e.y
                    from = stage.at
                    drags = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!drags && abs(e.x - downX) > slop) {
                        drags = true
                        downX = e.x
                    }
                    if (drags) {
                        place()
                        val to = from - (e.x - downX) / stage.step(r.height())
                        val last = stage.screens.lastIndex.toFloat()
                        // beyond the first and the last it follows more and more slowly
                        move.snapTo(if (to < 0f) to * 0.3f else if (to > last) last + (to - last) * 0.3f else to)
                        stage.at = move.value()
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (drags) {
                        v.computeCurrentVelocity(1000)
                        val way = -v.xVelocity / stage.step(r.height())
                        val next = if (abs(way) > 0.6f) (if (way > 0) kotlin.math.floor(from) + 1 else kotlin.math.ceil(from) - 1) else stage.at.roundToInt().toFloat()
                        move.animateTo(next.coerceIn(0f, stage.screens.lastIndex.toFloat()))
                        move.kick(way)
                    } else {
                        performClick()
                        tap(e.x, e.y)
                    }
                    end()
                }
                MotionEvent.ACTION_CANCEL -> {
                    move.animateTo(stage.middle.toFloat())
                    end()
                }
            }
            return true
        }

        private fun end() {
            speed?.recycle()
            speed = null
        }

        private fun tap(x: Float, y: Float) {
            place()
            val what = stage.touched(x, y, r, full - px(20f))
            if (what == ThemeStage.BESIDE) return go((stage.middle + if (x > width / 2f) 1 else -1).coerceIn(0, stage.screens.lastIndex))
            touched(what)
        }

        override fun performClick(): Boolean = super.performClick()

        // without seeing, the screens are turned here; the parts have their names below
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.isScrollable = true
            if (stage.middle < stage.screens.lastIndex) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            if (stage.middle > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(action: Int, args: android.os.Bundle?): Boolean {
            val by = when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
                else -> return super.performAccessibilityAction(action, args)
            }
            go((stage.middle + by).coerceIn(0, stage.screens.lastIndex))
            return true
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(dim)
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ for the workshop's pictures

    /** As if the screen [i] were in front and the part [part] had been touched and given [color]. */
    fun pose(i: Int, part: String?, color: Int, lit: Boolean) {
        stage.at = i.toFloat()
        ROLES.firstOrNull { it.id == part }?.let {
            one = false
            way.setSecili(1)
            role = it
            if (color != 0) color(color, true)
            stage.lit = it.id
        }
        show(false)
        stage.light = if (lit) 1f else 0f
    }

    private companion object {
        const val BAR = 56f
        const val SIDE = 20f
        const val STEPS = 40

        /** How long everything else stays back after a touch. */
        const val LIT = 900L

        /** The most of the window the picker takes. */
        const val MOST = 0.64f

        val ROLES = listOf(
            Role(LoxyColorTheme.PAGE, "Zemin", "Sayfaların arkası."),
            Role(LoxyColorTheme.CARD, "Kart", "Satırların ve kutuların arkası."),
            Role(LoxyColorTheme.WORDS, "Yazı", "Başlıklar ve adlar."),
            Role(LoxyColorTheme.NOTES, "Açıklama", "Adların altındaki küçük yazı."),
            Role(LoxyColorTheme.ACCENT, "Vurgu", "Seçili olan, düğmeler ve bağlantılar."),
            Role(LoxyColorTheme.SWITCH, "Anahtar", "Açık duran anahtarlar."),
            Role(LoxyColorTheme.TRACK, "Yuva", "Kaydırıcının ve kapalı anahtarın içi."),
            Role(LoxyColorTheme.SYMBOLS, "Renkli simge", "Satırların, panelin ve grafiklerin renkleri."),
            Role(ThemeStage.ICONS, "Uygulama simgesi", "Ana ekrandaki simgelerin işareti.", LoxyKeys.ICON_COLOR_GLYPH),
            Role("ikon_zemin", "Simge zemini", "Ana ekrandaki simgelerin arkası.", LoxyKeys.ICON_COLOR_BG),
        )
    }
}
