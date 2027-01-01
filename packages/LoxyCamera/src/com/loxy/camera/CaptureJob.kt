/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.camera

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * Another app asked for one picture or video (IMAGE_CAPTURE, VIDEO_CAPTURE; item 333.3). The file stays in this app's
 * cache until the user says "Kullan": then it goes to the place the app named ([output]), or back in the answer itself
 * the way Android defines it: a small picture for a photo, an entry of the gallery for a video.
 */
class CaptureJob
private constructor(
    val video: Boolean,
    private val output: Uri?,
    val front: Boolean,
    /** Limits the app set for a video; 0 = none. */
    val seconds: Int,
    val bytes: Long,
    /** The app wants a small video (a message), not the best one. */
    val small: Boolean,
) {
    fun newFile(context: Context): File {
        val dir = File(context.cacheDir, "cekim")
        dir.mkdirs()
        // at most one waits; what an ended camera left behind goes
        dir.listFiles()?.forEach { it.delete() }
        return File.createTempFile("cekim", if (video) ".mp4" else ".jpg", dir)
    }

    /** Hands [file] over; the answer for the app, or null when it could not be written. Not on the main thread. */
    fun deliver(context: Context, file: File): Intent? {
        try {
            if (output != null) {
                copy(context, file, output)
                return Intent().setData(output)
            }
            if (!video) return Intent("inline-data").putExtra("data", small(file))
            val name = "LOXY_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date()) + ".mp4"
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera")
                }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            copy(context, file, uri)
            return Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: IOException) {
            Log.w("LoxyCamera", "Unable to hand the capture over", e)
        } catch (e: SecurityException) {
            Log.w("LoxyCamera", "No access to the app's file", e)
        } finally {
            file.delete()
        }
        return null
    }

    private fun copy(context: Context, file: File, to: Uri) {
        val out = context.contentResolver.openOutputStream(to, "rwt") ?: throw IOException("no stream for $to")
        out.use { o -> file.inputStream().use { it.copyTo(o) } }
    }

    /** The answer itself can carry only a little picture (Android's own camera gives about 50 000 pixels). */
    private fun small(file: File): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
            val s = sqrt(50_000f / (info.size.width.toFloat() * info.size.height)).coerceAtMost(1f)
            d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    companion object {
        fun of(activity: Activity): CaptureJob? {
            val i = activity.intent ?: return null
            val video = i.action == MediaStore.ACTION_VIDEO_CAPTURE
            val photo = i.action == MediaStore.ACTION_IMAGE_CAPTURE || i.action == MediaStore.ACTION_IMAGE_CAPTURE_SECURE
            if (!video && !photo) return null
            // nobody is waiting for an answer: an ordinary camera
            if (activity.callingActivity == null && !i.hasExtra(MediaStore.EXTRA_OUTPUT)) return null
            return CaptureJob(
                video,
                i.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri::class.java),
                i.getBooleanExtra("android.intent.extra.USE_FRONT_CAMERA", false) ||
                    i.getIntExtra("android.intent.extras.CAMERA_FACING", 0) == 1,
                i.getIntExtra(MediaStore.EXTRA_DURATION_LIMIT, 0),
                // apps give it as either kind of number
                (i.extras?.get(MediaStore.EXTRA_SIZE_LIMIT) as? Number)?.toLong() ?: 0L,
                video && i.getIntExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1) == 0,
            )
        }
    }
}
