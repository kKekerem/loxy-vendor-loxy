package com.cove.bridge.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.R
import com.cove.bridge.near.NearPhone
import com.loxy.common.LoxyDesign
import com.loxy.kit.Card
import com.loxy.kit.Line
import com.loxy.kit.RoundIcon
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol

/** The phones that may send without the number (Settings > Cove). */
class KnownActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        val phone = NearPhone.of(this)
        setContent {
            val ink = rememberInk()
            var known by remember { mutableStateOf(phone.friends) }
            val bars = WindowInsets.safeDrawing.asPaddingValues()
            LazyColumn(
                Modifier.fillMaxSize().background(ink.ground),
                contentPadding = PaddingValues(12.dp, bars.calculateTopPadding(), 12.dp, bars.calculateBottomPadding() + 28.dp)
            ) {
                item("title") {
                    Text(
                        stringResource(R.string.known_title), Modifier.fillMaxWidth().padding(20.dp, 72.dp, 20.dp, 40.dp), color = ink.text,
                        fontSize = LoxyDesign.TYPE_VIEWING_TITLE.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                    )
                }
                if (known.isEmpty()) item("none") {
                    Card(ink) {
                        Text(
                            stringResource(R.string.known_none), Modifier.fillMaxWidth().padding(28.dp, 26.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp,
                            lineHeight = 19.sp, textAlign = TextAlign.Center
                        )
                    }
                }
                itemsIndexed(known, { _, k -> k.id }) { i, k ->
                    Card(ink, Modifier.animateItem(), i == 0, i == known.lastIndex) {
                        Line(ink, ParcaSembol.AKILLI_TELEFON, k.name, null, null) {
                            RoundIcon(ink, ParcaSembol.KAPAT, stringResource(R.string.known_forget)) {
                                phone.forget(k.id)
                                known = phone.friends
                            }
                        }
                    }
                }
                item("more") {
                    Text(
                        stringResource(R.string.known_more), Modifier.padding(24.dp, 14.dp), color = ink.soft,
                        fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp
                    )
                }
            }
        }
    }
}
