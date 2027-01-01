/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color as Tone
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import com.android.internal.loxy.LoxyButton
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyEdge
import com.loxy.common.LoxyGlassShape
import com.loxy.common.LoxyHaptics
import com.loxy.common.LoxyRollingText
import com.loxy.common.LoxySpringValue
import com.loxy.common.LoxySprings
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Apple's camera yellow: whatever is chosen or changed by hand. */
internal val YELLOW
    get() = LoxyColors.pick(LoxyColors.YELLOW, true)

/** The red of a recording. */
internal val RED
    get() = LoxyColors.pick(LoxyColors.RED, true)

/** The solid body of a round control that stands on the black screen or on a video (the other camera). */
internal const val BODY = LoxyColors.CELL_DARK

/** The razor-thin lit line inside the edge of what is drawn here, which has the colour [ground]. */
internal fun Modifier.edge(ground: Tone, corner: Dp): Modifier = drawWithContent {
    drawContent()
    LoxyEdge.draw(
        drawContext.canvas.nativeCanvas,
        RectF(0f, 0f, size.width, size.height),
        corner.toPx(),
        ground.toArgb(),
        1f,
        density,
    )
}

/** Things that turn with the phone: a soft spring, a little past the end. */
private val TURN = floatArrayOf(230f, 0.70f)

/**
 * The system's round button (item 263) with a symbol: bare, or on a solid body of the colour [ground] with its edge line.
 * The symbol gives way to the next one on a spring, turns yellow while its setting is on, and turns with the phone so
 * that it is upright however the phone is held.
 */
internal class SymbolButton(context: Context, private val ground: Int = 0) : LoxyButton(context) {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ground }
    private val box = RectF()
    private var symbol: Drawable? = null
    private var leaving: Drawable? = null
    private var symbolRes = 0
    private var active = false
    private var angle = 0f
    private var spins = 0f
    private val on = LoxySpringValue(0f, LoxySprings.BASELINE) { _, _, _ -> invalidate() }
    private val turn = LoxySpringValue(0f, TURN) { _, _, _ -> invalidate() }
    private val change =
        LoxySpringValue(1f, LoxySprings.BASELINE) { _, _, settled ->
            if (settled) leaving = null
            invalidate()
        }

    init {
        setKind(KIND_PLAIN)
        setCircle(true)
    }

    fun show(res: Int) {
        if (res == symbolRes) return
        val moves = symbolRes != 0 && isLaidOut && isShown
        symbolRes = res
        leaving = if (moves) symbol else null
        symbol = context.getDrawable(res)?.mutate()
        change.snapTo(if (moves) 0f else 1f)
        if (moves) change.animateTo(1f)
        invalidate()
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        on.animateTo(if (value) 1f else 0f)
    }

    /** [degrees] keeps counting past 360, so the symbol takes the short way round. */
    fun setAngle(degrees: Float) {
        if (angle == degrees) return
        angle = degrees
        if (isLaidOut) turn.animateTo(angle + spins) else turn.snapTo(angle + spins)
    }

    /** Half a turn: the other camera. */
    fun spin() {
        spins += 180f
        turn.animateTo(angle + spins)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (ground != 0) {
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawOval(box, body)
            LoxyEdge.draw(c, box, height / 2f, ground, 1f, resources.displayMetrics.density)
        }
        val n = c.save()
        c.rotate(turn.value(), width / 2f, height / 2f)
        val t = change.value()
        leaving?.let { draw(c, it, 1f - t) }
        symbol?.let { draw(c, it, if (leaving == null) 1f else t) }
        c.restoreToCount(n)
    }

    private fun draw(c: Canvas, d: Drawable, there: Float) {
        val alpha = there.coerceIn(0f, 1f)
        if (alpha <= 0.01f) return
        val s = 0.55f + 0.45f * there.coerceAtLeast(0f)
        val size = height * SYMBOL
        val px = size.roundToInt()
        d.setBounds(0, 0, px, px)
        d.setTint(LoxyColors.mix(Color.WHITE, YELLOW, on.value().coerceIn(0f, 1f)))
        d.alpha = (255 * alpha).roundToInt()
        val n = c.save()
        c.translate((width - size * s) / 2f, (height - size * s) / 2f)
        c.scale(s, s)
        d.draw(c)
        c.restoreToCount(n)
    }

    override fun onDetachedFromWindow() {
        on.snapTo(if (active) 1f else 0f)
        change.snapTo(1f)
        turn.snapTo(angle + spins)
        super.onDetachedFromWindow()
    }

    private companion object {
        /** The size table: a 44 dp round button carries a 24 dp symbol. */
        const val SYMBOL = 24f / 44f
    }
}

