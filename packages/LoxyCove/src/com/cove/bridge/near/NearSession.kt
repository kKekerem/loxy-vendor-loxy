package com.cove.bridge.near

import com.cove.bridge.near.NearWords.blob
import com.cove.bridge.near.NearWords.pack
import com.cove.bridge.near.NearWords.text
import com.cove.bridge.near.NearWords.unpack
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** What both ends share: proving who they are, stopping, and the second link over which the files flow. */
abstract class NearSession internal constructor(protected val self: NearSelf) : Closeable {
    private val links = ArrayList<Closeable>()
    @Volatile
    protected var stopped: NearException? = null
        private set
    @Volatile
    internal var control: NearLink? = null

    /** The user gives up. The other phone is told. */
    fun cancel() = stop(NearException(NearException.CANCELLED), tell = true)

    override fun close() = stop(NearException(NearException.LOST), tell = false)

    internal fun stop(why: NearException, tell: Boolean) {
        val open: List<Closeable>
        synchronized(links) {
            if (stopped != null) return
            stopped = why
            open = links.toList()
            links.clear()
        }
        // the word goes out on its own thread: a link that hangs must not hold up the user
        val c = control
        if (tell && c != null) {
            val t = Thread { runCatching { c.send(NearWords.STOP, pack { text(why.reason) }) } }.apply { isDaemon = true; start() }
            t.join(400)
        }
        open.forEach { runCatching { it.close() } }
    }

    internal fun <T : Closeable> keep(link: T): T {
        synchronized(links) {
            stopped?.let {
                link.close()
                throw it
            }
            links += link
        }
        return link
    }

    internal fun drop(link: Closeable) {
        synchronized(links) { links -= link }
        runCatching { link.close() }
    }

    /** Ends the meeting when [block] takes longer: a Bluetooth channel that says nothing would hold its thread for ever. */
    internal inline fun <T> within(ms: Long, block: () -> T): T {
        val late = clock.schedule({ stop(NearException(NearException.TIMEOUT), tell = true) }, ms, TimeUnit.MILLISECONDS)
        try {
            return block()
        } finally {
            late.cancel(false)
        }
    }

    /**
     * Lets go of [link] when no byte moves for a while: a phone that walks out of reach closes nothing, and a write to it
     * would wait for many minutes.
     */
    internal inline fun <T> watched(link: Closeable, crossinline bytes: () -> Long, block: () -> T): T {
        var last = bytes()
        var still = 0
        val check = clock.scheduleWithFixedDelay({
            val now = bytes()
            still = if (now == last) still + 1 else 0
            last = now
            if (still * CHECK_MS >= STILL_MS) runCatching { link.close() }
        }, CHECK_MS, CHECK_MS, TimeUnit.MILLISECONDS)
        try {
            return block()
        } finally {
            check.cancel(false)
        }
    }

    /** Runs the whole meeting; whatever ends it comes out as one [NearException]. */
    internal fun <T> meeting(block: () -> T): T =
        try {
            block()
        } catch (e: NearException) {
            val first = stopped ?: e
            stop(first, tell = first.reason !in SILENT)
            throw first
        } catch (e: IOException) {
            val first = stopped ?: NearException(NearException.LOST, "io", e)
            stop(first, tell = false)
            throw first
        }

    internal fun sayWho(link: NearLink, met: NearHandshake.Met, role: String, knows: Boolean) {
        link.send(NearWords.WHO, pack {
            text(self.name)
            blob(self.publicKey)
            blob(self.sign(proof(met, role)))
            writeBoolean(knows)
        })
    }

    internal class Who(val id: String, val name: String, val knows: Boolean)

