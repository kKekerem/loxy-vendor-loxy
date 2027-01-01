/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.power

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.Log
import java.io.File
import java.util.zip.ZipFile

/** The crystal of the boot animation: one frame of that animation's own loop, read from the phone. */
object CrystalPicture {
    /** The animation's frame, and the piece of it with the crystal in it. */
    const val FRAME_W = 720
    const val FRAME_H = 1280
    val PIECE = Rect(216, 392, 488, 880)

    /** The crystal's corners in the frame, clockwise from the upper point. */
    val CORNERS = floatArrayOf(430f, 452f, 447f, 680f, 413f, 735f, 310f, 818f, 255f, 601f, 270f, 555f)

    private const val FILE = "/product/media/bootanimation.zip"

    /** Where the drawing workshop, which has no phone around it, keeps that file. */
    @JvmField var workshop: String? = null

    /** Null when this phone's boot animation is another one. Reads a file: not for the main thread. */
    fun load(): Bitmap? =
        runCatching {
            ZipFile(File(workshop ?: FILE)).use { zip ->
                val desc = zip.getInputStream(zip.getEntry("desc.txt")).bufferedReader().readLines()
                if (desc[0].trim().split(' ').take(2) != listOf("$FRAME_W", "$FRAME_H")) return null
                // the part that repeats until the phone is ready
                val loop = desc.drop(1).map { it.trim().split(' ') }.first { it.size > 3 && it[1] == "0" }[3]
                val first = zip.entries().asSequence().map { it.name }.filter { it.startsWith("$loop/") && !it.endsWith("/") }.min()
                val data = zip.getInputStream(zip.getEntry(first)).readBytes()
                val decoder = BitmapRegionDecoder.newInstance(data, 0, data.size)
                try {
                    decoder.decodeRegion(PIECE, BitmapFactory.Options())
                } finally {
                    decoder.recycle()
                }
            }
        }.onFailure { Log.w("CrystalPicture", "no crystal in $FILE", it) }.getOrNull()
}
