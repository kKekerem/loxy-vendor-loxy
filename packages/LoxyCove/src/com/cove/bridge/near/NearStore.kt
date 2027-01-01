package com.cove.bridge.near

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Where received files go: pictures to Pictures/Cove, videos to Movies/Cove, everything else to Download/Cove. A file stays
 * hidden from other apps until its last byte is here.
 */
internal class NearStore(context: Context) {
    class Saved(val uri: Uri, val name: String, val mime: String)

    private val resolver = context.contentResolver
    private val open = HashMap<Int, Saved>()
    private val done = ArrayList<Saved>()

    val saved: List<Saved> get() = synchronized(open) { done.toList() }

    /** [bytes] and a little more, so that the phone does not end up without any room. */
    fun hasRoom(bytes: Long): Boolean =
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes - bytes.coerceAtLeast(0) > SPARE

    fun open(index: Int, item: NearItem): OutputStream {
        val mime = typeOf(item)
        val (where, folder) = when {
            mime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            mime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
        }
        try {
            val uri = resolver.insert(where, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/Cove")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) ?: throw IOException("no entry for ${item.name}")
            synchronized(open) { open[index] = Saved(uri, item.name, mime) }
            val out = resolver.openOutputStream(uri, "w") ?: throw IOException("no stream for ${item.name}")
            return object : FilterOutputStream(out) {
                // the parent class hands bytes over one by one
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            }
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
    }

    fun finish(index: Int) {
        val s = synchronized(open) { open.remove(index) } ?: return
        try {
            resolver.update(s.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
        synchronized(open) { done += s }
    }

    /** Files that did not arrive whole go. */
    fun discard() {
        val half = synchronized(open) { open.values.toList().also { open.clear() } }
        half.forEach { runCatching { resolver.delete(it.uri, null, null) } }
    }

    companion object {
        private const val SPARE = 200L * 1024 * 1024

        /** By the name, as every other app will judge it by the name too; what the sender says counts only without one. */
        fun typeOf(item: NearItem): String {
            val extension = item.name.substringAfterLast('.', "").lowercase()
            if (extension.isEmpty()) return item.mime
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        }
    }
}
