package com.rustpanel.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Teenage Engineering / Braun-inspired Swiss Instrument palette.
 * Strictly monochrome OLED black + crisp paper white + ONE signature Signal Orange accent.
 */
object InstrumentColors {
    val Black = Color(0xFF000000)
    val Keycap = Color(0xFF0E0E0E)
    val KeycapActive = Color(0xFF1A1A1A)
    val Hairline = Color(0xFF222222)
    val Track = Color(0xFF1D1D1D)
    val Ink = Color(0xFFF4F4F4)
    val InkSecondary = Color(0xFF8A8A8A)
    val InkMuted = Color(0xFF525252)
    val Signal = Color(0xFFFF4D00) // International Signal Orange
}

private val InstrumentScheme = darkColorScheme(
    background = InstrumentColors.Black,
    surface = InstrumentColors.Keycap,
    primary = InstrumentColors.Signal,
    secondary = InstrumentColors.Ink,
    onBackground = InstrumentColors.Ink,
    onSurface = InstrumentColors.Ink
)

@Composable
fun RustPanelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = InstrumentScheme,
        content = content
    )
}
