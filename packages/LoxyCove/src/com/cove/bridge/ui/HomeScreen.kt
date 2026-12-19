package com.cove.bridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.CoveUiState
import com.cove.bridge.data.LinkState
import com.cove.bridge.data.PcFeedItem
import com.cove.bridge.service.CoveBridgeService
import kotlinx.coroutines.launch

@Composable
fun CoveHomeScreen(
    state: CoveUiState,
    prefs: CovePrefs,
    notifPermOk: Boolean,
    listenerPermOk: Boolean,
    blePermOk: Boolean,
    onRequestNotifPerm: () -> Unit,
    onRequestBlePerm: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onPickFiles: () -> Unit,
    onSendClipboard: () -> Unit,
    onOpenFeedFile: (PcFeedItem) -> Unit,
    onShareFeedFile: (PcFeedItem) -> Unit,
    onCopyText: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var showPairing by remember { mutableStateOf(false) }
    var isPairing by remember { mutableStateOf(false) }
    var pairError by remember { mutableStateOf<String?>(null) }
    var mirrorEnabled by remember { mutableStateOf(prefs.mirrorNotifications) }
    var quickNote by remember { mutableStateOf("") }

    val connected = state.linkState == LinkState.Connected

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CoveColors.Obsidian)
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CoveColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(if (connected) CoveColors.SignalGreen else CoveColors.InkMuted, CircleShape)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("Cove", color = CoveColors.InkPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)
                }

                LoxyGlassButton(
                    text = if (connected) "Cihazlar" else "PC Eşleştir",
                    icon = Icons.Rounded.Devices,
                    textSizeSp = 14f,
                    onClick = {
                        pairError = null
                        showPairing = true
                        scope.launch { CoveBridgeService.activeInstance?.scanForPcsNow() }
                    },
                )
            }
        }

        // One-tap instant connect strip when a PC is auto-discovered on LAN/USB
        if (!connected && state.discoveredPcs.isNotEmpty()) {
            val pc = state.discoveredPcs.first()
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CoveColors.SurfaceElevated,
                    border = BorderStroke(1.dp, CoveColors.SignalGreen.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !isPairing) {
                        scope.launch {
                            isPairing = true
                            CoveBridgeService.activeInstance?.pairWithPc(pc.host, pc.port, "")
                            isPairing = false
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(8.dp).background(CoveColors.SignalGreen, CircleShape))
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text("${pc.pcName} bulundu", color = CoveColors.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isPairing) "PC çentiğinden onay bekleniyor..."
                                else if (pc.viaBluetooth) "Bluetooth ile bulundu · Wi-Fi aktarımı hazır"
                                else if (pc.isUsb) "USB kablosu üzerinden tek dokunuşla eşleştir"
                                else "${pc.host} · Dokun ve çentikten onayla",
                                color = CoveColors.InkSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Text(if (isPairing) "..." else "Bağlan", color = CoveColors.SignalGreen, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Live PC Bridge Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CoveColors.Surface,
                border = BorderStroke(1.dp, CoveColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (connected) state.pcPower.pcName else "PC Bağlı Değil",
                                color = CoveColors.InkPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            val sub = when (state.linkState) {
                                LinkState.Connected -> "${state.activeTransport} · ${state.activeHost}"
                                LinkState.Discovering -> "Ağdaki bilgisayarlar aranıyor..."
                                LinkState.Connecting -> "Bağlanılıyor..."
                                LinkState.Disconnected -> state.lastError ?: "Eşleştirme bekleniyor"
                            }
                            Text(sub, color = CoveColors.InkSecondary, fontSize = 12.sp)
                        }
                        if (connected && state.pcPower.hasBattery) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CoveColors.SurfaceElevated,
                                border = BorderStroke(1.dp, CoveColors.Hairline)
                            ) {
                                Text(
                                    "PC %${state.pcPower.batteryLevel}" + if (state.pcPower.isCharging) " ⚡" else "",
                                    color = if (state.pcPower.isCharging) CoveColors.SignalGreen else CoveColors.InkPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    state.activeTransfer?.let { tx ->
                        Spacer(Modifier.height(12.dp))
                        Text(tx.fileName, color = CoveColors.InkPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { tx.progress },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = CoveColors.SignalBlue,
                            trackColor = CoveColors.Hairline
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(tx.detail, color = CoveColors.InkMuted, fontSize = 11.sp)
                    }

                    Spacer(Modifier.height(14.dp))

                    LoxyGlassButton(
                        text = "PC Çentiğine Dosya Gönder",
                        icon = Icons.Rounded.UploadFile,
                        primary = true,
                        enabled = connected,
                        onClick = onPickFiles,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LoxyGlassButton(
                            text = "Panoyu At",
                            icon = Icons.Rounded.ContentPasteGo,
                            textSizeSp = 14f,
                            enabled = connected,
                            onClick = onSendClipboard,
                            modifier = Modifier.weight(1f).height(48.dp),
                        )

                        // a capsule (item 269: nothing square), the system switch inside
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CoveColors.SurfaceElevated,
                            border = BorderStroke(1.dp, CoveColors.Hairline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Bildirimler", color = CoveColors.InkSecondary, fontSize = 11.5.sp)
                                LoxyCoveSwitch(
                                    checked = mirrorEnabled,
                                    onCheckedChange = { mirrorEnabled = it; prefs.mirrorNotifications = it },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live PC Now Playing & Handoff Card (any PC app: Spotify, Chrome, YouTube, VLC...)
        state.pcMedia?.let { media ->
            item {
                PcMediaCard(
                    media = media,
                    deviceLabel = state.pcPower.pcName,
                    handoffLabel = "Telefona Getir",
                    onCommand = { cmd -> CoveBridgeService.activeInstance?.sendPcMediaCommand(cmd) },
                    onHandoff = { CoveBridgeService.activeInstance?.bringPcMediaToPhone(media) }
                )
            }
        }

        if (connected && state.phoneMedia != null) {
            val pm = state.phoneMedia
            item {
                PcMediaCard(
                    media = pm, deviceLabel = "Bu Telefon", handoffLabel = "PC'ye Geçir",
                    onCommand = { CoveBridgeService.activeInstance?.onMediaNotificationHint() },
                    onHandoff = { CoveBridgeService.activeInstance?.pushPhoneMediaToPc() },
                    showTransportButtons = false
                )
            }
        }

        if (!listenerPermOk || !notifPermOk || !blePermOk) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CoveColors.Surface,
                    border = BorderStroke(1.dp, CoveColors.SignalAmber.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("GEREKLİ İZİNLER", color = CoveColors.SignalAmber, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                        if (!listenerPermOk) {
                            PermissionRow("Bildirim & Medya Erişimi", "Bildirimler, yanıtlar ve çalan müzik kontrolü için", onOpenListenerSettings)
                        }
                        if (!blePermOk) {
                            PermissionRow("Bluetooth Keşif İzni", "Yakındaki PC'leri Bluetooth ile bulup Wi-Fi'dan dosya atmak için", onRequestBlePerm)
                        }
                        if (!notifPermOk) {
                            PermissionRow("Bildirim Gösterme", "PC'den gelen dosya ve not uyarıları için", onRequestNotifPerm)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickNote,
                    onValueChange = { quickNote = it },
                    placeholder = { Text("PC çentiğine hızlı not veya link yaz...", color = CoveColors.InkMuted, fontSize = 12.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CoveColors.InkSecondary,
                        unfocusedBorderColor = CoveColors.Hairline,
                        focusedContainerColor = CoveColors.Surface,
                        unfocusedContainerColor = CoveColors.Surface,
                        focusedTextColor = CoveColors.InkPrimary,
                        unfocusedTextColor = CoveColors.InkPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (quickNote.isNotBlank() && CoveBridgeService.activeInstance?.sendQuickNoteToPc(quickNote.trim()) == true) {
                            quickNote = ""
                        }
                    },
                    enabled = connected && quickNote.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (connected && quickNote.isNotBlank()) CoveColors.InkPrimary else CoveColors.SurfaceElevated)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        null,
                        tint = if (connected && quickNote.isNotBlank()) CoveColors.Obsidian else CoveColors.InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        item {
            Text(
                "PC'DEN GELENLER",
                color = CoveColors.InkMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (state.feed.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CoveColors.Surface,
                    border = BorderStroke(1.dp, CoveColors.Hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "PC çentiğine sürüklediğin dosyalar ve bilgisayar notları anında burada belirir.\nAyrıca herhangi bir uygulamada Paylaş → PC'ye Gönder (Cove) diyebilirsin.",
                        color = CoveColors.InkMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(state.feed, key = { it.id }) { item ->
                FeedCard(item, { onOpenFeedFile(item) }, { onShareFeedFile(item) }, { item.rawText?.let(onCopyText) })
            }
        }
    }

    if (showPairing) {
        PairingDialog(
            discoveredPcs = state.discoveredPcs,
            initialHost = prefs.pcHost,
            isPairing = isPairing,
            errorText = pairError,
            onScan = { scope.launch { CoveBridgeService.activeInstance?.scanForPcsNow() } },
            onPair = { host, port, pin ->
                scope.launch {
                    isPairing = true
                    pairError = null
                    val res = CoveBridgeService.activeInstance?.pairWithPc(host, port, pin)
                    isPairing = false
                    if (res?.approved == true) showPairing = false
                    else pairError = res?.error ?: "Eşleştirme reddedildi veya zaman aşımına uğradı"
                }
            },
            onDismiss = { showPairing = false }
        )
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CoveColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.NotificationsActive, null, tint = CoveColors.SignalAmber, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, color = CoveColors.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = CoveColors.InkSecondary, fontSize = 11.sp)
        }
        Text("Aç", color = CoveColors.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FeedCard(item: PcFeedItem, onOpen: () -> Unit, onShare: () -> Unit, onCopy: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CoveColors.Surface,
        border = BorderStroke(1.dp, CoveColors.Hairline),
        modifier = Modifier.fillMaxWidth().clickable { if (item.file != null) onOpen() else onCopy() }
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(CoveColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (item.file != null) Icons.AutoMirrored.Rounded.InsertDriveFile else Icons.Rounded.ContentCopy,
                    null,
                    tint = CoveColors.InkPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(item.title, color = CoveColors.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, color = CoveColors.InkSecondary, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (item.file != null) {
                IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, "Paylaş", tint = CoveColors.InkSecondary, modifier = Modifier.size(18.dp)) }
            } else {
                IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, "Kopyala", tint = CoveColors.InkSecondary, modifier = Modifier.size(17.dp)) }
            }
        }
    }
}