/**
 * The zoom: one glass capsule with the lenses and steps the camera really has. The live value stands in the place of the
 * step it belongs to, in yellow on a light disc that glides from step to step; tapping a step goes there, dragging
 * along the capsule zooms without steps (a tick on each one that is passed).
 */
internal class ZoomBar(context: Context) : View(context) {
    /** Called with the zoom the user wants and whether to glide there (a tap) or be there at once (a drag). */
    var onZoom: ((Float, Boolean) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val text =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            textSize = 15f * resources.displayMetrics.scaledDensity
            fontFeatureSettings = "tnum"
        }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val round = RectF()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val number = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }
    private var stops = floatArrayOf(1f)
    private var most = 1f
    private var zoom = 1f
    private var at = 0
    private var angle = 0f
    private var downX = 0f
    private var downZoom = 1f
    private var dragging = false
    private val pos = LoxySpringValue(0f, floatArrayOf(420f, 0.70f)) { _, _, _ -> invalidate() }
    private val turn = LoxySpringValue(0f, TURN) { _, _, _ -> invalidate() }

    init {
        isClickable = true
        isFocusable = true
        outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    if (v.width > 0 && v.height > 0) o.setRoundRect(0, 0, v.width, v.height, v.height / 2f)
                }
            }
        // it lies on any picture, so the figures need the glass that hides most of what is behind them
        setLoxyGlassKind(LoxyGlassShape.HEAVY)
    }

    fun setStops(value: FloatArray, max: Float) {
        most = max
        if (value.contentEquals(stops)) return
        stops = value
        at = place(zoom)
        pos.snapTo(at.toFloat())
        requestLayout()
        invalidate()
    }

    fun setZoom(value: Float) {
        if (value == zoom) return
        zoom = value
        val p = place(value)
        if (p != at) {
            at = p
            if (dragging) LoxyHaptics.tick(this)
            if (isLaidOut) pos.animateTo(p.toFloat()) else pos.snapTo(p.toFloat())
        }
        contentDescription = context.getString(R.string.zoom, number.format(value))
        invalidate()
    }

    fun setAngle(degrees: Float) {
        if (angle == degrees) return
        angle = degrees
        if (isLaidOut) turn.animateTo(degrees) else turn.snapTo(degrees)
    }

    /** The step [z] belongs to: the last one that is not above it. */
    private fun place(z: Float): Int = stops.indexOfLast { z >= it - 0.04f }.coerceAtLeast(0)

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = (stops.size * STEP_DP + 2 * EDGE_DP) * d
        setMeasuredDimension(resolveSize(w.roundToInt(), wSpec), resolveSize((HEIGHT_DP * d).roundToInt(), hSpec))
    }

    private fun centre(i: Float): Float {
        val x = (EDGE_DP + STEP_DP * (i + 0.5f)) * d
        return if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x else x
    }

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val x0 = centre(pos.value())
        val r = DISC_DP * d
        round.set(x0 - r, cy - r, x0 + r, cy + r)
        c.drawOval(round, disc)
        LoxyEdge.draw(c, round, r, disc.color, 1f, d)
        for (i in stops.indices) {
            val near = (1f - abs(pos.value() - i)).coerceIn(0f, 1f)
            val label = if (i == at) number.format(zoom) + "×" else number.format(stops[i])
            val x = centre(i.toFloat())
            text.color = LoxyColors.mix(Color.WHITE, YELLOW, near)
            val s = 0.93f + 0.07f * near
            val n = c.save()
            c.rotate(turn.value(), x, cy)
            c.scale(s, s, x, cy)
            c.drawText(label, x, cy - (text.ascent() + text.descent()) / 2f, text)
            c.restoreToCount(n)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downZoom = zoom
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.x - downX) > slop) {
                    dragging = true
                    downX = e.x
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    // the same finger travel doubles the picture everywhere on the scale
                    val dir = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
                    val to = exp(ln(downZoom) + dir * (e.x - downX) / (DOUBLE_DP * d) * ln(2f))
                    onZoom?.invoke(to.coerceIn(stops[0], most), false)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    val i = stops.indices.minByOrNull { abs(centre(it.toFloat()) - e.x) } ?: 0
                    LoxyHaptics.tick(this)
                    playSoundEffect(android.view.SoundEffectConstants.CLICK)
                    onZoom?.invoke(stops[i], true)
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        val step =
            when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
                else -> return super.performAccessibilityAction(action, args)
            }
        onZoom?.invoke(stops[(at + step).coerceIn(0, stops.size - 1)], true)
        return true
    }

    override fun onDetachedFromWindow() {
        pos.snapTo(at.toFloat())
        turn.snapTo(angle)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val HEIGHT_DP = 46f
        const val STEP_DP = 44f
        const val EDGE_DP = 4f
        const val DISC_DP = 19f
        const val DOUBLE_DP = 72f
    }
}

