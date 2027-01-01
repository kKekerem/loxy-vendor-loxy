package com.cove.bridge.near

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow

/** The phones around, while the share page is open. */
class NearFinder(context: Context) : Closeable {
    /** [key] stays the same while the phone is there; [known] is set for a device that this phone remembers. */
    class Found internal constructor(val key: String, val name: String, val known: NearKnown?, internal val seen: NearAir.Seen, internal val at: Long)

    private val air = NearAir(context)
    private val phone = NearPhone.of(context)
    private val main = Handler(Looper.getMainLooper())
    private var scan: Closeable? = null
    private val all = LinkedHashMap<String, Found>()
    private val friends = phone.friends

    val found = MutableStateFlow<List<Found>>(emptyList())
    val bluetoothOn: Boolean get() = air.on

    /** False when Bluetooth is off. */
    fun start(): Boolean {
        if (scan == null) {
            scan = air.look { s -> main.post { saw(s) } } ?: return false
            main.postDelayed(sweep, 1000)
        }
        return true
    }

    private fun saw(s: NearAir.Seen) {
        if (scan == null) return
        val friend = friends.firstOrNull { NearSight.isFrom(s.tag, it.sight) }
        // a phone that hides from strangers says no name, and this one is a stranger to it
        val name = friend?.name ?: s.name ?: return
        // the phone's address in the air changes now and then; a remembered one is still the same phone
        val key = friend?.id ?: s.device.address
        val before = all[key]
        all[key] = Found(key, s.name ?: name, friend, s, SystemClock.elapsedRealtime())
        if (before == null || before.name != all[key]!!.name) publish()
    }

    private val sweep = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (all.values.removeAll { now - it.at > GONE_MS }) publish()
            main.postDelayed(this, 1000)
        }
    }

    private fun publish() {
        found.value = all.values.toList()
    }

    /** The freshest word of the phone [key]. */
    fun latest(key: String): Found? = all[key]

    override fun close() {
        main.removeCallbacks(sweep)
        scan?.close()
        scan = null
    }

    private companion object {
        const val GONE_MS = 8_000L
    }
}
