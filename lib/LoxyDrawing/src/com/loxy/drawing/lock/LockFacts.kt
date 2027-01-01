/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.lock

import android.os.Bundle
import android.os.SystemClock
import com.loxy.common.LoxyFacts
import com.loxy.parca.ParcaSembol

/**
 * What the phone knows and the small pieces of the lock screen and the AOD say (item 399). A thing the phone does not
 * have, or may not read, is null: the piece says so and never fills it with something made up.
 */
class LockFacts {
    /** A headset, a watch: [symbol] is a ParcaSembol id, [level] 0..100. */
    class Device(val name: String, val symbol: Int, val level: Int)

    class Event(val title: String, val begin: Long, val end: Long, val allDay: Boolean)

    /** [symbol] is a ParcaSembol id; whole degrees. */
    class Weather(val symbol: Int, val now: Int, val low: Int, val high: Int, val words: String)

    /** [position] and [length] in ms, 0 = the player does not say; [read]: elapsed realtime of the position. */
    class Music(
        val title: String, val artist: String, val playing: Boolean, val position: Long = 0L, val length: Long = 0L,
        val read: Long = 0L,
    ) {
        /** Where it is now. */
        fun now(): Long {
            val p = if (playing && read > 0L) position + SystemClock.elapsedRealtime() - read else position
            return if (length > 0L) p.coerceIn(0L, length) else p.coerceAtLeast(0L)
        }
    }

    var now = System.currentTimeMillis()
    /** 0..100, -1 = not known yet. */
    var battery = -1
    var charging = false
    /** Minutes until it is full, -1 = the phone does not know. */
    var fullIn = -1
    var devices: List<Device> = emptyList()
    var alarm: Long? = null
    var event: Event? = null
    var steps: Int? = null
    /** Whether the phone has a sensor that counts them. */
    var counts = true
    /** What the user wants to walk in a day. */
    var goal = 8000
    var weather: Weather? = null
    /** Today's sunrise and sunset, 0 = the phone does not know where it is. */
    var sunrise = 0L
    var sunset = 0L
    var music: Music? = null
    /** What waits, for the AOD's last line: how many notifications there are. */
    var waiting = 0
    var hours24 = true

    /** Takes over what LoxyServices read; what it does not know is gone here too. */
    fun take(b: Bundle) {
        alarm = b.time(LoxyFacts.ALARM)
        event = b.time(LoxyFacts.EVENT_BEGIN)?.let {
            Event(b.getString(LoxyFacts.EVENT_TITLE, ""), it, b.getLong(LoxyFacts.EVENT_END, it), b.getBoolean(LoxyFacts.EVENT_ALL_DAY))
        }
        steps = if (b.containsKey(LoxyFacts.STEPS)) b.getInt(LoxyFacts.STEPS) else null
        counts = b.getBoolean(LoxyFacts.STEPS_SENSOR, true)
        weather = if (!b.containsKey(LoxyFacts.WEATHER_CODE)) null else {
            val code = b.getInt(LoxyFacts.WEATHER_CODE)
            val day = b.getBoolean(LoxyFacts.WEATHER_DAY, true)
            Weather(sky(code, day), b.getInt(LoxyFacts.WEATHER_NOW), b.getInt(LoxyFacts.WEATHER_LOW), b.getInt(LoxyFacts.WEATHER_HIGH), words(code, day))
        }
        sunrise = b.getLong(LoxyFacts.SUNRISE, 0L)
        sunset = b.getLong(LoxyFacts.SUNSET, 0L)
        music = b.getString(LoxyFacts.MUSIC_TITLE)?.let {
            Music(it, b.getString(LoxyFacts.MUSIC_ARTIST, ""), b.getBoolean(LoxyFacts.MUSIC_PLAYING), b.getLong(LoxyFacts.MUSIC_POSITION),
                b.getLong(LoxyFacts.MUSIC_LENGTH), b.getLong(LoxyFacts.MUSIC_AT))
        }
        val names = b.getStringArray(LoxyFacts.DEVICE_NAMES)
        val kinds = b.getIntArray(LoxyFacts.DEVICE_KINDS)
        val levels = b.getIntArray(LoxyFacts.DEVICE_LEVELS)
        devices = if (names == null || kinds == null || levels == null) emptyList()
            else names.indices.filter { it < kinds.size && it < levels.size }.map { Device(names[it], device(kinds[it]), levels[it]) }
    }

    private fun Bundle.time(key: String): Long? = getLong(key, 0L).takeIf { it > 0L }

    companion object {
        private fun device(kind: Int) = when (kind) {
            LoxyFacts.KIND_HEADSET -> ParcaSembol.KULAKLIK
            LoxyFacts.KIND_WATCH -> ParcaSembol.SAAT_KOL
            LoxyFacts.KIND_SPEAKER -> ParcaSembol.HOPARLOR_2
            LoxyFacts.KIND_KEYBOARD -> ParcaSembol.KLAVYE
            LoxyFacts.KIND_MOUSE -> ParcaSembol.FARE
            LoxyFacts.KIND_GAMEPAD -> ParcaSembol.OYUN_KOLU
            else -> ParcaSembol.BLUETOOTH
        }

        /** The symbol of a WMO weather code. */
        fun sky(code: Int, day: Boolean): Int = when (code) {
            0 -> if (day) ParcaSembol.GUNES else ParcaSembol.AY_GECE
            1, 2 -> if (day) ParcaSembol.PARCALI_BULUT else ParcaSembol.GECE_BULUT
            45, 48 -> ParcaSembol.SIS
            51, 53, 55, 56, 57 -> ParcaSembol.CISENTI
            61, 63, 66 -> ParcaSembol.YAGMUR
            65, 67, 80, 81, 82 -> ParcaSembol.SAGANAK
            71, 73, 75, 77, 85, 86 -> ParcaSembol.KAR
            95, 96, 99 -> ParcaSembol.FIRTINA
            else -> ParcaSembol.BULUT
        }

        fun words(code: Int, day: Boolean): String = when (code) {
            0 -> if (day) "Güneşli" else "Açık"
            1 -> if (day) "Az bulutlu" else "Çoğunlukla açık"
            2 -> "Parçalı bulutlu"
            3 -> "Bulutlu"
            45, 48 -> "Sisli"
            51, 53, 55 -> "Çisenti"
            56, 57, 66, 67 -> "Buzlu yağmur"
            61 -> "Hafif yağmur"
            63 -> "Yağmurlu"
            65 -> "Kuvvetli yağmur"
            71, 77 -> "Hafif kar"
            73 -> "Karlı"
            75 -> "Yoğun kar"
            80 -> "Hafif sağanak"
            81 -> "Sağanak"
            82 -> "Kuvvetli sağanak"
            85, 86 -> "Kar sağanağı"
            95 -> "Gök gürültülü"
            96, 99 -> "Dolu"
            else -> ""
        }
    }
}
