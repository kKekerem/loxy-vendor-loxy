/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyCanvasLayout
import com.loxy.common.LoxyColorTheme
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxyGlassHue
import com.loxy.common.LoxyIconHue
import com.loxy.common.LoxyIconPlate
import com.loxy.common.LoxySquircle
import com.loxy.drawing.Springs
import com.loxy.parca.ParcaSembol
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One of the phone's own apps, as the home screen shows it. */
class PickIcon(val label: String, val bitmap: Bitmap, val color: Int) {
    /** The colour the app is known by, 0 = its icon has none. */
    val hue: Int by lazy { LoxyIconHue.of(BitmapDrawable(null as android.content.res.Resources?, bitmap)) }
}

/** What the scenes of a choice page draw with: the phone's own wallpaper, icons, colours and live values. */
class PickKit(val context: Context) {
    val density = context.resources.displayMetrics.density

    /** Pixels of one unit: a dp, or a dp of the small screen that is being drawn ([at]). */
    var unit = density

    /** The phone's screen in dp. */
    var screenWidth = 436f
    var screenHeight = 945f
    var theme = LoxyDesign.THEME_DARK
    val dark get() = theme != LoxyDesign.THEME_LIGHT
    var accent = LoxyDesign.ACCENT_DEFAULT
    var card = LoxyColors.CELL_DARK
    var ink = Color.WHITE
    var ink2 = 0x99FFFFFF.toInt()

    /** The home screen wallpaper; null while it loads (the stage is the card colour until then). */
    var wallpaper: Bitmap? = null
        set(b) {
            field = b
            wallDark = b == null && theme != LoxyDesign.THEME_LIGHT || b != null && topLuminance(b) < 0.5f
            forget()
        }

    /** Whether the top of the wallpaper is dark: the status bar over it is white then. */
    var wallDark = true
        private set
    var icons: List<PickIcon> = emptyList()
        set(v) {
            field = v
            rims.clear()
            forget()
        }

    /** The lock screen's document (for a scene of the lock screen), and the colours its clock takes from the wallpaper. */
    var lock: LoxyCanvasLayout? = null
    var wallInkDark = 0
    var wallInkLight = 0
    var hours24 = true

    /** Height of the status bar in dp: the lock screen's elements start below it. */
    var barsTop = 40f

    /** The phone's own camera in the screen, in dp of the screen; empty = none. [cameraOnEdge]: a notch, not a hole. */
    val cutout = RectF()
    var cameraOnEdge = false
    val hasCamera get() = !cutout.isEmpty

    /** The card that is being drawn is the picture itself: no body of its own inside it. */
    var bare = false

    /** Lower end of the window a scene is seen through, for one that shows the other end of the screen. */
    var windowBottom = 0f

    /** Takes the camera from the display. */
    fun camera(cut: android.view.DisplayCutout?) {
        cameraOnEdge = com.loxy.drawing.island.IslandBody.camera(cut, cutout)
        cutout.set(cutout.left / density, cutout.top / density, cutout.right / density, cutout.bottom / density)
    }

    fun cameraRect(s: RectF, out: RectF): RectF {
        out.set(cutout)
        out.set(s.left + dp(out.left), s.top + dp(out.top), s.left + dp(out.right), s.top + dp(out.bottom))
        return out
    }

    /** Draws the camera as the phone has it. */
    fun camera(c: Canvas, s: RectF) {
        if (!hasCamera) return
        val r = cameraRect(s, lens)
        if (!cameraOnEdge) {
            fill.shader = null
            fill.color = Color.BLACK
            c.drawRoundRect(r, min(r.width(), r.height()) / 2f, min(r.width(), r.height()) / 2f, fill) // parca: telefonun kamerası
            return
        }
        val n = c.save()
        c.translate(0f, s.top)
        r.offset(0f, -s.top)
        body.draw(c, r, r.width() / 2f, dp(9f), null, 0f, 0f, unit)
        c.restoreToCount(n)
    }

    private val lens = RectF()
    private val body by lazy { com.loxy.drawing.island.IslandBody() }

    /** The phone's own charge and clock. */
    var level = 100
    var time = ""

    /** Other values of the same page that the scenes follow (key -> stored value). */
    var values: (String) -> String? = { null }

