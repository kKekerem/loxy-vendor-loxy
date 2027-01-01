package com.cove.bridge.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import com.cove.bridge.R
import com.cove.bridge.data.CovePrefs
import com.cove.bridge.data.CoveStateStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

class CoveNotificationListener : NotificationListenerService() {

    data class CachedActions(
        val replyAction: Notification.Action?,
        val replyInput: RemoteInput?,
        val allActions: List<Notification.Action>
    )

    companion object {
        @Volatile
        private var instanceRef: WeakReference<CoveNotificationListener>? = null
        private val actionCache = ConcurrentHashMap<String, CachedActions>()
        private val sentIconPackages = ConcurrentHashMap.newKeySet<String>()
        private val packageLargeIcons = ConcurrentHashMap<String, Bitmap>()
        private val packageMediaTitles = ConcurrentHashMap<String, Pair<String, String>>()

        fun getLatestLargeIcon(pkg: String): Bitmap? = packageLargeIcons[pkg]
        fun getLatestMediaTitle(pkg: String): Pair<String, String>? = packageMediaTitles[pkg]

        fun isPermissionGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            return enabled.contains(context.packageName)
        }

        fun clearIconCache() {
            sentIconPackages.clear()
        }

        fun replyToNotification(key: String, text: String): Pair<Boolean, String?> {
            val listener = instanceRef?.get() ?: return false to null
            val gone = listener.getString(R.string.reply_gone)
            val cached = actionCache[key] ?: return false to gone
            val action = cached.replyAction ?: return false to listener.getString(R.string.reply_no_way)
            val remoteInput = cached.replyInput ?: return false to listener.getString(R.string.reply_no_way)
            return try {
                val fillIn = Intent()
                val bundle = Bundle().apply { putCharSequence(remoteInput.resultKey, text) }
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillIn, bundle)
                action.actionIntent.send(listener.applicationContext, 0, fillIn)
                true to null
            } catch (e: PendingIntent.CanceledException) {
                false to gone
            } catch (e: Exception) {
                false to e.message
            }
        }

        fun triggerAction(key: String, actionIndex: Int): Boolean {
            val listener = instanceRef?.get() ?: return false
            val cached = actionCache[key] ?: return false
            val act = cached.allActions.getOrNull(actionIndex) ?: return false
            return try {
                act.actionIntent.send(listener.applicationContext, 0, null)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun dismissNotification(key: String) {
            actionCache.remove(key)
            runCatching { instanceRef?.get()?.cancelNotification(key) }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instanceRef = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBar = sbn ?: return
        if (statusBar.packageName == packageName) return
        if (!CovePrefs(applicationContext).mirrorNotifications) return

        val n = statusBar.notification ?: return
        val extras = n.extras ?: Bundle.EMPTY

        // Capture largeIcon artwork & title for MediaStyle notifications (YouTube, Chrome, VLC, Spotify, etc.)
        val isMediaStyle = extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            n.category == Notification.CATEGORY_TRANSPORT
        if (isMediaStyle) {
            extractLargeIconBitmap(n)?.let { packageLargeIcons[statusBar.packageName] = it }
            val mTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val mSub = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (mTitle.isNotBlank()) packageMediaTitles[statusBar.packageName] = mTitle to mSub
            CoveBridgeService.activeInstance?.onMediaNotificationHint()
            return // Media lives in the dedicated media notch pill, don't spam normal notification toasts
        }

        // Skip ONLY empty group summary containers and silent system background daemons (keep calls, alarms, timers, downloads!)
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (statusBar.isOngoing && n.category == Notification.CATEGORY_SERVICE &&
            (statusBar.packageName == "android" || statusBar.packageName == "com.android.systemui")) {
            return
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extractNotificationBody(extras)
        val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progressVal = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val text = if (progressMax > 0 && progressVal in 0..progressMax) {
            val pct = (progressVal * 100) / progressMax
            if (rawText.isNotBlank()) "$rawText · %$pct" else getString(R.string.done_part, pct)
        } else rawText
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        if (title.isBlank() && text.isBlank()) return

        val appName = resolveAppLabel(statusBar.packageName)
        val actions = n.actions?.toList().orEmpty()
        var replyAction: Notification.Action? = null
        var replyInput: RemoteInput? = null
        val jsonActions = JSONArray()

        actions.forEachIndexed { idx, act ->
            val rInput = act.remoteInputs?.firstOrNull { it.allowFreeFormInput }
            val isReply = rInput != null
            if (isReply && replyAction == null) {
                replyAction = act
                replyInput = rInput
            }
            val label = act.title?.toString()?.trim().orEmpty()
            if (label.isNotBlank()) {
                jsonActions.put(JSONObject().apply {
                    put("index", idx)
                    put("title", label)
                    put("isReply", isReply)
                })
            }
        }

        actionCache[statusBar.key] = CachedActions(replyAction, replyInput, actions)

        val includeIcon = sentIconPackages.add(statusBar.packageName)
        val iconBase64 = if (includeIcon) encodeAppIconBase64(statusBar.packageName) else null

        val payload = JSONObject().apply {
            put("key", statusBar.key)
            put("packageName", statusBar.packageName)
            put("appName", appName)
            put("title", title)
            put("text", text)
            if (!subText.isNullOrBlank()) put("subText", subText)
            put("timestampMs", statusBar.postTime)
            put("canReply", replyAction != null)
            put("replyLabel", replyInput?.label?.toString() ?: "Yanıtla")
            if (!iconBase64.isNullOrBlank()) put("iconBase64", iconBase64)
            put("actions", jsonActions)
        }

        if (CoveBridgeService.sendFromBridge("notification_posted", payload)) {
            CoveStateStore.incrementMirroredNotifications()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        actionCache.remove(key)
        CoveBridgeService.sendFromBridge("notification_removed", JSONObject().apply {
            put("key", key)
        })
    }

    private fun extractNotificationBody(extras: Bundle): String {
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val regularText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()

        val msgBundles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>()?.toTypedArray()
        }

        if (!msgBundles.isNullOrEmpty()) {
            val latest = msgBundles.lastOrNull()
            val msgText = latest?.getCharSequence("text")?.toString()?.trim()
            if (!msgText.isNullOrBlank()) return msgText
        }

        return when {
            !bigText.isNullOrBlank() -> bigText.take(400)
            !regularText.isNullOrBlank() -> regularText.take(400)
            else -> ""
        }
    }

    private fun extractLargeIconBitmap(n: Notification): Bitmap? = try {
        val icon = n.getLargeIcon() ?: return null
        val drawable = icon.loadDrawable(this) ?: return null
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            drawable.bitmap
        } else {
            val w = drawable.intrinsicWidth.coerceIn(64, 256)
            val h = drawable.intrinsicHeight.coerceIn(64, 256)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                drawable.setBounds(0, 0, w, h)
                drawable.draw(c)
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun resolveAppLabel(pkg: String): String = try {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    } catch (_: Exception) {
        pkg.substringAfterLast('.')
    }

    private fun encodeAppIconBase64(pkg: String): String? = try {
        val drawable: Drawable = packageManager.getApplicationIcon(pkg)
        val size = 72
        val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
            Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
        } else {
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                drawable.setBounds(0, 0, size, size)
                drawable.draw(c)
            }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) {
        null
    }
}
