/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** One question and what came of it, as the screen shows it. */
class AiTurn(val question: String, val withScreen: Boolean) {
    var answer by mutableStateOf("")
    var doing by mutableStateOf<String?>(null)
    var busy by mutableStateOf(true)
    var fault by mutableStateOf<AiFault?>(null)
}

/**
 * A conversation. It lives as long as the screen it is on and is written nowhere. The history the service gets is only
 * added to; a question that failed or was stopped is taken off its end again, so the next one starts from a whole one.
 */
class AiChat(private val engine: () -> AiEngine?, private val system: String, private val tools: List<AiTool>) {
    val turns = mutableStateListOf<AiTurn>()
    val busy: Boolean
        get() = turns.lastOrNull()?.busy == true

    /** An answer has begun, or is there as a whole. */
    var onAnswer: (() -> Unit)? = null

    private val history = JSONArray()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var run = 0

    fun ask(text: String, screen: AiSight? = null) {
        if (busy || text.isBlank()) return
        val turn = AiTurn(text, screen != null)
        turns.add(turn)
        val mine = ++run
        worker.execute {
            val start = history.length()
            var fault: AiFault? = null
            try {
                val e = engine() ?: throw AiException(AiFault.NO_KEY)
                history.put(ClaudeEngine.message("user", blocks(text, screen, start == 0)))
                e.ask(history, system, tools, { run != mine }, { piece -> show(mine) { add(turn, piece) } }, { name -> show(mine) { turn.doing = name } })
            } catch (x: AiException) {
                fault = x.fault
            } catch (x: RuntimeException) {
                fault = AiFault.OTHER
            }
            // cut answers stay: what came is whole text. Anything else that went wrong leaves the history as it was
            if (run != mine || (fault != null && fault != AiFault.CUT)) while (history.length() > start) history.remove(history.length() - 1)
            main.post {
                turn.fault = fault
                turn.doing = null
                turn.busy = false
            }
        }
    }

    fun stop() {
        run++
    }

    fun close() {
        stop()
        worker.shutdown()
    }

    private fun show(mine: Int, what: () -> Unit) {
        main.post { if (run == mine) what() }
    }

    private fun add(turn: AiTurn, piece: String) {
        if (turn.answer.isEmpty()) onAnswer?.invoke()
        turn.doing = null
        turn.answer += piece
    }

    private fun blocks(text: String, screen: AiSight?, first: Boolean): JSONArray {
        val out = JSONArray()
        // what changes from day to day stands here and not in the system text, which has to stay the same to be cached
        if (first) out.put(text("Now: " + ZonedDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy HH:mm, VV", Locale.ENGLISH))))
        if (screen?.picture != null) {
            out.put(
                JSONObject().put("type", "image").put(
                    "source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", jpeg(screen.picture))
                )
            )
        }
        if (screen != null && screen.words.isNotEmpty()) out.put(text("<screen app=\"${screen.app}\">\n${screen.words}\n</screen>"))
        return out.put(text(text))
    }

    private fun text(t: String) = JSONObject().put("type", "text").put("text", t)

    private fun jpeg(b: Bitmap): String {
        val most = maxOf(b.width, b.height)
        val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val small = if (most > LONG) Bitmap.createScaledBitmap(soft, soft.width * LONG / most, soft.height * LONG / most, true) else soft
        val bytes = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 82, bytes)
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    private companion object {
        const val LONG = 1400
    }
}

/** What the user let it see: the words on the screen, and its picture. */
class AiSight(val app: String, val words: String, val picture: Bitmap?)
