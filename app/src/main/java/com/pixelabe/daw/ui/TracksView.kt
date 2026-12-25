package com.pixelabe.daw.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.PlayInstrument
import com.pixelabe.daw.model.SCENE_NAMES
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TrackUiState
import com.pixelabe.daw.ui.theme.StudioColors

@Composable
fun TracksView(
    state: StudioUiState,
    onSelectScene: (Int) -> Unit,
    onTapClip: (Int, Int) -> Unit,
    onClearClip: (Int, Int) -> Unit,
    onTrackGain: (Int, Float) -> Unit,
    onTrackMute: (Int) -> Unit,
    onTrackSolo: (Int) -> Unit,
    onTrackMonitor: (Int) -> Unit,
    onOpenTrackFx: (Int) -> Unit,
    onToggleDrums: () -> Unit,
    onToggleSynth: () -> Unit,
    onOpenInstrument: (PlayInstrument) -> Unit,
) {
    var expandedTrack by remember { mutableStateOf<Int?>(null) }
    val scene = state.activeScene

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Clean Scene Switcher Strip (A | B | C | D)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioColors.Charcoal)
                .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(12.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SCENE_NAMES.forEachIndexed { idx, letter ->
                val selected = idx == scene
                val hasAudio = state.tracks.take(4).any { it.clips[idx].state != ClipState.EMPTY }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) StudioColors.AccentCyan else StudioColors.Obsidian)
                        .clickable { onSelectScene(idx) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "SCENE $letter",
                            color = if (selected) StudioColors.Obsidian else StudioColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                        )
                        if (hasAudio) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) StudioColors.Obsidian else StudioColors.AccentMint),
                            )
                        }
                    }
                }
            }
        }

        // 4 Spacious Horizontal Audio Loop Track Cards
        state.tracks.take(4).forEach { track ->
            AudioTrackCard(
                track = track,
                scene = scene,
                loopProgress = state.loopProgress,
                expanded = expandedTrack == track.index,
                speakerGuard = state.speakerGuardActive,
                onToggleExpand = {
                    expandedTrack = if (expandedTrack == track.index) null else track.index
                },
                onTapClip = { onTapClip(track.index, scene) },
                onClearClip = { onClearClip(track.index, scene) },
                onGainChange = { onTrackGain(track.index, it) },
                onMute = { onTrackMute(track.index) },
                onSolo = { onTrackSolo(track.index) },
                onMonitor = { onTrackMonitor(track.index) },
                onOpenFx = { onOpenTrackFx(track.index) },
            )
        }

        // Clean Instrument Strip Cards (808 Drums & Poly Synth)
        val drumTrack = state.tracks[4]
        val drumStepActive = List(16) { st -> state.drums.patterns[scene].any { pad -> pad[st] } }
        InstrumentStripCard(
            track = drumTrack,
            enabled = state.drums.enabled,
            stepHighlights = drumStepActive,
            currentStep = if (state.playing && state.drums.enabled) state.step16 else -1,
            onToggleEnabled = onToggleDrums,
            onGainChange = { onTrackGain(4, it) },
            onOpenInstrument = { onOpenInstrument(PlayInstrument.DRUMS) },
            onOpenFx = { onOpenTrackFx(4) },
        )

        val synthTrack = state.tracks[5]
        val synthStepActive = state.synth.seqNotes[scene].map { it >= 0 }
        InstrumentStripCard(
            track = synthTrack,
            enabled = state.synth.enabled,
            stepHighlights = synthStepActive,
            currentStep = if (state.playing && state.synth.enabled) state.step16 else -1,
            onToggleEnabled = onToggleSynth,
            onGainChange = { onTrackGain(5, it) },
            onOpenInstrument = { onOpenInstrument(PlayInstrument.SYNTH) },
            onOpenFx = { onOpenTrackFx(5) },
        )

        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioTrackCard(
    track: TrackUiState,
    scene: Int,
    loopProgress: Float,
    expanded: Boolean,
    speakerGuard: Boolean,
    onToggleExpand: () -> Unit,
    onTapClip: () -> Unit,
    onClearClip: () -> Unit,
    onGainChange: (Float) -> Unit,
    onMute: () -> Unit,
    onSolo: () -> Unit,
    onMonitor: () -> Unit,
    onOpenFx: () -> Unit,
) {
    val clip = track.clips[scene]
    val border = when (clip.state) {
        ClipState.RECORDING -> StudioColors.AccentRed
        ClipState.COUNT_IN, ClipState.QUEUED_PLAY -> StudioColors.AccentAmber
        ClipState.PLAYING -> track.accent.copy(alpha = 0.75f)
        else -> StudioColors.PanelBorder
    }

    StudioCard(borderColor = border, contentPadding = 10.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top Row: Track Name + Status Badge + FX pill + Expand Drawer chevron
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(track.accent),
                    )
                    Text(
                        text = track.name,
                        color = if (track.muted) StudioColors.TextMuted else StudioColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                    )
                    Text(
                        text = track.subtitle,
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                    )
                    if (track.muted) BadgeTag("M", StudioColors.AccentAmber)
                    if (track.solo) BadgeTag("S", StudioColors.AccentViolet)
                    if (track.monitor && !speakerGuard) BadgeTag("MON", StudioColors.AccentMint)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val hasFx = track.fx.hasActiveFx()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (hasFx) StudioColors.AccentCyan.copy(alpha = 0.2f) else StudioColors.Panel)
                            .border(
                                1.dp,
                                if (hasFx) StudioColors.AccentCyan else StudioColors.PanelBorder,
                                RoundedCornerShape(7.dp),
                            )
                            .clickable { onOpenFx() }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "FX",
                            color = if (hasFx) StudioColors.AccentCyan else StudioColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = if (expanded) "▴" else "▾",
                        color = StudioColors.TextMuted,
                        fontSize = 14.sp,
                    )
                }
            }

            // Middle Row: Big Waveform Viewport + Hardware Circle Transport Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WaveformCanvas(
                    peaks = if (clip.state == ClipState.EMPTY) emptyList() else clip.peaks,
                    accent = if (clip.state == ClipState.RECORDING) StudioColors.AccentRed else track.accent,
                    playhead = if (clip.state == ClipState.PLAYING || clip.state == ClipState.RECORDING) loopProgress else null,
                    emptyHint = "Tap ● to record · Hold to clear",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .combinedClickable(onClick = onTapClip, onLongClick = onClearClip),
                )

                // Large Circular Record/Play Hardware Button
                val btnBg = when (clip.state) {
                    ClipState.EMPTY -> StudioColors.AccentRed.copy(alpha = 0.20f)
                    ClipState.COUNT_IN -> StudioColors.AccentAmber
                    ClipState.RECORDING -> StudioColors.AccentRed
                    ClipState.QUEUED_PLAY -> StudioColors.AccentAmber
                    ClipState.PLAYING -> StudioColors.AccentMint
                    ClipState.STOPPED -> StudioColors.Panel
                }
                val btnBorder = when (clip.state) {
                    ClipState.EMPTY -> StudioColors.AccentRed
                    ClipState.PLAYING -> StudioColors.AccentMint
                    else -> btnBg
                }
                val glyph = when (clip.state) {
                    ClipState.EMPTY -> "●"
                    ClipState.COUNT_IN -> "…"
                    ClipState.RECORDING -> "■"
                    ClipState.QUEUED_PLAY -> "▶"
                    ClipState.PLAYING -> "❚❚"
                    ClipState.STOPPED -> "▶"
                }
                val glyphColor = when (clip.state) {
                    ClipState.EMPTY -> StudioColors.AccentRed
                    ClipState.COUNT_IN, ClipState.QUEUED_PLAY, ClipState.PLAYING -> StudioColors.Obsidian
                    else -> StudioColors.TextPrimary
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(btnBg)
                        .border(1.5.dp, btnBorder, CircleShape)
                        .combinedClickable(onClick = onTapClip, onLongClick = onClearClip),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = glyph,
                        color = glyphColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            }

            // Slim Volume Slider + Subtle Peak Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "VOL",
                    color = StudioColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Slider(
                    value = track.gain,
                    onValueChange = onGainChange,
                    valueRange = 0f..1.4f,
                    modifier = Modifier.weight(1f).height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = track.accent,
                        activeTrackColor = track.accent,
                        inactiveTrackColor = StudioColors.Panel,
                    ),
                )
                SlimLevelMeter(
                    level = track.peak,
                    accent = track.accent,
                    modifier = Modifier.width(48.dp),
                )
            }

            // Collapsible Clean Controls Drawer (M / S / MON / CLEAR / FX) — hidden by default!
            AnimatedVisibility(visible = expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioPill(
                        text = "MUTE",
                        selected = track.muted,
                        accent = StudioColors.AccentAmber,
                        onClick = onMute,
                        modifier = Modifier.weight(1f),
                    )
                    StudioPill(
                        text = "SOLO",
                        selected = track.solo,
                        accent = StudioColors.AccentViolet,
                        onClick = onSolo,
                        modifier = Modifier.weight(1f),
                    )
                    StudioPill(
                        text = if (speakerGuard) "MON 🔒" else "MON",
                        selected = track.monitor && !speakerGuard,
                        accent = StudioColors.AccentMint,
                        onClick = onMonitor,
                        modifier = Modifier.weight(1f),
                    )
                    StudioPill(
                        text = "CLEAR",
                        selected = false,
                        accent = StudioColors.AccentRed,
                        onClick = onClearClip,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun InstrumentStripCard(
    track: TrackUiState,
    enabled: Boolean,
    stepHighlights: List<Boolean>,
    currentStep: Int,
    onToggleEnabled: () -> Unit,
    onGainChange: (Float) -> Unit,
    onOpenInstrument: () -> Unit,
    onOpenFx: () -> Unit,
) {
    StudioCard(
        borderColor = if (enabled) track.accent.copy(alpha = 0.65f) else StudioColors.PanelBorder,
        contentPadding = 10.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenInstrument() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 18.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(track.accent),
                    )
                    Text(
                        text = track.name,
                        color = StudioColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "${track.subtitle} · Tap to play ▸",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill(
                        text = "FX",
                        selected = track.fx.hasActiveFx(),
                        accent = StudioColors.AccentCyan,
                        onClick = onOpenFx,
                    )
                    StudioPill(
                        text = if (enabled) "ON" else "OFF",
                        selected = enabled,
                        accent = track.accent,
                        onClick = onToggleEnabled,
                    )
                }
            }

            // Crisp 16-step mini pattern LED bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clickable { onOpenInstrument() },
            ) {
                val gap = 3.dp.toPx()
                val cellW = (size.width - gap * 15f) / 16f
                for (i in 0 until 16) {
                    val x = i * (cellW + gap)
                    val isCur = i == currentStep
                    val active = stepHighlights.getOrElse(i) { false }
                    val c = when {
                        isCur -> Color.White
                        active && enabled -> track.accent
                        active -> track.accent.copy(alpha = 0.35f)
                        i % 4 == 0 -> StudioColors.Panel
                        else -> StudioColors.Obsidian
                    }
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(x, 0f),
                        size = Size(cellW, size.height),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("VOL", color = StudioColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = track.gain,
                    onValueChange = onGainChange,
                    valueRange = 0f..1.4f,
                    modifier = Modifier.weight(1f).height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = track.accent,
                        activeTrackColor = track.accent,
                        inactiveTrackColor = StudioColors.Panel,
                    ),
                )
                SlimLevelMeter(level = track.peak, accent = track.accent, modifier = Modifier.width(48.dp))
            }
        }
    }
}

@Composable
private fun BadgeTag(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            color = StudioColors.Obsidian,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
        )
    }
}
