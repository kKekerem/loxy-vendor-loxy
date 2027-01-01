package com.cove.bridge.pc

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.hardware.input.VirtualKeyEvent
import android.hardware.input.VirtualKeyboard
import android.hardware.input.VirtualKeyboardConfig
import android.hardware.input.VirtualMouse
import android.hardware.input.VirtualMouseButtonEvent
import android.hardware.input.VirtualMouseConfig
import android.hardware.input.VirtualMouseRelativeEvent
import android.hardware.input.VirtualMouseScrollEvent
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.DisplayInfo
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.cove.bridge.near.NearWords.text
import java.io.DataInputStream
import java.nio.ByteBuffer

/**
 * The computer's mouse and keyboard on this phone (item 289.2). They are Android's own virtual devices, so the pointer, the
 * scrolling, the shortcuts and the Turkish letters are the ones a mouse and a keyboard on a cable would give. The computer
 * keeps count of where the pointer is and calls it back at the edge; this side only does what it is told.
 */
internal class PcHands(private val context: Context, private val tell: (ByteArray) -> Boolean) {
    private val input = context.getSystemService(InputManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val thread = HandlerThread("cove-hands", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val hands = Handler(thread.looper)
    private val fast = context.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "cove:hands").apply { setReferenceCounted(false) }

    private var mouse: VirtualMouse? = null
    private var keyboard: VirtualKeyboard? = null
    private var language = ""
    private var layout = ""
    private var here = false
    /** The keyboard alone, for the window that shows the screen. */
    private var typing = false
    private val buttons = HashSet<Int>()
    private val keys = LinkedHashSet<Int>()
    private var screen: ByteArray? = null
    private val letters by lazy { KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD) }

