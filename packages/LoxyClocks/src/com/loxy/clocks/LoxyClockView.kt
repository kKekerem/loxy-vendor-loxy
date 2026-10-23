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
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxySpringValue
import com.loxy.common.LoxySprings
import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min

/**
 * Renders a Loxy clock face. Reads the clock editor values live from
 * Settings.Secure (glass/solid, alpha, weight, colour, size, position) and
 * switches to the selected AOD style while dozing, including the LED matrix.
 */
class LoxyClockView(
    context: Context,
    private val style: LoxyClockStyle,
    private val large: Boolean,
) : View(context) {

    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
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
    private val path = Path()
    private val bounds = Rect()

    private var time = "12:00"
    private var baseSize = if (large) 160f * density else 48f * density
    private var themeColor = Color.WHITE
    private var darkTheme = true
    private var doze = 0f

    // Editor values
    private var glass = true
    private var alphaPct = 70
    private var weight = 500
    private var userColor = 0
    private var sizePct = 100
    private var position = "top"
    private var aodStyle = "lock"
    private var ledSize = 10
    private var ledFps = 4
    private var ledFlicker = true
    private var ledFrames: List<BooleanArray> = emptyList()

    private val pulse = LoxySpringValue(1f, LoxySprings.PRESS) { v, _, _ ->
        scaleX = v
        scaleY = v
    }

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = reload()
    }

    // Real glass numerals over the lock wallpaper, with the depth effect (LoxyGlassNumerals).
    private val numerals = LoxyGlassNumerals(this)
    private val backdropChanged = Runnable { invalidate() }

    private var ledStart = 0L
    private var ledTick = 0L
    private val ledCallback = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!isLedActive()) return
            if (ledStart == 0L) ledStart = now
            ledTick = (now - ledStart) / (1_000_000_000L / max(1, ledFps))
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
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
        if (style == LoxyClockStyle.GLASS) LoxyGlassBackdrop.get(context).addListener(backdropChanged)
        if (large) {
            context.registerReceiver(
                batteryReceiver,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
        }
        reload()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        Choreographer.getInstance().removeFrameCallback(ledCallback)
        if (large) {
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
        doze = f
        if (isLedActive() && !wasLed) {
            ledStart = 0L
            Choreographer.getInstance().postFrameCallback(ledCallback)
        }
        invalidate()
    }

    fun enter() {
        pulse.snapTo(0.94f)
        pulse.animateTo(1f)
    }

    fun chargePulse() {
        pulse.kick(-1.2f)
        pulse.animateTo(1f)
    }

    private fun isLedActive() = large && aodStyle == "led" && doze > 0.9f && ledFrames.isNotEmpty()

    private fun reload() {
        val cr = context.contentResolver
        glass = LoxyKeys.getBool(cr, LoxyKeys.CLOCK_GLASS, true)
        alphaPct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_ALPHA, 70).coerceIn(10, 100)
        weight = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WEIGHT, defaultWeight()).coerceIn(100, 900)
        userColor = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_COLOR, 0)
        sizePct = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_SIZE, 100).coerceIn(50, 150)
        position = LoxyKeys.getString(cr, LoxyKeys.CLOCK_POSITION, "top")
        aodStyle = LoxyKeys.getString(cr, LoxyKeys.AOD_STYLE, "lock")
        ledSize = if (LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_SIZE, 10) == 5) 5 else 10
        ledFps = LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_FPS, 4).coerceIn(1, 12)
        ledFlicker = LoxyKeys.getBool(cr, LoxyKeys.LED_MATRIX_FLICKER, true)
        ledFrames = parseFrames(Settings.Secure.getString(cr, LoxyKeys.LED_MATRIX_FRAMES))
        // Vertical placement of the large clock (the layout anchors it at the top).
        translationY = if (!large) 0f else when (position) {
            "center" -> resources.displayMetrics.heightPixels * 0.14f
            "bottom" -> resources.displayMetrics.heightPixels * 0.30f
            else -> 0f
        }
        requestLayout()
        invalidate()
    }

    private fun defaultWeight() = when (style) {
        LoxyClockStyle.HAIRLINE -> 100
        LoxyClockStyle.SERIF -> 300
        LoxyClockStyle.SANS, LoxyClockStyle.CYBER -> 700
        else -> 500
    }

    private fun parseFrames(raw: String?): List<BooleanArray> {
        if (raw.isNullOrEmpty()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val s = arr.getString(i)
                BooleanArray(s.length) { s[it] == '1' }
            }.filter { it.size == ledSize * ledSize }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun typeface(): Typeface {
        val base = when (style) {
            LoxyClockStyle.SERIF -> Typeface.SERIF
            LoxyClockStyle.CURSIVE -> Typeface.create("cursive", Typeface.NORMAL)
            LoxyClockStyle.CYBER, LoxyClockStyle.DOTS -> Typeface.MONOSPACE
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
        return Typeface.create(base, weight, false)
    }

    private fun textSize() = baseSize * sizePct / 100f *
        (if (style == LoxyClockStyle.HAIRLINE && large) 0.9f else 1f)

    private fun lines(): List<String> =
        if (style == LoxyClockStyle.HAIRLINE && large) time.split(":") else listOf(time)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        textPaint.typeface = typeface()
        textPaint.textSize = textSize()
        val ls = lines()
        var w = 0f
        for (l in ls) w = max(w, textPaint.measureText(l))
        val fm = textPaint.fontMetrics
        var h = (fm.descent - fm.ascent) * ls.size + dateBlock() + chargeBlock()
        if (style == LoxyClockStyle.DOTS) {
            w = dotWidth(time, textSize())
            h = textSize()
        }
        if (isLedActive()) {
            val side = min(resources.displayMetrics.widthPixels * 0.62f, 320 * density)
            w = max(w, side)
            h = max(h, side)
        }
        val pad = 8 * density
        setMeasuredDimension(
            resolveSize((w + pad * 2).toInt(), widthMeasureSpec),
            resolveSize((h + pad * 2).toInt(), heightMeasureSpec),
        )
    }

    private fun baseColor(): Int = if (userColor != 0) userColor else themeColor

    override fun onDraw(canvas: Canvas) {
        if (isLedActive()) {
            drawLedMatrix(canvas)
            return
        }
        val aod = doze > 0.5f
        when {
            style == LoxyClockStyle.DOTS || (aod && aodStyle == "dots") -> drawDots(canvas, aod)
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

    private fun drawCharge(canvas: Canvas, aod: Boolean, centerX: Float, baseline: Float) {
        val t = chargeText() ?: return
        chargePaint.typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
        chargePaint.textSize = dateSize() * 0.92f
        chargePaint.color = Color.argb(if (aod) 190 else 235, 120, 230, 150)
        chargePaint.textAlign = if (position == "left") Paint.Align.LEFT else Paint.Align.CENTER
        val x = if (position == "left") 8 * density else centerX
        canvas.drawText(t, x, baseline, chargePaint)
    }

    private fun drawDate(canvas: Canvas, aod: Boolean, centerX: Float, baseline: Float) {
        datePaint.typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
        datePaint.textSize = dateSize()
        datePaint.color = Color.argb(if (aod) 175 else 235, 255, 255, 255)
        datePaint.textAlign = if (position == "left") Paint.Align.LEFT else Paint.Align.CENTER
        val x = if (position == "left") 8 * density else centerX
        canvas.drawText(dateText(), x, baseline, datePaint)
    }

    private fun drawText(canvas: Canvas, aod: Boolean) {
        textPaint.typeface = typeface()
        textPaint.textSize = textSize()
        textPaint.shader = null
        textPaint.maskFilter = null
        val ls = lines()
        val pad = 8 * density
        // Fit the width: a wide time ("09:39") must never be clipped by the clock area.
        var widest = 0f
        for (l in ls) widest = max(widest, textPaint.measureText(l))
        val room = width - 2 * pad
        if (widest > room && room > 0f) textPaint.textSize = textPaint.textSize * room / widest
        val fm = textPaint.fontMetrics
        val lineH = fm.descent - fm.ascent
        val totalH = lineH * ls.size
        // The large clock sits at the top of its area with the date above it (iOS / One UI);
        // the small clock stays centred in its row.
        var y =
            if (large) pad + dateBlock() - fm.ascent - fm.descent * 0.2f
            else (height - totalH) / 2f - fm.ascent
        if (large) {
            drawDate(canvas, aod, width / 2f, pad + dateSize())
            drawCharge(canvas, aod, width / 2f,
                y + (ls.size - 1) * lineH + fm.descent + dateSize() * 1.5f)
        }
        val color = baseColor()
        val alpha = (255 * alphaPct / 100f).toInt()
        if (!aod && style == LoxyClockStyle.GLASS && glass) {
            val xs = FloatArray(ls.size)
            val ys = FloatArray(ls.size)
            var yy = y
            for (i in ls.indices) {
                val tw = textPaint.measureText(ls[i])
                xs[i] = if (position == "left") pad else (width - tw) / 2f
                ys[i] = yy
                yy += lineH
            }
            // Real glass (refracting the wallpaper) with depth; the gradient below is the
            // fallback until the wallpaper is loaded.
            if (numerals.draw(canvas, ls, xs, ys, textPaint, alpha / 255f, color)) return
        }
        for (l in ls) {
            val tw = textPaint.measureText(l)
            val x = if (position == "left") pad else (width - tw) / 2f
            if (aod) {
                // AOD: the same clock, solid and dimmed, in the same place as on the lock screen,
                // so waking up only brightens it (iOS). No outlines: the variable font's
                // overlapping contours show through a stroke.
                val a = if (aodStyle == "black") 170 else 215
                val c = if (style == LoxyClockStyle.GLASS) Color.rgb(240, 240, 245) else color
                textPaint.color = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawText(l, x, y, textPaint)
            } else if (style == LoxyClockStyle.GLASS && glass) {
                // Liquid glass numerals: translucent vertical gradient body,
                // bright specular rim and a soft tinted refraction glow.
                glowPaint.color = Color.argb((alpha * 0.35f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
                glowPaint.maskFilter = BlurMaskFilter(6 * density, BlurMaskFilter.Blur.NORMAL)
                glowPaint.textSize = textPaint.textSize
                glowPaint.typeface = textPaint.typeface
                canvas.drawText(l, x, y, glowPaint)
                textPaint.shader = LinearGradient(0f, y + fm.ascent, 0f, y + fm.descent,
                    Color.argb(alpha, 255, 255, 255), Color.argb((alpha * 0.35f).toInt(), 255, 255, 255),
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
                    canvas.drawText(l, x, y, glowPaint)
                }
                canvas.drawText(l, x, y, textPaint)
            }
            y += lineH
        }
    }

    // ------------------------------------------------------------------ dot matrix
    private fun dotWidth(t: String, size: Float): Float {
        val cell = size / 7f
        return t.sumOf { (if (it == ':') 2 else 6).toInt() }.toFloat() * cell
    }

    private fun drawDots(canvas: Canvas, aod: Boolean) {
        val size = textSize()
        val cell = size / 7f
        val r = cell * 0.36f
        var x = if (position == "left") 8 * density else (width - dotWidth(time, size)) / 2f
        val top = (height - size) / 2f
        val color = baseColor()
        dotPaint.color = if (aod) Color.argb(170, 235, 235, 240)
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
        val frame = ledFrames[(ledTick % ledFrames.size).toInt()]
        val side = min(width, height).toFloat()
        val cell = side / ledSize
        val left = (width - side) / 2f
        val top = (height - side) / 2f
        val radius = cell * 0.4f
        for (i in 0 until ledSize * ledSize) {
            val on = frame[i]
            var a = if (on) 235 else 22
            if (on && ledFlicker) {
                // Occasional "power glitch" flicker of single LEDs.
                val h = ((ledTick * 31L + i * 17L) xor (i * 7919L)) % 97L
                if (h == 3L || h == 41L) a = 70
            }
            dotPaint.color = Color.argb(a, 240, 240, 245)
            val cx = left + (i % ledSize) * cell + cell / 2
            val cy = top + (i / ledSize) * cell + cell / 2
            canvas.drawCircle(cx, cy, radius, dotPaint)
        }
    }

    companion object {
        private val WATCHED = listOf(
            LoxyKeys.CLOCK_GLASS, LoxyKeys.CLOCK_ALPHA, LoxyKeys.CLOCK_WEIGHT, LoxyKeys.CLOCK_COLOR,
            LoxyKeys.CLOCK_SIZE, LoxyKeys.CLOCK_POSITION, LoxyKeys.AOD_STYLE, LoxyKeys.LED_MATRIX_SIZE,
            LoxyKeys.LED_MATRIX_FPS, LoxyKeys.LED_MATRIX_FLICKER, LoxyKeys.LED_MATRIX_FRAMES,
        )
    }
}
