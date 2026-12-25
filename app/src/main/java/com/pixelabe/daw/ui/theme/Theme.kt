package com.pixelabe.daw.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object StudioColors {
    val Obsidian = Color(0xFF0C0E12)
    val Charcoal = Color(0xFF151820)
    val Panel = Color(0xFF1D222D)
    val PanelBorder = Color(0xFF2D3546)
    val TextPrimary = Color(0xFFF2F5FA)
    val TextMuted = Color(0xFF8C97AB)
    val AccentCyan = Color(0xFF28C8FF)
    val AccentMint = Color(0xFF1EE3A8)
    val AccentAmber = Color(0xFFFFB020)
    val AccentRed = Color(0xFFFF4655)
    val AccentViolet = Color(0xFFA86BFF)
    val MeterGreen = Color(0xFF2CE68B)
    val MeterYellow = Color(0xFFFFC83D)
    val MeterRed = Color(0xFFFF3B4D)
}

private val DarkStudioScheme = darkColorScheme(
    primary = StudioColors.AccentCyan,
    secondary = StudioColors.AccentMint,
    tertiary = StudioColors.AccentAmber,
    background = StudioColors.Obsidian,
    surface = StudioColors.Charcoal,
    surfaceVariant = StudioColors.Panel,
    onBackground = StudioColors.TextPrimary,
    onSurface = StudioColors.TextPrimary,
    onSurfaceVariant = StudioColors.TextMuted,
    error = StudioColors.AccentRed,
)

@Composable
fun PixelAbeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkStudioScheme,
        content = content,
    )
}
