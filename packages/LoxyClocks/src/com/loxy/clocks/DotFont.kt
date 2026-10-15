/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.clocks

/** 5x7 dot-matrix digits (Nothing-style NDot inspired), ':' is 1x7. */
object DotFont {
    private val DIGITS = arrayOf(
        "01110100011001110101110011000101110", // 0
        "00100011000010000100001000010001110", // 1
        "01110100010000100010001000100011111", // 2
        "11111000100010000010000011000101110", // 3
        "00010001100101010010111110001000010", // 4
        "11111100001111000001000011000101110", // 5
        "00110010001000011110100011000101110", // 6
        "11111000010001000100010000100001000", // 7
        "01110100011000101110100011000101110", // 8
        "01110100011000101111000010001001100", // 9
    )
    private val COLON = booleanArrayOf(false, true, false, false, false, true, false)
    private val BLANK = BooleanArray(35)

    fun glyph(c: Char): BooleanArray = when (c) {
        ':' -> COLON
        in '0'..'9' -> DIGITS[c - '0'].map { it == '1' }.toBooleanArray()
        else -> BLANK
    }
}
