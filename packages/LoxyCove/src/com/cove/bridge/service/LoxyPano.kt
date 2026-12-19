package com.cove.bridge.service

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Loxy OS (item 221, 16 Dec): the phone's clipboard follows to the PC from ANY app (WhatsApp, Chrome, Spotify's
 * "copy link", ...), not only from Cove's own button. Cove ships platform-signed, so it holds
 * READ_CLIPBOARD_IN_BACKGROUND (signature|role) and SUPPRESS_CLIPBOARD_ACCESS_NOTIFICATION (signature): the
 * clipboard service lets it read in the background, without a "pasted from your clipboard" toast on every copy.
 *
 * - Settings.Secure [KEY] (Settings > Cove, "Pano köprüsü"): 1 on (default), 0 off.
 * - Never a clip marked sensitive ([ClipDescription.EXTRA_IS_SENSITIVE]: passwords and codes copied by password
 *   managers, keyboards, OTP), never the PC's own text Cove just put there (no echo), text only, at most [MAX] chars.
 * - Without the permission (an old adb build) nothing changes: the manual button in Cove stays.
 */
class LoxyPano(private val context: Context, private val send: (String) -> Boolean) {
    private val cm = context.getSystemService(ClipboardManager::class.java)
    private val listener = ClipboardManager.OnPrimaryClipChangedListener { onChanged() }
    @Volatile private var fromPc: String? = null
    private var last: String? = null
    private var started = false

    fun start() {
        if (started || cm == null) return
        if (context.checkSelfPermission(READ_IN_BACKGROUND) != PackageManager.PERMISSION_GRANTED) return
        cm.addPrimaryClipChangedListener(listener)
        started = true
    }

    fun stop() {
        if (started) cm?.removePrimaryClipChangedListener(listener)
        started = false
    }

    /** The PC's text Cove is about to put on the clipboard: it is not sent back. */
    fun fromPc(text: String) {
        fromPc = text.trim()
    }

    private fun onChanged() {
        if (!enabled()) return
        val clip = runCatching { cm?.primaryClip }.getOrNull() ?: return
        val desc = clip.description ?: return
        if (desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) return
        if (!desc.hasMimeType("text/*") || clip.itemCount == 0) return
        val text = runCatching { clip.getItemAt(0).coerceToText(context)?.toString() }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX) return
        if (text == fromPc) {
            fromPc = null
            last = text
            return
        }
        if (text == last) return
        last = text
        send(text)
    }

    private fun enabled(): Boolean =
        runCatching { Settings.Secure.getInt(context.contentResolver, KEY, 1) != 0 }.getOrDefault(true)

    companion object {
        const val KEY = "loxy_cove_pano"
        private const val MAX = 64 * 1024
        private const val READ_IN_BACKGROUND = "android.permission.READ_CLIPBOARD_IN_BACKGROUND"
    }
}
