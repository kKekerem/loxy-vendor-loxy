package com.cove.bridge.pc

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.ReceivedPcFile
import com.cove.bridge.near.NearException
import com.cove.bridge.near.NearItem
import com.cove.bridge.near.NearLink
import com.cove.bridge.near.NearName
import com.cove.bridge.near.NearPhone
import com.cove.bridge.near.NearPipe
import com.cove.bridge.near.NearStore
import com.cove.bridge.near.NearWords.pack
import com.cove.bridge.near.NearWords.text
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong

/** What became of a pairing: the computer's name, or why there is none ([NearException.reason]). */
class PcPaired(val name: String?, val reason: String? = null)

/** This phone's links to the computer: one that stays, for messages, mouse and keyboard, and one more per file. */
class PcClient(private val context: Context, private val prefs: CovePrefs) {
    interface Listener {
        fun onOpen(peer: PcPeer)
        fun onMessage(type: String, payload: JSONObject)
        fun onHand(frame: ByteArray)
        /** The [NearException.reason]; null when this phone closed the link. */
        fun onClosed(reason: String?)
    }

    private class Out(val kind: Int, val data: ByteArray)

    private val self = NearPhone.of(context)
    private val resolver = context.contentResolver
    @Volatile
    private var talk: Talk? = null
    @Volatile
    private var pairing: PcCall? = null

    val isConnected: Boolean get() = talk?.open == true

    // ---- pairing

    /**
     * Asks the computer at [host] to pair. [onCode] shows the number that both screens must show, and answers whether the user
     * found them the same. Both may take long: call this on a thread that may wait.
     */
    fun pair(host: String, port: Int, onCode: (String) -> Boolean): PcPaired =
        try {
            call(host, port, PcWords.FOR_PAIR, null, ASK_MS).use { c ->
                pairing = c
                if (!onCode(c.code)) {
                    c.stop(NearException.CANCELLED)
                    throw NearException(NearException.CANCELLED)
                }
                c.link.send(PcWords.AGREE)
                c.hear(PcWords.AGREE)
                prefs.pair(c.peer, host, port)
                PcPaired(c.peer.name)
            }
        } catch (e: NearException) {
            Log.i(TAG, "pairing ended: ${e.reason} ${e.message}")
            PcPaired(null, e.reason)
        } finally {
            pairing = null
        }

    /** The user left the page while the computer was still asking. */
    fun stopPairing() {
        val p = pairing ?: return
        Thread { p.stop(NearException.CANCELLED) }.start()
    }

    // ---- the link that stays

    fun connect(host: String, port: Int, listener: Listener) {
        disconnect()
        Talk(host, port, listener).also { talk = it }.start()
    }

    fun disconnect() {
        talk?.end()
        talk = null
    }

    fun send(type: String, payload: JSONObject): Boolean = talk?.send(PcWords.TALK, say(type, payload)) == true

    fun hand(frame: ByteArray): Boolean = talk?.send(PcWords.HAND, frame) == true

    /** With the screen off the computer asks less often whether the phone is still there: every answer wakes the phone. */
    fun rest(asleep: Boolean) {
        talk?.rest(asleep)
    }

    private fun say(type: String, payload: JSONObject) =
        JSONObject().put("type", type).put("payload", payload).toString().toByteArray()

    private inner class Talk(private val host: String, private val port: Int, private val listener: Listener) {
        private val queue = LinkedBlockingQueue<Out>()
        private val waiting = AtomicLong()
        @Volatile
        var open = false
            private set
        @Volatile
        private var ended = false
        @Volatile
        private var call: PcCall? = null
        @Volatile
        private var socket: Socket? = null

        fun start() = Thread(::read, "cove-pc-in").start()

        fun send(kind: Int, data: ByteArray): Boolean {
            if (!open || data.size > NearLink.MAX_DATA) return false
            // a computer that stopped reading would let this grow without end
            if (waiting.addAndGet(data.size.toLong()) > MAX_WAITING) {
                call?.close()
                return false
            }
            queue.add(Out(kind, data))
            return true
        }

        fun rest(asleep: Boolean) {
            // the new patience counts from the next word on; the computer answers this one at once
            runCatching { socket?.soTimeout = if (asleep) ASLEEP_MS else AWAKE_MS }
            send(PcWords.TALK, say("sleep", JSONObject().put("asleep", asleep)))
        }

        fun end() {
            ended = true
            // not on this thread: it may be the main one, and closing a socket touches the network
            Thread { call?.close() ?: runCatching { socket?.close() } }.start()
        }

        private fun write() {
            try {
                while (true) {
                    val o = queue.take()
                    if (o.kind == PcWords.STOP) return
                    waiting.addAndGet(-o.data.size.toLong())
                    call?.link?.send(o.kind, o.data) ?: return
                }
            } catch (e: IOException) {
                call?.close()
            }
        }

        private fun read() {
            var why: String? = null
            try {
                val c = call(host, port, PcWords.FOR_TALK, prefs.pcKey, AWAKE_MS) { socket = it }
                call = c
                if (ended) return
                open = true
                Thread(::write, "cove-pc-out").start()
                listener.onOpen(c.peer)
                while (true) {
                    val f = c.hear(PcWords.TALK, PcWords.HAND)
                    if (f.kind == PcWords.HAND) {
                        listener.onHand(f.bytes.copyOfRange(f.offset, f.offset + f.size))
                        continue
                    }
                    try {
                        val o = JSONObject(String(f.bytes, f.offset, f.size))
                        val type = o.optString("type")
                        if (type.isNotEmpty()) listener.onMessage(type, o.optJSONObject("payload") ?: JSONObject())
                    } catch (e: JSONException) {
                        Log.w(TAG, "a word that is none", e)
                    }
                }
            } catch (e: NearException) {
                why = e.reason
                Log.i(TAG, "link ended: ${e.reason} ${e.message}")
                // only the computer that has proven itself gets to say this
                if (e.reason == NearException.UNKNOWN) prefs.clearPairing()
            } finally {
                open = false
                queue.add(Out(PcWords.STOP, ByteArray(0)))
                call?.close()
                if (talk === this) talk = null
                listener.onClosed(if (ended) null else why)
            }
        }
    }

