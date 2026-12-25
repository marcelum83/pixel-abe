package com.pixelabe.daw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TriggerConditionOption
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.roundToInt

/**
 * Ableton Note-style Clip Editor:
 * - Visual non-destructive Waveform Crop & Start-Point Trimmer (with Auto-Trim & Reset)
 * - 1-Tap Layer Duplication
 * - Offline C++ Audio-to-MIDI: Guitar/Voice -> Poly Synth & Claps/Taps -> Drum Sampler
 * - Per-Layer Trigger Conditions (Always, 1st/2, Fill 4/4, 50%, 75%)
 * - Tape FX (0.5x / 1x / 2x / Rev) & Micro-Nudge
 */
@Composable
fun ClipEditView(
    state: StudioUiState,
    onCropChange: (Int, Float, Float) -> Unit,
    onAutoTrimStart: (Int) -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onExtractToSynth: (Int) -> Unit,
    onExtractToDrums: (Int, Int) -> Unit,
    onTriggerCondition: (Int, TriggerConditionOption) -> Unit,
    onTapeMode: (Int, Int, Boolean) -> Unit,
    onNudgeDelta: (Int, Float) -> Unit,
) {
    val idx = state.editingClipLayer.coerceIn(0, 5)
    val layer = state.tracks[idx]
    val accent = layer.accent
    val startF = layer.clipStartFrac.coerceIn(0f, 0.94f)
    val endF = layer.clipEndFrac.coerceIn(startF + 0.05f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Visual Non-Destructive Waveform Crop & Start-Point Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Charcoal)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${layer.name.lowercase().replaceFirstChar { it.uppercase() }} · Crop",
                    color = StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${(startF * 100).roundToInt()}% – ${(endF * 100).roundToInt()}%",
                    color = accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioColors.Obsidian),
                contentAlignment = Alignment.Center,
            ) {
                if (layer.peaks.isEmpty()) {
                    Text("Record audio on this layer first", color = StudioColors.TextMuted, fontSize = 12.sp)
                } else {
                    Canvas(modifier = Modifier.matchParentSize().padding(vertical = 6.dp)) {
                        val w = size.width
                        val h = size.height
                        val mid = h * 0.5f
                        val startX = w * startF
                        val endX = w * endF

                        drawRect(
                            color = accent.copy(alpha = 0.12f),
                            topLeft = Offset(startX, 0f),
                            size = Size((endX - startX).coerceAtLeast(2f), h),
                        )

                        val divs = layer.recordedBars.coerceIn(1, 16)
                        for (d in 1 until divs) {
                            val gx = w * (d.toFloat() / divs.toFloat())
                            drawLine(StudioColors.PanelBorder, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1.dp.toPx())
                        }

                        val step = w / layer.peaks.size.coerceAtLeast(1)
                        layer.peaks.forEachIndexed { i, pk ->
                            val x = i * step + step * 0.5f
                            val inside = x in startX..endX
                            val half = (pk.coerceIn(0f, 1f) * h * 0.44f).coerceAtLeast(1.5f)
                            drawLine(
                                color = if (inside) accent else StudioColors.TrackRing,
                                start = Offset(x, mid - half),
                                end = Offset(x, mid + half),
                                strokeWidth = (step * 0.6f).coerceIn(1.8f, 4f),
                                cap = StrokeCap.Round,
                            )
                        }

                        drawLine(Color.White, Offset(startX, 0f), Offset(startX, h), strokeWidth = 2.5.dp.toPx())
                        drawLine(Color.White, Offset(endX, 0f), Offset(endX, h), strokeWidth = 2.5.dp.toPx())

                        if (state.playing) {
                            val px = startX + (endX - startX) * state.loopProgress.coerceIn(0f, 1f)
                            drawLine(StudioColors.AccentMint, Offset(px, 0f), Offset(px, h), strokeWidth = 1.8.dp.toPx())
                        }
                    }
                }
            }

            MinimalFader(
                label = "Start Point",
                valueText = "${(startF * 100).roundToInt()}%",
                value = startF,
                range = 0f..0.94f,
                accent = accent,
                onValueChange = { s -> onCropChange(idx, s, endF.coerceAtLeast(s + 0.05f)) },
            )
            MinimalFader(
                label = "End Point",
                valueText = "${(endF * 100).roundToInt()}%",
                value = endF,
                range = 0.06f..1f,
                accent = accent,
                onValueChange = { e -> onCropChange(idx, startF.coerceAtMost(e - 0.05f), e) },
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPill("Auto-Trim", false, StudioColors.AccentMint, { onAutoTrimStart(idx) }, Modifier.weight(1f))
                StudioPill("½ Crop", false, accent, {
                    val mid = startF + (endF - startF) * 0.5f
                    onCropChange(idx, startF, mid.coerceAtLeast(startF + 0.06f))
                }, Modifier.weight(0.9f))
                StudioPill("Reset", false, StudioColors.TextMuted, { onCropChange(idx, 0f, 1f) }, Modifier.weight(0.8f))
                StudioPill("Dup Layer", true, StudioColors.TextPrimary, { onDuplicateLayer(idx) }, Modifier.weight(1f))
            }
        }

        // 2. Audio-to-MIDI Extraction (Guitar -> Poly Synth, Claps/Taps -> ABE Drums!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Charcoal)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Audio to MIDI", color = StudioColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Extract guitar/vocal notes to Poly Synth, or map claps & guitar taps to your ABE Drum Kits.",
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioColors.AccentViolet)
                        .clickable { onExtractToSynth(idx) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("♪  To Poly Synth", color = StudioColors.Obsidian, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioColors.AccentRed)
                        .clickable { onExtractToDrums(idx, -1) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("●  To Auto Drums", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "→ Kick", 1 to "→ Snare", 4 to "→ Clap", 2 to "→ Hi-Hat").forEach { (pad, lbl) ->
                    StudioPill(lbl, false, StudioColors.AccentRed, { onExtractToDrums(idx, pad) }, Modifier.weight(1f))
                }
            }
        }

        // 3. Per-Layer Trigger Conditions + Tape FX + Nudge
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Charcoal)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Trigger Condition (Every Loop Wrap)", color = StudioColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TriggerConditionOption.entries.forEach { cond ->
                    StudioPill(cond.label, layer.triggerCond == cond, accent, { onTriggerCondition(idx, cond) })
                }
            }

            HorizontalDivider(color = StudioColors.PanelBorder, thickness = 0.5.dp)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                StudioPill("½×", layer.speedMode == 0, accent, { onTapeMode(idx, 0, layer.reverse) }, Modifier.weight(1f))
                StudioPill("1×", layer.speedMode == 1, StudioColors.TextPrimary, { onTapeMode(idx, 1, layer.reverse) }, Modifier.weight(1f))
                StudioPill("2×", layer.speedMode == 2, accent, { onTapeMode(idx, 2, layer.reverse) }, Modifier.weight(1f))
                StudioPill("Rev", layer.reverse, StudioColors.AccentAmber, { onTapeMode(idx, layer.speedMode, !layer.reverse) }, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StudioPill("−5ms", false, StudioColors.TextPrimary, { onNudgeDelta(idx, -5f) }, Modifier.weight(1f))
                Text("Timing %+dms".format(layer.nudgeMs.roundToInt()), color = StudioColors.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                StudioPill("+5ms", false, StudioColors.TextPrimary, { onNudgeDelta(idx, 5f) }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
