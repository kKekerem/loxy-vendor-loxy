package com.cove.bridge.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.network.CoveClient
import com.cove.bridge.network.LanDiscovery
import com.cove.bridge.service.CoveBridgeService
import kotlinx.coroutines.delay
import java.util.UUID

class ShareToPcActivity : ComponentActivity() {
    private var statusTitle by mutableStateOf("PC çentiğine hazırlanıyor...")
    private var statusSub by mutableStateOf("")
    private var progress by mutableFloatStateOf(0.08f)
    private var finished by mutableStateOf(false)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CoveBridgeService.start(this)

        setContent {
            CoveTheme {
                LaunchedEffect(Unit) {
                    processShareIntent(intent)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent)
                        .clickable { if (finished || failed) finish() },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp)
                            .navigationBarsPadding(),
                        shape = RoundedCornerShape(22.dp),
                        color = CoveColors.Obsidian,
                        border = BorderStroke(1.dp, CoveColors.HairlineStrong)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(
                                            when {
                                                failed -> CoveColors.SignalRed
                                                finished -> CoveColors.SignalGreen
                                                else -> CoveColors.SignalBlue
                                            },
                                            CircleShape
                                        )
                                )
                                Text(
                                    statusTitle,
                                    color = CoveColors.InkPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (statusSub.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(statusSub, color = CoveColors.InkSecondary, fontSize = 12.5.sp)
                            }
                            Spacer(Modifier.height(14.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = when {
                                    failed -> CoveColors.SignalRed
                                    finished -> CoveColors.SignalGreen
                                    else -> CoveColors.InkPrimary
                                },
                                trackColor = CoveColors.Hairline
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun processShareIntent(intent: Intent?) {
        val prefs = CovePrefs(applicationContext)
        val token = prefs.authToken
        if (token.isBlank()) {
            failed = true
            statusTitle = "Önce PC eşleştirme gerekli"
            statusSub = "Cove uygulamasını açıp bilgisayarınla eşleştir"
            delay(2200)
            finish()
            return
        }

        val uris = extractUris(intent)
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim()

        // Shared text or URL
        if (uris.isEmpty() && !sharedText.isNullOrBlank()) {
            statusTitle = "${prefs.pcName} çentiğine gönderiliyor"
            statusSub = sharedText.take(64)
            progress = 0.6f
            val ok = CoveBridgeService.activeInstance?.sendClipboardText(sharedText) == true
            if (ok) {
                progress = 1f
                finished = true
                statusTitle = "PC çentiğine gönderildi"
            } else {
                failed = true
                statusTitle = "PC bağlantısı bulunamadı"
                statusSub = "PC uygulamasının açık olduğundan emin ol"
            }
            delay(1300)
            finish()
            return
        }

        if (uris.isEmpty()) {
            failed = true
            statusTitle = "Paylaşılacak dosya bulunamadı"
            delay(1400)
            finish()
            return
        }

        statusTitle = "${prefs.pcName} çentiğine gönderiliyor"
        statusSub = if (uris.size == 1) "1 dosya aktarılıyor..." else "${uris.size} dosya aktarılıyor..."

        val svc = CoveBridgeService.activeInstance
        val result: Result<Int> = if (svc != null) {
            svc.uploadFilesToPc(uris) { detail, pct ->
                statusSub = detail
                progress = pct.coerceIn(0.05f, 0.98f)
            }
        } else {
            // Cold-start fallback without waiting for ForegroundService binding
            val host = resolveHostDirectly(prefs)
            if (host == null) {
                Result.failure(IllegalStateException("PC'ye ulaşılamadı"))
            } else {
                val client = CoveClient(applicationContext, prefs)
                val batchId = UUID.randomUUID().toString().replace("-", "").take(10)
                var okCount = 0
                var failure: Throwable? = null
                uris.forEachIndexed { idx, uri ->
                    val r = client.uploadUriToPc(host, prefs.pcPort, token, uri, batchId, idx, uris.size) { sent, total ->
                        progress = if (total > 0) (sent.toFloat() / total).coerceIn(0.05f, 0.98f) else 0.5f
                    }
                    if (r.isSuccess) okCount++ else failure = r.exceptionOrNull()
                }
                if (failure != null) Result.failure(failure!!) else Result.success(okCount)
            }
        }

        result.fold(
            onSuccess = { count ->
                progress = 1f
                finished = true
                statusTitle = if (count > 1) "$count dosya PC çentiğinde hazır" else "PC çentiğinde hazır"
                statusSub = "İmleçle çentikten tutup istediğin yere bırakabilirsin"
                delay(1250)
                finish()
            },
            onFailure = { err ->
                failed = true
                statusTitle = "Gönderilemedi"
                statusSub = err.message ?: "PC bağlantısını kontrol et"
                delay(2400)
                finish()
            }
        )
    }

    private suspend fun resolveHostDirectly(prefs: CovePrefs): String? {
        val discovered = LanDiscovery.discoverPcs(applicationContext, 1800)
        discovered.firstOrNull { !it.isUsb }?.let { return it.host }
        if (prefs.pcHost.isNotBlank() && LanDiscovery.probeHost(prefs.pcHost, prefs.pcPort) != null) return prefs.pcHost
        return discovered.firstOrNull()?.host
    }

    private fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(u)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
            }
            else -> emptyList()
        }
    }
}
