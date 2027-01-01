package com.cove.bridge.near

import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.provider.OpenableColumns
import android.util.Log
import com.cove.bridge.R
import com.cove.bridge.data.ActiveTransferBanner
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.service.CoveBridgeService
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking

/** What is on its way out, for the share page. */
data class NearOut(
    val key: String,
    val name: String,
    val step: Step,
    val code: String? = null,
    val sent: Long = 0,
    val total: Long = -1,
    val reason: String? = null,
    /** How far, in words, when the numbers are not bytes. */
    val said: String? = null,
) {
    enum class Step { CONNECTING, ASKING, SENDING, DONE, FAILED }

    val over: Boolean get() = step == Step.DONE || step == Step.FAILED
    val part: Float get() = if (step == Step.DONE) 1f else if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/**
 * Sends on while the share page is gone. The other app's permission to read its files is bound to the page that got them;
 * started with the files in the intent, this service holds it until it is through.
 */
class NearSendService : Service() {
    private lateinit var notice: NearNotice
    private var session: NearSender? = null
    @Volatile
    private var given = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notice = NearNotice(this).apply { channels() }
        here = this
    }

    override fun onDestroy() {
        if (here === this) here = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val job = next.also { next = null }
        startForeground(
            NearNotice.OUT_ID, notice.flow(job?.name ?: getString(R.string.app_name), "", -1, NearActions.STOP_OUT),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        )
        // started again after Cove was killed half way: the other phone has given up long ago
        if (job == null || intent == null || flags and START_FLAG_REDELIVERY != 0) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val uris = intent.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        given = false
        Thread({
            try {
                if (job.phone != null) toPhone(job.phone, uris, text) else toPc(job.name, uris, text)
            } finally {
                CoveStateStore.setTransfer(null)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }, "cove-near-send").start()
        // keeps the permission until stopSelf
        return START_REDELIVER_INTENT
    }

    private fun toPhone(target: NearFinder.Found, uris: List<Uri>, text: String?) {
        val awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cove:near-out")
        awake.acquire(60 * 60_000L)
        val wifi = NearWifi(this)
        try {
            val offer = if (uris.isEmpty()) NearOffer(emptyList(), text) else NearOffer(uris.take(NearWords.MAX_FILES).map(::describe))
            out.update { it?.copy(total = offer.totalBytes) }
            if (given) throw NearException(NearException.CANCELLED)
            val pipe = connect(target)
            val s = NearSender(NearPhone.of(this), pipe, object : NearSender.Ways {
                override val fastAlready = false
                override fun local(hosts: List<String>, port: Int): NearPipe? = hosts.firstNotNullOfOrNull { wifi.socket(it, port, 1500) }
                override fun direct(network: NearDirect, port: Int): NearPipe? = wifi.join(network)?.let { wifi.socket(it, port, 5000) }
            })
            session = s
            if (given) s.cancel()
            try {
                s.offer(offer, { remember }, object : NearSender.Watch {
                    override fun onAsking(peer: NearPeer) = out.update {
                        it?.copy(step = NearOut.Step.ASKING, name = peer.name, code = if (peer.known) null else peer.code)
                    }

                    override fun onAccepted() = out.update { it?.copy(step = NearOut.Step.SENDING) }

                    private var last = 0L
                    override fun onProgress(index: Int, sent: Long, total: Long) {
                        val now = System.nanoTime()
                        if (now - last < 50_000_000L && sent != total) return
                        last = now
                        out.update { it?.copy(sent = sent, total = total) }
                        val name = out.value?.name.orEmpty()
                        val part = if (total > 0) sent.toFloat() / total else 0f
                        val said = if (total > 0) "${NearText.size(this@NearSendService, sent)} / ${NearText.size(this@NearSendService, total)}"
                        else NearText.size(this@NearSendService, sent)
                        CoveStateStore.setTransfer(ActiveTransferBanner(name, "up", part, said))
                        notice.progress(NearNotice.OUT_ID, name, said, if (total > 0) (part * 100).toInt() else -1, NearActions.STOP_OUT)
                    }
                })
                s.send(object : NearSender.Source {
                    override fun open(index: Int): InputStream = read(uris[index])
                })
            } finally {
                session = null
                s.close()
            }
            out.update { it?.copy(step = NearOut.Step.DONE) }
            NearStation.refresh()
        } catch (e: NearException) {
            Log.i(TAG, "sending ended: ${e.reason} ${e.message}")
            ended(target.name, e.reason)
        } finally {
            if (awake.isHeld) awake.release()
            wifi.close()
        }
    }

    private fun ended(name: String, reason: String) {
        // stopped on this phone: nothing to say
        out.update { if (given) null else it?.copy(step = NearOut.Step.FAILED, reason = reason) }
        if (!given && !watched) notice.failed(name, NearText.reason(this, reason))
    }

    /** The computer, over the link that Cove holds with it. */
    private fun toPc(name: String, uris: List<Uri>, text: String?) {
        var bridge = CoveBridgeService.activeInstance
        // Cove may have been started by this very share, and its link needs a moment
        var tries = 0
        while ((bridge == null || !bridge.client.isConnected) && tries++ < 40 && !given) {
            Thread.sleep(200)
            bridge = CoveBridgeService.activeInstance
        }
        if (given || bridge == null || !bridge.client.isConnected) {
            ended(name, PC_AWAY)
            return
        }
        out.update { it?.copy(step = NearOut.Step.SENDING) }
        try {
            if (uris.isNotEmpty()) runBlocking {
                bridge.uploadFilesToPc(uris) { said, part ->
                    if (given) throw NearException(NearException.CANCELLED)
                    // the bridge counts one file at a time and says so in words
                    out.update { it?.copy(sent = (part * 1000).toLong(), total = 1000, said = said) }
                }
            } else if (!bridge.sendClipboardText(text.orEmpty())) {
                throw NearException(NearException.LOST)
            }
            out.update { it?.copy(step = NearOut.Step.DONE) }
        } catch (e: NearException) {
            ended(name, e.reason)
        }
    }

    /** Bluetooth often needs a second try, above all right after the phone was found. */
    private fun connect(target: NearFinder.Found): NearPipe {
        val air = NearAir(this)
        repeat(3) {
            if (given) throw NearException(NearException.CANCELLED)
            val now = finder?.latest(target.key) ?: target
            try {
                return air.connect(now.seen.device, now.seen.channel)
            } catch (e: NearException) {
                Log.i(TAG, "try ${it + 1}", e)
            }
            Thread.sleep(400)
        }
        throw NearException(NearException.LOST, "bluetooth")
    }

    private fun describe(uri: Uri): NearItem {
        var name = uri.lastPathSegment.orEmpty()
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) name = c.getString(0)
            }
        }
        // the open file knows its size; the number that an app writes next to it is often wrong
        val size = runCatching { contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1
        return NearItem(NearName.safe(name), contentResolver.getType(uri) ?: "application/octet-stream", size.coerceAtLeast(-1))
    }

    private fun read(uri: Uri): InputStream =
        try {
            contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        } catch (e: RuntimeException) {
            throw IOException(e)
        }

    private class Job(val key: String, val name: String, val phone: NearFinder.Found?)

    companion object {
        private const val TAG = "CoveNear"

        /** The one transfer that is on its way, or the last one while the share page still shows it. */
        val out = MutableStateFlow<NearOut?>(null)
        /** The switch on the share page: remember the other phone. */
        @Volatile
        var remember = false
        /** The share page is there to say how it went. */
        @Volatile
        var watched = false
        @Volatile
        var finder: NearFinder? = null

        @Volatile
        private var next: Job? = null
        @Volatile
        private var here: NearSendService? = null

        /** The key of the own computer among the devices. */
        const val PC = "pc"
        const val PC_AWAY = "pc_away"

        val busy: Boolean get() = out.value?.over == false

        fun send(context: Context, target: NearFinder.Found, uris: List<Uri>, text: String?) {
            begin(context, Job(target.key, target.name, target), uris, text)
        }

        fun sendToPc(context: Context, name: String, uris: List<Uri>, text: String?) = begin(context, Job(PC, name, null), uris, text)

        private fun begin(context: Context, job: Job, uris: List<Uri>, text: String?) {
            if (busy) return
            remember = false
            next = job
            out.value = NearOut(job.key, job.name, NearOut.Step.CONNECTING)
            val i = Intent(context, NearSendService::class.java)
            if (uris.isEmpty()) {
                i.putExtra(Intent.EXTRA_TEXT, text)
            } else {
                i.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startForegroundService(i)
        }

        fun cancel() {
            val s = here ?: return
            s.given = true
            val running = s.session
            if (running != null) Thread { running.cancel() }.start()
        }
    }
}
