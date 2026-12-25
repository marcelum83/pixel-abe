package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.ClickStyleOption
import com.pixelabe.daw.model.FxPreset
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.JamOverlay
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.StudioMode
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.TimeSignatureOption
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.roundToInt

@Composable
fun StudioScreen(
    state: StudioUiState,
    onSelectMode: (StudioMode) -> Unit,
    onSetOverlay: (JamOverlay) -> Unit,
    // JAM actions
    onSelectLoopBars: (Int) -> Unit,
    onToggleOverdubMode: () -> Unit,
    onUndoRecording: () -> Unit,
    onSelectActiveLayer: (Int) -> Unit,
    onToggleLayerPlay: (Int) -> Unit,
    onClearLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onHeroRecord: () -> Unit,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
    // Groove Metronome Instrument
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onSelectTimeSig: (TimeSignatureOption) -> Unit,
    onSelectCountInBars: (Int) -> Unit,
    onToggleMetronome: () -> Unit,
    onMetronomeVolume: (Float) -> Unit,
    onSelectClickStyle: (ClickStyleOption) -> Unit,
    onToggleAccentBeat1: () -> Unit,
    onSwingChange: (Float) -> Unit,
    // Track Mix & Guitar FX
    onTrackGain: (Int, Float) -> Unit,
    onTrackPan: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onSelectFxTrack: (Int) -> Unit,
    onFxParam: (Int, Int, Float) -> Unit,
    onApplyPreset: (Int, FxPreset) -> Unit,
    onSaveCustomPreset: (String, Int) -> Unit,
    onResetFx: (Int) -> Unit,
    // Drums & Poly Synth
    onSelectInstrument: (PlayInstrument) -> Unit,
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
    // Non-Destructive ARRANGE
    onSyncFromJam: () -> Unit,
    onSetArrangeTotalBars: (Int) -> Unit,
    onSelectClip: (Long?) -> Unit,
    onAddClipAt: (Int, Int) -> Unit,
    onMoveClip: (Long, Int) -> Unit,
    onSplitClip: (Long) -> Unit,
    onDuplicateClip: (Long) -> Unit,
    onResizeClip: (Long, Int) -> Unit,
    onTrimClipStart: (Long) -> Unit,
    onDeleteClip: (Long) -> Unit,
    onPlayArrange: () -> Unit,
    onStopArrange: () -> Unit,
    // Projects & Export
    onProjectNameChange: (String) -> Unit,
    onSaveProject: () -> Unit,
    onLoadProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExportMixdown: () -> Unit,
    onExportStems: () -> Unit,
    // Audio I/O & OTA
    onSelectInput: (Int) -> Unit,
    onSelectOutput: (Int) -> Unit,
    onSelectChannelMode: (InputChannelMode) -> Unit,
    onLatencyCompChange: (Float) -> Unit,
    onInputGainChange: (Float) -> Unit,
    onRefreshDevices: () -> Unit,
    onOtaHostChange: (String) -> Unit,
    onCheckOtaUpdate: () -> Unit,
) {
    var showAudioDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Clean Top Header: PIXEL ABE | JAM / ARRANGE | 120 · 4/4 | I/O
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioColors.Charcoal)
                .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Mode Switcher: JAM | ARRANGE
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Obsidian)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                StudioMode.entries.forEach { m ->
                    val sel = state.mode == m && state.activeOverlay == JamOverlay.NONE
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioColors.AccentCyan else Color.Transparent)
                            .clickable {
                                onSetOverlay(JamOverlay.NONE)
                                onSelectMode(m)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = m.label,
                            color = if (sel) StudioColors.Obsidian else StudioColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }
            }

            // Right: BPM · TimeSig Pill (opens Groove Metronome) + I/O Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (state.activeOverlay == JamOverlay.GROOVE) StudioColors.AccentAmber else StudioColors.Panel)
                        .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(9.dp))
                        .clickable {
                            onSetOverlay(if (state.activeOverlay == JamOverlay.GROOVE) JamOverlay.NONE else JamOverlay.GROOVE)
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "${state.bpm.toInt()} · ${state.timeSig.label}",
                        color = if (state.activeOverlay == JamOverlay.GROOVE) StudioColors.Obsidian
                        else if (state.metronomeEnabled) StudioColors.AccentAmber else StudioColors.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(StudioColors.Panel)
                        .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(9.dp))
                        .clickable {
                            onRefreshDevices()
                            showAudioDialog = true
                        }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val dotColor = when {
                        !state.engineRunning -> StudioColors.AccentRed
                        state.inputPeak > 0.08f -> StudioColors.AccentMint
                        else -> StudioColors.TextMuted
                    }
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    Text("I/O", color = StudioColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2. Main Focused Workspace (or Live Non-Interrupting Sheet Overlay)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.activeOverlay) {
                JamOverlay.NONE -> {
                    if (state.mode == StudioMode.JAM) {
                        JamView(
                            state = state,
                            onSelectLoopBars = onSelectLoopBars,
                            onToggleOverdubMode = onToggleOverdubMode,
                            onUndoRecording = onUndoRecording,
                            onSelectActiveLayer = onSelectActiveLayer,
                            onToggleLayerPlay = onToggleLayerPlay,
                            onClearLayer = onClearLayer,
                            onAddLayer = onAddLayer,
                            onTrackGain = onTrackGain,
                            onTrackMute = onTrackMute,
                            onTrackSolo = onTrackSolo,
                            onTrackMonitor = onTrackMonitor,
                            onOpenLayerFx = { idx ->
                                onSelectFxTrack(idx)
                                onSetOverlay(JamOverlay.FX)
                            },
                            onOpenOverlay = onSetOverlay,
                            onHeroRecord = onHeroRecord,
                            onTogglePlay = onTogglePlay,
                            onStopAll = onStopAll,
                        )
                    } else {
                        ArrangeView(
                            state = state,
                            onSyncFromJam = onSyncFromJam,
                            onSetTotalBars = onSetArrangeTotalBars,
                            onSelectClip = onSelectClip,
                            onAddClipAt = onAddClipAt,
                            onMoveClip = onMoveClip,
                            onSplitClip = onSplitClip,
                            onDuplicateClip = onDuplicateClip,
                            onResizeClip = onResizeClip,
                            onTrimClipStart = onTrimClipStart,
                            onDeleteClip = onDeleteClip,
                            onPlayArrange = onPlayArrange,
                            onStopArrange = onStopArrange,
                            onOpenTrackFx = { idx ->
                                onSelectFxTrack(idx)
                                onSetOverlay(JamOverlay.FX)
                            },
                            onExportMixdown = onExportMixdown,
                            onExportStems = onExportStems,
                        )
                    }
                }

                JamOverlay.GROOVE -> OverlayFrame(
                    title = "GROOVE METRONOME",
                    backLabel = "← ${state.mode.label}",
                    onBack = { onSetOverlay(JamOverlay.NONE) },
                ) {
                    GrooveMetronomePanel(
                        state = state,
                        onBpmDelta = onBpmDelta,
                        onTapTempo = onTapTempo,
                        onSelectTimeSig = onSelectTimeSig,
                        onSelectCountInBars = onSelectCountInBars,
                        onToggleMetronome = onToggleMetronome,
                        onMetronomeVolume = onMetronomeVolume,
                        onSelectClickStyle = onSelectClickStyle,
                        onToggleAccentBeat1 = onToggleAccentBeat1,
                        onSwingChange = onSwingChange,
                    )
                }

                JamOverlay.DRUMS_SYNTH -> OverlayFrame(
                    title = "808 DRUMS & POLY SYNTH",
                    backLabel = "← ${state.mode.label}",
                    onBack = { onSetOverlay(JamOverlay.NONE) },
                ) {
                    PlayView(
                        state = state,
                        onSelectInstrument = onSelectInstrument,
                        onToggleDrums = onToggleDrums,
                        onTriggerDrumPad = onTriggerDrumPad,
                        onSelectDrumPad = onSelectDrumPad,
                        onToggleDrumStep = onToggleDrumStep,
                        onClearDrums = onClearDrums,
                        onImportDrumWav = onImportDrumWav,
                        onClearDrumSample = onClearDrumSample,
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

                JamOverlay.FX -> OverlayFrame(
                    title = "GUITAR & STUDIO FX (LIVE)",
                    backLabel = "← ${state.mode.label}",
                    onBack = { onSetOverlay(JamOverlay.NONE) },
                ) {
                    FxView(
                        state = state,
                        onSelectTrack = onSelectFxTrack,
                        onTrackGain = onTrackGain,
                        onTrackPan = onTrackPan,
                        onTrackMute = onTrackMute,
                        onTrackSolo = onTrackSolo,
                        onTrackMonitor = onTrackMonitor,
                        onFxParam = onFxParam,
                        onApplyPreset = onApplyPreset,
                        onSaveCustomPreset = onSaveCustomPreset,
                        onResetFx = onResetFx,
                    )
                }

                JamOverlay.PROJECTS -> OverlayFrame(
                    title = "SESSIONS & EXPORT",
                    backLabel = "← ${state.mode.label}",
                    onBack = { onSetOverlay(JamOverlay.NONE) },
                ) {
                    ProjectsPanel(
                        state = state,
                        onProjectNameChange = onProjectNameChange,
                        onSaveProject = onSaveProject,
                        onLoadProject = { slug ->
                            onLoadProject(slug)
                            onSetOverlay(JamOverlay.NONE)
                        },
                        onDeleteProject = onDeleteProject,
                        onExportMixdown = onExportMixdown,
                        onExportStems = onExportStems,
                    )
                }
            }
        }

        // Subtle single-line status bar
        Text(
            text = state.statusMessage,
            color = StudioColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    if (showAudioDialog) {
        AudioSetupDialog(
            state = state,
            onDismiss = { showAudioDialog = false },
            onSelectInput = onSelectInput,
            onSelectOutput = onSelectOutput,
            onSelectChannelMode = onSelectChannelMode,
            onLatencyCompChange = onLatencyCompChange,
            onInputGainChange = onInputGainChange,
            onOtaHostChange = onOtaHostChange,
            onCheckOtaUpdate = onCheckOtaUpdate,
        )
    }
}

@Composable
private fun OverlayFrame(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StudioPill(backLabel, true, StudioColors.AccentCyan, onBack)
            Text(
                text = title,
                color = StudioColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun GrooveMetronomePanel(
    state: StudioUiState,
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onSelectTimeSig: (TimeSignatureOption) -> Unit,
    onSelectCountInBars: (Int) -> Unit,
    onToggleMetronome: () -> Unit,
    onMetronomeVolume: (Float) -> Unit,
    onSelectClickStyle: (ClickStyleOption) -> Unit,
    onToggleAccentBeat1: () -> Unit,
    onSwingChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Sound & Groove Style Selector (switch live without losing recordings!)
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "RHYTHM INSTRUMENT (SWITCH LIVE)",
                        color = StudioColors.AccentAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp,
                    )
                    StudioPill(
                        text = if (state.metronomeEnabled) "ON" else "OFF",
                        selected = state.metronomeEnabled,
                        accent = StudioColors.AccentAmber,
                        onClick = onToggleMetronome,
                    )
                }

                val styles = ClickStyleOption.entries
                for (row in 0 until 2) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (col in 0 until 3) {
                            val opt = styles[row * 3 + col]
                            StudioPill(
                                text = opt.label,
                                selected = state.clickStyle == opt,
                                accent = StudioColors.AccentAmber,
                                onClick = { onSelectClickStyle(opt) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                StudioSliderRow(
                    label = "GROOVE VOLUME",
                    valueText = "${(state.metronomeVolume * 100).roundToInt()}%",
                    value = state.metronomeVolume,
                    range = 0f..1f,
                    accent = StudioColors.AccentAmber,
                    onValueChange = onMetronomeVolume,
                )
                StudioSliderRow(
                    label = "SWING FEEL",
                    valueText = "${(state.swing * 100).roundToInt()}%",
                    value = state.swing,
                    range = 0f..0.65f,
                    accent = StudioColors.AccentMint,
                    onValueChange = onSwingChange,
                )
                StudioPill(
                    text = if (state.accentBeat1) "ACCENT BEAT 1: ON" else "ACCENT BEAT 1: OFF",
                    selected = state.accentBeat1,
                    accent = StudioColors.AccentCyan,
                    onClick = onToggleAccentBeat1,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Tempo, Time Signature & Count-In
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "TEMPO · SIGNATURE · COUNT-IN",
                    color = StudioColors.AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioPill("-5", false, StudioColors.AccentCyan, { onBpmDelta(-5f) }, Modifier.weight(1f))
                    StudioPill("-1", false, StudioColors.AccentCyan, { onBpmDelta(-1f) }, Modifier.weight(1f))
                    Text(
                        text = "${state.bpm.toInt()} BPM",
                        color = StudioColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                    )
                    StudioPill("+1", false, StudioColors.AccentCyan, { onBpmDelta(1f) }, Modifier.weight(1f))
                    StudioPill("+5", false, StudioColors.AccentCyan, { onBpmDelta(5f) }, Modifier.weight(1f))
                }

                StudioPill("TAP TEMPO", false, StudioColors.AccentCyan, onTapTempo, Modifier.fillMaxWidth())

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeSignatureOption.entries.forEach { ts ->
                        StudioPill(
                            text = ts.label,
                            selected = state.timeSig == ts,
                            accent = StudioColors.AccentMint,
                            onClick = { onSelectTimeSig(ts) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "NO COUNT-IN", 1 to "1-BAR COUNT", 2 to "2-BAR COUNT").forEach { (bars, lbl) ->
                        StudioPill(
                            text = lbl,
                            selected = state.countInBars == bars,
                            accent = StudioColors.AccentViolet,
                            onClick = { onSelectCountInBars(bars) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectsPanel(
    state: StudioUiState,
    onProjectNameChange: (String) -> Unit,
    onSaveProject: () -> Unit,
    onLoadProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExportMixdown: () -> Unit,
    onExportStems: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("EXPORT AUDIO (MUSIC / PIXELABE)", color = StudioColors.AccentMint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExportMixdown,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("EXPORT MIX WAV", color = StudioColors.Obsidian, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(
                        onClick = onExportStems,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentViolet),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("EXPORT STEMS", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SAVE / LOAD JAM SESSIONS", color = StudioColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.projectName,
                        onValueChange = onProjectNameChange,
                        singleLine = true,
                        label = { Text("Session Name", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onSaveProject,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("SAVE", color = StudioColors.Obsidian, fontWeight = FontWeight.ExtraBold)
                    }
                }

                if (state.savedProjects.isEmpty()) {
                    Text("No saved sessions yet.", color = StudioColors.TextMuted, fontSize = 11.sp)
                } else {
                    state.savedProjects.forEach { proj ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(StudioColors.Obsidian)
                                .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(9.dp))
                                .clickable { onLoadProject(proj.slug) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(proj.name, color = StudioColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(proj.updatedLabel, color = StudioColors.TextMuted, fontSize = 10.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StudioPill("LOAD", false, StudioColors.AccentMint, { onLoadProject(proj.slug) })
                                StudioPill("×", false, StudioColors.AccentRed, { onDeleteProject(proj.slug) })
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AudioSetupDialog(
    state: StudioUiState,
    onDismiss: () -> Unit,
    onSelectInput: (Int) -> Unit,
    onSelectOutput: (Int) -> Unit,
    onSelectChannelMode: (InputChannelMode) -> Unit,
    onLatencyCompChange: (Float) -> Unit,
    onInputGainChange: (Float) -> Unit,
    onOtaHostChange: (String) -> Unit,
    onCheckOtaUpdate: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioColors.Charcoal,
        title = {
            Column {
                Text("Audio I/O & OTA Update", color = StudioColors.AccentCyan, fontWeight = FontWeight.Bold)
                Text(
                    text = "${state.sampleRate / 1000}kHz · ${state.framesPerBurst} burst · ${"%.1f".format(state.estimatedLatencyMs)}ms AAudio",
                    color = if (state.engineRunning) StudioColors.AccentMint else StudioColors.AccentRed,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("INPUT DEVICE (Mic / USB-C Guitar Interface)", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                state.inputDevices.forEach { dev ->
                    val sel = dev.id == state.selectedInputId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.Obsidian)
                            .border(1.dp, if (sel) StudioColors.AccentCyan else StudioColors.PanelBorder, RoundedCornerShape(8.dp))
                            .clickable { onSelectInput(dev.id) }
                            .padding(8.dp),
                    ) {
                        Text(dev.name, color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                }

                Text("INPUT CHANNEL ROUTING", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    InputChannelMode.entries.forEach { mode ->
                        StudioPill(
                            text = mode.label,
                            selected = mode == state.inputChannelMode,
                            accent = StudioColors.AccentMint,
                            onClick = { onSelectChannelMode(mode) },
                        )
                    }
                }

                Text("OUTPUT DEVICE (Headphones / USB-C / Speaker)", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                state.outputDevices.forEach { dev ->
                    val sel = dev.id == state.selectedOutputId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioColors.AccentMint.copy(alpha = 0.22f) else StudioColors.Obsidian)
                            .border(1.dp, if (sel) StudioColors.AccentMint else StudioColors.PanelBorder, RoundedCornerShape(8.dp))
                            .clickable { onSelectOutput(dev.id) }
                            .padding(8.dp),
                    ) {
                        Text(dev.name, color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                }

                Text("INPUT GAIN BOOST: ${"%.1f".format(state.inputGain)}x", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(value = state.inputGain, onValueChange = onInputGainChange, valueRange = 0.5f..6.0f)

                Text("OVERDUB LATENCY TRIM: ${state.latencyCompMs.toInt()} ms", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(value = state.latencyCompMs, onValueChange = onLatencyCompChange, valueRange = 0f..150f)

                Text("IN-APP OTA UPDATE SERVER (Wi-Fi / USB)", color = StudioColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = state.otaServerHost,
                    onValueChange = onOtaHostChange,
                    singleLine = true,
                    label = { Text("Host:Port (e.g. 192.168.1.137:8081)", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onCheckOtaUpdate,
                        enabled = !state.otaBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            if (state.otaBusy) "WORKING..." else "CHECK / UPDATE",
                            color = StudioColors.Obsidian,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(state.otaStatus, color = StudioColors.TextMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("DONE", color = StudioColors.Obsidian, fontWeight = FontWeight.Bold)
            }
        },
    )
}
