/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.island

import com.loxy.parca.ParcaSembol

/**
 * The symbol of each system control the island can switch (com.loxy.common.LoxyIslandControls.TILES): one list for the
 * island and for the page in Settings that arranges its controls.
 */
object IslandTiles {
    /** A ParcaSembol id. */
    @JvmStatic
    fun symbol(tile: String): Int =
        when (tile) {
            "wifi" -> ParcaSembol.WIFI
            "bluetooth" -> ParcaSembol.BLUETOOTH
            "flashlight" -> ParcaSembol.FENER
            "ringer" -> ParcaSembol.ZIL
            "dnd" -> ParcaSembol.AY
            "rotation" -> ParcaSembol.DONME_KILIDI
            "location" -> ParcaSembol.KONUM
            "dark" -> ParcaSembol.KOYU_GORUNUM
            "saver" -> ParcaSembol.YAPRAK
            "airplane" -> ParcaSembol.UCAK
            else -> ParcaSembol.SAG
        }
}
