package com.pixelabe.daw.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.AbeDrumKit
import com.pixelabe.daw.model.ClickStyleOption
import com.pixelabe.daw.model.FollowSceneUi
import com.pixelabe.daw.model.FxPreset
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.JamOverlay
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.StudioMode
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.model.TimeSignatureOption
import com.pixelabe.daw.model.TriggerConditionOption
import com.pixelabe.daw.model.midiToNoteName
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.abs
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
    onCaptureRetrospective: () -> Unit,
    onSelectActiveLayer: (Int) -> Unit,
    onToggleLayerPlay: (Int) -> Unit,
    onClearLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onLayerTapeMode: (Int, Int, Boolean) -> Unit,
    onLayerNudgeDelta: (Int, Float) -> Unit,
    onOpenClipEdit: (Int) -> Unit,
    onCropChange: (Int, Float, Float) -> Unit,
    onAutoTrimStart: (Int) -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onExtractToSynth: (Int) -> Unit,
    onExtractToDrums: (Int, Int) -> Unit,
    onTriggerCondition: (Int, TriggerConditionOption) -> Unit,
    onToggleFollow: () -> Unit,
    onLaunchScene: (Int) -> Unit,
    onUpdateFollowScene: (FollowSceneUi) -> Unit,
    onToggleAutoRec: () -> Unit,
    onClearAuto: (Int) -> Unit,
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
    // ABE Drums & Poly Synth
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
    // Audio I/O, Auto-Latency Calibrator, Gate & OTA
    onSelectInput: (Int) -> Unit,
    onSelectOutput: (Int) -> Unit,
    onSelectChannelMode: (InputChannelMode) -> Unit,
    onLatencyCompChange: (Float) -> Unit,
    onStartLatencyCalibration: () -> Unit,
    onInputGainChange: (Float) -> Unit,
    onInputNoiseGateChange: (Float) -> Unit,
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
        // 1. Minimal Ableton Note Pure-Black Header (no thick box borders!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioColors.Charcoal)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                StudioMode.entries.forEach { m ->
                    val sel = state.mode == m && state.activeOverlay == JamOverlay.NONE
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) StudioColors.Panel else Color.Transparent)
                            .clickable {
                                onSetOverlay(JamOverlay.NONE)
                                onSelectMode(m)
                            }
                            .padding(horizontal = 13.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = m.label,
                            color = if (sel) StudioColors.TextPrimary else StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (state.activeOverlay == JamOverlay.GROOVE) StudioColors.Panel else StudioColors.Charcoal)
                        .clickable {
                            onSetOverlay(if (state.activeOverlay == JamOverlay.GROOVE) JamOverlay.NONE else JamOverlay.GROOVE)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "${state.bpm.toInt()} · ${state.timeSig.label}",
                        color = if (state.metronomeEnabled) StudioColors.TextPrimary else StudioColors.TextMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(StudioColors.Charcoal)
                        .clickable {
                            onRefreshDevices()
                            showAudioDialog = true
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val dotColor = when {
                        !state.engineRunning -> StudioColors.AccentRed
                        state.inputPeak > 0.08f -> StudioColors.AccentMint
                        else -> StudioColors.TextMuted
                    }
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                    Text("I/O", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
                            onCaptureRetrospective = onCaptureRetrospective,
                            onSelectActiveLayer = onSelectActiveLayer,
                            onToggleLayerPlay = onToggleLayerPlay,
                            onClearLayer = onClearLayer,
                            onAddLayer = onAddLayer,
                            onLayerTapeMode = onLayerTapeMode,
                            onLayerNudgeDelta = onLayerNudgeDelta,
                            onTrackGain = onTrackGain,
                            onTrackMute = onTrackMute,
                            onTrackSolo = onTrackSolo,
                            onTrackMonitor = onTrackMonitor,
                            onOpenLayerFx = { idx ->
                                onSelectFxTrack(idx)
                                onSetOverlay(JamOverlay.FX)
                            },
                            onOpenClipEdit = onOpenClipEdit,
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

                JamOverlay.GROOVE -> OverlayFrame("GROOVE METRONOME", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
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

                JamOverlay.DRUMS_SYNTH -> OverlayFrame("ABE DRUMS & POLY SYNTH", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
                    PlayView(
                        state = state,
                        onSelectInstrument = onSelectInstrument,
                        onSelectAbeKit = onSelectAbeKit,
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

                JamOverlay.FX -> OverlayFrame("GUITAR & STUDIO FX (LIVE)", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
                    FxView(
                        state = state,
                        onSelectTrack = onSelectFxTrack,
                        onToggleAutoRec = onToggleAutoRec,
                        onClearAuto = onClearAuto,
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

                JamOverlay.CLIP_EDIT -> OverlayFrame("CLIP CROP · AUDIO TO MIDI", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
                    ClipEditView(
                        state = state,
                        onCropChange = onCropChange,
                        onAutoTrimStart = onAutoTrimStart,
                        onDuplicateLayer = onDuplicateLayer,
                        onExtractToSynth = onExtractToSynth,
                        onExtractToDrums = onExtractToDrums,
                        onTriggerCondition = onTriggerCondition,
                        onTapeMode = onLayerTapeMode,
                        onNudgeDelta = onLayerNudgeDelta,
                    )
                }

                JamOverlay.FOLLOW -> OverlayFrame("FOLLOW ACTIONS (SCENES A–D)", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
                    FollowView(
                        state = state,
                        onToggleFollow = onToggleFollow,
                        onLaunchScene = onLaunchScene,
                        onUpdateScene = onUpdateFollowScene,
                    )
                }

                JamOverlay.TUNER -> OverlayFrame("CHROMATIC GUITAR TUNER", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
                    GuitarTunerPanel(state = state)
                }

                JamOverlay.PROJECTS -> OverlayFrame("SESSIONS & EXPORT", "← ${state.mode.label}", { onSetOverlay(JamOverlay.NONE) }) {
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
            onStartLatencyCalibration = onStartLatencyCalibration,
            onInputGainChange = onInputGainChange,
            onInputNoiseGateChange = onInputNoiseGateChange,
            onOtaHostChange = onOtaHostChange,
            onCheckOtaUpdate = onCheckOtaUpdate,
        )
    }
}

@Composable
private fun GuitarTunerPanel(state: StudioUiState) {
    val t = state.tuner
    val inTune = t.detected && abs(t.cents) <= 4.5f
    val statusColor = when {
        !t.detected -> StudioColors.TextMuted
        inTune -> StudioColors.AccentMint
        abs(t.cents) <= 14f -> StudioColors.AccentAmber
        else -> StudioColors.AccentRed
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StudioCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = if (inTune) StudioColors.AccentMint else StudioColors.PanelBorder,
            contentPadding = 20.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (t.detected) midiToNoteName(t.midiNote) else "--",
                    color = statusColor,
                    fontSize = 68.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    text = if (t.detected) "${"%.1f".format(t.freqHz)} Hz   ·   %+.0f cents".format(t.cents) else "Pluck a string...",
                    color = StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )

                // Hardware Strobe Needle Meter (-50 .. 0 .. +50 cents)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioColors.Obsidian)
                        .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(12.dp)),
                ) {
                    val w = size.width
                    val h = size.height
                    val midX = w * 0.5f

                    // Tick marks
                    for (i in -5..5) {
                        val x = midX + (i / 5f) * (w * 0.44f)
                        val tickH = if (i == 0) h * 0.85f else h * 0.38f
                        drawLine(
                            color = if (i == 0) StudioColors.AccentMint else StudioColors.PanelBorder,
                            start = Offset(x, (h - tickH) * 0.5f),
                            end = Offset(x, (h + tickH) * 0.5f),
                            strokeWidth = if (i == 0) 3f else 1.5f,
                        )
                    }

                    // Live Pitch Needle
                    if (t.detected) {
                        val norm = (t.cents / 50f).coerceIn(-1f, 1f)
                        val nx = midX + norm * (w * 0.44f)
                        drawLine(
                            color = statusColor,
                            start = Offset(nx, 4f),
                            end = Offset(nx, h - 4f),
                            strokeWidth = 6f,
                        )
                    }
                }

                Text(
                    text = when {
                        !t.detected -> "Listening on live mic / USB-C input..."
                        inTune -> "● IN TUNE"
                        t.cents < 0f -> "◀ FLAT · TUNE UP"
                        else -> "SHARP · TUNE DOWN ▶"
                    },
                    color = statusColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                )
            }
        }

        // Standard Guitar Tuning Reference Strip (E2 A2 D3 G3 B3 E4)
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "STANDARD GUITAR STRINGS (E A D G B E)",
                    color = StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                val strings = listOf(40 to "E2", 45 to "A2", 50 to "D3", 55 to "G3", 59 to "B3", 64 to "E4")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    strings.forEach { (midi, name) ->
                        val active = t.detected && t.midiNote == midi
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active && inTune) StudioColors.AccentMint else if (active) StudioColors.AccentAmber else StudioColors.Obsidian)
                                .border(1.dp, if (active) statusColor else StudioColors.PanelBorder, RoundedCornerShape(10.dp))
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = name,
                                color = if (active) StudioColors.Obsidian else StudioColors.TextPrimary,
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
            StudioPill(backLabel, false, StudioColors.TextPrimary, onBack)
            Text(
                text = title,
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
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
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("RHYTHM INSTRUMENT (SWITCH LIVE)", color = StudioColors.AccentAmber, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    StudioPill(if (state.metronomeEnabled) "ON" else "OFF", state.metronomeEnabled, StudioColors.AccentAmber, onToggleMetronome)
                }

                val styles = ClickStyleOption.entries
                for (row in 0 until 2) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (col in 0 until 3) {
                            val opt = styles[row * 3 + col]
                            StudioPill(opt.label, state.clickStyle == opt, StudioColors.AccentAmber, { onSelectClickStyle(opt) }, Modifier.weight(1f))
                        }
                    }
                }

                StudioSliderRow("GROOVE VOLUME", "${(state.metronomeVolume * 100).roundToInt()}%", state.metronomeVolume, 0f..1f, StudioColors.AccentAmber, onMetronomeVolume)
                StudioSliderRow("SWING FEEL", "${(state.swing * 100).roundToInt()}%", state.swing, 0f..0.65f, StudioColors.AccentMint, onSwingChange)
                StudioPill(if (state.accentBeat1) "ACCENT BEAT 1: ON" else "ACCENT BEAT 1: OFF", state.accentBeat1, StudioColors.AccentCyan, onToggleAccentBeat1, Modifier.fillMaxWidth())
            }
        }

        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("TEMPO (PITCH-PRESERVING STRETCH!) · TIME SIG", color = StudioColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioPill("-5", false, StudioColors.AccentCyan, { onBpmDelta(-5f) }, Modifier.weight(1f))
                    StudioPill("-1", false, StudioColors.AccentCyan, { onBpmDelta(-1f) }, Modifier.weight(1f))
                    Text("${state.bpm.toInt()} BPM", color = StudioColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    StudioPill("+1", false, StudioColors.AccentCyan, { onBpmDelta(1f) }, Modifier.weight(1f))
                    StudioPill("+5", false, StudioColors.AccentCyan, { onBpmDelta(5f) }, Modifier.weight(1f))
                }
                StudioPill("TAP TEMPO", false, StudioColors.AccentCyan, onTapTempo, Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeSignatureOption.entries.forEach { ts ->
                        StudioPill(ts.label, state.timeSig == ts, StudioColors.AccentMint, { onSelectTimeSig(ts) }, Modifier.weight(1f))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "NO COUNT-IN", 1 to "1-BAR COUNT", 2 to "2-BAR COUNT").forEach { (bars, lbl) ->
                        StudioPill(lbl, state.countInBars == bars, StudioColors.AccentViolet, { onSelectCountInBars(bars) }, Modifier.weight(1f))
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
                    Button(onClick = onExportMixdown, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint), shape = RoundedCornerShape(10.dp)) {
                        Text("EXPORT MIX WAV", color = StudioColors.Obsidian, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(onClick = onExportStems, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentViolet), shape = RoundedCornerShape(10.dp)) {
                        Text("EXPORT STEMS", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SAVE / LOAD JAM SESSIONS", color = StudioColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = state.projectName, onValueChange = onProjectNameChange, singleLine = true, label = { Text("Session Name", fontSize = 11.sp) }, modifier = Modifier.weight(1f))
                    Button(onClick = onSaveProject, colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan), shape = RoundedCornerShape(10.dp)) {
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
    onStartLatencyCalibration: () -> Unit,
    onInputGainChange: (Float) -> Unit,
    onInputNoiseGateChange: (Float) -> Unit,
    onOtaHostChange: (String) -> Unit,
    onCheckOtaUpdate: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioColors.Charcoal,
        title = {
            Column {
                Text("Audio I/O · Latency · OTA", color = StudioColors.AccentCyan, fontWeight = FontWeight.Bold)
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
                // Automatic Round-Trip Latency Calibrator (fixes late overdubs permanently!)
                StudioCard(borderColor = StudioColors.AccentMint.copy(alpha = 0.6f), contentPadding = 10.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("ZERO-TRIM AUTO LATENCY CALIBRATOR", color = StudioColors.AccentMint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = when (state.calibrationState) {
                                1 -> "Listening for 3 chirp pings... hold headphone cup near mic (or keep speaker on)..."
                                2 -> "✓ Calibrated exact round-trip delay: ${"%.1f".format(state.latencyCompMs)} ms"
                                3 -> "Signal too quiet — turn volume up & hold speaker/earcup near mic, then retry"
                                else -> "Measures exact Bluetooth / USB / speaker round-trip delay so loops lock DEAD-ON the beat."
                            },
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp,
                        )
                        Button(
                            onClick = onStartLatencyCalibration,
                            enabled = state.calibrationState != 1,
                            colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            Text(
                                text = if (state.calibrationState == 1) "MEASURING..." else "⚡ AUTO-CALIBRATE LATENCY",
                                color = StudioColors.Obsidian,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                        Text("LATENCY OFFSET: ${"%.1f".format(state.latencyCompMs)} ms", color = StudioColors.TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        Slider(value = state.latencyCompMs, onValueChange = onLatencyCompChange, valueRange = 0f..260f)
                    }
                }

                Text("INPUT GAIN: ${"%.1f".format(state.inputGain)}x  ·  NOISE GATE: ${(state.inputNoiseGate * 100).roundToInt()}%", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(value = state.inputGain, onValueChange = onInputGainChange, valueRange = 0.5f..6.0f)
                Slider(value = state.inputNoiseGate, onValueChange = onInputNoiseGateChange, valueRange = 0f..1f)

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
                        StudioPill(mode.label, mode == state.inputChannelMode, StudioColors.AccentMint, { onSelectChannelMode(mode) })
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

                Text("IN-APP OTA UPDATE SERVER (Wi-Fi / USB)", color = StudioColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = state.otaServerHost, onValueChange = onOtaHostChange, singleLine = true, label = { Text("Host:Port", fontSize = 11.sp) }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onCheckOtaUpdate, enabled = !state.otaBusy, colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(if (state.otaBusy) "WORKING..." else "CHECK / UPDATE", color = StudioColors.Obsidian, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(state.otaStatus, color = StudioColors.TextMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                Text("DONE", color = StudioColors.Obsidian, fontWeight = FontWeight.Bold)
            }
        },
    )
}
