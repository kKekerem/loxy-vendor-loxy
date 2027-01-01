/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

import android.app.ActivityManager
import android.app.WallpaperManager
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import com.loxy.common.LoxyWallMotion
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The lock screen wallpaper as the clock needs it: a copy at screen size and the subject layer (LoxyServices
 * DepthMaskController, content://com.loxy.services.depth/lock) for the depth effect: where the
 * subject is in front, the clock draws the wallpaper itself again, so the numerals pass behind
 * it. Loaded off the main thread, shared by every clock view of the process.
 */
class LoxyGlassBackdrop private constructor(private val context: Context) {

    /** A loaded state; every bitmap is in its own pixel space, see [pictureToScreen]. */
    class State(
        val sharp: Bitmap,
        val depth: Bitmap?,
        val screenW: Int,
        val screenH: Int,
        val dim: Float,
        /** Extra scale over the centre crop (the parallax wallpaper's travel margin). */
        val zoom: Float = 1f,
    )

    @Volatile var state: State? = null
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker: Handler =
        Handler(HandlerThread("loxy-glass").apply { start() }.looper)
    private val listeners = LinkedHashSet<Runnable>()
    private val reload = Runnable { load() }

    init {
        val observer =
            object : ContentObserver(worker) {
                override fun onChange(selfChange: Boolean) = schedule()
            }
        val cr = context.contentResolver
        for (k in listOf(KEY_DEPTH_VERSION, KEY_DEPTH_ENABLED, KEY_WALL_DIM, KEY_PARALLAX_PICTURE,
                KEY_PARALLAX_ZOOM)) {
            cr.registerContentObserver(Settings.Secure.getUriFor(k), false, observer)
        }
        try {
            WallpaperManager.getInstance(context)
                .addOnColorsChangedListener({ _, _ -> schedule() }, worker)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No wallpaper change events", e)
        }
        schedule()
    }

    fun addListener(r: Runnable) {
        listeners.add(r)
    }

    fun removeListener(r: Runnable) {
        listeners.remove(r)
    }

    private fun schedule() {
        worker.removeCallbacks(reload)
        worker.postDelayed(reload, 400)
    }

    private fun load() {
        val next =
            try {
                build()
            } catch (t: Throwable) {
                Log.w(TAG, "Glass backdrop unavailable", t)
                null
            }
        main.post {
            val old = state
            state = next
            listeners.toList().forEach { it.run() }
            // The views redraw from the new state first; the old bitmaps go afterwards.
            if (old != null && old !== next) {
                main.post {
                    old.sharp.recycle()
                    old.depth?.recycle()
                }
            }
        }
    }

    private fun build(): State? {
        val wm = WallpaperManager.getInstance(context)
        val which =
            if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0) WallpaperManager.FLAG_LOCK
            else WallpaperManager.FLAG_SYSTEM
        val cr = context.contentResolver
        // The Loxy parallax wallpaper on the lock screen: its own picture, depth layer and zoom
        // (ParallaxWallpaperService publishes them; a photo there has no glass backdrop).
        val parallax =
            which == WallpaperManager.FLAG_SYSTEM &&
                wm.wallpaperInfo?.component?.className == PARALLAX_SERVICE
        val picture =
            if (parallax) {
                val path = Settings.Secure.getString(cr, KEY_PARALLAX_PICTURE)
                if (path.isNullOrEmpty()) return null
                BitmapFactory.decodeFile(path) ?: return null
            } else {
                // A lock-only picture if there is one, else the home picture: begonia keeps a
                // lock "fallback" record (INITIALIZE_FALLBACK) whose id is > 0 although the home
                // picture is on both screens, and asking it for a bitmap gave nothing usable, so
                // the clock drew its gradient stand-in instead of glass (11 Nov).
                val user = ActivityManager.getCurrentUser()
                (if (which == WallpaperManager.FLAG_LOCK)
                    wm.getBitmapAsUser(user, false, WallpaperManager.FLAG_LOCK, false)
                else null)
                    ?: wm.getBitmapAsUser(user, false, WallpaperManager.FLAG_SYSTEM, true)
                    ?: run {
                        Log.w(TAG, "No wallpaper bitmap for the glass clock")
                        return null
                    }
            }
        val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val sw = bounds.width()
        val sh = bounds.height()
        // A copy at screen resolution (the centre-crop scale, never upscaled).
        val crop = max(sw / picture.width.toFloat(), sh / picture.height.toFloat())
        val sharp = scaled(picture, minOf(1f, crop))
        if (picture !== sharp) picture.recycle()
        val depth =
            if (Settings.Secure.getInt(cr, KEY_DEPTH_ENABLED, 1) == 0) null
            else if (parallax)
                Settings.Secure.getString(cr, KEY_PARALLAX_DEPTH)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { BitmapFactory.decodeFile(it) }
            else
                try {
                    cr.openInputStream(DEPTH_URI)?.use { BitmapFactory.decodeStream(it) }
                } catch (e: Exception) {
                    null // no layer (nothing in the picture, or the effect is off)
                }
        val dim = Settings.Secure.getFloat(cr, KEY_WALL_DIM, 0f).coerceIn(0f, 1f)
        val zoom =
            if (parallax) Settings.Secure.getFloat(cr, KEY_PARALLAX_ZOOM, 1f).coerceIn(1f, 2f)
            else 1f
        return State(sharp, depth, sw, sh, dim, zoom)
    }

    private fun scaled(b: Bitmap, k: Float): Bitmap {
        val w = (b.width * k).roundToInt().coerceAtLeast(1)
        val h = (b.height * k).roundToInt().coerceAtLeast(1)
        return if (w == b.width && h == b.height) b else Bitmap.createScaledBitmap(b, w, h, true)
    }

    companion object {
        private const val TAG = "LoxyGlassBackdrop"
        const val KEY_DEPTH_VERSION = "loxy_depth_version"
        const val KEY_DEPTH_ENABLED = "loxy_clock_depth"
        /** Wallpaper dim LoxyServices applies (dark theme), so the redrawn subject matches. */
        const val KEY_WALL_DIM = "loxy_wall_dim"
        private val DEPTH_URI: Uri = Uri.parse("content://com.loxy.services.depth/lock")
        private const val PARALLAX_SERVICE = "com.loxy.wallpapers.ParallaxWallpaperService"
        const val KEY_PARALLAX_PICTURE = "loxy_parallax_picture"
        const val KEY_PARALLAX_DEPTH = "loxy_parallax_depth"
        const val KEY_PARALLAX_ZOOM = "loxy_parallax_zoom"

        @Volatile private var instance: LoxyGlassBackdrop? = null

        fun get(context: Context): LoxyGlassBackdrop =
            instance
                ?: synchronized(this) {
                    instance ?: LoxyGlassBackdrop(context.applicationContext ?: context).also {
                        instance = it
                    }
                }

        /** WindowManager.LayoutParams.TYPE_NOTIFICATION_SHADE: the window the real lock screen is in. */
        private const val LOCK_WINDOW = 2040
        private val seen = RectF()

        /**
         * Maps a copy of the wallpaper of [w] x [h] pixels onto the screen, to where the wallpaper shows it right now
         * ([LoxyWallMotion]); [still]: to where it is once the lock screen is at rest. A [view] outside the lock
         * screen (its picture in the editor) stands on a centre crop. State.zoom: the parallax wallpaper draws its
         * picture larger than its surface. Main thread.
         */
        fun pictureToScreen(w: Int, h: Int, st: State, out: Matrix, view: View, still: Boolean = false) {
            val window = (view.rootView.layoutParams as? WindowManager.LayoutParams)?.type
            if (window != LOCK_WINDOW || !LoxyWallMotion.picture(seen, still)) {
                seen.set(0f, 0f, st.screenW.toFloat(), st.screenH.toFloat())
            }
            val s = max(seen.width() / w, seen.height() / h) * st.zoom
            out.setScale(s, s)
            out.postTranslate(seen.centerX() - w * s / 2f, seen.centerY() - h * s / 2f)
        }
    }
}
