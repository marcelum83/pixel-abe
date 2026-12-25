package com.pixelabe.daw.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.SCENE_NAMES
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.ui.theme.StudioColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongView(
    state: StudioUiState,
    onAddSongBlock: (Int) -> Unit,
    onCycleBlockBars: (Long) -> Unit,
    onRemoveBlock: (Long) -> Unit,
    onPlaySong: () -> Unit,
    onRecordLinearOverdub: () -> Unit,
    onClearLinear: () -> Unit,
    onLinearGain: (Float) -> Unit,
    onOpenLinearFx: () -> Unit,
    onProjectNameChange: (String) -> Unit,
    onSaveProject: () -> Unit,
    onLoadProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExportMixdown: () -> Unit,
    onExportStems: () -> Unit,
) {
    val totalBars = state.songBlocks.sumOf { it.bars }
    val totalSec = if (state.bpm > 0f) (totalBars * 4f * 60f / state.bpm).toInt() else 0
    val sceneColors = listOf(
        Color(0xFFFF5A5F),
        Color(0xFFFFB020),
        Color(0xFF1EE3A8),
        Color(0xFF28C8FF),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Scene-Blocks Arrangement Timeline
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "SONG ARRANGEMENT · SCENE BLOCKS",
                        color = StudioColors.AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        text = "$totalBars BARS · ${totalSec / 60}:${"%02d".format(totalSec % 60)}",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Horizontal scrollable arrangement blocks
                if (state.songBlocks.isEmpty()) {
                    Text(
                        text = "Tap + A / B / C / D below to build your song timeline.",
                        color = StudioColors.TextMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.songBlocks.forEachIndexed { idx, blk ->
                            val c = sceneColors[blk.scene.coerceIn(0, 3)]
                            val isPlayingThis = state.songMode && state.playing && state.currentSongBlock == idx
                            Column(
                                modifier = Modifier
                                    .width((58 + blk.bars * 6).coerceAtMost(112).dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isPlayingThis) c else c.copy(alpha = 0.22f))
                                    .border(
                                        width = if (isPlayingThis) 2.dp else 1.dp,
                                        color = if (isPlayingThis) Color.White else c,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .combinedClickable(
                                        onClick = { onCycleBlockBars(blk.id) },
                                        onLongClick = { onRemoveBlock(blk.id) },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "SCN ${SCENE_NAMES[blk.scene]}",
                                    color = if (isPlayingThis) StudioColors.Obsidian else StudioColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = "${blk.bars} BARS",
                                    color = if (isPlayingThis) StudioColors.Obsidian else c,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Tap block to change length (2/4/8B) · Long-press to remove",
                        color = StudioColors.TextMuted,
                        fontSize = 10.sp,
                    )
                }

                // Quick "+ Scene" Add Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SCENE_NAMES.forEachIndexed { scIdx, letter ->
                        StudioPill(
                            text = "+ $letter",
                            selected = false,
                            accent = sceneColors[scIdx],
                            onClick = { onAddSongBlock(scIdx) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Play Song / Record Continuous Linear Overdub Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onPlaySong,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.songMode && state.playing) StudioColors.AccentMint else StudioColors.AccentCyan,
                        ),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = if (state.songMode && state.playing) "▶ PLAYING SONG" else "▶ PLAY SONG",
                            color = StudioColors.Obsidian,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Button(
                        onClick = onRecordLinearOverdub,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioColors.AccentRed,
                        ),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = if (state.linearState == ClipState.RECORDING) "■ RECORDING..." else "● REC OVERDUB",
                            color = StudioColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }

        // Linear Song Overdub Track Card (Track 6)
        val linTrack = state.tracks[6]
        StudioCard(
            borderColor = if (state.linearState == ClipState.RECORDING) StudioColors.AccentRed else StudioColors.PanelBorder,
            contentPadding = 12.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "LINEAR SONG OVERDUB (GUITAR / VOCAL)",
                        color = linTrack.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioPill("FX", linTrack.fx.hasActiveFx(), StudioColors.AccentCyan, onOpenLinearFx)
                        StudioPill("CLEAR", false, StudioColors.AccentRed, onClearLinear)
                    }
                }

                WaveformCanvas(
                    peaks = if (state.linearState == ClipState.EMPTY) emptyList() else state.linearPeaks,
                    accent = if (state.linearState == ClipState.RECORDING) StudioColors.AccentRed else linTrack.accent,
                    playhead = if (state.songMode && state.playing) state.songProgress else null,
                    emptyHint = "Press ● REC OVERDUB above to record full-song solo / vocal",
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("VOL", color = StudioColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Slider(
                        value = linTrack.gain,
                        onValueChange = onLinearGain,
                        valueRange = 0f..1.4f,
                        modifier = Modifier.weight(1f).height(22.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = linTrack.accent,
                            activeTrackColor = linTrack.accent,
                            inactiveTrackColor = StudioColors.Panel,
                        ),
                    )
                    SlimLevelMeter(level = linTrack.peak, accent = linTrack.accent, modifier = Modifier.width(48.dp))
                }
            }
        }

        // Export Mixdown & Stems Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "EXPORT AUDIO (MUSIC / PIXELABE)",
                    color = StudioColors.AccentMint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onExportMixdown,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentMint),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 11.dp),
                    ) {
                        Text(
                            text = "EXPORT MIX WAV",
                            color = StudioColors.Obsidian,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    Button(
                        onClick = onExportStems,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioColors.AccentViolet),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 11.dp),
                    ) {
                        Text(
                            text = "EXPORT STEMS",
                            color = StudioColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }

        // Projects Save / Load Card
        StudioCard(contentPadding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "PROJECTS",
                    color = StudioColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                )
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
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text("SAVE", color = StudioColors.Obsidian, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }

                if (state.savedProjects.isEmpty()) {
                    Text(
                        text = "No saved sessions yet.",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                    )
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
                                Text(
                                    text = proj.name,
                                    color = StudioColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = proj.updatedLabel,
                                    color = StudioColors.TextMuted,
                                    fontSize = 10.sp,
                                )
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
