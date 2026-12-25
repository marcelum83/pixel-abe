package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.StudioTab
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.SynthScale
import com.pixelabe.daw.ui.theme.StudioColors

@Composable
fun StudioScreen(
    state: StudioUiState,
    onSelectTab: (StudioTab) -> Unit,
    onSelectScene: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onCycleLoopBars: () -> Unit,
    onToggleMetronome: () -> Unit,
    // Tracks & FX
    onTapClip: (Int, Int) -> Unit,
    onClearClip: (Int, Int) -> Unit,
    onTrackGain: (Int, Float) -> Unit,
    onTrackPan: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onSelectFxTrack: (Int) -> Unit,
    onFxParam: (Int, Int, Float) -> Unit,
    onResetFx: (Int) -> Unit,
    // Play (Drums & Synth)
    onSelectInstrument: (PlayInstrument) -> Unit,
    onToggleDrums: () -> Unit,
    onTriggerDrumPad: (Int) -> Unit,
    onSelectDrumPad: (Int) -> Unit,
    onToggleDrumStep: (Int, Int, Int) -> Unit,
    onClearDrumScene: (Int) -> Unit,
    onImportDrumWav: (Int) -> Unit,
    onClearDrumSample: (Int) -> Unit,
    onToggleSynth: () -> Unit,
    onSynthParam: (Int, Float) -> Unit,
    onSynthScale: (SynthScale) -> Unit,
    onSynthOctaveDelta: (Int) -> Unit,
    onToggleSynthRecSeq: () -> Unit,
    onSynthNoteOn: (Int) -> Unit,
    onSynthNoteOff: (Int) -> Unit,
    onClearSynthStep: (Int, Int) -> Unit,
    onClearSynthScene: (Int) -> Unit,
    // Song, Projects, Export
    onAddSongBlock: (Int) -> Unit,
    onCycleBlockBars: (Long) -> Unit,
    onRemoveBlock: (Long) -> Unit,
    onPlaySong: () -> Unit,
    onRecordLinearOverdub: () -> Unit,
    onClearLinear: () -> Unit,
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
    var showTempoDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Obsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Clean Single-Row Hardware Top Bar
        CleanTopBar(
            state = state,
            onTogglePlay = onTogglePlay,
            onStopAll = onStopAll,
            onOpenTempo = { showTempoDialog = true },
            onOpenAudioSetup = {
                onRefreshDevices()
                showAudioDialog = true
            },
        )

        // 2. Focused Workspace Content (One Clean View At A Time)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.currentTab) {
                StudioTab.TRACKS -> TracksView(
                    state = state,
                    onSelectScene = onSelectScene,
                    onTapClip = onTapClip,
                    onClearClip = onClearClip,
                    onTrackGain = onTrackGain,
                    onTrackMute = onTrackMute,
                    onTrackSolo = onTrackSolo,
                    onTrackMonitor = onTrackMonitor,
                    onOpenTrackFx = { trIdx ->
                        onSelectFxTrack(trIdx)
                        onSelectTab(StudioTab.FX)
                    },
                    onToggleDrums = onToggleDrums,
                    onToggleSynth = onToggleSynth,
                    onOpenInstrument = { inst ->
                        onSelectInstrument(inst)
                        onSelectTab(StudioTab.PLAY)
                    },
                )

                StudioTab.PLAY -> PlayView(
                    state = state,
                    onSelectInstrument = onSelectInstrument,
                    onSelectScene = onSelectScene,
                    onToggleDrums = onToggleDrums,
                    onTriggerDrumPad = onTriggerDrumPad,
                    onSelectDrumPad = onSelectDrumPad,
                    onToggleDrumStep = onToggleDrumStep,
                    onClearDrumScene = onClearDrumScene,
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
                    onClearSynthScene = onClearSynthScene,
                )

                StudioTab.FX -> FxView(
                    state = state,
                    onSelectTrack = onSelectFxTrack,
                    onTrackGain = onTrackGain,
                    onTrackPan = onTrackPan,
                    onTrackMute = onTrackMute,
                    onTrackSolo = onTrackSolo,
                    onTrackMonitor = onTrackMonitor,
                    onFxParam = onFxParam,
                    onResetFx = onResetFx,
                )

                StudioTab.SONG -> SongView(
                    state = state,
                    onAddSongBlock = onAddSongBlock,
                    onCycleBlockBars = onCycleBlockBars,
                    onRemoveBlock = onRemoveBlock,
                    onPlaySong = onPlaySong,
                    onRecordLinearOverdub = onRecordLinearOverdub,
                    onClearLinear = onClearLinear,
                    onLinearGain = { onTrackGain(6, it) },
                    onOpenLinearFx = {
                        onSelectFxTrack(6)
                        onSelectTab(StudioTab.FX)
                    },
                    onProjectNameChange = onProjectNameChange,
                    onSaveProject = onSaveProject,
                    onLoadProject = onLoadProject,
                    onDeleteProject = onDeleteProject,
                    onExportMixdown = onExportMixdown,
                    onExportStems = onExportStems,
                )
            }
        }

        // Subtle 1-line status hint
        Text(
            text = state.statusMessage,
            color = StudioColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        // 3. Clean 4-Tab Pill Navigation Bar
        CleanBottomNav(
            current = state.currentTab,
            onSelect = onSelectTab,
        )
    }

    if (showTempoDialog) {
        TempoDialog(
            state = state,
            onDismiss = { showTempoDialog = false },
            onBpmDelta = onBpmDelta,
            onTapTempo = onTapTempo,
            onCycleLoopBars = onCycleLoopBars,
            onToggleMetronome = onToggleMetronome,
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
private fun CleanTopBar(
    state: StudioUiState,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
    onOpenTempo: () -> Unit,
    onOpenAudioSetup: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Play + Stop circular buttons
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (state.playing) StudioColors.AccentMint else StudioColors.Panel)
                    .border(
                        1.dp,
                        if (state.playing) StudioColors.AccentMint else StudioColors.PanelBorder,
                        CircleShape,
                    )
                    .clickable { onTogglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (state.playing) "❚❚" else "▶",
                    color = if (state.playing) StudioColors.Obsidian else StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                )
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(StudioColors.Panel)
                    .border(1.dp, StudioColors.PanelBorder, CircleShape)
                    .clickable { onStopAll() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "■",
                    color = StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        // Center: Glowing Bar.Beat LCD
        val lcdText = when {
            state.isCountIn -> "IN -${state.countInBeat}"
            state.songMode && state.playing -> "S${state.currentSongBlock + 1} · ${state.bar + 1}.${state.beat + 1}"
            state.playing -> "${state.bar + 1}.${state.beat + 1}"
            else -> "1.1"
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Obsidian)
                .border(
                    1.dp,
                    if (state.isCountIn) StudioColors.AccentRed else StudioColors.PanelBorder,
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = lcdText,
                color = if (state.isCountIn) StudioColors.AccentRed else StudioColors.AccentMint,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
            )
        }

        // Right: Tempo Pill + I/O Pill with live input signal dot
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Panel)
                    .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(10.dp))
                    .clickable { onOpenTempo() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "${state.bpm.toInt()} · ${state.loopBars}B",
                    color = if (state.metronomeEnabled) StudioColors.AccentAmber else StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Panel)
                    .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(10.dp))
                    .clickable { onOpenAudioSetup() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val dotColor = when {
                    !state.engineRunning -> StudioColors.AccentRed
                    state.inputPeak > 0.08f -> StudioColors.AccentMint
                    else -> StudioColors.TextMuted
                }
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = "I/O",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun CleanBottomNav(
    current: StudioTab,
    onSelect: (StudioTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(16.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StudioTab.entries.forEach { tab ->
            val selected = tab == current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) StudioColors.AccentCyan else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    color = if (selected) StudioColors.Obsidian else StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

@Composable
private fun TempoDialog(
    state: StudioUiState,
    onDismiss: () -> Unit,
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onCycleLoopBars: () -> Unit,
    onToggleMetronome: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioColors.Charcoal,
        title = {
            Text("Tempo & Timing", color = StudioColors.AccentCyan, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioPill("-5", false, StudioColors.AccentCyan, { onBpmDelta(-5f) }, Modifier.weight(1f))
                    StudioPill("-1", false, StudioColors.AccentCyan, { onBpmDelta(-1f) }, Modifier.weight(1f))
                    Text(
                        text = "${state.bpm.toInt()} BPM",
                        color = StudioColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                    )
                    StudioPill("+1", false, StudioColors.AccentCyan, { onBpmDelta(1f) }, Modifier.weight(1f))
                    StudioPill("+5", false, StudioColors.AccentCyan, { onBpmDelta(5f) }, Modifier.weight(1f))
                }

                StudioPill(
                    text = "TAP TEMPO",
                    selected = false,
                    accent = StudioColors.AccentCyan,
                    onClick = onTapTempo,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioPill(
                        text = "LOOP: ${state.loopBars} BARS",
                        selected = false,
                        accent = StudioColors.AccentMint,
                        onClick = onCycleLoopBars,
                        modifier = Modifier.weight(1f),
                    )
                    StudioPill(
                        text = if (state.metronomeEnabled) "CLICK: ON" else "CLICK: OFF",
                        selected = state.metronomeEnabled,
                        accent = StudioColors.AccentAmber,
                        onClick = onToggleMetronome,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan),
            ) {
                Text("DONE", color = StudioColors.Obsidian, fontWeight = FontWeight.Bold)
            }
        },
    )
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
                Text("INPUT DEVICE (Mic / USB-C Interface)", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

                Text(
                    "INPUT GAIN BOOST: ${"%.1f".format(state.inputGain)}x",
                    color = StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Slider(
                    value = state.inputGain,
                    onValueChange = onInputGainChange,
                    valueRange = 0.5f..6.0f,
                )

                Text(
                    "OVERDUB LATENCY TRIM: ${state.latencyCompMs.toInt()} ms",
                    color = StudioColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Slider(
                    value = state.latencyCompMs,
                    onValueChange = onLatencyCompChange,
                    valueRange = 0f..150f,
                )

                Text(
                    "IN-APP OTA UPDATE SERVER (Wi-Fi / USB)",
                    color = StudioColors.AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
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
                    Text(
                        text = state.otaStatus,
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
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