    // ---- files

    /** One file to the computer. Throws a [NearException]; [onProgress] may throw to stop it. */
    fun put(host: String, port: Int, uri: Uri, batch: String, index: Int, count: Int, onProgress: (Long, Long) -> Unit) {
        val item = describe(uri)
        val input = try {
            resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        } catch (e: Exception) {
            throw NearException(NearException.FILE, "read", e)
        }
        input.use {
            call(host, port, PcWords.FOR_FILE, prefs.pcKey, FILE_MS).use { c ->
                c.link.send(PcWords.PUT, pack {
                    text(UUID.randomUUID().toString().replace("-", ""))
                    text(batch)
                    writeInt(index)
                    writeInt(count)
                    text(item.name)
                    text(item.mime)
                    writeLong(item.size)
                })
                c.welcome()
                val buffer = ByteArray(PIECE)
                var sent = 0L
                while (true) {
                    val n = try {
                        input.read(buffer)
                    } catch (e: IOException) {
                        c.stop(NearException.FILE)
                        throw NearException(NearException.FILE, "read", e)
                    }
                    if (n < 0) break
                    c.link.send(PcWords.DATA, buffer, 0, n)
                    sent += n
                    onProgress(sent, item.size)
                }
                c.link.send(PcWords.END)
                c.hear(PcWords.AGREE)
            }
        }
    }

    /** The file that the computer offers under [id]. */
    fun get(host: String, port: Int, id: String, name: String, mime: String, onProgress: (Long, Long) -> Unit): ReceivedPcFile {
        val store = NearStore(context)
        try {
            call(host, port, PcWords.FOR_FILE, prefs.pcKey, FILE_MS).use { c ->
                c.link.send(PcWords.GET, pack { text(id) })
                val size = c.welcome()
                if (!store.hasRoom(size)) {
                    c.stop(NearException.FULL)
                    throw NearException(NearException.FULL)
                }
                var got = 0L
                here(c) { store.open(0, NearItem(NearName.safe(name), mime, size)) }.use { stream ->
                    while (true) {
                        val f = c.hear(PcWords.DATA, PcWords.END)
                        if (f.kind == PcWords.END) break
                        here(c) { stream.write(f.bytes, f.offset, f.size) }
                        got += f.size
                        onProgress(got, size)
                    }
                    here(c) { stream.flush() }
                }
                if (got != size) throw NearException(NearException.BROKEN, "$got of $size")
                here(c) { store.finish(0) }
                c.link.send(PcWords.AGREE)
                val s = store.saved.single()
                return ReceivedPcFile(id, s.name, s.mime, got, s.uri)
            }
        } catch (e: IOException) {
            throw e as? NearException ?: NearException(NearException.FILE, "write", e)
        } finally {
            store.discard()
        }
    }

    /** The link that carries the screen; throws when the computer does not want it any more. */
    internal fun screen(host: String, port: Int): PcCall =
        call(host, port, PcWords.FOR_SCREEN, prefs.pcKey, SCREEN_MS)

    /** What goes wrong in [block] goes wrong on this phone, and the computer hears of it. */
    private inline fun <T> here(c: PcCall, block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            c.stop(NearException.FILE)
            throw NearException(NearException.FILE, "write", e)
        }

    private fun describe(uri: Uri): NearItem {
        var name = uri.lastPathSegment.orEmpty()
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) name = c.getString(0)
            }
        }
        val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1
        return NearItem(NearName.safe(name), resolver.getType(uri) ?: "application/octet-stream", size.coerceAtLeast(-1))
    }

    private fun call(
        host: String, port: Int, purpose: Int, wanted: ByteArray?, silence: Int, onSocket: (Socket) -> Unit = {}
    ): PcCall {
        if (purpose != PcWords.FOR_PAIR && wanted == null) throw NearException(NO_PC)
        val s = Socket()
        onSocket(s)
        try {
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, port), CONNECT_MS)
            s.soTimeout = CONNECT_MS
            val pipe = NearPipe(s.getInputStream().buffered(1 shl 16), s.getOutputStream()) { s.close() }
            val c = PcCall.open(pipe, self, prefs.deviceId, purpose, wanted)
            s.soTimeout = silence
            return c
        } catch (e: IOException) {
            runCatching { s.close() }
            throw e as? NearException ?: NearException(NearException.LOST, "connect", e)
        }
    }

    companion object {
        /** No computer is paired. */
        const val NO_PC = "no_pc"
        private const val TAG = "CovePc"
        private const val CONNECT_MS = 6_000
        /** Two people compare a number and press a button. */
        private const val ASK_MS = 90_000
        /** The computer says something every twenty seconds, and every four minutes to a phone whose screen is off. */
        private const val AWAKE_MS = 65_000
        private const val ASLEEP_MS = 600_000
        private const val FILE_MS = 30_000
        /** While somebody only looks, the computer still says every ten seconds that it is there. */
        private const val SCREEN_MS = 35_000
        private const val PIECE = 256 * 1024
        private const val MAX_WAITING = 24L * 1024 * 1024
    }
}
