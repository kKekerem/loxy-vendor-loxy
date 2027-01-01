package com.cove.bridge.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import com.cove.bridge.R
import com.cove.bridge.near.NearText
import com.cove.bridge.near.NearException
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.PcFeedItem
import com.cove.bridge.network.BleDiscovery
import com.cove.bridge.service.CoveBridgeService
import com.cove.bridge.service.CoveNotificationListener
import com.loxy.common.LoxySheetView
import kotlinx.coroutines.launch

/** The computer's page (Settings > Cove). */
class MainActivity : ComponentActivity(), HomeActions {
    private lateinit var prefs: CovePrefs
    private lateinit var root: FrameLayout
    private var sheet: LoxySheetView? = null
    private var needs by mutableStateOf(Needs(true, true, true))
    private var paired by mutableStateOf<String?>(null)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { look() }
    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        look()
        CoveBridgeService.activeInstance?.triggerReconnectNow()
    }
    private val files = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val bridge = CoveBridgeService.activeInstance ?: return@registerForActivityResult
        lifecycleScope.launch {
            try {
                bridge.uploadFilesToPc(uris)
            } catch (e: NearException) {
                say(NearText.reason(this@MainActivity, e.reason))
            }
        }
    }
    private val closeSheet = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            sheet?.dismiss()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = CovePrefs(applicationContext)
        CoveBridgeService.start(this)
        look()
        window.setDecorFitsSystemWindows(false)
        root = FrameLayout(this)
        root.addView(ComposeView(this).apply {
            setContent {
                val state by CoveStateStore.state.collectAsState()
                CoveHomeScreen(state, paired, needs, this@MainActivity)
            }
        })
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, closeSheet)
    }

    override fun onResume() {
        super.onResume()
        look()
        CoveBridgeService.activeInstance?.page(true)
    }

    override fun onPause() {
        CoveBridgeService.activeInstance?.page(false)
        super.onPause()
    }

    private fun look() {
        needs = Needs(
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            CoveNotificationListener.isPermissionGranted(this),
            BleDiscovery.hasBlePermissions(this)
        )
        paired = prefs.pcName.takeIf { prefs.paired }
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun add() {
        if (sheet != null) return
        val s = LoxySheetView(this)
        s.setFitToContent()
        s.setTitle(getString(R.string.home_pair))
        s.setListener(object : LoxySheetView.Listener {
            override fun onDismissed(gone: LoxySheetView) {
                sheet = null
                closeSheet.isEnabled = false
            }
        })
        s.setContent(ComposeView(this).apply {
            setContent {
                PairingPage {
                    look()
                    s.dismiss()
                }
            }
        })
        sheet = s
        closeSheet.isEnabled = true
        s.show(root, 0)
    }

    override fun screen() {
        val s = CoveBridgeService.activeInstance ?: return
        if (CoveStateStore.state.value.screenShown) s.hideScreen() else s.showScreen()
    }

    override fun pad() = startActivity(Intent(this, PadActivity::class.java))

    override fun forget() {
        CoveBridgeService.activeInstance?.forgetPc() ?: prefs.clearPairing()
        look()
    }

    override fun pickFiles() = files.launch(arrayOf("*/*"))

    override fun sendClipboard() {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString()?.trim() else null
        if (text.isNullOrBlank()) say(getString(R.string.home_clipboard_empty))
        else say(getString(if (CoveBridgeService.activeInstance?.sendClipboardText(text) == true) R.string.home_clipboard_sent else R.string.near_why_lost))
    }

    override fun open(item: PcFeedItem) {
        val f = item.file ?: return
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(f.contentUri, f.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(view) }.onFailure { say(getString(R.string.home_no_app)) }
    }

    override fun share(item: PcFeedItem) {
        val f = item.file ?: return
        val send = Intent(Intent.ACTION_SEND).setType(f.mimeType).putExtra(Intent.EXTRA_STREAM, f.contentUri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }

    // the system shows by itself what was copied
    override fun copy(text: String) = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cove", text))

    override fun allowNotifications() = askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

    override fun allowListener() = startActivity(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, android.content.ComponentName(this, CoveNotificationListener::class.java).flattenToString())
    )

    override fun allowBluetooth() = askBluetooth.launch(
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    )
}
