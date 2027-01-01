package com.cove.bridge.service

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.PcMediaInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Universal Android MediaSession monitor:
 * Tracks EVERY active MediaController simultaneously (Spotify, YouTube, YouTube Music, Chrome,
 * Instagram, TikTok, SoundCloud, Apple Music, VLC, Telegram, Podcasts, etc.) and loads cover art
 * from bitmaps, content:// URIs, remote https:// artwork URLs, and MediaStyle notification icons.
 */
class PhoneMediaMonitor(
    private val context: Context,
    private val onSend: (String, JSONObject) -> Unit
) {
    private companion object {
        /** The callbacks tell everything; this only catches an app that forgot to call one. */
        const val SAFETY_MS = 10_000L
        /** A cover from the network, in bytes. */
        const val MAX_ART = 8 * 1024 * 1024
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    // stopped and started with the link to the computer
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val remoteArtCache = ConcurrentHashMap<String, Bitmap>()
    private val tracked = ConcurrentHashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    private var sessionManager: MediaSessionManager? = null
    @Volatile
    private var activeController: MediaController? = null
    private var started = false
    private var lastArtHash: String? = null
    private var lastArtBase64: String? = null
    private var lastFingerprint: String? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncAllControllers(controllers.orEmpty())
    }

    private val safetySyncRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            refreshActiveSession()
            mainHandler.postDelayed(this, SAFETY_MS)
        }
    }

    fun start() {
        if (started) return
        if (!CoveNotificationListener.isPermissionGranted(context)) return
        try {
            val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val comp = ComponentName(context, CoveNotificationListener::class.java)
            mgr.addOnActiveSessionsChangedListener(sessionsListener, comp, mainHandler)
            sessionManager = mgr
            if (!scope.isActive) scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            started = true
            syncAllControllers(mgr.getActiveSessions(comp))
            mainHandler.postDelayed(safetySyncRunnable, SAFETY_MS)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!started) return
        started = false
        mainHandler.removeCallbacks(safetySyncRunnable)
        tracked.values.forEach { (ctrl, cb) -> runCatching { ctrl.unregisterCallback(cb) } }
        tracked.clear()
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        activeController = null
        scope.cancel()
    }

    fun refreshActiveSession(forceEmit: Boolean = false) {
        if (!started) return
        if (forceEmit) lastFingerprint = null
        try {
            val comp = ComponentName(context, CoveNotificationListener::class.java)
            val list = sessionManager?.getActiveSessions(comp).orEmpty()
            syncAllControllers(list, forceEmit)
        } catch (_: Exception) {
        }
    }

    private fun syncAllControllers(controllers: List<MediaController>, forceEmit: Boolean = false) {
        val liveTokens = controllers.map { it.sessionToken }.toSet()
        tracked.keys.filterNot { it in liveTokens }.forEach { oldToken ->
            tracked.remove(oldToken)?.let { (ctrl, cb) -> runCatching { ctrl.unregisterCallback(cb) } }
        }

        controllers.forEach { ctrl ->
            if (!tracked.containsKey(ctrl.sessionToken)) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = selectBestAndEmit(ctrl, force = true)
                    override fun onMetadataChanged(metadata: MediaMetadata?) = selectBestAndEmit(ctrl, force = true)
                    override fun onSessionDestroyed() {
                        tracked.remove(ctrl.sessionToken)
                        if (activeController?.sessionToken == ctrl.sessionToken) activeController = null
                        selectBestAndEmit(null, force = true)
                    }
                }
                runCatching { ctrl.registerCallback(cb, mainHandler) }
                tracked[ctrl.sessionToken] = ctrl to cb
            }
        }
        selectBestAndEmit(null, forceEmit)
    }

    private fun selectBestAndEmit(triggerCtrl: MediaController?, force: Boolean) {
        val all = tracked.values.map { it.first }
        val chosen = when {
            triggerCtrl != null && isControllerPlaying(triggerCtrl) -> triggerCtrl
            else -> all.firstOrNull { isControllerPlaying(it) }
                ?: triggerCtrl?.takeIf { extractTitle(it).isNotBlank() }
                ?: all.firstOrNull { extractTitle(it).isNotBlank() }
                ?: all.firstOrNull()
        }
        activeController = chosen
        emitControllerAsync(chosen, force)
    }

    private fun emitControllerAsync(ctrl: MediaController?, force: Boolean) {
        scope.launch {
            if (ctrl == null) {
                if (lastFingerprint != "NONE" || force) {
                    lastFingerprint = "NONE"
                    CoveStateStore.setPhoneMedia(null)
                    onSend("phone_media_state", JSONObject().apply { put("title", "") })
                }
                return@launch
            }

            val pkg = ctrl.packageName.orEmpty()
            val meta = ctrl.metadata
            val title = extractTitle(ctrl)
            if (title.isBlank()) {
                if (lastFingerprint != "NONE") {
                    lastFingerprint = "NONE"
                    CoveStateStore.setPhoneMedia(null)
                    onSend("phone_media_state", JSONObject().apply { put("title", "") })
                }
                return@launch
            }

            val notifHint = CoveNotificationListener.getLatestMediaTitle(pkg)
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim()
                ?.ifBlank { null }
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim()?.ifBlank { null }
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim()?.ifBlank { null }
                ?: notifHint?.second.orEmpty()
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
            val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val pb = ctrl.playbackState
            val isPlaying = isControllerPlaying(ctrl)
            val position = (pb?.position ?: 0L).coerceAtLeast(0L)
            val mediaUri = extractMediaUri(meta, pkg)
            val appLabel = resolveAppLabel(pkg)

            val artBmp = resolveArtworkBitmap(meta, pkg)
            val (artHash, artB64) = encodeArtwork(artBmp)

            val fp = "$pkg|$title|$artist|$isPlaying|$artHash|$duration"
            if (!force && fp == lastFingerprint) return@launch
            lastFingerprint = fp

            CoveStateStore.setPhoneMedia(
                PcMediaInfo(
                    sourceApp = appLabel,
                    title = title,
                    artist = artist,
                    album = album,
                    isPlaying = isPlaying,
                    positionMs = position,
                    durationMs = duration,
                    mediaUri = mediaUri,
                    artworkBase64 = artB64,
                    artworkHash = artHash
                )
            )

            onSend("phone_media_state", JSONObject().apply {
                put("sourceDevice", "phone")
                put("sourceApp", appLabel)
                put("packageName", pkg)
                put("title", title)
                put("artist", artist)
                put("album", album)
                put("isPlaying", isPlaying)
                put("positionMs", position)
                put("durationMs", duration)
                put("updatedAtMs", System.currentTimeMillis())
                if (!mediaUri.isNullOrBlank()) put("mediaUri", mediaUri)
                if (!artHash.isNullOrBlank()) put("artworkHash", artHash)
                if (!artB64.isNullOrBlank()) put("artworkBase64", artB64)
            })
        }
    }

    fun executeControl(command: String, positionMs: Long?) {
        val ctrl = activeController ?: tracked.values.firstOrNull()?.first ?: return
        val tc = ctrl.transportControls
        when (command.lowercase()) {
            "play_pause" -> if (isControllerPlaying(ctrl)) tc.pause() else tc.play()
            "play" -> tc.play()
            "pause" -> tc.pause()
            "next" -> tc.skipToNext()
            "previous" -> tc.skipToPrevious()
            "seek" -> if (positionMs != null) tc.seekTo(positionMs.coerceAtLeast(0L))
        }
        mainHandler.postDelayed({ selectBestAndEmit(ctrl, force = true) }, 220)
    }

    fun buildHandoffPayloadFromActive(): JSONObject? {
        val ctrl = activeController ?: return null
        val pkg = ctrl.packageName.orEmpty()
        val meta = ctrl.metadata
        val title = extractTitle(ctrl)
        if (title.isBlank()) return null
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim()
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim() ?: ""
        return JSONObject().apply {
            put("sourceApp", resolveAppLabel(pkg))
            put("packageName", pkg)
            put("title", title)
            put("artist", artist)
            put("album", meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty())
            put("positionMs", (ctrl.playbackState?.position ?: 0L).coerceAtLeast(0L))
            extractMediaUri(meta, pkg)?.let { put("mediaUri", it) }
        }
    }

    fun launchHandoffOnPhone(payload: JSONObject) {
        val sourceApp = payload.optString("sourceApp").lowercase()
        val title = payload.optString("title").trim()
        val artist = payload.optString("artist").trim()
        val mediaUri = payload.optString("mediaUri").trim()
        val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isBlank() && mediaUri.isBlank()) return

        if (mediaUri.isNotBlank()) {
            val direct = Intent(Intent.ACTION_VIEW, Uri.parse(mediaUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(direct) }.isSuccess) return
        }

        val preferredPkg = when {
            sourceApp.contains("spotify") -> "com.spotify.music"
            sourceApp.contains("youtube music") -> "com.google.android.apps.youtube.music"
            sourceApp.contains("youtube") -> "com.google.android.youtube"
            sourceApp.contains("soundcloud") -> "com.soundcloud.android"
            sourceApp.contains("apple") -> "com.apple.android.music"
            else -> null
        }

        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putExtra(MediaStore.EXTRA_MEDIA_TITLE, title)
            if (artist.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist)
            putExtra(SearchManager.QUERY, query)
            if (preferredPkg != null) setPackage(preferredPkg)
        }
        if (runCatching { context.startActivity(playIntent) }.isSuccess) return

        val encoded = Uri.encode(query)
        val fallbackUrl = if (sourceApp.contains("spotify")) "https://open.spotify.com/search/$encoded"
        else "https://www.youtube.com/results?search_query=$encoded"
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun isControllerPlaying(ctrl: MediaController): Boolean {
        val s = ctrl.playbackState?.state
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
    }

    private fun extractTitle(ctrl: MediaController): String {
        val m = ctrl.metadata
        return m?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim()?.ifBlank { null }
            ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim()?.ifBlank { null }
            ?: CoveNotificationListener.getLatestMediaTitle(ctrl.packageName.orEmpty())?.first
            ?: ""
    }

    private fun extractMediaUri(meta: MediaMetadata?, pkg: String): String? {
        val uri = meta?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)?.trim()?.ifBlank { null }
        if (uri != null) return uri
        val id = meta?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.trim()?.ifBlank { null } ?: return null
        if (id.startsWith("spotify:") || id.startsWith("http://") || id.startsWith("https://")) return id
        if (pkg.contains("youtube") && id.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
            return "https://www.youtube.com/watch?v=$id"
        }
        return null
    }

    private fun resolveArtworkBitmap(meta: MediaMetadata?, pkg: String): Bitmap? {
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)?.let { return it }
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)?.let { return it }
        meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)?.let { return it }

        val uriStr = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.trim()?.ifBlank { null }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ART_URI)?.trim()?.ifBlank { null }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)?.trim()?.ifBlank { null }

        if (!uriStr.isNullOrBlank()) {
            remoteArtCache[uriStr]?.let { return it }
            val loaded = loadBitmapFromUri(uriStr)
            if (loaded != null) {
                if (remoteArtCache.size > 24) remoteArtCache.clear()
                remoteArtCache[uriStr] = loaded
                return loaded
            }
        }
        return CoveNotificationListener.getLatestLargeIcon(pkg)
    }

    private fun loadBitmapFromUri(uriStr: String): Bitmap? = try {
        when {
            uriStr.startsWith("https://") -> {
                val c = URL(uriStr).openConnection() as HttpURLConnection
                c.connectTimeout = 4_000
                c.readTimeout = 5_000
                try {
                    // the address comes from another app; a cover is never this large
                    if (c.responseCode != HttpURLConnection.HTTP_OK) null
                    else c.inputStream.use { it.readNBytes(MAX_ART) }.let { if (it.size == MAX_ART) null else BitmapFactory.decodeByteArray(it, 0, it.size) }
                } finally {
                    c.disconnect()
                }
            }
            uriStr.startsWith("content://") -> {
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { BitmapFactory.decodeStream(it) }
            }
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun encodeArtwork(bmp: Bitmap?): Pair<String?, String?> {
        if (bmp == null) return null to null
        return try {
            val scaled = Bitmap.createScaledBitmap(bmp, 160, 160, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            val bytes = out.toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                .take(6).joinToString("") { "%02x".format(it) }
            if (hash == lastArtHash && lastArtBase64 != null) hash to lastArtBase64
            else {
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                lastArtHash = hash; lastArtBase64 = b64
                hash to b64
            }
        } catch (_: Exception) { null to null }
    }

    private fun resolveAppLabel(pkg: String): String = try {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(info).toString()
    } catch (_: Exception) {
        pkg.substringAfterLast('.')
    }
}