    private val screens = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id == Display.DEFAULT_DISPLAY) describe(false)
        }
    }

    /** The computer is there: it learns how large the screen is, now and whenever the phone is turned. */
    fun open() {
        hands.post {
            displays.registerDisplayListener(screens, hands)
            describe(true)
        }
    }

    /** The link is gone: whatever was held down is let go, and the pointer leaves the screen. */
    fun close() {
        hands.post {
            displays.unregisterDisplayListener(screens)
            screen = null
            leave()
            drop()
        }
    }

    fun allowed(): Boolean = Settings.Secure.getInt(context.contentResolver, KEY, 1) != 0

    /** The switch in Settings was moved. */
    fun changed() {
        hands.post {
            if (!allowed()) leave()
            describe(true)
        }
    }

    fun take(frame: ByteArray) {
        val came = SystemClock.uptimeMillis()
        hands.post {
            try {
                act(DataInputStream(frame.inputStream()), came)
            } catch (e: Exception) {
                // a frame that makes no sense, or a device that the system took away
                Log.w(TAG, "hand", e)
                drop()
            }
        }
    }

    private fun act(d: DataInputStream, came: Long) {
        val word = d.readUnsignedByte()
        if (word == HandWords.ENTER) return enter(d.readUnsignedByte(), d.readUnsignedShort() / 65535f, d.text(40), d.text(40))
        if (word == HandWords.LEAVE) return leave()
        if (word == HandWords.TYPE) return type(d)
        if (!here && !(typing && (word == HandWords.KEY || word == HandWords.TEXT))) return
        when (word) {
            HandWords.MOVE -> move(d.readShort().toInt(), d.readShort().toInt())
            HandWords.BUTTON -> button(d.readUnsignedByte(), d.readBoolean())
            HandWords.WHEEL -> wheel(d.readShort() / 120f, d.readShort() / 120f)
            HandWords.KEY -> key(d.readUnsignedShort(), d.readBoolean())
            HandWords.TEXT -> write(d.text(400))
        }
        val late = SystemClock.uptimeMillis() - came
        if (late > 50) Log.i(TAG, "word $word took $late ms")
    }

    private fun enter(side: Int, down: Float, language: String, layout: String) {
        if (!allowed()) {
            tell(byteArrayOf(HandWords.HERE.toByte(), 0))
            return
        }
        if (!power.isInteractive) power.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION, "cove:hands")
        fast.acquire()
        hands.removeCallbacks(forget)
        val m = mouse ?: input.createVirtualMouse(
            VirtualMouseConfig.Builder().setInputDeviceName("Cove Mouse").setVendorId(VENDOR).setProductId(MOUSE)
                .setAssociatedDisplayId(Display.DEFAULT_DISPLAY).build()
        ).also {
            mouse = it
            // the computer has already sped the movement up; one count is one pixel here
            input.setMouseScalingEnabled(false, Display.DEFAULT_DISPLAY)
        }
        speak(language, layout)
        here = true
        // into the corner first: from there the way to the place is known
        val (w, h) = size()
        m.sendRelativeEvent(step(if (side == HandWords.LEFT) -2 * w else 2 * w, -2 * h))
        m.sendRelativeEvent(step(0, (h * down).toInt()))
        tell(byteArrayOf(HandWords.HERE.toByte(), 1))
    }

    private fun speak(language: String, layout: String) {
        if (language == this.language && layout == this.layout) return
        keyboard?.close()
        keyboard = null
        this.language = language
        this.layout = layout
    }

    private fun type(d: DataInputStream) {
        typing = d.readBoolean()
        hands.removeCallbacks(forget)
        if (typing) return speak(d.text(40), d.text(40))
        for (k in keys.toList().asReversed()) key(k, false)
        if (!here) hands.postDelayed(forget, KEEP_MS)
    }

    private fun leave() {
        if (!here) return
        here = false
        for (b in buttons.toList()) button(b, false)
        for (k in keys.toList().asReversed()) key(k, false)
        val (w, h) = size()
        mouse?.sendRelativeEvent(step(2 * w, 2 * h))
        fast.release()
        // the pointer goes at once, the devices a little later: the hand often comes straight back
        if (!typing) hands.postDelayed(forget, KEEP_MS)
    }

    private val forget = Runnable { drop() }

    private fun drop() {
        hands.removeCallbacks(forget)
        here = false
        buttons.clear()
        keys.clear()
        if (fast.isHeld) fast.release()
        runCatching { keyboard?.close() }
        keyboard = null
        if (mouse != null) {
            runCatching { mouse?.close() }
            mouse = null
            runCatching { input.setMouseScalingEnabled(true, Display.DEFAULT_DISPLAY) }
        }
    }

    private fun step(x: Int, y: Int) =
        VirtualMouseRelativeEvent.Builder().setRelativeX(x.toFloat()).setRelativeY(y.toFloat()).build()

    private fun move(x: Int, y: Int) {
        mouse?.sendRelativeEvent(step(x, y))
    }

    private fun button(which: Int, down: Boolean) {
        if (down == (which in buttons)) return
        val code = BUTTONS.getOrNull(which) ?: return
        if (down) buttons += which else buttons -= which
        mouse?.sendButtonEvent(
            VirtualMouseButtonEvent.Builder().setButtonCode(code).setAction(
                if (down) VirtualMouseButtonEvent.ACTION_BUTTON_PRESS else VirtualMouseButtonEvent.ACTION_BUTTON_RELEASE
            ).build()
        )
    }

    /** A device tells at most one notch per event. */
    private fun wheel(x: Float, y: Float) {
        var dx = x
        var dy = y
        repeat(20) {
            if (dx == 0f && dy == 0f) return
            val sx = dx.coerceIn(-1f, 1f)
            val sy = dy.coerceIn(-1f, 1f)
            mouse?.sendScrollEvent(VirtualMouseScrollEvent.Builder().setXAxisMovement(sx).setYAxisMovement(sy).build())
            dx -= sx
            dy -= sy
        }
    }

    private fun key(code: Int, down: Boolean) {
        if (down == (code in keys)) return
        val k = keyboard ?: input.createVirtualKeyboard(
            VirtualKeyboardConfig.Builder().setInputDeviceName("Cove Keyboard").setVendorId(VENDOR).setProductId(KEYBOARD)
                .setAssociatedDisplayId(Display.DEFAULT_DISPLAY)
                .apply {
                    if (language.isNotEmpty()) runCatching { setLanguageTag(language) }
                    if (layout.isNotEmpty()) setLayoutType(layout)
                }.build()
        ).also { keyboard = it }
        if (down) keys += code else keys -= code
        k.sendKeyEvent(
            VirtualKeyEvent.Builder().setKeyCode(code)
                .setAction(if (down) VirtualKeyEvent.ACTION_DOWN else VirtualKeyEvent.ACTION_UP).build()
        )
    }

    /** Letters that sit on no key of this keyboard, like the one left of Z on a European one. */
    private fun write(what: String) {
        for (e in letters.getEvents(what.toCharArray()) ?: return) {
            input.injectInputEvent(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0), InputManager.INJECT_INPUT_EVENT_MODE_ASYNC)
        }
    }

    private fun size(): Pair<Int, Int> {
        val i = DisplayInfo()
        displays.getDisplay(Display.DEFAULT_DISPLAY).getDisplayInfo(i)
        return i.logicalWidth to i.logicalHeight
    }

    private fun describe(always: Boolean) {
        val i = DisplayInfo()
        displays.getDisplay(Display.DEFAULT_DISPLAY).getDisplayInfo(i)
        val now = ByteBuffer.allocate(8).put(HandWords.SCREEN.toByte()).putShort(i.logicalWidth.toShort())
            .putShort(i.logicalHeight.toShort()).putShort(i.physicalXDpi.toInt().toShort()).put(if (allowed()) 1 else 0).array()
        // the display changes with every step of the brightness; only its size matters here
        if (!always && now.contentEquals(screen)) return
        if (tell(now)) screen = now
    }

    companion object {
        /** Settings > Cove. */
        const val KEY = "loxy_cove_el"
        private const val TAG = "CoveHands"
        /** By these the system knows the devices: they come and go without the running app being started anew. */
        private const val VENDOR = 0xC0FE
        private const val MOUSE = 1
        private const val KEYBOARD = 2
        private const val KEEP_MS = 20_000L
        private val BUTTONS = intArrayOf(
            VirtualMouseButtonEvent.BUTTON_PRIMARY, VirtualMouseButtonEvent.BUTTON_SECONDARY, VirtualMouseButtonEvent.BUTTON_TERTIARY,
            VirtualMouseButtonEvent.BUTTON_BACK, VirtualMouseButtonEvent.BUTTON_FORWARD
        )
    }
}
