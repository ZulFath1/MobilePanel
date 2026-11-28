package com.rustpanel.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object PanelColors {
    val Background = Color(0xFF0B0E14)
    val Card = Color(0xFF141923)
    val CardBorder = Color(0xFF222B3A)
    val Track = Color(0xFF1E2636)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
    val Cyan = Color(0xFF38BDF8)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Violet = Color(0xFFA78BFA)
    val Rose = Color(0xFFFB7185)
}

private val DarkScheme = darkColorScheme(
    background = PanelColors.Background,
    surface = PanelColors.Card,
    primary = PanelColors.Cyan,
    secondary = PanelColors.Emerald,
    onBackground = PanelColors.TextPrimary,
    onSurface = PanelColors.TextPrimary
)

@Composable
fun RustPanelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