/** How long the recording is, from the recorder itself: a red capsule, the figures roll upwards as in the clock. */
internal class RecordTime(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val rolling = LoxyRollingText()
    private val text =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            textSize = 15f * resources.displayMetrics.scaledDensity
            fontFeatureSettings = "tnum"
        }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFF453A.toInt() }
    private val box = RectF()
    private var shown = ""

    fun setSeconds(seconds: Long) {
        val h = seconds / 3600
        val t =
            if (h > 0) "%d:%02d:%02d".format(h, seconds / 60 % 60, seconds % 60)
            else "%02d:%02d".format(seconds / 60, seconds % 60)
        if (t == shown) return
        val grows = t.length != shown.length
        shown = t
        rolling.setText(t, isLaidOut && !grows, System.nanoTime())
        contentDescription = t
        if (grows) requestLayout()
        invalidate()
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = maxOf(text.measureText(shown) + 30 * d, 88 * d)
        setMeasuredDimension(w.roundToInt(), (32 * d).roundToInt())
    }

    override fun onDraw(c: Canvas) {
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        LoxyEdge.body(c, box, height / 2f, body, d)
        val base = height / 2f - (text.ascent() + text.descent()) / 2f
        rolling.draw(c, text, (width - text.measureText(shown)) / 2f, base, System.nanoTime())
        if (rolling.isRolling) postInvalidateOnAnimation()
    }
}

/** The seconds left before the shot, large over the picture; the figure rolls as on the clock. */
internal class CountdownNumber(context: Context) : View(context) {
    private val rolling = LoxyRollingText()
    private val text =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, 500, false)
            textSize = 150f * resources.displayMetrics.density
            fontFeatureSettings = "tnum"
        }
    private val turn = LoxySpringValue(0f, TURN) { v, _, _ -> rotation = v }
    private var shown = ""

    fun setSeconds(seconds: Int) {
        if (seconds <= 0) return // the last figure leaves with the view
        val t = seconds.toString()
        if (t == shown) return
        rolling.setText(t, isShown && shown.isNotEmpty() && t.length == shown.length, System.nanoTime())
        shown = t
        invalidate()
    }

    fun setAngle(degrees: Float) {
        if (isLaidOut) turn.animateTo(degrees) else turn.snapTo(degrees)
    }

    override fun onDraw(c: Canvas) {
        if (shown.isEmpty()) return
        val base = height / 2f - (text.ascent() + text.descent()) / 2f
        rolling.draw(c, text, (width - text.measureText(shown)) / 2f, base, System.nanoTime())
        if (rolling.isRolling) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        turn.stop()
        super.onDetachedFromWindow()
    }
}

/**
 * A control that comes and goes. The glass of the system follows the alpha of the view itself (never that of a Compose
 * layer), so the spring moves the view.
 */
internal class Presence(private val view: View, there: Boolean) {
    private var want = there
    private val spring =
        LoxySpringValue(if (there) 1f else 0f, floatArrayOf(620f, 1f)) { v, _, _ -> apply(v) }

    init {
        apply(spring.value())
    }

    fun set(there: Boolean) {
        if (there == want) return
        want = there
        if (there) view.visibility = View.VISIBLE
        spring.animateTo(if (there) 1f else 0f)
    }

    private fun apply(v: Float) {
        view.alpha = v.coerceIn(0f, 1f)
        view.visibility = if (want || v > 0.01f) View.VISIBLE else View.INVISIBLE
    }
}
