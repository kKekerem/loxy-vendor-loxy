package com.cove.bridge.service

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/** The phone is somewhere under a cushion: it rings as an alarm, also when it is silent, until it is found or a minute has gone. */
internal object FindRing {
    private const val LIMIT_MS = 60_000L
    private val main = Handler(Looper.getMainLooper())
    private var ring: Ringtone? = null
    private var shaking: VibratorManager? = null
    private val end = Runnable { stop() }

    fun start(context: Context) = main.post {
        stop()
        val c = context.applicationContext
        ring = RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            isLooping = true
            play()
        }
        shaking = c.getSystemService(VibratorManager::class.java)?.also {
            it.defaultVibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 450, 250, 450, 900), 0), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
            )
        }
        main.postDelayed(end, LIMIT_MS)
    }

    fun stop() {
        main.removeCallbacks(end)
        ring?.stop()
        ring = null
        shaking?.defaultVibrator?.cancel()
        shaking = null
    }
}