    internal fun hearWho(frame: NearLink.Frame, met: NearHandshake.Met, role: String): Who = unpack(frame) {
        val name = text(400)
        val key = blob(400)
        val signature = blob(400)
        val knows = readBoolean()
        val ok = try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key)))
                update(proof(met, role))
                verify(signature)
            }
        } catch (e: java.security.GeneralSecurityException) {
            false
        }
        if (!ok) throw NearException(NearException.BROKEN, "signature")
        Who(idOf(key), NearName.safe(name).take(40), knows)
    }

    private fun proof(met: NearHandshake.Met, role: String) = "cove-near-id/$role/".toByteArray() + met.keys.transcript

    /** The next word on [link]; STOP comes out as the exception that it carries. */
    internal fun hear(link: NearLink, vararg expected: Int): NearLink.Frame {
        val f = link.receive()
        if (f.kind == NearWords.STOP) throw NearException(unpack(f) { text(40) }, "the other side stopped")
        if (f.kind !in expected) throw NearException(NearException.BROKEN, "word ${f.kind}")
        return f
    }

    companion object {
        internal const val SENDER = "sender"
        internal const val RECEIVER = "receiver"
        /** Reasons that the other side knows already, or cannot be told. */
        private val SILENT = setOf(NearException.LOST, NearException.BROKEN)
        /** For what the other phone does without its owner. */
        internal const val PATIENCE_MS = 25_000L
        /** How long the two may look for a way to each other, at the start and after the fast link was lost. */
        internal const val WAY_MS = 45_000L
        /** For the first words, which need nobody's thumb. */
        internal const val HELLO_MS = 15_000L
        /** The owner of the other phone has a minute; this is a little more. */
        internal const val ANSWER_MS = 75_000L
        internal const val CHECK_MS = 2_000L
        internal const val STILL_MS = 12_000L
        internal const val PULSE_MS = 3_000L
        internal const val HANG_UP_MS = 1_500L

        internal val clock: ScheduledExecutorService =
            Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "cove-near-clock").apply { isDaemon = true } }

        fun idOf(publicKey: ByteArray): String =
            NearCrypto.sha256(publicKey).copyOf(16).joinToString("") { "%02x".format(it) }

        /** The second link's first bytes in the open: which meeting, which attempt. */
        internal const val TAG_SIZE = 16

        internal fun tag(keys: NearKeys) = keys.key("second").copyOf(TAG_SIZE)

        internal fun second(pipe: NearPipe, keys: NearKeys, attempt: Int, sender: Boolean): NearLink {
            val toReceiver = keys.key("${NearHandshake.TO_RECEIVER}/$attempt")
            val toSender = keys.key("${NearHandshake.TO_SENDER}/$attempt")
            return if (sender) NearLink(pipe, toReceiver, toSender) else NearLink(pipe, toSender, toReceiver)
        }

        internal fun sameBytes(a: ByteArray, b: ByteArray) = MessageDigest.isEqual(a, b)
    }
}

/** The sending phone. Call [offer] and then [send], on one thread that may wait. */
class NearSender(self: NearSelf, private val pipe: NearPipe, private val ways: Ways) : NearSession(self) {
    /** How the sending phone reaches the receiving one over Wi-Fi. */
    interface Ways {
        /** True when [NearPipe] is Wi-Fi already, so the files can go over it. */
        val fastAlready: Boolean
        /** A socket to one of [hosts], or null when they cannot be reached from this phone's network. */
        fun local(hosts: List<String>, port: Int): NearPipe?
        /** Joins the receiver's own network and opens a socket to it. */
        fun direct(network: NearDirect, port: Int): NearPipe?
    }

    interface Source {
        fun open(index: Int): InputStream
    }

    interface Watch {
        /** The other phone has proven who it is; its owner is being asked now. */
        fun onAsking(peer: NearPeer) {}
        fun onAccepted() {}
        /** [sent] of [total] bytes (-1: not known) in all; [index] is the file on its way. */
        fun onProgress(index: Int, sent: Long, total: Long) {}
    }

    private lateinit var met: NearHandshake.Met
    private lateinit var theOffer: NearOffer
    private var watch: Watch = object : Watch {}

    /** Offers and waits for the owner of the other phone. Returns when the answer is yes. */
    fun offer(offer: NearOffer, remember: () -> Boolean, watch: Watch): NearPeer = meeting {
        require(offer.items.size <= NearWords.MAX_FILES)
        this.watch = watch
        theOffer = offer
        keep(pipe)
        val who = within(HELLO_MS) {
            met = NearHandshake.asSender(pipe)
            control = met.link
            sayWho(met.link, met, SENDER, knows = false)
            hearWho(hear(met.link, NearWords.WHO), met, RECEIVER)
        }
        val link = met.link
        val known = self.known(who.id) != null
        link.send(NearWords.OFFER, pack {
            writeBoolean(known)
            writeInt(offer.items.size)
            for (i in offer.items) {
                text(NearName.safe(i.name))
                text(i.mime)
                writeLong(i.size)
            }
            writeBoolean(offer.text != null)
            offer.text?.let { text(it) }
        })
        val peer = NearPeer(who.id, who.name, known && who.knows, met.keys.code)
        watch.onAsking(peer)
        // yes, and whether both want to know each other from now on
        val answer = within(ANSWER_MS) { hear(link, NearWords.ANSWER) }
        val theirSight = unpack(answer) { if (readBoolean()) blob(64) else null }
        val mine = remember()
        link.send(NearWords.ANSWER, pack {
            writeBoolean(mine)
            if (mine) blob(self.sight)
        })
        if (mine && theirSight != null) self.remember(NearKnown(who.id, who.name, theirSight))
        watch.onAccepted()
        peer
    }

