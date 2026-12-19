package com.cove.bridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cove.bridge.data.DiscoveredPc

@Composable
fun PairingDialog(
    discoveredPcs: List<DiscoveredPc>,
    initialHost: String,
    isPairing: Boolean,
    errorText: String?,
    onScan: () -> Unit,
    onPair: (host: String, port: Int, pin: String) -> Unit,
    onDismiss: () -> Unit
) {
    var manualHost by remember { mutableStateOf(initialHost) }
    var pin by remember { mutableStateOf("") }

    Dialog(onDismissRequest = { if (!isPairing) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CoveColors.Surface,
            border = BorderStroke(1.dp, CoveColors.HairlineStrong)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Bilgisayar Eşleştir",
                        color = CoveColors.InkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LoxyGlassButton(text = "Tara", onClick = onScan, enabled = !isPairing, textSizeSp = 14f)
                }

                Spacer(Modifier.height(8.dp))

                if (discoveredPcs.isNotEmpty()) {
                    Text(
                        "BULUNAN BİLGİSAYARLAR",
                        color = CoveColors.InkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    discoveredPcs.forEach { pc ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clickable(enabled = !isPairing) {
                                    manualHost = pc.host
                                    onPair(pc.host, pc.port, pin)
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = CoveColors.SurfaceElevated,
                            border = BorderStroke(1.dp, CoveColors.Hairline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(CoveColors.SignalGreen, CircleShape)
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 10.dp)
                                ) {
                                    Text(
                                        pc.pcName,
                                        color = CoveColors.InkPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        when {
                                            pc.viaBluetooth -> "Bluetooth ile bulundu · ${pc.host}"
                                            pc.isUsb -> "USB Doğrudan Bağlantı"
                                            else -> "${pc.host}:${pc.port}"
                                        },
                                        color = CoveColors.InkSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    "Bağlan",
                                    color = CoveColors.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                val textFieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CoveColors.InkSecondary,
                    unfocusedBorderColor = CoveColors.HairlineStrong,
                    focusedTextColor = CoveColors.InkPrimary,
                    unfocusedTextColor = CoveColors.InkPrimary,
                    cursorColor = CoveColors.InkPrimary
                )

                OutlinedTextField(
                    value = manualHost,
                    onValueChange = { manualHost = it },
                    label = { Text("PC IP Adresi (veya 127.0.0.1)", color = CoveColors.InkMuted, fontSize = 12.sp) },
                    singleLine = true,
                    colors = textFieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text("6 Haneli PIN (isteğe bağlı — boş bırakırsan çentikten onayla)", color = CoveColors.InkMuted, fontSize = 11.sp) },
                    singleLine = true,
                    colors = textFieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errorText.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(errorText, color = CoveColors.SignalRed, fontSize = 12.sp)
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LoxyGlassButton(text = "Vazgeç", onClick = onDismiss, enabled = !isPairing)
                    Spacer(Modifier.size(8.dp))
                    LoxyGlassButton(
                        text = if (isPairing) "Eşleştiriliyor…" else "Eşleştir",
                        primary = true,
                        enabled = !isPairing && (manualHost.isNotBlank() || discoveredPcs.isNotEmpty()),
                        onClick = {
                            val target = manualHost.trim().ifBlank { discoveredPcs.firstOrNull()?.host.orEmpty() }
                            if (target.isNotBlank()) onPair(target, 47831, pin)
                        },
                    )
                }
            }
        }
    }
}
