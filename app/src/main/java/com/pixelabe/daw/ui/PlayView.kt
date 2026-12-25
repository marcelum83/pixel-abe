package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import com.pixelabe.daw.model.DRUM_PAD_NAMES
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.SCENE_NAMES
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.midiToNoteName
import com.pixelabe.daw.ui.theme.StudioColors

@Composable
fun PlayView(
    state: StudioUiState,
    onSelectInstrument: (PlayInstrument) -> Unit,
    onSelectScene: (Int) -> Unit,
    // Drum callbacks
    onToggleDrums: () -> Unit,
    onTriggerDrumPad: (Int) -> Unit,
    onSelectDrumPad: (Int) -> Unit,
    onToggleDrumStep: (Int, Int, Int) -> Unit,
    onClearDrumScene: (Int) -> Unit,
    onImportDrumWav: (Int) -> Unit,
    onClearDrumSample: (Int) -> Unit,
    // Synth callbacks
    onToggleSynth: () -> Unit,
    onSynthParam: (Int, Float) -> Unit,
    onSynthScale: (SynthScale) -> Unit,
    onSynthOctaveDelta: (Int) -> Unit,
    onToggleSynthRecSeq: () -> Unit,
    onSynthNoteOn: (Int) -> Unit,
    onSynthNoteOff: (Int) -> Unit,
    onClearSynthStep: (Int, Int) -> Unit,
    onClearSynthScene: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Instrument Switcher + Scene Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioColors.Charcoal)
                    .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PlayInstrument.entries.forEach { inst ->
                    val selected = state.playInstrument == inst
                    val accent = if (inst == PlayInstrument.DRUMS) Color(0xFFFF6B9D) else StudioColors.AccentViolet
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) accent else Color.Transparent)
                            .clickable { onSelectInstrument(inst) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = inst.label,
                            color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                        )
                    }
                }
            }

            StudioPill(
                text = "SCN ${SCENE_NAMES[state.activeScene]}",
                selected = false,
                onClick = { onSelectScene((state.activeScene + 1) % 4) },
            )
        }

        if (state.playInstrument == PlayInstrument.DRUMS) {
            DrumsWorkspace(
                state = state,
                onToggleDrums = onToggleDrums,
                onTriggerDrumPad = onTriggerDrumPad,
                onSelectDrumPad = onSelectDrumPad,
                onToggleDrumStep = onToggleDrumStep,
                onClearDrumScene = onClearDrumScene,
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
                onClearSynthScene = onClearSynthScene,
            )
        }
    }
}

