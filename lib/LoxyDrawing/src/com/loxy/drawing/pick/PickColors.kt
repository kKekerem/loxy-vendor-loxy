/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.pick

import android.content.Context
import android.graphics.Color
import com.loxy.common.LoxyCam
import com.loxy.common.LoxyColors
import com.loxy.common.LoxyDesign
import com.loxy.common.LoxyGlassHue
import com.loxy.common.LoxyGround
import com.loxy.common.LoxyKeys
import com.loxy.common.LoxyMaterial
import java.util.Locale

/**
 * The colours of the phone that are chosen on a page of their own (items 287 and 341): what each of them colours, which
 * colours the phone offers for it by itself, and what they are called. A stored value is "" (automatic), a role
 * ("wallpaper1", "accent1_600") or "#RRGGBB".
 */
object PickColors {
    const val ACCENT = "loxy_v_accent_hex"
    private const val CLOCK = PickScenes.LOCK_CLOCK + "_color"
    private val COLOURED = setOf("pixel", "tinted", "duo", "trio", "tones")

    /** What is coloured, by the setting of its colour. */
    private val SCENES = mapOf(
        ACCENT to ThemeScene.ACCENT,
        CLOCK to PickScenes.LOCK_CLOCK,
        LoxyKeys.ICON_COLOR_BG to LoxyKeys.ICON_MODE,
        LoxyKeys.ICON_COLOR_GLYPH to LoxyKeys.ICON_MODE,
        LoxyKeys.ICON_COLOR_DETAIL to LoxyKeys.ICON_MODE,
        LoxyKeys.KB_BG_COLOR to LoxyKeys.KB_BG,
        LoxyKeys.KB_KEY_COLOR to LoxyKeys.KB_THEME,
        LoxyKeys.KB_TEXT_COLOR to LoxyKeys.KB_THEME,
        CardHueScene.OWN to CardHueScene.KEY,
    ) + listOf(LoxyMaterial.SHADE, LoxyMaterial.DRAWER).associate { LoxyGround.key(it, LoxyGround.COLOR) to LoxyGround.key(it, LoxyGround.KIND) }

    class Role(val value: String, val name: String, val color: Int)

    /** Whether the setting [key] is chosen on such a page. */
    @JvmStatic fun has(key: String?): Boolean = key != null && key in SCENES

    /** The choice whose scene shows the colour. */
    fun sceneOf(key: String): String = SCENES.getValue(key)

    /** Whether something lies on the colour: grounds take a deeper tone of the wallpaper's colours. */
    @JvmStatic
    fun ground(key: String): Boolean = key.endsWith("_bg") || key.endsWith("_bg_color") || LoxyGround.isKey(key)

    /** Whether it can store a colour that changes with the wallpaper; otherwise only the colour itself. */
    private fun follows(key: String) = key != ACCENT && key != CLOCK && key != CardHueScene.OWN

    /** The colours the phone offers for [key] by itself; [color] = what a stored value paints, [automatic] = what "" does. */
    fun roles(key: String, automatic: Int, color: (String) -> Int): List<Role> {
        val out = arrayListOf(Role("", "Otomatik", automatic))
        val seen = HashSet<Int>()
        for (n in 1..3) {
            val role = "wallpaper$n"
            val c = color(role) or OPAQUE
            if (color(role) != 0 && seen.add(c)) out += Role(if (follows(key)) role else hex(c), "Duvar $n", c)
        }
        if (key != ACCENT) {
            val role = if (ground(key)) "accent1_600" else "accent1_200"
            val c = color(role) or OPAQUE
            if (color(role) != 0) out += Role(if (follows(key)) role else hex(c), "Vurgu", c)
        }
        return out
    }

    /** The colour "" stands for, as near as it can be told without the thing itself. */
    fun automatic(context: Context, key: String): Int {
        val ramp = LoxyColors.ramp(context)
        return when {
            key == LoxyKeys.KB_KEY_COLOR -> ramp.raised
            key == LoxyKeys.KB_TEXT_COLOR -> ramp.labelPrimary
            key == LoxyKeys.KB_BG_COLOR || LoxyGround.isKey(key) -> ramp.groupedBackground
            key == CLOCK -> Color.WHITE
            key == CardHueScene.OWN -> Color.parseColor(LoxyCam.factory(key))
            else -> LoxyDesign.accent(context)
        } or OPAQUE
    }

    /** The option the scene shows the colour [value] of [key] on: the one that is set ([now]), or the nearest that has it. */
    fun look(key: String, value: String, now: String): String = when (key) {
        ACCENT -> value.ifEmpty { "auto" }
        LoxyKeys.ICON_COLOR_DETAIL -> "trio"
        LoxyKeys.ICON_COLOR_BG -> if (now in COLOURED) now else "tones"
        LoxyKeys.ICON_COLOR_GLYPH -> if (now in COLOURED && now != "tones") now else "tinted"
        LoxyKeys.KB_BG_COLOR -> if (now == "theme") "solid" else now
        CardHueScene.OWN -> LoxyGlassHue.FROM_OWN
        else -> now
    }

    fun hex(c: Int): String = String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF)

    /** "Duvar kağıdı 1", "Vurgu", "#38BDF8", "Otomatik". */
    @JvmStatic
    fun name(value: String): String = when {
        value.isEmpty() -> "Otomatik"
        value.startsWith("wallpaper") -> "Duvar kağıdı " + value.last()
        value.startsWith("accent") -> "Vurgu"
        value.equals("#FFFFFF", ignoreCase = true) -> "Beyaz"
        value.equals("#000000", ignoreCase = true) -> "Siyah"
        else -> value.uppercase(Locale.ROOT)
    }

    private const val OPAQUE = 0xFF shl 24
}
