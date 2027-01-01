package com.cove.bridge.pc

import android.app.StatusBarManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.DisplayInfo
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.DataInputStream

/** Clicks in the computer's window as fingers on this screen. Called on the thread that reads the link. */
internal class PcTouch(private val context: Context) {
    private val input = context.getSystemService(InputManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    private class Finger(val id: Int, var x: Float, var y: Float)

    private val fingers = ArrayList<Finger>()
    private var began = 0L

    fun take(frame: ByteArray) {
        val d = DataInputStream(frame.inputStream())
        when (d.readUnsignedByte()) {
            HandWords.TOUCH -> touch(d.readUnsignedByte(), d.readUnsignedByte(), d.readUnsignedShort() / 65535f, d.readUnsignedShort() / 65535f)
            HandWords.SCROLL -> scroll(d.readUnsignedShort() / 65535f, d.readUnsignedShort() / 65535f, d.readShort() / 120f, d.readShort() / 120f)
            HandWords.GO -> go(d.readUnsignedByte())
        }
    }

    private fun size(): Pair<Int, Int> {
        val i = DisplayInfo()
        displays.getDisplay(Display.DEFAULT_DISPLAY).getDisplayInfo(i)
        return i.logicalWidth to i.logicalHeight
    }

    private fun touch(what: Int, id: Int, x: Float, y: Float) {
        val (w, h) = size()
        val px = x * (w - 1)
        val py = y * (h - 1)
        val known = fingers.indexOfFirst { it.id == id }
        when (what) {
            DOWN -> {
                if (known >= 0 || fingers.size >= MOST) return
                fingers += Finger(id, px, py)
                if (fingers.size == 1) began = SystemClock.uptimeMillis()
                send(if (fingers.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, fingers.lastIndex)
            }
            MOVE -> {
                if (known < 0) return
                fingers[known].x = px
                fingers[known].y = py
                send(MotionEvent.ACTION_MOVE, 0)
            }
            UP -> {
                if (known < 0) return
                fingers[known].x = px
                fingers[known].y = py
                send(if (fingers.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, known)
                fingers.removeAt(known)
            }
        }
    }

    /** The window went away with a finger on it. */
    fun release() {
        if (fingers.isEmpty()) return
        send(MotionEvent.ACTION_CANCEL, 0)
        fingers.clear()
    }

    private fun send(action: Int, index: Int) {
        val n = fingers.size
        val who = Array(n) { MotionEvent.PointerProperties().apply { id = fingers[it].id; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val where = Array(n) { MotionEvent.PointerCoords().apply { x = fingers[it].x; y = fingers[it].y; pressure = 1f; size = 1f } }
        inject(
            MotionEvent.obtain(
                began, SystemClock.uptimeMillis(), action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), n, who, where, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0
            )
        )
    }

    private fun scroll(x: Float, y: Float, dx: Float, dy: Float) {
        val (w, h) = size()
        val who = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val where = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x * (w - 1)
            this.y = y * (h - 1)
            setAxisValue(MotionEvent.AXIS_HSCROLL, dx)
            setAxisValue(MotionEvent.AXIS_VSCROLL, dy)
        })
        val now = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, who, where, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0))
    }

    private fun inject(e: MotionEvent) {
        input.injectInputEvent(e, InputManager.INJECT_INPUT_EVENT_MODE_ASYNC)
        e.recycle()
    }

    private fun go(where: Int) {
        when (where) {
            BACK -> key(KeyEvent.KEYCODE_BACK)
            HOME -> key(KeyEvent.KEYCODE_HOME)
            RECENTS -> key(KeyEvent.KEYCODE_APP_SWITCH)
            POWER -> key(if (power.isInteractive) KeyEvent.KEYCODE_SLEEP else KeyEvent.KEYCODE_WAKEUP)
            WAKE -> if (!power.isInteractive) key(KeyEvent.KEYCODE_WAKEUP)
            LOUDER -> key(KeyEvent.KEYCODE_VOLUME_UP)
            QUIETER -> key(KeyEvent.KEYCODE_VOLUME_DOWN)
            NOTICES -> context.getSystemService(StatusBarManager::class.java).expandNotificationsPanel()
        }
    }

    private fun key(code: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            input.injectInputEvent(
                KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD),
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC
            )
        }
    }

    companion object {
        const val DOWN = 0
        const val MOVE = 1
        const val UP = 2
        private const val MOST = 10

        const val BACK = 0
        const val HOME = 1
        const val RECENTS = 2
        const val POWER = 3
        const val WAKE = 4
        const val LOUDER = 5
        const val QUIETER = 6
        const val NOTICES = 7
    }
}
