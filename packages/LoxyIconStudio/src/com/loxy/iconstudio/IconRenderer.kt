/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.iconstudio

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Process
import android.util.Log
import com.android.launcher3.icons.MonochromeIconFactory
import com.loxy.common.LoxyGlassShader
import java.nio.ByteBuffer
import org.xmlpull.v1.XmlPullParser

/** An app of the preview grid. */
class PreviewApp(val label: String, val info: LauncherActivityInfo)

/**
 * Draws the studio preview exactly the way the launcher draws the flat icon modes
 * (LoxyGlassIconRenderer.drawFlat, 11 Nov): the plate colour fills the system icon shape and
 * the glyph sits on it, crisp and without any effect. The glyph comes from the same sources in
 * the same order: the adaptive icon's monochrome layer, the Lawnicons glyph of the app, the
 * automatic monochrome of the icon; it is scaled to the same share of the plate. Trio draws its
 * third colour as a hard offset copy of the glyph. Not thread safe: one render thread.
 */
class IconRenderer(private val context: Context) {
    private val lawnicons: Map<String, Int> by lazy { loadLawnicons() }
    private val lawniconsRes: Resources? by lazy {
        try {
            context.packageManager.getResourcesForApplication(LAWNICONS)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun render(app: PreviewApp, size: Int, look: IconLook): Bitmap {
        val icon = adaptive(app.info.getIcon(0))
        icon.setBounds(0, 0, size, size)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (!look.flat) {
            icon.draw(c)
            return out
        }
        val mask = Path(icon.iconMask)
        paint.colorFilter = null
        paint.color = look.bg
        c.drawPath(mask, paint)
        val glyph = glyphAlpha(icon, app.info.componentName, size)
        val save = c.save()
        c.clipPath(mask)
        if (look.mode == LoxyGlassShader.MODE_TRIO && Color.alpha(look.detail) != 0) {
            val off = size * TRIO_OFFSET
            paint.color = look.detail or 0xFF000000.toInt()
            c.drawBitmap(glyph, off, off, paint)
        }
        paint.color = look.glyph
        c.drawBitmap(glyph, 0f, 0f, paint)
        c.restoreToCount(save)
        glyph.recycle()
        return out
    }

    private fun adaptive(d: Drawable): AdaptiveIconDrawable =
        d as? AdaptiveIconDrawable
            ?: AdaptiveIconDrawable(
                ColorDrawable(Color.WHITE),
                InsetDrawable(d, AdaptiveIconDrawable.getExtraInsetFraction()),
            )

    /** The glyph as an alpha mask of [size], normalised like the launcher does. */
    private fun glyphAlpha(icon: AdaptiveIconDrawable, cn: ComponentName, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        val c = Canvas(out)
        val inset = size / 4
        val mono = icon.monochrome
        if (mono != null) {
            mono.setBounds(-inset, -inset, size + inset, size + inset)
            mono.draw(c)
            return normalize(out, size)
        }
        val pack = packGlyph(cn)
        if (pack != null) {
            pack.setBounds(-inset, -inset, size + inset, size + inset)
            pack.draw(c)
            return normalize(out, size)
        }
        val generated = MonochromeIconFactory(size).wrap(icon)
        generated.setBounds(0, 0, size, size)
        generated.draw(c)
        return normalize(out, size)
    }

    private fun packGlyph(cn: ComponentName): Drawable? {
        val res = lawniconsRes ?: return null
        val id = lawnicons[cn.flattenToString()] ?: lawnicons[cn.packageName] ?: return null
        return try {
            res.getDrawableForDensity(id, res.displayMetrics.densityDpi, null)
        } catch (e: Resources.NotFoundException) {
            null
        }
    }

    /** Lawnicons appfilter: flattened component and package -> drawable id. */
    private fun loadLawnicons(): Map<String, Int> {
        val res = lawniconsRes ?: return emptyMap()
        val map = HashMap<String, Int>()
        try {
            val xmlId = res.getIdentifier("appfilter", "xml", LAWNICONS)
            if (xmlId == 0) return map
            res.getXml(xmlId).use { parser ->
                val ids = HashMap<String, Int>()
                var type = parser.next()
                while (type != XmlPullParser.END_DOCUMENT) {
                    if (type == XmlPullParser.START_TAG && parser.name == "item" &&
                        !"true".equals(parser.getAttributeValue(null, "drawableIgnore"), true)
                    ) {
                        val component = parser.getAttributeValue(null, "component")
                        val drawable = parser.getAttributeValue(null, "drawable")
                        val cn = component?.let { parseComponent(it) }
                        if (cn != null && !drawable.isNullOrEmpty()) {
                            val id =
                                ids.getOrPut(drawable) {
                                    res.getIdentifier(drawable, "drawable", LAWNICONS).takeIf {
                                        it != 0
                                    } ?: res.getIdentifier(drawable, "mipmap", LAWNICONS)
                                }
                            if (id != 0) {
                                map[cn.flattenToString()] = id
                                map.putIfAbsent(cn.packageName, id)
                            }
                        }
                    }
                    type = parser.next()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read the Lawnicons appfilter", e)
        }
        return map
    }

    companion object {
        private const val TAG = "LoxyIconStudio"
        private const val LAWNICONS = "app.lawnchair.lawnicons"
        /** Share of the plate every glyph's larger side takes (launcher GLYPH_EXTENT). */
        private const val GLYPH_EXTENT = 0.5f
        private const val GLYPH_ALPHA_MIN = 24
        /** Offset of the trio detail copy (launcher drawFlat). */
        private const val TRIO_OFFSET = 0.03f

        /** Preferred apps of the preview grid (Loxy defaults), then the rest by name. */
        private val PREFERRED =
            listOf(
                "com.google.android.dialer",
                "com.google.android.apps.messaging",
                "com.loxy.camera",
                "com.android.chrome",
                "com.android.settings",
                "com.google.android.deskclock",
                "com.google.android.apps.photos",
                "com.google.android.calendar",
                "com.google.android.contacts",
                "com.loxy.calculator",
                "com.google.android.youtube",
                "com.android.vending",
            )

        fun previewApps(context: Context, count: Int): List<PreviewApp> {
            val la = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
            val all =
                la.getActivityList(null, Process.myUserHandle())
                    .filter { it.componentName.packageName != context.packageName }
                    .map { PreviewApp(it.label.toString(), it) }
            val byPkg = all.groupBy { it.info.componentName.packageName }
            val picked = PREFERRED.mapNotNull { byPkg[it]?.firstOrNull() }.toMutableList()
            for (app in all.sortedBy { it.label.lowercase() }) {
                if (picked.size >= count) break
                if (picked.none { it.info.componentName == app.info.componentName }) picked += app
            }
            return picked.take(count)
        }

        private fun parseComponent(value: String): ComponentName? {
            val start = value.indexOf('{')
            val end = value.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val inner = value.substring(start + 1, end)
            val slash = inner.indexOf('/')
            if (slash <= 0 || slash == inner.length - 1) return null
            val pkg = inner.substring(0, slash)
            var cls = inner.substring(slash + 1)
            if (cls.startsWith(".")) cls = pkg + cls
            return ComponentName(pkg, cls)
        }

        /** Scales and centres the ink of [a] to GLYPH_EXTENT of the plate (recycles [a]). */
        private fun normalize(a: Bitmap, size: Int): Bitmap {
            val w = a.width
            val h = a.height
            val stride = a.rowBytes
            val buf = ByteBuffer.allocate(stride * h)
            a.copyPixelsToBuffer(buf)
            val px = buf.array()
            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1
            for (y in 0 until h) {
                val row = y * stride
                for (x in 0 until w) {
                    if ((px[row + x].toInt() and 0xFF) > GLYPH_ALPHA_MIN) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX < minX || maxY < minY) return a
            val bw = (maxX - minX + 1).toFloat()
            val bh = (maxY - minY + 1).toFloat()
            val scale = size * GLYPH_EXTENT / maxOf(bw, bh)
            val m = Matrix()
            m.setTranslate(-(minX + bw / 2f), -(minY + bh / 2f))
            m.postScale(scale, scale)
            m.postTranslate(size / 2f, size / 2f)
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
            Canvas(out).drawBitmap(a, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            a.recycle()
            return out
        }
    }
}
