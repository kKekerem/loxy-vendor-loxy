/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.loxy.ai.AiChat
import com.loxy.ai.AiKey
import com.loxy.ai.AiPrefs
import com.loxy.ai.AiWords
import com.loxy.ai.ClaudeEngine
import com.loxy.ai.R
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxySheetView
import com.loxy.drawing.ai.AiMarkView
import com.loxy.kit.Ink
import com.loxy.kit.LoxyGlassButton
import com.loxy.kit.rememberInk
import com.loxy.kit.solid

/**
 * The writing tools of Loxy AI (item 351.5): "Loxy AI" in the menu of a selected text. The text goes to the service only
 * when one of the ways is tapped; the result replaces the selection only when the user says so.
 */
class WriteActivity : ComponentActivity() {
    private lateinit var sheet: LoxySheetView
    private lateinit var chat: AiChat
    private var text = ""
    private var fixed = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        fixed = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        if (text.isBlank()) {
            finish()
            return
        }
        val key = AiKey(this)
        val prefs = AiPrefs(this)
        chat = AiChat({ key.get()?.let { ClaudeEngine(it, prefs.model) } }, AiWords.WRITE, emptyList())
        window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this)
        setContentView(root)
        sheet = LoxySheetView(this).apply {
            setFitToContent()
            setTitle(getString(R.string.app_name))
            setListener(object : LoxySheetView.Listener {
                override fun onDismissed(sheet: LoxySheetView) {
                    finish()
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            })
            setContent(ComposeView(this@WriteActivity).apply { setContent { Page(rememberInk(), key.present) } })
        }
        sheet.show(root, 0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = sheet.dismiss()
        })
    }

    override fun onDestroy() {
        if (::chat.isInitialized) chat.close()
        super.onDestroy()
    }

    /** A second way works on the result of the first. */
    private fun run(way: Way) {
        val from = chat.turns.lastOrNull { it.answer.isNotEmpty() && it.fault == null }?.answer ?: text
        chat.ask("<text>\n$from\n</text>\n" + way.tell)
    }

    private fun put(result: String) {
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, result))
        sheet.dismiss()
    }

    private fun copy(result: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), result))
        sheet.dismiss()
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Page(ink: Ink, able: Boolean) {
        val turn = chat.turns.lastOrNull()
        val fault = turn?.fault
        Column(Modifier.fillMaxWidth().padding(20.dp, 6.dp, 20.dp, 20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                AndroidView({ AiMarkView(it) }, Modifier.padding(top = 1.dp).size(28.dp), update = { it.think(turn?.busy == true && turn.answer.isEmpty()) })
                Column(Modifier.padding(start = 14.dp).weight(1f).heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        when {
                            !able -> stringResource(R.string.ai_no_key_more)
                            fault != null -> stringResource(faultText(fault))
                            turn == null -> text
                            turn.answer.isEmpty() -> stringResource(R.string.ai_thinking)
                            else -> turn.answer
                        },
                        color = if (turn == null || turn.answer.isEmpty()) ink.soft else ink.text, fontSize = LoxyDesign.TYPE_ROW.sp, lineHeight = 24.sp
                    )
                }
            }
            if (!able) {
                LoxyGlassButton(
                    stringResource(R.string.ai_open_settings), { startActivity(Intent(this@WriteActivity, AiSettingsActivity::class.java)); sheet.dismiss() },
                    Modifier.padding(top = 20.dp).fillMaxWidth().height(52.dp), primary = true
                )
                return@Column
            }
            FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                for (w in Way.entries) {
                    Box(
                        Modifier.clip(CircleShape).solid(ink.plate).clickable(enabled = turn?.busy != true, role = Role.Button) { run(w) }.height(40.dp).padding(horizontal = 18.dp),
                        Alignment.Center
                    ) { Text(stringResource(w.title), color = ink.text, fontSize = LoxyDesign.TYPE_BODY.sp) }
                }
            }
            val ready = turn != null && !turn.busy && fault == null && turn.answer.isNotEmpty()
            Row(Modifier.padding(top = 20.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                LoxyGlassButton(stringResource(R.string.write_copy), { copy(turn!!.answer) }, Modifier.weight(1f).height(52.dp), enabled = ready, primary = fixed)
                if (!fixed) LoxyGlassButton(stringResource(R.string.write_put), { put(turn!!.answer) }, Modifier.weight(1f).height(52.dp), enabled = ready, primary = true)
            }
        }
    }

    private enum class Way(val title: Int, val tell: String) {
        FIX(R.string.write_fix, "Correct spelling, grammar and punctuation. Change nothing else."),
        SHORT(R.string.write_short, "Make it shorter: about half as long, with everything that matters."),
        FORMAL(R.string.write_formal, "Rewrite it in a polite, formal tone."),
        FRIENDLY(R.string.write_friendly, "Rewrite it in a warm, casual tone."),
        SUM(R.string.write_sum, "Summarise it in one to three sentences."),
        TURKISH(R.string.write_turkish, "Translate it into Turkish."),
        ENGLISH(R.string.write_english, "Translate it into English.")
    }
}
