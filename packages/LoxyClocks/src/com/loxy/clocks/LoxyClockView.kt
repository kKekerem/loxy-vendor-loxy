/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.content.Context
import android.database.ContentObserver
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import com.android.systemui.customization.clocks.utils.ContextUtils.getSafeStatusBarHeight
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxyLedAnimation
import com.loxy.common.LoxySpringValue
import com.loxy.common.LoxySprings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Renders a Loxy clock face. Reads the clock editor values live from Settings.Secure
 * (Settings > Loxy UI > Kilit ekranı ve saat) and switches to the selected AOD style while
 * dozing, including the LED matrix. Every editor value changes what is drawn:
 *  - loxy_clock_glass: real glass numerals (GLASS style) or solid numerals;
 *  - loxy_clock_alpha: opacity of the numerals on the lock screen;
 *  - loxy_clock_weight: the font's weight axis (continuous on the variable fonts, see
 *    [weightRange]);
 *  - loxy_clock_color: the numeral colour (glass: the tint of the glass);
 *  - loxy_clock_size: 50..150 % where 150 % fills the width of the screen;
 *  - loxy_clock_position: top / centre / bottom of the screen, or top left aligned.
 * The same view runs in SystemUI's lock screen and in its remote preview (Settings), so the
 * preview shows exactly this rendering.
 */