    fun send(source: Source) = meeting {
        if (theOffer.items.isEmpty()) {
            within(HELLO_MS) { hear(met.link, NearWords.DONE) }
            return@meeting
        }
        val route = unpack(within(PATIENCE_MS) { hear(met.link, NearWords.ROUTE) }) {
            Route(List(readInt().coerceIn(0, 8)) { text(64) }, readInt())
        }
        if (ways.fastAlready) {
            met.link.send(NearWords.ROUTE, byteArrayOf(HERE))
            flow(met.link, source)
            return@meeting
        }
        met.link.send(NearWords.ROUTE, byteArrayOf(SECOND))
        // the first link stays open to the end, for "stop"
        val ears = Thread({ listen() }, "cove-near-ears").apply { isDaemon = true; start() }
        var attempt = 0
        var since = System.nanoTime()
        while (true) {
            stopped?.let { throw it }
            if (allThere) return@meeting
            val pipe = reach(route)
            if (pipe == null) {
                if (waited(since) > WAY_MS) throw NearException(NearException.NO_WAY)
                Thread.sleep(300)
                continue
            }
            keep(pipe)
            val before = moved
            try {
                attempt++
                pipe.output.write(tag(met.keys) + attempt.toByte())
                pipe.output.flush()
                flow(second(pipe, met.keys, attempt, sender = true), source)
                ears.interrupt()
                return@meeting
            } catch (e: IOException) {
                drop(pipe)
                stopped?.let { throw it }
                if (allThere) return@meeting
                if (e is NearException && e.reason != NearException.LOST) throw e
                if (moved > before) since = System.nanoTime()
                if (waited(since) > WAY_MS || attempt >= 100) throw NearException(NearException.LOST, "second link", e)
                Thread.sleep(300)
            }
        }
        @Suppress("UNREACHABLE_CODE") Unit
    }

    @Volatile
    private var moved = 0L
    /** The receiver has said over the first link that everything is there: its word on the second one may have been lost. */
    @Volatile
    private var allThere = false

    /** The receiver's own network, once it has opened one. */
    @Volatile
    private var direct: NearDirect? = null
    private val answered = java.util.concurrent.CountDownLatch(1)
    private var asked = false

    /** A socket to the receiver: in the network that both are in, else in one that it opens for this transfer. */
    private fun reach(route: Route): NearPipe? {
        direct?.let { d -> ways.direct(d, route.port)?.let { return it } }
        ways.local(route.hosts, route.port)?.let { return it }
        if (asked) return null
        asked = true
        try {
            met.link.send(NearWords.ROUTE, byteArrayOf(DIRECT))
        } catch (e: NearException) {
            return null
        }
        // opening it takes the other phone a few seconds
        val since = System.nanoTime()
        while (!answered.await(100, TimeUnit.MILLISECONDS)) {
            stopped?.let { throw it }
            if (waited(since) > PATIENCE_MS) return null
        }
        return ways.direct(direct ?: throw NearException(NearException.NO_WAY), route.port)
    }

    /** What the receiver says over the slow link while the files flow over the fast one. */
    private fun listen() {
        try {
            while (true) {
                val f = hear(met.link, NearWords.DONE, NearWords.ROUTE)
                if (f.kind == NearWords.DONE) {
                    allThere = true
                } else {
                    direct = unpack(f) { if (readBoolean()) NearDirect(text(64), text(64)) else null }
                    answered.countDown()
                }
            }
        } catch (e: NearException) {
            // the slow link may fall while the fast one works; only a word from the other side ends the meeting
            if (e.reason != NearException.LOST) stop(e, tell = false)
        }
    }

    /** From where the receiver says to the end. Its words come in on a second thread, as this one writes. */
    private fun flow(link: NearLink, source: Source) {
        val pulse = Thread({
            try {
                while (true) {
                    Thread.sleep(PULSE_MS)
                    if (!reading) continue
                    link.send(NearWords.PULSE)
                    beats++
                }
            } catch (e: InterruptedException) {
                // the files are through
            } catch (e: NearException) {
                // the thread that sends the files finds out by itself
            }
        }, "cove-near-pulse").apply { isDaemon = true; start() }
        try {
            watched(link, { moved + beats }) { pour(link, source) }
        } finally {
            reading = false
            pulse.interrupt()
        }
    }

