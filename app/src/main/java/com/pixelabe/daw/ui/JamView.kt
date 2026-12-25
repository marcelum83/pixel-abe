package com.pixelabe.daw.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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

/**
 * Ableton Note-inspired ultra-clean JAM Screen:
 * Pure OLED black background, razor-thin live loop ribbon, borderless matte musical layers,
 * minimal custom faders, and crisp tactile bottom transport.
 */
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
    onOpenClipEdit: (Int) -> Unit,
    onOpenOverlay: (JamOverlay) -> Unit,
    onHeroRecord: () -> Unit,
    onTogglePlay: () -> Unit,
    onStopAll: () -> Unit,
) {
    var expandedLayer by remember { mutableStateOf<Int?>(null) }
    val activeAccent = state.tracks.getOrNull(state.activeLayerIndex)?.accent ?: StudioColors.AccentRed

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Razor-Thin Live Loop Ribbon + Calm Loop Length Strip
        LoopProgressRibbon(
            progress = if (state.playing) state.loopProgress else 0f,
            bars = state.loopBars,
            accent = activeAccent,
            isRecording = state.recordingLayer >= 0,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Subtle Loop Length Selector (4 · 8 · 16 · 32 · Free)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioColors.Charcoal)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(4 to "4", 8 to "8", 16 to "16", 32 to "32", 0 to "Free").forEach { (bars, lbl) ->
                    val selected = if (bars == 0) state.freeLength else (!state.freeLength && state.loopBars == bars)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) StudioColors.Panel else Color.Transparent)
                            .clickable { onSelectLoopBars(bars) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = if (bars == 0) lbl else "${lbl}B",
                            color = if (selected) StudioColors.TextPrimary else StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }

            // Right: Beat LCD + Capture + Undo
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val bpb = state.timeSig.beatsPerBar.coerceAtLeast(1)
                val lcdText = when {
                    state.isCountIn && state.countInBeat > bpb -> "W ${(state.countInBeat + bpb - 1) / bpb}B"
                    state.isCountIn -> "-${state.countInBeat}"
                    state.playing -> "${state.bar + 1}.${state.beat + 1}"
                    else -> "1.1"
                }
                Text(
                    text = lcdText,
                    color = when {
                        state.isCountIn -> StudioColors.AccentAmber
                        state.recordingLayer >= 0 -> StudioColors.AccentRed
                        state.playing -> StudioColors.TextPrimary
                        else -> StudioColors.TextMuted
                    },
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                StudioPill(
                    text = "Capture",
                    selected = state.captureReady,
                    accent = StudioColors.AccentMint,
                    onClick = onCaptureRetrospective,
                )
                StudioPill(
                    text = "Undo",
                    selected = state.canUndo,
                    accent = StudioColors.TextPrimary,
                    onClick = { if (state.canUndo) onUndoRecording() },
                )
            }
        }

        // 2. Clean Borderless Matte Musical Layer Stack
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            state.tracks.take(state.selectedLayerCount).forEach { layer ->
                MinimalLayerCard(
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
                    onOpenClipEdit = { onOpenClipEdit(layer.index) },
                )
            }

            // Quiet "+ Add Layer" flat matte button
            if (state.selectedLayerCount < 6) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioColors.Charcoal)
                        .clickable { onAddLayer() }
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "+  Add Layer",
                        color = StudioColors.TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Subtle active instrument badges
            if (state.drums.enabled || state.synth.enabled) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.drums.enabled) {
                        StudioPill("● ${state.drums.activeKit.label} Drums", false, StudioColors.AccentRed, { onOpenOverlay(JamOverlay.DRUMS_SYNTH) }, Modifier.weight(1f))
                    }
                    if (state.synth.enabled) {
                        StudioPill("● Poly Synth", false, StudioColors.AccentViolet, { onOpenOverlay(JamOverlay.DRUMS_SYNTH) }, Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // 3. Hairline Tool Bar (Groove · Drums · FX · Tuner · Save · Dub/New)
        HorizontalDivider(color = StudioColors.PanelBorder, thickness = 0.5.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MinimalNavText(
                label = if (state.metronomeEnabled) state.clickStyle.label.take(9) else "Groove",
                active = state.metronomeEnabled,
                accent = StudioColors.AccentAmber,
                onClick = { onOpenOverlay(JamOverlay.GROOVE) },
            )
            MinimalNavText(
                label = "Drums",
                active = state.drums.enabled || state.synth.enabled,
                accent = StudioColors.AccentRed,
                onClick = { onOpenOverlay(JamOverlay.DRUMS_SYNTH) },
            )
            val fxOn = state.tracks.getOrNull(state.activeLayerIndex)?.fx?.hasActiveFx() == true
            MinimalNavText(
                label = "FX",
                active = fxOn,
                accent = activeAccent,
                onClick = { onOpenLayerFx(state.activeLayerIndex) },
            )
            MinimalNavText(
                label = if (state.followEnabled) "Scn ${"ABCD"[state.activeScene.coerceIn(0, 3)]}" else "Follow",
                active = state.followEnabled,
                accent = StudioColors.AccentMint,
                onClick = { onOpenOverlay(JamOverlay.FOLLOW) },
            )
            MinimalNavText(
                label = "Tuner",
                active = false,
                accent = StudioColors.AccentMint,
                onClick = { onOpenOverlay(JamOverlay.TUNER) },
            )
            MinimalNavText(
                label = "Save",
                active = false,
                accent = StudioColors.TextPrimary,
                onClick = { onOpenOverlay(JamOverlay.PROJECTS) },
            )
        }

        // 4. Clean Ableton Note Matte Bottom Transport
        val isRecActive = state.recordingLayer >= 0
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1.45f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isRecActive) StudioColors.AccentAmber else StudioColors.AccentRed)
                    .clickable { onHeroRecord() },
                contentAlignment = Alignment.Center,
            ) {
                val bpb = state.timeSig.beatsPerBar.coerceAtLeast(1)
                Text(
                    text = when {
                        state.isCountIn && state.countInBeat > bpb -> "Wait · ${(state.countInBeat + bpb - 1) / bpb}B → Bar 1"
                        state.isCountIn -> "Drop In  -${state.countInBeat}"
                        isRecActive && state.freeLength -> "■ Close Loop"
                        isRecActive -> "■ Stop Rec"
                        else -> "●  Record"
                    },
                    color = if (isRecActive) StudioColors.Obsidian else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (state.playing) StudioColors.TextPrimary else StudioColors.Panel)
                    .clickable { onTogglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (state.playing) "❚❚  Pause" else "▶  Play",
                    color = if (state.playing) StudioColors.Obsidian else StudioColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Panel)
                    .clickable { onStopAll() },
                contentAlignment = Alignment.Center,
            ) {
                Text("■", color = StudioColors.TextPrimary, fontSize = 15.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinimalLayerCard(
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
    onOpenClipEdit: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioColors.Charcoal)
            .clickable { onSelectLayer() },
    ) {
        // Quiet 3dp left track accent bar (bright when armed/recording, subtle otherwise)
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (expanded) 238.dp else 132.dp)
                .background(
                    when {
                        layer.layerState == LayerState.RECORDING -> StudioColors.AccentRed
                        isArmed -> layer.accent
                        else -> layer.accent.copy(alpha = 0.35f)
                    }
                ),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Clean Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = layer.name.lowercase().replaceFirstChar { it.uppercase() }
                            .replace("loop", "Loop").replace("layer", "Layer"),
                        color = if (layer.muted) StudioColors.TextMuted else StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val tapeTag = buildString {
                        if (layer.speedMode == 0) append("½× ")
                        if (layer.speedMode == 2) append("2× ")
                        if (layer.reverse) append("REV ")
                    }.trim()
                    val meta = when {
                        layer.layerState == LayerState.COUNT_IN -> "Queued · Bar 1"
                        layer.layerState == LayerState.RECORDING -> "Recording"
                        layer.recordedBars > 0 -> "${layer.recordedBars} bars" + if (tapeTag.isNotEmpty()) " · $tapeTag" else ""
                        isArmed && defaultBars == 0 -> "Free"
                        isArmed -> "$defaultBars bars"
                        else -> ""
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            color = if (layer.layerState == LayerState.RECORDING) StudioColors.AccentRed else StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (layer.layerState == LayerState.PLAYING || layer.layerState == LayerState.STOPPED) {
                        Text(
                            text = if (layer.layerState == LayerState.PLAYING) "▶" else "❚❚",
                            color = if (layer.layerState == LayerState.PLAYING) StudioColors.AccentMint else StudioColors.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable { onTogglePlay() }.padding(horizontal = 4.dp),
                        )
                        Text(
                            text = "Edit",
                            color = if (layer.clipStartFrac > 0.01f || layer.clipEndFrac < 0.99f) layer.accent else StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(StudioColors.Panel)
                                .clickable { onOpenClipEdit() }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = "FX",
                        color = if (layer.fx.hasActiveFx()) layer.accent else StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(StudioColors.Panel)
                            .clickable { onOpenFx() }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                    Text(
                        text = if (expanded) "▴" else "⋯",
                        color = StudioColors.TextMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.clickable { onToggleExpand() }.padding(horizontal = 4.dp),
                    )
                }
            }

            // Crisp Pure-Black Waveform Box
            WaveformCanvas(
                peaks = if (layer.layerState == LayerState.EMPTY) emptyList() else layer.peaks,
                accent = if (layer.layerState == LayerState.RECORDING) StudioColors.AccentRed else layer.accent,
                playhead = if (layer.layerState == LayerState.PLAYING || layer.layerState == LayerState.RECORDING) loopProgress else null,
                emptyHint = if (isArmed) "Play & tap Capture · or press ● Record" else "Tap to select",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .combinedClickable(onClick = onSelectLayer, onLongClick = onClear),
            )

            // Ultra-Slim Minimal Horizontal Volume Bar (replaces bulky Android slider!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MinimalFader(
                    label = "",
                    valueText = "",
                    value = layer.gain,
                    range = 0f..1.4f,
                    accent = layer.accent,
                    onValueChange = onGainChange,
                    modifier = Modifier.weight(1f),
                )
                SlimLevelMeter(level = layer.peak, accent = layer.accent, modifier = Modifier.width(38.dp))
            }

            // Collapsible Drawer: Tape FX + Nudge + M/S/MON/Clear
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        StudioPill("½×", layer.speedMode == 0, layer.accent, { onTapeMode(0, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("1×", layer.speedMode == 1, StudioColors.TextPrimary, { onTapeMode(1, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("2×", layer.speedMode == 2, layer.accent, { onTapeMode(2, layer.reverse) }, Modifier.weight(1f))
                        StudioPill("Rev", layer.reverse, StudioColors.AccentAmber, { onTapeMode(layer.speedMode, !layer.reverse) }, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioPill("−5ms", false, StudioColors.TextPrimary, { onNudgeDelta(-5f) }, Modifier.weight(1f))
                        Text(
                            text = "%+dms".format(layer.nudgeMs.roundToInt()),
                            color = StudioColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        StudioPill("+5ms", false, StudioColors.TextPrimary, { onNudgeDelta(5f) }, Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        StudioPill("Mute", layer.muted, StudioColors.AccentAmber, onMute, Modifier.weight(1f))
                        StudioPill("Solo", layer.solo, StudioColors.AccentViolet, onSolo, Modifier.weight(1f))
                        StudioPill(
                            text = if (speakerGuard) "Mon 🔒" else "Mon",
                            selected = layer.monitor && !speakerGuard,
                            accent = StudioColors.AccentMint,
                            onClick = onMonitor,
                            modifier = Modifier.weight(1f),
                        )
                        StudioPill("Clear", false, StudioColors.AccentRed, onClear, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalNavText(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            color = if (active) StudioColors.TextPrimary else StudioColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
        Box(
            modifier = Modifier
                .size(width = 14.dp, height = 2.dp)
                .clip(CircleShape)
                .background(if (active) accent else Color.Transparent),
        )
    }
}
