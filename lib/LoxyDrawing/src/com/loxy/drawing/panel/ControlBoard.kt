/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.panel

import com.loxy.common.LoxyColors
import com.loxy.parca.ParcaSembol
import kotlin.math.min

/**
 * What lies on the panel's control board, in the order in which it takes its places, and how its controls look. The panel
 * (LoxyControlBoard) and the pictures of it in Settings ask here: they can not differ.
 */
object ControlBoard {
    const val NET = "baglanti"
    const val MEDIA = "medya"
    const val LIGHT = "parlaklik"
    const val SOUND = "ses"

    /** Corner of a control as a share of a cell: circles and capsules, or softer. */
    const val ROUND = 0.5f
    const val SOFT = 0.4f

    /** A part [w] × [h] cells large; [end]: it looks for its place from the end side. */
    class Piece(val id: String, val w: Int, val h: Int, val end: Boolean = false)

    /**
     * @param net whether the connections stand together in one card
     * @param media size of the player: large, medium, small
     * @param upright the two sliders as columns, else as rows
     * @param below the sliders after the tiles
     * @param light whether there is a slider for the brightness (the screen may be another one)
     * @param tiles the user's tiles in their order, and whether each is a wide one
     */
    fun order(
        net: Boolean, media: String, upright: Boolean, below: Boolean, light: Boolean, columns: Int,
        tiles: List<Pair<String, Boolean>>,
    ): List<Piece> = buildList {
        if (net) add(Piece(NET, 2, 2))
        add(
            when (media) {
                "small" -> Piece(MEDIA, 2, 1, true)
                "medium" -> Piece(MEDIA, min(columns, 4), 1)
                else -> Piece(MEDIA, 2, 2, true)
            }
        )
        if (!below) sliders(upright, light)
        for ((id, wide) in tiles) add(Piece(id, if (wide) 2 else 1, 1))
        if (below) sliders(upright, light)
    }

    private fun MutableList<Piece>.sliders(upright: Boolean, light: Boolean) {
        if (upright) {
            // from the end side: the volume is the outer one, near the phone's own volume keys
            add(Piece(SOUND, 1, 2, true))
            if (light) add(Piece(LIGHT, 1, 2, true))
        } else {
            if (light) add(Piece(LIGHT, 2, 1))
            add(Piece(SOUND, 2, 1))
        }
    }

    /** The Loxy symbol of a system tile, 0 = it has none (an app's own tile). */
    fun symbol(spec: String): Int = when (spec) {
        "internet", "wifi" -> ParcaSembol.WIFI
        "bt" -> ParcaSembol.BLUETOOTH
        "cell" -> ParcaSembol.ANTEN
        "airplane" -> ParcaSembol.UCAK
        "hotspot" -> ParcaSembol.ERISIM_NOKTASI
        "dnd", "modes", "modes_dnd" -> ParcaSembol.AY
        "flashlight" -> ParcaSembol.FENER
        "rotation" -> ParcaSembol.DONME_KILIDI
        "location" -> ParcaSembol.KONUM
        "dark" -> ParcaSembol.KOYU_GORUNUM
        "night" -> ParcaSembol.AY_GECE
        "alarm" -> ParcaSembol.ALARM
        "cast" -> ParcaSembol.YANSITMA
        "screenrecord" -> ParcaSembol.KAYIT
        "mictoggle" -> ParcaSembol.MIKROFON
        "cameratoggle" -> ParcaSembol.KAMERA
        "nfc" -> ParcaSembol.NFC
        "battery" -> ParcaSembol.PIL
        "qr_code_scanner" -> ParcaSembol.TARA
        "wallet" -> ParcaSembol.CUZDAN
        "controls" -> ParcaSembol.EV
        "color_correction" -> ParcaSembol.PALET
        "font_scaling" -> ParcaSembol.YAZI_TIPI
        "hearing_devices" -> ParcaSembol.KULAKLIK
        "notes" -> ParcaSembol.NOT_KAGIT
        "onehanded" -> ParcaSembol.EL
        "record_issue" -> ParcaSembol.BOCEK
        "work" -> ParcaSembol.CANTA
        else -> 0
    }

    /** Colour of a control that is on: the fill of a connection, else the symbol on the white body; null: the user's accent. */
    fun color(spec: String): Int? {
        val pair = when (spec) {
            "internet", "wifi", "bt", "cast", "nfc", "location", "flashlight", "qr_code_scanner" -> LoxyColors.BLUE
            "cell", "hotspot", "saver" -> LoxyColors.GREEN
            "airplane", "alarm", "night", "onehanded" -> LoxyColors.ORANGE
            "battery" -> LoxyColors.YELLOW
            "dnd", "modes", "modes_dnd" -> LoxyColors.INDIGO
            "screenrecord", "rotation", "mictoggle", "cameratoggle" -> LoxyColors.RED
            "dark", "inversion" -> return INK
            else -> return null
        }
        return LoxyColors.pick(pair, true)
    }

    private const val INK = 0xFF1C1C1E.toInt()
}
