package com.cove.bridge.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CoveColors {
    val Obsidian = Color(0xFF070709)
    val Surface = Color(0xFF131317)
    val SurfaceElevated = Color(0xFF1B1B22)
    val Hairline = Color(0xFF25252E)
    val HairlineStrong = Color(0xFF3A3A47)
    val InkPrimary = Color(0xFFF5F5F7)
    val InkSecondary = Color(0xFF9898A4)
    val InkMuted = Color(0xFF60606C)
    val SignalGreen = Color(0xFF30D158)
    val SignalGreenSoft = Color(0x2230D158)
    val SignalAmber = Color(0xFFFF9F0A)
    val SignalAmberSoft = Color(0x22FF9F0A)
    val SignalRed = Color(0xFFFF453A)
    val SignalBlue = Color(0xFF0A84FF)
}

private val CoveDarkColors = darkColorScheme(
    primary = CoveColors.InkPrimary,
    onPrimary = CoveColors.Obsidian,
    secondary = CoveColors.SurfaceElevated,
    onSecondary = CoveColors.InkPrimary,
    background = CoveColors.Obsidian,
    onBackground = CoveColors.InkPrimary,
    surface = CoveColors.Surface,
    onSurface = CoveColors.InkPrimary,
    outline = CoveColors.Hairline
)

@Composable
fun CoveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CoveDarkColors,
        content = content
    )
}
