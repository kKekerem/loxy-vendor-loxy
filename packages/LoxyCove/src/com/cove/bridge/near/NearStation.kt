package com.cove.bridge.near

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.cove.bridge.R
import com.cove.bridge.data.ActiveTransferBanner
import com.cove.bridge.data.CoveStateStore
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow

/** A question to the owner of this phone. */
class NearQuestion(val peer: NearPeer, val offer: NearOffer) {
    private val latch = CountDownLatch(1)
    @Volatile
    var answer: NearReceiver.Answer? = null
        private set

    fun reply(yes: Boolean, remember: Boolean) {
        if (answer != null) return
        answer = NearReceiver.Answer(yes, remember && yes)
        latch.countDown()
    }

    internal fun waited(ms: Long): NearReceiver.Answer? {
        latch.await(ms, TimeUnit.MILLISECONDS)
        return answer
    }
}

/**
 * The receiving half, for as long as Cove runs. The phone can be found only while its screen is on, and only by whom the
 * owner lets find it ([NearVisibility]).
 */
class NearStation(private val context: Context) {
    private val thread = HandlerThread("cove-near").apply { start() }
    private val handler = Handler(thread.looper)
    private val phone = NearPhone.of(context)
    private val air = NearAir(context)
    private val notice = NearNotice(context)
    private val power = context.getSystemService(PowerManager::class.java)
    private var door: NearAir.Door? = null
    private var shown: String? = null
    private val busy = AtomicBoolean()
    private val guests = AtomicInteger()
    /** Whoever was sent away twice does not ring a third time while the phone stays open to everybody. */
    private val refused = HashMap<String, Int>()

