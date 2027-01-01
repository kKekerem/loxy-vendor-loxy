package com.cove.bridge.near

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Patterns
import android.util.Size
import com.cove.bridge.R
import com.cove.bridge.ui.NearAskActivity

/** What Cove Nearby says outside its own pages. The island draws the progress from Cove's connection notification. */
internal class NearNotice(private val context: Context) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    fun channels() {
        nm.createNotificationChannel(
            NotificationChannel(ASK, context.getString(R.string.near_channel_ask), NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(FLOW, context.getString(R.string.near_channel_flow), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
    }

    /** Somebody wants to send something. Taking it needs the phone unlocked. */
    fun ask(peer: NearPeer, offer: NearOffer) {
        val said = context.getString(R.string.near_ask_text, NearText.offer(context, offer))
        val text = if (peer.known) said else said + "\n" + context.getString(R.string.near_ask_code, NearText.code(peer.code))
        val b = Notification.Builder(context, ASK)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(peer.name)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_SOCIAL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(NearStation.THINK_MS)
            .setContentIntent(
                PendingIntent.getActivity(context, 0, Intent(context, NearAskActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .setDeleteIntent(act(NearActions.NO))
            .addAction(button(R.string.near_no, NearActions.NO, false))
            .addAction(button(R.string.near_yes, NearActions.YES, true))
        if (!peer.known) b.addAction(button(R.string.near_yes_remember, NearActions.YES_REMEMBER, true))
        nm.notify(ASK_ID, b.build())
    }

    fun asked() = nm.cancel(ASK_ID)

    fun flow(title: String, text: String, percent: Int, action: String): Notification =
        Notification.Builder(context, FLOW)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(button(R.string.near_stop, action, false))
            .build()

    private var last = 0L

    /** At most twice a second: more is dropped by the system anyway. */
    fun progress(id: Int, title: String, text: String, percent: Int, action: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - last < 500) return
        last = now
        nm.notify(id, flow(title, text, percent, action))
    }

    fun over(id: Int) = nm.cancel(id)

    fun received(peer: NearPeer, offer: NearOffer, saved: List<NearStore.Saved>) {
        val b = Notification.Builder(context, ASK)
            .setSmallIcon(R.drawable.ic_stat_cove)
            .setContentTitle(peer.name)
            .setAutoCancel(true)
        val text = offer.text
        if (saved.isEmpty() && text != null) {
            b.setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            b.addAction(
                Notification.Action.Builder(
                    null, context.getString(R.string.near_copy),
                    PendingIntent.getBroadcast(
                        context, next(), Intent(context, NearActions::class.java).setAction(NearActions.COPY).putExtra(NearActions.TEXT, text),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                ).build()
            )
            if (Patterns.WEB_URL.matcher(text.trim()).matches()) {
                val link = Uri.parse(text.trim()).let { if (it.scheme == null) Uri.parse("https://$it") else it }
                if (link.scheme.equals("http", true) || link.scheme.equals("https", true)) {
                    b.addAction(Notification.Action.Builder(null, context.getString(R.string.near_open), open(Intent(Intent.ACTION_VIEW, link))).build())
                }
            }
        } else {
            b.setContentText(context.getString(R.string.near_received, NearText.files(context, saved.map { it.mime })))
            val first = saved.first()
            // one file opens itself; for more, the first one is where the gallery starts
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(first.uri, first.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            b.setContentIntent(open(view))
            b.addAction(Notification.Action.Builder(null, context.getString(R.string.near_open), open(view)).build())
            b.addAction(Notification.Action.Builder(null, context.getString(R.string.near_share), open(share(saved))).build())
            picture(first)?.let { b.setLargeIcon(it).setStyle(Notification.BigPictureStyle().bigPicture(it).bigLargeIcon(null as Bitmap?)) }
        }
        nm.notify(next(), b.build())
    }

    fun failed(name: String, text: String) {
        nm.notify(
            next(),
            Notification.Builder(context, ASK).setSmallIcon(R.drawable.ic_stat_cove).setContentTitle(name).setContentText(text).setAutoCancel(true).build()
        )
    }

    /** Made by the media provider in its own process; this app never opens a picture that came from outside. */
    private fun picture(s: NearStore.Saved): Bitmap? {
        if (!s.mime.startsWith("image/") && !s.mime.startsWith("video/")) return null
        return runCatching { context.contentResolver.loadThumbnail(s.uri, Size(768, 768), null) }.getOrNull()
    }

    private fun share(saved: List<NearStore.Saved>): Intent {
        val uris = ArrayList(saved.map { it.uri })
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.type = saved.map { it.mime }.distinct().singleOrNull() ?: "*/*"
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    private fun open(i: Intent) =
        PendingIntent.getActivity(context, next(), i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)

    private fun act(action: String) =
        PendingIntent.getBroadcast(context, 0, Intent(context, NearActions::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    private fun button(label: Int, action: String, unlock: Boolean) =
        Notification.Action.Builder(null, context.getString(label), act(action)).setAuthenticationRequired(unlock).build()

    companion object {
        private const val ASK = "cove_near_ask"
        private const val FLOW = "cove_near_flow"
        private const val ASK_ID = 3001
        const val IN_ID = 3002
        const val OUT_ID = 3003
        private val ids = java.util.concurrent.atomic.AtomicInteger(3100)
        private fun next() = ids.incrementAndGet()
    }
}
