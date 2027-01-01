package com.cove.bridge.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.R
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.near.NearFinder
import com.cove.bridge.near.NearOut
import com.cove.bridge.near.NearSendService
import com.cove.bridge.near.NearText
import com.cove.bridge.service.CoveBridgeService
import com.loxy.common.LoxySheetView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.loxy.kit.Ink
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.Say
import com.loxy.kit.Swap
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/**
 * Cove in the share menu: the own computer and the phones around, one tap each. The name is older than the phones; the
 * island and the share menu know the page by it.
 */
class ShareToPcActivity : ComponentActivity() {
    private lateinit var sheet: LoxySheetView
    private lateinit var finder: NearFinder
    private var uris: List<Uri> = emptyList()
    private var text: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CoveBridgeService.start(this)
        uris = files(intent)
        text = if (uris.isEmpty()) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.ifEmpty { null } else null
        finder = NearFinder(this)
        window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this)
        setContentView(root)
        sheet = LoxySheetView(this).apply {
            setFitToContent()
            setTitle(getString(R.string.app_name))
            setListener(object : LoxySheetView.Listener {
                override fun onDismissed(sheet: LoxySheetView) {
                    finish()
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            })
            setContent(ComposeView(this@ShareToPcActivity).apply { setContent { Page() } })
        }
        sheet.show(root, 0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = sheet.dismiss()
        })
        // what is dropped on the island goes to the computer
        if (savedInstanceState == null && intent.getBooleanExtra(TO_PC, false) && launchedFromPackage == ISLAND && paired() && !empty) sendToPc()
    }

    override fun onStart() {
        super.onStart()
        NearSendService.watched = true
        NearSendService.finder = finder
        finder.start()
    }

    override fun onStop() {
        NearSendService.watched = false
        NearSendService.finder = null
        finder.close()
        if (isFinishing && NearSendService.out.value?.over == true) NearSendService.out.value = null
        super.onStop()
    }

    private val empty get() = uris.isEmpty() && text == null

    private fun paired() = CovePrefs(this).paired

    private fun sendToPc() = NearSendService.sendToPc(this, CovePrefs(this).pcName, uris, text)

    @Composable
    private fun Page() {
        val ink = rememberInk()
        val phones by finder.found.collectAsState()
        val out by NearSendService.out.collectAsState()
        val view = LocalView.current
        val withPc = remember { paired() }
        LaunchedEffect(out?.step) {
            when (out?.step) {
                NearOut.Step.DONE -> {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    delay(1600)
                    sheet.dismiss()
                }
                NearOut.Step.FAILED -> view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                else -> {}
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Shared(ink, Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(156.dp), Alignment.Center) {
                if (phones.isEmpty() && !withPc) {
                    Calling(ink)
                } else {
                    LazyRow(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                    ) {
                        if (withPc) item(NearSendService.PC) {
                            val mine = out?.takeIf { it.key == NearSendService.PC }
                            Device(ink, CovePrefs(this@ShareToPcActivity).pcName, ParcaSembol.DIZUSTU, mine, empty || (mine == null && NearSendService.busy)) { sendToPc() }
                        }
                        items(phones, { it.key }) { p ->
                            val mine = out?.takeIf { it.key == p.key }
                            Device(ink, p.name, ParcaSembol.AKILLI_TELEFON, mine, empty || (mine == null && NearSendService.busy)) {
                                NearSendService.send(this@ShareToPcActivity, p, uris, text)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(142.dp).padding(horizontal = 24.dp), Alignment.Center) { Below(ink, phones.isEmpty(), out) }
        }
    }

    /** What is being shared. */
    @Composable
    private fun Shared(ink: Ink, modifier: Modifier) {
        val picture by produceState<Bitmap?>(null) {
            val first = uris.firstOrNull() ?: return@produceState
            value = withContext(Dispatchers.IO) { runCatching { contentResolver.loadThumbnail(first, Size(160, 160), null) }.getOrNull() }
        }
        val more by produceState("") {
            value = withContext(Dispatchers.IO) {
                val sizes = uris.take(200).map { u -> runCatching { contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: -1 }
                if (uris.size > 200 || sizes.isEmpty() || sizes.any { it < 0 }) "" else NearText.size(this@ShareToPcActivity, sizes.sum())
            }
        }
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(ink.plate), Alignment.Center) {
                val p = picture
                if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Sign(if (text != null) ParcaSembol.BAGLANTI else ParcaSembol.DOSYA, 24.dp, ink.text)
            }
            Column(Modifier.weight(1f)) {
                val title = when {
                    text != null -> text!!
                    uris.isEmpty() -> stringResource(R.string.near_nothing)
                    else -> remember { NearText.files(this@ShareToPcActivity, uris.map { contentResolver.getType(it).orEmpty() }) }
                }
                Text(title, color = ink.text, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (uris.isEmpty()) "" else more
                Text(if (sub.isEmpty()) stringResource(R.string.near_pick) else sub, color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp)
            }
        }
    }

    /** The one thing that is worth saying now. */
    @Composable
    private fun Below(ink: Ink, alone: Boolean, out: NearOut?) {
        var bluetooth by remember { mutableStateOf(finder.bluetoothOn) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(600)
                bluetooth = finder.start()
            }
        }
        val what = when {
            out?.step == NearOut.Step.ASKING && out.code != null -> 1
            out?.step == NearOut.Step.SENDING -> 2
            out?.step == NearOut.Step.FAILED -> 3
            out != null -> 0
            !bluetooth -> 4
            alone -> 5
            else -> 0
        }
        Swap(what) { w ->
            when (w) {
                1 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Code(ink, out?.code.orEmpty())
                    Text(stringResource(R.string.near_same_code), color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp)
                    Spacer(Modifier.height(12.dp))
                    var on by remember { mutableStateOf(NearSendService.remember) }
                    RememberRow(ink, on) {
                        on = it
                        NearSendService.remember = it
                    }
                }
                2 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val o = out
                    val said = if (o == null) "" else if (o.said != null) o.said else if (o.total > 0)
                        "${NearText.size(this@ShareToPcActivity, o.sent)} / ${NearText.size(this@ShareToPcActivity, o.total)}" else NearText.size(this@ShareToPcActivity, o.sent)
                    Say(ink, said, stringResource(R.string.near_may_close))
                    Spacer(Modifier.height(14.dp))
                    LoxyGlassButton(stringResource(R.string.near_stop), { NearSendService.cancel() })
                }
                3 -> Say(ink, NearText.reason(this@ShareToPcActivity, out?.reason.orEmpty()), stringResource(R.string.near_tap_again))
                4 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Say(ink, stringResource(R.string.near_bt_off), stringResource(R.string.near_bt_off_more))
                    Spacer(Modifier.height(12.dp))
                    LoxyGlassButton(stringResource(R.string.near_bt_on), ::turnOn, primary = true)
                }
                5 -> Say(ink, stringResource(R.string.near_looking), stringResource(R.string.near_looking_more))
                else -> Box(Modifier)
            }
        }
    }

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("MissingPermission")
    private fun turnOn() {
        val a = getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!a.enable()) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    companion object {
        /** The computer is meant, without asking (a drop on the island). */
        const val TO_PC = "com.cove.bridge.TO_PC"
        /** The island lives in SystemUI. */
        private const val ISLAND = "com.android.systemui"

        private fun files(i: Intent): List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }.filter { it.scheme == "content" }
    }
}