class LoxyClockView(
    context: Context,
    private val style: LoxyClockStyle,
    private val large: Boolean,
) : android.widget.FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val chargePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    // Charging line under the large clock (AOD and lock screen): state, %, power, time to full.
    private var plugged = false
    private var batteryLevel = 0
    private val batteryReceiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                val wasPlugged = plugged
                plugged = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
                val l = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0)
                val sc = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                batteryLevel = l * 100 / sc
                chargeCacheAt = 0L
                if (wasPlugged != plugged) {
                    requestLayout()
                    if (plugged) startChargeTick() else stopCharge()
                }
                invalidate()
            }
        }

    // Item 23: the live power (1 s) and the sparks flowing from the top into the charging line.
    private val sparks = LoxyChargeSparks(density)
    private var sparksOn = true
    private var sparkTx = 0f
    private var sparkTy = 0f
    private var sparkTargetValid = false
    private var sparkLastNs = 0L
    private var sparkRunning = false
    private var chargeCache: String? = null
    private var chargeCacheAt = 0L
    private val chargeTick =
        object : Runnable {
            override fun run() {
                if (!large || !plugged || !isAttachedToWindow) return
                chargeCacheAt = 0L
                invalidate()
                postDelayed(this, 1000L)
            }
        }
    private val sparkFrame =
        object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                if (!sparkRunning) return
                if (!large || !plugged || !sparksOn || !isAttachedToWindow || !isShown ||
                    !sparkTargetValid) {
                    sparkRunning = false
                    sparks.clear()
                    invalidate()
                    return
                }
                val dt = if (sparkLastNs == 0L) 1f / 60f else (now - sparkLastNs) / 1e9f
                sparkLastNs = now
                sparks.count = if (doze > 0.5f) 12 else 22
                sparks.step(dt, width.toFloat(), sparkTx, sparkTy)
                invalidate()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }

    private fun startChargeTick() {
        removeCallbacks(chargeTick)
        if (large && plugged && isAttachedToWindow) postDelayed(chargeTick, 1000L)
    }

    private fun startSparks() {
        if (sparkRunning || !sparksOn || !large || !plugged || !isAttachedToWindow) return
        sparkRunning = true
        sparkLastNs = 0L
        Choreographer.getInstance().postFrameCallback(sparkFrame)
    }

    private fun stopCharge() {
        removeCallbacks(chargeTick)
        Choreographer.getInstance().removeFrameCallback(sparkFrame)
        sparkRunning = false
        sparks.clear()
    }

    private var time = "12:00"
    private var baseSize = if (large) 160f * density else 48f * density
    private var themeColor = Color.WHITE
    private var darkTheme = true
    private var doze = 0f
    /** Item 317.13: the phone is on its way to the AOD or on it: the clock already stands and looks as it will there. */
    private var asleep = false

    // Editor values
    private var glass = true
    private var alphaPct = 92
    private var weight = 500
    private var userColor = 0
    private var sizePct = 100
    /** Manual numeral height (iOS tall time), on top of the adaptive stretch. */
    private var heightPct = 100
    /** Glass numerals: the font's 'wdth' axis (25 narrow .. 151 wide). How the glass looks is in the glass file (421). */
    private var widthAxis = 100
    private var position = POS_TOP
    private var aodStyle = AOD_LOCK
    private var ledFps = 4
    private var ledFlicker = true
    // Drawing, frame holds and playback: LoxyLedAnimation (shared with the Settings editor).
    private var ledAnim = LoxyLedAnimation(10)

    /** Text size of the large clock for the current width (see [largeTextSize]). */
    private var largeSize = 0f

    private val pulse = LoxySpringValue(1f, LoxySprings.PRESS) { _, _, _ -> applyScale() }

    /**
     * Size of the lock / AOD / wake transitions (iOS-like): the clock shrinks a little into the
     * AOD, grows past its size when the phone wakes or the lock screen appears, then settles.
     */
    private val zoom = LoxySpringValue(1f, ZOOM_SPRING) { _, _, _ -> applyScale() }

    /** Item 317.13: from the size of the lock screen's element to the AOD's (and back) without a jump. */
    private val fit = LoxySpringValue(1f, PLACE_SPRING) { _, _, _ -> applyScale() }
    /** The element, or what it says, was exchanged: the next frame starts from what the last one showed. */
    private var exchanged = false
    private var shownFigure = 0f
    private var shownCentre = 0f

    private fun applyScale() {
        val v = pulse.value() * zoom.value() * fit.value()
        scaleX = v
        scaleY = v
    }

    /**
     * Adaptive time (iOS 26): with a subject in the wallpaper the numerals stretch down into the
     * free space above it and end a little behind it (the depth effect draws it over them).
     */
    private var stretchTarget = 1f
    private val stretch = LoxySpringValue(1f, STRETCH_SPRING) { _, _, settled ->
        invalidate()
        if (settled) requestLayout()
    }
    private val digitBounds = Rect()

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) leave(false)
        updateFollowing()
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = reload()
    }

    /**
     * The clock element of the lock screen / AOD editor's document (LOXY_KILIT_AOD_DUZENLEYICI.md
     * §9.3), null until loaded or when there is none: its cells give the clock's place and
     * size, its props the look. Overrides the old clock keys.
     */
    private var docClock: com.loxy.common.LoxyCanvasLayout.Element? = null
    /** The AOD canvas' clock element: where the clock sits while dozing (§5, §8). */
    private var docClockAod: com.loxy.common.LoxyCanvasLayout.Element? = null
    private val docObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = loadDoc()
    }

    private fun loadDoc() {
        val cr = context.contentResolver
        docLoader.execute {
            val l = com.loxy.common.LoxyCanvasStore.read(cr)
            val e = l.canvas(com.loxy.common.LoxyCanvasLayout.LOCK).firstOrNull {
                it.type == com.loxy.common.LoxyCanvasLayout.CLOCK
            }
            val a = l.canvas(com.loxy.common.LoxyCanvasLayout.AOD).firstOrNull {
                it.type == com.loxy.common.LoxyCanvasLayout.CLOCK
            }
            post {
                docClock = e
                docClockAod = a
                reload()
                updateFollowing()
            }
        }
    }

    // ------------------------------------------------------------------ redesigned face
    private val clockFace = com.loxy.common.LoxyClockFace()
    private val faceEnv = com.loxy.common.LoxyClockFace.Env()
    private val faceBox = android.graphics.RectF()
    private val screenLoc = IntArray(2)

    // Bulgu 331: the wallpaper's subject lies over the numerals (or is cut out of matt ones), exactly where the
    // wallpaper shows it. Only then does the clock follow the wallpaper; the glass itself needs no redraw, the
    // system bends what is really behind it.
    private var subjectCut = false
    private var subjectUsed = false
    private var following = false
    private var followVto: ViewTreeObserver? = null
    private val drawnAt = IntArray(2)
    private val isAt = IntArray(2)
    private val wallMoved = Runnable { invalidate() }
    private val clockMoved = ViewTreeObserver.OnPreDrawListener {
        getLocationOnScreen(isAt)
        if (isAt[0] != drawnAt[0] || isAt[1] != drawnAt[1]) invalidate()
        true
    }

    private fun updateFollowing() {
        val want = isAttachedToWindow && windowVisibility == VISIBLE && subjectUsed
        if (want == following) return
        following = want
        if (want) {
            com.loxy.common.LoxyWallMotion.addListener(wallMoved)
            followVto = viewTreeObserver.also { it.addOnPreDrawListener(clockMoved) }
        } else {
            com.loxy.common.LoxyWallMotion.removeListener(wallMoved)
            followVto?.takeIf { it.isAlive }?.removeOnPreDrawListener(clockMoved)
            followVto = null
        }
    }

    /** The editor's clock element for the current state (AOD canvas while dozing). */
    private fun faceElement() = if (asleep) (docClockAod ?: docClock) else docClock

    /** Item 120: top of the lock canvas: below the status bar and the notch (+ gap). */
    private fun loxyCanvasTop(): Float =
        max(context.getSafeStatusBarHeight(), com.loxy.common.LoxyCanvasRenderer.canvasTop(this))
            .toFloat()

    /** {cell width, cell height} of the editor grid on this screen (§2). */
    private fun cellSize(): FloatArray {
        val dm = resources.displayMetrics
        val top = loxyCanvasTop()
        val bottom =
            rootWindowInsets?.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0
        return floatArrayOf(
            dm.widthPixels / com.loxy.common.LoxyCanvasLayout.COLS.toFloat(),
            (dm.heightPixels - top - bottom) / com.loxy.common.LoxyCanvasLayout.ROWS,
        )
    }

    private fun drawFace(canvas: Canvas, e: com.loxy.common.LoxyCanvasLayout.Element) {
        val cs = cellSize()
        val bw = cs[0] * e.w
        val bh = cs[1] * e.h
        faceBox.set((width - bw) / 2f, (height - bh) / 2f, (width + bw) / 2f, (height + bh) / 2f)
        getLocationOnScreen(screenLoc)
        faceEnv.density = density
        faceEnv.doze = doze
        faceEnv.sleeping = asleep
        faceEnv.aodPending = redrawSoon
        faceEnv.aodLook = com.loxy.common.LoxyAodLook.of(aodStyle, false)
        faceEnv.aodForm = if (aodStyle == AOD_FULL) thinning.value() else -1f
        faceEnv.screenW = resources.displayMetrics.widthPixels
        faceEnv.system24 = android.text.format.DateFormat.is24HourFormat(context)
        faceEnv.ink = baseColor()
        val style = com.loxy.common.LoxyClockFace.Style.fromProps(e.props)
        // Item 259: the glass face's numerals are the system glass ("kilit_saat"); off there: plain numerals.
        // 317.13: on the way to the AOD the glass gives way to matt numerals of the same outline.
        val aodLight = com.loxy.common.LoxyClockFace.aodLight(doze)
        val glassFace = style.glass && aodLight < 1f
        faceEnv.glassMode =
            when {
                !style.glass -> com.loxy.common.LoxyClockFace.GLASS_OFF
                // first frame: the outline is laid out now, the glass takes it right after
                !glassPlaced || glassView.isLoxyGlass -> com.loxy.common.LoxyClockFace.GLASS_SYSTEM
                else -> com.loxy.common.LoxyClockFace.GLASS_OFF
            }
        val frame = drawingTime * 1_000_000L
        val now = System.currentTimeMillis()
        faceEnv.frameNanos = frame
        faceEnv.rolls = rolling.rolls
        // item 308: a new time starts its roll before this frame is drawn
        clockFace.layout(faceBox, now, style, faceEnv, e.align)
        followExchange()
        rollFace(frame)
        shineIfEqual(List(clockFace.lineCount()) { clockFace.lineText(it) }, now)
        val depth = e.props.optBoolean("depth", true)
        // matt numerals stand behind the wallpaper's subject as well, as long as the wallpaper is there
        val cut = if (depth && (aodLight > 0f || faceEnv.glassMode == com.loxy.common.LoxyClockFace.GLASS_OFF) &&
            numerals.subject() != null) wallpaperLeft() else 0f
        subjectCut = cut > 0.004f
        if (cut > 0.004f || alphaPct < 100) {
            val n = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 255 * alphaPct / 100)
            clockFace.paint(canvas, style, faceEnv)
            if (cut > 0.004f) numerals.cutSubject(canvas, cut)
            canvas.restoreToCount(n)
        } else {
            clockFace.paint(canvas, style, faceEnv)
        }
        rollGlass = glassFace && glassPlaced && glassView.isLoxyGlass &&
            rolling.drawGlass(clockFace.numerals(), frame)
        val glassAlpha = alphaPct / 100f * (1f - aodLight)
        if (glassFace &&
            (if (rollGlass) keepGlass(1f, 0f, glassAlpha, style.kind)
            else showGlass(clockFace.numeralPath(), clockFace.numeralKey(), 1f, 0f, glassAlpha, style.kind))) {
            // depth: the subject in front of the glass, unless the clock is set to stay in front
            subjectOn = depth
            subjectAlpha = glassAlpha
            subjectStretch = 1f
            subjectTop = 0f
        } else if (glassFace && faceEnv.glassMode == com.loxy.common.LoxyClockFace.GLASS_SYSTEM) {
            // the system glass turned out off on this first frame: draw the plain face next frame
            postInvalidateOnAnimation()
        }
        // Seconds tick on the lock screen only; otherwise the host's minute tick redraws.
        if (style.seconds && !asleep) {
            postInvalidateDelayed(1000L - System.currentTimeMillis() % 1000L)
        }
    }

    private val redrawSoon = Runnable { postInvalidateDelayed(60L) }

    // Item 403.9: at 11:11, 22:22 (four equal numerals) one light passes over the clock, once in that minute.
    private val shine = com.loxy.common.LoxyShine()
    private val shineWay = LoxySpringValue(0f, com.loxy.common.LoxyShine.SPRING) { _, _, _ -> invalidate() }
    private val shineBox = android.graphics.RectF()
    private var shineOn = true
    private var shoneAt = 0L
    private val shineNow = Runnable {
        shineWay.snapTo(0f)
        if (canRoll()) shineWay.animateTo(1f)
    }

    /** [lines] are what the clock shows; its light waits until the numerals have rolled in. */
    private fun shineIfEqual(lines: List<String>, now: Long) {
        val said = lines.joinToString("").filter { it.isDigit() }
        if (!shineOn || said.length != 4 || said.any { it != said[0] } || !canRoll()) return
        val minute = now / 60_000L
        if (minute == shoneAt) return
        shoneAt = minute
        removeCallbacks(shineNow)
        postDelayed(shineNow, 900L)
    }

    /** Over the glass and over matt numerals alike: along their outline. */
    private fun drawShine(canvas: Canvas) {
        val p = shineWay.value()
        if (p <= 0f || p >= 0.995f || doze > 0f) return
        val shape = clockFace.numeralPath()
        if (shape.isEmpty) return
        shape.computeBounds(shineBox, true)
        shine.draw(canvas, shape, shineBox, p, density)
    }

    /** How much of the wallpaper is still behind the clock: a black AOD takes it away. */
    private fun wallpaperLeft(): Float =
        when (aodStyle) {
            AOD_DIM_WALLPAPER -> 1f
            AOD_FULL -> 1f - thinning.value()
            else -> 1f - doze
        }

    /**
     * Item 317.13: the lock screen's clock and the AOD's may differ in size and place, and the seconds go: the new
     * numerals start where and as large as the old ones were and spring from there.
     */
    private fun followExchange() {
        val figure = clockFace.numerals().figure()
        if (exchanged && shownFigure > 0f && figure > 0f && isShown) {
            val by = shownFigure / (figure * scaleY)
            if (abs(by - 1f) > 0.005f) {
                fit.snapTo(fit.value() * by)
                fit.animateTo(1f)
                getLocationOnScreen(screenLoc)
            }
            val dy = shownCentre - (screenLoc[1] + height * scaleY / 2f)
            if (abs(dy) > 1f) {
                posY.snapTo(translationY + dy)
                posY.animateTo(glideY)
            }
            place()
            getLocationOnScreen(screenLoc)
        }
        exchanged = false
        shownFigure = figure * scaleY
        shownCentre = screenLoc[1] + height * scaleY / 2f
    }

    private val rollX = FloatArray(2)
    private val rollY = FloatArray(2)

    /** Item 308: hands the document clock's laid out lines to the roll. */
    private fun rollFace(frame: Long) {
        val n = min(clockFace.lineCount(), 2)
        for (i in 0 until n) {
            rollX[i] = clockFace.lineX(i)
            rollY[i] = clockFace.lineBaseline(i)
        }
        val shapes = clockFace.numerals()
        rolling.lay(shapes, shapes.key() + "@" + shapes.size(), List(n) { clockFace.lineText(it) }, rollX, rollY,
            canRoll(), frame)
    }

    /** The document's clock look over the key values (§7 clock settings). */
    private fun applyDoc(e: com.loxy.common.LoxyCanvasLayout.Element) {
        val p = e.props
        glass = p.optBoolean("glass", glass)
        weight = p.optInt("weight", weight)
        heightPct = p.optInt("height", heightPct).coerceIn(100, 200)
        widthAxis = p.optInt("width", widthAxis).coerceIn(25, 151)
        userColor = p.optInt("color", userColor)
        alphaPct = (e.alpha * 100).toInt().coerceIn(10, 100)
        // Width in cells sets the size: 6 cells = the whole width (150 %).
        sizePct = (e.w * 150 / com.loxy.common.LoxyCanvasLayout.COLS).coerceIn(50, 150)
    }

    // The depth layer over the glass numerals (LoxyGlassNumerals): the wallpaper's subject in front.
    private val numerals = LoxyGlassNumerals(this)

    /**
     * Item 259 (16 Dec): the numerals' glass is the SYSTEM glass of the "kilit_saat" place (Loxy UI > Malzemeler >
     * Sıvı cam): a view over the clock whose outline is the numerals' path. The framework bends what is really behind
     * it every frame (SurfaceFlinger, a free-shape mask), with the razor-thin edge strip lit from the top left. "Kapalı"
     * there gives plain numerals; nothing imitates glass.
     */
    private val numeralPath = android.graphics.Path()
    private val onePath = android.graphics.Path()
    private var numeralKey: String? = null
    private var glassPlaced = false
    private var glassWanted = false
    private val glassView =
        View(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            outlineProvider =
                object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) {
                        if (numeralPath.isEmpty) o.setEmpty() else o.setPath(numeralPath)
                    }
                }
        }
    /** Item 308: the numerals roll upwards when the time changes. */
    private val rolling = LoxyRollingClock(glassView)
    private var rollGlass = false
    private val textGlyphs = com.loxy.common.LoxyRollingText.TextGlyphs()

    private fun textKey() = "${textPaint.textSize}|$style|${textPaint.fontVariationSettings}"

    /** A new time rolls in only where it is seen: awake, on screen, and with animations on. */
    private fun canRoll() =
        doze == 0f && isShown && windowVisibility == VISIBLE && android.animation.ValueAnimator.areAnimatorsEnabled()

    // Item 404.6: while the phone unlocks, a copy of this clock moves to the clock of the next screen; until it is there
    // (or back) this one draws nothing.
    private var away = false
    /** Type size and vertical stretch of the classic numerals when they were drawn last (0: none were). */
    private var shownType = 0f
    private var shownStretch = 1f
    private var shownStretchTop = 0f
    private val place =
        object : com.loxy.common.LoxyClockPlaces.Source {
            override fun look(out: com.loxy.common.LoxyClockPlaces.Look) = lookNow(out)

            override fun setAway(away: Boolean) = leave(away)
        }

    private fun leave(on: Boolean) {
        if (away == on) return
        away = on
        if (on) glassView.visibility = View.INVISIBLE
        invalidate()
    }

    /** What the user sees of this clock now, in screen pixels; false when nothing. */
    private fun lookNow(out: com.loxy.common.LoxyClockPlaces.Look): Boolean {
        if (!isAttachedToWindow || !isShown || windowVisibility != VISIBLE || width <= 0 || away) return false
        // a panel or the PIN pad over the lock screen has taken the clock away already
        var strength = alpha
        var up = parent
        while (up is View) {
            strength *= up.alpha
            up = up.parent
        }
        if (strength < 0.5f) return false
        val el = if (large) faceElement() else null
        val figure: Float
        val glyphs: com.loxy.common.LoxyRollingText.Glyphs
        val local = Matrix()
        if (el != null) {
            val style = com.loxy.common.LoxyClockFace.Style.fromProps(el.props)
            glyphs = clockFace.numerals()
            figure = clockFace.numerals().figure()
            val ink = com.loxy.common.LoxyClockFace.inkNow(style, faceEnv)
            out.ink = (ink and 0xFFFFFF) or (((ink ushr 24) * alphaPct / 100) shl 24)
            out.kind = style.kind
            out.plain = com.loxy.common.LoxyClockFace.numeralsShown(faceEnv)
        } else {
            if (shownType <= 0f || isLedActive() || style == LoxyClockStyle.DOTS) return false
            applyFont(textPaint, doze > 0.5f)
            textPaint.textSize = shownType
            glyphs = textGlyphs.of(textPaint)
            figure = textGlyphs.figure() * shownStretch
            val c = if (doze > 0.5f) aodColor() else baseColor()
            out.ink = (c and 0xFFFFFF) or ((255 * alphaPct / 100) shl 24)
            out.kind = com.loxy.common.LoxyGlassShape.HEAVY
            if (shownStretch > 1.001f) local.setScale(1f, shownStretch, 0f, shownStretchTop)
        }
        val k = scaleX
        getLocationOnScreen(screenLoc)
        // the clock region is centred on the screen, but its Compose holder's left is not where it is drawn (item 111)
        val left = if (el != null) rootView.width / 2f + translationX - width * k / 2f else screenLoc[0].toFloat()
        local.postScale(k, k)
        local.postTranslate(left, screenLoc[1].toFloat())
        val point = FloatArray(2)
        rolling.each(glyphs) { c, shape, line ->
            if (c.isDigit() || c == ':') {
                shape.transform(local)
                point[0] = 0f
                point[1] = line
                local.mapPoints(point)
                out.add(c, shape, point[1])
            }
        }
        out.figure = figure * k
        out.glass = glassWanted && glassView.isLoxyGlass
        out.alpha = glassView.alpha
        out.ground = if (Color.luminance(themeColor) > 0.5f) 1 else 2
        out.tint = if (userColor == 0) 0 else (userColor and 0xFFFFFF) or 0x80000000.toInt()
        return out.text.isNotEmpty()
    }

    // The subject drawn over the glass after the children (set while drawing this frame).
    private var subjectOn = false
    private var subjectAlpha = 1f
    private var subjectStretch = 1f
    private var subjectTop = 0f
    private val textGlassPath = android.graphics.Path()
    private val backdropChanged = Runnable {
        updateStretch()
        invalidate()
    }

    // Vertical placement of the large clock: the lock screen centres the clock in its region,
    // the user's position moves it to the top, the centre or the bottom of the screen.
    private val placeRunnable = Runnable { place() }
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { schedulePlacement() }

    private var ledStart = 0L
    private var ledTick = 0L
    private val ledCallback = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!isLedActive()) return
            if (ledStart == 0L) ledStart = now
            ledTick = (now - ledStart) / (1_000_000_000L / max(1, ledFps))
            invalidate()
            // A single still frame without flicker needs no frame clock.
            if (ledAnim.isAnimated || ledFlicker) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        addView(glassView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        reload()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val cr = context.contentResolver
        for (k in WATCHED) {
            cr.registerContentObserver(Settings.Secure.getUriFor(k), false, observer)
        }
        cr.registerContentObserver(com.loxy.common.LoxyCanvasStore.URI, false, docObserver)
        loadDoc()
        LoxyGlassBackdrop.get(context).addListener(backdropChanged)
        com.loxy.common.LoxyClockPlaces.add(place)
        if (large) {
            context.registerReceiver(
                batteryReceiver,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
            viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            startChargeTick()
        }
        reload()
        updateFollowing()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        context.contentResolver.unregisterContentObserver(docObserver)
        Choreographer.getInstance().removeFrameCallback(ledCallback)
        removeCallbacks(placeRunnable)
        removeCallbacks(shineNow)
        shineWay.stop()
        stopCharge()
        if (large) {
            viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            try {
                context.unregisterReceiver(batteryReceiver)
            } catch (e: IllegalArgumentException) {
                // not registered
            }
        }
        LoxyGlassBackdrop.get(context).removeListener(backdropChanged)
        com.loxy.common.LoxyClockPlaces.remove(place)
        away = false
        numerals.release()
        super.onDetachedFromWindow()
        updateFollowing()
    }

    fun setTime(t: String) {
        if (t == time) return
        time = t
        requestLayout()
        invalidate()
    }

    fun setThemeColor(color: Int, dark: Boolean) {
        themeColor = color
        darkTheme = dark
        invalidate()
    }

    fun setBaseTextSize(px: Float) {
        baseSize = px
        requestLayout()
        invalidate()
    }

    /** Until when (uptime) the full-screen AOD keeps its wallpaper look (item 267b). */
    private var fullAodUntil = 0L
    /** Item 317.13: its numerals grow thin as the wallpaper goes. */
    private val thinning = LoxySpringValue(0f, THIN_SPRING) { _, _, _ -> invalidate() }
    private val fullAodEnd = Runnable {
        if (asleep) thinning.animateTo(1f)
        requestLayout()
        invalidate()
    }

    /**
     * The AOD look in force now: "tam_ekran" is the wallpaper look for its first seconds and the black one after,
     * "orta" is the black look in the middle; the rest are what they say.
     */
    private fun aodLook(): String = when (aodStyle) {
        AOD_FULL ->
            if (android.os.SystemClock.uptimeMillis() < fullAodUntil) AOD_DIM_WALLPAPER else AOD_BLACK
        AOD_CENTER -> AOD_BLACK
        else -> aodStyle
    }

    fun setDozeFraction(f: Float) {
        val wasLed = isLedActive()
        val wasAwake = doze == 0f
        val wasAod = doze > 0.5f
        if (!wasAod && f > 0.5f && aodStyle == AOD_FULL) {
            fullAodUntil = android.os.SystemClock.uptimeMillis() + FULL_AOD_MS
            removeCallbacks(fullAodEnd)
            postDelayed(fullAodEnd, FULL_AOD_MS + 16)
        }
        // the direction says where the phone is going; the clock sets off at once, not halfway
        val sleeps = if (f >= 1f) true else if (f <= 0f) false else if (f == doze) asleep else f > doze
        val turned = sleeps != asleep
        asleep = sleeps
        if (turned) {
            leave(false)
            exchanged = true
            requestLayout()
            if (!sleeps) {
                removeCallbacks(fullAodEnd)
                thinning.animateTo(0f)
            }
        }
        doze = f
        // The AOD face may use another weight (thin clock): measure again.
        if (wasAod != (f > 0.5f)) requestLayout()
        if (isLedActive() && !wasLed) {
            ledStart = 0L
            Choreographer.getInstance().postFrameCallback(ledCallback)
        }
        if (wasLed != isLedActive()) requestLayout()
        // Awake again: the position may be stale (layout changes while dozing are ignored so
        // that the burn-in shift of the AOD is never cancelled).
        if (!wasAwake && f == 0f) schedulePlacement()
        // Into the AOD the clock shrinks a little; waking up it grows back past its size.
        if (large && turned) {
            zoom.animateTo(if (sleeps) AOD_SCALE else 1f)
            // Lock screen <-> AOD: the editor gives each its own place (and "orta" its middle).
            if (docClockAod != null || aodStyle == AOD_CENTER) schedulePlacement()
        }
        updateFollowing()
        invalidate()
    }

    /** The lock screen appears (home -> lock, wake up): the clock grows in on its spring. */
    fun enter() {
        zoom.snapTo(ENTER_SCALE)
        zoom.animateTo(if (asleep) AOD_SCALE else 1f)
    }

    fun chargePulse() {
        pulse.kick(-1.2f)
        pulse.animateTo(1f)
    }

    /** LED matrix AOD: also with no drawing yet (then every LED is off, as drawn). */
    private fun isLedActive() = large && aodStyle == AOD_LED && doze > 0.9f && docClock == null

    private fun reload() {
        val cr = context.contentResolver
        glass = LoxyKeys.getBool(cr, LoxyKeys.CLOCK_GLASS, true)
        // the charging animation setting (Loxy UI > Animasyonlar > Şarj): "off" means no sparks
        // only the animations that flow from the top (energy, notch) bring sparks; the others are their own scene
        sparksOn = LoxyKeys.getString(cr, LoxyKeys.CHARGE_ANIM, "energy").let { it == "energy" || it == "notch" }
        if (!sparksOn) sparks.clear()
        alphaPct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_ALPHA, 92).coerceIn(10, 100)
        weight = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WEIGHT, defaultWeight())
        userColor = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_COLOR, 0)
        sizePct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_SIZE, 100).coerceIn(50, 150)
        heightPct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_HEIGHT, 100).coerceIn(100, 200)
        widthAxis = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WIDTH, 100).coerceIn(25, 151)
        position = LoxyKeys.getString(cr, LoxyKeys.CLOCK_POSITION, POS_TOP)
        aodStyle = LoxyKeys.getString(cr, LoxyKeys.AOD_STYLE, AOD_LOCK)
        ledFps = LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_FPS, 4).coerceIn(1, 12)
        ledFlicker = LoxyKeys.getBool(cr, LoxyKeys.LED_MATRIX_FLICKER, true)
        ledAnim = LoxyLedAnimation.read(cr)
        shineOn = LoxyKeys.getInt(cr, LoxyKeys.MOMENTS, 1) != 0
        docClock?.let { applyDoc(it) }
        if (isLedActive()) {
            ledStart = 0L
            Choreographer.getInstance().removeFrameCallback(ledCallback)
            Choreographer.getInstance().postFrameCallback(ledCallback)
        }
        requestLayout()
        schedulePlacement()
        invalidate()
    }

    private fun defaultWeight() = when (style) {
        LoxyClockStyle.HAIRLINE -> 100
        LoxyClockStyle.SERIF -> 400
        LoxyClockStyle.SANS -> 700
        LoxyClockStyle.CURSIVE -> 500
        // Glass: full-bodied numerals, the glass needs area to show (11 Nov).
        LoxyClockStyle.GLASS -> 650
        else -> 500
    }

    // ------------------------------------------------------------------ font
    /** The weight this face can really draw (the font's own range). */
    private fun drawnWeight(aod: Boolean): Int {
        val r = weightRange(style)
        // "Saf siyah + ince saat": the thinnest weight the font has.
        val w = if (aod && aodLook() == AOD_BLACK) r.first else weight
        return w.coerceIn(r.first, r.last)
    }

    private fun applyFont(p: Paint, aod: Boolean) {
        val w = drawnWeight(aod)
        when (style) {
            LoxyClockStyle.SERIF -> {
                // Noto Serif ships a regular and a bold file, no weight axis.
                p.typeface = Typeface.create(Typeface.SERIF, if (w >= 550) 700 else 400, false)
                p.fontVariationSettings = null
            }
            LoxyClockStyle.CYBER, LoxyClockStyle.DOTS -> {
                p.typeface = Typeface.MONOSPACE
                p.fontVariationSettings = null
            }
            LoxyClockStyle.CURSIVE -> {
                p.typeface = Typeface.create("cursive", Typeface.NORMAL)
                p.fontVariationSettings = "'wght' $w"
            }
            LoxyClockStyle.GLASS -> {
                // item 310: round numerals; a narrower width makes them taller in the same place
                p.typeface = Typeface.create(com.loxy.common.LoxyDesign.CLOCK_FONT_FAMILY, Typeface.NORMAL)
                p.fontVariationSettings = "'wght' $w, 'wdth' $widthAxis, 'ROND' 100, 'opsz' 144"
            }
            else -> {
                // Roboto is a variable font: every weight from 100 to 900.
                p.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                p.fontVariationSettings = "'wght' $w"
            }
        }
    }

    // ------------------------------------------------------------------ size
    private fun lines(): List<String> =
        if (style == LoxyClockStyle.HAIRLINE && large) time.split(":") else listOf(time)

    private val pad get() = 8 * density

    /** Side margin of the left aligned clock. */
    private val sideMargin get() = 24 * density

    /**
     * Large clock: 150 % fills the usable width with the widest time ("00:00", every digit of
     * Roboto, Noto Serif and Droid Sans Mono is as wide as "0"), 100 % two thirds of it.
     * Small clock: the size SystemUI asks for, scaled by the same percentage.
     */
    /** The chosen numeral height on the large one-line clock (1 = the font's own). */
    private fun manualStretch(): Float = if (large) heightPct / 100f else 1f

    private fun textSize(): Float = if (large && largeSize > 0f) largeSize else baseSize * sizePct / 100f

    private fun largeTextSize(availWidth: Int): Float {
        val room = availWidth - 2 * (if (position == POS_LEFT) sideMargin else pad)
        if (room <= 0f) return baseSize * sizePct / 100f
        val fit =
            if (style == LoxyClockStyle.DOTS) {
                room * 7f / dotUnits(REFERENCE_TIME)
            } else {
                applyFont(textPaint, doze > 0.5f)
                textPaint.textSize = 100f // parca: ölçü almak için
                val ref = lines().map { it.replace(DIGIT, "0") }
                val widest = ref.maxOf { textPaint.measureText(it) }
                if (widest > 0f) 100f * room / widest else baseSize
            }
        return fit * sizePct / 150f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        measureClock(widthMeasureSpec, heightMeasureSpec)
        // the numerals' glass (item 259) covers the clock exactly
        glassView.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }

    private fun measureClock(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The redesigned clock (LOXY_SAAT_TASARIMI.md): the view is the editor cell's box.
        val faceEl = faceElement()
        if (large && faceEl != null) {
            val w =
                if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                    resources.displayMetrics.widthPixels
                } else {
                    MeasureSpec.getSize(widthMeasureSpec)
                }
            setMeasuredDimension(w, (cellSize()[1] * faceEl.h).toInt().coerceAtLeast(1))
            return
        }
        val availW =
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                resources.displayMetrics.widthPixels
            } else {
                MeasureSpec.getSize(widthMeasureSpec)
            }
        if (large) largeSize = largeTextSize(availW)
        applyFont(textPaint, doze > 0.5f)
        textPaint.textSize = textSize()
        val ls = lines()
        var w = 0f
        for (l in ls) w = max(w, textPaint.measureText(l))
        val fm = textPaint.fontMetrics
        var h = (fm.descent - fm.ascent) * ls.size + dateBlock() + chargeBlock()
        val st = max(stretchTarget, stretch.value()) * manualStretch()
        if (large && st > 1.001f && ls.size == 1) {
            textPaint.getTextBounds(ls[0], 0, ls[0].length, digitBounds)
            h += (st - 1f) * digitBounds.height()
        }
        if (style == LoxyClockStyle.DOTS) {
            w = dotWidth(time, textSize())
            h = textSize() + dateBlock() + chargeBlock()
        }
        if (isLedActive()) {
            val side = min(resources.displayMetrics.widthPixels * 0.62f, 320 * density)
            w = max(w, side)
            h = max(h, side)
        }
        // The large clock spans the width it is given, so it can be centred or left aligned
        // by itself; the small clock wraps its text.
        val width = if (large) availW else resolveSize((w + pad * 2).toInt(), widthMeasureSpec)
        setMeasuredDimension(width, resolveSize((h + pad * 2).toInt(), heightMeasureSpec))
    }

    // ------------------------------------------------------------------ placement
    private fun schedulePlacement() {
        if (!large || !isAttachedToWindow) return
        // While dozing the lock screen shifts the clock against burn-in; only the editor's AOD
        // place moves it then (the burn-in shift still applies on top, it is the parent's).
        if (doze > 0f && docClockAod == null) return
        removeCallbacks(placeRunnable)
        // Settle first: scene transitions move the clock frame by frame.
        postDelayed(placeRunnable, PLACE_DELAY_MS)
    }

    /**
     * Moves the large clock to the user's position. Positions are layout positions in the root
     * of the window (the lock screen, or the unscaled root of the remote preview), so transforms
     * of a running transition or of the preview's scaling do not count.
     */
    private fun place() {
        val centred = asleep && aodStyle == AOD_CENTER
        if (!large || height <= 0 || (doze > 0f && docClockAod == null && !centred)) return
        var natural = 0f
        var v: View = this
        while (true) {
            natural += v.top
            val p = v.parent
            if (p !is View) break
            v = p
        }
        val screenH = v.height.toFloat()
        if (screenH <= 0f) return
        val h = height.toFloat()
        if (centred) {
            // item 267b "orta": only the clock, in the middle of the screen
            glide(0f, (screenH - h) / 2f - natural)
            updateStretch()
            return
        }
        val doc = if (asleep) docClockAod else docClock
        if (doc != null) {
            // The editor's cells: the canvas is the screen between the status bar and the
            // navigation bar, 6 x 12 cells (§2).
            val top = loxyCanvasTop()
            val bottomInset =
                rootWindowInsets?.getInsetsIgnoringVisibility(
                    android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0
            val cellH = (screenH - top - bottomInset) / com.loxy.common.LoxyCanvasLayout.ROWS
            val cellW = v.width.toFloat() / com.loxy.common.LoxyCanvasLayout.COLS
            // Item 120: never above the canvas top (the notch strip).
            val want = (top + (doc.row + doc.nudgeY) * cellH + (doc.h * cellH - height) / 2f)
                .coerceAtLeast(top)
            val ty = want - natural
            // Horizontal: the clock region is centred on the screen. Its Compose interop
            // holder's View.left is not where Compose draws it (13 Nov: left 90, drawn at 40),
            // so summing lefts put the clock 50 px left; the editor's place is an offset from
            // the screen centre instead (item 111).
            val centre = (doc.col + doc.w / 2f + doc.nudgeX) * cellW
            val tx = centre - v.width / 2f
            glide(tx, ty)
            updateStretch()
            return
        }
        val target =
            when (position) {
                POS_CENTER -> (screenH - h) / 2f
                // Above the lock icon and the lock screen shortcuts.
                POS_BOTTOM -> screenH * 0.78f - h
                else -> loxyCanvasTop() + 4 * density
            }
        glide(null, target - natural)
        updateStretch()
    }

    /**
     * Item 260 (ColorOS "One Take"): the clock glides between its lock screen and AOD places on a spring instead of
     * jumping; the first placement (and a clock not on screen) goes straight there.
     */
    private var placedOnce = false
    private var glideX = 0f
    private var glideY = 0f
    private val posX = LoxySpringValue(0f, PLACE_SPRING) { v, _, _ -> translationX = v }
    private val posY = LoxySpringValue(0f, PLACE_SPRING) { v, _, _ -> translationY = v }

    private fun glide(tx: Float?, ty: Float) {
        if (!placedOnce || !isShown) {
            placedOnce = true
            if (tx != null) {
                glideX = tx
                posX.snapTo(tx)
            }
            glideY = ty
            posY.snapTo(ty)
            return
        }
        if (tx != null && abs(tx - glideX) > 0.5f) {
            glideX = tx
            posX.animateTo(tx)
        }
        if (abs(ty - glideY) > 0.5f) {
            glideY = ty
            posY.animateTo(ty)
        }
    }

    private fun updateStretch() {
        stretchTarget = computeStretch()
        if (abs(stretchTarget - stretch.value()) > 0.005f) stretch.animateTo(stretchTarget)
    }

    /** How far the numerals stretch: to a little below the top of the wallpaper's subject. */
    private fun computeStretch(): Float {
        if (!large || doze > 0f || lines().size != 1 || style == LoxyClockStyle.DOTS ||
            style == LoxyClockStyle.CYBER) {
            return 1f
        }
        val st = LoxyGlassBackdrop.get(context).state ?: return 1f
        val depth = st.depth ?: return 1f
        if (depth.isRecycled || width <= 0) return 1f
        return try {
            applyFont(textPaint, false)
            textPaint.textSize = textSize()
            val text = lines()[0]
            textPaint.getTextBounds(text, 0, text.length, digitBounds)
            val digitH = digitBounds.height().toFloat()
            if (digitH <= 0f) return 1f
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            val tw = textPaint.measureText(text)
            val left = loc[0] + textX(tw)
            val top = loc[1] + baseline(textPaint.fontMetrics) + digitBounds.top
            val toPicture = Matrix()
            LoxyGlassBackdrop.pictureToScreen(depth.width, depth.height, st, toPicture, this, still = true)
            if (!toPicture.invert(toPicture)) return 1f
            val pt = FloatArray(2)
            val cols = 24
            // The subject must leave the upper half of the numerals free.
            var y = top + digitH * 0.5f
            while (y < top + digitH * MAX_STRETCH) {
                var hits = 0
                for (c in 0 until cols) {
                    pt[0] = left + tw * (c + 0.5f) / cols
                    pt[1] = y
                    toPicture.mapPoints(pt)
                    val px = pt[0].toInt()
                    val py = pt[1].toInt()
                    if (px in 0 until depth.width && py in 0 until depth.height &&
                        Color.red(depth.getPixel(px, py)) > 128) {
                        hits++
                    }
                }
                if (hits >= cols / 4) {
                    return ((y - top + digitH * 0.35f) / digitH).coerceIn(1f, MAX_STRETCH)
                }
                y += 6f * density
            }
            1f
        } catch (e: RuntimeException) {
            1f
        }
    }

    /** Baseline of the large clock's first line (the date sits above it). */
    private fun baseline(fm: Paint.FontMetrics): Float =
        pad + dateBlock() - fm.ascent - fm.descent * 0.2f

    // ------------------------------------------------------------------ colours
    private fun baseColor(): Int = if (userColor != 0) userColor else themeColor

    /** AOD numerals: the chosen colour, else white for glass and the theme colour otherwise. */
    private fun aodColor(): Int =
        if (userColor != 0) userColor
        else if (style == LoxyClockStyle.GLASS) Color.rgb(240, 240, 245)
        else themeColor

    private fun textX(tw: Float): Float = if (position == POS_LEFT) sideMargin else (width - tw) / 2f

    override fun onDraw(canvas: Canvas) {
        glassWanted = false
        subjectOn = false
        subjectCut = false
        rollGlass = false
        if (away) return
        getLocationOnScreen(drawnAt)
        drawClock(canvas)
        val uses = subjectOn || subjectCut
        if (uses != subjectUsed) {
            subjectUsed = uses
            updateFollowing()
        }
        if (rolling.rolling) postInvalidateOnAnimation()
        // the numerals' glass only while they are glass (not the AOD's solid face, the dots, the LED matrix)
        val v = if (glassWanted) View.VISIBLE else View.INVISIBLE
        if (glassView.visibility != v) glassView.visibility = v
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (away) return
        super.dispatchDraw(canvas)
        if (large && faceElement() != null) drawShine(canvas)
        // depth: the wallpaper's subject in front of the glass numerals
        if (!subjectOn) return
        val key = numeralKey ?: return
        numerals.drawSubject(canvas, numeralPath, key, subjectAlpha, subjectStretch, subjectTop,
            if (rollGlass) rolling.outline else null)
    }

    private fun drawClock(canvas: Canvas) {
        val faceEl = faceElement()
        if (large && faceEl != null) {
            drawFace(canvas, faceEl)
            return
        }
        if (isLedActive()) {
            drawLedMatrix(canvas)
            return
        }
        val aod = doze > 0.5f
        when {
            style == LoxyClockStyle.DOTS || (aod && aodStyle == AOD_DOTS) -> drawDots(canvas, aod)
            else -> drawText(canvas, aod)
        }
    }

    /** Item 259: [showGlass] for the classic numerals ([ls] at baselines [xs], [ys] in [textPaint]). */
    private fun showNumeralGlass(
        ls: List<String>,
        xs: FloatArray,
        ys: FloatArray,
        sy: Float,
        stretchTop: Float,
        alpha: Float,
        color: Int,
    ): Boolean {
        val key =
            buildString {
                append(width).append('x').append(height).append('|').append(textPaint.textSize)
                append('|').append(textPaint.typeface?.hashCode())
                append('|').append(textPaint.fontVariationSettings)
                for (i in ls.indices) append('|').append(ls[i]).append('@').append(xs[i]).append(',').append(ys[i])
            }
        if (key != numeralKey) {
            textGlassPath.reset()
            for (i in ls.indices) {
                textPaint.getTextPath(ls[i], 0, ls[i].length, xs[i], ys[i], onePath)
                textGlassPath.addPath(onePath)
            }
        }
        return showGlass(textGlassPath, key, sy, stretchTop, alpha, com.loxy.common.LoxyGlassShape.HEAVY)
    }

    /**
     * Item 259: the numerals' glass view takes their outline [path] (copied when [key] changed), the stretch of the
     * adaptive time as its scale, the clock's alpha and [light] 0..1: how much it is lit from inside, in the clock's colour. True
     * when the system glass shows the numerals (else the caller draws plain ones).
     */
    private fun showGlass(
        path: android.graphics.Path,
        key: String,
        sy: Float,
        stretchTop: Float,
        alpha: Float,
        kind: Int,
    ): Boolean {
        if (key != numeralKey) {
            numeralKey = key
            numeralPath.set(path)
            if (glassPlaced) glassView.invalidateOutline()
        }
        if (numeralPath.isEmpty) return false
        if (!glassPlaced) {
            glassPlaced = true
            glassView.setLoxyGlassKind(kind)
        }
        return keepGlass(sy, stretchTop, alpha, kind)
    }

    /** [showGlass] without a new outline (item 308: rolling numerals are pieces of the glass, not its outline). */
    private fun keepGlass(sy: Float, stretchTop: Float, alpha: Float, kind: Int): Boolean {
        if (!glassView.isLoxyGlass) return false
        glassView.pivotX = 0f
        if (glassView.pivotY != stretchTop) glassView.pivotY = stretchTop
        if (abs(glassView.scaleY - sy) > 0.0005f) glassView.scaleY = sy
        if (abs(glassView.alpha - alpha) > 0.002f) glassView.alpha = alpha
        // 315.4: one of the system's three kinds, nothing of its own; the neutral tint goes to the side that reads over
        // the wallpaper (SystemUI's clock theme knows it), a colour the user picked sits inside the glass
        glassView.setLoxyGlassKind(kind)
        glassView.setLoxyGlassGround(if (Color.luminance(themeColor) > 0.5f) 1 else 2)
        glassView.setLoxyGlassTint(com.loxy.common.LoxyClockFace.glassTint(userColor))
        glassWanted = true
        return true
    }

    /** Date line above the large clock (iOS / One UI), e.g. "Friday, 23 October". */
    private fun dateText(): String {
        val pattern =
            android.text.format.DateFormat.getBestDateTimePattern(
                java.util.Locale.getDefault(),
                "EEEEdMMMM",
            )
        return android.text.format.DateFormat.format(pattern, System.currentTimeMillis())
            .toString()
    }

    private fun dateSize() = max(15f * density, textSize() * 0.13f)

    /** Height the date line takes above the large clock (0 for the small clock). */
    private fun dateBlock() = if (large) dateSize() * 1.7f else 0f

    /** "%64 · 18 W · 35 dk'da dolu" while plugged in (no time on the AOD), else null. */
    private fun chargeText(): String? {
        if (!large || !plugged) return null
        // read once a second (the sparks redraw every frame; the battery is not asked every frame)
        val nowMs = android.os.SystemClock.uptimeMillis()
        if (chargeCache != null && nowMs - chargeCacheAt < 1000L) return chargeCache
        chargeCacheAt = nowMs
        chargeCache = readChargeText()
        return chargeCache
    }

    private fun readChargeText(): String {
        val bm = context.getSystemService(android.os.BatteryManager::class.java)
        val sticky =
            context.registerReceiver(
                null,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
            )
        val mv = sticky?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val ua = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val watts = kotlin.math.abs(ua.toLong()) * mv / 1e9f
        // 244f: short, the numbers only ("%64 · 18 W"); the time to full only on the lock screen, never on the AOD
        val sb = StringBuilder("%").append(batteryLevel)
        if (watts >= 0.5f) sb.append(" · ").append(Math.round(watts)).append(" W")
        val toFull = if (doze > 0.5f) -1L else (bm?.computeChargeTimeRemaining() ?: -1L)
        if (toFull > 0 && batteryLevel < 100) {
            val min = (toFull / 60000L).toInt().coerceAtLeast(1)
            sb.append(" · ")
            if (min >= 60) sb.append(min / 60).append(" sa ").append(min % 60).append(" dk'da dolu")
            else sb.append(min).append(" dk'da dolu")
        }
        return sb.toString()
    }

    private fun chargeBlock() = if (large && plugged) dateSize() * 1.9f else 0f

    private fun lineX(p: Paint, text: String, centerX: Float): Float {
        p.textAlign = Paint.Align.LEFT
        return if (position == POS_LEFT) sideMargin else centerX - p.measureText(text) / 2f
    }

    private fun drawCharge(canvas: Canvas, aod: Boolean, centerX: Float, baseline: Float) {
        // item 267d: the "orta" AOD is the clock alone (no charging line, no sparks)
        if (aod && aodStyle == AOD_CENTER) {
            sparkTargetValid = false
            return
        }
        val t = chargeText()
        if (t == null) {
            sparkTargetValid = false
            return
        }
        chargePaint.typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
        chargePaint.textSize = dateSize() * 0.92f
        chargePaint.color = Color.argb(if (aod) 190 else 235, 120, 230, 150)
        val x = lineX(chargePaint, t, centerX)
        canvas.drawText(t, x, baseline, chargePaint)
        // the sparks flow into the middle of the line
        sparkTx = x + chargePaint.measureText(t) / 2f
        sparkTy = baseline - chargePaint.textSize * 0.35f
        sparkTargetValid = true
        if (sparksOn) {
            sparks.draw(canvas, Color.rgb(120, 230, 150), if (aod) 0.7f else 1f, sparkTx, sparkTy)
            startSparks()
        }
    }

    private fun drawDate(canvas: Canvas, aod: Boolean, centerX: Float, baseline: Float) {
        // item 267d: the "orta" AOD is the clock alone
        if (aod && aodStyle == AOD_CENTER) return
        datePaint.typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
        datePaint.textSize = dateSize()
        datePaint.color = Color.argb(if (aod) 175 else 235, 255, 255, 255)
        val d = dateText()
        canvas.drawText(d, lineX(datePaint, d, centerX), baseline, datePaint)
    }

    private fun drawText(canvas: Canvas, aod: Boolean) {
        applyFont(textPaint, aod)
        textPaint.textSize = textSize()
        textPaint.shader = null
        textPaint.maskFilter = null
        val ls = lines()
        // Fit the width: a wide time must never be clipped by the clock area.
        var widest = 0f
        for (l in ls) widest = max(widest, textPaint.measureText(l))
        val room = width - 2 * (if (position == POS_LEFT) sideMargin else pad)
        if (widest > room && room > 0f) textPaint.textSize = textPaint.textSize * room / widest
        if (!large) {
            // The small clock (the notification shade's Clock.Small box) also fits the height of
            // its box: centred, it must never rise into the header and under the notch (item 108).
            val fit = textPaint.fontMetrics
            val need = (fit.descent - fit.ascent) * ls.size
            val roomH = height - 2 * pad
            if (need > roomH && roomH > 0f) textPaint.textSize = textPaint.textSize * roomH / need
        }
        val fm = textPaint.fontMetrics
        val lineH = fm.descent - fm.ascent
        val totalH = lineH * ls.size
        // The large clock sits at the top of its area with the date above it (iOS / One UI);
        // the small clock stays centred in its row.
        var y =
            if (large) baseline(fm)
            else (height - totalH) / 2f - fm.ascent
        // Adaptive time: one line stretched down from the top of the numerals.
        val sy = if (large && ls.size == 1) stretch.value() * manualStretch() else 1f
        textPaint.getTextBounds(ls[0], 0, ls[0].length, digitBounds)
        val stretchTop = y + digitBounds.top
        val extra = (sy - 1f) * digitBounds.height()
        shownType = textPaint.textSize
        shownStretch = sy
        shownStretchTop = stretchTop
        if (large) {
            drawDate(canvas, aod, width / 2f, pad + dateSize())
            drawCharge(canvas, aod, width / 2f,
                y + (ls.size - 1) * lineH + fm.descent + dateSize() * 1.5f + extra)
        }
        val color = baseColor()
        val alpha = (255 * alphaPct / 100f).toInt()
        // Glass with depth on the lock screen, and on the AOD over the dimmed wallpaper too
        // (iOS): the subject stays in front of the numerals there as well.
        val aodGlass = aod && aodLook() == AOD_DIM_WALLPAPER
        if ((!aod || aodGlass) && style == LoxyClockStyle.GLASS && glass) {
            val xs = FloatArray(ls.size)
            val ys = FloatArray(ls.size)
            var yy = y
            for (i in ls.indices) {
                xs[i] = textX(textPaint.measureText(ls[i]))
                ys[i] = yy
                yy += lineH
            }
            // Item 259: the system glass bends what is really behind the numerals; the subject goes over it.
            val glassAlpha = alpha / 255f * (if (aodGlass) AOD_GLASS_ALPHA else 1f)
            val frame = drawingTime * 1_000_000L
            val shapes = textGlyphs.of(textPaint)
            rolling.lay(shapes, textKey(), ls, xs, ys, canRoll() && glassPlaced && glassView.isLoxyGlass, frame)
            rollGlass = rolling.drawGlass(shapes, frame)
            if (if (rollGlass) keepGlass(sy, stretchTop, glassAlpha, com.loxy.common.LoxyGlassShape.HEAVY)
                else showNumeralGlass(ls, xs, ys, sy, stretchTop, glassAlpha, color)) {
                subjectOn = true
                subjectAlpha = glassAlpha
                subjectStretch = sy
                subjectTop = stretchTop
                return
            }
            // the "kilit_saat" glass is off in Loxy UI: plain numerals (below), nothing imitating glass
        }
        val stretched = sy > 1.001f
        if (stretched) {
            canvas.save()
            canvas.scale(1f, sy, 0f, stretchTop)
        }
        // item 308: the plain faces roll the same way (not in the AOD: its display draws once a minute)
        val frame = drawingTime * 1_000_000L
        val lineXs = FloatArray(ls.size) { textX(textPaint.measureText(ls[it])) }
        rolling.lay(textGlyphs.of(textPaint), textKey(), ls, lineXs, FloatArray(ls.size) { y + it * lineH },
            canRoll() && !aod, frame)
        for ((i, l) in ls.withIndex()) {
            val x = lineXs[i]
            if (aod) {
                // AOD: the same clock, solid and dimmed, in the same place as on the lock screen,
                // so waking up only brightens it (iOS). No outlines: the variable font's
                // overlapping contours show through a stroke.
                val a = if (aodLook() == AOD_BLACK) 170 else 215
                val c = aodColor()
                textPaint.color = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawText(l, x, y, textPaint)
            } else {
                textPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
                if (style == LoxyClockStyle.CYBER) {
                    glowPaint.color = Color.argb(160, Color.red(color), Color.green(color), Color.blue(color))
                    glowPaint.maskFilter = BlurMaskFilter(10 * density, BlurMaskFilter.Blur.NORMAL)
                    glowPaint.textSize = textPaint.textSize
                    glowPaint.typeface = textPaint.typeface
                    glowPaint.fontVariationSettings = textPaint.fontVariationSettings
                    if (rolling.rolls[i].isRolling) rolling.draw(canvas, glowPaint, i, frame)
                    else canvas.drawText(l, x, y, glowPaint)
                }
                if (rolling.rolls[i].isRolling) rolling.draw(canvas, textPaint, i, frame)
                else canvas.drawText(l, x, y, textPaint)
            }
            y += lineH
        }
        if (stretched) canvas.restore()
    }

    // ------------------------------------------------------------------ dot matrix
    private fun dotUnits(t: String): Float = t.sumOf { (if (it == ':') 2 else 6).toInt() }.toFloat()

    private fun dotWidth(t: String, size: Float): Float = dotUnits(t) * size / 7f

    private fun drawDots(canvas: Canvas, aod: Boolean) {
        val size = if (style == LoxyClockStyle.DOTS) textSize() else textSize() * 0.8f
        val cell = size / 7f
        val r = cell * 0.36f
        var x = if (position == POS_LEFT) sideMargin else (width - dotWidth(time, size)) / 2f
        val top =
            if (large) pad + dateBlock()
            else (height - size) / 2f
        if (large) drawDate(canvas, aod, width / 2f, pad + dateSize())
        val color = if (aod) aodColor() else baseColor()
        dotPaint.color =
            if (aod) Color.argb(if (aodLook() == AOD_BLACK) 150 else 190, Color.red(color), Color.green(color), Color.blue(color))
            else Color.argb((255 * alphaPct / 100f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        for (ch in time) {
            val glyph = DotFont.glyph(ch)
            val cols = if (ch == ':') 1 else 5
            for (row in 0 until 7) for (col in 0 until cols) {
                if (glyph[row * cols + col]) {
                    canvas.drawCircle(x + col * cell + cell / 2, top + row * cell + cell / 2, r, dotPaint)
                }
            }
            x += (cols + 1) * cell
        }
    }

    // ------------------------------------------------------------------ LED matrix AOD
    private fun drawLedMatrix(canvas: Canvas) {
        // No drawing yet: the matrix with every LED off (Settings > LED matris > Çiz).
        ledAnim.draw(canvas, dotPaint, 0f, 0f, width.toFloat(), height.toFloat(), ledTick, ledFlicker)
    }

    companion object {
        const val POS_TOP = "top"
        const val POS_CENTER = "center"
        const val POS_BOTTOM = "bottom"
        const val POS_LEFT = "left"

        const val AOD_LOCK = "lock"
        const val AOD_DIM_WALLPAPER = "dim_wallpaper"
        /** Item 267b: ColorOS 16's full-screen AOD: the wallpaper look for [FULL_AOD_MS], then the thin clock on black. */
        const val AOD_FULL = "tam_ekran"
        /** Item 267b: only the clock, in the middle of the screen, thin, on black. */
        const val AOD_CENTER = "orta"
        const val FULL_AOD_MS = 5000L
        /** Clock size in the AOD and where it grows in from (see [zoom]). */
        private const val AOD_SCALE = 0.9f
        /** Glass body redraws for the wallpaper slide / own movement: ~30 a second at most. */
        /** The glass clock on the AOD: a little fainter than on the lock screen. */
        private const val AOD_GLASS_ALPHA = 0.8f
        private const val ENTER_SCALE = 0.86f
        /** Item 259: the Loxy UI glass place of the lock clock's numerals (LoxyMaterial.PLACES). */
        /** Grows past its size and settles (~10 % overshoot). */
        private val ZOOM_SPRING = floatArrayOf(380f, 0.58f)
        /** Item 260: the glide between the lock screen and AOD places (a soft settle, a touch of overshoot). */
        private val PLACE_SPRING = floatArrayOf(420f, 0.82f)
        /** Item 317.13: the numerals grow thin (no overshoot: a weight cannot go past its own). */
        private val THIN_SPRING = floatArrayOf(60f, 1f)
        private val STRETCH_SPRING = floatArrayOf(160f, 0.85f)
        /** Adaptive time: at most this many times the numerals' height. */
        private const val MAX_STRETCH = 2.1f

        const val AOD_BLACK = "black"
        const val AOD_DOTS = "dots"
        const val AOD_LED = "led"

        private const val PLACE_DELAY_MS = 150L
        private const val REFERENCE_TIME = "00:00"
        private val DIGIT = Regex("[0-9]")

        /**
         * Weights the face's font really has: Roboto (glass, sans, hairline) is variable from
         * 100 to 900, Dancing Script (cursive) from 400 to 700, Noto Serif has 400 and 700, the
         * monospace and dot faces have one weight. Settings offers the same ranges.
         */
        fun weightRange(style: LoxyClockStyle): IntRange = when (style) {
            LoxyClockStyle.GLASS, LoxyClockStyle.SANS, LoxyClockStyle.HAIRLINE -> 100..900
            LoxyClockStyle.CURSIVE, LoxyClockStyle.SERIF -> 400..700
            LoxyClockStyle.CYBER, LoxyClockStyle.DOTS -> 400..400
        }

        private val docLoader = java.util.concurrent.Executors.newSingleThreadExecutor()

        private val WATCHED = listOf(
                            LoxyKeys.MOMENTS,
LoxyKeys.CLOCK_GLASS, LoxyKeys.CLOCK_ALPHA, LoxyKeys.CLOCK_WEIGHT, LoxyKeys.CLOCK_COLOR,
            LoxyKeys.CLOCK_SIZE, LoxyKeys.CLOCK_POSITION, LoxyKeys.AOD_STYLE, LoxyKeys.LED_MATRIX_SIZE,
            LoxyKeys.CLOCK_HEIGHT, LoxyKeys.CLOCK_WIDTH,
            LoxyKeys.LED_MATRIX_FPS, LoxyKeys.LED_MATRIX_FLICKER, LoxyKeys.LED_MATRIX_FRAMES,
            LoxyLedAnimation.KEY_HOLDS, LoxyKeys.CHARGE_ANIM,
        )
    }
}
