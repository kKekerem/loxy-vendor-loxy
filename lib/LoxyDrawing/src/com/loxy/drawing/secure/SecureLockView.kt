/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.secure

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyHaptics

/**
 * The padlock of Loxy Secure as a view, in the middle of the space it gets. It asks for frames only while it moves.
 *
 * It shuts when it is first seen; touching it is answered with a knock (or, unlocked, with a shake).
 */
class SecureLockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val lock = SecureLock(false)
    private val density = resources.displayMetrics.density
    private var last = 0L
    private var wanted = false
    private var shown = false

    /** Size of the lock in dp. */
    var lockSize = 104f
        set(value) {
            field = value
            requestLayout()
        }

    /** What lies behind it (seen through the keyhole). */
    var ground = LoxyDesign.bg(context)
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        lock.onLanded = { LoxyHaptics.tick(this) }
    }

    fun setLocked(on: Boolean) {
        wanted = on
        if (shown) lock.set(on)
        invalidate()
    }

    /** A protection was switched on ([on]) or off. */
    fun answer(on: Boolean) {
        if (on) lock.confirm() else lock.refuse()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (lockSize * density).toInt()
        setMeasuredDimension(resolveSize(s, widthMeasureSpec), resolveSize(s, heightMeasureSpec))
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else (now - last) / 1e9f
        if (!shown) {
            // seen for the first time: open for a moment, then it shuts
            shown = true
            lock.set(wanted)
        }
        val moving = lock.step(dt)
        last = if (moving) now else 0L
        lock.draw(c, width / 2f, height / 2f, lockSize * density, LoxyDesign.theme(context) != 0, ground, density)
        if (moving) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        last = 0L
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> lock.hold(true)
            MotionEvent.ACTION_UP -> {
                lock.hold(false)
                answer(wanted)
                if (wanted) LoxyHaptics.tick(this) else LoxyHaptics.reject(this)
            }
            MotionEvent.ACTION_CANCEL -> lock.hold(false)
            else -> return true
        }
        invalidate()
        return true
    }
}
