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
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
) : View(context) {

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
                if (wasPlugged != plugged) requestLayout()
                invalidate()
            }
        }

    private var time = "12:00"
    private var baseSize = if (large) 160f * density else 48f * density
    private var themeColor = Color.WHITE
    private var darkTheme = true
    private var doze = 0f

    // Editor values
    private var glass = true
    private var alphaPct = 92
    private var weight = 500
    private var userColor = 0
    private var sizePct = 100
    /** Manual numeral height (iOS tall time), on top of the adaptive stretch. */
    private var heightPct = 100
    /** Glass numerals: Roboto 'wdth' axis (62 narrow .. 100 normal) and frosting 0..1. */
    private var widthAxis = 75
    private var frost = 0.18f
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

    private fun applyScale() {
        val v = pulse.value() * zoom.value()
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

    // Light on the glass numerals follows the tilt of the phone (Liquid Glass highlights).
    private val lightX = LoxySpringValue(LoxyGlassNumerals.DEFAULT_LIGHT_X, LIGHT_SPRING) { _, _, _ ->
        invalidate()
    }
    private val lightY = LoxySpringValue(LoxyGlassNumerals.DEFAULT_LIGHT_Y, LIGHT_SPRING) { _, _, _ ->
        invalidate()
    }
    private var tiltOn = false
    private var lightTargetX = LoxyGlassNumerals.DEFAULT_LIGHT_X
    private var lightTargetY = LoxyGlassNumerals.DEFAULT_LIGHT_Y
    private val tiltListener =
        object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = SensorManager.GRAVITY_EARTH
                // Gravity in screen coordinates: rolling the phone moves the light sideways,
                // tipping it back moves it down.
                var x = LoxyGlassNumerals.DEFAULT_LIGHT_X - (e.values[0] / g).coerceIn(-1f, 1f) * 0.7f
                var y = LoxyGlassNumerals.DEFAULT_LIGHT_Y + (e.values[2] / g).coerceIn(-1f, 1f) * 0.5f
                val len = kotlin.math.sqrt(x * x + y * y)
                if (len < 0.001f) return
                x /= len
                y /= len
                // Sensor noise of a phone lying still must not keep the springs (and the whole
                // lock screen) redrawing: small moves of the light are ignored (item 112).
                if (abs(x - lightTargetX) < LIGHT_DEAD_BAND &&
                    abs(y - lightTargetY) < LIGHT_DEAD_BAND) return
                lightTargetX = x
                lightTargetY = y
                lightX.animateTo(x)
                lightY.animateTo(y)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

    private fun updateTilt() {
        updateGlassMotion()
        // Only the classic glass numerals use the light; the document clock face does not
        // (its tilt listener redrew the lock screen ~25 times a second for nothing, item 112).
        val want = isAttachedToWindow && large && style == LoxyClockStyle.GLASS && glass &&
            doze == 0f && windowVisibility == VISIBLE && faceElement() == null
        if (want == tiltOn) return
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        if (want) {
            val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            tiltOn = sm.registerListener(tiltListener, acc, SensorManager.SENSOR_DELAY_UI)
        } else {
            sm.unregisterListener(tiltListener)
            tiltOn = false
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateTilt()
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
                updateTilt()
            }
        }
    }

    // ------------------------------------------------------------------ redesigned face
    private val clockFace = com.loxy.common.LoxyClockFace()
    private val faceEnv = com.loxy.common.LoxyClockFace.Env()
    private val faceBox = android.graphics.RectF()
    private val screenLoc = IntArray(2)
    private val sharpToScreen = Matrix()
    private val blurToScreen = Matrix()

    // Item 117: the glass body follows what is behind it. The wallpaper's tilt slide
    // (LoxyWallMotion) and the clock's own place on the screen redraw it, at most every
    // GLASS_FRAME_MS (each clock frame redraws the whole notification shade window).
    private var glassMotionOn = false
    private var glassVto: ViewTreeObserver? = null
    private val glassLoc = IntArray(2)
    private val probeLoc = IntArray(2)
    private var lastGlassDraw = 0L
    private val glassRedraw = Runnable {
        lastGlassDraw = android.os.SystemClock.uptimeMillis()
        invalidate()
    }
    private val glassMotion = Runnable { glassInvalidate() }
    private val glassProbe = ViewTreeObserver.OnPreDrawListener {
        getLocationOnScreen(probeLoc)
        if (probeLoc[0] != glassLoc[0] || probeLoc[1] != glassLoc[1]) glassInvalidate()
        true
    }

    private fun glassInvalidate() {
        val wait = GLASS_FRAME_MS - (android.os.SystemClock.uptimeMillis() - lastGlassDraw)
        removeCallbacks(glassRedraw)
        if (wait <= 0) glassRedraw.run() else postDelayed(glassRedraw, wait)
    }

    private fun updateGlassMotion() {
        val e = faceElement()
        val want = isAttachedToWindow && large && doze == 0f && windowVisibility == VISIBLE &&
            e != null && com.loxy.common.LoxyClockFace.Style.fromProps(e.props).face ==
                com.loxy.common.LoxyClockFace.GLASS
        if (want == glassMotionOn) return
        glassMotionOn = want
        if (want) {
            com.loxy.common.LoxyWallMotion.addListener(glassMotion)
            glassVto = viewTreeObserver.also { it.addOnPreDrawListener(glassProbe) }
        } else {
            com.loxy.common.LoxyWallMotion.removeListener(glassMotion)
            glassVto?.takeIf { it.isAlive }?.removeOnPreDrawListener(glassProbe)
            glassVto = null
            removeCallbacks(glassRedraw)
        }
    }

    /** The editor's clock element for the current state (AOD canvas while dozing). */
    private fun faceElement() = if (doze > 0.5f) (docClockAod ?: docClock) else docClock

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
        val dm = resources.displayMetrics
        val st = LoxyGlassBackdrop.get(context).state
        faceEnv.density = dm.density
        faceEnv.doze = doze
        faceEnv.system24 = android.text.format.DateFormat.is24HourFormat(context)
        faceEnv.blurredWallpaper = st?.blur
        faceEnv.screenX = screenLoc[0].toFloat()
        faceEnv.screenY = screenLoc[1].toFloat()
        faceEnv.screenW = st?.screenW ?: dm.widthPixels
        faceEnv.screenH = st?.screenH ?: dm.heightPixels
        // Item 117: the glass body bends the sharp wallpaper as it is drawn at this frame
        // (ImageWallpaper's tilt slide), not a picture of where the clock once was.
        if (st != null && !st.sharp.isRecycled && !st.blur.isRecycled) {
            LoxyGlassBackdrop.pictureToScreen(st.sharp.width, st.sharp.height, st.screenW,
                st.screenH, sharpToScreen, st.zoom)
            com.loxy.common.LoxyWallMotion.apply(sharpToScreen)
            LoxyGlassBackdrop.pictureToScreen(st.blur.width, st.blur.height, st.screenW,
                st.screenH, blurToScreen, st.zoom)
            com.loxy.common.LoxyWallMotion.apply(blurToScreen)
            faceEnv.sharpWallpaper = st.sharp
            faceEnv.sharpToScreen = sharpToScreen
            faceEnv.blurToScreen = blurToScreen
        } else {
            faceEnv.sharpWallpaper = null
            faceEnv.sharpToScreen = null
            faceEnv.blurToScreen = null
        }
        faceEnv.tiltX = com.loxy.common.LoxyWallMotion.tiltX()
        faceEnv.tiltY = com.loxy.common.LoxyWallMotion.tiltY()
        faceEnv.lightAngle = LIGHT_BASE + faceEnv.tiltX * 0.35f
        glassLoc[0] = screenLoc[0]
        glassLoc[1] = screenLoc[1]
        val style = com.loxy.common.LoxyClockFace.Style.fromProps(e.props)
        clockFace.draw(canvas, faceBox, System.currentTimeMillis(), style, faceEnv, e.align)
        // Seconds tick on the lock screen only; otherwise the host's minute tick redraws.
        if (style.seconds && doze < 0.5f) {
            postInvalidateDelayed(1000L - System.currentTimeMillis() % 1000L)
        }
    }

    /** The document's clock look over the key values (§7 clock settings). */
    private fun applyDoc(e: com.loxy.common.LoxyCanvasLayout.Element) {
        val p = e.props
        glass = p.optBoolean("glass", glass)
        weight = p.optInt("weight", weight)
        heightPct = p.optInt("height", heightPct).coerceIn(100, 200)
        widthAxis = p.optInt("width", widthAxis).coerceIn(62, 100)
        frost = p.optInt("frost", (frost * 100).toInt()).coerceIn(0, 100) / 100f
        userColor = p.optInt("color", userColor)
        alphaPct = (e.alpha * 100).toInt().coerceIn(10, 100)
        // Width in cells sets the size: 6 cells = the whole width (150 %).
        sizePct = (e.w * 150 / com.loxy.common.LoxyCanvasLayout.COLS).coerceIn(50, 150)
    }

    // Real glass numerals over the lock wallpaper, with the depth effect (LoxyGlassNumerals).
    private val numerals = LoxyGlassNumerals(this)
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
        if (style == LoxyClockStyle.GLASS) LoxyGlassBackdrop.get(context).addListener(backdropChanged)
        if (large) {
            context.registerReceiver(
                batteryReceiver,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
            viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        }
        reload()
        updateTilt()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        context.contentResolver.unregisterContentObserver(docObserver)
        Choreographer.getInstance().removeFrameCallback(ledCallback)
        removeCallbacks(placeRunnable)
        if (large) {
            viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            try {
                context.unregisterReceiver(batteryReceiver)
            } catch (e: IllegalArgumentException) {
                // not registered
            }
        }
        if (style == LoxyClockStyle.GLASS) {
            LoxyGlassBackdrop.get(context).removeListener(backdropChanged)
            numerals.release()
        }
        super.onDetachedFromWindow()
        updateTilt()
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

    fun setDozeFraction(f: Float) {
        val wasLed = isLedActive()
        val wasAwake = doze == 0f
        val wasAod = doze > 0.5f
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
        if (large && wasAod != (f > 0.5f)) {
            zoom.animateTo(if (f > 0.5f) AOD_SCALE else 1f)
            // Lock screen <-> AOD: the editor gives each its own place.
            if (docClockAod != null) schedulePlacement()
        }
        updateTilt()
        invalidate()
    }

    /** The lock screen appears (home -> lock, wake up): the clock grows in on its spring. */
    fun enter() {
        zoom.snapTo(ENTER_SCALE)
        zoom.animateTo(if (doze > 0.5f) AOD_SCALE else 1f)
    }

    fun chargePulse() {
        pulse.kick(-1.2f)
        pulse.animateTo(1f)
    }

    /** LED matrix AOD: also with no drawing yet (then every LED is off, as drawn). */
    private fun isLedActive() = large && aodStyle == AOD_LED && doze > 0.9f

    private fun reload() {
        val cr = context.contentResolver
        glass = LoxyKeys.getBool(cr, LoxyKeys.CLOCK_GLASS, true)
        alphaPct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_ALPHA, 92).coerceIn(10, 100)
        weight = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WEIGHT, defaultWeight())
        userColor = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_COLOR, 0)
        sizePct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_SIZE, 100).coerceIn(50, 150)
        heightPct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_HEIGHT, 100).coerceIn(100, 200)
        widthAxis = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WIDTH, 75).coerceIn(62, 100)
        frost = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_FROST, 18).coerceIn(0, 100) / 100f
        position = LoxyKeys.getString(cr, LoxyKeys.CLOCK_POSITION, POS_TOP)
        aodStyle = LoxyKeys.getString(cr, LoxyKeys.AOD_STYLE, AOD_LOCK)
        ledFps = LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_FPS, 4).coerceIn(1, 12)
        ledFlicker = LoxyKeys.getBool(cr, LoxyKeys.LED_MATRIX_FLICKER, true)
        ledAnim = LoxyLedAnimation.read(cr)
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
        val w = if (aod && aodStyle == AOD_BLACK) r.first else weight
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
                // Tall, narrow glass numerals (iOS 26): Roboto's narrowest width; fitting the
                // width then makes them taller.
                p.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                p.fontVariationSettings = "'wght' $w, 'wdth' $widthAxis"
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
                textPaint.textSize = 100f
                val ref = lines().map { it.replace(DIGIT, "0") }
                val widest = ref.maxOf { textPaint.measureText(it) }
                if (widest > 0f) 100f * room / widest else baseSize
            }
        return fit * sizePct / 150f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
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
        if (!large || height <= 0 || (doze > 0f && docClockAod == null)) return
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
        val doc = if (doze > 0.5f) docClockAod else docClock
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
            if (abs(ty - translationY) > 0.5f) translationY = ty
            // Horizontal: the clock region is centred on the screen. Its Compose interop
            // holder's View.left is not where Compose draws it (13 Nov: left 90, drawn at 40),
            // so summing lefts put the clock 50 px left; the editor's place is an offset from
            // the screen centre instead (item 111).
            val centre = (doc.col + doc.w / 2f + doc.nudgeX) * cellW
            val tx = centre - v.width / 2f
            if (abs(tx - translationX) > 0.5f) translationX = tx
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
        val t = target - natural
        if (abs(t - translationY) > 0.5f) translationY = t
        updateStretch()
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
            LoxyGlassBackdrop.pictureToScreen(depth.width, depth.height, st.screenW, st.screenH,
                toPicture, st.zoom)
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

    /** "Şarj oluyor · %64 · 18 W · 35 dk'da dolu" while plugged in, else null. */
    private fun chargeText(): String? {
        if (!large || !plugged) return null
        val bm = context.getSystemService(android.os.BatteryManager::class.java)
        val sticky =
            context.registerReceiver(
                null,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
            )
        val mv = sticky?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val ua = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val watts = kotlin.math.abs(ua.toLong()) * mv / 1e9f
        val sb = StringBuilder("Şarj oluyor · %").append(batteryLevel)
        if (watts >= 0.5f) sb.append(" · ").append(Math.round(watts)).append(" W")
        val toFull = bm?.computeChargeTimeRemaining() ?: -1L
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
        val t = chargeText() ?: return
        chargePaint.typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
        chargePaint.textSize = dateSize() * 0.92f
        chargePaint.color = Color.argb(if (aod) 190 else 235, 120, 230, 150)
        canvas.drawText(t, lineX(chargePaint, t, centerX), baseline, chargePaint)
    }

    private fun drawDate(canvas: Canvas, aod: Boolean, centerX: Float, baseline: Float) {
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
        if (large) {
            drawDate(canvas, aod, width / 2f, pad + dateSize())
            drawCharge(canvas, aod, width / 2f,
                y + (ls.size - 1) * lineH + fm.descent + dateSize() * 1.5f + extra)
        }
        val color = baseColor()
        val alpha = (255 * alphaPct / 100f).toInt()
        // Glass with depth on the lock screen, and on the AOD over the dimmed wallpaper too
        // (iOS): the subject stays in front of the numerals there as well.
        val aodGlass = aod && aodStyle == AOD_DIM_WALLPAPER
        if ((!aod || aodGlass) && style == LoxyClockStyle.GLASS && glass) {
            val xs = FloatArray(ls.size)
            val ys = FloatArray(ls.size)
            var yy = y
            for (i in ls.indices) {
                xs[i] = textX(textPaint.measureText(ls[i]))
                ys[i] = yy
                yy += lineH
            }
            // Real glass (refracting the wallpaper) with depth. A chosen colour tints the glass
            // clearly; "Otomatik" keeps the faint wallpaper tone.
            val tintAmount = if (userColor != 0) 0.45f else 0.10f
            val glassAlpha = alpha / 255f * (if (aodGlass) AOD_GLASS_ALPHA else 1f)
            if (numerals.draw(canvas, ls, xs, ys, textPaint, glassAlpha, color, tintAmount,
                    sy, stretchTop, lightX.value(), lightY.value(), frost)) {
                return
            }
            // The wallpaper is not readable (a live wallpaper, or still loading): the same
            // numerals as a glass-like gradient body until it is.
        }
        val stretched = sy > 1.001f
        if (stretched) {
            canvas.save()
            canvas.scale(1f, sy, 0f, stretchTop)
        }
        for (l in ls) {
            val x = textX(textPaint.measureText(l))
            if (aod) {
                // AOD: the same clock, solid and dimmed, in the same place as on the lock screen,
                // so waking up only brightens it (iOS). No outlines: the variable font's
                // overlapping contours show through a stroke.
                val a = if (aodStyle == AOD_BLACK) 170 else 215
                val c = aodColor()
                textPaint.color = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawText(l, x, y, textPaint)
            } else if (style == LoxyClockStyle.GLASS && glass) {
                glowPaint.color = Color.argb((alpha * 0.35f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
                glowPaint.maskFilter = BlurMaskFilter(6 * density, BlurMaskFilter.Blur.NORMAL)
                glowPaint.textSize = textPaint.textSize
                glowPaint.typeface = textPaint.typeface
                glowPaint.fontVariationSettings = textPaint.fontVariationSettings
                canvas.drawText(l, x, y, glowPaint)
                val top = if (userColor != 0) color else Color.WHITE
                textPaint.shader = LinearGradient(0f, y + fm.ascent, 0f, y + fm.descent,
                    Color.argb(alpha, Color.red(top), Color.green(top), Color.blue(top)),
                    Color.argb((alpha * 0.35f).toInt(), 255, 255, 255),
                    Shader.TileMode.CLAMP)
                canvas.drawText(l, x, y, textPaint)
                textPaint.shader = null
            } else {
                textPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
                if (style == LoxyClockStyle.CYBER) {
                    glowPaint.color = Color.argb(160, Color.red(color), Color.green(color), Color.blue(color))
                    glowPaint.maskFilter = BlurMaskFilter(10 * density, BlurMaskFilter.Blur.NORMAL)
                    glowPaint.textSize = textPaint.textSize
                    glowPaint.typeface = textPaint.typeface
                    glowPaint.fontVariationSettings = textPaint.fontVariationSettings
                    canvas.drawText(l, x, y, glowPaint)
                }
                canvas.drawText(l, x, y, textPaint)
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
            if (aod) Color.argb(if (aodStyle == AOD_BLACK) 150 else 190, Color.red(color), Color.green(color), Color.blue(color))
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
        /** Clock size in the AOD and where it grows in from (see [zoom]). */
        private const val AOD_SCALE = 0.9f
        /** Light moves smaller than this (unit vector) are sensor noise (item 112). */
        private const val LIGHT_DEAD_BAND = 0.03f
        /** Glass body redraws for the wallpaper slide / own movement: ~30 a second at most. */
        private const val GLASS_FRAME_MS = 33L
        /** The glass light from the top left (-125 degrees), turned a little by the tilt. */
        private const val LIGHT_BASE = -2.1816616f
        /** The glass clock on the AOD: a little fainter than on the lock screen. */
        private const val AOD_GLASS_ALPHA = 0.8f
        private const val ENTER_SCALE = 0.86f
        /** Grows past its size and settles (~10 % overshoot). */
        private val ZOOM_SPRING = floatArrayOf(380f, 0.58f)
        private val STRETCH_SPRING = floatArrayOf(160f, 0.85f)
        private val LIGHT_SPRING = floatArrayOf(90f, 1f)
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
            LoxyKeys.CLOCK_GLASS, LoxyKeys.CLOCK_ALPHA, LoxyKeys.CLOCK_WEIGHT, LoxyKeys.CLOCK_COLOR,
            LoxyKeys.CLOCK_SIZE, LoxyKeys.CLOCK_POSITION, LoxyKeys.AOD_STYLE, LoxyKeys.LED_MATRIX_SIZE,
            LoxyKeys.CLOCK_HEIGHT, LoxyKeys.CLOCK_WIDTH, LoxyKeys.CLOCK_FROST,
            LoxyKeys.LED_MATRIX_FPS, LoxyKeys.LED_MATRIX_FLICKER, LoxyKeys.LED_MATRIX_FRAMES,
            LoxyLedAnimation.KEY_HOLDS,
        )
    }
}