    /** The app that owns the file has been asked for the next piece of it. */
    @Volatile
    private var reading = false
    @Volatile
    private var beats = 0L

    private fun pour(link: NearLink, source: Source) {
        var (index, from) = unpack(hear(link, NearWords.NEED)) { readInt() to readLong() }
        if (index < 0 || index > theOffer.items.size || from < 0) throw NearException(NearException.BROKEN, "need")
        val ended = AtomicReference<NearException>()
        val done = java.util.concurrent.CountDownLatch(1)
        val ears = Thread({
            try {
                hear(link, NearWords.DONE)
            } catch (e: NearException) {
                ended.set(e)
            }
            done.countDown()
        }, "cove-near-done").apply { isDaemon = true; start() }
        val items = theOffer.items
        val total = theOffer.totalBytes
        // what went over earlier links counts too
        var before = (0 until index).sumOf { items[it].size.coerceAtLeast(0) }
        val buffer = ByteArray(CHUNK)
        try {
            while (index < items.size) {
                var at = from
                val stream = try {
                    reading = true
                    source.open(index)
                } catch (e: IOException) {
                    throw NearException(NearException.FILE, items[index].name, e)
                }
                stream.use { s ->
                    skip(s, from, index)
                    while (true) {
                        ended.get()?.let { throw it }
                        stopped?.let { throw it }
                        reading = true
                        val n = try {
                            s.read(buffer)
                        } catch (e: IOException) {
                            throw NearException(NearException.FILE, items[index].name, e)
                        }
                        reading = false
                        if (n < 0) break
                        if (n == 0) continue
                        link.send(NearWords.DATA, buffer, 0, n)
                        at += n
                        moved += n
                        watch.onProgress(index, before + at, total)
                    }
                }
                link.send(NearWords.FILE_END, pack { writeLong(at) })
                before += items[index].size.coerceAtLeast(0)
                index++
                from = 0
            }
        } catch (e: NearException) {
            // the reason that the other side gave is the better one
            if (e.reason == NearException.LOST) done.await(300, TimeUnit.MILLISECONDS)
            throw ended.get()?.takeIf { it.reason != NearException.LOST } ?: e
        }
        done.await()
        ears.join()
        ended.get()?.let { throw it }
    }

    private fun skip(s: InputStream, bytes: Long, index: Int) {
        var left = bytes
        val sink = ByteArray(64 * 1024)
        while (left > 0) {
            val n = try {
                s.read(sink, 0, minOf(left, sink.size.toLong()).toInt())
            } catch (e: IOException) {
                -1
            }
            if (n < 0) throw NearException(NearException.FILE, theOffer.items[index].name)
            left -= n
        }
    }

    companion object {
        internal const val HERE: Byte = 1
        internal const val SECOND: Byte = 2
        /** The sender cannot reach the receiver where it is. */
        internal const val DIRECT: Byte = 3
        private const val CHUNK = 128 * 1024

        private fun waited(since: Long) = (System.nanoTime() - since) / 1_000_000
    }
}

/** The receiving phone. Call [receive] on one thread that may wait. */
class NearReceiver(self: NearSelf, private val pipe: NearPipe, private val desk: Desk) : NearSession(self) {
    class Answer(val yes: Boolean, val remember: Boolean = false, val reason: String = NearException.DECLINED)

    /** The Android side of the receiving phone. */
    interface Desk {
        /** Whether somebody that this phone does not remember may ask at all. */
        val everybody: Boolean
        /** Asks the owner, for as long as it takes; [stopped] turns true when the sender gave up. */
        fun ask(peer: NearPeer, offer: NearOffer, stopped: () -> Boolean): Answer
        /** Room for that many bytes. */
        fun hasRoom(bytes: Long): Boolean
        /** Where the sender can reach this phone, null when there is no way. The sockets come to [joined]. */
        fun route(session: NearReceiver): Ways?
        /** Opens a network of its own for the sender, which is not in the same one. Takes seconds; null when it cannot. */
        fun network(): NearDirect?
        fun open(index: Int, item: NearItem): OutputStream
        /** The file is whole. */
        fun finish(index: Int, item: NearItem)
        /** The files that are not whole are thrown away. */
        fun discard()
        fun onProgress(index: Int, received: Long, total: Long) {}
    }

