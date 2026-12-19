package com.cove.bridge.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.PcFeedItem
import com.cove.bridge.network.BleDiscovery
import com.cove.bridge.service.CoveBridgeService
import com.cove.bridge.service.CoveNotificationListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var prefs: CovePrefs
    private var notifPermissionGranted by mutableStateOf(true)
    private var listenerPermissionGranted by mutableStateOf(false)
    private var blePermissionGranted by mutableStateOf(true)

    private val requestNotifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshPermissions()
    }

    private val requestBlePerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refreshPermissions()
        CoveBridgeService.activeInstance?.triggerReconnectNow()
    }

    private val pickFilesLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val svc = CoveBridgeService.activeInstance
        if (svc == null) {
            Toast.makeText(this, "Bağlantı servisi başlatılıyor...", Toast.LENGTH_SHORT).show()
            CoveBridgeService.start(this)
            return@registerForActivityResult
        }
        CoroutineScope(Dispatchers.Main).launch {
            val res = svc.uploadFilesToPc(uris)
            val msg = res.fold(
                onSuccess = { "$it dosya PC çentiğine gönderildi" },
                onFailure = { it.message ?: "Dosya gönderilemedi" }
            )
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = CovePrefs(applicationContext)
        CoveBridgeService.start(this)
        refreshPermissions()

        setContent {
            CoveTheme {
                val state by CoveStateStore.state.collectAsState()
                CoveHomeScreen(
                    state = state,
                    prefs = prefs,
                    notifPermOk = notifPermissionGranted,
                    listenerPermOk = listenerPermissionGranted,
                    blePermOk = blePermissionGranted,
                    onRequestNotifPerm = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestNotifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestBlePerm = {
                        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            arrayOf(
                                Manifest.permission.BLUETOOTH_SCAN,
                                Manifest.permission.BLUETOOTH_CONNECT,
                                Manifest.permission.BLUETOOTH_ADVERTISE
                            )
                        } else {
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                        requestBlePerms.launch(perms)
                    },
                    onOpenListenerSettings = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    onPickFiles = { pickFilesLauncher.launch(arrayOf("*/*")) },
                    onSendClipboard = { sendPhoneClipboardToPc() },
                    onOpenFeedFile = { item -> openReceivedFile(item) },
                    onShareFeedFile = { item -> shareReceivedFile(item) },
                    onCopyText = { text -> copyToClipboard(text) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    private fun refreshPermissions() {
        notifPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        listenerPermissionGranted = CoveNotificationListener.isPermissionGranted(this)
        blePermissionGranted = BleDiscovery.hasBlePermissions(this)
    }

    private fun sendPhoneClipboardToPc() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (txt.isNullOrBlank()) {
            Toast.makeText(this, "Panoda metin yok", Toast.LENGTH_SHORT).show()
            return
        }
        val ok = CoveBridgeService.activeInstance?.sendClipboardText(txt) == true
        Toast.makeText(this, if (ok) "Pano PC'ye gönderildi" else "PC bağlı değil", Toast.LENGTH_SHORT).show()
    }

    private fun openReceivedFile(item: PcFeedItem) {
        val f = item.file ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(f.contentUri, f.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        }.onFailure {
            Toast.makeText(this, "Bu dosyayı açacak uygulama bulunamadı", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareReceivedFile(item: PcFeedItem) {
        val f = item.file ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = f.mimeType
            putExtra(Intent.EXTRA_STREAM, f.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Paylaş"))
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Cove", text))
        Toast.makeText(this, "Kopyalandı", Toast.LENGTH_SHORT).show()
    }
}
