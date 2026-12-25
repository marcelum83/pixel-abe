package com.pixelabe.daw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.ui.theme.StudioColors

/**
 * Minimal flat matte surface — no noisy neon borders.
 */
@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    borderColor: Color = Color.Transparent,
    contentPadding: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    val bg = if (borderColor == Color.Transparent) StudioColors.Charcoal else StudioColors.Charcoal
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(contentPadding),
    ) {
        content()
    }
}

/**
 * Flat Ableton Note-style segmented button / tab pill (borderless matte fill).
 */
@Composable
fun StudioPill(
    text: String,
    selected: Boolean,
    accent: Color = StudioColors.TextPrimary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) accent else StudioColors.Panel)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Signature Ableton Note-style Rotary Arc Knob!
 * - Drag vertically up/down to smoothly sweep the parameter.
 * - Double-tap to reset to default value.
 * - Supports unipolar (0..1) and bipolar (-12..+12 dB, Pan -1..+1) arcs!
 */
@Composable
fun RotaryKnob(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float = range.start,
    bipolar: Boolean = false,
    accent: Color = StudioColors.AccentRed,
    knobSize: Dp = 56.dp,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
    val norm = ((value - range.start) / span).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .pointerInput(range, defaultValue) {
                detectTapGestures(onDoubleTap = { latestOnChange(defaultValue) })
            }
            .pointerInput(range) {
                detectVerticalDragGestures { _, dragAmount ->
                    val deltaNorm = -dragAmount / 240f
                    val next = (latestValue + deltaNorm * span).coerceIn(range.start, range.endInclusive)
                    latestOnChange(next)
                }
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            color = StudioColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        Box(
            modifier = Modifier.size(knobSize),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokeW = 3.2.dp.toPx()
                val pad = strokeW * 0.7f
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val topLeft = Offset(pad, pad)

                // Background matte ring (270° sweep starting at 135° bottom-left)
                drawArc(
                    color = StudioColors.TrackRing,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round),
                )

                // Active value arc
                if (bipolar) {
                    val midAngle = 270f
                    val sweep = (norm - 0.5f) * 270f
                    if (kotlin.math.abs(sweep) > 1f) {
                        drawArc(
                            color = accent,
                            startAngle = midAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                        )
                    }
                } else {
                    val sweep = norm * 270f
                    if (sweep > 1f) {
                        drawArc(
                            color = accent,
                            startAngle = 135f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                        )
                    }
                }
            }

            Text(
                text = valueText,
                color = StudioColors.TextPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Ableton Note's signature razor-thin horizontal Loop / Beat Progress Ribbon!
 * Crisp beat ticks + thin accent play ribbon + glowing white needle.
 */
@Composable
fun LoopProgressRibbon(
    progress: Float,
    bars: Int,
    accent: Color,
    isRecording: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val w = size.width
        val h = size.height
        val midY = h * 0.5f
        val barColor = if (isRecording) StudioColors.AccentRed else accent

        // Hairline base line
        drawLine(
            color = barColor.copy(alpha = 0.45f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 2.dp.toPx(),
        )

        // Bar/beat tick marks
        val ticks = (bars.coerceIn(1, 16) * 2).coerceAtMost(32)
        for (i in 0..ticks) {
            val x = (i.toFloat() / ticks.toFloat()) * w
            val major = (i % 2 == 0)
            val th = if (major) h * 0.42f else h * 0.22f
            drawLine(
                color = barColor.copy(alpha = if (major) 0.7f else 0.35f),
                start = Offset(x, midY - th),
                end = Offset(x, midY + th),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Crisp white vertical playhead needle
        val px = w * progress.coerceIn(0f, 1f)
        drawLine(
            color = Color.White,
            start = Offset(px, 0f),
            end = Offset(px, h),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

/**
 * Clean minimal horizontal bar fader (replaces bulky Material 3 sliders!).
 * Drag horizontally anywhere across the track to set value smoothly.
 */
@Composable
fun MinimalFader(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
    val norm = ((value - range.start) / span).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label.isNotEmpty() || valueText.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text(valueText, color = StudioColors.TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(range) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestOnChange(range.start + frac * span)
                    }
                }
                .pointerInput(range) {
                    detectHorizontalDragGestures { change, _ ->
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestOnChange(range.start + frac * span)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                val r = size.height * 0.5f
                drawLine(
                    color = StudioColors.TrackRing,
                    start = Offset(r, r),
                    end = Offset(size.width - r, r),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round,
                )
                val fillX = r + (size.width - r * 2f) * norm
                drawLine(
                    color = accent,
                    start = Offset(r, r),
                    end = Offset(fillX, r),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = Offset(fillX, r),
                )
            }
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
    MinimalFader(label, valueText, value, range, accent, onValueChange, modifier)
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
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.Obsidian),
        contentAlignment = Alignment.Center,
    ) {
        if (peaks.isEmpty()) {
            Text(
                text = emptyHint,
                color = StudioColors.TextMuted.copy(alpha = 0.65f),
                fontSize = 11.sp,
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val step = w / peaks.size.coerceAtLeast(1)

                drawLine(
                    color = StudioColors.PanelBorder,
                    start = Offset(0f, midY),
                    end = Offset(w, midY),
                    strokeWidth = 0.8.dp.toPx(),
                )

                peaks.forEachIndexed { idx, pk ->
                    val x = idx * step + step * 0.5f
                    val half = (pk.coerceIn(0f, 1f) * h * 0.45f).coerceAtLeast(1.2f)
                    drawLine(
                        color = accent.copy(alpha = 0.9f),
                        start = Offset(x, midY - half),
                        end = Offset(x, midY + half),
                        strokeWidth = (step * 0.58f).coerceIn(1.5f, 3.5f),
                        cap = StrokeCap.Round,
                    )
                }

                if (playhead != null) {
                    val px = w * playhead.coerceIn(0f, 1f)
                    drawLine(
                        color = Color.White,
                        start = Offset(px, 0f),
                        end = Offset(px, h),
                        strokeWidth = 1.8.dp.toPx(),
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
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(StudioColors.Panel),
    ) {
        val clamped = level.coerceIn(0f, 1f)
        val fillW = size.width * clamped
        val color = when {
            clamped > 0.90f -> StudioColors.MeterRed
            clamped > 0.72f -> StudioColors.MeterYellow
            else -> accent
        }
        if (fillW > 1f) {
            drawRect(color = color, size = size.copy(width = fillW))
        }
    }
}
