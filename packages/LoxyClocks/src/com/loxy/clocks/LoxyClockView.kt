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
        reload()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        Choreographer.getInstance().removeFrameCallback(ledCallback)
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
        var h = (fm.descent - fm.ascent) * ls.size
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

    private fun drawText(canvas: Canvas, aod: Boolean) {
        textPaint.typeface = typeface()
        textPaint.textSize = textSize()
        textPaint.shader = null
        textPaint.maskFilter = null
        val ls = lines()
        val fm = textPaint.fontMetrics
        val lineH = fm.descent - fm.ascent
        val totalH = lineH * ls.size
        var y = (height - totalH) / 2f - fm.ascent
        val color = baseColor()
        val alpha = (255 * alphaPct / 100f).toInt()
        if (!aod && style == LoxyClockStyle.GLASS && glass) {
            val xs = FloatArray(ls.size)
            val ys = FloatArray(ls.size)
            var yy = y
            for (i in ls.indices) {
                val tw = textPaint.measureText(ls[i])
                xs[i] = if (position == "left") 8 * density else (width - tw) / 2f
                ys[i] = yy
                yy += lineH
            }
            // Real glass (refracting the wallpaper) with depth; the gradient below is the
            // fallback until the wallpaper is loaded.
            if (numerals.draw(canvas, ls, xs, ys, textPaint, alpha / 255f, color)) return
        }
        for (l in ls) {
            val tw = textPaint.measureText(l)
            val x = if (position == "left") 8 * density else (width - tw) / 2f
            if (aod) {
                // AOD: thin outline only (OLED friendly) or dimmed solid.
                if (aodStyle == "black" || style == LoxyClockStyle.GLASS) {
                    strokePaint.strokeWidth = 1.6f * density
                    strokePaint.color = Color.argb(200, 230, 230, 235)
                    strokePaint.textSize = textPaint.textSize
                    strokePaint.typeface = textPaint.typeface
                    canvas.drawText(l, x, y, strokePaint)
                } else {
                    textPaint.color = Color.argb(150, Color.red(color), Color.green(color), Color.blue(color))
                    canvas.drawText(l, x, y, textPaint)
                }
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
                strokePaint.strokeWidth = 1.4f * density
                strokePaint.textSize = textPaint.textSize
                strokePaint.typeface = textPaint.typeface
                strokePaint.shader = LinearGradient(0f, y + fm.ascent, 0f, y + fm.descent,
                    Color.argb(min(255, alpha + 60), 255, 255, 255), Color.argb(40, 255, 255, 255),
                    Shader.TileMode.CLAMP)
                canvas.drawText(l, x, y, strokePaint)
                strokePaint.shader = null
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