    /** What a colour setting's value is on this phone: "#RRGGBB", or a role of the wallpaper's colours. */
    var colors: (String) -> Int = { runCatching { Color.parseColor(it) }.getOrDefault(0) }
    /** The body typeface of a font package of loxy_v_font, null = the phone's own. */
    var fonts: (String) -> Typeface? = { null }
    var typeface: (Int) -> Typeface = { w ->
        Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY, Typeface.NORMAL), w, false)
    }

    val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    /** Draws the app [Int] the way the home screen does; the two strings are a setting to show it with (null = as set). */
    var iconPainter: ((Canvas, RectF, Int, String?, String?) -> Unit)? = null
    internal val sheets = PickSheets()
    internal val glass = PickGlass()

    /** The system's own parts, for the pictures (item 363.3). */
    internal val parts = PickParts(this)
    internal val settings = SettingsPages(this)
    private val symbols = HashMap<Int, ParcaSembol>()
    private val matrix = Matrix()
    private val faces = HashMap<Int, Typeface>()
    private val glyphs = HashMap<String, Bitmap?>()
    private val stamp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** Before the first scene of a frame, and after the last one ([hold]): what is drawn once stays drawn. */
    fun frame() {
        val coat = cam.state("parca.simge", "cizgi.")
        if (coat != coats) {
            // the picture of an app icon has the coat and the line in it
            coats = coat
            sheets.forget()
            plates.clear()
        }
        glass.frame()
        sheets.frame()
    }

    private var coats = ""

    /** Item 421: a glass file of its own for these pictures (the workshop's); null = the phone's. */
    var own: LoxyCam? = null

    /** What [glassed] shows. */
    @PublishedApi internal var shown: LoxyCam? = null

    /** The glass everything here is drawn with. */
    val cam: LoxyCam get() = shown ?: own ?: LoxyCam.now()

    private var triedOf: LoxyCam? = null
    private val tried = HashMap<String, LoxyCam>()

    /** [draw] with one value of the glass file (or its row in Settings) being [value]. */
    inline fun glassed(name: String, value: String, draw: () -> Unit) {
        val before = shown
        shown = other(name, value)
        draw()
        shown = before
    }

    @PublishedApi internal fun other(name: String, value: String): LoxyCam {
        val now = cam
        if (now.word(name) == value) return now
        if (triedOf !== now) {
            triedOf = now
            tried.clear()
        }
        return tried.getOrPut("$name=$value") { now.with(name, value) }
    }

    /** What tells the pictures of one theme from those of another ([dressed]); part of the name of all that is kept. */
    internal var mark = ""
        private set

    /** Item 424: [draw] in the colours the app [app] has with [theme]. */
    fun dressed(theme: LoxyColorTheme, app: String, draw: () -> Unit) {
        val before = mark
        val own = intArrayOf(accent, card, ink, ink2)
        LoxyColorTheme.inside(theme, app) {
            val ramp = LoxyColors.ramp(dark)
            mark = "$app ${theme.sign(app)}"
            accent = LoxyColorTheme.accent(own[0])
            card = ramp.cell
            ink = ramp.labelPrimary
            ink2 = ramp.labelSecondary
            try {
                draw()
            } finally {
                mark = before
                accent = own[0]
                card = own[1]
                ink = own[2]
                ink2 = own[3]
            }
        }
    }

    fun hold(c: Canvas) = glass.hold(c)

    fun dp(v: Float) = v * unit

    /** Everything in [draw] is measured in [u]. */
    inline fun at(u: Float, draw: () -> Unit) {
        val old = unit
        unit = u
        draw()
        unit = old
    }

    /** What a row of Settings stands at; what belongs to the glass is in its file, not among the settings. */
    fun value(key: String): String? = if (LoxyCam.isKey(key)) cam.row(key) else values(key)

    fun flag(key: String, def: Boolean): Boolean =
        when (value(key)) {
            null, "" -> def
            "0", "false", "hayir" -> false
            else -> true
        }

    fun number(key: String, def: Int): Int = value(key)?.toFloatOrNull()?.toInt() ?: def

    /** A colour setting, 0 = none chosen. */
    fun color(key: String): Int = value(key)?.takeIf { it.isNotEmpty() }?.let(colors) ?: 0

    fun choice(key: String, def: String): String = value(key)?.ifEmpty { null } ?: def

    /** A rounded body: near-circular corners (never a square one). */
    fun body(c: Canvas, r: RectF, radius: Float, color: Int, n: Float = LoxySquircle.N_CARD) {
        fill.shader = null
        fill.color = color
        c.drawPath(outline(r, radius, n), fill)
        // what is thinner than this is a line itself (a cursor, the home bar)
        if (min(r.width(), r.height()) >= dp(LINED)) edge(c, r, radius, color, n)
    }

    /** Item 349.3: the thin lit line every object has along its edge. */
    fun edge(c: Canvas, r: RectF, radius: Float, color: Int, n: Float = LoxySquircle.N_CARD) {
        val i = LoxyEdge.inset(unit)
        within.set(r)
        within.inset(i, i)
        val round = min(radius, min(r.width(), r.height()) / 2f)
        LoxyEdge.draw(c, outline(within, round - i, n), r, round, color, 1f, unit)
    }

    private val within = RectF()

    /** The outline of a body. A body that stays where it is keeps its path, so the GPU keeps its mask too. */
    fun outline(r: RectF, radius: Float, n: Float = LoxySquircle.N_CARD): Path {
        val round = min(radius, min(r.width(), r.height()) / 2f)
        look.set(r, round, n, false)
        return outlines[look] ?: Path().also {
            LoxySquircle.addRect(it, r, round, n)
            keep(it)
        }
    }

    private val iconShape by lazy { Path().also { LoxySquircle.addIcon(it, RectF(0f, 0f, 1f, 1f)) } }
    private val iconAt = Path()
    private val iconPlace = Matrix()

    /** The outline of an app icon on [r], in the shape icons have in the whole system. The path is good until the next call. */
    fun iconOutline(r: RectF): Path {
        iconPlace.setScale(r.width(), r.height())
        iconPlace.postTranslate(r.left, r.top)
        iconShape.transform(iconPlace, iconAt)
        return iconAt
    }

    /** What is left of [r] around its rounded body: the four corners. */
    private fun corners(r: RectF, radius: Float): Path {
        val n = LoxySquircle.N_CARD
        look.set(r, radius, n, true)
        return outlines[look] ?: Path().also {
            LoxySquircle.addRect(it, r, min(radius, min(r.width(), r.height()) / 2f), n)
            // one pixel further out: the edge pixels of the picture are half covered
            it.addRect(r.left - 1f, r.top - 1f, r.right + 1f, r.bottom + 1f, Path.Direction.CW)
            it.fillType = Path.FillType.EVEN_ODD
            keep(it)
        }
    }

    private fun keep(p: Path) {
        outlines[look.copy()] = p
        if (outlines.size > 160) outlines.remove(outlines.keys.first())
    }

    /** Key of [outlines]. */
    private class Look(var l: Float = 0f, var t: Float = 0f, var r: Float = 0f, var b: Float = 0f, var radius: Float = 0f, var n: Float = 0f, var around: Boolean = false) {
        fun set(a: RectF, radius: Float, n: Float, around: Boolean) {
            l = a.left
            t = a.top
            r = a.right
            b = a.bottom
            this.radius = radius
            this.n = n
            this.around = around
        }

        fun copy() = Look(l, t, r, b, radius, n, around)
        override fun hashCode() = ((((l.toBits() * 31 + t.toBits()) * 31 + r.toBits()) * 31 + b.toBits()) * 31 + radius.toBits()) * 31 + n.toBits() + if (around) 1 else 0
        override fun equals(other: Any?) = other is Look && l == other.l && t == other.t && r == other.r && b == other.b &&
            radius == other.radius && n == other.n && around == other.around
    }

    private val look = Look()
    private val outlines = LinkedHashMap<Look, Path>(64, 0.75f, true)

    /** The colour a picture lies on ([framed] paints its corners with it). */
    var ground = 0

    /**
     * [draw] inside the rounded [r], which lies on [ground]: the corners are painted over instead of cut out, because a
     * cut along a curve is worked out by the processor in every frame.
     */
    inline fun framed(c: Canvas, r: RectF, radius: Float, draw: () -> Unit) {
        val s = c.save()
        c.clipRect(r)
        draw()
        c.restoreToCount(s)
        cover(c, r, radius)
    }

    fun cover(c: Canvas, r: RectF, radius: Float) {
        fill.shader = null
        fill.color = ground
        c.drawPath(corners(r, radius), fill)
    }

    inline fun clipped(c: Canvas, r: RectF, radius: Float, draw: () -> Unit) {
        val s = c.save()
        c.clipPath(outline(r, radius))
        draw()
        c.restoreToCount(s)
    }

    /** The wallpaper filling [r] (centre crop); [zoom] around the middle. */
    fun wall(c: Canvas, r: RectF, zoom: Float = 1f, alpha: Float = 1f) {
        val b = wallpaper
        if (b == null) {
            fill.color = LoxyDesign.withAlpha(card, alpha)
            c.drawRect(r, fill)
            return
        }
        // by a matrix, not by a rectangle of whole pixels: a slow zoom must not go in steps
        val s = max(r.width() / b.width, r.height() / b.height) * zoom
        matrix.setScale(s, s)
        matrix.postTranslate(r.centerX() - b.width * s / 2f, r.centerY() - b.height * s / 2f)
        fill.shader = null
        fill.color = Color.BLACK
        fill.alpha = (255 * clamp(alpha)).toInt()
        val n = c.save()
        c.clipRect(r)
        c.drawBitmap(b, matrix, fill)
        c.restoreToCount(n)
        fill.alpha = 255
    }

    fun icon(c: Canvas, r: RectF, i: Int, key: String? = null, value: String? = null, alpha: Float = 1f) {
        if (c.isHardwareAccelerated) {
            sheets.icon(c, r, i, icons.size, "$key=$value", clamp(alpha)) { on, at, n -> paintIcon(on, at, n, key, value) }
            return
        }
        val n = if (alpha < 1f) c.saveLayerAlpha(r, (255 * clamp(alpha)).toInt()) else c.save()
        paintIcon(c, r, i, key, value)
        c.restoreToCount(n)
    }

    /** App [i] on [r], much larger than the [small] icon it is at home: one picture for the whole way of growing. */
    fun large(c: Canvas, r: RectF, i: Int, small: Float) {
        if (icons.isEmpty() || r.width() < 1f) return
        if (!c.isHardwareAccelerated) return icon(c, r, i)
        val side = small * if (r.width() <= small * 1.7f) 1.7f else 3.2f
        val n = c.save()
        c.translate(r.left, r.top)
        c.scale(r.width() / side, r.width() / side)
        big.set(0f, 0f, side, side)
        sheets.still(c, big, "large $i", 1f) { on, at -> paintIcon(on, at, i, null, null) }
        c.restoreToCount(n)
    }

    private val big = RectF()
    private val plates = HashMap<Int, Int>()

    /** The colour of the plate of icon [i]: what the icon has along its edge. */
    fun plate(i: Int): Int {
        val n = if (icons.isEmpty()) 0 else i % icons.size
        return plates.getOrPut(n) {
            val base = if (theme == LoxyDesign.THEME_LIGHT) Color.WHITE else PLATE_DARK
            val own = LoxyDesign.tint(base, if (icons.isEmpty()) accent else icons[n].color, 0.5f)
            val b = Bitmap.createBitmap(PLATE, PLATE, Bitmap.Config.ARGB_8888)
            // an icon that only the graphics chip can draw has the app's own colour instead
            runCatching { paintIcon(Canvas(b), RectF(0f, 0f, PLATE.toFloat(), PLATE.toFloat()), n, null, null) }
            if (Color.alpha(b.getPixel(PLATE / 2, PLATE / 12)) > 200) LoxyIconPlate.rim(b, null) else own
        }
    }

    private fun paintIcon(c: Canvas, r: RectF, i: Int, key: String?, value: String?) {
        val own = iconPainter
        if (own != null) return own(c, r, i, key, value)
        if (value != null && value.startsWith(ClearIcons.GLYPH)) {
            // without the phone's icon painter there is no sign to take out: the icon without its colours, a little smaller
            big.set(r)
            big.inset(r.width() * 0.16f, r.height() * 0.16f)
            fill.shader = null
            fill.color = Color.BLACK
            fill.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
            c.drawBitmap(icons[i].bitmap, null, big, fill)
            fill.colorFilter = null
            return
        }
        artwork(c, r, i, iconOutline(r))
    }

    /** App [i] as the launcher makes it: its own artwork, untouched, cut out by [shape] (on [r]), and the line on its edge. */
    fun artwork(c: Canvas, r: RectF, i: Int, shape: Path) {
        val b = icons[i].bitmap
        fill.color = Color.BLACK
        // a path filled with the picture has a smoother edge than a picture that is cut
        val s = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        s.filterMode = BitmapShader.FILTER_MODE_LINEAR
        matrix.setScale(r.width() / b.width, r.height() / b.height)
        matrix.postTranslate(r.left, r.top)
        s.setLocalMatrix(matrix)
        fill.shader = s
        c.drawPath(shape, fill)
        fill.shader = null
        LoxyEdge.along(c, shape, r, rims.getOrPut(i) { rim(b) }, 1f, unit, 1f)
    }

    private val rims = HashMap<Int, Int>()

    /** The colour an app's picture has along its edge. */
    private fun rim(b: Bitmap): Int =
        if (b.config == Bitmap.Config.HARDWARE) LoxyIconPlate.rim(b.copy(Bitmap.Config.ARGB_8888, false), null) else LoxyIconPlate.rim(b, null)

    /** A setting, the theme or the colours changed: what was drawn once is drawn anew. */
    fun forget() {
        sheets.forget()
        glass.forget()
        parts.forget()
        plates.clear()
    }

    /** [PickGlass.still]: a group with glass in it that does not change; false when this canvas cannot. */
    fun still(c: Canvas, s: RectF, id: String, alpha: Float, under: (Canvas, RectF) -> Unit, draw: (Canvas, RectF) -> Unit) =
        glass.still(c, s, "$id $mark ${cam.state()}", alpha, under, draw)

    /** What [wall] draws on [r], as something to paint with. */
    fun wallShader(r: RectF, zoom: Float = 1f): Shader? {
        val b = wallpaper ?: return null
        val s = max(r.width() / b.width, r.height() / b.height) * zoom
        matrix.setScale(s, s)
        matrix.postTranslate(r.centerX() - b.width * s / 2f, r.centerY() - b.height * s / 2f)
        val shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.filterMode = BitmapShader.FILTER_MODE_LINEAR
        shader.setLocalMatrix(matrix)
        return shader
    }

    /** Draws [draw], what the glass of this scene lies on; the glass drawn after it bends exactly this. */
    fun behind(c: Canvas, s: RectF, draw: (Canvas) -> Unit) = glass.behind(c, s, draw)

    /** [draw] as one layer with [effect] on it, in the space of [s]; false when this canvas cannot do that. */
    fun layer(c: Canvas, s: RectF, effect: android.graphics.RenderEffect, draw: (Canvas) -> Unit) = glass.layer(c, s, effect, draw)

    /**
     * A body of the system's glass ([LoxyCam.CLEAR], LIGHT or HEAVY) over what [behind] drew. [place]: the part of the
     * system it is, null = none. [tint]: a colour inside it ([PickGlass.inside]). [toScene]: how [c] was moved since
     * [behind], null = not at all. [dark]: for a thing that is dark or light by its own setting.
     */
    fun glass(
        c: Canvas, r: RectF, radius: Float, kind: Int, alpha: Float = 1f, tint: Int = 0,
        n: Float = LoxySquircle.N_CARD, toScene: Matrix? = null, dark: Boolean = theme != LoxyDesign.THEME_LIGHT,
        hue: Int = LoxyGlassHue.NEUTRAL, place: String? = null,
    ) {
        if (alpha <= 0.01f) return
        if (glass.draw(c, r, radius, cam.glass(place, kind), unit, dark, tint, alpha, n, toScene, hue)) return
        body(c, r, radius, LoxyDesign.withAlpha(if (tint != 0) tint or (0xFF shl 24) else ink, (if (tint != 0) 1f else 0.13f) * alpha), n)
    }

    /** The kind of glass the user gave [place] (a part of the glass file: "dock", "bildirim"), 0 = none. */
    fun kind(place: String): Int = cam.kind(place)

    /**
     * The body of a thing that stands at [place]: the glass chosen for it, or a plain body when it has none. [app]: the
     * colour of the app it belongs to, for cards in the colour of their app.
     */
    fun placed(
        c: Canvas, r: RectF, radius: Float, place: String, alpha: Float = 1f, tint: Int = 0,
        n: Float = LoxySquircle.N_CARD, toScene: Matrix? = null, app: Int = 0,
    ) {
        val kind = kind(place)
        if (kind != 0) {
            val hue = if (tint != 0) LoxyGlassHue.NEUTRAL else cam.hue().of(place, app, accent)
            return glass(c, r, radius, kind, alpha, tint, n, toScene, hue = hue, place = place)
        }
        if (alpha <= 0.01f) return
        val plain = if (tint != 0) tint or (0xFF shl 24) else LoxyColors.ramp(theme != LoxyDesign.THEME_LIGHT).cell
        body(c, r, radius, LoxyDesign.withAlpha(plain, alpha), n)
    }

    fun face(weight: Int): Typeface = faces.getOrPut(weight) { typeface(weight) }

    fun label(
        c: Canvas,
        s: String,
        x: Float,
        baseline: Float,
        sizeDp: Float,
        weight: Int,
        color: Int,
        align: Paint.Align = Paint.Align.CENTER,
        maxWidth: Float = Float.MAX_VALUE,
    ) {
        text.typeface = face(weight)
        text.textSize = dp(sizeDp)
        text.textAlign = align
        text.color = color
        var t = s
        if (text.measureText(t) > maxWidth) {
            val n = text.breakText(t, true, maxWidth - text.measureText("…"), null)
            t = t.substring(0, max(0, n)).trimEnd() + "…"
        }
        c.drawText(t, x, baseline, text)
    }

    fun textWidth(s: String, sizeDp: Float, weight: Int): Float {
        text.typeface = face(weight)
        text.textSize = dp(sizeDp)
        return text.measureText(s)
    }

    /** A symbol of the Stüdyo's ([ParcaSembol]) with its middle at [x], [y], [size] dp. */
    fun symbol(c: Canvas, id: Int, x: Float, y: Float, size: Float, color: Int) {
        val s = symbols.getOrPut(id) { ParcaSembol.of(id, ParcaSembol.Agirlik.ORTA) }
        val h = dp(size) / 2f
        val n = c.save()
        // on whole pixels of its own, placed by the canvas: no trembling while it moves
        c.translate(x, y)
        c.scale(h / SYMBOL, h / SYMBOL)
        s.setBounds(-SYMBOL, -SYMBOL, SYMBOL, SYMBOL)
        s.setTint(color)
        s.alpha = Color.alpha(color)
        s.draw(c)
        c.restoreToCount(n)
    }

    /**
     * One of the system's own pictures (framework-res), tinted. Drawn from a picture of it: a drawable is one object, and
     * changing its size for the stage made every kept card that shows it out of date, so all cards were drawn anew in
     * every frame.
     */
    fun system(c: Canvas, name: String, r: RectF, color: Int) {
        val b =
            glyphs.getOrPut(name) {
                val res = Resources.getSystem()
                val id = res.getIdentifier(name, "drawable", "android")
                if (id == 0) null
                else runCatching {
                    val d = res.getDrawable(id, null).mutate()
                    d.setTint(Color.WHITE)
                    Bitmap.createBitmap(GLYPH, GLYPH, Bitmap.Config.ALPHA_8).also {
                        d.setBounds(0, 0, GLYPH, GLYPH)
                        d.draw(Canvas(it))
                        it.setHasMipMap(true)
                    }
                }.getOrNull()
            } ?: return
        stamp.color = color
        c.drawBitmap(b, null, r, stamp)
    }

    private fun topLuminance(b: Bitmap): Float {
        if (b.config == Bitmap.Config.HARDWARE) return 0f
        var sum = 0f
        for (y in 0 until 4) for (x in 0 until 12) {
            sum += Color.luminance(b.getPixel(b.width * (2 * x + 1) / 24, b.height * (2 * y + 1) / 40))
        }
        return sum / 48f
    }

    companion object {
        /** The dark plate of an icon that has one. */
        const val PLATE_DARK = LoxyColors.CELL_DARK
        /** Pixels of a kept system picture: larger than any it is shown at. */
        private const val GLYPH = 96
        /** Half a kept symbol. */
        private const val SYMBOL = 48
        private const val PLATE = 48
        /** The shorter side (dp) from which a body is an object with an edge. */
        private const val LINED = 16f

        fun clamp(v: Float) = Springs.clamp(v)

        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        /** Where a spring that starts at 0 stands on its way to 1 after [t] seconds. */
        fun spring(t: Float, k: Float, z: Float): Float = Springs.at(t, k, z)
    }
}

/** A value on a spring, stepped by the frame clock. */
class PickSpring(var value: Float, var stiffness: Float, var damping: Float) {
    var target = value
    private var velocity = 0f

    val moving: Boolean
        get() = abs(target - value) > 0.001f || abs(velocity) > 0.01f

    fun snap(v: Float) {
        value = v
        target = v
        velocity = 0f
    }

    fun step(dt: Float) {
        // small fixed steps: exact enough, and the same on 60 and 120 Hz
        var left = min(dt, 0.064f)
        while (left > 0f) {
            val h = min(left, 0.002f)
            velocity += (stiffness * (target - value) - 2f * damping * sqrt(stiffness) * velocity) * h
            value += velocity * h
            left -= h
        }
        if (!moving) snap(target)
    }
}
