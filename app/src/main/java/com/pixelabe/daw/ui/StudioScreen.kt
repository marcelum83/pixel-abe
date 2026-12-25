package com.pixelabe.daw.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.pixelabe.daw.model.ClipSlotUi
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TrackUiState
import com.pixelabe.daw.ui.theme.StudioColors

@Composable
fun StudioScreen(
    state: StudioUiState,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onCycleLoopBars: () -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleTrackCount: () -> Unit,
    onTapClip: (Int, Int) -> Unit,
    onClearClip: (Int, Int) -> Unit,
    onLaunchScene: (Int) -> Unit,
    onTrackGain: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onSelectInput: (Int) -> Unit,
    onSelectOutput: (Int) -> Unit,
    onSelectChannelMode: (InputChannelMode) -> Unit,
    onLatencyCompChange: (Float) -> Unit,
    onInputGainChange: (Float) -> Unit,
    onRefreshDevices: () -> Unit,
    onExportWav: () -> Unit,
    onOtaHostChange: (String) -> Unit,
    onCheckOtaUpdate: () -> Unit,
) {
    var showAudioDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Obsidian)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TransportHeader(
            state = state,
            onTogglePlay = onTogglePlay,
            onStopAll = onStopAll,
            onBpmDelta = onBpmDelta,
            onTapTempo = onTapTempo,
            onCycleLoopBars = onCycleLoopBars,
            onToggleMetronome = onToggleMetronome,
            onToggleTrackCount = onToggleTrackCount,
            onOpenAudioSetup = {
                onRefreshDevices()
                showAudioDialog = true
            },
            onExportWav = onExportWav,
        )

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isLandscape = maxWidth > maxHeight
            val visibleTracks = state.tracks.take(state.visibleTrackCount)

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SessionGrid(
                        tracks = visibleTracks,
                        loopProgress = state.loopProgress,
                        modifier = Modifier.weight(0.64f).fillMaxHeight(),
                        onTapClip = onTapClip,
                        onClearClip = onClearClip,
                        onLaunchScene = onLaunchScene,
                    )
                    MixerStripPanel(
                        tracks = visibleTracks,
                        speakerGuard = state.speakerGuardActive,
                        masterPeakL = state.masterPeakL,
                        masterPeakR = state.masterPeakR,
                        modifier = Modifier.weight(0.36f).fillMaxHeight(),
                        onTrackGain = onTrackGain,
                        onTrackMute = onTrackMute,
                        onTrackSolo = onTrackSolo,
                        onTrackMonitor = onTrackMonitor,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SessionGrid(
                        tracks = visibleTracks,
                        loopProgress = state.loopProgress,
                        modifier = Modifier.weight(0.60f).fillMaxWidth(),
                        onTapClip = onTapClip,
                        onClearClip = onClearClip,
                        onLaunchScene = onLaunchScene,
                    )
                    MixerStripPanel(
                        tracks = visibleTracks,
                        speakerGuard = state.speakerGuardActive,
                        masterPeakL = state.masterPeakL,
                        masterPeakR = state.masterPeakR,
                        modifier = Modifier.weight(0.40f).fillMaxWidth(),
                        onTrackGain = onTrackGain,
                        onTrackMute = onTrackMute,
                        onTrackSolo = onTrackSolo,
                        onTrackMonitor = onTrackMonitor,
                    )
                }
            }
        }

        // Bottom Status & Engine Telemetry Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioColors.Charcoal)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = state.statusMessage,
                color = StudioColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${state.sampleRate / 1000}kHz · ${state.framesPerBurst}b · ${"%.1f".format(state.estimatedLatencyMs)}ms",
                color = if (state.engineRunning) StudioColors.AccentMint else StudioColors.AccentRed,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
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
private fun TransportHeader(
    state: StudioUiState,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
    onBpmDelta: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onCycleLoopBars: () -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleTrackCount: () -> Unit,
    onOpenAudioSetup: () -> Unit,
    onExportWav: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Row 1: Brand + Bar/Beat Display + Input LED + IO & Export
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "PIXEL ABE",
                color = StudioColors.AccentCyan,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
            )
            // Live Bar.Beat / Count-In LCD
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioColors.Obsidian)
                    .border(
                        1.dp,
                        if (state.isCountIn) StudioColors.AccentRed else StudioColors.PanelBorder,
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                val lcdText = when {
                    state.isCountIn -> "IN -${state.countInBeat}"
                    state.playing -> "${state.bar + 1}.${state.beat + 1}"
                    else -> "1.1"
                }
                Text(
                    text = lcdText,
                    color = if (state.isCountIn) StudioColors.AccentRed else StudioColors.AccentMint,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
            // Live Input Peak Dot
            LedBarHorizontal(
                level = state.inputPeak,
                label = "IN",
                modifier = Modifier.weight(1f).height(22.dp),
            )
            CompactChipButton("I/O", StudioColors.Panel, onOpenAudioSetup)
            CompactChipButton("WAV", StudioColors.AccentViolet.copy(alpha = 0.85f), onExportWav)
        }

        // Row 2: Transport + BPM + Tap + Bars + Click + 4/8 Trk
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            CompactChipButton(
                text = if (state.playing) "PAUSE" else "PLAY",
                bg = if (state.playing) StudioColors.AccentMint else Color(0xFF1C4A3A),
                fg = if (state.playing) StudioColors.Obsidian else StudioColors.TextPrimary,
                onClick = onTogglePlay,
            )
            CompactChipButton("STOP", StudioColors.Panel, onStopAll)
            CompactChipButton("-", StudioColors.Panel, { onBpmDelta(-5f) })
            CompactChipButton("${state.bpm.toInt()} BPM", StudioColors.Obsidian, onTapTempo)
            CompactChipButton("+", StudioColors.Panel, { onBpmDelta(5f) })
            CompactChipButton("${state.loopBars}B", StudioColors.Panel, onCycleLoopBars)
            CompactChipButton(
                text = "CLK",
                bg = if (state.metronomeEnabled) StudioColors.AccentAmber else StudioColors.Panel,
                fg = if (state.metronomeEnabled) StudioColors.Obsidian else StudioColors.TextMuted,
                onClick = onToggleMetronome,
            )
            CompactChipButton("${state.visibleTrackCount}T", StudioColors.Panel, onToggleTrackCount)
        }
    }
}

