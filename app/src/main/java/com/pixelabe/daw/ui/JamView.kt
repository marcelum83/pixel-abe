package com.pixelabe.daw.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.JamOverlay
import com.pixelabe.daw.model.LayerState
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TrackUiState
import com.pixelabe.daw.ui.theme.StudioColors
import kotlin.math.roundToInt

@Composable
fun JamView(
    state: StudioUiState,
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
    onTrackGain: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onOpenLayerFx: (Int) -> Unit,
    onOpenOverlay: (JamOverlay) -> Unit,
    onHeroRecord: () -> Unit,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
) {
    var expandedLayer by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Clean Loop Length Bar (4 | 8 | 16 | 32 | FREE)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            listOf(4 to "4B", 8 to "8B", 16 to "16B", 32 to "32B", 0 to "FREE").forEach { (bars, lbl) ->
                val selected = if (bars == 0) state.freeLength else (!state.freeLength && state.loopBars == bars)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) StudioColors.AccentCyan else StudioColors.Charcoal)
                        .border(
                            1.dp,
                            if (selected) StudioColors.AccentCyan else StudioColors.PanelBorder,
                            RoundedCornerShape(9.dp),
                        )
                        .clickable { onSelectLoopBars(bars) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = lbl,
                        color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }

        // Secondary row: Count-in / Bar LCD + CAPTURE + Mode + UNDO
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val lcdText = when {
                state.isCountIn -> "IN -${state.countInBeat}"
                state.recordingLayer >= 0 -> "REC ${state.bar + 1}.${state.beat + 1}"
                state.playing -> "BAR ${state.bar + 1}.${state.beat + 1}"
                else -> "${state.countInBars}B COUNT"
            }
            val lcdColor = when {
                state.isCountIn -> StudioColors.AccentAmber
                state.recordingLayer >= 0 -> StudioColors.AccentRed
                state.playing -> StudioColors.AccentMint
                else -> StudioColors.TextMuted
            }
            Text(
                text = lcdText,
                color = lcdColor,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                StudioPill(
                    text = "✦ CAPTURE",
                    selected = state.captureReady,
                    accent = StudioColors.AccentMint,
                    onClick = onCaptureRetrospective,
                )
                StudioPill(
                    text = if (state.overdubMode) "DUB" else "NEW",
                    selected = state.overdubMode,
                    accent = StudioColors.AccentAmber,
                    onClick = onToggleOverdubMode,
                )
                StudioPill(
                    text = "UNDO",
                    selected = state.canUndo,
                    accent = StudioColors.AccentViolet,
                    onClick = { if (state.canUndo) onUndoRecording() },
                )
            }
        }

        // 2. Spacious Dynamic Layer Cards Stack
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val visibleLayers = state.tracks.take(state.selectedLayerCount)
            visibleLayers.forEach { layer ->
                JamLayerCard(
                    layer = layer,
                    isArmed = state.activeLayerIndex == layer.index,
                    loopProgress = state.loopProgress,
                    defaultBars = if (state.freeLength) 0 else state.loopBars,
                    expanded = expandedLayer == layer.index,
                    speakerGuard = state.speakerGuardActive,
                    onSelectLayer = { onSelectActiveLayer(layer.index) },
                    onToggleExpand = {
                        expandedLayer = if (expandedLayer == layer.index) null else layer.index
                    },
                    onTogglePlay = { onToggleLayerPlay(layer.index) },
                    onClear = { onClearLayer(layer.index) },
                    onTapeMode = { sp, rev -> onLayerTapeMode(layer.index, sp, rev) },
                    onNudgeDelta = { d -> onLayerNudgeDelta(layer.index, d) },
                    onGainChange = { onTrackGain(layer.index, it) },
                    onMute = { onTrackMute(layer.index) },
                    onSolo = { onTrackSolo(layer.index) },
                    onMonitor = { onTrackMonitor(layer.index) },
                    onOpenFx = { onOpenLayerFx(layer.index) },
                )
            }

            if (state.selectedLayerCount < 6) {
                Surface(
                    onClick = onAddLayer,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = StudioColors.Charcoal.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, StudioColors.PanelBorder),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+  ADD LAYER",
                            color = StudioColors.AccentCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp,
                        )
                    }
                }
            }

            if (state.drums.enabled || state.synth.enabled) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.drums.enabled) {
                        StudioPill(
                            text = "● ${state.drums.activeKit.label.uppercase()} DRUMS",
                            selected = true,
                            accent = Color(0xFFFF6B9D),
                            onClick = { onOpenOverlay(JamOverlay.DRUMS_SYNTH) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (state.synth.enabled) {
                        StudioPill(
                            text = "● POLY SYNTH",
                            selected = true,
                            accent = StudioColors.AccentViolet,
                            onClick = { onOpenOverlay(JamOverlay.DRUMS_SYNTH) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }

        // 3. Quick Musical Tools Strip (GROOVE | DRUMS | FX | TUNER | SAVE)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ToolStripButton(
                title = "GROOVE",
                subtitle = if (state.metronomeEnabled) state.clickStyle.label else "Off",
                active = state.metronomeEnabled,
                accent = StudioColors.AccentAmber,
                onClick = { onOpenOverlay(JamOverlay.GROOVE) },
                modifier = Modifier.weight(1f),
            )
            ToolStripButton(
                title = "DRUMS",
                subtitle = state.drums.activeKit.label,
                active = state.drums.enabled || state.synth.enabled,
                accent = Color(0xFFFF6B9D),
                onClick = { onOpenOverlay(JamOverlay.DRUMS_SYNTH) },
                modifier = Modifier.weight(1f),
            )
            val armedFxActive = state.tracks.getOrNull(state.activeLayerIndex)?.fx?.hasActiveFx() == true
            ToolStripButton(
                title = "FX",
                subtitle = if (armedFxActive) "Active" else "Amp/OC2",
                active = armedFxActive,
                accent = StudioColors.AccentCyan,
                onClick = { onOpenLayerFx(state.activeLayerIndex) },
                modifier = Modifier.weight(0.9f),
            )
            ToolStripButton(
                title = "TUNER",
                subtitle = "Guitar",
                active = false,
                accent = StudioColors.AccentMint,
                onClick = { onOpenOverlay(JamOverlay.TUNER) },
                modifier = Modifier.weight(0.85f),
            )
            ToolStripButton(
                title = "SAVE",
                subtitle = "Disk",
                active = false,
                accent = StudioColors.AccentViolet,
                onClick = { onOpenOverlay(JamOverlay.PROJECTS) },
                modifier = Modifier.weight(0.75f),
            )
        }

        // 4. Hero Transport Bar (◉ RECORD | ▶ PLAY | ■)
        val isRecActive = state.recordingLayer >= 0
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioColors.Charcoal)
                .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(16.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onHeroRecord,
                modifier = Modifier.weight(1.45f).height(54.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecActive) StudioColors.AccentAmber else StudioColors.AccentRed,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    text = when {
                        state.isCountIn -> "COUNT-IN..."
                        isRecActive && state.freeLength -> "■ CLOSE LOOP"
                        isRecActive -> "■ FINISH REC"
                        else -> "◉  RECORD"
                    },
                    color = if (isRecActive) StudioColors.Obsidian else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                )
            }

            Button(
                onClick = onTogglePlay,
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.playing) StudioColors.AccentMint else StudioColors.Panel,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(
                    text = if (state.playing) "❚❚  PAUSE" else "▶  PLAY",
                    color = if (state.playing) StudioColors.Obsidian else StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Surface(
                onClick = onStopAll,
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(13.dp),
                color = StudioColors.Panel,
                border = BorderStroke(1.dp, StudioColors.PanelBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("■", color = StudioColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JamLayerCard(
    layer: TrackUiState,
    isArmed: Boolean,
    loopProgress: Float,
    defaultBars: Int,
    expanded: Boolean,
    speakerGuard: Boolean,
    onSelectLayer: () -> Unit,
    onToggleExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClear: () -> Unit,
    onTapeMode: (Int, Boolean) -> Unit,
    onNudgeDelta: (Float) -> Unit,
    onGainChange: (Float) -> Unit,
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onMonitor: () -> Unit,
    onOpenFx: () -> Unit,
) {
    val borderColor = when {
        layer.layerState == LayerState.RECORDING -> StudioColors.AccentRed
        layer.layerState == LayerState.COUNT_IN -> StudioColors.AccentAmber
        isArmed -> layer.accent
        layer.layerState == LayerState.PLAYING -> layer.accent.copy(alpha = 0.55f)
        else -> StudioColors.PanelBorder
    }

    StudioCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectLayer() },
        borderColor = borderColor,
        contentPadding = 14.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    layer.layerState == LayerState.RECORDING -> StudioColors.AccentRed
                                    isArmed -> layer.accent
                                    layer.layerState == LayerState.PLAYING -> StudioColors.AccentMint
                                    else -> StudioColors.PanelBorder
                                }
                            ),
                    )
                    Text(
                        text = layer.name,
                        color = if (layer.muted) StudioColors.TextMuted else StudioColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp,
                    )
                    val tapeTag = buildString {
                        if (layer.speedMode == 0) append("½× ")
                        if (layer.speedMode == 2) append("2× ")
                        if (layer.reverse) append("REV ")
                    }.trim()
                    val barsLabel = when {
                        layer.layerState == LayerState.RECORDING -> "REC"
                        layer.recordedBars > 0 -> "${layer.recordedBars}B" + if (tapeTag.isNotEmpty()) " · $tapeTag" else ""
                        isArmed && defaultBars == 0 -> "FREE"
                        isArmed -> "${defaultBars}B"
                        else -> "EMPTY"
                    }
                    Text(
                        text = barsLabel,
                        color = if (tapeTag.isNotEmpty()) StudioColors.AccentViolet
                        else if (layer.layerState == LayerState.RECORDING) StudioColors.AccentRed else StudioColors.TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (layer.layerState == LayerState.PLAYING || layer.layerState == LayerState.STOPPED) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (layer.layerState == LayerState.PLAYING) StudioColors.AccentMint.copy(alpha = 0.2f)
                                    else StudioColors.Panel
                                )
                                .border(
                                    1.dp,
                                    if (layer.layerState == LayerState.PLAYING) StudioColors.AccentMint else StudioColors.PanelBorder,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { onTogglePlay() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (layer.layerState == LayerState.PLAYING) "▶ ON" else "❚❚ OFF",
                                color = if (layer.layerState == LayerState.PLAYING) StudioColors.AccentMint else StudioColors.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }

                    val hasFx = layer.fx.hasActiveFx()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (hasFx) StudioColors.AccentCyan.copy(alpha = 0.22f) else StudioColors.Panel)
                            .border(1.dp, if (hasFx) StudioColors.AccentCyan else StudioColors.PanelBorder, RoundedCornerShape(8.dp))
                            .clickable { onOpenFx() }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "FX",
                            color = if (hasFx) StudioColors.AccentCyan else StudioColors.TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onToggleExpand() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(if (expanded) "▴" else "▾", color = StudioColors.TextMuted, fontSize = 14.sp)
                    }
                }
            }

            WaveformCanvas(
                peaks = if (layer.layerState == LayerState.EMPTY) emptyList() else layer.peaks,
                accent = if (layer.layerState == LayerState.RECORDING) StudioColors.AccentRed else layer.accent,
                playhead = if (layer.layerState == LayerState.PLAYING || layer.layerState == LayerState.RECORDING) loopProgress else null,
                emptyHint = if (isArmed) "Noodle & tap ✦ CAPTURE · or press ◉ RECORD" else "Tap to arm this layer",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .combinedClickable(onClick = onSelectLayer, onLongClick = onClear),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("VOL", color = StudioColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = layer.gain,
                    onValueChange = onGainChange,
                    valueRange = 0f..1.4f,
                    modifier = Modifier.weight(1f).height(20.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = layer.accent,
                        activeTrackColor = layer.accent,
                        inactiveTrackColor = StudioColors.Panel,
                    ),
                )
                SlimLevelMeter(level = layer.peak, accent = layer.accent, modifier = Modifier.width(46.dp))
            }

            // Expanded Drawer: Tape FX (½× / 1× / 2× / REV), Micro-Timing Nudge, and M/S/MON/CLEAR
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    // Creative Tape Speed & Reverse Row
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioPill("½×", layer.speedMode == 0, StudioColors.AccentViolet, { onTapeMode(0, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("1×", layer.speedMode == 1, StudioColors.AccentCyan, { onTapeMode(1, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("2×", layer.speedMode == 2, StudioColors.AccentViolet, { onTapeMode(2, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("REV", layer.reverse, StudioColors.AccentAmber, { onTapeMode(layer.speedMode, !layer.reverse) }, Modifier.weight(1f))
                    }

                    // Micro-Timing Latency Nudge Row (fixes slight rush/drag non-destructively!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioPill("◀ -5ms", false, StudioColors.AccentCyan, { onNudgeDelta(-5f) }, Modifier.weight(1f))
                        Text(
                            text = "NUDGE %+dms".format(layer.nudgeMs.roundToInt()),
                            color = StudioColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                        StudioPill("+5ms ▶", false, StudioColors.AccentCyan, { onNudgeDelta(5f) }, Modifier.weight(1f))
                    }

                    // Mix Controls Row
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioPill("MUTE", layer.muted, StudioColors.AccentAmber, onMute, Modifier.weight(1f))
                        StudioPill("SOLO", layer.solo, StudioColors.AccentViolet, onSolo, Modifier.weight(1f))
                        StudioPill(
                            text = if (speakerGuard) "MON 🔒" else "MON",
                            selected = layer.monitor && !speakerGuard,
                            accent = StudioColors.AccentMint,
                            onClick = onMonitor,
                            modifier = Modifier.weight(1f),
                        )
                        StudioPill("CLEAR", false, StudioColors.AccentRed, onClear, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolStripButton(
    title: String,
    subtitle: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) accent.copy(alpha = 0.16f) else StudioColors.Charcoal)
            .border(1.dp, if (active) accent else StudioColors.PanelBorder, RoundedCornerShape(11.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = if (active) accent else StudioColors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
        )
        Text(
            text = subtitle,
            color = StudioColors.TextMuted,
            fontSize = 9.sp,
            maxLines = 1,
        )
    }
}
