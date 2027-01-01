package com.cove.bridge.service

import android.app.Notification
import com.cove.bridge.data.CoveStateStore
import com.cove.bridge.data.CoveUiState
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
        const val FIND_ID = 1002
        const val SCREEN_ID = 1003
        private val notifCounter = AtomicInteger(2000)
    }

    private val nm: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, context.getString(R.string.ch_link), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, context.getString(R.string.ch_notes), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_FILES, context.getString(R.string.home_came), NotificationManager.IMPORTANCE_HIGH))
    }

    /** The link to the computer, for the shade and the island. */
    fun link(state: CoveUiState) =
        nm.notify(SERVICE_NOTIF_ID, buildService(context.getString(R.string.link_text, state.activeTransport), state))

    fun unlink() = nm.cancel(SERVICE_NOTIF_ID)

    private fun buildService(statusText: String, state: CoveUiState): Notification =
        NotificationCompat.Builder(context, CH_SERVICE)
            .addExtras(LoxyAda.extras(state))
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(state.pcPower.pcName)
            .setContentText(if (state.screenShown) context.getString(R.string.screen_shown) else statusText)
            .setOngoing(true)
            .apply {
                if (state.screenShown) addAction(0, context.getString(R.string.near_stop), press(PcReplyReceiver.ACTION_SCREEN_STOP))
            }
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun press(action: String) = PendingIntent.getBroadcast(
        context, 0, Intent(context, PcReplyReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE
    )

    /** The computer wants to show this phone's screen. Allowing it needs the phone unlocked. */
    fun askScreen(pc: String) {
        fun button(label: Int, action: String, unlock: Boolean) =
            NotificationCompat.Action.Builder(0, context.getString(label), press(action)).setAuthenticationRequired(unlock).build()
        nm.notify(
            SCREEN_ID,
            NotificationCompat.Builder(context, CH_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_cove)
                .setContentTitle(pc)
                .setContentText(context.getString(R.string.screen_ask))
                .setTimeoutAfter(CoveBridgeService.SCREEN_ASK_MS)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, 0, Intent(context, com.cove.bridge.ui.ScreenAskActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .setDeleteIntent(press(PcReplyReceiver.ACTION_SCREEN_NO))
                .addAction(button(R.string.near_no, PcReplyReceiver.ACTION_SCREEN_NO, false))
                .addAction(button(R.string.screen_yes, PcReplyReceiver.ACTION_SCREEN_YES, true))
                .build()
        )
    }

    fun screenAsked() = nm.cancel(SCREEN_ID)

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
            context, notifCounter.incrementAndGet(), Intent.createChooser(shareIntent, null),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CH_FILES)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(context.getString(R.string.file_came))
            .setContentText("${file.fileName} (${formatBytes(file.sizeBytes)})")
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.near_open), openPi)
            .addAction(0, context.getString(R.string.near_share), sharePi)
            .build()
        nm.notify(notifCounter.incrementAndGet(), notif)
    }

    fun postPcNote(title: String, text: String) {
        val id = notifCounter.incrementAndGet()
        val remoteInput = RemoteInput.Builder(PcReplyReceiver.KEY_REPLY_TEXT)
            .setLabel(context.getString(R.string.home_note))
            .build()
        val replyIntent = Intent(context, PcReplyReceiver::class.java).apply {
            action = PcReplyReceiver.ACTION_REPLY_TO_PC
            putExtra(PcReplyReceiver.EXTRA_NOTIF_ID, id)
        }
        val replyPi = PendingIntent.getBroadcast(
            context, id, replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val replyAction = NotificationCompat.Action.Builder(0, context.getString(R.string.reply), replyPi)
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
            .setContentTitle(context.getString(R.string.clip_came))
            .setContentText(text)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.near_copy), copyPi)
            .build()
        nm.notify(id, notif)
    }

    fun findPhone() {
        FindRing.start(context)
        val stop = PendingIntent.getBroadcast(
            context, FIND_ID, Intent(context, PcReplyReceiver::class.java).setAction(PcReplyReceiver.ACTION_FOUND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(
            FIND_ID,
            NotificationCompat.Builder(context, CH_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_cove)
                .setContentTitle(context.getString(R.string.find_title))
                .setContentText(context.getString(R.string.find_text, CoveStateStore.state.value.pcPower.pcName))
                .setContentIntent(stop)
                .setDeleteIntent(stop)
                .setAutoCancel(true)
                .setTimeoutAfter(65_000)
                .addAction(0, context.getString(R.string.find_found), stop)
                .build()
        )
    }

    /** As the system writes sizes everywhere else. */
    fun formatBytes(bytes: Long): String = android.text.format.Formatter.formatFileSize(context, bytes)
}
