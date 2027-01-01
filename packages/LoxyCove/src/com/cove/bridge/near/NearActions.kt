package com.cove.bridge.near

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

/** The buttons on Cove Nearby's notifications. */
class NearActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            YES -> NearStation.question.value?.reply(yes = true, remember = false)
            YES_REMEMBER -> NearStation.question.value?.reply(yes = true, remember = true)
            NO -> NearStation.question.value?.reply(yes = false, remember = false)
            STOP_IN -> NearStation.cancel()
            STOP_OUT -> NearSendService.cancel()
            COPY -> intent.getStringExtra(TEXT)?.let {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cove", it))
            }
        }
    }

    companion object {
        const val YES = "com.cove.bridge.near.YES"
        const val YES_REMEMBER = "com.cove.bridge.near.YES_REMEMBER"
        const val NO = "com.cove.bridge.near.NO"
        const val STOP_IN = "com.cove.bridge.near.STOP_IN"
        const val STOP_OUT = "com.cove.bridge.near.STOP_OUT"
        const val COPY = "com.cove.bridge.near.COPY"
        const val TEXT = "text"
    }
}