@Composable
private fun SessionGrid(
    tracks: List<TrackUiState>,
    loopProgress: Float,
    modifier: Modifier,
    onTapClip: (Int, Int) -> Unit,
    onClearClip: (Int, Int) -> Unit,
    onLaunchScene: (Int) -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(10.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Track Column Headers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            tracks.forEach { tr ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(tr.accent.copy(alpha = 0.22f))
                        .border(1.dp, tr.accent.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr.name,
                        color = StudioColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Box(
                modifier = Modifier.width(46.dp).padding(vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("SCN", color = StudioColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 4 Scene Rows
        for (scene in 0 until 4) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                tracks.forEach { tr ->
                    val clip = tr.clips[scene]
                    ClipPad(
                        clip = clip,
                        accent = tr.accent,
                        loopProgress = loopProgress,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onTap = { onTapClip(tr.index, scene) },
                        onLongPress = { onClearClip(tr.index, scene) },
                    )
                }
                // Scene Launch Pad
                Box(
                    modifier = Modifier
                        .width(46.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(7.dp))
                        .background(StudioColors.Panel)
                        .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(7.dp))
                        .clickable { onLaunchScene(scene) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "▶ ${scene + 1}",
                        color = StudioColors.AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipPad(
    clip: ClipSlotUi,
    accent: Color,
    loopProgress: Float,
    modifier: Modifier,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val bg = when (clip.state) {
        ClipState.EMPTY -> StudioColors.Obsidian
        ClipState.COUNT_IN -> StudioColors.AccentAmber.copy(alpha = 0.30f)
        ClipState.RECORDING -> StudioColors.AccentRed.copy(alpha = 0.42f)
        ClipState.QUEUED_PLAY -> accent.copy(alpha = 0.28f)
        ClipState.PLAYING -> accent.copy(alpha = 0.34f)
        ClipState.STOPPED -> StudioColors.Panel
    }
    val border = when (clip.state) {
        ClipState.EMPTY -> StudioColors.PanelBorder
        ClipState.COUNT_IN -> StudioColors.AccentAmber
        ClipState.RECORDING -> StudioColors.AccentRed
        ClipState.QUEUED_PLAY -> StudioColors.AccentAmber
        ClipState.PLAYING -> accent
        ClipState.STOPPED -> accent.copy(alpha = 0.55f)
    }
    val label = when (clip.state) {
        ClipState.EMPTY -> "● REC"
        ClipState.COUNT_IN -> "WAIT"
        ClipState.RECORDING -> "REC..."
        ClipState.QUEUED_PLAY -> "NEXT"
        ClipState.PLAYING -> "▶ LOOP"
        ClipState.STOPPED -> "■ CLIP"
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.5.dp, border, RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .padding(4.dp),
    ) {
        if (clip.peaks.isNotEmpty() && clip.state != ClipState.EMPTY) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val step = w / clip.peaks.size.coerceAtLeast(1)
                clip.peaks.forEachIndexed { idx, pk ->
                    val x = idx * step + step * 0.5f
                    val half = (pk.coerceIn(0f, 1f) * h * 0.44f).coerceAtLeast(1.5f)
                    drawLine(
                        color = accent.copy(alpha = 0.85f),
                        start = Offset(x, midY - half),
                        end = Offset(x, midY + half),
                        strokeWidth = (step * 0.65f).coerceIn(1.5f, 4f),
                    )
                }
                if (clip.state == ClipState.PLAYING || clip.state == ClipState.RECORDING) {
                    val px = w * loopProgress.coerceIn(0f, 1f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.9f),
                        start = Offset(px, 0f),
                        end = Offset(px, h),
                        strokeWidth = 2f,
                    )
                }
            }
        }
        Text(
            text = label,
            color = if (clip.state == ClipState.EMPTY) StudioColors.TextMuted else StudioColors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}

@Composable
private fun MixerStripPanel(
    tracks: List<TrackUiState>,
    speakerGuard: Boolean,
    masterPeakL: Float,
    masterPeakR: Float,
    modifier: Modifier,
    onTrackGain: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Charcoal)
            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(10.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (speakerGuard) "MIXER (MON LOCKED: SPEAKER)" else "MIXER (HEADPHONES LIVE MON)",
                color = if (speakerGuard) StudioColors.TextMuted else StudioColors.AccentMint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            LedBarHorizontal(
                level = maxOf(masterPeakL, masterPeakR),
                label = "MST",
                modifier = Modifier.width(86.dp).height(16.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            tracks.forEach { tr ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(StudioColors.Obsidian)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tr.accent),
                    )
                    Text(
                        text = tr.name,
                        color = StudioColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(36.dp),
                    )
                    CompactChipButton(
                        text = "M",
                        bg = if (tr.muted) StudioColors.AccentAmber else StudioColors.Panel,
                        fg = if (tr.muted) StudioColors.Obsidian else StudioColors.TextPrimary,
                        onClick = { onTrackMute(tr.index) },
                    )
                    CompactChipButton(
                        text = "S",
                        bg = if (tr.solo) StudioColors.AccentViolet else StudioColors.Panel,
                        fg = StudioColors.TextPrimary,
                        onClick = { onTrackSolo(tr.index) },
                    )
                    CompactChipButton(
                        text = "MON",
                        bg = if (tr.monitor && !speakerGuard) StudioColors.AccentMint else StudioColors.Panel,
                        fg = if (tr.monitor && !speakerGuard) StudioColors.Obsidian else StudioColors.TextMuted,
                        onClick = { onTrackMonitor(tr.index) },
                    )
                    Slider(
                        value = tr.gain,
                        onValueChange = { onTrackGain(tr.index, it) },
                        valueRange = 0f..1.4f,
                        modifier = Modifier.weight(1f).height(26.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = tr.accent,
                            activeTrackColor = tr.accent,
                            inactiveTrackColor = StudioColors.Panel,
                        ),
                    )
                    LedBarHorizontal(
                        level = tr.peak,
                        label = "",
                        modifier = Modifier.width(34.dp).height(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LedBarHorizontal(level: Float, label: String, modifier: Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(StudioColors.Obsidian)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (label.isNotEmpty()) {
            Text(label, color = StudioColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val clamped = level.coerceIn(0f, 1f)
            val fillW = size.width * clamped
            val barColor = when {
                clamped > 0.88f -> StudioColors.MeterRed
                clamped > 0.65f -> StudioColors.MeterYellow
                else -> StudioColors.MeterGreen
            }
            drawRect(color = StudioColors.Panel, size = size)
            if (fillW > 1f) {
                drawRect(color = barColor, size = size.copy(width = fillW))
            }
        }
    }
}

@Composable
private fun CompactChipButton(
    text: String,
    bg: Color,
    onClick: () -> Unit,
    fg: Color = StudioColors.TextPrimary,
) {
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, StudioColors.PanelBorder),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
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
            Text("Audio I/O & USB-C Interface", color = StudioColors.AccentCyan, fontWeight = FontWeight.Bold)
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.Obsidian)
                            .border(1.dp, if (sel) StudioColors.AccentCyan else StudioColors.PanelBorder, RoundedCornerShape(6.dp))
                            .clickable { onSelectInput(dev.id) }
                            .padding(8.dp),
                    ) {
                        Text(dev.name, color = StudioColors.TextPrimary, fontSize = 12.sp)
                    }
                }

                Text("INPUT CHANNEL ROUTING", color = StudioColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    InputChannelMode.entries.forEach { mode ->
                        val sel = mode == state.inputChannelMode
                        CompactChipButton(
                            text = mode.label,
                            bg = if (sel) StudioColors.AccentMint else StudioColors.Panel,
                            fg = if (sel) StudioColors.Obsidian else StudioColors.TextPrimary,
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) StudioColors.AccentMint.copy(alpha = 0.22f) else StudioColors.Obsidian)
                            .border(1.dp, if (sel) StudioColors.AccentMint else StudioColors.PanelBorder, RoundedCornerShape(6.dp))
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