    class Ways(val hosts: List<String>, val port: Int)

    private lateinit var met: NearHandshake.Met
    private val arrivals = LinkedBlockingQueue<NearLink>()
    @Volatile
    private var current: NearLink? = null
    private var lastAttempt = 0
    private var index = 0
    private var at = 0L
    private var file: OutputStream? = null

    /** True when [tag], read off a new socket, belongs to this meeting; the socket is then this session's. */
    fun joined(tag: ByteArray, attempt: Int, pipe: NearPipe): Boolean {
        if (!::met.isInitialized || !sameBytes(tag, tag(met.keys))) return false
        synchronized(arrivals) {
            // an attempt has its own keys, so none may come twice
            if (attempt <= lastAttempt) return false
            lastAttempt = attempt
            keep(pipe)
            // the sender has given up the link before this one, even if this phone has not noticed yet; first, because the
            // new one is the current one as soon as it is in the queue
            current?.close()
            arrivals += second(pipe, met.keys, attempt, sender = false)
        }
        return true
    }

    /** From the first word to the last byte. Returns the offer once everything is here. */
    fun receive(fastAlready: Boolean): Pair<NearPeer, NearOffer> {
        try {
            return meeting { run(fastAlready) }
        } catch (e: NearException) {
            runCatching { file?.close() }
            runCatching { desk.discard() }
            throw e
        }
    }

    private fun run(fastAlready: Boolean): Pair<NearPeer, NearOffer> {
        keep(pipe)
        val hello = within(HELLO_MS) {
            met = NearHandshake.asReceiver(pipe)
            control = met.link
            val who = hearWho(hear(met.link, NearWords.WHO), met, SENDER)
            // a stranger does not even learn this phone's name while it is hidden
            if (self.known(who.id) == null && !desk.everybody) throw NearException(NearException.UNKNOWN)
            sayWho(met.link, met, RECEIVER, self.known(who.id) != null)
            who to hear(met.link, NearWords.OFFER)
        }
        val link = met.link
        val who = hello.first
        val known = self.known(who.id) != null
        val (theyKnow, offer) = unpack(hello.second) {
            val knows = readBoolean()
            val n = readInt()
            if (n < 0 || n > NearWords.MAX_FILES) throw NearException(NearException.BROKEN, "$n files")
            val items = List(n) { NearItem(NearName.safe(text(4000)), mime(text(200)), readLong().coerceAtLeast(-1)) }
            knows to NearOffer(items, if (readBoolean()) text() else null)
        }
        if (offer.items.isEmpty() && offer.text.isNullOrEmpty()) throw NearException(NearException.BROKEN, "empty offer")
        val peer = NearPeer(who.id, who.name, known && theyKnow, met.keys.code)

        val gone = AtomicReference<NearException>()
        val next = AtomicReference<NearLink.Frame>()
        // while the owner thinks, the sender may give up
        val ears = Thread({
            try {
                next.set(hear(link, NearWords.ANSWER))
            } catch (e: NearException) {
                gone.set(e)
            }
        }, "cove-near-ears").apply { isDaemon = true; start() }
        val answer = desk.ask(peer, offer) { gone.get() != null || stopped != null }
        gone.get()?.let { throw it }
        stopped?.let { throw it }
        if (!answer.yes) throw NearException(answer.reason)
        if (!desk.hasRoom(offer.totalBytes)) throw NearException(NearException.FULL)
        link.send(NearWords.ANSWER, pack {
            writeBoolean(answer.remember)
            if (answer.remember) blob(self.sight)
        })
        within(HELLO_MS) { ears.join() }
        gone.get()?.let { throw it }
        val theirSight = unpack(next.get()) { if (readBoolean()) blob(64) else null }
        if (answer.remember && theirSight != null) self.remember(NearKnown(who.id, who.name, theirSight))

        if (offer.items.isEmpty()) {
            link.send(NearWords.DONE)
            hangUp(link)
            return peer to offer
        }
        val ways = (if (fastAlready) Ways(emptyList(), 0) else desk.route(this))
            ?: throw NearException(NearException.NO_WAY)
        link.send(NearWords.ROUTE, pack {
            writeInt(ways.hosts.size)
            ways.hosts.forEach { text(it) }
            writeInt(ways.port)
        })
        val here = unpack(within(HELLO_MS) { hear(link, NearWords.ROUTE) }) { readByte() } == NearSender.HERE
        if (here) {
            flow(link, offer)
            hangUp(link)
            return peer to offer
        }
        val words = Thread({
            try {
                while (true) {
                    if (unpack(hear(link, NearWords.ROUTE)) { readByte() } == NearSender.DIRECT) openNetwork(link)
                }
            } catch (e: NearException) {
                if (e.reason != NearException.LOST) stop(e, tell = false) else slowGone = true
            }
        }, "cove-near-ears").apply { isDaemon = true; start() }
        while (true) {
            stopped?.let { throw it }
            val fast = nextLink()
            if (fast == null) throw NearException(NearException.LOST, "nobody came")
            current = fast
            try {
                if (arrivals.isEmpty()) flow(fast, offer) else throw NearException(NearException.LOST)
                runCatching { link.send(NearWords.DONE) }
                words.join(HANG_UP_MS)
                return peer to offer
            } catch (e: NearException) {
                stopped?.let { throw it }
                if (e.reason != NearException.LOST) {
                    // over the link that works; the slow one may be gone by now
                    runCatching { fast.send(NearWords.STOP, pack { text(e.reason) }) }
                    throw e
                }
                drop(fast)
            }
        }
    }

