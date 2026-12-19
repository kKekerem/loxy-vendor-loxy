package com.cove.bridge.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.RemoteInput
import com.cove.bridge.data.CovePrefs
import org.json.JSONObject

class PcReplyReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REPLY_TO_PC = "com.cove.bridge.ACTION_REPLY_TO_PC"
        const val ACTION_COPY_CLIPBOARD = "com.cove.bridge.ACTION_COPY_CLIPBOARD"
        const val KEY_REPLY_TEXT = "cove_pc_reply_text"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_CLIP_TEXT = "clip_text"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        when (intent.action) {
            ACTION_REPLY_TO_PC -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val text = results?.getCharSequence(KEY_REPLY_TEXT)?.toString()?.trim()
                if (!text.isNullOrBlank()) {
                    val prefs = CovePrefs(context)
                    CoveBridgeService.sendFromBridge("notification_posted", JSONObject().apply {
                        put("key", "phone_reply_${System.currentTimeMillis()}")
                        put("packageName", context.packageName)
                        put("appName", prefs.deviceName)
                        put("title", "Telefondan Yanıt")
                        put("text", text)
                        put("timestampMs", System.currentTimeMillis())
                        put("canReply", false)
                    })
                    if (notifId != 0) {
                        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.cancel(notifId)
                    }
                }
            }
            ACTION_COPY_CLIPBOARD -> {
                val clip = intent.getStringExtra(EXTRA_CLIP_TEXT)
                if (!clip.isNullOrBlank()) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Cove", clip))
                    Toast.makeText(context, "Panoya kopyalandı", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
