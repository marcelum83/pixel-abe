package com.pixelabe.daw.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixelabe.daw.model.FollowActionOption
import com.pixelabe.daw.model.FollowSceneUi
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.ui.theme.StudioColors

/**
 * Ableton Live-Style Follow Actions & Generative Scene Sequencer:
 * Configure Scenes A..D (which layers play in each scene, repeat N times,
 * then jump to Next / Prev / First / Random A-D / Other Random / Stop!).
 */
@Composable
fun FollowView(
    state: StudioUiState,
    onToggleFollow: () -> Unit,
    onLaunchScene: (Int) -> Unit,
    onUpdateScene: (FollowSceneUi) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.Charcoal)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Ableton Follow Actions", color = StudioColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                val cur = state.followScenes.getOrNull(state.activeScene)
                Text(
                    text = if (state.followEnabled && cur != null) {
                        "${cur.name} · Pass ${state.scenePassCount + 1}/${cur.repeatCount} · Then ${cur.nextAction.label}"
                    } else {
                        "Play Scene A 4× → Scene B → Random A–D automatically"
                    },
                    color = if (state.followEnabled) StudioColors.AccentMint else StudioColors.TextMuted,
                    fontSize = 11.sp,
                )
            }
            StudioPill(if (state.followEnabled) "Active" else "Off", state.followEnabled, StudioColors.AccentMint, onToggleFollow)
        }

        val trackLabels = listOf(
            0 to "Gtr 1",
            1 to "Gtr 2",
            2 to "Bass 3",
            3 to "Vox 4",
            4 to "Lyr 5",
            5 to "Lyr 6",
            6 to "Drums",
            7 to "Synth",
        )

        state.followScenes.forEach { scene ->
            val isCurrent = state.followEnabled && state.activeScene == scene.sceneIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Charcoal),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(142.dp)
                        .background(if (isCurrent) StudioColors.AccentRed else StudioColors.TrackRing),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable { onLaunchScene(scene.sceneIndex) },
                        ) {
                            Text(
                                text = scene.name,
                                color = if (isCurrent) StudioColors.AccentRed else StudioColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (isCurrent) {
                                Text(
                                    text = "PLAYING ${state.scenePassCount + 1}/${scene.repeatCount}",
                                    color = StudioColors.AccentMint,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Text("Tap to launch", color = StudioColors.TextMuted, fontSize = 10.sp)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(1, 2, 4, 8).forEach { rep ->
                                StudioPill("${rep}×", scene.repeatCount == rep, StudioColors.TextPrimary, { onUpdateScene(scene.copy(repeatCount = rep)) })
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        trackLabels.forEach { (bit, lbl) ->
                            val active = (scene.trackMask and (1 shl bit)) != 0
                            val trAccent = state.tracks.getOrNull(bit)?.accent ?: StudioColors.AccentRed
                            StudioPill(lbl, active, trAccent, {
                                onUpdateScene(scene.copy(trackMask = scene.trackMask xor (1 shl bit)))
                            })
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        FollowActionOption.entries.forEach { act ->
                            StudioPill(act.label, scene.nextAction == act, StudioColors.AccentAmber, {
                                onUpdateScene(scene.copy(nextAction = act))
                            })
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
