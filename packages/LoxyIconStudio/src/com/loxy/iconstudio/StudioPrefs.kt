/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.iconstudio

import android.content.ContentResolver
import android.content.Context
import android.content.om.OverlayManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Process
import android.provider.Settings
import android.util.Log
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassShader
import com.loxy.common.LoxyIconColors
import com.loxy.common.LoxyKeys
import org.json.JSONException
import org.json.JSONObject

/** Colours of one icon look, resolved the way the launcher resolves them. */
data class IconLook(val mode: String, val bg: Int, val glyph: Int, val detail: Int) {
    /** True for the flat modes (plate + glyph); false draws the app's own icon. */
    val flat: Boolean
        get() = mode == LoxyGlassShader.MODE_DUO || mode == LoxyGlassShader.MODE_TRIO ||
            mode == LoxyGlassShader.MODE_TINTED || mode == LoxyGlassShader.MODE_PIXEL
}

/** One colour choice: what the key stores ("" = the mode's own default) and its name. */
data class Swatch(val value: String, val label: String)

/**
 * The launcher's icon keys (loxy_icon_mode and the colour roles, Settings.Secure) and the
 * system icon shape (theme JSON + overlay), read and written here. Values are the ones the
 * launcher and Settings > Loxy UI use, so all three stay in step.
 */
object StudioPrefs {
    private const val TAG = "LoxyIconStudio"
    private const val CAT_SHAPE = "android.theme.customization.adaptive_icon_shape"
    const val DEFAULT_MODE = LoxyGlassShader.MODE_DUO
    // item 246 (16 Dec): the default is the soft shape ("hala hepsi kare ... daha da yumuşat")
    const val DEFAULT_SHAPE = "com.loxy.overlay.shape.soft"

    val MODES =
        listOf(
            LoxyGlassShader.MODE_DUO to "İki renk",
            LoxyGlassShader.MODE_TRIO to "Üç renk",
            LoxyGlassShader.MODE_TINTED to "Tek renk",
            LoxyGlassShader.MODE_PIXEL to "Pixel",
            LoxyGlassShader.MODE_DEFAULT to "Orijinal",
        )

    val SHAPES =
        listOf(
            "com.loxy.overlay.shape.squircle" to "Squircle",
            "com.loxy.overlay.shape.circle" to "Daire",
            "com.loxy.overlay.shape.teardrop" to "Damla",
            "com.loxy.overlay.shape.hexagon" to "Altıgen",
            "com.loxy.overlay.shape.pebble" to "Çakıl",
            "com.loxy.overlay.shape.soft" to "Yumuşak",
            "com.loxy.overlay.shape.blob" to "Organik",
            "com.loxy.overlay.shape.cookie7" to "Kurabiye",
            "com.loxy.overlay.shape.cookie9" to "Dalgalı",
            "com.loxy.overlay.shape.clover" to "Yonca",
            "com.loxy.overlay.shape.flower" to "Çiçek",
            "com.loxy.overlay.shape.sunny" to "Güneş",
        )

    /** Colour choices of every role: the mode default, the wallpaper, the accent, fixed tones. */
    val SWATCHES =
        listOf(
            Swatch("", "Otomatik"),
            Swatch(LoxyIconColors.WALLPAPER_1, "Duvar kağıdı 1"),
            Swatch(LoxyIconColors.WALLPAPER_2, "Duvar kağıdı 2"),
            Swatch(LoxyIconColors.WALLPAPER_3, "Duvar kağıdı 3"),
            Swatch("accent1_600", "Vurgu"),
            Swatch("accent1_200", "Açık vurgu"),
            Swatch("#000000", "Siyah"),
            Swatch("#1C1C1E", "Grafit"),
            Swatch("#FFFFFF", "Beyaz"),
            Swatch("#E53935", "Kırmızı"),
            Swatch("#FB8C00", "Turuncu"),
            Swatch("#FDD835", "Sarı"),
            Swatch("#43A047", "Yeşil"),
            Swatch("#00ACC1", "Turkuaz"),
            Swatch("#1E88E5", "Mavi"),
            Swatch("#3949AB", "Lacivert"),
            Swatch("#8E24AA", "Mor"),
            Swatch("#D81B60", "Pembe"),
            Swatch("#6D4C41", "Kahve"),
        )

