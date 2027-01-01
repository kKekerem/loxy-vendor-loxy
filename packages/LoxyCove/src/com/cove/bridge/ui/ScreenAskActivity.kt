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
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.service.CoveBridgeService
import com.loxy.common.LoxySheetView
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.LoxyKitSwitch
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/** The computer wants to show this phone's screen: once, always, or not. Opened from the notification. */
class ScreenAskActivity : ComponentActivity() {
    private lateinit var sheet: LoxySheetView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (CoveBridgeService.screenWanted.value == 0) {
            finish()
            return
        }
        window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this)
        setContentView(root)
        sheet = LoxySheetView(this).apply {
            setFitToContent()
            setTitle(CoveStateStore.state.value.pcPower.pcName)
            setListener(object : LoxySheetView.Listener {
                override fun onDismissed(sheet: LoxySheetView) {
                    finish()
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            })
            setContent(ComposeView(this@ScreenAskActivity).apply { setContent { Page() } })
        }
        sheet.show(root, 0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = sheet.dismiss()
        })
    }

    @Composable
    private fun Page() {
        val ink = rememberInk()
        val wanted by CoveBridgeService.screenWanted.collectAsState()
        // answered on the notification, or the computer gave up
        LaunchedEffect(wanted) { if (wanted == 0) sheet.dismiss() }
        var always by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(24.dp, 10.dp, 24.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(76.dp).background(ink.plate, CircleShape), Alignment.Center) {
                Sign(ParcaSembol.DIZUSTU, 36.dp, ink.text)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.screen_ask), color = ink.text, fontSize = com.loxy.common.LoxyDesign.TYPE_TITLE.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(5.dp))
            Text(stringResource(R.string.screen_ask_more), color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_BODY.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(stringResource(R.string.screen_always), Modifier.weight(1f), color = ink.text, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW.sp)
                LoxyKitSwitch(always, { always = it })
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                LoxyGlassButton(stringResource(R.string.near_no), { answer(false, false) }, Modifier.weight(1f).height(52.dp))
                LoxyGlassButton(stringResource(R.string.screen_yes), { answer(true, always) }, Modifier.weight(1f).height(52.dp), primary = true)
            }
        }
    }

    private fun answer(yes: Boolean, always: Boolean) {
        CoveBridgeService.activeInstance?.screenAnswer(yes, always) ?: sheet.dismiss()
    }
}
