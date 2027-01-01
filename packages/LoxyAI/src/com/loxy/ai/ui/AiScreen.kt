/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.ai.AiSession
import com.loxy.ai.AiTurn
import com.loxy.ai.R
import com.loxy.common.LoxyDesign
import com.loxy.drawing.ai.AiMarkView
import com.loxy.kit.GlassGround
import com.loxy.kit.Ink
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.RoundIcon
import com.loxy.kit.Swap
import com.loxy.kit.WriteField
import com.loxy.kit.rememberInk
import com.loxy.parca.ParcaSembol

/** The field at the bottom and the answer over it. Both are the system's glass; what is behind stays in sight. */
@Composable
fun AiScreen(s: AiSession) {
    val ink = rememberInk()
    val chat = s.chat
    val busy = chat?.busy == true
    LaunchedEffect(busy) { if (chat != null) s.busy(busy) }
    val outside = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().clickable(outside, null) { s.close() }) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp, 24.dp, 12.dp, 14.dp),
            verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            Rising(s.shown && !s.hasKey) { NoKey(ink) { s.openSettings() } }
            val turn = chat?.turns?.lastOrNull()
            // the last one stays drawn while it goes
            val held = remember { arrayOfNulls<AiTurn>(1) }
            if (turn != null) held[0] = turn
            Rising(s.shown && turn != null) { held[0]?.let { Answer(ink, it) } }
            Rising(s.shown && s.hasKey) { Field(s, ink, busy) }
        }
    }
}

/** Comes up out of the bottom edge on the system's spring, and goes back the same way. */
@Composable
private fun Rising(on: Boolean, content: @Composable () -> Unit) {
    val low = TransformOrigin(0.5f, 1f)
    AnimatedVisibility(
        on, enter = scaleIn(spring(0.78f, 420f), 0.72f, low) + fadeIn(spring(1f, 700f)), exit = scaleOut(spring(1f, 700f), 0.8f, low) + fadeOut(spring(1f, 900f))
    ) { Column { content() } }
}

@Composable
private fun Field(s: AiSession, ink: Ink, busy: Boolean) {
    var text by remember { mutableStateOf("") }
    val send = {
        if (text.isNotBlank()) {
            s.ask(text.trim())
            text = ""
        }
    }
    val quiet = remember { MutableInteractionSource() }
    Box(Modifier.padding(top = 10.dp).fillMaxWidth().clickable(quiet, null) {}) {
        GlassGround("arama", 40.dp, ink.card, Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(busy, s.chat?.turns?.lastOrNull())
            WriteField(
                ink, if (s.ear.listening) s.ear.words else text, stringResource(if (s.ear.listening) R.string.ai_listening else R.string.ai_ask), Modifier.weight(1f),
                KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), { send() }, Color.Transparent,
                end = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.canSee) RoundIcon(ink, ParcaSembol.AKILLI_TELEFON, stringResource(if (s.sees) R.string.ai_screen_off else R.string.ai_screen_on), filled = s.sees) { s.sees = !s.sees }
                        val act = when {
                            busy -> Act.STOP
                            text.isNotBlank() -> Act.SEND
                            s.ear.listening -> Act.HEARD
                            s.ear.able -> Act.LISTEN
                            else -> Act.SEND
                        }
                        Swap(act) { a ->
                            when (a) {
                                Act.STOP -> RoundIcon(ink, ParcaSembol.DUR, stringResource(R.string.ai_stop), filled = true) { s.chat?.stop() }
                                Act.HEARD -> RoundIcon(ink, ParcaSembol.DUR, stringResource(R.string.ai_heard), filled = true) { s.ear.finish() }
                                Act.LISTEN -> RoundIcon(ink, ParcaSembol.MIKROFON, stringResource(R.string.ai_listen)) { s.ear.start() }
                                Act.SEND -> RoundIcon(ink, ParcaSembol.GONDER, stringResource(R.string.ai_send), filled = true, enabled = text.isNotBlank()) { send() }
                            }
                        }
                    }
                }
            ) {
                if (s.ear.listening) s.ear.cancel()
                text = it
            }
        }
    }
}

private enum class Act { STOP, SEND, HEARD, LISTEN }

/** The sign of Loxy AI: moves while it thinks and opens once when the answer begins. */
@Composable
private fun Mark(busy: Boolean, turn: AiTurn?) {
    val begun = turn != null && turn.answer.isNotEmpty()
    val seen = remember { arrayOf<Any?>(null, false) }
    AndroidView({ AiMarkView(it) }, Modifier.size(30.dp), update = {
        it.think(busy && !begun)
        if (begun && (seen[0] !== turn || seen[1] == false)) it.answer()
        seen[0] = turn
        seen[1] = begun
    })
}

@Composable
private fun Answer(ink: Ink, t: AiTurn) {
    val quiet = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().clickable(quiet, null) {}) {
        GlassGround("alt_sayfa", 32.dp, ink.card, Modifier.matchParentSize())
        val scroll = rememberScrollState()
        // the end of the answer stays in sight while it is being written
        LaunchedEffect(t.answer.length) { if (t.busy) scroll.scrollTo(scroll.maxValue) }
        Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(scroll).padding(22.dp, 18.dp)) {
            Text(t.question, color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp, maxLines = 3)
            if (t.withScreen) Text(stringResource(R.string.ai_with_screen), color = ink.soft, fontSize = LoxyDesign.TYPE_GROUP_HEADER.sp, lineHeight = 19.sp)
            val doing = t.doing
            val fault = t.fault
            val words = when {
                t.answer.isNotEmpty() -> t.answer
                doing != null -> stringResource(doingText(doing))
                fault != null -> stringResource(faultText(fault))
                t.busy -> stringResource(R.string.ai_thinking)
                else -> stringResource(R.string.ai_stopped)
            }
            val strong by animateFloatAsState(if (t.answer.isNotEmpty() || fault != null) 1f else 0.55f, spring(1f, 300f), label = "words")
            Text(
                words, Modifier.padding(top = 6.dp).graphicsLayer { alpha = strong }, color = ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, lineHeight = 24.sp
            )
            if (fault != null && t.answer.isNotEmpty()) Text(stringResource(faultText(fault)), Modifier.padding(top = 8.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_ROW_SUMMARY.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun NoKey(ink: Ink, open: () -> Unit) {
    val quiet = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().clickable(quiet, null) {}) {
        GlassGround("alt_sayfa", 32.dp, ink.card, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(22.dp, 22.dp, 22.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AndroidView({ AiMarkView(it) }, Modifier.size(64.dp))
            Text(stringResource(R.string.ai_no_key), Modifier.padding(top = 12.dp), color = ink.text, fontSize = LoxyDesign.TYPE_TITLE.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.ai_no_key_more), Modifier.padding(top = 4.dp, bottom = 18.dp), color = ink.soft, fontSize = LoxyDesign.TYPE_BODY.sp, lineHeight = 21.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            LoxyGlassButton(stringResource(R.string.ai_open_settings), open, Modifier.fillMaxWidth().heightIn(min = 52.dp), primary = true)
        }
    }
}
