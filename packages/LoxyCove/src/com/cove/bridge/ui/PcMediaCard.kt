package com.cove.bridge.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cove.bridge.R
import com.cove.bridge.data.PcMediaInfo
import com.loxy.common.LoxyDesign
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.loxy.kit.Card
import com.loxy.kit.Ink
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.RoundIcon
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/** What plays on [device], its buttons, and the step to the other one. */
@Composable
internal fun MediaCard(
    ink: Ink, media: PcMediaInfo, device: String, hand: String, modifier: Modifier = Modifier, onCommand: ((String) -> Unit)?, onHand: () -> Unit
) {
    val cover by produceState<ImageBitmap?>(null, media.artworkHash, media.artworkBase64) {
        val code = media.artworkBase64
        value = if (code.isNullOrBlank()) null else withContext(Dispatchers.Default) {
            runCatching {
                val b = Base64.decode(code, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Card(ink, modifier) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 20.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(24.dp)).background(ink.plate), Alignment.Center) { // parca: albüm kapağı
                val c = cover
                if (c != null) Image(c, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Sign(ParcaSembol.MUZIK, 28.dp, ink.text)
            }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(media.title, color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (media.artist.isNotBlank()) {
                    Text(media.artist, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("$device · ${media.sourceApp}", color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp, 14.dp, 16.dp, 16.dp).height(48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically
        ) {
            if (onCommand != null) {
                RoundIcon(ink, ParcaSembol.GERI_SAR, stringResource(R.string.media_previous), 44.dp) { onCommand("previous") }
                RoundIcon(
                    ink, if (media.isPlaying) ParcaSembol.DURAKLAT else ParcaSembol.OYNAT,
                    stringResource(if (media.isPlaying) R.string.media_pause else R.string.media_play), 48.dp, filled = true
                ) { onCommand("play_pause") }
                RoundIcon(ink, ParcaSembol.ILERI, stringResource(R.string.media_next), 44.dp) { onCommand("next") }
            }
            Spacer(Modifier.weight(1f))
            LoxyGlassButton(hand, onHand, textSizeSp = 14f)
        }
    }
}
