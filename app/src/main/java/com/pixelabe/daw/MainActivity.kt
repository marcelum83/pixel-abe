package com.pixelabe.daw

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pixelabe.daw.audio.NativeEngine
import com.pixelabe.daw.audio.OtaUpdater
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.ui.StudioScreen
import com.pixelabe.daw.ui.theme.PixelAbeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val engine = NativeEngine()
    private lateinit var otaUpdater: OtaUpdater
    private val uiState = MutableStateFlow(StudioUiState())
    private val tapTimes = ArrayDeque<Long>()

    private val micPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            bootAudioEngine()
        } else {
            uiState.update { it.copy(statusMessage = "Microphone permission required for recording") }
            bootAudioEngine() // still allow playback/metronome
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        otaUpdater = OtaUpdater(this)
        uiState.update { it.copy(otaServerHost = otaUpdater.getServerHost()) }
        lifecycleScope.launch {
            val found = otaUpdater.discoverLanServer()
            if (found != null) {
                uiState.update { it.copy(otaServerHost = found, otaStatus = "Auto-found: $found") }
            }
        }

        refreshDevices()
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            bootAudioEngine()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        // 30fps lock-free telemetry & waveform peak poll
        lifecycleScope.launch {
            while (isActive) {
                pollEngineTelemetry()
                delay(33L)
            }
        }

        setContent {
            PixelAbeTheme {
                val state by uiState.collectAsState()
                StudioScreen(
                    state = state,
                    onTogglePlay = {
                        engine.nativeSetPlaying(!state.playing)
                    },
                    onStopAll = {
                        engine.nativeStopTransport()
                        uiState.update { it.copy(statusMessage = "Transport stopped") }
                    },
                    onBpmDelta = { delta ->
                        val next = (state.bpm + delta).coerceIn(40f, 220f)
                        engine.nativeSetBpm(next)
                        uiState.update { it.copy(bpm = next) }
                    },
                    onTapTempo = ::handleTapTempo,
                    onCycleLoopBars = {
                        val nextBars = when (state.loopBars) {
                            1 -> 2
                            2 -> 4
                            4 -> 8
                            else -> 1
                        }
                        engine.nativeSetLoopBars(nextBars)
                        uiState.update { it.copy(loopBars = nextBars, statusMessage = "Loop length: $nextBars bars") }
                    },
                    onToggleMetronome = {
                        val next = !state.metronomeEnabled
                        engine.nativeSetMetronome(next)
                        uiState.update { it.copy(metronomeEnabled = next) }
                    },
                    onToggleTrackCount = {
                        val next = if (state.visibleTrackCount == 4) 8 else 4
                        uiState.update { it.copy(visibleTrackCount = next) }
                    },
                    onTapClip = { track, scene ->
                        engine.nativeTapClip(track, scene)
                    },
                    onClearClip = { track, scene ->
                        engine.nativeClearClip(track, scene)
                        uiState.update { it.copy(statusMessage = "Cleared T${track + 1} · Scene ${scene + 1}") }
                    },
                    onLaunchScene = { scene ->
                        engine.nativeLaunchScene(scene)
                        uiState.update { it.copy(statusMessage = "Launched Scene ${scene + 1}") }
                    },
                    onTrackGain = { track, gain ->
                        engine.nativeSetTrackGain(track, gain)
                        uiState.update { s ->
                            s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(gain = gain) else it })
                        }
                    },
                    onTrackMute = { track ->
                        val next = !state.tracks[track].muted
                        engine.nativeSetTrackMute(track, next)
                        uiState.update { s ->
                            s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(muted = next) else it })
                        }
                    },
                    onTrackSolo = { track ->
                        val next = !state.tracks[track].solo
                        engine.nativeSetTrackSolo(track, next)
                        uiState.update { s ->
                            s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(solo = next) else it })
                        }
                    },
                    onTrackMonitor = { track ->
                        if (state.speakerGuardActive) {
                            uiState.update { it.copy(statusMessage = "Plug in headphones or USB-C interface for live monitor") }
                        } else {
                            val next = !state.tracks[track].monitor
                            engine.nativeSetTrackMonitor(track, next)
                            uiState.update { s ->
                                s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(monitor = next) else it })
                            }
                        }
                    },
                    onSelectInput = { devId ->
                        uiState.update { it.copy(selectedInputId = devId) }
                        bootAudioEngine()
                    },
                    onSelectOutput = { devId ->
                        uiState.update { it.copy(selectedOutputId = devId) }
                        bootAudioEngine()
                    },
                    onSelectChannelMode = { mode ->
                        uiState.update { it.copy(inputChannelMode = mode) }
                        bootAudioEngine()
                    },
                    onLatencyCompChange = { ms ->
                        engine.nativeSetLatencyCompMs(ms)
                        uiState.update { it.copy(latencyCompMs = ms) }
                    },
                    onInputGainChange = { gain ->
                        engine.nativeSetInputGain(gain)
                        uiState.update { it.copy(inputGain = gain) }
                    },
                    onRefreshDevices = ::refreshDevices,
                    onExportWav = ::exportMixdown,
                    onOtaHostChange = { host ->
                        otaUpdater.saveServerHost(host)
                        uiState.update { it.copy(otaServerHost = host) }
                    },
                    onCheckOtaUpdate = ::runOtaUpdateCheck,
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        engine.nativeStop()
    }

    private fun refreshDevices() {
        val inputs = engine.enumerateInputDevices(this)
        val outputs = engine.enumerateOutputDevices(this)
        uiState.update { it.copy(inputDevices = inputs, outputDevices = outputs) }
    }

    private fun bootAudioEngine() {
        val s = uiState.value
        val (ok, isSpeaker) = engine.startWithRouting(
            context = this,
            inputDeviceId = s.selectedInputId,
            outputDeviceId = s.selectedOutputId,
            channelMode = s.inputChannelMode,
        )
        engine.nativeSetBpm(s.bpm)
        engine.nativeSetLoopBars(s.loopBars)
        engine.nativeSetMetronome(s.metronomeEnabled)
        engine.nativeSetLatencyCompMs(s.latencyCompMs)
        engine.nativeSetInputGain(s.inputGain)
        uiState.update {
            it.copy(
                engineRunning = ok,
                speakerGuardActive = isSpeaker,
                statusMessage = if (ok) {
                    if (isSpeaker) "AAudio ready · Tap empty slot to record (long-press clears)"
                    else "AAudio Pro ready · Headphones/USB-C detected (Live MON unlocked)"
                } else {
                    "Audio engine failed to start"
                },
            )
        }
    }

    private fun handleTapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2200L) {
            tapTimes.clear()
        }
        tapTimes.addLast(now)
        while (tapTimes.size > 6) tapTimes.removeFirst()
        if (tapTimes.size >= 2) {
            val avgMs = (tapTimes.last() - tapTimes.first()).toFloat() / (tapTimes.size - 1)
            if (avgMs > 200f) {
                val bpm = (60000f / avgMs).coerceIn(40f, 220f)
                engine.nativeSetBpm(bpm)
                uiState.update { it.copy(bpm = bpm, statusMessage = "Tap Tempo: ${bpm.toInt()} BPM") }
            }
        }
    }

    private fun runOtaUpdateCheck() {
        val host = uiState.value.otaServerHost.trim()
        uiState.update { it.copy(otaBusy = true, otaStatus = "Checking $host...") }
        lifecycleScope.launch {
            val check = otaUpdater.checkForUpdate(host)
            check.fold(
                onFailure = { err ->
                    uiState.update {
                        it.copy(otaBusy = false, otaStatus = "Unreachable: ${err.message}")
                    }
                },
                onSuccess = { (hasNewer, info) ->
                    if (!hasNewer) {
                        uiState.update {
                            it.copy(
                                otaBusy = false,
                                otaStatus = "Up to date (${info.version} · ${info.buildDate})",
                            )
                        }
                    } else {
                        uiState.update {
                            it.copy(otaStatus = "Downloading ${info.version} (0%)...")
                        }
                        val dl = otaUpdater.downloadAndInstall(info, host) { pct ->
                            uiState.update { it.copy(otaStatus = "Downloading ${info.version} ($pct%)...") }
                        }
                        dl.fold(
                            onSuccess = { msg ->
                                uiState.update { it.copy(otaBusy = false, otaStatus = msg) }
                            },
                            onFailure = { err ->
                                uiState.update { it.copy(otaBusy = false, otaStatus = "DL err: ${err.message}") }
                            },
                        )
                    }
                },
            )
        }
    }

    private fun exportMixdown() {
        val bars = uiState.value.loopBars
        uiState.update { it.copy(statusMessage = "Exporting ${bars}-bar stereo WAV...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.exportMixdownToMusic(this@MainActivity, bars)
            uiState.update {
                it.copy(
                    statusMessage = res.fold(
                        onSuccess = { path -> "Exported: $path" },
                        onFailure = { err -> "Export failed: ${err.message}" },
                    )
                )
            }
        }
    }

    private fun pollEngineTelemetry() {
        val raw = engine.nativePollTelemetry()
        if (raw.size < 55) return

        uiState.update { prev ->
            val updatedTracks = prev.tracks.mapIndexed { tIdx, tr ->
                val peak = raw[15 + tIdx]
                val updatedClips = tr.clips.mapIndexed { sIdx, clip ->
                    val code = raw[23 + tIdx * 4 + sIdx].toInt()
                    val newState = ClipState.fromCode(code)
                    val shouldRefreshPeaks =
                        newState == ClipState.RECORDING ||
                            (newState != clip.state && newState != ClipState.EMPTY)
                    val peaks = when {
                        newState == ClipState.EMPTY -> emptyList()
                        shouldRefreshPeaks -> engine.nativeGetClipPeaks(tIdx, sIdx).toList()
                        else -> clip.peaks
                    }
                    clip.copy(state = newState, peaks = peaks)
                }
                tr.copy(peak = peak, clips = updatedClips)
            }

            prev.copy(
                engineRunning = raw[0] > 0.5f,
                playing = raw[1] > 0.5f,
                isCountIn = raw[2] > 0.5f,
                countInBeat = raw[3].toInt(),
                bar = raw[4].toInt(),
                beat = raw[5].toInt(),
                loopProgress = raw[6],
                bpm = raw[7],
                loopBars = raw[8].toInt(),
                sampleRate = raw[9].toInt(),
                framesPerBurst = raw[10].toInt(),
                estimatedLatencyMs = raw[11],
                inputPeak = raw[12],
                masterPeakL = raw[13],
                masterPeakR = raw[14],
                tracks = updatedTracks,
            )
        }
    }
}
