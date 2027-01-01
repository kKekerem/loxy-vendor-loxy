/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.ai.AiException
import com.loxy.ai.AiFault
import com.loxy.ai.AiKey
import com.loxy.ai.AiPrefs
import com.loxy.ai.AiRole
import com.loxy.ai.ClaudeEngine
import com.loxy.ai.R
import com.loxy.common.LoxyDesign
import com.loxy.drawing.ai.AiMarkView
import com.loxy.kit.Card
import com.loxy.kit.GroupTitle
import com.loxy.kit.Ink
import com.loxy.kit.Line
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.LoxyKitSwitch
import com.loxy.kit.RoundIcon
import com.loxy.kit.WriteField
import com.loxy.kit.rememberInk
import java.util.concurrent.Executors
import com.loxy.parca.ParcaSembol
import com.loxy.kit.Sign

/**
 * Settings > Loxy AI (item 351.3). The page belongs to this app and not to Settings, because the key is typed here and
 * must not pass through another one.
 */
class AiSettingsActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var key: AiKey
    private lateinit var prefs: AiPrefs
    private lateinit var role: AiRole

    private var tail by mutableStateOf<String?>(null)
    private var trying by mutableStateOf(false)
    private var fault by mutableStateOf<AiFault?>(null)
    private var model by mutableStateOf("")
    private var models by mutableStateOf(emptyList<com.loxy.ai.AiModel>())
    private var assistant by mutableStateOf(false)
    private var power by mutableStateOf(false)
    private var listen by mutableStateOf(true)
    private var screen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        // a page that shows a key being typed stays out of screenshots and recordings
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        key = AiKey(this)
        prefs = AiPrefs(this)
        role = AiRole(this)
        setContent { Page(rememberInk()) }
    }

    override fun onResume() {
        super.onResume()
        tail = if (key.present) key.tail else null
        model = prefs.model
        models = prefs.models
        listen = prefs.listen
        screen = prefs.screenAlways
        assistant = role.assistant
        power = role.powerKey
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    /** The key is kept only when the service takes it; the same answer brings the list of models. */
    private fun save(text: String) {
        if (trying || text.isBlank()) return
        trying = true
        fault = null
        worker.execute {
            var wrong: AiFault? = null
            try {
                val list = ClaudeEngine(text.trim()).models()
                prefs.models = list
                if (list.none { it.id == prefs.model }) list.firstOrNull()?.let { prefs.model = it.id }
                key.put(text)
            } catch (e: AiException) {
                wrong = e.fault
            }
            runOnUiThread {
                trying = false
                fault = wrong
                onResume()
            }
        }
    }

    private fun forget() {
        key.clear()
        prefs.models = emptyList()
        onResume()
    }

    @Composable
    private fun Page(ink: Ink) {
        val bars = WindowInsets.safeDrawing.asPaddingValues()
        LazyColumn(
            Modifier.fillMaxSize().background(ink.ground), contentPadding = PaddingValues(12.dp, bars.calculateTopPadding(), 12.dp, bars.calculateBottomPadding() + 28.dp)
        ) {
            item("title") {
                Column(Modifier.fillMaxWidth().padding(20.dp, 52.dp, 20.dp, 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AndroidView({ AiMarkView(it) }, Modifier.size(104.dp), update = { it.think(trying) })
                    Text(
                        stringResource(R.string.app_name), Modifier.padding(top = 14.dp), color = ink.text, fontSize = LoxyDesign.TYPE_VIEWING_TITLE.sp, lineHeight = 40.sp,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                    )
                }
            }
            item("key") { KeyCard(ink) }
            if (tail != null && models.isNotEmpty()) {
                item("models") { GroupTitle(ink, stringResource(R.string.set_model)) }
                itemsIndexed(models, { _, m -> m.id }) { i, m ->
                    Card(ink, Modifier.animateItem(), i == 0, i == models.lastIndex) {
                        Line(ink, null, m.name, null, { prefs.model = m.id; model = m.id }) {
                            if (m.id == model) Sign(ParcaSembol.ONAY, 24.dp, ink.accent, says = stringResource(R.string.set_chosen))
                        }
                    }
                }
            }
            item("open") {
                GroupTitle(ink, stringResource(R.string.set_open))
                Card(ink) {
                    Switch(ink, R.string.set_assistant, R.string.set_assistant_more, assistant) { on -> role.setAssistant(on) { onResume() } }
                    if (assistant) {
                        Switch(ink, R.string.set_power, R.string.set_power_more, power) { on -> role.powerKey = on; onResume() }
                        Switch(ink, R.string.set_listen, R.string.set_listen_more, listen) { on -> prefs.listen = on; listen = on }
                    }
                }
            }
            item("sent") {
                GroupTitle(ink, stringResource(R.string.set_sent))
                Card(ink) { Switch(ink, R.string.set_screen, R.string.set_screen_more, screen) { on -> prefs.screenAlways = on; screen = on } }
                Text(
                    stringResource(R.string.set_sent_more), Modifier.padding(24.dp, 14.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp
                )
            }
        }
    }

    @Composable
    private fun KeyCard(ink: Ink) {
        val end = tail
        if (end != null) {
            Card(ink) {
                Line(ink, ParcaSembol.ANAHTAR, stringResource(R.string.set_key), stringResource(R.string.set_key_there, end), null) {
                    RoundIcon(ink, ParcaSembol.KAPAT, stringResource(R.string.set_key_forget)) { forget() }
                }
            }
            return
        }
        // the text is held here only until it is saved, and is not written into the saved state of the page
        var text by androidx.compose.runtime.remember { mutableStateOf("") }
        Card(ink) {
            Column(Modifier.fillMaxWidth().padding(14.dp, 14.dp, 14.dp, 16.dp)) {
                WriteField(
                    ink, text, stringResource(R.string.set_key_hint),
                    keys = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), done = { save(text) }, ground = ink.plate,
                    secret = true
                ) { text = it }
                val wrong = fault
                if (wrong != null) {
                    Text(stringResource(faultText(wrong)), Modifier.padding(10.dp, 10.dp, 10.dp, 0.dp), color = ink.text, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp)
                }
                Box(Modifier.height(12.dp))
                LoxyGlassButton(
                    stringResource(if (trying) R.string.set_key_trying else R.string.set_key_save), { save(text) }, Modifier.fillMaxWidth().height(52.dp),
                    enabled = text.isNotBlank() && !trying, primary = true
                )
            }
        }
        Text(stringResource(R.string.set_key_more), Modifier.padding(24.dp, 14.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp)
    }

    @Composable
    private fun Switch(ink: Ink, title: Int, more: Int, on: Boolean, change: (Boolean) -> Unit) {
        Line(ink, null, stringResource(title), stringResource(more), { change(!on) }) { LoxyKitSwitch(on, change) }
    }
}
