package com.cove.bridge.pc

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.util.Log
import android.view.Display
import android.view.DisplayInfo
import android.view.Surface
import com.cove.bridge.near.NearException
import com.cove.bridge.near.NearWords.pack
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer

/**
 * This phone's screen in a window of the computer (item 289.2). SurfaceFlinger mirrors the display straight into the video
 * encoder; no picture ever passes through this process unencoded. What an app marks as secret stays black, as in a screenshot.
 * The computer's clicks come back over the same link.
 */
internal class PcScreen(context: Context, private val call: PcCall, private val hands: PcHands) : Closeable {
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val touch = PcTouch(context)
    private val thread = HandlerThread("cove-screen-watch").apply { start() }
    private val watch = Handler(thread.looper)
    private val awake = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, "cove:screen").apply { setReferenceCounted(false) }
    private val fast = context.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "cove:screen").apply { setReferenceCounted(false) }

    @Volatile
    private var ended = false
    @Volatile
    private var codec: MediaCodec? = null
    /** The display as it is now; the film starts anew when it turns. */
    @Volatile
    private var shape = look()

    private data class Shape(val wide: Int, val high: Int, val on: Boolean)

    private val screens = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id == Display.DEFAULT_DISPLAY) shape = look()
        }
    }

    private fun look(): Shape {
        val i = DisplayInfo()
        displays.getDisplay(Display.DEFAULT_DISPLAY).getDisplayInfo(i)
        return Shape(i.logicalWidth, i.logicalHeight, Display.isOnState(i.state))
    }

    /** Films until one of the two ends it. [long]: how many pixels the longer side of the picture has in the computer's window. */
    fun run(long: Int) {
        displays.registerDisplayListener(screens, watch)
        awake.acquire()
        fast.acquire()
        val film = Thread({ film(long.coerceIn(480, 2560)) }, "cove-screen").apply { start() }
        try {
            while (true) {
                val f = call.hear(PcWords.HAND)
                val frame = f.bytes.copyOfRange(f.offset, f.offset + f.size)
                when (frame.firstOrNull()?.toInt()) {
                    HandWords.TOUCH, HandWords.SCROLL, HandWords.GO -> touch.take(frame)
                    HandWords.FRESH -> runCatching {
                        codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                    }
                    HandWords.TYPE, HandWords.KEY, HandWords.TEXT -> hands.take(frame)
                }
            }
        } finally {
            close()
            touch.release()
            hands.take(pack { writeByte(HandWords.TYPE); writeBoolean(false) })
            displays.unregisterDisplayListener(screens)
            thread.quitSafely()
            film.join(2_000)
            if (awake.isHeld) awake.release()
            if (fast.isHeld) fast.release()
        }
    }

    override fun close() {
        ended = true
        // not on this thread: it may be the main one, and closing a socket touches the network
        Thread { call.close() }.start()
    }

    private fun film(long: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        var largest = long
        try {
            while (!ended) {
                val s = shape
                if (!s.on) {
                    tell(s, 0, 0)
                    while (!ended && !shape.on) Thread.sleep(80)
                    continue
                }
                try {
                    roll(s, largest)
                } catch (e: MediaCodec.CodecException) {
                    // more than this encoder can do: a smaller picture is still a picture
                    Log.w(TAG, "encoder at $largest", e)
                    largest = SIZES.firstOrNull { it < largest } ?: throw e
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "encoder refuses $largest", e)
                    largest = SIZES.firstOrNull { it < largest } ?: throw e
                }
            }
        } catch (e: IOException) {
            Log.i(TAG, "the film ends: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "no film", e)
            call.stop(NearException.FILE)
        } finally {
            close()
        }
    }

    /** One roll: until the display changes. */
    private fun roll(s: Shape, long: Int) {
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var surface: Surface? = null
        var mirror: VirtualDisplay? = null
        try {
            val can = c.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val (w, h) = fit(s, long, can)
            c.configure(format(w, h, can), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = c.createInputSurface()
            c.start()
            codec = c
            tell(s, w, h)
            mirror = DisplayManager.createVirtualDisplay("Cove", w, h, Display.DEFAULT_DISPLAY, surface)
                ?: throw IOException("no mirror")
            val info = MediaCodec.BufferInfo()
            while (!ended && shape == s) {
                val i = c.dequeueOutputBuffer(info, WAIT_US)
                if (i < 0) continue
                val b = c.getOutputBuffer(i)
                if (b != null && info.size > 0) {
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    val out = ByteArray(HEAD + info.size)
                    ByteBuffer.wrap(out).put(if (config) CONFIG else PICTURE).putLong(info.presentationTimeUs)
                        .put(if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) 1 else 0)
                    b.position(info.offset)
                    b.get(out, HEAD, info.size)
                    c.releaseOutputBuffer(i, false)
                    // a slow network holds this thread, then the encoder, then the mirror: pictures are left out, none is late
                    call.link.send(PcWords.VIDEO, out)
                } else {
                    c.releaseOutputBuffer(i, false)
                }
            }
        } finally {
            codec = null
            runCatching { mirror?.release() }
            runCatching { c.stop() }
            c.release()
            surface?.release()
        }
    }

    private fun tell(s: Shape, w: Int, h: Int) = call.link.send(PcWords.VIDEO, pack {
        write(SHAPE.toInt())
        writeShort(s.wide)
        writeShort(s.high)
        writeShort(w)
        writeShort(h)
        writeBoolean(s.on)
    })

    private fun fit(s: Shape, long: Int, can: CodecCapabilities): Pair<Int, Int> {
        val v = can.videoCapabilities ?: throw IOException("no video encoder")
        val by = minOf(1f, long / maxOf(s.wide, s.high).toFloat())
        fun side(n: Int, align: Int): Int = maxOf(align, Math.round(n * by / align) * align)
        return side(s.wide, maxOf(2, v.widthAlignment)) to side(s.high, maxOf(2, v.heightAlignment))
    }

    private fun format(w: Int, h: Int, can: CodecCapabilities) =
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 60 * 0.11f).toInt().coerceIn(3_000_000, 20_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, 60)
            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, 60f)
            // whole pictures only when asked for: on a link that loses nothing they are waste
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 10)
            // a still screen is sent once more, so that it gets sharp
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger(MediaFormat.KEY_LATENCY, 1)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            if (can.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true) {
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            val high = can.profileLevels.filter { it.profile == CodecProfileLevel.AVCProfileHigh }.maxByOrNull { it.level }
            if (high != null) {
                setInteger(MediaFormat.KEY_PROFILE, high.profile)
                setInteger(MediaFormat.KEY_LEVEL, high.level)
            }
        }

    companion object {
        private const val TAG = "CoveScreen"
        private const val WAIT_US = 60_000L
        private const val HEAD = 1 + 8 + 1
        /** Display w, h, picture w, h (2 each), lit (1). */
        private const val SHAPE: Byte = 0
        /** Both: time in microseconds (8), whole picture (1), H.264 with start codes. */
        private const val CONFIG: Byte = 1
        private const val PICTURE: Byte = 2
        private val SIZES = intArrayOf(1920, 1600, 1280, 1024, 800, 640)
    }
}