    /** The sender closes first: a Bluetooth channel that is closed right after the last word may lose it. */
    private fun hangUp(link: NearLink) {
        val late = clock.schedule({ link.close() }, HANG_UP_MS, TimeUnit.MILLISECONDS)
        try {
            while (true) link.receive()
        } catch (e: NearException) {
            late.cancel(false)
        }
    }

    /** The next link of the sender. "Stop" may come over the slow link after the fast one has closed, so this looks up often. */
    private fun nextLink(): NearLink? {
        var left = WAY_MS + 5000
        while (left > 0) {
            arrivals.poll(100, TimeUnit.MILLISECONDS)?.let { return it }
            stopped?.let { throw it }
            // with both links gone the other phone has most likely left
            left -= if (slowGone) 500 else 100
        }
        return null
    }

    @Volatile
    private var slowGone = false

    /** On a thread of its own, so that "stop" is heard meanwhile. */
    private fun openNetwork(link: NearLink) = Thread({
        val n = runCatching { desk.network() }.getOrNull()
        runCatching {
            link.send(NearWords.ROUTE, pack {
                writeBoolean(n != null)
                if (n != null) {
                    text(n.network)
                    text(n.password)
                }
            })
        }
    }, "cove-near-network").apply { isDaemon = true; start() }

    /** Counts whatever arrives, a pulse too. */
    @Volatile
    private var moved = 0L

    private fun flow(link: NearLink, offer: NearOffer) = watched(link, { moved }) { fill(link, offer) }

    private fun fill(link: NearLink, offer: NearOffer) {
        link.send(NearWords.NEED, pack {
            writeInt(index)
            writeLong(at)
        })
        val total = offer.totalBytes
        var before = (0 until index).sumOf { offer.items[it].size.coerceAtLeast(0) }
        while (index < offer.items.size) {
            val item = offer.items[index]
            val f = hear(link, NearWords.DATA, NearWords.FILE_END, NearWords.PULSE)
            if (f.kind == NearWords.PULSE) {
                moved++
                continue
            }
            val out = file ?: writing(item) { desk.open(index, item) }.also { file = it }
            if (f.kind == NearWords.DATA) {
                // more than was offered would fill a phone whose owner said yes to something small
                if (item.size >= 0 && at + f.size > item.size) throw NearException(NearException.BROKEN, "too long")
                writing(item) { out.write(f.bytes, f.offset, f.size) }
                at += f.size
                moved += f.size
                desk.onProgress(index, before + at, total)
            } else {
                val length = unpack(f) { readLong() }
                if (length != at || (item.size >= 0 && at != item.size)) throw NearException(NearException.FILE, item.name)
                writing(item) {
                    out.close()
                    file = null
                    desk.finish(index, item)
                }
                before += item.size.coerceAtLeast(0)
                index++
                at = 0
            }
        }
        link.send(NearWords.DONE)
    }

    private inline fun <T> writing(item: NearItem, block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            throw NearException(if (desk.hasRoom(1 shl 20)) NearException.FILE else NearException.FULL, item.name, e)
        }

    private fun mime(m: String) = m.lowercase().takeIf { MIME.matches(it) } ?: "application/octet-stream"

    companion object {
        private val MIME = Regex("[a-z0-9][a-z0-9.+_-]{0,60}/[a-z0-9*][a-z0-9.+_-]{0,90}")
    }
}
