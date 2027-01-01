/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.ai

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.RoundedCorner
import android.view.View

/** The mark of Loxy AI in the middle of its space. It asks for frames only while it moves. */
class AiMarkView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    val mark = AiMark()
    private var last = 0L

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun think(on: Boolean) {
        mark.think(on)
        invalidate()
    }

    fun voice(level: Float) {
        mark.voice(level)
        invalidate()
    }

    fun answer() {
        mark.answer()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val moving = mark.step(if (last == 0L) 0f else (now - last) / 1e9f)
        last = if (moving) now else 0L
        mark.draw(c, width / 2f, height / 2f, minOf(width, height).toFloat())
        if (moving) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        last = 0L
    }
}

/**
 * The light of Loxy AI round the whole screen; it takes no touches. [onGone] is called when it has gone back into the
 * place it came from. Its corners are the screen's own.
 */
class AiLightView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    val light = AiLight()
    var onGone: (() -> Unit)? = null
    private val screen = RectF()
    private val density = resources.displayMetrics.density
    private var last = 0L
    private var was = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun set(on: Boolean) {
        light.set(on)
        invalidate()
    }

    fun voice(level: Float) {
        light.voice(level)
        invalidate()
    }

    fun think(on: Boolean) {
        light.think(on)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val moving = light.step(if (last == 0L) 0f else (now - last) / 1e9f)
        last = if (moving) now else 0L
        screen.set(0f, 0f, width.toFloat(), height.toFloat())
        val corner = rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: (28f * density)
        light.draw(c, screen, corner, density)
        if (moving) {
            was = true
            postInvalidateOnAnimation()
        } else if (was) {
            was = false
            post { onGone?.invoke() }
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent) = false

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        last = 0L
    }
}
