package com.cove.bridge.near

import android.content.Context
import android.text.format.Formatter
import com.cove.bridge.R
import com.cove.bridge.pc.PcCall
import com.cove.bridge.pc.PcClient

/** Cove Nearby in words. */
object NearText {
    /** "3 photos", "report.pdf", "a link", with the size when it is known. */
    fun offer(c: Context, o: NearOffer): String {
        if (o.items.isEmpty()) return c.getString(R.string.near_a_text)
        val what = if (o.items.size == 1) o.items[0].name else files(c, o.items.map { NearStore.typeOf(it) })
        return if (o.totalBytes < 0) what else "$what · ${size(c, o.totalBytes)}"
    }

    fun files(c: Context, types: List<String>): String {
        val id = when {
            types.all { it.startsWith("image/") } -> R.plurals.near_photos
            types.all { it.startsWith("video/") } -> R.plurals.near_videos
            else -> R.plurals.near_files
        }
        return c.resources.getQuantityString(id, types.size, types.size)
    }

    fun size(c: Context, bytes: Long): String = Formatter.formatShortFileSize(c, bytes)

    fun code(code: String) = code.chunked(3).joinToString(" ")

    /** Why it did not work, in a sentence that says what to do about it. */
    fun reason(c: Context, reason: String): String = c.getString(
        when (reason) {
            NearException.DECLINED -> R.string.near_why_declined
            NearException.BUSY -> R.string.near_why_busy
            NearException.CANCELLED -> R.string.near_why_cancelled
            NearException.FULL -> R.string.near_why_full
            NearException.FILE -> R.string.near_why_file
            NearException.TIMEOUT -> R.string.near_why_timeout
            NearException.NO_WAY -> R.string.near_why_no_way
            NearException.UNKNOWN -> R.string.near_why_unknown
            NearException.BROKEN -> R.string.near_why_broken
            NearSendService.PC_AWAY, PcClient.NO_PC -> R.string.near_why_pc_away
            PcCall.STRANGER -> R.string.pair_stranger
            else -> R.string.near_why_lost
        }
    )
}
