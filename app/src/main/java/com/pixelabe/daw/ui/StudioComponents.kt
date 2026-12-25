package com.pixelabe.daw.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.ui.theme.StudioColors

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    borderColor: Color = StudioColors.PanelBorder,
    contentPadding: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(contentPadding),
    ) {
        content()
    }
}

@Composable
fun StudioPill(
    text: String,
    selected: Boolean,
    accent: Color = StudioColors.AccentCyan,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent else StudioColors.Panel,
        border = BorderStroke(1.dp, if (selected) accent else StudioColors.PanelBorder),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

@Composable
fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
            )
            Text(
                text = valueText,
                color = StudioColors.TextPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = StudioColors.Panel,
            ),
        )
    }
}

@Composable
fun WaveformCanvas(
    peaks: List<Float>,
    accent: Color,
    playhead: Float?,
    emptyHint: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Obsidian)
            .border(1.dp, StudioColors.PanelBorder.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (peaks.isEmpty()) {
            Text(
                text = emptyHint,
                color = StudioColors.TextMuted.copy(alpha = 0.7f),
                fontSize = 11.sp,
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val step = w / peaks.size.coerceAtLeast(1)

                // Subtle center axis
                drawLine(
                    color = StudioColors.PanelBorder.copy(alpha = 0.5f),
                    start = Offset(0f, midY),
                    end = Offset(w, midY),
                    strokeWidth = 1f,
                )

                peaks.forEachIndexed { idx, pk ->
                    val x = idx * step + step * 0.5f
                    val half = (pk.coerceIn(0f, 1f) * h * 0.46f).coerceAtLeast(1.5f)
                    drawLine(
                        color = accent.copy(alpha = 0.9f),
                        start = Offset(x, midY - half),
                        end = Offset(x, midY + half),
                        strokeWidth = (step * 0.62f).coerceIn(1.8f, 4.5f),
                    )
                }

                if (playhead != null) {
                    val px = w * playhead.coerceIn(0f, 1f)
                    drawLine(
                        color = Color.White,
                        start = Offset(px, 0f),
                        end = Offset(px, h),
                        strokeWidth = 2.2f,
                    )
                }
            }
        }
    }
}

@Composable
fun SlimLevelMeter(
    level: Float,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(StudioColors.Obsidian),
    ) {
        val clamped = level.coerceIn(0f, 1f)
        val fillW = size.width * clamped
        val color = when {
            clamped > 0.90f -> StudioColors.MeterRed
            clamped > 0.70f -> StudioColors.MeterYellow
            else -> accent
        }
        if (fillW > 1f) {
            drawRect(color = color, size = size.copy(width = fillW))
        }
    }
}