    fun mode(cr: ContentResolver): String =
        Settings.Secure.getString(cr, LoxyKeys.ICON_MODE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_MODE

    /** The stored colour role of [key], "" when the mode default is used. */
    fun role(cr: ContentResolver, key: String): String =
        Settings.Secure.getString(cr, key)?.trim() ?: ""

    fun put(cr: ContentResolver, key: String, value: String) {
        Settings.Secure.putString(cr, key, value)
    }

    fun shape(cr: ContentResolver): String =
        overlayJson(cr).optString(CAT_SHAPE, "").ifEmpty { DEFAULT_SHAPE }

    /**
     * Picks the system icon shape like Settings > Loxy UI does: the theme JSON (re-applied by
     * the theming service and LoxyServices' ThemeOverlayEnforcer) and the overlay itself.
     */
    fun putShape(context: Context, pkg: String) {
        val cr = context.contentResolver
        try {
            val json = overlayJson(cr)
            json.put(CAT_SHAPE, pkg)
            // The theming service only re-applies when the timestamp changes.
            json.put("_applied_timestamp", System.currentTimeMillis())
            Settings.Secure.putString(
                cr,
                Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES,
                json.toString(),
            )
        } catch (e: JSONException) {
            Log.w(TAG, "Unable to write the theme JSON", e)
        }
        try {
            context
                .getSystemService(OverlayManager::class.java)
                ?.setEnabledExclusiveInCategory(pkg, Process.myUserHandle())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to enable $pkg", e)
        }
    }

    /** Back to the Loxy defaults: two colours from the wallpaper, white glyph, squircle. */
    fun reset(context: Context) {
        val cr = context.contentResolver
        put(cr, LoxyKeys.ICON_MODE, DEFAULT_MODE)
        put(cr, LoxyKeys.ICON_COLOR_BG, "")
        put(cr, LoxyKeys.ICON_COLOR_GLYPH, "")
        put(cr, LoxyKeys.ICON_COLOR_DETAIL, "")
        put(cr, LoxyKeys.ICON_APP_COLORS, "")
        if (shape(cr) != DEFAULT_SHAPE) putShape(context, DEFAULT_SHAPE)
    }

    // ------------------------------------------------ per-app colours (flat modes)

    /** Raw per-app colours: {"pkg": {"bg": role, "glyph": role}} (launcher LoxyIconStyle). */
    fun appColors(cr: ContentResolver): String = role(cr, LoxyKeys.ICON_APP_COLORS)

    /** The stored [part] ("bg" / "glyph") of [pkg] in [raw], "" when the app has none. */
    fun appRole(raw: String, pkg: String, part: String): String =
        parse(raw).optJSONObject(pkg)?.optString(part, "") ?: ""

    /** Stores [value] as the [part] colour of [pkg] ("" removes it); returns the new raw JSON. */
    fun putAppRole(cr: ContentResolver, pkg: String, part: String, value: String): String {
        val json = parse(appColors(cr))
        val app = json.optJSONObject(pkg) ?: JSONObject()
        if (value.isEmpty()) app.remove(part) else app.put(part, value)
        if (app.length() == 0) json.remove(pkg) else json.put(pkg, app)
        val raw = if (json.length() == 0) "" else json.toString()
        put(cr, LoxyKeys.ICON_APP_COLORS, raw)
        return raw
    }

    /** [look] with the colours [pkg] has of its own in [raw]. */
    fun lookForApp(context: Context, look: IconLook, raw: String, pkg: String): IconLook {
        if (raw.isEmpty() || !look.flat) return look
        val o = parse(raw).optJSONObject(pkg) ?: return look
        val bg = o.optString("bg", "")
        val glyph = o.optString("glyph", "")
        return look.copy(
            bg = if (bg.isEmpty()) look.bg else LoxyIconColors.resolve(context, bg, true)
                .takeIf { it != 0 } ?: look.bg,
            glyph = if (glyph.isEmpty()) look.glyph else LoxyIconColors.resolve(context, glyph, false)
                .takeIf { it != 0 } ?: look.glyph,
        )
    }

    private fun parse(raw: String): JSONObject =
        try {
            if (raw.isEmpty()) JSONObject() else JSONObject(raw)
        } catch (e: JSONException) {
            JSONObject()
        }

    private fun overlayJson(cr: ContentResolver): JSONObject =
        try {
            JSONObject(
                Settings.Secure.getString(cr, Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES)
                    ?: "{}"
            )
        } catch (e: JSONException) {
            JSONObject()
        }

    /**
     * The concrete colours of [mode] with the stored roles, mirroring LoxyIconStyle.resolve in
     * the launcher (same defaults per mode).
     */
    fun look(context: Context, mode: String, bg: String, glyph: String, detail: String): IconLook {
        val night =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        fun color(role: String, plate: Boolean, fallback: () -> Int): Int {
            val c = if (role.isEmpty()) 0 else LoxyIconColors.resolve(context, role, plate)
            return if (c != 0) c else fallback()
        }
        fun sys(role: String, fallback: Int): Int {
            val c = LoxyIconColors.resolve(context, role, true)
            return if (c != 0) c else fallback
        }
        return when (mode) {
            LoxyGlassShader.MODE_TINTED ->
                IconLook(
                    mode,
                    color(bg, true) {
                        sys(
                            if (night) "neutral1_900" else "neutral1_10",
                            if (night) 0xFF1B1B1F.toInt() else 0xFFFDFCFF.toInt(),
                        )
                    },
                    color(glyph, false) {
                        sys(if (night) "accent1_200" else "accent1_600", LoxyDesign.ACCENT_DEFAULT)
                    },
                    0,
                )
            LoxyGlassShader.MODE_PIXEL ->
                IconLook(
                    mode,
                    color(bg, true) { sys("accent2_600", 0xFF565E71.toInt()) },
                    color(glyph, false) { Color.WHITE },
                    0,
                )
            LoxyGlassShader.MODE_DUO,
            LoxyGlassShader.MODE_TRIO ->
                IconLook(
                    mode,
                    color(bg, true) {
                        LoxyIconColors.resolve(context, LoxyIconColors.DEFAULT_BG, true)
                    },
                    color(glyph, false) {
                        LoxyIconColors.resolve(context, LoxyIconColors.DEFAULT_GLYPH, false)
                    },
                    if (mode == LoxyGlassShader.MODE_TRIO) {
                        color(detail, false) {
                            LoxyIconColors.resolve(context, LoxyIconColors.DEFAULT_DETAIL, false)
                        }
                    } else {
                        0
                    },
                )
            else -> IconLook(mode, 0, 0, 0)
        }
    }

    /** The colour a swatch shows for a role ([plate] for the background role). */
    fun swatchColor(
        context: Context,
        look: IconLook,
        swatch: Swatch,
        role: String,
        inherit: Boolean = false,
    ): Int {
        if (swatch.value.isNotEmpty()) {
            return LoxyIconColors.resolve(context, swatch.value, role == LoxyKeys.ICON_COLOR_BG)
        }
        // "Otomatik": for one app the colour every app has ([look]), else what the mode uses
        // without a stored role.
        val auto = if (inherit) look else look(context, look.mode, "", "", "")
        return when (role) {
            LoxyKeys.ICON_COLOR_BG -> auto.bg
            LoxyKeys.ICON_COLOR_GLYPH -> auto.glyph
            else -> auto.detail
        }
    }
}
