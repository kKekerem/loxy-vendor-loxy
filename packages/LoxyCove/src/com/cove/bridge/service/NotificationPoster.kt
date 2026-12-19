package com.cove.bridge.service

import android.app.Notification
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.CoveUiState
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.cove.bridge.R
import com.cove.bridge.data.ReceivedPcFile
import com.cove.bridge.ui.MainActivity
import java.util.concurrent.atomic.AtomicInteger

class NotificationPoster(private val context: Context) {
    companion object {
        const val CH_SERVICE = "cove_service_link"
        const val CH_ALERTS = "cove_pc_alerts"
        const val CH_FILES = "cove_pc_files"
        const val SERVICE_NOTIF_ID = 1001
        private val notifCounter = AtomicInteger(2000)
    }

    private val nm: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Cove Bağlantısı", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "PC Bildirimleri", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_FILES, "PC'den Gelen Dosyalar", NotificationManager.IMPORTANCE_HIGH))
    }

    @Volatile
    private var lastStatus: String = ""

    fun buildServiceNotification(statusText: String): Notification {
        lastStatus = statusText
        return buildService(statusText, CoveStateStore.state.value)
    }

    /** Loxy: re-posts the connection notification with the latest island state (text unchanged). */
    fun refreshServiceNotification() {
        if (lastStatus.isEmpty()) return
        nm.notify(SERVICE_NOTIF_ID, buildService(lastStatus, CoveStateStore.state.value))
    }

    private fun buildService(statusText: String, state: CoveUiState): Notification =
        NotificationCompat.Builder(context, CH_SERVICE)
            .addExtras(LoxyAda.extras(state))
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle("Cove")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    fun updateServiceNotification(statusText: String) {
        nm.notify(SERVICE_NOTIF_ID, buildServiceNotification(statusText))
    }

    fun postReceivedFile(file: ReceivedPcFile) {
        val openIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.contentUri, file.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openPi = PendingIntent.getActivity(
            context, notifCounter.incrementAndGet(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = file.mimeType
            putExtra(Intent.EXTRA_STREAM, file.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val sharePi = PendingIntent.getActivity(
            context, notifCounter.incrementAndGet(), Intent.createChooser(shareIntent, "Paylaş"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CH_FILES)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle("PC'den dosya geldi")
            .setContentText("${file.fileName} (${formatBytes(file.sizeBytes)})")
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, "Aç", openPi)
            .addAction(0, "Paylaş", sharePi)
            .build()
        nm.notify(notifCounter.incrementAndGet(), notif)
    }

    fun postPcNote(title: String, text: String) {
        val id = notifCounter.incrementAndGet()
        val remoteInput = RemoteInput.Builder(PcReplyReceiver.KEY_REPLY_TEXT)
            .setLabel("PC çentiğine yanıtla...")
            .build()
        val replyIntent = Intent(context, PcReplyReceiver::class.java).apply {
            action = PcReplyReceiver.ACTION_REPLY_TO_PC
            putExtra(PcReplyReceiver.EXTRA_NOTIF_ID, id)
        }
        val replyPi = PendingIntent.getBroadcast(
            context, id, replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val replyAction = NotificationCompat.Action.Builder(0, "PC'ye Yanıtla", replyPi)
            .addRemoteInput(remoteInput)
            .build()

        val notif = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .addAction(replyAction)
            .build()
        nm.notify(id, notif)
    }

    fun postClipboard(text: String) {
        val id = notifCounter.incrementAndGet()
        val copyIntent = Intent(context, PcReplyReceiver::class.java).apply {
            action = PcReplyReceiver.ACTION_COPY_CLIPBOARD
            putExtra(PcReplyReceiver.EXTRA_CLIP_TEXT, text)
        }
        val copyPi = PendingIntent.getBroadcast(
            context, id, copyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle("PC Panosu")
            .setContentText(text)
            .setAutoCancel(true)
            .addAction(0, "Kopyala", copyPi)
            .build()
        nm.notify(id, notif)
    }

    fun triggerFindPhone(reason: String) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context.applicationContext, uri)?.play()
        }
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 450), -1))
        }
        val notif = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle("Telefonu Bul")
            .setContentText(reason)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(notifCounter.incrementAndGet(), notif)
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        else -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
