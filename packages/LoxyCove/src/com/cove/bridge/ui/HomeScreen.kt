package com.cove.bridge.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.R
import com.cove.bridge.data.CoveUiState
import com.cove.bridge.data.LinkState
import com.cove.bridge.data.PcFeedItem
import com.cove.bridge.service.CoveBridgeService
import com.loxy.common.LoxyDesign
import com.loxy.kit.Bar
import com.loxy.kit.Card
import com.loxy.kit.GroupTitle
import com.loxy.kit.Ink
import com.loxy.kit.Line
import com.loxy.kit.RoundAction
import com.loxy.kit.RoundIcon
import com.loxy.kit.Swap
import com.loxy.kit.WriteField
import com.loxy.kit.rememberInk
import com.loxy.kit.solid
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/** What Cove still needs from the user. */
internal class Needs(val notifications: Boolean, val listener: Boolean, val bluetooth: Boolean)

internal interface HomeActions {
    fun add()
    fun pad()
    fun screen()
    fun forget()
    fun pickFiles()
    fun sendClipboard()
    fun open(item: PcFeedItem)
    fun share(item: PcFeedItem)
    fun copy(text: String)
    fun allowNotifications()
    fun allowListener()
    fun allowBluetooth()
}

/** The computer: what it is doing, what can be sent to it, what came from it. */
@Composable
internal fun CoveHomeScreen(state: CoveUiState, pairedName: String?, needs: Needs, acts: HomeActions) {
    val ink = rememberInk()
    val list = rememberLazyListState()
    val here = state.linkState == LinkState.Connected
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    LazyColumn(
        Modifier.fillMaxSize().background(ink.ground), list,
        contentPadding = PaddingValues(12.dp, bars.calculateTopPadding(), 12.dp, bars.calculateBottomPadding() + 28.dp)
    ) {
        item("top") {
            Head(state, pairedName, ink, Modifier.graphicsLayer {
                // the head goes back while the list comes over it
                val gone = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
                translationY = gone * 0.45f
                alpha = (1f - gone / (size.height * 0.7f)).coerceIn(0f, 1f)
            })
        }
        item("acts") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceEvenly) {
                RoundAction(ink, ParcaSembol.YUKLE, stringResource(R.string.home_files), here, Modifier.weight(1f), strong = true) { acts.pickFiles() }
                RoundAction(ink, ParcaSembol.YAPISTIR, stringResource(R.string.home_clipboard), here, Modifier.weight(1f)) { acts.sendClipboard() }
                // a computer that is there gets used, one that is not there yet gets paired; a second one through the sheet below
                if (here) RoundAction(
                    ink, ParcaSembol.DIZUSTU, stringResource(if (state.screenShown) R.string.screen_stop else R.string.screen_show), true,
                    Modifier.weight(1f), strong = state.screenShown
                ) { acts.screen() }
                if (here) RoundAction(ink, ParcaSembol.FARE, stringResource(R.string.pad_title), true, Modifier.weight(1f)) { acts.pad() }
                else RoundAction(ink, ParcaSembol.ARTI, stringResource(R.string.home_pair), true, Modifier.weight(1f), strong = pairedName == null) { acts.add() }
            }
            Spacer(Modifier.height(20.dp))
        }
        state.activeTransfer?.let { t ->
            item("transfer") {
                Card(ink, Modifier.animateItem()) {
                    Column(Modifier.padding(20.dp, 16.dp)) {
                        Text(t.fileName, color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(10.dp))
                        Bar(ink, t.progress)
                        Spacer(Modifier.height(7.dp))
                        Text(t.detail, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (here) item("note") {
            var note by remember { mutableStateOf("") }
            val send = { if (CoveBridgeService.activeInstance?.sendQuickNoteToPc(note.trim()) == true) note = "" }
            WriteField(
                ink, note, stringResource(R.string.home_note), Modifier.fillMaxWidth(), KeyboardOptions(imeAction = ImeAction.Send), send,
                end = { RoundIcon(ink, ParcaSembol.GONDER, stringResource(R.string.home_send), filled = true, enabled = note.isNotBlank(), onTap = send) }
            ) { note = it }
            Spacer(Modifier.height(12.dp))
        }
        state.pcMedia?.let { m ->
            item("pc_media") {
                MediaCard(
                    ink, m, state.pcPower.pcName, stringResource(R.string.home_to_phone), Modifier.animateItem(),
                    onCommand = { CoveBridgeService.activeInstance?.sendPcMediaCommand(it) },
                    onHand = { CoveBridgeService.activeInstance?.bringPcMediaToPhone(m) }
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        val mine = state.phoneMedia
        if (here && mine != null) item("phone_media") {
            MediaCard(
                ink, mine, stringResource(R.string.home_this_phone), stringResource(R.string.home_to_pc), Modifier.animateItem(), onCommand = null,
                onHand = { CoveBridgeService.activeInstance?.pushPhoneMediaToPc() }
            )
            Spacer(Modifier.height(12.dp))
        }
        if (!needs.notifications || !needs.listener || !needs.bluetooth) item("needs") {
            GroupTitle(ink, stringResource(R.string.home_needs))
            Card(ink) {
                val go = stringResource(R.string.near_bt_on)
                if (!needs.listener) Line(ink, ParcaSembol.ZIL, stringResource(R.string.need_listener), stringResource(R.string.need_listener_more), acts::allowListener) { Go(ink, go) }
                if (!needs.bluetooth) Line(ink, ParcaSembol.BLUETOOTH, stringResource(R.string.need_bluetooth), stringResource(R.string.need_bluetooth_more), acts::allowBluetooth) { Go(ink, go) }
                if (!needs.notifications) Line(ink, ParcaSembol.ZIL, stringResource(R.string.need_notifications), stringResource(R.string.need_notifications_more), acts::allowNotifications) { Go(ink, go) }
            }
        }
        item("came") { GroupTitle(ink, stringResource(R.string.home_came)) }
        if (state.feed.isEmpty()) {
            item("nothing") {
                Card(ink) {
                    Text(
                        stringResource(R.string.home_nothing), Modifier.fillMaxWidth().padding(28.dp, 26.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp,
                        lineHeight = 19.sp, textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            itemsIndexed(state.feed, { _, f -> f.id }) { i, f ->
                Feed(ink, f, i == 0, i == state.feed.lastIndex, acts, Modifier.animateItem())
            }
        }
        if (pairedName != null) item("forget") {
            Spacer(Modifier.height(22.dp))
            Card(ink) {
                if (here) Line(ink, null, stringResource(R.string.home_pair_other), null, acts::add)
                Line(ink, null, stringResource(R.string.home_forget, pairedName), stringResource(R.string.home_forget_more), acts::forget)
            }
        }
    }
}

@Composable
private fun Go(ink: Ink, text: String) = Text(text, color = ink.words, fontSize = LoxyDesign.TYPE_BUTTON.sp, fontWeight = FontWeight.SemiBold)

/** One circle for the computer; its battery is the ring round it. */
@Composable
private fun Head(state: CoveUiState, pairedName: String?, ink: Ink, modifier: Modifier) {
    val here = state.linkState == LinkState.Connected
    val battery = state.pcPower.takeIf { here && it.hasBattery }
    val level by animateFloatAsState((battery?.batteryLevel ?: 0) / 100f, spring(1f, 60f), label = "battery")
    val ring by animateFloatAsState(if (battery != null) 1f else 0f, spring(1f, 200f), label = "ring")
    val on by animateFloatAsState(if (here) 1f else 0f, spring(0.8f, 200f), label = "here")
    Column(modifier.fillMaxWidth().padding(top = 44.dp, bottom = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(128.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 5.dp.toPx()
                val at = Offset(w / 2, w / 2)
                val box = Size(size.width - w, size.height - w)
                drawArc(ink.text.copy(alpha = 0.10f * ring), 0f, 360f, false, at, box, style = Stroke(w))
                if (ring > 0.01f) drawArc(
                    (if ((battery?.batteryLevel ?: 100) <= 15 && battery?.isCharging != true) LOW else ink.accent).copy(alpha = ring),
                    -90f, 360f * level, false, at, box, style = Stroke(w, cap = StrokeCap.Round)
                )
            }
            Box(Modifier.size(104.dp).graphicsLayer { scaleX = 0.94f + 0.06f * on; scaleY = scaleX }.solid(ink.card), Alignment.Center) {
                Sign(ParcaSembol.DIZUSTU, 48.dp, ink.text, Modifier.graphicsLayer { alpha = 0.42f + 0.58f * on })
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            if (here) state.pcPower.pcName else pairedName ?: stringResource(R.string.app_name), color = ink.text, fontSize = LoxyDesign.TYPE_VIEWING_TITLE.sp, lineHeight = 40.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        val said = when (state.linkState) {
            LinkState.Connected -> state.activeTransport + when {
                battery == null -> ""
                battery.isCharging -> " · " + stringResource(R.string.home_charging, battery.batteryLevel)
                else -> " · " + stringResource(R.string.home_battery, battery.batteryLevel)
            }
            LinkState.Discovering -> stringResource(R.string.home_looking)
            LinkState.Connecting -> stringResource(R.string.near_step_connecting)
            LinkState.Disconnected -> stringResource(if (pairedName == null) R.string.home_no_pc else R.string.home_away)
        }
        Swap(said) { Text(it, color = ink.soft, fontSize = LoxyDesign.TYPE_VIEWING_SUBTITLE.sp, textAlign = TextAlign.Center) }
    }
}

private val LOW
    get() = Color(com.loxy.common.LoxyColors.pick(com.loxy.common.LoxyColors.RED, true))

@Composable
private fun Feed(ink: Ink, item: PcFeedItem, first: Boolean, last: Boolean, acts: HomeActions, modifier: Modifier) {
    Card(ink, modifier, first, last) {
        if (item.file != null) {
            Line(ink, ParcaSembol.DOSYA, item.title, item.subtitle, { acts.open(item) }) {
                RoundIcon(ink, ParcaSembol.PAYLAS, stringResource(R.string.near_share)) { acts.share(item) }
            }
        } else {
            Line(ink, ParcaSembol.NOT_KAGIT, item.title, item.subtitle, { item.rawText?.let(acts::copy) }) {
                RoundIcon(ink, ParcaSembol.KOPYALA, stringResource(R.string.near_copy)) { item.rawText?.let(acts::copy) }
            }
        }
    }
}
