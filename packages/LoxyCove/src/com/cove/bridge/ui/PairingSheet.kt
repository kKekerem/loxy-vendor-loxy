package com.cove.bridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.R
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.near.NearOut
import com.cove.bridge.near.NearText
import com.cove.bridge.service.CoveBridgeService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.RoundIcon
import com.loxy.kit.Say
import com.loxy.kit.Swap
import com.loxy.kit.WriteField
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol

/** Computers around, one tap to pair; the computer asks its user at the notch. An address can be written for the rest. */
@Composable
internal fun PairingPage(onPaired: () -> Unit) {
    val ink = rememberInk()
    val state by CoveStateStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    var with by remember { mutableStateOf<NearOut?>(null) }
    // the question whether both screens show the same number
    var ask by remember { mutableStateOf<Pair<String, CompletableDeferred<Boolean>>?>(null) }
    var why by remember { mutableStateOf<String?>(null) }
    var host by remember { mutableStateOf("") }
    val busy = with?.over == false

    LaunchedEffect(Unit) {
        while (true) {
            CoveBridgeService.activeInstance?.scanForPcsNow()
            delay(1500)
        }
    }
    DisposableEffect(Unit) { onDispose { CoveBridgeService.activeInstance?.client?.stopPairing() } }
    val c = LocalContext.current
    fun pair(host: String, port: Int, name: String, old: Boolean = false) {
        if (busy) return
        val key = "$host:$port"
        with = NearOut(key, name, if (old) NearOut.Step.FAILED else NearOut.Step.ASKING)
        why = if (old) c.getString(R.string.pair_old) else null
        if (old) return
        scope.launch {
            val r = CoveBridgeService.activeInstance?.pairWithPc(host, port) { code ->
                val answer = CompletableDeferred<Boolean>()
                ask = code to answer
                answer.await().also { ask = null }
            }
            ask = null
            val ok = r?.name != null
            why = r?.reason?.let { NearText.reason(c, it) }
            with = with?.copy(step = if (ok) NearOut.Step.DONE else NearOut.Step.FAILED)
            if (ok) {
                delay(900)
                onPaired()
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(156.dp), Alignment.Center) {
            if (state.discoveredPcs.isEmpty()) {
                Calling(ink, icon = ParcaSembol.DIZUSTU)
            } else {
                LazyRow(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                    items(state.discoveredPcs, { "${it.host}:${it.port}" }) { pc ->
                        val mine = with?.takeIf { it.key == "${pc.host}:${pc.port}" }
                        Device(ink, pc.pcName, ParcaSembol.DIZUSTU, mine, busy && mine == null) { pair(pc.host, pc.port, pc.pcName, pc.old) }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 28.dp), Alignment.Center) {
            val step = with?.step
            val what = when {
                ask != null -> 4
                busy -> 1
                step == NearOut.Step.FAILED -> 2
                state.discoveredPcs.isEmpty() -> 3
                else -> 0
            }
            Swap(what) {
                when (it) {
                    4 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // stays readable while it leaves
                        val code = remember { ask?.first.orEmpty() }
                        Code(ink, code)
                        Text(stringResource(R.string.pair_code), color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp)
                    }
                    1 -> Say(ink, stringResource(R.string.pair_asking), stringResource(R.string.pair_asking_more))
                    2 -> Say(ink, stringResource(R.string.pair_failed), why ?: stringResource(R.string.near_why_timeout))
                    3 -> Say(ink, stringResource(R.string.home_looking), stringResource(R.string.pair_looking_more))
                    else -> Say(ink, stringResource(R.string.pair_pick))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val go = { if (host.isNotBlank()) pair(host.trim(), PORT, host.trim()) }
        Swap(ask != null, Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 24.dp)) { asked ->
            if (asked) {
                val q = remember { ask?.second }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoxyGlassButton(stringResource(R.string.pair_other), { q?.complete(false) }, Modifier.weight(1f).height(52.dp))
                    LoxyGlassButton(stringResource(R.string.pair_same), { q?.complete(true) }, Modifier.weight(1f).height(52.dp), primary = true)
                }
            } else WriteField(
                ink, host, stringResource(R.string.pair_address), Modifier.fillMaxWidth(),
                KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), go, ink.plate,
                end = { RoundIcon(ink, ParcaSembol.GONDER, stringResource(R.string.home_pair), filled = true, enabled = host.isNotBlank() && !busy, onTap = go) }
            ) { host = it }
        }
    }
}

private const val PORT = 47831
