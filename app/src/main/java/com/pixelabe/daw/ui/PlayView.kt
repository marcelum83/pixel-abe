package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.AbeDrumKit
import com.pixelabe.daw.model.DRUM_PAD_NAMES
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.midiToNoteName
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.roundToInt

/**
 * Ableton Note-style Instruments View (ABE Drum Rack & Poly Synth):
 * Pure black canvas, rotary arc macro knobs, razor-thin loop ribbon,
 * and flat matte edge-to-edge finger-drum / scale keyboard pads.
 */
@Composable
fun PlayView(
    state: StudioUiState,
    onSelectInstrument: (PlayInstrument) -> Unit,
    onSelectAbeKit: (AbeDrumKit) -> Unit,
    onToggleDrums: () -> Unit,
    onTriggerDrumPad: (Int) -> Unit,
    onSelectDrumPad: (Int) -> Unit,
    onToggleDrumStep: (Int, Int) -> Unit,
    onClearDrums: () -> Unit,
    onImportDrumWav: (Int) -> Unit,
    onClearDrumSample: (Int) -> Unit,
    onToggleSynth: () -> Unit,
    onSynthParam: (Int, Float) -> Unit,
    onSynthScale: (SynthScale) -> Unit,
    onSynthOctaveDelta: (Int) -> Unit,
    onToggleSynthRecSeq: () -> Unit,
    onSynthNoteOn: (Int) -> Unit,
    onSynthNoteOff: (Int) -> Unit,
    onClearSynthStep: (Int) -> Unit,
    onClearSynth: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Minimal Flat Instrument Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioColors.Charcoal)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            PlayInstrument.entries.forEach { inst ->
                val selected = state.playInstrument == inst
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) StudioColors.Panel else Color.Transparent)
                        .clickable { onSelectInstrument(inst) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = inst.label,
                        color = if (selected) StudioColors.TextPrimary else StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        if (state.playInstrument == PlayInstrument.DRUMS) {
            DrumsWorkspace(
                state = state,
                onSelectAbeKit = onSelectAbeKit,
                onToggleDrums = onToggleDrums,
                onTriggerDrumPad = onTriggerDrumPad,
                onSelectDrumPad = onSelectDrumPad,
                onToggleDrumStep = onToggleDrumStep,
                onClearDrums = onClearDrums,
                onImportDrumWav = onImportDrumWav,
                onClearDrumSample = onClearDrumSample,
            )
        } else {
            SynthWorkspace(
                state = state,
                onToggleSynth = onToggleSynth,
                onSynthParam = onSynthParam,
                onSynthScale = onSynthScale,
                onSynthOctaveDelta = onSynthOctaveDelta,
                onToggleSynthRecSeq = onToggleSynthRecSeq,
                onSynthNoteOn = onSynthNoteOn,
                onSynthNoteOff = onSynthNoteOff,
                onClearSynthStep = onClearSynthStep,
                onClearSynth = onClearSynth,
            )
        }
    }
}

