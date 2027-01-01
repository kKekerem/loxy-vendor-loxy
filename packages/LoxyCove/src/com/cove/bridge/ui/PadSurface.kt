package com.cove.bridge.ui

import android.content.Context
import android.text.InputType
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.OverScroller
import com.cove.bridge.near.NearWords.pack
import com.cove.bridge.near.NearWords.text
import com.cove.bridge.pc.HandWords
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The touchpad of the computer (item 289.2). One finger moves the pointer and taps the left button; tapped twice and held, it
 * drags. Two fingers scroll, tap the right button and zoom. Three fingers switch windows. The phone's keyboard types into the
 * computer: this view takes the letters and keeps none of them.
 */
internal class PadSurface(context: Context, private val say: (ByteArray) -> Unit, private val touched: (Boolean) -> Unit) : View(context) {
    private enum class Mode { WAIT, POINT, DRAG, SCROLL, ZOOM, SWIPE, OVER }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private var mode = Mode.OVER
    /** The most fingers that this touch had. */
    private var fingers = 0
    private var down = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var wentX = 0f
    private var wentY = 0f
    private var span = 0f
    private var restX = 0f
    private var restY = 0f
    private var tapped = 0L
    private var tapX = 0f
    private var tapY = 0f
    private var speed: VelocityTracker? = null

    private val fling = OverScroller(context)
    private var flingX = 0
    private var flingY = 0
    private val roll = Choreographer.FrameCallback { roll() }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    private fun move(x: Float, y: Float) = steps(x * POINT, y * POINT) { a, b -> say(HandWords.MOVE.frame(a, b)) }

    /** The content follows the fingers, as on the phone itself. */
    private fun wheel(x: Float, y: Float) = steps(-x / density * WHEEL, y / density * WHEEL) { a, b -> say(HandWords.WHEEL.frame(a, b)) }

    private inline fun steps(x: Float, y: Float, tell: (Int, Int) -> Unit) {
        restX += x
        restY += y
        val a = restX.roundToInt()
        val b = restY.roundToInt()
        if (a == 0 && b == 0) return
        restX -= a
        restY -= b
        tell(a, b)
    }

    private fun Int.frame(a: Int, b: Int) = pack { writeByte(this@frame); writeShort(a); writeShort(b) }

    fun button(which: Int, down: Boolean) = say(byteArrayOf(HandWords.BUTTON.toByte(), which.toByte(), if (down) 1 else 0))

    fun key(code: Int, down: Boolean) = say(pack { writeByte(HandWords.KEY); writeShort(code); writeBoolean(down) })

    fun press(vararg codes: Int) {
        for (c in codes) key(c, true)
        for (c in codes.reversedArray()) key(c, false)
    }

