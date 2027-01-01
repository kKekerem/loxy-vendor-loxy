/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.RemoteException
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Loxy AI as the phone's assistant (item 351.2): Android starts it while it holds that role. */
class AiService : VoiceInteractionService()

/** Gives Android the screen that the keys bring up. */
class AiSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AiSession(this)
}

/** The speech recogniser that is installed on the phone; Loxy AI has none of its own. */
object AiEars {
    fun installed(c: Context): ComponentName? = c.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .map { it.serviceInfo }
        .filter { it.packageName != c.packageName && it.enabled && it.exported }
        .map { ComponentName(it.packageName, it.name) }
        .firstOrNull()
}

/**
 * Android asks every assistant for a speech recogniser of its own. This one hands each request to the one that is installed
 * ([AiEars]) and is not offered as the phone's default.
 */
class AiRecognition : RecognitionService() {
    private var other: SpeechRecognizer? = null

    override fun onStartListening(intent: Intent, listener: Callback) {
        val to = AiEars.installed(this)
        if (to == null) {
            quietly { listener.error(SpeechRecognizer.ERROR_CLIENT) }
            return
        }
        other?.destroy()
        other = SpeechRecognizer.createSpeechRecognizer(this, to).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle) = quietly { listener.readyForSpeech(params) }
                override fun onBeginningOfSpeech() = quietly { listener.beginningOfSpeech() }
                override fun onRmsChanged(rmsdB: Float) = quietly { listener.rmsChanged(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray) = quietly { listener.bufferReceived(buffer) }
                override fun onEndOfSpeech() = quietly { listener.endOfSpeech() }
                override fun onError(error: Int) = quietly { listener.error(error) }
                override fun onResults(results: Bundle) = quietly { listener.results(results) }
                override fun onPartialResults(partialResults: Bundle) = quietly { listener.partialResults(partialResults) }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(intent)
        }
    }

    override fun onStopListening(listener: Callback) {
        other?.stopListening()
    }

    override fun onCancel(listener: Callback) {
        other?.cancel()
    }

    override fun onDestroy() {
        other?.destroy()
        other = null
        super.onDestroy()
    }

    /** The app that asked may be gone by now. */
    private inline fun quietly(what: () -> Unit) {
        try {
            what()
        } catch (e: RemoteException) {
            other?.cancel()
        }
    }
}
