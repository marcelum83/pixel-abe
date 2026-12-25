package com.pixelabe.daw.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Ableton Note-inspired ultra-minimal matte hardware palette:
 * Pure black canvas, flat matte charcoal surfaces, subtle hairline dividers,
 * crisp off-white typography, and restrained single-track accents.
 */
object StudioColors {
    val Obsidian = Color(0xFF000000)      // Pure OLED black canvas
    val Charcoal = Color(0xFF141416)      // Primary matte surface
    val Panel = Color(0xFF222226)         // Tactile pad / control surface
    val PanelBorder = Color(0xFF2B2B30)   // Hairline divider
    val TrackRing = Color(0xFF33333A)     // Inactive knob track arc
    val TextPrimary = Color(0xFFF2F2F4)   // Crisp neutral white
    val TextMuted = Color(0xFF8A8A94)     // Calm secondary label
    val AccentCyan = Color(0xFFE6E6EA)    // Primary neutral highlight (Ableton-clean!)
    val AccentMint = Color(0xFF2ED573)    // Play / In-Tune / Capture active
    val AccentAmber = Color(0xFFE8A838)   // Groove / Warm accent
    val AccentRed = Color(0xFFFF4757)     // Signature Coral-Red (Ableton Note red!)
    val AccentViolet = Color(0xFF9B7BFF)  // Synth accent
    val MeterGreen = Color(0xFF2ED573)
    val MeterYellow = Color(0xFFE8A838)
    val MeterRed = Color(0xFFFF4757)
}

private val DarkStudioScheme = darkColorScheme(
    primary = StudioColors.AccentRed,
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