    private fun click(which: Int) {
        button(which, true)
        button(which, false)
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val t = speed ?: VelocityTracker.obtain().also { speed = it }
        t.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // every sample of the glass, not one per frame: the pointer lives on another screen
                requestUnbufferedDispatch(e)
                fling.abortAnimation()
                fingers = 1
                down = e.eventTime
                wentX = 0f
                wentY = 0f
                restX = 0f
                restY = 0f
                mode = Mode.WAIT
                parent?.requestDisallowInterceptTouchEvent(true)
                touched(true)
                here(e, -1)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                fingers = maxOf(fingers, e.pointerCount)
                // a finger that joins the pointing one means something else: scrolling, zooming
                if (mode == Mode.POINT) mode = Mode.WAIT
                if (mode == Mode.WAIT) {
                    wentX = 0f
                    wentY = 0f
                }
                here(e, -1)
                span = span(e)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == Mode.SCROLL) throwIt(t)
                // the finger that stays is only slower than the other; it does not point
                if (mode != Mode.WAIT && mode != Mode.DRAG) over()
                here(e, e.actionIndex)
            }
            MotionEvent.ACTION_MOVE -> moved(e)
            MotionEvent.ACTION_UP -> {
                if (mode == Mode.WAIT && e.eventTime - down < TAP_MS) tap(e)
                else if (mode == Mode.WAIT && fingers == 1 && second(e)) tap(e)
                over()
                done()
            }
            MotionEvent.ACTION_CANCEL -> {
                over()
                done()
            }
        }
        return true
    }

    private fun done() {
        speed?.recycle()
        speed = null
        touched(false)
    }

    private fun over() {
        if (mode == Mode.DRAG) button(0, false)
        if (mode == Mode.ZOOM) key(VK_CONTROL, false)
        mode = Mode.OVER
    }

    private fun tap(e: MotionEvent) {
        when (fingers) {
            1 -> {
                click(0)
                tapped = e.eventTime
                tapX = e.x
                tapY = e.y
            }
            2 -> click(1)
            3 -> click(2)
        }
    }

    private fun second(e: MotionEvent) = down - tapped < ViewConfiguration.getDoubleTapTimeout() && hypot(e.x - tapX, e.y - tapY) < slop * 6

    /** The middle of the fingers, without the one at [but]. */
    private fun here(e: MotionEvent, but: Int) {
        var x = 0f
        var y = 0f
        var n = 0
        for (i in 0 until e.pointerCount) if (i != but) {
            x += e.getX(i)
            y += e.getY(i)
            n++
        }
        lastX = x / n
        lastY = y / n
    }

    private fun span(e: MotionEvent) = if (e.pointerCount < 2) 0f else hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun moved(e: MotionEvent) {
        val x0 = lastX
        val y0 = lastY
        here(e, -1)
        val dx = lastX - x0
        val dy = lastY - y0
        if (mode == Mode.OVER) return
        if (mode == Mode.WAIT) {
            wentX += dx
            wentY += dy
            val wide = span(e) - span
            val far = hypot(wentX, wentY)
            when {
                e.pointerCount == 1 && fingers == 1 && second(e) && (far > slop / 2 || e.eventTime - down > TAP_MS / 2) -> {
                    mode = Mode.DRAG
                    button(0, true)
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                }
                e.pointerCount == 2 && abs(wide) > slop * 1.5f && abs(wide) > far -> {
                    mode = Mode.ZOOM
                    key(VK_CONTROL, true)
                    span = span(e)
                }
                far < (if (e.pointerCount == 1) slop / 2 else slop) -> return
                e.pointerCount == 1 && fingers == 1 -> mode = Mode.POINT
                e.pointerCount == 2 -> mode = Mode.SCROLL
                e.pointerCount >= 3 -> mode = Mode.SWIPE
                else -> return
            }
            wentX = 0f
            wentY = 0f
        }
        when (mode) {
            Mode.POINT, Mode.DRAG -> move(dx, dy)
            Mode.SCROLL -> wheel(dx, dy)
            Mode.ZOOM -> {
                val now = span(e)
                wheel(0f, now - span)
                span = now
            }
            Mode.SWIPE -> {
                wentX += dx
                wentY += dy
                if (maxOf(abs(wentX), abs(wentY)) < SWIPE_DP * density) return
                when {
                    abs(wentX) > abs(wentY) -> press(VK_MENU, VK_TAB)
                    wentY < 0 -> press(VK_LWIN, VK_TAB)
                    else -> press(VK_LWIN, VK_D)
                }
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                mode = Mode.OVER
            }
            else -> Unit
        }
    }

    private fun throwIt(t: VelocityTracker) {
        t.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
        val vx = t.xVelocity
        val vy = t.yVelocity
        if (hypot(vx, vy) < ViewConfiguration.get(context).scaledMinimumFlingVelocity * 4) return
        flingX = 0
        flingY = 0
        fling.fling(0, 0, vx.toInt(), vy.toInt(), -FAR, FAR, -FAR, FAR)
        Choreographer.getInstance().postFrameCallback(roll)
    }

    private fun roll() {
        if (!isAttachedToWindow || !fling.computeScrollOffset()) return
        wheel((fling.currX - flingX).toFloat(), (fling.currY - flingY).toFloat())
        flingX = fling.currX
        flingY = fling.currY
        Choreographer.getInstance().postFrameCallback(roll)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        over()
        fling.abortAnimation()
        Choreographer.getInstance().removeFrameCallback(roll)
    }

    // ---- the phone's keyboard

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        // no suggestions: the words of the computer are none of the keyboard's business, and it could not see them anyway
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        out.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_ACTION_NONE
        return Letters()
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean = hard(code, e) || super.onKeyDown(code, e)

    /** A key that the keyboard sends as a key, not as a letter. */
    private fun hard(code: Int, e: KeyEvent): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DEL -> press(VK_BACK)
            KeyEvent.KEYCODE_FORWARD_DEL -> press(VK_DELETE)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> press(VK_RETURN)
            KeyEvent.KEYCODE_TAB -> press(VK_TAB)
            KeyEvent.KEYCODE_ESCAPE -> press(VK_ESCAPE)
            KeyEvent.KEYCODE_DPAD_LEFT -> press(VK_LEFT)
            KeyEvent.KEYCODE_DPAD_UP -> press(VK_UP)
            KeyEvent.KEYCODE_DPAD_RIGHT -> press(VK_RIGHT)
            KeyEvent.KEYCODE_DPAD_DOWN -> press(VK_DOWN)
            else -> {
                val c = e.unicodeChar
                if (c == 0 || c and android.view.KeyCharacterMap.COMBINING_ACCENT != 0) return false
                write(String(Character.toChars(c)))
            }
        }
        return true
    }

    /** Set while Ctrl, Alt or the Windows key is held on the screen: then a letter is a key, not writing. */
    var held: () -> Boolean = { false }
    var released: () -> Unit = {}

    private fun write(what: String) {
        if (what.isEmpty()) return
        val c = what.singleOrNull()?.uppercaseChar()
        if (c != null && held() && (c in 'A'..'Z' || c in '0'..'9')) {
            press(c.code)
            released()
            return
        }
        say(pack { writeByte(HandWords.TEXT); text(what) })
    }

    private inner class Letters : BaseInputConnection(this@PadSurface, false) {
        /** What the keyboard still changes: the computer has it already. */
        private var open = ""

        private fun replace(new: String) {
            val same = open.commonPrefixWith(new)
            // never half of a sign that takes two
            val keep = if (same.isNotEmpty() && Character.isHighSurrogate(same.last())) same.length - 1 else same.length
            val gone = open.substring(keep)
            repeat(gone.codePointCount(0, gone.length)) { press(VK_BACK) }
            write(new.substring(keep))
            open = new
        }

        override fun setComposingText(text: CharSequence, at: Int): Boolean = true.also { replace(text.toString()) }

        override fun commitText(text: CharSequence, at: Int): Boolean = true.also {
            replace(text.toString())
            open = ""
        }

        override fun finishComposingText(): Boolean = true.also { open = "" }

        override fun deleteSurroundingText(before: Int, after: Int): Boolean = true.also {
            repeat(before.coerceAtMost(LONGEST)) { press(VK_BACK) }
            repeat(after.coerceAtMost(LONGEST)) { press(VK_DELETE) }
        }

        override fun deleteSurroundingTextInCodePoints(before: Int, after: Int) = deleteSurroundingText(before, after)

        override fun sendKeyEvent(e: KeyEvent): Boolean = true.also { if (e.action == KeyEvent.ACTION_DOWN) hard(e.keyCode, e) }

        override fun performEditorAction(action: Int): Boolean = true.also { press(VK_RETURN) }
    }

    companion object {
        const val VK_BACK = 0x08
        const val VK_TAB = 0x09
        const val VK_RETURN = 0x0D
        const val VK_CONTROL = 0x11
        const val VK_MENU = 0x12
        const val VK_ESCAPE = 0x1B
        const val VK_LEFT = 0x25
        const val VK_UP = 0x26
        const val VK_RIGHT = 0x27
        const val VK_DOWN = 0x28
        const val VK_DELETE = 0x2E
        const val VK_D = 0x44
        const val VK_LWIN = 0x5B

        private const val TAP_MS = 220L
        /** Windows speeds a mouse up by itself. */
        private const val POINT = 1.15f
        /** 120 is one notch; a finger goes 48 dp for it. */
        private const val WHEEL = 2.5f
        private const val SWIPE_DP = 48
        private const val FAR = 1_000_000
        private const val LONGEST = 200
    }
}
