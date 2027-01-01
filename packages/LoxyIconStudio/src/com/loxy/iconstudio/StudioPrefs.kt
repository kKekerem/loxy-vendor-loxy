/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.loxy.iconstudio

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ContentResolver
import android.content.Context
import android.content.om.OverlayManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Process
import android.provider.Settings
import android.util.Log
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassShader
import com.loxy.common.LoxyIconColors
import com.loxy.common.LoxyIconTones
import com.loxy.common.LoxyKeys
import org.json.JSONException
import org.json.JSONObject

/** Colours of one icon look, resolved the way the launcher resolves them. */
data class IconLook(
    val mode: String,
    val bg: Int,
    val glyph: Int,
    val detail: Int,
    /** Item 366, the shades of one colour: 0 deep .. 1 pale, and 0 the app's own colours .. 1 only this one. */
    val shade: Float = 0.5f,
    val strength: Float = 1f,
) {
    /** The app's whole icon in the shades of [bg]. */
    val tones: Boolean
        get() = mode == LoxyGlassShader.MODE_TONES

    /** Item 404.5: only the app's sign, in [glyph]; its plate is the system's glass, dyed with [bg]. */
    val clear: Boolean
        get() = LoxyGlassShader.isClear(mode)

    /** True for the flat modes (plate + glyph); false draws the app's own icon. */
    val flat: Boolean
        get() = mode == LoxyGlassShader.MODE_DUO || mode == LoxyGlassShader.MODE_TRIO ||
            mode == LoxyGlassShader.MODE_TINTED || mode == LoxyGlassShader.MODE_PIXEL || tones
}

