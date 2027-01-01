package com.cove.bridge.service

import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.cove.bridge.R
import com.cove.bridge.data.ActiveTransferBanner
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.DiscoveredPc
import com.cove.bridge.data.LinkState
import com.cove.bridge.data.PcFeedItem
import com.cove.bridge.data.PcMediaInfo
import com.cove.bridge.data.PcPowerState
import com.cove.bridge.near.NearException
import com.cove.bridge.near.NearStation
import com.cove.bridge.near.NearText
import com.cove.bridge.network.BleDiscovery
import com.cove.bridge.network.LanDiscovery
import com.cove.bridge.pc.HandWords
import com.cove.bridge.pc.PcClient
import com.cove.bridge.pc.PcScreen
import com.cove.bridge.pc.PcHands
import com.cove.bridge.pc.PcPaired
import com.cove.bridge.pc.PcPeer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

class CoveBridgeService : Service() {
    companion object {
        /** The computer turned the touchpad off in its own settings; true until the next link. */
        val padRefused = MutableStateFlow(false)
        /** The computer waits for the user to let it show the screen: how large, or 0 while nobody asks. */
        val screenWanted = MutableStateFlow(0)
        const val SCREEN_ASK_MS = 60_000L
        /** Settings > Cove: off, ask, always. */
        private const val SCREEN_KEY = "loxy_cove_ekran"
        private const val SCREEN_LONG = 1600
        private const val TAG = "CoveBridge"
        @Volatile
        var activeInstance: CoveBridgeService? = null
            private set

        fun start(context: Context) {
            // Cove's process is persistent, so the service needs no notification of its own to stay
            runCatching { context.startService(Intent(context, CoveBridgeService::class.java)) }
        }

        fun sendFromBridge(type: String, payload: JSONObject): Boolean =
            activeInstance?.client?.send(type, payload) == true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: CovePrefs
    private lateinit var poster: NotificationPoster
    lateinit var client: PcClient
        private set
    private lateinit var telemetry: DeviceTelemetryMonitor
    private lateinit var phoneMedia: PhoneMediaMonitor
    private var reconnectJob: Job? = null
    // Loxy (item 221): the clipboard follows to the PC from any app
    private lateinit var pano: LoxyPano
    private lateinit var wake: LinkWake
    // Loxy (item 289.1): phones around can send files to this one
    private var near: NearStation? = null
    // Loxy (item 289.2): the computer's mouse and keyboard
    private lateinit var hands: PcHands
    private val handSwitch = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = hands.changed()
    }
    /** Files come one after the other. */
    private val files = Mutex()
    @Volatile
    private var activeHost: String = ""
    @Volatile
    private var activePort: Int = 47831

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        prefs = CovePrefs(applicationContext)
        poster = NotificationPoster(applicationContext)
        client = PcClient(applicationContext, prefs)
        hands = PcHands(applicationContext) { client.hand(it) }
        telemetry = DeviceTelemetryMonitor(applicationContext) { type, payload -> client.send(type, payload) }
        phoneMedia = PhoneMediaMonitor(applicationContext) { type, payload -> client.send(type, payload) }

