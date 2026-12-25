package com.pixelabe.daw.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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

/**
 * Ableton Note-style FX View:
 * Clean pure-black canvas, 4-column Rotary Arc Knob matrix (vertical drag, double-tap resets!),
 * subtle Amp Sim & Delay sync tabs, and 1-tap Guitar Presets.
 */
@Composable
fun FxView(
    state: StudioUiState,
    onSelectTrack: (Int) -> Unit,
    onToggleAutoRec: () -> Unit,
    onClearAuto: (Int) -> Unit,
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
    val accent = track.accent
    var showSavePreset by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("My Guitar Tone") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Minimal Track Strip (flat hairline pills)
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
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) StudioColors.Panel else StudioColors.Obsidian)
                        .clickable { onSelectTrack(tr.index) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (selected || tr.fx.hasActiveFx()) tr.accent else StudioColors.TrackRing),
                    )
                    Text(
                        text = tr.name.replace("GUITAR LOOP ", "Guitar ").replace(" / LAYER ", " "),
                        color = if (selected) StudioColors.TextPrimary else StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        // Preset Row + Save/Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            (BUILTIN_FX_PRESETS + state.customPresets).forEach { preset ->
                StudioPill(
                    text = if (preset.isCustom) "★ ${preset.name}" else preset.name,
                    selected = false,
                    accent = accent,
                    onClick = { onApplyPreset(trackIdx, preset) },
                )
            }
            StudioPill("+ Save", showSavePreset, accent, { showSavePreset = !showSavePreset })
            StudioPill("Reset", false, StudioColors.TextMuted, { onResetFx(trackIdx) })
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
                StudioPill("Save", true, accent, {
                    onSaveCustomPreset(presetName, trackIdx)
                    showSavePreset = false
                })
            }
        }

        // Amp Sim Flat Segmented Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioColors.Charcoal)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            AmpSimMode.entries.forEach { amp ->
                val sel = fx.ampMode == amp.code
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (sel) accent else StudioColors.Charcoal)
                        .clickable { onFxParam(trackIdx, 5, amp.code.toFloat()) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = amp.label,
                        color = if (sel) StudioColors.Obsidian else StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        // ── Live Automation Bar + Razor-Thin Loop Ribbon ───────────────────
        LoopProgressRibbon(
            progress = if (state.playing) state.loopProgress else 0f,
            bars = state.loopBars,
            accent = if (state.autoRecEnabled) StudioColors.AccentRed else accent,
            isRecording = state.autoRecEnabled && state.playing,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.autoRecEnabled) "● Sweeping knobs records live automation" else "Parameter Automation",
                color = if (state.autoRecEnabled) StudioColors.AccentRed else StudioColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = if (state.autoRecEnabled) FontWeight.Bold else FontWeight.Medium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPill(
                    text = if (state.autoRecEnabled) "● Auto On" else "● Auto",
                    selected = state.autoRecEnabled,
                    accent = StudioColors.AccentRed,
                    onClick = onToggleAutoRec,
                )
                StudioPill(
                    text = "Clear Auto",
                    selected = false,
                    accent = StudioColors.TextMuted,
                    onClick = { onClearAuto(trackIdx) },
                )
            }
        }

        // ── Ableton Note-Style 4×2 Rotary Arc Knob Matrix ──────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Charcoal)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Row 1: Drive · OC-2 Bass · Noise Gate · Comp
            Row(modifier = Modifier.fillMaxWidth()) {
                RotaryKnob("Drive", "${(fx.drive * 100).roundToInt()}%", fx.drive, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 6, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("OC-2 Bass", "${(fx.octaveMix * 100).roundToInt()}%", fx.octaveMix, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 16, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Gate", "${(fx.noiseGate * 100).roundToInt()}%", fx.noiseGate, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 15, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Comp", "${(fx.comp * 100).roundToInt()}%", fx.comp, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 7, it) }, modifier = Modifier.weight(1f))
            }

            // Row 2: Chorus · Phaser · Delay · Reverb
            Row(modifier = Modifier.fillMaxWidth()) {
                RotaryKnob("Chorus", "${(fx.chorusMix * 100).roundToInt()}%", fx.chorusMix, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 8, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Phaser", "${(fx.phaserMix * 100).roundToInt()}%", fx.phaserMix, 0f..1f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 9, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Delay", "${(fx.delayMix * 100).roundToInt()}%", fx.delayMix, 0f..0.85f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 10, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Reverb", "${(fx.reverbMix * 100).roundToInt()}%", fx.reverbMix, 0f..0.85f, 0f, false, accent, onValueChange = { onFxParam(trackIdx, 13, it) }, modifier = Modifier.weight(1f))
            }

            HorizontalDivider(color = StudioColors.PanelBorder, thickness = 0.5.dp)

            // Row 3: Filter · Reso · Delay Fb · Room Size
            Row(modifier = Modifier.fillMaxWidth()) {
                RotaryKnob("Filter", "${(fx.filterCutoff * 100).roundToInt()}%", fx.filterCutoff, 0f..1f, 1f, false, accent, onValueChange = { onFxParam(trackIdx, 3, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Reso", "${(fx.filterReso * 100).roundToInt()}%", fx.filterReso, 0f..0.82f, 0.08f, false, accent, onValueChange = { onFxParam(trackIdx, 4, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Dly Fb", "${(fx.delayFeedback * 100).roundToInt()}%", fx.delayFeedback, 0f..0.82f, 0.35f, false, accent, onValueChange = { onFxParam(trackIdx, 11, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("Size", "${(fx.reverbSize * 100).roundToInt()}%", fx.reverbSize, 0.1f..0.92f, 0.55f, false, accent, onValueChange = { onFxParam(trackIdx, 14, it) }, modifier = Modifier.weight(1f))
            }

            // Row 4: EQ Low · EQ Mid · EQ High · Pan (bipolar arcs!)
            Row(modifier = Modifier.fillMaxWidth()) {
                RotaryKnob("EQ Low", "%+.0f".format(fx.eqLowDb), fx.eqLowDb, -12f..12f, 0f, true, accent, onValueChange = { onFxParam(trackIdx, 0, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("EQ Mid", "%+.0f".format(fx.eqMidDb), fx.eqMidDb, -12f..12f, 0f, true, accent, onValueChange = { onFxParam(trackIdx, 1, it) }, modifier = Modifier.weight(1f))
                RotaryKnob("EQ High", "%+.0f".format(fx.eqHighDb), fx.eqHighDb, -12f..12f, 0f, true, accent, onValueChange = { onFxParam(trackIdx, 2, it) }, modifier = Modifier.weight(1f))
                val panTxt = when {
                    track.pan < -0.05f -> "L${(-track.pan * 50).roundToInt()}"
                    track.pan > 0.05f -> "R${(track.pan * 50).roundToInt()}"
                    else -> "C"
                }
                RotaryKnob("Pan", panTxt, track.pan, -1f..1f, 0f, true, accent, onValueChange = { onTrackPan(trackIdx, it) }, modifier = Modifier.weight(1f))
            }
        }

        // Delay Sync + Mute/Solo/Mon Compact Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("1/8", "3/16", "1/4", "1/2").forEachIndexed { idx, lbl ->
                StudioPill(lbl, fx.delayDiv == idx, accent, { onFxParam(trackIdx, 12, idx.toFloat()) }, Modifier.weight(1f))
            }
            StudioPill("M", track.muted, StudioColors.AccentAmber, { onTrackMute(trackIdx) })
            StudioPill("S", track.solo, StudioColors.AccentViolet, { onTrackSolo(trackIdx) })
            if (track.isAudioLayer) {
                StudioPill(
                    text = if (state.speakerGuardActive) "MON" else "MON",
                    selected = track.monitor && !state.speakerGuardActive,
                    accent = StudioColors.AccentMint,
                    onClick = { onTrackMonitor(trackIdx) },
                )
            }
        }

        Text(
            text = "Drag knobs up / down · Double-tap any knob to reset",
            color = StudioColors.TextMuted,
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
    }
}
