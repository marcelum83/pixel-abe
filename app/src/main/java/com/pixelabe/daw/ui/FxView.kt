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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.AmpSimMode
import com.pixelabe.daw.model.BUILTIN_FX_PRESETS
import com.pixelabe.daw.model.FxPreset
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
    onApplyPreset: (Int, FxPreset) -> Unit,
    onSaveCustomPreset: (String, Int) -> Unit,
    onResetFx: (Int) -> Unit,
) {
    val trackIdx = state.selectedFxTrack.coerceIn(0, state.tracks.lastIndex)
    val track = state.tracks[trackIdx]
    val fx = track.fx
    var showSavePreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("My Guitar Tone") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Horizontal Track Selector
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
                        .border(1.dp, if (selected) tr.accent else StudioColors.PanelBorder, RoundedCornerShape(10.dp))
                        .clickable { onSelectTrack(tr.index) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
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

        // Guitar & Studio FX Presets Card (Instant live audition while looping!)
        StudioCard(borderColor = StudioColors.AccentCyan.copy(alpha = 0.55f), contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "GUITAR & STUDIO FX PRESETS",
                        color = StudioColors.AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioPill("+ SAVE", showSavePreset, StudioColors.AccentMint, { showSavePreset = !showSavePreset })
                        StudioPill("RESET", false, StudioColors.AccentRed, { onResetFx(trackIdx) })
                    }
                }

                if (showSavePreset) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = presetName,
                            onValueChange = { presetName = it },
                            singleLine = true,
                            label = { Text("Preset Name", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f),
                        )
                        StudioPill("SAVE", true, StudioColors.AccentMint, {
                            onSaveCustomPreset(presetName, trackIdx)
                            showSavePreset = false
                        })
                    }
                }

                val allPresets = BUILTIN_FX_PRESETS + state.customPresets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    allPresets.forEach { preset ->
                        StudioPill(
                            text = if (preset.isCustom) "★ ${preset.name}" else preset.name,
                            selected = false,
                            accent = if (preset.isCustom) StudioColors.AccentAmber else StudioColors.AccentCyan,
                            onClick = { onApplyPreset(trackIdx, preset) },
                        )
                    }
                }
            }
        }

        // Amp Simulation + Overdrive / Distortion Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "AMP SIMULATION & DRIVE",
                    color = StudioColors.AccentRed,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AmpSimMode.entries.forEach { amp ->
                        StudioPill(
                            text = amp.label,
                            selected = fx.ampMode == amp.code,
                            accent = StudioColors.AccentRed,
                            onClick = { onFxParam(trackIdx, 5, amp.code.toFloat()) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "OVERDRIVE / DIST",
                        valueText = "${(fx.drive * 100).roundToInt()}%",
                        value = fx.drive,
                        range = 0f..1f,
                        accent = StudioColors.AccentRed,
                        onValueChange = { onFxParam(trackIdx, 6, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "COMPRESSOR",
                        valueText = "${(fx.comp * 100).roundToInt()}%",
                        value = fx.comp,
                        range = 0f..1f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 7, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "OC-2 SUB BASS",
                        valueText = "${(fx.octaveMix * 100).roundToInt()}%",
                        value = fx.octaveMix,
                        range = 0f..1f,
                        accent = StudioColors.AccentCyan,
                        onValueChange = { onFxParam(trackIdx, 16, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "NOISE GATE",
                        valueText = "${(fx.noiseGate * 100).roundToInt()}%",
                        value = fx.noiseGate,
                        range = 0f..1f,
                        accent = StudioColors.AccentAmber,
                        onValueChange = { onFxParam(trackIdx, 15, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Modulation: Stereo Chorus & 4-Stage Phaser
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "MODULATION · CHORUS & PHASER",
                    color = StudioColors.AccentAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "STEREO CHORUS",
                        valueText = "${(fx.chorusMix * 100).roundToInt()}%",
                        value = fx.chorusMix,
                        range = 0f..1f,
                        accent = StudioColors.AccentAmber,
                        onValueChange = { onFxParam(trackIdx, 8, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "4-STAGE PHASER",
                        valueText = "${(fx.phaserMix * 100).roundToInt()}%",
                        value = fx.phaserMix,
                        range = 0f..1f,
                        accent = StudioColors.AccentAmber,
                        onValueChange = { onFxParam(trackIdx, 9, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Tempo-Synced Stereo Delay & Space Reverb
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "DELAY & REVERB",
                        color = StudioColors.AccentViolet,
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
                                onClick = { onFxParam(trackIdx, 12, idx.toFloat()) },
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "DELAY MIX",
                        valueText = "${(fx.delayMix * 100).roundToInt()}%",
                        value = fx.delayMix,
                        range = 0f..0.85f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 10, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "FEEDBACK",
                        valueText = "${(fx.delayFeedback * 100).roundToInt()}%",
                        value = fx.delayFeedback,
                        range = 0f..0.82f,
                        accent = StudioColors.AccentMint,
                        onValueChange = { onFxParam(trackIdx, 11, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "REVERB MIX",
                        valueText = "${(fx.reverbMix * 100).roundToInt()}%",
                        value = fx.reverbMix,
                        range = 0f..0.85f,
                        accent = StudioColors.AccentViolet,
                        onValueChange = { onFxParam(trackIdx, 13, it) },
                        modifier = Modifier.weight(1f),
                    )
                    StudioSliderRow(
                        label = "ROOM SIZE",
                        valueText = "${(fx.reverbSize * 100).roundToInt()}%",
                        value = fx.reverbSize,
                        range = 0.1f..0.92f,
                        accent = StudioColors.AccentViolet,
                        onValueChange = { onFxParam(trackIdx, 14, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 3-Band EQ + Filter + Channel Pan/Monitor
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "3-BAND EQ · FILTER · CHANNEL",
                    color = StudioColors.AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                StudioSliderRow("LOW", "%+.1f dB".format(fx.eqLowDb), fx.eqLowDb, -12f..12f, StudioColors.AccentCyan, { onFxParam(trackIdx, 0, it) })
                StudioSliderRow("MID", "%+.1f dB".format(fx.eqMidDb), fx.eqMidDb, -12f..12f, StudioColors.AccentCyan, { onFxParam(trackIdx, 1, it) })
                StudioSliderRow("HIGH", "%+.1f dB".format(fx.eqHighDb), fx.eqHighDb, -12f..12f, StudioColors.AccentCyan, { onFxParam(trackIdx, 2, it) })
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSliderRow(
                        label = "LP FILTER",
                        valueText = "${(fx.filterCutoff * 100).roundToInt()}%",
                        value = fx.filterCutoff,
                        range = 0f..1f,
                        accent = StudioColors.AccentCyan,
                        onValueChange = { onFxParam(trackIdx, 3, it) },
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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("MUTE", track.muted, StudioColors.AccentAmber, { onTrackMute(trackIdx) }, Modifier.weight(1f))
                    StudioPill("SOLO", track.solo, StudioColors.AccentViolet, { onTrackSolo(trackIdx) }, Modifier.weight(1f))
                    if (track.isAudioLayer) {
                        StudioPill(
                            text = if (state.speakerGuardActive) "MON 🔒" else "MON",
                            selected = track.monitor && !state.speakerGuardActive,
                            accent = StudioColors.AccentMint,
                            onClick = { onTrackMonitor(trackIdx) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}