        poster.ensureChannels()
        pano = LoxyPano(applicationContext) { sendClipboardText(it) }
        pano.start()
        wake = LinkWake(applicationContext) { on -> if (client.isConnected) client.rest(!on) }.also { it.start() }
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(PcHands.KEY), false, handSwitch)
        near = NearStation(applicationContext).also { it.start() }
        startReconnectLoop()
        // Loxy (item 185): the notch island follows Cove's state through the connection notification's extras;
        // StateFlow conflates, so at most ~4 re-posts a second however fast the state moves
        scope.launch {
            CoveStateStore.state
                .map { LoxyAda.anahtar(it) }
                .distinctUntilChanged()
                .collect {
                    // the shade and the island hear of the computer while there is one
                    val s = CoveStateStore.state.value
                    if (s.linkState == LinkState.Connected || s.activeTransfer != null) poster.link(s) else poster.unlink()
                    delay(250)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!client.isConnected) wake.ring()
        return START_STICKY
    }

    override fun onDestroy() {
        near?.stop()
        contentResolver.unregisterContentObserver(handSwitch)
        hands.close()
        wake.stop()
        poster.unlink()
        pano.stop()
        telemetry.stop()
        phoneMedia.stop()
        BleDiscovery.stopAdvertising(applicationContext)
        client.disconnect()
        scope.cancel()
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---- the screen in a window of the computer (item 289.2)

    @Volatile
    private var screen: PcScreen? = null

    private fun screenAsked(long: Int) {
        if (screen != null) return
        when (Settings.Secure.getString(contentResolver, SCREEN_KEY)) {
            "off" -> client.send("screen_no", JSONObject().put("reason", "off"))
            "always" -> showScreen(long)
            else -> {
                screenWanted.value = long
                poster.askScreen(CoveStateStore.state.value.pcPower.pcName)
                scope.launch {
                    delay(SCREEN_ASK_MS)
                    if (screenWanted.value == long) screenAnswer(yes = false, always = false)
                }
            }
        }
    }

    fun screenAnswer(yes: Boolean, always: Boolean) {
        val long = screenWanted.getAndUpdate { 0 }
        poster.screenAsked()
        if (long == 0) return
        if (yes && always) Settings.Secure.putString(contentResolver, SCREEN_KEY, "always")
        if (yes) showScreen(long) else client.send("screen_no", JSONObject().put("reason", "declined"))
    }

    /** Opens the window on the computer; [long] is how many pixels the longer side of the picture gets. */
    fun showScreen(long: Int = SCREEN_LONG) {
        scope.launch {
            synchronized(this@CoveBridgeService) {
                if (screen != null) return@launch
                screen = try {
                    PcScreen(applicationContext, client.screen(activeHost.ifBlank { prefs.pcHost }, activePort), hands)
                } catch (e: NearException) {
                    Log.i(TAG, "the computer does not take the screen: ${e.reason}")
                    return@launch
                }
            }
            CoveStateStore.setScreen(true)
            try {
                screen?.run(long)
            } catch (e: NearException) {
                Log.i(TAG, "the screen is back: ${e.reason}")
            } finally {
                screen = null
                CoveStateStore.setScreen(false)
            }
        }
    }

    fun hideScreen() {
        screen?.close()
    }

    fun triggerReconnectNow() = wake.ring()

    /** [onCode] is asked whether the number is the same on both screens; it may wait for the user. */
    suspend fun pairWithPc(host: String, port: Int, onCode: suspend (String) -> Boolean): PcPaired = withContext(Dispatchers.IO) {
        val r = client.pair(host, port) { code -> runBlocking { onCode(code) } }
        if (r.name != null) {
            CoveStateStore.setPcPower(CoveStateStore.state.value.pcPower.copy(pcName = r.name))
            triggerReconnectNow()
        }
        r
    }

    /** Cove knows no computer after this; the one there has to ask again. */
    fun forgetPc() {
        prefs.clearPairing()
        prefs.pcHost = ""
        activeHost = ""
        client.disconnect()
        CoveStateStore.setLink(LinkState.Disconnected, "", "")
        triggerReconnectNow()
    }

    /** Throws a [NearException] when it did not work. */
    suspend fun uploadFilesToPc(uris: List<Uri>, onStep: ((String, Float) -> Unit)? = null) = withContext(Dispatchers.IO) {
        val batch = UUID.randomUUID().toString().replace("-", "").take(10)
        try {
            uris.forEachIndexed { i, uri ->
                val name = if (uris.size == 1) getString(R.string.up_one) else getString(R.string.up_some, i + 1, uris.size)
                var last = 0L
                client.put(activeHost.ifBlank { prefs.pcHost }, activePort, uri, batch, i, uris.size) { sent, total ->
                    val now = SystemClock.uptimeMillis()
                    if (now - last < 60 && sent != total) return@put
                    last = now
                    val part = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
                    val said = flow(sent, total)
                    CoveStateStore.setTransfer(ActiveTransferBanner(name, "up", part, said))
                    onStep?.invoke(said, part)
                }
            }
        } finally {
            CoveStateStore.setTransfer(null)
        }
    }

    private fun flow(done: Long, total: Long) =
        if (total > 0) "${NearText.size(this, done)} / ${NearText.size(this, total)}" else NearText.size(this, done)

    fun onMediaNotificationHint() {
        phoneMedia.refreshActiveSession(forceEmit = true)
    }

    fun pushPhoneMediaToPc(): Boolean {
        val payload = phoneMedia.buildHandoffPayloadFromActive() ?: return false
        phoneMedia.executeControl("pause", null)
        return client.send("media_handoff", payload)
    }

    fun sendPcMediaCommand(command: String, positionMs: Long? = null): Boolean =
        client.send("media_control", JSONObject().apply {
            put("targetDevice", "pc")
            put("command", command)
            if (positionMs != null) put("positionMs", positionMs)
        })

    fun bringPcMediaToPhone(media: PcMediaInfo) {
        sendPcMediaCommand("pause")
        phoneMedia.launchHandoffOnPhone(JSONObject().apply {
            put("sourceApp", media.sourceApp)
            put("title", media.title)
            put("artist", media.artist)
            put("album", media.album)
            put("positionMs", media.positionMs)
            if (!media.mediaUri.isNullOrBlank()) put("mediaUri", media.mediaUri)
        })
    }

    fun sendClipboardText(text: String): Boolean =
        text.isNotBlank() && client.send("clipboard_sync", JSONObject().apply {
            put("text", text)
            put("timestampMs", System.currentTimeMillis())
        })

    fun sendQuickNoteToPc(text: String): Boolean =
        text.isNotBlank() && client.send("notification_posted", JSONObject().apply {
            put("key", "note_${System.currentTimeMillis()}")
            put("packageName", packageName)
            put("appName", prefs.deviceName)
            put("title", getString(R.string.note_from_phone))
            put("text", text)
            put("timestampMs", System.currentTimeMillis())
            put("canReply", false)
        })

    suspend fun scanForPcsNow() {
        LanDiscovery.discoverPcs(applicationContext, 2200).forEach { CoveStateStore.addOrUpdateDiscoveredPc(it) }
    }

    private fun startReconnectLoop() {
        reconnectJob = scope.launch {
            while (isActive) {
                if (client.isConnected) { wake.sleep(); continue }

                if (!prefs.paired) {
                    CoveStateStore.setLink(LinkState.Disconnected, "", "", null)
                    announce()
                    wake.sleep()
                    continue
                }
                announce()
                CoveStateStore.setLink(LinkState.Discovering)
                // the last place first: one short question instead of a search
                val id = prefs.pcId
                val last = prefs.pcHost.takeIf { it.isNotBlank() && it != "127.0.0.1" }
                    ?.let { LanDiscovery.probeHost(it, prefs.pcPort) }?.takeIf { it.pcDeviceId == id }
                val target = last ?: run {
                    val found = LanDiscovery.discoverPcs(applicationContext, 2000)
                    found.forEach { CoveStateStore.addOrUpdateDiscoveredPc(it) }
                    // over the air before over the cable: the cable comes out sooner
                    found.filter { it.pcDeviceId == id }.minByOrNull { if (it.isUsb) 1 else 0 }
                }
                if (target == null) {
                    CoveStateStore.setLink(LinkState.Disconnected, "", "", null)
                    wake.rest()
                    continue
                }

                activeHost = target.host
                activePort = target.port
                val transport = when {
                    target.isUsb -> "USB"
                    target.viaBluetooth -> "Bluetooth + Wi-Fi"
                    else -> "Wi-Fi"
                }
                CoveStateStore.setLink(LinkState.Connecting, target.host, transport)
                val done = CompletableDeferred<Unit>()
                client.connect(target.host, target.port, Line(target, transport, done))
                withTimeoutOrNull(12_000) { done.await() }
                if (!client.isConnected) wake.rest()
            }
        }
    }

    /** One link to the computer, from its first word to its last. */
    private inner class Line(
        private val pc: DiscoveredPc, private val transport: String, private val done: CompletableDeferred<Unit>
    ) : PcClient.Listener {
        private var open = false

        override fun onOpen(peer: PcPeer) {
            open = true
            padRefused.value = false
            // where it was found, so that the next time starts there
            if (!pc.isUsb) {
                prefs.pcHost = pc.host
                prefs.pcPort = pc.port
            }
            CoveNotificationListener.clearIconCache()
            CoveStateStore.setLink(LinkState.Connected, pc.host, transport)
            announce()
            if (!wake.screenOn) client.rest(true)
            telemetry.start()
            phoneMedia.start()
            sendHelloAndTelemetry()
            phoneMedia.refreshActiveSession(forceEmit = true)
            hands.open()
            done.complete(Unit)
        }

        override fun onMessage(type: String, payload: JSONObject) = handlePcMessage(type, payload)

        override fun onHand(frame: ByteArray) {
            // the computer does not want this phone for a touchpad
            if (frame.firstOrNull()?.toInt() == HandWords.HERE) padRefused.value = true else hands.take(frame)
        }

        override fun onClosed(reason: String?) {
            if (open) {
                hands.close()
                telemetry.stop()
                phoneMedia.stop()
            }
            CoveStateStore.setLink(LinkState.Disconnected, pc.host, transport)
            // a link that broke is looked for at once; one that never opened waits its turn
            if (!done.complete(Unit)) wake.ring()
        }
    }

    /** The computer sees this phone over Bluetooth only while there is something to find it for. */
    private fun announce() {
        val wanted = !client.isConnected && wake.screenOn && (prefs.paired || wake.page)
        if (wanted) BleDiscovery.startAdvertisingPhone(applicationContext, prefs.deviceId) else BleDiscovery.stopAdvertising(applicationContext)
    }

    /** Cove's page came to the screen or left it. */
    fun page(open: Boolean) {
        wake.page = open
    }

    private fun sendHelloAndTelemetry() {
        val t = telemetry.buildCurrentTelemetryPayload()
        client.send("hello", JSONObject().apply {
            put("deviceId", prefs.deviceId)
            put("deviceName", prefs.deviceName)
            put("androidVersion", Build.VERSION.RELEASE)
            put("batteryLevel", t.optInt("batteryLevel", -1))
            put("isCharging", t.optBoolean("isCharging", false))
            put("ringerMode", t.optString("ringerMode", "normal"))
        })
        client.send("telemetry", t)
    }

    private fun handlePcMessage(type: String, payload: JSONObject) {
        when (type) {
            "hello_ack", "pc_status" -> {
                val pcName = payload.optString("pcName", prefs.pcName).ifBlank { "PC" }
                prefs.pcName = pcName
                CoveStateStore.setPcPower(
                    PcPowerState(
                        pcName = pcName,
                        hasBattery = payload.optBoolean("hasBattery", false),
                        batteryLevel = payload.optInt("batteryLevel", 100),
                        isCharging = payload.optBoolean("isCharging", true)
                    )
                )
            }
            "pc_media_state" -> {
                val title = payload.optString("title").trim()
                if (title.isBlank()) {
                    CoveStateStore.setPcMedia(null)
                } else {
                    CoveStateStore.setPcMedia(
                        PcMediaInfo(
                            sourceApp = payload.optString("sourceApp", "PC"),
                            title = title,
                            artist = payload.optString("artist", ""),
                            album = payload.optString("album", ""),
                            isPlaying = payload.optBoolean("isPlaying", false),
                            positionMs = payload.optLong("positionMs", 0),
                            durationMs = payload.optLong("durationMs", 0),
                            mediaUri = payload.optString("mediaUri").ifBlank { null },
                            artworkBase64 = payload.optString("artworkBase64").ifBlank { null },
                            artworkHash = payload.optString("artworkHash").ifBlank { null }
                        )
                    )
                }
            }
            "media_control" -> {
                val cmd = payload.optString("command")
                val pos = if (payload.has("positionMs") && !payload.isNull("positionMs")) payload.optLong("positionMs") else null
                phoneMedia.executeControl(cmd, pos)
            }
            "media_handoff" -> phoneMedia.launchHandoffOnPhone(payload)
            "notification_reply" -> {
                val key = payload.optString("key")
                val reqId = payload.optString("requestId")
                val (ok, err) = CoveNotificationListener.replyToNotification(key, payload.optString("text"))
                client.send("notification_reply_result", JSONObject().apply {
                    put("key", key); put("requestId", reqId); put("success", ok)
                    if (err != null) put("error", err)
                })
            }
            "notification_action" -> CoveNotificationListener.triggerAction(payload.optString("key"), payload.optInt("actionIndex", 0))
            "notification_dismiss" -> CoveNotificationListener.dismissNotification(payload.optString("key"))
            "file_offer" -> handleIncomingPcFileOffer(payload)
            "pc_notification" -> {
                val title = payload.optString("title", prefs.pcName)
                val text = payload.optString("text")
                if (text.isNotBlank()) {
                    CoveStateStore.pushFeedItem(PcFeedItem("note_${System.currentTimeMillis()}", "note", title, text, rawText = text))
                    poster.postPcNote(title, text)
                }
            }
            "clipboard_sync" -> {
                val text = payload.optString("text")
                if (text.isNotBlank()) {
                    pano.fromPc(text)
                    runCatching {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Cove PC", text))
                    }
                    CoveStateStore.pushFeedItem(PcFeedItem("clip_${System.currentTimeMillis()}", "clipboard", getString(R.string.clip_came), text, rawText = text))
                    poster.postClipboard(text)
                }
            }
            "screen" -> if (payload.optBoolean("on")) screenAsked(payload.optInt("long", SCREEN_LONG)) else {
                // the question on the computer was closed, or its window
                screenWanted.value = 0
                poster.screenAsked()
                hideScreen()
            }
            "ping_phone" -> poster.findPhone()
            "ping" -> client.send("pong", JSONObject().apply { put("ts", payload.optLong("ts", 0)) })
        }
    }

    private fun handleIncomingPcFileOffer(payload: JSONObject) {
        val id = payload.optString("transferId")
        if (id.isBlank()) return
        val name = payload.optString("fileName")
        val mime = payload.optString("mimeType", "application/octet-stream")
        scope.launch {
            files.withLock {
                val file = try {
                    var last = 0L
                    client.get(activeHost, activePort, id, name, mime) { got, total ->
                        val now = SystemClock.uptimeMillis()
                        if (now - last < 60 && got != total) return@get
                        last = now
                        val part = if (total > 0) (got.toFloat() / total).coerceIn(0f, 1f) else 0f
                        CoveStateStore.setTransfer(ActiveTransferBanner(name, "down", part, flow(got, total)))
                    }
                } catch (e: NearException) {
                    CoveStateStore.pushFeedItem(PcFeedItem(id, "note", name, NearText.reason(this@CoveBridgeService, e.reason)))
                    null
                } finally {
                    CoveStateStore.setTransfer(null)
                }
                client.send("transfer_ack", JSONObject().put("transferId", id).put("success", file != null))
                if (file != null) {
                    CoveStateStore.pushFeedItem(PcFeedItem(id, "file", file.fileName, NearText.size(this@CoveBridgeService, file.sizeBytes), file = file))
                    poster.postReceivedFile(file)
                }
            }
        }
    }
}
