package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.roundToInt

@Composable
fun FxView(
    state: StudioUiState,
    onSelectTrack: (Int) -> Unit,
    onTrackGain: (Int, Float) -> Unit,
    onTrackPan: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onFxParam: (Int, Int, Float) -> Unit,
    onResetFx: (Int) -> Unit,
) {
    val trackIdx = state.selectedFxTrack.coerceIn(0, state.tracks.lastIndex)
    val track = state.tracks[trackIdx]
    val fx = track.fx

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Horizontal Track Selector Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.tracks.forEach { tr ->
                val selected = tr.index == trackIdx
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tr.accent else StudioColors.Charcoal)
                        .border(
                            1.dp,
                            if (selected) tr.accent else StudioColors.PanelBorder,
                            RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelectTrack(tr.index) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr.name,
                        color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (tr.fx.hasActiveFx()) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (selected) StudioColors.Obsidian else StudioColors.AccentCyan),
                        )
                    }
                }
            }
        }

        // Channel Strip Card (M / S / MON / GAIN / PAN / RESET FX)
        StudioCard(borderColor = track.accent.copy(alpha = 0.55f), contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${track.name} · CHANNEL",
                        color = track.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    StudioPill("RESET FX", false, StudioColors.AccentRed, { onResetFx(trackIdx) })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioPill(
                        text = "MUTE",
                        selected = track.muted,
                        accent = StudioColors.AccentAmber,
                        onClick = { onTrackMute(trackIdx) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioPill(
                        text = "SOLO",
                        selected = track.solo,
                        accent = StudioColors.AccentViolet,
                        onClick = { onTrackSolo(trackIdx) },
                        modifier = Modifier.weight(1f),
                    )
                    if (track.isAudioLoopTrack) {
                        StudioPill(
                            text = if (state.speakerGuardActive) "MON 🔒" else "MON",
                            selected = track.monitor && !state.speakerGuardActive,
                            accent = StudioColors.AccentMint,
                            onClick = { onTrackMonitor(trackIdx) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "LEVEL",
                        valueText = "${(track.gain * 100).roundToInt()}%",
                        value = track.gain,
                        range = 0f..1.4f,
                        accent = track.accent,
                        onValueChange = { onTrackGain(trackIdx, it) },
                        modifier = Modifier.weight(1f),
                    )
                    val panText = when {
                        track.pan < -0.04f -> "L${(-track.pan * 100).roundToInt()}"
                        track.pan > 0.04f -> "R${(track.pan * 100).roundToInt()}"
                        else -> "CENTER"
                    }
                    StudioSliderRow(
                        label = "PAN",
                        valueText = panText,
                        value = track.pan,
                        range = -1f..1f,
                        accent = track.accent,
                        onValueChange = { onTrackPan(trackIdx, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 3-Band EQ Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "3-BAND EQUALIZER",
                    color = StudioColors.AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                StudioSliderRow(
                    label = "LOW (140 Hz)",
                    valueText = "%+.1f dB".format(fx.eqLowDb),
                    value = fx.eqLowDb,
                    range = -12f..12f,
                    accent = StudioColors.AccentCyan,
                    onValueChange = { onFxParam(trackIdx, 0, it) },
                )
                StudioSliderRow(
                    label = "MID (1.1 kHz)",
                    valueText = "%+.1f dB".format(fx.eqMidDb),
                    value = fx.eqMidDb,
                    range = -12f..12f,
                    accent = StudioColors.AccentCyan,
                    onValueChange = { onFxParam(trackIdx, 1, it) },
                )
                StudioSliderRow(
                    label = "HIGH (5.5 kHz)",
                    valueText = "%+.1f dB".format(fx.eqHighDb),
                    value = fx.eqHighDb,
                    range = -12f..12f,
                    accent = StudioColors.AccentCyan,
                    onValueChange = { onFxParam(trackIdx, 2, it) },
                )
            }
        }

        // Filter + Saturation + Compressor Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "FILTER · DRIVE · COMP",
                    color = StudioColors.AccentAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "LP FILTER",
                        valueText = "${(fx.filterCutoff * 100).roundToInt()}%",
                        value = fx.filterCutoff,
                        range = 0f..1f,
                        accent = StudioColors.AccentAmber,
                        onValueChange = { onFxParam(trackIdx, 3, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "RESO",
                        valueText = "${(fx.filterReso * 100).roundToInt()}%",
                        value = fx.filterReso,
                        range = 0f..0.82f,
                        accent = StudioColors.AccentAmber,
                        onValueChange = { onFxParam(trackIdx, 4, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "TUBE DRIVE",
                        valueText = "${(fx.drive * 100).roundToInt()}%",
                        value = fx.drive,
                        range = 0f..1f,
                        accent = StudioColors.AccentRed,
                        onValueChange = { onFxParam(trackIdx, 5, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "COMPRESSOR",
                        valueText = "${(fx.comp * 100).roundToInt()}%",
                        value = fx.comp,
                        range = 0f..1f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 6, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Tempo-Synced Ping-Pong Delay Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "PING-PONG DELAY",
                        color = StudioColors.AccentMint,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("1/8", "3/16", "1/4", "1/2").forEachIndexed { idx, label ->
                            StudioPill(
                                text = label,
                                selected = fx.delayDiv == idx,
                                accent = StudioColors.AccentMint,
                                onClick = { onFxParam(trackIdx, 9, idx.toFloat()) },
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "MIX",
                        valueText = "${(fx.delayMix * 100).roundToInt()}%",
                        value = fx.delayMix,
                        range = 0f..0.85f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 7, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "FEEDBACK",
                        valueText = "${(fx.delayFeedback * 100).roundToInt()}%",
                        value = fx.delayFeedback,
                        range = 0f..0.82f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 8, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Stereo Space Reverb Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "STEREO REVERB",
                    color = StudioColors.AccentViolet,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "MIX",
                        valueText = "${(fx.reverbMix * 100).roundToInt()}%",
                        value = fx.reverbMix,
                        range = 0f..0.85f,
                        accent = StudioColors.AccentViolet,
                        onValueChange = { onFxParam(trackIdx, 10, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "ROOM SIZE",
                        valueText = "${(fx.reverbSize * 100).roundToInt()}%",
                        value = fx.reverbSize,
                        range = 0.1f..0.92f,
                        accent = StudioColors.AccentViolet,
                        onValueChange = { onFxParam(trackIdx, 11, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}