    private val settings = object : ContentObserver(handler) {
        override fun onChange(self: Boolean) {
            opened()
            update()
        }
    }
    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == BluetoothAdapter.ACTION_STATE_CHANGED) close()
            update()
        }
    }
    private val tick = Runnable {
        close()
        update()
    }

    fun start() {
        notice.channels()
        val r = context.contentResolver
        r.registerContentObserver(Settings.Secure.getUriFor(NearVisibility.SETTING), false, settings)
        context.registerReceiver(events, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }, null, handler, Context.RECEIVER_EXPORTED)
        here = this
        handler.post {
            // the ten minutes ran out while Cove was not running
            if (Settings.Secure.getString(r, NearVisibility.SETTING) == NearVisibility.EVERYBODY.key && NearVisibility.leftMs(context) <= 0) {
                NearVisibility.set(context, NearVisibility.KNOWN)
            }
            update()
        }
    }

    fun stop() {
        here = null
        context.contentResolver.unregisterContentObserver(settings)
        runCatching { context.unregisterReceiver(events) }
        session?.cancel()
        handler.post {
            close()
            thread.quitSafely()
        }
    }

    /** Settings writes only the choice; the ten minutes start here. */
    private fun opened() {
        val chosen = Settings.Secure.getString(context.contentResolver, NearVisibility.SETTING)
        if (chosen == NearVisibility.EVERYBODY.key && NearVisibility.leftMs(context) <= 0) {
            refused.clear()
            NearVisibility.set(context, NearVisibility.EVERYBODY)
        }
    }

    private fun update() {
        handler.removeCallbacks(tick)
        val v = NearVisibility.of(context)
        // with nobody to recognise it, a hidden phone would only use the battery
        val open = air.on && power.isInteractive && (v == NearVisibility.EVERYBODY || (v == NearVisibility.KNOWN && phone.friends.isNotEmpty()))
        val name = if (v == NearVisibility.EVERYBODY) phone.name else null
        if (!open || (door != null && shown != name)) close()
        if (open && door == null) {
            try {
                val d = air.Door(phone.sight, name)
                door = d
                shown = name
                Thread({ welcome(d) }, "cove-near-door").start()
            } catch (e: IOException) {
                Log.w(TAG, "door", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "door", e)
            }
        }
        val left = NearVisibility.leftMs(context)
        if (v == NearVisibility.EVERYBODY) {
            handler.postDelayed({
                if (NearVisibility.leftMs(context) <= 0) NearVisibility.set(context, NearVisibility.KNOWN)
                update()
            }, left + 500)
        }
        // a new print every quarter of an hour, so that nobody can follow the phone by it
        if (door != null) handler.postDelayed(tick, RENEW_MS)
    }

    private fun close() {
        door?.close()
        door = null
        shown = null
    }

    private fun welcome(d: NearAir.Door) {
        while (true) {
            val pipe = try {
                d.accept()
            } catch (e: IOException) {
                return
            }
            if (guests.incrementAndGet() > 4) {
                guests.decrementAndGet()
                pipe.close()
                continue
            }
            Thread({
                try {
                    if (busy.compareAndSet(false, true)) {
                        try {
                            meet(pipe)
                        } finally {
                            busy.set(false)
                        }
                    } else {
                        turnAway(pipe)
                    }
                } finally {
                    guests.decrementAndGet()
                    handler.post(::update)
                }
            }, "cove-near-meet").start()
        }
    }

    @Volatile
    private var session: NearReceiver? = null

    private fun meet(pipe: NearPipe) {
        val store = NearStore(context)
        val wifi = NearWifi(context)
        val awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cove:near").apply { setReferenceCounted(false) }
        var server: ServerSocket? = null
        var who: NearPeer? = null
        var taken = false
        val desk = object : Everybody() {
            override fun ask(peer: NearPeer, offer: NearOffer, stopped: () -> Boolean): NearReceiver.Answer {
                who = peer
                if (!peer.known && (refused[peer.id] ?: 0) >= 2) return NearReceiver.Answer(false)
                val q = NearQuestion(peer, offer)
                question.value = q
                notice.ask(peer, offer)
                try {
                    var left = THINK_MS
                    while (left > 0 && !stopped()) {
                        q.waited(200)?.let {
                            taken = it.yes
                            if (!it.yes) refused.merge(peer.id, 1, Int::plus)
                            if (it.yes) awake.acquire(60 * 60_000L)
                            return it
                        }
                        left -= 200
                    }
                    return NearReceiver.Answer(false, reason = NearException.TIMEOUT)
                } finally {
                    notice.asked()
                    question.value = null
                }
            }

            override fun hasRoom(bytes: Long) = store.hasRoom(bytes)

            override fun route(session: NearReceiver): NearReceiver.Ways {
                val s = ServerSocket(0, 4).also { server = it }
                Thread({ serve(s, session) }, "cove-near-serve").start()
                return NearReceiver.Ways(wifi.addresses(), s.localPort)
            }

            override fun network() = wifi.open()
            override fun open(index: Int, item: NearItem) = store.open(index, item)
            override fun finish(index: Int, item: NearItem) = store.finish(index)
            override fun discard() = store.discard()

            private var last = 0L
            override fun onProgress(index: Int, received: Long, total: Long) {
                val now = System.nanoTime()
                if (now - last < 100_000_000L) return
                last = now
                val name = who?.name.orEmpty()
                val part = if (total > 0) received.toFloat() / total else 0f
                val text = if (total > 0) "${NearText.size(context, received)} / ${NearText.size(context, total)}" else NearText.size(context, received)
                CoveStateStore.setTransfer(ActiveTransferBanner(name, "down", part, text))
                notice.progress(NearNotice.IN_ID, name, text, if (total > 0) (part * 100).toInt() else -1, NearActions.STOP_IN)
            }
        }
        val s = NearReceiver(phone, pipe, desk)
        session = s
        try {
            val (peer, offer) = s.receive(fastAlready = false)
            offer.text?.takeIf { offer.items.isEmpty() }?.let { copy(it) }
            notice.received(peer, offer, store.saved)
        } catch (e: NearException) {
            Log.i(TAG, "meeting ended: ${e.reason} ${e.message}")
            // what the owner did, or never knew about, needs no message
            if (taken && e.reason != NearException.CANCELLED) {
                val some = store.saved.size
                val text = NearText.reason(context, e.reason)
                notice.failed(who?.name.orEmpty(), if (some == 0) text else context.getString(R.string.near_some_came, some, text))
            }
        } finally {
            session = null
            s.close()
            server?.let { runCatching { it.close() } }
            CoveStateStore.setTransfer(null)
            notice.over(NearNotice.IN_ID)
            if (awake.isHeld) awake.release()
            // taking the network down waits for the system
            Thread({ wifi.close() }, "cove-near-wifi").start()
        }
    }

    /** The files' own sockets: each says first which meeting it belongs to. */
    private fun serve(server: ServerSocket, session: NearReceiver) {
        val open = AtomicInteger()
        while (true) {
            val s = try {
                server.accept()
            } catch (e: IOException) {
                return
            }
            if (open.incrementAndGet() > 4) {
                open.decrementAndGet()
                runCatching { s.close() }
                continue
            }
            Thread({
                try {
                    s.soTimeout = 5000
                    val head = ByteArray(NearSession.TAG_SIZE + 1)
                    NearLink.readFully(s.getInputStream(), head, head.size)
                    if (!session.joined(head.copyOf(NearSession.TAG_SIZE), head.last().toInt(), NearWifi.pipe(s))) s.close()
                } catch (e: IOException) {
                    runCatching { s.close() }
                } finally {
                    open.decrementAndGet()
                }
            }, "cove-near-hello").start()
        }
    }

    /** One meeting at a time; the second sender hears it. */
    private fun turnAway(pipe: NearPipe) {
        val s = NearReceiver(phone, pipe, Everybody())
        runCatching { s.receive(fastAlready = false) }
        s.close()
    }

    private open inner class Everybody : NearReceiver.Desk {
        override val everybody get() = NearVisibility.of(context) == NearVisibility.EVERYBODY
        override fun ask(peer: NearPeer, offer: NearOffer, stopped: () -> Boolean) = NearReceiver.Answer(false, reason = NearException.BUSY)
        override fun hasRoom(bytes: Long) = false
        override fun route(session: NearReceiver): NearReceiver.Ways? = null
        override fun network(): NearDirect? = null
        override fun open(index: Int, item: NearItem): java.io.OutputStream = throw IOException()
        override fun finish(index: Int, item: NearItem) {}
        override fun discard() {}
    }

    private fun copy(text: String) {
        runCatching { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cove", text)) }
    }

    companion object {
        private const val TAG = "CoveNear"
        internal const val THINK_MS = 60_000L
        private const val RENEW_MS = 15 * 60_000L

        @Volatile
        private var here: NearStation? = null

        /** The question that waits for the owner now. */
        val question = MutableStateFlow<NearQuestion?>(null)

        /** The owner stops what is coming in. */
        fun cancel() {
            here?.session?.cancel()
        }

        /** The list of remembered devices has changed. */
        fun refresh() {
            here?.let { it.handler.post(it::update) }
        }
    }
}
