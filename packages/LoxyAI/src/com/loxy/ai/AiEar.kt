/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Listens to one question. [level] says how loud it is (0..1), [said] gets the whole sentence. */
class AiEar(private val context: Context, private val level: (Float) -> Unit, private val said: (String) -> Unit) {
    /** Whether there is something to listen with, and leave to use the microphone. */
    val able: Boolean
        get() = AiEars.installed(context) != null &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    var listening by mutableStateOf(false)
        private set

    /** What it has made out so far. */
    var words by mutableStateOf("")
        private set

    private var ear: SpeechRecognizer? = null

    fun start() {
        val with = AiEars.installed(context) ?: return
        if (listening || !able) return
        words = ""
        listening = true
        ear = SpeechRecognizer.createSpeechRecognizer(context, with).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                // the recogniser gives decibels, about -2 when quiet and 10 when loud
                override fun onRmsChanged(rmsdB: Float) = level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() = level(0f)
                override fun onError(error: Int) = end()
                override fun onResults(results: Bundle?) {
                    val text = first(results) ?: words
                    end()
                    if (text.isNotBlank()) said(text)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    first(partialResults)?.let { words = it }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            )
        }
    }

    /** Enough heard: the sentence so far is the question. */
    fun finish() {
        ear?.stopListening()
    }

    fun cancel() {
        ear?.cancel()
        end()
    }

    private fun end() {
        listening = false
        level(0f)
        ear?.destroy()
        ear = null
    }

    private fun first(b: Bundle?): String? = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
