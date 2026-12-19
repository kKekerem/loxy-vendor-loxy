package com.cove.bridge.network

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.ReceivedPcFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PairResult(
    val approved: Boolean,
    val token: String = "",
    val pcName: String = "PC",
    val error: String? = null
)

class CoveClient(private val context: Context, private val prefs: CovePrefs) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val pairClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(50, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    val isConnected: Boolean
        get() = webSocket != null

    suspend fun requestPairing(host: String, port: Int, pin: String = ""): PairResult = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("deviceId", prefs.deviceId)
                put("deviceName", prefs.deviceName)
                if (pin.isNotBlank()) put("pin", pin.trim())
            }
            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url("http://$host:$port/api/pair/request").post(body).build()
            pairClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (resp.isSuccessful && json.optBoolean("approved", false)) {
                    val token = json.optString("token")
                    val pcName = json.optString("pcName", "PC")
                    prefs.pcHost = host
                    prefs.pcPort = port
                    prefs.pcName = pcName
                    prefs.authToken = token
                    PairResult(approved = true, token = token, pcName = pcName)
                } else {
                    PairResult(approved = false, error = json.optString("error", "HTTP ${resp.code}"))
                }
            }
        } catch (e: Exception) {
            PairResult(approved = false, error = e.message ?: "Bağlantı hatası")
        }
    }

    fun connectWebSocket(
        host: String,
        port: Int,
        token: String,
        onOpen: () -> Unit,
        onMessage: (String, JSONObject) -> Unit,
        onClosed: (String?) -> Unit
    ) {
        disconnect()
        val encodedName = URLEncoder.encode(prefs.deviceName, "UTF-8")
        val url = "ws://$host:$port/ws?token=$token&deviceId=${prefs.deviceId}&deviceName=$encodedName"
        val req = Request.Builder().url(url).build()

        webSocket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                onOpen()
            }

            override fun onMessage(ws: WebSocket, text: String) {
                try {
                    val env = JSONObject(text)
                    val type = env.optString("type")
                    val payload = env.optJSONObject("payload") ?: JSONObject()
                    if (type.isNotBlank()) onMessage(type, payload)
                } catch (_: Exception) {
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (webSocket === ws) webSocket = null
                onClosed(if (code == 1000) null else reason.ifBlank { "Kapandı ($code)" })
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (webSocket === ws) webSocket = null
                if (response?.code == 401) prefs.clearPairing()
                onClosed(response?.let { "HTTP ${it.code}" } ?: t.message)
            }
        })
    }

    fun send(type: String, payload: JSONObject): Boolean {
        val ws = webSocket ?: return false
        val env = JSONObject().apply {
            put("type", type)
            put("payload", payload)
        }
        return ws.send(env.toString())
    }

    fun disconnect() {
        webSocket?.close(1000, "Disconnect")
        webSocket = null
    }

    suspend fun uploadUriToPc(
        host: String,
        port: Int,
        token: String,
        uri: Uri,
        batchId: String,
        batchIndex: Int,
        batchCount: Int,
        onProgress: (Long, Long) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val (fileName, knownSize) = queryUriMeta(uri)
            val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val transferId = UUID.randomUUID().toString().replace("-", "").take(16)

            val streamingBody = object : RequestBody() {
                override fun contentType() = mimeType.toMediaType()
                override fun contentLength(): Long = if (knownSize >= 0) knownSize else -1L
                override fun writeTo(sink: BufferedSink) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Dosya okunamadı")
                    input.use { stream ->
                        val buf = ByteArray(64 * 1024)
                        var sent = 0L
                        var lastTick = 0L
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            sink.write(buf, 0, read)
                            sent += read
                            val now = System.currentTimeMillis()
                            if (now - lastTick >= 55) {
                                lastTick = now
                                onProgress(sent, knownSize.coerceAtLeast(sent))
                            }
                        }
                        onProgress(sent, knownSize.coerceAtLeast(sent))
                    }
                }
            }

            val encodedName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("http://$host:$port/api/upload")
                .header("X-Cove-Token", token)
                .header("X-File-Name", encodedName)
                .header("X-Mime-Type", mimeType)
                .header("X-Transfer-Id", transferId)
                .header("X-Batch-Id", batchId)
                .header("X-Batch-Index", batchIndex.toString())
                .header("X-Batch-Count", batchCount.toString())
                .post(streamingBody)
                .build()

            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) Result.success(fileName)
                else Result.failure(IllegalStateException("Yükleme hatası: HTTP ${resp.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadFileFromPc(
        host: String,
        port: Int,
        token: String,
        transferId: String,
        fileName: String,
        mimeType: String,
        expectedBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): Result<ReceivedPcFile> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("http://$host:$port/api/files/$transferId")
                .header("X-Cove-Token", token)
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Boş içerik"))
                val total = body.contentLength().takeIf { it > 0 } ?: expectedBytes

                val savedUri = saveStreamToDownloads(fileName, mimeType) { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var got = 0L
                        var lastTick = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            got += read
                            val now = System.currentTimeMillis()
                            if (now - lastTick >= 55) {
                                lastTick = now
                                onProgress(got, total.coerceAtLeast(got))
                            }
                        }
                        onProgress(got, total.coerceAtLeast(got))
                    }
                }

                Result.success(
                    ReceivedPcFile(
                        transferId = transferId,
                        fileName = fileName,
                        mimeType = mimeType,
                        sizeBytes = total.coerceAtLeast(0),
                        contentUri = savedUri
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun saveStreamToDownloads(
        fileName: String,
        mimeType: String,
        writer: (java.io.OutputStream) -> Unit
    ): Uri {
        val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "cove_file.bin" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Cove")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore kaydı oluşturulamadı")
            try {
                resolver.openOutputStream(uri)?.use(writer)
                    ?: throw IllegalStateException("Çıktı akışı açılamadı")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Cove")
            dir.mkdirs()
            val target = File(dir, safeName)
            FileOutputStream(target).use(writer)
            return Uri.fromFile(target)
        }
    }

    private fun queryUriMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file_${System.currentTimeMillis()}"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
        return name to size
    }
}
