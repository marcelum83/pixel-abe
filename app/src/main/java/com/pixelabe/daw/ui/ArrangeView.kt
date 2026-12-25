package com.pixelabe.daw.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.ArrangeClipUi
import com.pixelabe.daw.model.LayerState
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TrackUiState
import com.pixelabe.daw.ui.theme.StudioColors

private val BAR_WIDTH_DP: Dp = 26.dp

@Composable
fun ArrangeView(
    state: StudioUiState,
    onSyncFromJam: () -> Unit,
    onSetTotalBars: (Int) -> Unit,
    onSelectClip: (Long?) -> Unit,
    onAddClipAt: (Int, Int) -> Unit, // trackIdx, startBar
    onMoveClip: (Long, Int) -> Unit,
    onSplitClip: (Long) -> Unit,
    onDuplicateClip: (Long) -> Unit,
    onResizeClip: (Long, Int) -> Unit,
    onTrimClipStart: (Long) -> Unit,
    onDeleteClip: (Long) -> Unit,
    onPlayArrange: () -> Unit,
    onStopArrange: () -> Unit,
    onOpenTrackFx: (Int) -> Unit,
    onExportMixdown: () -> Unit,
    onExportStems: () -> Unit,
) {
    val totalBars = state.arrangeTotalBars.coerceAtLeast(16)
    val timelineScroll = rememberScrollState()
    val selectedClip = state.arrangeClips.firstOrNull { it.id == state.selectedClipId }

    // Show all recorded audio layers + visible jam layers + Drums & Synth
    val activeTracks = state.tracks.filter { tr ->
        !tr.isAudioLayer || tr.index < state.selectedLayerCount || tr.layerState != LayerState.EMPTY
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Top Arrange Toolbar: Song Length + Auto-Build from JAM + Export
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(16, 32, 48, 64).forEach { bars ->
                    StudioPill(
                        text = "${bars}B",
                        selected = totalBars == bars,
                        accent = StudioColors.AccentCyan,
                        onClick = { onSetTotalBars(bars) },
                    )
                }
            }
            StudioPill(
                text = "↻ FROM JAM",
                selected = false,
                accent = StudioColors.AccentMint,
                onClick = onSyncFromJam,
            )
        }

        // 2. Non-Destructive Multi-Track Bar-Grid Timeline
        StudioCard(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = 8.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Timeline Header & Scrollable Lanes
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Track Label Column
                    Column(
                        modifier = Modifier
                            .width(84.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier.height(24.dp).fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = "SONG",
                                color = StudioColors.AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                        activeTracks.forEach { tr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioColors.Obsidian)
                                    .border(1.dp, tr.accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable { onOpenTrackFx(tr.index) }
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr.name.replace("GUITAR LOOP ", "GTR ").replace(" / LAYER ", " "),
                                        color = StudioColors.TextPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (tr.fx.hasActiveFx()) "FX ●" else "FX",
                                        color = if (tr.fx.hasActiveFx()) StudioColors.AccentCyan else StudioColors.TextMuted,
                                        fontSize = 9.sp,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // Right Scrollable Bar-Grid Canvas
                    val gridWidth = BAR_WIDTH_DP * totalBars
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(timelineScroll),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(gridWidth)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            // Bar Ruler (1, 5, 9, 13, 17, 21, 25...)
                            Box(
                                modifier = Modifier
                                    .width(gridWidth)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(StudioColors.Obsidian),
                            ) {
                                for (b in 0 until totalBars step 4) {
                                    Text(
                                        text = "${b + 1}",
                                        color = StudioColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .offset(x = BAR_WIDTH_DP * b + 4.dp)
                                            .align(Alignment.CenterStart),
                                    )
                                }
                            }

                            // Track Lanes with Non-Destructive Snippet Blocks
                            activeTracks.forEach { tr ->
                                val laneClips = state.arrangeClips.filter { it.trackIdx == tr.index }
                                ArrangeTrackLane(
                                    track = tr,
                                    totalBars = totalBars,
                                    gridWidth = gridWidth,
                                    clips = laneClips,
                                    selectedClipId = state.selectedClipId,
                                    onSelectClip = onSelectClip,
                                    onAddClipAtBar = { bar -> onAddClipAt(tr.index, bar) },
                                )
                            }
                        }

                        // Live Playhead Line across entire timeline
                        if (state.arrangeMode && state.playing) {
                            val pxDp = gridWidth * state.arrangeProgress.coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .offset(x = pxDp)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Color.White),
                            )
                        }
                    }
                }
            }
        }

        // 3. Non-Destructive Clip Editing Dock (when a snippet is selected)
        if (selectedClip != null) {
            val tr = state.tracks.getOrNull(selectedClip.trackIdx)
            StudioCard(borderColor = tr?.accent ?: StudioColors.AccentCyan, contentPadding = 10.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${tr?.name ?: "CLIP"} · BAR ${selectedClip.startBar + 1}–${selectedClip.startBar + selectedClip.lengthBars} (TRIM +${selectedClip.trimStartBars}B)",
                            color = tr?.accent ?: StudioColors.AccentCyan,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "NON-DESTRUCTIVE",
                            color = StudioColors.TextMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        StudioPill("◀ MV", false, StudioColors.AccentCyan, { onMoveClip(selectedClip.id, -1) }, Modifier.weight(1f))
                        StudioPill("MV ▶", false, StudioColors.AccentCyan, { onMoveClip(selectedClip.id, 1) }, Modifier.weight(1f))
                        StudioPill("✂ SPLIT", false, StudioColors.AccentAmber, { onSplitClip(selectedClip.id) }, Modifier.weight(1.1f))
                        StudioPill("⧉ DUP", false, StudioColors.AccentMint, { onDuplicateClip(selectedClip.id) }, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        StudioPill("− LEN", false, StudioColors.AccentViolet, { onResizeClip(selectedClip.id, -1) }, Modifier.weight(1f))
                        StudioPill("+ LEN", false, StudioColors.AccentViolet, { onResizeClip(selectedClip.id, 1) }, Modifier.weight(1f))
                        StudioPill("OFFSET", false, StudioColors.AccentCyan, { onTrimClipStart(selectedClip.id) }, Modifier.weight(1f))
                        StudioPill("✕ DEL", false, StudioColors.AccentRed, { onDeleteClip(selectedClip.id) }, Modifier.weight(1f))
                    }
                }
            }
        } else {
            Text(
                text = "Tap any block to Split, Move, Trim or Duplicate · Tap empty bar to drop a clip (original JAM loops stay untouched)",
                color = StudioColors.TextMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // 4. Bottom Song Transport & Export Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = if (state.arrangeMode && state.playing) onStopArrange else onPlayArrange,
                modifier = Modifier.weight(1.3f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.arrangeMode && state.playing) StudioColors.AccentAmber else StudioColors.AccentMint,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(
                    text = if (state.arrangeMode && state.playing) "■ STOP SONG" else "▶ PLAY SONG",
                    color = StudioColors.Obsidian,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                )
            }
            Button(
                onClick = onExportMixdown,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentCyan),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("MIX WAV", color = StudioColors.Obsidian, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
            Button(
                onClick = onExportStems,
                modifier = Modifier.weight(0.95f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentViolet),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("STEMS", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun ArrangeTrackLane(
    track: TrackUiState,
    totalBars: Int,
    gridWidth: Dp,
    clips: List<ArrangeClipUi>,
    selectedClipId: Long?,
    onSelectClip: (Long?) -> Unit,
    onAddClipAtBar: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .width(gridWidth)
            .height(50.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.Obsidian),
    ) {
        // Vertical 4-bar grid lines + clickable empty 4-bar drop zones
        Row(modifier = Modifier.matchParentSize()) {
            for (b in 0 until totalBars step 4) {
                Box(
                    modifier = Modifier
                        .width(BAR_WIDTH_DP * 4)
                        .fillMaxHeight()
                        .border(0.5.dp, StudioColors.PanelBorder.copy(alpha = 0.35f))
                        .clickable { onAddClipAtBar(b) },
                )
            }
        }

        // Render Non-Destructive Clips on top
        clips.forEach { clip ->
            val isSelected = clip.id == selectedClipId
            val xOff = BAR_WIDTH_DP * clip.startBar
            val wDp = (BAR_WIDTH_DP * clip.lengthBars).coerceAtLeast(BAR_WIDTH_DP)
            Box(
                modifier = Modifier
                    .offset(x = xOff)
                    .width(wDp)
                    .fillMaxHeight()
                    .padding(vertical = 3.dp, horizontal = 1.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(track.accent.copy(alpha = if (isSelected) 0.48f else 0.26f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) Color.White else track.accent,
                        shape = RoundedCornerShape(7.dp),
                    )
                    .clickable { onSelectClip(if (isSelected) null else clip.id) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                // Miniature waveform inside clip
                if (track.peaks.isNotEmpty()) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val mid = size.height * 0.5f
                        val step = size.width / track.peaks.size.coerceAtLeast(1)
                        track.peaks.forEachIndexed { idx, pk ->
                            val x = idx * step + step * 0.5f
                            val h = (pk.coerceIn(0f, 1f) * size.height * 0.42f).coerceAtLeast(1f)
                            drawLine(
                                color = track.accent.copy(alpha = 0.85f),
                                start = Offset(x, mid - h),
                                end = Offset(x, mid + h),
                                strokeWidth = 1.5f,
                            )
                        }
                    }
                }
                Text(
                    text = "${clip.lengthBars}B",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
    }
}