@Composable
private fun DrumsWorkspace(
    state: StudioUiState,
    onSelectAbeKit: (AbeDrumKit) -> Unit,
    onToggleDrums: () -> Unit,
    onTriggerDrumPad: (Int) -> Unit,
    onSelectDrumPad: (Int) -> Unit,
    onToggleDrumStep: (Int, Int) -> Unit,
    onClearDrums: () -> Unit,
    onImportDrumWav: (Int) -> Unit,
    onClearDrumSample: (Int) -> Unit,
) {
    val accent = StudioColors.AccentRed
    val selPad = state.drums.selectedPad

    // Kit Selector Row + On/Off
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            AbeDrumKit.entries.forEach { kit ->
                StudioPill(kit.label, state.drums.activeKit == kit, accent, { onSelectAbeKit(kit) })
            }
        }
        StudioPill(if (state.drums.enabled) "ON" else "OFF", state.drums.enabled, StudioColors.AccentMint, onToggleDrums)
    }

    // Razor-Thin Ableton Note Loop Ribbon
    LoopProgressRibbon(
        progress = if (state.playing) state.loopProgress else 0f,
        bars = state.loopBars,
        accent = accent,
    )

    // Flat Edge-to-Edge Matte Pad Grid (2 rows x 3 cols, 2dp pure-black hairline gaps!)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Obsidian),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (row in 0 until 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (col in 0 until 3) {
                    val padIdx = row * 3 + col
                    val isSel = padIdx == selPad
                    val customSample = state.drums.customSampleNames[padIdx]

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(92.dp)
                            .background(if (isSel) accent.copy(alpha = 0.25f) else StudioColors.Panel)
                            .clickable {
                                onSelectDrumPad(padIdx)
                                onTriggerDrumPad(padIdx)
                            }
                            .padding(10.dp),
                    ) {
                        // Top-right subtle WAV sample swap
                        Text(
                            text = if (customSample != null) "WAV" else "+WAV",
                            color = if (customSample != null) accent else StudioColors.TextMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clickable {
                                    if (customSample != null) onClearDrumSample(padIdx)
                                    else onImportDrumWav(padIdx)
                                }
                                .padding(2.dp),
                        )

                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(
                                text = DRUM_PAD_NAMES[padIdx],
                                color = if (isSel) accent else StudioColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = customSample ?: "808",
                                color = StudioColors.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    // Minimal 16-Step Sequencer Grid for Selected Pad
    val padSteps = state.drums.patterns[selPad]
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Pattern · ${DRUM_PAD_NAMES[selPad]}",
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            StudioPill("Clear", false, StudioColors.TextMuted, onClearDrums)
        }

        for (half in 0 until 2) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 0 until 8) {
                    val step = half * 8 + i
                    val on = padSteps[step]
                    val isHead = state.playing && state.drums.enabled && state.step16 == step
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                when {
                                    isHead && on -> Color.White
                                    on -> accent
                                    isHead -> StudioColors.TrackRing
                                    step % 4 == 0 -> StudioColors.Panel
                                    else -> StudioColors.Charcoal
                                }
                            )
                            .clickable { onToggleDrumStep(selPad, step) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${step + 1}",
                            color = if (on) StudioColors.Obsidian else StudioColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SynthWorkspace(
    state: StudioUiState,
    onToggleSynth: () -> Unit,
    onSynthParam: (Int, Float) -> Unit,
    onSynthScale: (SynthScale) -> Unit,
    onSynthOctaveDelta: (Int) -> Unit,
    onToggleSynthRecSeq: () -> Unit,
    onSynthNoteOn: (Int) -> Unit,
    onSynthNoteOff: (Int) -> Unit,
    onClearSynthStep: (Int) -> Unit,
    onClearSynth: () -> Unit,
) {
    val accent = StudioColors.AccentViolet
    val syn = state.synth

    // Clean 4-Knob Ableton Rotary Row (Wave, Cutoff, Decay, Drive)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Charcoal)
            .padding(vertical = 8.dp, horizontal = 6.dp),
    ) {
        val waveLbl = when {
            syn.waveMix < 0.35f -> "Tri"
            syn.waveMix < 0.7f -> "Saw"
            else -> "Sub"
        }
        RotaryKnob("Wave", waveLbl, syn.waveMix, 0f..1f, 0.35f, false, accent, 52.dp, { onSynthParam(0, it) }, Modifier.weight(1f))
        RotaryKnob("Cutoff", "${(syn.cutoff * 100).roundToInt()}%", syn.cutoff, 0.05f..1f, 0.72f, false, accent, 52.dp, { onSynthParam(1, it) }, Modifier.weight(1f))
        RotaryKnob("Decay", "${(syn.decay * 100).roundToInt()}%", syn.decay, 0.05f..1f, 0.45f, false, accent, 52.dp, { onSynthParam(2, it) }, Modifier.weight(1f))
        RotaryKnob("Drive", "${(syn.drive * 100).roundToInt()}%", syn.drive, 0f..1f, 0.15f, false, accent, 52.dp, { onSynthParam(3, it) }, Modifier.weight(1f))
    }

    // Scale, Octave, Seq toggles
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SynthScale.entries.forEach { sc ->
            StudioPill(sc.label, syn.scale == sc, accent, { onSynthScale(sc) }, Modifier.weight(1f))
        }
        StudioPill("−", false, accent, { onSynthOctaveDelta(-12) })
        Text(midiToNoteName(syn.rootMidi), color = StudioColors.TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        StudioPill("+", false, accent, { onSynthOctaveDelta(12) })
    }

    LoopProgressRibbon(
        progress = if (state.playing) state.loopProgress else 0f,
        bars = state.loopBars,
        accent = accent,
    )

    // Flat Edge-to-Edge Matte Scale Pad Keyboard
    val notes = syn.scale.intervals.map { (syn.rootMidi + it).coerceIn(24, 108) }
    val rows = listOf(notes.subList(6, 12), notes.subList(0, 6))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Obsidian),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rows.forEach { rowNotes ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                rowNotes.forEach { midi ->
                    var held by remember(midi) { mutableStateOf(false) }
                    val isRoot = (midi - syn.rootMidi) % 12 == 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(70.dp)
                            .background(
                                when {
                                    held -> accent
                                    isRoot -> accent.copy(alpha = 0.24f)
                                    else -> StudioColors.Panel
                                }
                            )
                            .pointerInput(midi, syn.recordToSeq) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    held = true
                                    onSynthNoteOn(midi)
                                    waitForUpOrCancellation()
                                    held = false
                                    onSynthNoteOff(midi)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = midiToNoteName(midi),
                            color = if (held) StudioColors.Obsidian else StudioColors.TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    // Minimal Seq Controls + Note Strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioPill(if (syn.enabled) "Seq On" else "Seq Off", syn.enabled, accent, onToggleSynth)
            StudioPill(if (syn.recordToSeq) "● Rec Seq" else "Rec Seq", syn.recordToSeq, StudioColors.AccentRed, onToggleSynthRecSeq)
        }
        StudioPill("Clear", false, StudioColors.TextMuted, onClearSynth)
    }

    for (half in 0 until 2) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 0 until 8) {
                val st = half * 8 + i
                val note = syn.seqNotes[st]
                val isHead = state.playing && syn.enabled && state.step16 == st
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when {
                                isHead -> Color.White
                                note >= 0 -> accent.copy(alpha = 0.35f)
                                else -> StudioColors.Charcoal
                            }
                        )
                        .clickable { onClearSynthStep(st) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = midiToNoteName(note),
                        color = if (isHead) StudioColors.Obsidian else if (note >= 0) StudioColors.TextPrimary else StudioColors.TextMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}
