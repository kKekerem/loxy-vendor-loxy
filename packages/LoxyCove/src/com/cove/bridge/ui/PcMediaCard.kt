package com.cove.bridge.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.data.PcMediaInfo

@Composable
fun PcMediaCard(
    media: PcMediaInfo,
    deviceLabel: String,
    handoffLabel: String,
    onCommand: (String) -> Unit,
    onHandoff: () -> Unit,
    showTransportButtons: Boolean = true
) {
    val (bmp, edgeColors) = remember(media.artworkHash, media.artworkBase64) {
        decodeArtworkAndEdges(media.artworkBase64)
    }

    val borderBrush = Brush.horizontalGradient(
        colors = listOf(
            edgeColors.first.copy(alpha = 0.72f),
            edgeColors.second.copy(alpha = 0.72f)
        )
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CoveColors.Obsidian,
        border = BorderStroke(1.2.dp, borderBrush),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            edgeColors.first.copy(alpha = 0.11f),
                            Color.Transparent,
                            edgeColors.second.copy(alpha = 0.11f)
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(CoveColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(50.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = CoveColors.InkSecondary, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "$deviceLabel · ${media.sourceApp}",
                        color = edgeColors.first.copy(alpha = 0.95f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        media.title,
                        color = CoveColors.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (media.artist.isNotBlank()) {
                        Text(
                            media.artist,
                            color = CoveColors.InkSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showTransportButtons) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { onCommand("previous") }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.SkipPrevious, "Önceki", tint = CoveColors.InkPrimary, modifier = Modifier.size(22.dp))
                        }
                        IconButton(
                            onClick = { onCommand("play_pause") },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(CoveColors.InkPrimary)
                        ) {
                            Icon(
                                if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                "Oynat/Duraklat",
                                tint = CoveColors.Obsidian,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(onClick = { onCommand("next") }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Sonraki", tint = CoveColors.InkPrimary, modifier = Modifier.size(22.dp))
                        }
                    }
                } else {
                    Text(
                        if (media.isPlaying) "Çalıyor" else "Duraklatıldı",
                        color = CoveColors.InkSecondary,
                        fontSize = 12.sp
                    )
                }

                LoxyGlassButton(text = handoffLabel, onClick = onHandoff, textSizeSp = 14f)
            }
        }
    }
}

private fun decodeArtworkAndEdges(base64: String?): Pair<Bitmap?, Pair<Color, Color>> {
    val fallback = CoveColors.HairlineStrong to CoveColors.HairlineStrong
    if (base64.isNullOrBlank()) return null to fallback
    return try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null to fallback
        val left = sampleHalfColor(bmp, 0, bmp.width / 2)
        val right = sampleHalfColor(bmp, bmp.width / 2, bmp.width)
        bmp to (left to right)
    } catch (_: Exception) {
        null to fallback
    }
}

private fun sampleHalfColor(bmp: Bitmap, x0: Int, x1: Int): Color {
    var sr = 0L; var sg = 0L; var sb = 0L; var n = 0L
    val stepX = ((x1 - x0) / 10).coerceAtLeast(1)
    val stepY = (bmp.height / 10).coerceAtLeast(1)
    var y = 0
    while (y < bmp.height) {
        var x = x0
        while (x < x1) {
            val px = bmp.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val w = 1L + (max - min).toLong() * 3L
            sr += r * w; sg += g * w; sb += b * w; n += w
            x += stepX
        }
        y += stepY
    }
    if (n <= 0) return CoveColors.HairlineStrong
    val r = (sr / n).toInt().coerceIn(70, 245)
    val g = (sg / n).toInt().coerceIn(70, 245)
    val b = (sb / n).toInt().coerceIn(70, 245)
    return Color(r, g, b)
}
