package com.cove.bridge.ui

import android.os.Bundle
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.cove.bridge.R
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.LinkState
import com.cove.bridge.service.CoveBridgeService
import com.loxy.kit.CardShape
import com.loxy.kit.Ink
import com.loxy.kit.edge
import com.loxy.kit.rememberInk
import com.loxy.kit.solid
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/** This phone as the touchpad and the keyboard of the computer (item 289.2). */
class PadActivity : ComponentActivity() {
    private lateinit var pad: PadSurface
    private var touched by mutableStateOf(false)
    /** Ctrl, Alt, the Windows key: held until the next key, or until they are tapped again. */
    private var held by mutableStateOf(emptySet<Int>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        // nobody touches the phone while reading on the computer
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pad = PadSurface(this, { CoveBridgeService.activeInstance?.client?.hand(it) }) { touched = it }
        pad.held = { held.isNotEmpty() }
        pad.released = ::letGo
        pad.contentDescription = getString(R.string.pad_title)
        setContent { Page() }
    }

    override fun onStart() {
        super.onStart()
        CoveBridgeService.activeInstance?.page(true)
    }

    override fun onStop() {
        letGo()
        CoveBridgeService.activeInstance?.page(false)
        super.onStop()
    }

    private fun letGo() {
        for (k in held) pad.key(k, false)
        held = emptySet()
    }

    private fun hold(key: Int) {
        val on = key !in held
        // the Windows key alone opens the start menu; that is what a second tap means
        pad.key(key, on)
        held = if (on) held + key else held - key
    }

    private fun press(key: Int) {
        pad.press(key)
        letGo()
    }

    private fun type() {
        pad.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(pad, 0)
    }

    @Composable
    private fun Page() {
        val ink = rememberInk()
        val state by CoveStateStore.state.collectAsState()
        val refused by CoveBridgeService.padRefused.collectAsState()
        val here = state.linkState == LinkState.Connected
        val works = here && !refused
        Column(
            Modifier.fillMaxSize().background(ink.ground).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp, 8.dp, 12.dp, 10.dp),
            Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (here) state.pcPower.pcName else stringResource(R.string.pad_title), Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 0.dp),
                color = ink.text, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val lit by animateFloatAsState(if (touched && works) 1f else 0f, spring(1f, 500f), label = "lit")
            val shape = remember { CardShape() }
            Box(Modifier.weight(1f).fillMaxWidth().background(ink.card, shape).edge(ink.card), Alignment.Center) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = lit * 0.5f }.background(ink.plate, shape))
                val shown by animateFloatAsState(if (touched && works) 0f else 1f, spring(1f, 300f), label = "words")
                Text(
                    stringResource(if (!here) R.string.pad_away else if (refused) R.string.pad_refused else R.string.pad_how),
                    Modifier.padding(36.dp).graphicsLayer { alpha = shown }, color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
                )
                AndroidView({ pad }, Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Side(ink, 0, stringResource(R.string.pad_left), Modifier.weight(1f))
                Side(ink, 1, stringResource(R.string.pad_right), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Cap(ink, null, ParcaSembol.KLAVYE, stringResource(R.string.pad_type)) { type() }
                Cap(ink, "Esc") { press(PadSurface.VK_ESCAPE) }
                Cap(ink, "Tab") { press(PadSurface.VK_TAB) }
                Cap(ink, "Ctrl", on = PadSurface.VK_CONTROL in held) { hold(PadSurface.VK_CONTROL) }
                Cap(ink, "Alt", on = PadSurface.VK_MENU in held) { hold(PadSurface.VK_MENU) }
                Cap(ink, "Win", on = PadSurface.VK_LWIN in held) { hold(PadSurface.VK_LWIN) }
                Cap(ink, "←") { press(PadSurface.VK_LEFT) }
                Cap(ink, "↑") { press(PadSurface.VK_UP) }
                Cap(ink, "↓") { press(PadSurface.VK_DOWN) }
                Cap(ink, "→") { press(PadSurface.VK_RIGHT) }
                Cap(ink, "Del") { press(PadSurface.VK_DELETE) }
            }
        }
    }

    /** A button of the mouse: down as long as the finger is, so that the other hand can drag. */
    @Composable
    private fun Side(ink: Ink, which: Int, says: String, modifier: Modifier) {
        val touch = remember { MutableInteractionSource() }
        val pressed by touch.collectIsPressedAsState()
        androidx.compose.runtime.DisposableEffect(pressed) {
            if (pressed) pad.button(which, true)
            onDispose { if (pressed) pad.button(which, false) }
        }
        val light by animateFloatAsState(if (pressed) 1f else 0f, spring(1f, 900f), label = "side")
        Box(
            modifier.height(58.dp).solid(ink.card)
                .drawBehind { drawRoundRect(ink.plate.copy(alpha = ink.plate.alpha * light), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) } // parca: basılı ve seçili hali, gövde solid()
                .clickable(touch, null, onClickLabel = says, role = Role.Button) {},
            Alignment.Center
        ) { Text(says, color = ink.soft, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp) }
    }

    @Composable
    private fun Cap(ink: Ink, text: String?, icon: Int? = null, says: String? = null, on: Boolean = false, onTap: () -> Unit) {
        val touch = remember { MutableInteractionSource() }
        val pressed by touch.collectIsPressedAsState()
        val press by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.55f, 900f), label = "cap")
        val fill by animateFloatAsState(if (on) 1f else 0f, spring(1f, 700f), label = "on")
        Box(
            Modifier.graphicsLayer { scaleX = press; scaleY = press }.height(44.dp).widthIn(min = 52.dp).solid(ink.card)
                .drawBehind { drawRoundRect(ink.accent.copy(alpha = fill), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) } // parca: basılı ve seçili hali, gövde solid()
                .clickable(touch, null, role = Role.Button, onClickLabel = says, onClick = onTap).padding(horizontal = 16.dp),
            Alignment.Center
        ) {
            val tint = if (on) ink.onAccent else ink.text
            if (icon != null) Sign(icon, 24.dp, tint, says = says) else Text(text.orEmpty(), color = tint, fontSize = com.loxy.common.LoxyDesign.TYPE_ROW_SUMMARY.sp, fontWeight = FontWeight.Medium)
        }
    }
}
