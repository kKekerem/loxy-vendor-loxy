package com.cove.bridge.ui

import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cove.bridge.R
import com.cove.bridge.near.NearQuestion
import com.cove.bridge.near.NearStation
import com.cove.bridge.near.NearText
import com.loxy.common.LoxySheetView
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/** Somebody wants to send something: who, what, the number to compare, yes or no. Opened from the notification. */
class NearAskActivity : ComponentActivity() {
    private lateinit var sheet: LoxySheetView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val question = NearStation.question.value
        if (question == null) {
            finish()
            return
        }
        window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this)
        setContentView(root)
        sheet = LoxySheetView(this).apply {
            setFitToContent()
            setTitle(question.peer.name)
            setListener(object : LoxySheetView.Listener {
                override fun onDismissed(sheet: LoxySheetView) {
                    finish()
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            })
            setContent(ComposeView(this@NearAskActivity).apply { setContent { Page(question) } })
        }
        sheet.show(root, 0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = sheet.dismiss()
        })
    }

    @Composable
    private fun Page(q: NearQuestion) {
        val ink = rememberInk()
        val now by NearStation.question.collectAsState()
        // answered on the notification, or the sender gave up
        LaunchedEffect(now) { if (now !== q) sheet.dismiss() }
        var keep by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(24.dp, 10.dp, 24.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(76.dp).background(ink.plate, CircleShape), Alignment.Center) {
                Sign(ParcaSembol.AKILLI_TELEFON, 36.dp, ink.text)
            }
            Spacer(Modifier.height(12.dp))
            Text(q.peer.name, color = ink.text, fontSize = com.loxy.common.LoxyDesign.TYPE_TITLE.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(3.dp))
            Text(
                stringResource(R.string.near_ask_text, NearText.offer(this@NearAskActivity, q.offer)), color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_BODY.sp,
                lineHeight = 21.sp, textAlign = TextAlign.Center
            )
            if (!q.peer.known) {
                Spacer(Modifier.height(18.dp))
                Code(ink, q.peer.code)
                Text(stringResource(R.string.near_same_code), color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp)
                Spacer(Modifier.height(18.dp))
                RememberRow(ink, keep) { keep = it }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoxyGlassButton(stringResource(R.string.near_no), { q.reply(yes = false, remember = false) }, Modifier.weight(1f).height(52.dp))
                LoxyGlassButton(stringResource(R.string.near_yes), { q.reply(yes = true, remember = keep) }, Modifier.weight(1f).height(52.dp), primary = true)
            }
        }
    }
}
