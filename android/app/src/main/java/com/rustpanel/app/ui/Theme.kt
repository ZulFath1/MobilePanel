package com.rustpanel.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Paytech / Nixtio-inspired High-Contrast Editorial Tri-Surface Palette:
 * Pure Matte Black canvas + Obsidian Charcoal tiles (hairline border)
 * + Crimson Red hero surface (vertical bar texture + Amber Gold line)
 * + Crisp Solid White pop-out card & floating pill dock.
 */
object PaytechColors {
    val Canvas = Color(0xFF000000)
    val CardDark = Color(0xFF131316)
    val CardElevated = Color(0xFF1C1C21)
    val CardBorder = Color(0xFF26262B)
    val TrackDark = Color(0xFF232329)

    val Crimson = Color(0xFFD92D2D)
    val CrimsonDeep = Color(0xFFA81D1D)
    val CrimsonSoft = Color(0x2AD92D2D)
    val AmberGold = Color(0xFFF59E0B)

    val White = Color(0xFFFFFFFF)
    val WhiteTrack = Color(0xFFE5E5EA)
    val BlackInk = Color(0xFF0A0A0C)
    val BlackInkDim = Color(0xFF636369)

    val Ink = Color(0xFFFFFFFF)
    val InkDim = Color(0xFF8E8E93)
    val InkMuted = Color(0xFF5A5A60)
}

private val PaytechScheme = darkColorScheme(
    background = PaytechColors.Canvas,
    surface = PaytechColors.CardDark,
    primary = PaytechColors.Crimson,
    secondary = PaytechColors.White,
    onBackground = PaytechColors.Ink,
    onSurface = PaytechColors.Ink
)

@Composable
fun RustPanelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PaytechScheme,
        content = content
    )
}