/** One colour choice: what the key stores ("" = the mode's own default) and its name. */
data class Swatch(val value: String, val label: String, val short: String = label)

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

    /** The same looks under the same names and in the same order as in Settings > Loxy UI > Simgeler. */
    val MODES =
        listOf(
            LoxyGlassShader.MODE_DEFAULT to "Uygulamanın kendi rengi",
            LoxyGlassShader.MODE_CLEAR to "Berrak",
            LoxyGlassShader.MODE_TINTED to "Tek renk",
            LoxyGlassShader.MODE_TONES to "Renk tonları",
            LoxyGlassShader.MODE_DUO to "İki renk",
            LoxyGlassShader.MODE_TRIO to "Üç renk",
            LoxyGlassShader.MODE_PIXEL to "Pixel",
        )

    /** Item 404.5: the light and the dark side of the clear icons. */
    val LIGHTS =
        listOf(
            LoxyGlassShader.LIGHT_AUTO to "Otomatik",
            LoxyGlassShader.LIGHT_LIGHT to "Açık",
            LoxyGlassShader.LIGHT_DARK to "Koyu",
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

    /** The choices in front of the system's own colours: the mode default, the wallpaper, the accent, black. */
    val SWATCHES =
        listOf(
            Swatch("", "Otomatik"),
            Swatch(LoxyIconColors.WALLPAPER_1, "Duvar kağıdı 1", "Duvar 1"),
            Swatch(LoxyIconColors.WALLPAPER_2, "Duvar kağıdı 2", "Duvar 2"),
            Swatch(LoxyIconColors.WALLPAPER_3, "Duvar kağıdı 3", "Duvar 3"),
            Swatch("accent1_600", "Vurgu"),
            Swatch("accent1_200", "Açık vurgu", "Açık"),
            Swatch("#000000", "Siyah"),
            Swatch("#1C1C1E", "Grafit") // parca: LoxyColors.INK, kayıtlı değer,
        )

    fun mode(cr: ContentResolver): String {
        val set = Settings.Secure.getString(cr, LoxyKeys.ICON_MODE)?.trim()?.takeIf { it.isNotEmpty() }
        return if (LoxyGlassShader.isClear(set)) LoxyGlassShader.MODE_CLEAR else set ?: DEFAULT_MODE
    }

    fun light(cr: ContentResolver): String {
        val set = Settings.Secure.getString(cr, LoxyKeys.ICON_LIGHT)
        if (set != null) return set
        // until 31 Dec the side was part of the look's own name
        return when (Settings.Secure.getString(cr, LoxyKeys.ICON_MODE)) {
            LoxyGlassShader.MODE_CLEAR_LIGHT -> LoxyGlassShader.LIGHT_LIGHT
            LoxyGlassShader.MODE_CLEAR_DARK -> LoxyGlassShader.LIGHT_DARK
            else -> LoxyGlassShader.LIGHT_AUTO
        }
    }

    /** The stored colour role of [key], "" when the mode default is used. */
    fun role(cr: ContentResolver, key: String): String =
        Settings.Secure.getString(cr, key)?.trim() ?: ""

    fun put(cr: ContentResolver, key: String, value: String) {
        Settings.Secure.putString(cr, key, value)
    }

    /** A slider of the colour filter, 0..100. */
    fun percent(cr: ContentResolver, key: String, own: Int): Int = LoxyKeys.getInt(cr, key, own).coerceIn(0, 100)

    fun putPercent(cr: ContentResolver, key: String, value: Int) = put(cr, key, value.toString())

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
        put(cr, LoxyKeys.ICON_LIGHT, LoxyGlassShader.LIGHT_AUTO)
        put(cr, LoxyKeys.ICON_COLOR_BG, "")
        put(cr, LoxyKeys.ICON_COLOR_GLYPH, "")
        put(cr, LoxyKeys.ICON_COLOR_DETAIL, "")
        putPercent(cr, LoxyKeys.ICON_SHADE, 50)
        putPercent(cr, LoxyKeys.ICON_STRENGTH, 100)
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
    fun putAppRole(cr: ContentResolver, pkg: String, part: String, value: String): String =
        withAppRole(appColors(cr), pkg, part, value).also { put(cr, LoxyKeys.ICON_APP_COLORS, it) }

    /** [raw] with [value] as the [part] colour of [pkg]; nothing is stored. */
    fun withAppRole(raw: String, pkg: String, part: String, value: String): String {
        val json = parse(raw)
        val app = json.optJSONObject(pkg) ?: JSONObject()
        if (value.isEmpty()) app.remove(part) else app.put(part, value)
        if (app.length() == 0) json.remove(pkg) else json.put(pkg, app)
        return if (json.length() == 0) "" else json.toString()
    }

    /** [look] with the colours [pkg] has of its own in [raw]. */
    fun lookForApp(context: Context, look: IconLook, raw: String, pkg: String): IconLook {
        if (raw.isEmpty() || !look.flat) return look
        val o = parse(raw).optJSONObject(pkg) ?: return look
        val bg = o.optString("bg", "")
        val glyph = o.optString("glyph", "")
        if (look.tones) {
            val own = if (bg.isEmpty()) 0 else LoxyIconColors.resolve(context, bg, true)
            return if (own == 0) look else tones(own, look.shade, look.strength)
        }
        return look.copy(
            bg = if (bg.isEmpty()) look.bg else LoxyIconColors.resolve(context, bg, true)
                .takeIf { it != 0 } ?: look.bg,
            glyph = if (glyph.isEmpty()) look.glyph else LoxyIconColors.resolve(context, glyph, false)
                .takeIf { it != 0 } ?: look.glyph,
        )
    }

    private fun tones(color: Int, shade: Float, strength: Float): IconLook {
        val plate = LoxyIconTones.plate(color, shade)
        return IconLook(LoxyGlassShader.MODE_TONES, plate, LoxyIconTones.ink(plate), 0, shade, strength)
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
    fun look(
        context: Context,
        mode: String,
        bg: String,
        glyph: String,
        detail: String,
        shade: Int = 50,
        strength: Int = 100,
        light: String = LoxyGlassShader.LIGHT_AUTO,
    ): IconLook {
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
            LoxyGlassShader.MODE_CLEAR -> {
                // as LoxyIconStyle.resolve: the light glass keeps the sign readable, the dark one is a dark tone with a hint of the accent
                val cam = LoxyCam.now()
                val pale = onLightWallpaper(context)
                if (LoxyGlassShader.dark(light, night)) {
                    val dark = LoxyDesign.tint(sys("neutral1_900", LoxyColors.CELL_DARK), sys("accent1_500", LoxyDesign.ACCENT_DEFAULT), 0.18f)
                    IconLook(mode, LoxyDesign.withAlpha(dark, LoxyGlassShader.clearTone(cam, true)), Color.WHITE, 0)
                } else {
                    val dye = LoxyDesign.withAlpha(if (pale) Color.WHITE else Color.BLACK, LoxyGlassShader.clearTone(cam, false))
                    IconLook(mode, dye, if (pale) LoxyColors.INK else Color.WHITE, 0)
                }
            }
            LoxyGlassShader.MODE_TONES ->
                tones(
                    color(bg, true) { LoxyIconColors.resolve(context, LoxyIconColors.DEFAULT_BG, true) },
                    shade / 100f,
                    strength / 100f,
                )
            LoxyGlassShader.MODE_TINTED ->
                IconLook(
                    mode,
                    color(bg, true) {
                        sys(
                            if (night) "neutral1_900" else "neutral1_10",
                            if (night) LoxyColors.CELL_DARK else Color.WHITE,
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
                    color(bg, true) { sys("accent2_600", LoxyDesign.ACCENT_DEFAULT) },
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

    /** Whether the names on the home screen are dark, as the launcher asks it. */
    private fun onLightWallpaper(context: Context): Boolean =
        try {
            val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        } catch (e: RuntimeException) {
            Log.w(TAG, "No wallpaper colours", e)
            false
        }

    /** The colour [value] paints for a role ([plate] for the background role). */
    fun colorOf(
        context: Context,
        look: IconLook,
        value: String,
        role: String,
        inherit: Boolean = false,
    ): Int {
        if (value.isNotEmpty()) {
            return LoxyIconColors.resolve(context, value, role == LoxyKeys.ICON_COLOR_BG)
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