@Composable
private fun DrumsWorkspace(
    state: StudioUiState,
    onToggleDrums: () -> Unit,
    onTriggerDrumPad: (Int) -> Unit,
    onSelectDrumPad: (Int) -> Unit,
    onToggleDrumStep: (Int, Int, Int) -> Unit,
    onClearDrumScene: (Int) -> Unit,
    onImportDrumWav: (Int) -> Unit,
    onClearDrumSample: (Int) -> Unit,
) {
    val accent = Color(0xFFFF6B9D)
    val scene = state.activeScene
    val selPad = state.drums.selectedPad
    val padColors = listOf(
        Color(0xFFFF5A5F),
        Color(0xFFFFB020),
        Color(0xFF1EE3A8),
        Color(0xFF28C8FF),
        Color(0xFFA86BFF),
        Color(0xFFA8E838),
    )

    // 6 Large Finger-Drum / One-Shot Sampler Pads (2 rows x 3 cols)
    StudioCard(contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "DRUM PADS · TAP TO PLAY",
                    color = StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                StudioPill(
                    text = if (state.drums.enabled) "SEQ ON" else "SEQ OFF",
                    selected = state.drums.enabled,
                    accent = accent,
                    onClick = onToggleDrums,
                )
            }

            for (row in 0 until 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (col in 0 until 3) {
                        val padIdx = row * 3 + col
                        val isSel = padIdx == selPad
                        val pColor = padColors[padIdx]
                        val customSample = state.drums.customSampleNames[padIdx]

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) pColor.copy(alpha = 0.24f) else StudioColors.Obsidian)
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) pColor else StudioColors.PanelBorder,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    onSelectDrumPad(padIdx)
                                    onTriggerDrumPad(padIdx)
                                }
                                .padding(8.dp),
                        ) {
                            // Top-right WAV sample import / clear chip
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (customSample != null) pColor else StudioColors.Panel)
                                    .clickable {
                                        if (customSample != null) onClearDrumSample(padIdx)
                                        else onImportDrumWav(padIdx)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (customSample != null) "× WAV" else "+ WAV",
                                    color = if (customSample != null) StudioColors.Obsidian else StudioColors.TextMuted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                Text(
                                    text = DRUM_PAD_NAMES[padIdx],
                                    color = StudioColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = customSample ?: "808 Synth",
                                    color = if (customSample != null) pColor else StudioColors.TextMuted,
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
    }

    // 16-Step Sequencer for the Selected Pad
    val padColor = padColors[selPad]
    val padSteps = state.drums.patterns[scene][selPad]
    StudioCard(contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "16-STEP PATTERN · ${DRUM_PAD_NAMES[selPad]} (SCN ${SCENE_NAMES[scene]})",
                    color = padColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                )
                StudioPill(
                    text = "CLEAR",
                    selected = false,
                    accent = StudioColors.AccentRed,
                    onClick = { onClearDrumScene(scene) },
                )
            }

            // Two spacious rows of 8 steps
            for (half in 0 until 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (i in 0 until 8) {
                        val step = half * 8 + i
                        val on = padSteps[step]
                        val isPlayhead = state.playing && state.drums.enabled && state.step16 == step
                        val isBeatHead = step % 4 == 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        on -> padColor
                                        isBeatHead -> StudioColors.Panel
                                        else -> StudioColors.Obsidian
                                    }
                                )
                                .border(
                                    width = if (isPlayhead) 2.dp else 1.dp,
                                    color = if (isPlayhead) Color.White else StudioColors.PanelBorder,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable { onToggleDrumStep(scene, selPad, step) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${step + 1}",
                                color = if (on) StudioColors.Obsidian else StudioColors.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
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
    onClearSynthStep: (Int, Int) -> Unit,
    onClearSynthScene: (Int) -> Unit,
) {
    val accent = StudioColors.AccentViolet
    val syn = state.synth
    val scene = state.activeScene

    // Top Synth Header & Scale Selector
    StudioCard(contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill(
                        text = if (syn.enabled) "SEQ ON" else "SEQ OFF",
                        selected = syn.enabled,
                        accent = accent,
                        onClick = onToggleSynth,
                    )
                    StudioPill(
                        text = if (syn.recordToSeq) "● REC SEQ" else "REC SEQ",
                        selected = syn.recordToSeq,
                        accent = StudioColors.AccentRed,
                        onClick = onToggleSynthRecSeq,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioPill("OCT−", false, accent, { onSynthOctaveDelta(-12) })
                    Text(
                        text = midiToNoteName(syn.rootMidi),
                        color = StudioColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                    StudioPill("OCT+", false, accent, { onSynthOctaveDelta(12) })
                }
            }

            // Scale Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SynthScale.entries.forEach { sc ->
                    StudioPill(
                        text = sc.label,
                        selected = syn.scale == sc,
                        accent = accent,
                        onClick = { onSynthScale(sc) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 4 Synth Tone Macros (2x2 clean grid)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StudioSliderRow(
                    label = "WAVE",
                    valueText = when {
                        syn.waveMix < 0.35f -> "TRI"
                        syn.waveMix < 0.7f -> "SAW"
                        else -> "SUB"
                    },
                    value = syn.waveMix,
                    range = 0f..1f,
                    accent = accent,
                    onValueChange = { onSynthParam(0, it) },
                    modifier = Modifier.weight(1f),
                )
                StudioSliderRow(
                    label = "CUTOFF",
                    valueText = "${(syn.cutoff * 100).toInt()}%",
                    value = syn.cutoff,
                    range = 0.05f..1f,
                    accent = accent,
                    onValueChange = { onSynthParam(1, it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StudioSliderRow(
                    label = "DECAY",
                    valueText = "${(syn.decay * 100).toInt()}%",
                    value = syn.decay,
                    range = 0.05f..1f,
                    accent = accent,
                    onValueChange = { onSynthParam(2, it) },
                    modifier = Modifier.weight(1f),
                )
                StudioSliderRow(
                    label = "DRIVE",
                    valueText = "${(syn.drive * 100).toInt()}%",
                    value = syn.drive,
                    range = 0f..1f,
                    accent = accent,
                    onValueChange = { onSynthParam(3, it) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Scale-Locked Touch Pad Keyboard (2 rows x 6 expressive hold-to-sustain pads)
    StudioCard(contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SCALE KEYBOARD · HOLD TO PLAY (${syn.scale.label.uppercase()})",
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
            )
            val notes = syn.scale.intervals.map { (syn.rootMidi + it).coerceIn(24, 108) }
            // Top row = higher notes (6..11), bottom row = lower notes (0..5)
            val rows = listOf(notes.subList(6, 12), notes.subList(0, 6))
            rows.forEach { rowNotes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowNotes.forEach { midi ->
                        var held by remember(midi) { mutableStateOf(false) }
                        val isRoot = (midi - syn.rootMidi) % 12 == 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        held -> accent
                                        isRoot -> accent.copy(alpha = 0.22f)
                                        else -> StudioColors.Obsidian
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (held || isRoot) accent else StudioColors.PanelBorder,
                                    RoundedCornerShape(10.dp),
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
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }
        }
    }

    // 16-Step Synth Sequencer Readout
    val seqNotes = syn.seqNotes[scene]
    StudioCard(contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SEQ NOTES · TAP STEP TO CLEAR",
                    color = StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                StudioPill("CLEAR", false, StudioColors.AccentRed, { onClearSynthScene(scene) })
            }
            for (half in 0 until 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (i in 0 until 8) {
                        val st = half * 8 + i
                        val note = seqNotes[st]
                        val isPlayhead = state.playing && syn.enabled && state.step16 == st
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (note >= 0) accent.copy(alpha = 0.28f) else StudioColors.Obsidian)
                                .border(
                                    if (isPlayhead) 2.dp else 1.dp,
                                    if (isPlayhead) Color.White else if (note >= 0) accent else StudioColors.PanelBorder,
                                    RoundedCornerShape(7.dp),
                                )
                                .clickable { onClearSynthStep(scene, st) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = midiToNoteName(note),
                                color = if (note >= 0) StudioColors.TextPrimary else StudioColors.TextMuted,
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

    Spacer(Modifier.height(4.dp))
}
