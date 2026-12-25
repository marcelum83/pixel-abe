package com.pixelabe.daw

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pixelabe.daw.audio.NativeEngine
import com.pixelabe.daw.audio.OtaUpdater
import com.pixelabe.daw.audio.ProjectStore
import com.pixelabe.daw.model.ClipState
import com.pixelabe.daw.model.DRUM_PAD_NAMES
import com.pixelabe.daw.model.FxRackUiState
import com.pixelabe.daw.model.SCENE_NAMES
import com.pixelabe.daw.model.SongBlockUi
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
    private lateinit var projectStore: ProjectStore
    private val uiState = MutableStateFlow(StudioUiState())
    private val tapTimes = ArrayDeque<Long>()
    private var pendingWavPad: Int = 0
    private var nextBlockId: Long = 10L

    private val micPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            uiState.update { it.copy(statusMessage = "Microphone permission required for recording") }
        }
        bootAudioEngine()
    }

    private val wavPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val pad = pendingWavPad
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.importDrumPadWavFromUri(this@MainActivity, pad, uri)
            uiState.update { s ->
                res.fold(
                    onSuccess = { label ->
                        val updatedNames = s.drums.customSampleNames.toMutableList()
                        updatedNames[pad] = label
                        s.copy(
                            drums = s.drums.copy(customSampleNames = updatedNames),
                            statusMessage = "Loaded \"$label\" onto ${DRUM_PAD_NAMES[pad]} pad",
                        )
                    },
                    onFailure = { err ->
                        s.copy(statusMessage = "WAV import failed: ${err.message}")
                    },
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        otaUpdater = OtaUpdater(this)
        projectStore = ProjectStore(this)
        uiState.update {
            it.copy(
                otaServerHost = otaUpdater.getServerHost(),
                savedProjects = projectStore.listProjects(),
            )
        }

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
                    onSelectTab = { tab -> uiState.update { it.copy(currentTab = tab) } },
                    onSelectScene = { sc ->
                        engine.nativeLaunchScene(sc)
                        uiState.update {
                            it.copy(
                                activeScene = sc,
                                statusMessage = "Active Scene ${SCENE_NAMES[sc]}",
                            )
                        }
                    },
                    onTogglePlay = { engine.nativeSetPlaying(!state.playing) },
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
                    onTapClip = { track, scene ->
                        engine.nativeTapClip(track, scene)
                    },
                    onClearClip = { track, scene ->
                        engine.nativeClearClip(track, scene)
                        uiState.update {
                            it.copy(statusMessage = "Cleared ${state.tracks[track].name} · Scene ${SCENE_NAMES[scene]}")
                        }
                    },
                    onTrackGain = { track, gain ->
                        engine.nativeSetTrackGain(track, gain)
                        uiState.update { s ->
                            s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(gain = gain) else it })
                        }
                    },
                    onTrackPan = { track, pan ->
                        engine.nativeSetTrackPan(track, pan)
                        uiState.update { s ->
                            s.copy(tracks = s.tracks.map { if (it.index == track) it.copy(pan = pan) else it })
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
                    onSelectFxTrack = { trIdx ->
                        uiState.update { it.copy(selectedFxTrack = trIdx) }
                    },
                    onFxParam = ::handleFxParam,
                    onResetFx = { trIdx ->
                        val clean = FxRackUiState()
                        ProjectStore.pushFxToEngine(engine, trIdx, clean)
                        uiState.update { s ->
                            s.copy(
                                tracks = s.tracks.map { if (it.index == trIdx) it.copy(fx = clean) else it },
                                statusMessage = "Reset FX on ${s.tracks[trIdx].name}",
                            )
                        }
                    },
                    // Play — Drums & Synth
                    onSelectInstrument = { inst -> uiState.update { it.copy(playInstrument = inst) } },
                    onToggleDrums = {
                        val next = !state.drums.enabled
                        engine.nativeSetDrumEnabled(next)
                        uiState.update {
                            it.copy(
                                drums = it.drums.copy(enabled = next),
                                statusMessage = if (next) "808 Drum Sequencer ON" else "808 Drum Sequencer OFF",
                            )
                        }
                    },
                    onTriggerDrumPad = { pad -> engine.nativeTriggerDrumPad(pad, 0.95f) },
                    onSelectDrumPad = { pad ->
                        uiState.update { it.copy(drums = it.drums.copy(selectedPad = pad)) }
                    },
                    onToggleDrumStep = { sc, pad, st ->
                        val cur = state.drums.patterns[sc][pad][st]
                        val next = !cur
                        engine.nativeSetDrumStep(sc, pad, st, next)
                        if (next && !state.drums.enabled) {
                            engine.nativeSetDrumEnabled(true)
                        }
                        uiState.update { s ->
                            val updated = s.drums.patterns.mapIndexed { sIdx, pads ->
                                if (sIdx != sc) pads
                                else pads.mapIndexed { pIdx, steps ->
                                    if (pIdx != pad) steps
                                    else steps.mapIndexed { stIdx, v -> if (stIdx == st) next else v }
                                }
                            }
                            s.copy(drums = s.drums.copy(enabled = if (next) true else s.drums.enabled, patterns = updated))
                        }
                    },
                    onClearDrumScene = { sc ->
                        engine.nativeClearDrumScene(sc)
                        uiState.update { s ->
                            val updated = s.drums.patterns.mapIndexed { sIdx, pads ->
                                if (sIdx != sc) pads else List(6) { List(16) { false } }
                            }
                            s.copy(
                                drums = s.drums.copy(patterns = updated),
                                statusMessage = "Cleared Drums Scene ${SCENE_NAMES[sc]}",
                            )
                        }
                    },
                    onImportDrumWav = { pad ->
                        pendingWavPad = pad
                        wavPickerLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*"))
                    },
                    onClearDrumSample = { pad ->
                        engine.nativeClearDrumPadSample(pad)
                        uiState.update { s ->
                            val names = s.drums.customSampleNames.toMutableList()
                            names[pad] = null
                            s.copy(
                                drums = s.drums.copy(customSampleNames = names),
                                statusMessage = "Restored 808 synth on ${DRUM_PAD_NAMES[pad]}",
                            )
                        }
                    },
                    onToggleSynth = {
                        val next = !state.synth.enabled
                        engine.nativeSetSynthEnabled(next)
                        uiState.update {
                            it.copy(
                                synth = it.synth.copy(enabled = next),
                                statusMessage = if (next) "Poly Synth Sequencer ON" else "Poly Synth Sequencer OFF",
                            )
                        }
                    },
                    onSynthParam = { pid, value ->
                        engine.nativeSetSynthParam(pid, value)
                        uiState.update { s ->
                            val syn = when (pid) {
                                0 -> s.synth.copy(waveMix = value)
                                1 -> s.synth.copy(cutoff = value)
                                2 -> s.synth.copy(decay = value)
                                3 -> s.synth.copy(drive = value)
                                else -> s.synth
                            }
                            s.copy(synth = syn)
                        }
                    },
                    onSynthScale = { scale ->
                        uiState.update { it.copy(synth = it.synth.copy(scale = scale)) }
                    },
                    onSynthOctaveDelta = { delta ->
                        uiState.update {
                            val nextRoot = (it.synth.rootMidi + delta).coerceIn(36, 72)
                            it.copy(synth = it.synth.copy(rootMidi = nextRoot))
                        }
                    },
                    onToggleSynthRecSeq = {
                        uiState.update { s ->
                            val next = !s.synth.recordToSeq
                            if (next && !s.synth.enabled) engine.nativeSetSynthEnabled(true)
                            s.copy(
                                synth = s.synth.copy(
                                    recordToSeq = next,
                                    enabled = if (next) true else s.synth.enabled,
                                ),
                                statusMessage = if (next) "Synth REC SEQ armed · play keys to record steps" else "Synth REC SEQ off",
                            )
                        }
                    },
                    onSynthNoteOn = { midi ->
                        engine.nativeSynthNoteOn(midi, 0.85f)
                        val s = uiState.value
                        if (s.synth.recordToSeq) {
                            val sc = s.activeScene
                            val st = s.step16.coerceIn(0, 15)
                            engine.nativeSetSynthSeqStep(sc, st, midi)
                            uiState.update { prev ->
                                val updatedSeq = prev.synth.seqNotes.mapIndexed { sIdx, steps ->
                                    if (sIdx != sc) steps
                                    else steps.mapIndexed { stIdx, v -> if (stIdx == st) midi else v }
                                }
                                prev.copy(synth = prev.synth.copy(seqNotes = updatedSeq))
                            }
                        }
                    },
                    onSynthNoteOff = { midi -> engine.nativeSynthNoteOff(midi) },
                    onClearSynthStep = { sc, st ->
                        engine.nativeSetSynthSeqStep(sc, st, -1)
                        uiState.update { s ->
                            val updatedSeq = s.synth.seqNotes.mapIndexed { sIdx, steps ->
                                if (sIdx != sc) steps
                                else steps.mapIndexed { stIdx, v -> if (stIdx == st) -1 else v }
                            }
                            s.copy(synth = s.synth.copy(seqNotes = updatedSeq))
                        }
                    },
                    onClearSynthScene = { sc ->
                        engine.nativeClearSynthScene(sc)
                        uiState.update { s ->
                            val updatedSeq = s.synth.seqNotes.mapIndexed { sIdx, steps ->
                                if (sIdx != sc) steps else List(16) { -1 }
                            }
                            s.copy(
                                synth = s.synth.copy(seqNotes = updatedSeq),
                                statusMessage = "Cleared Synth Scene ${SCENE_NAMES[sc]}",
                            )
                        }
                    },
                    // Song Arrangement, Linear Overdub, Projects, Export
                    onAddSongBlock = { sc ->
                        uiState.update { s ->
                            if (s.songBlocks.size >= 32) s
                            else {
                                val next = s.songBlocks + SongBlockUi(nextBlockId++, sc, s.loopBars)
                                engine.pushSongBlocks(next)
                                s.copy(songBlocks = next)
                            }
                        }
                    },
                    onCycleBlockBars = { id ->
                        uiState.update { s ->
                            val next = s.songBlocks.map { blk ->
                                if (blk.id != id) blk
                                else blk.copy(
                                    bars = when (blk.bars) {
                                        2 -> 4
                                        4 -> 8
                                        else -> 2
                                    }
                                )
                            }
                            engine.pushSongBlocks(next)
                            s.copy(songBlocks = next)
                        }
                    },
                    onRemoveBlock = { id ->
                        uiState.update { s ->
                            val next = s.songBlocks.filterNot { it.id == id }
                            engine.pushSongBlocks(next)
                            s.copy(songBlocks = next)
                        }
                    },
                    onPlaySong = {
                        engine.pushSongBlocks(state.songBlocks)
                        engine.nativeStartSong(false)
                        uiState.update { it.copy(statusMessage = "Playing Song Arrangement") }
                    },
                    onRecordLinearOverdub = {
                        engine.pushSongBlocks(state.songBlocks)
                        engine.nativeStartSong(true)
                        uiState.update { it.copy(statusMessage = "Song Overdub armed · 4-beat count-in") }
                    },
                    onClearLinear = {
                        engine.nativeClearLinear()
                        uiState.update {
                            it.copy(
                                linearState = ClipState.EMPTY,
                                linearPeaks = emptyList(),
                                statusMessage = "Cleared linear song overdub",
                            )
                        }
                    },
                    onProjectNameChange = { name -> uiState.update { it.copy(projectName = name) } },
                    onSaveProject = ::saveCurrentProject,
                    onLoadProject = ::loadSavedProject,
                    onDeleteProject = { slug ->
                        projectStore.deleteProject(slug)
                        uiState.update {
                            it.copy(
                                savedProjects = projectStore.listProjects(),
                                statusMessage = "Deleted project",
                            )
                        }
                    },
                    onExportMixdown = ::exportMixdown,
                    onExportStems = ::exportStems,
                    // Audio I/O & OTA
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

    private fun handleFxParam(trackIdx: Int, paramId: Int, value: Float) {
        engine.nativeSetTrackFx(trackIdx, paramId, value)
        uiState.update { s ->
            s.copy(
                tracks = s.tracks.map { tr ->
                    if (tr.index != trackIdx) tr
                    else {
                        val fx = when (paramId) {
                            0 -> tr.fx.copy(eqLowDb = value)
                            1 -> tr.fx.copy(eqMidDb = value)
                            2 -> tr.fx.copy(eqHighDb = value)
                            3 -> tr.fx.copy(filterCutoff = value)
                            4 -> tr.fx.copy(filterReso = value)
                            5 -> tr.fx.copy(drive = value)
                            6 -> tr.fx.copy(comp = value)
                            7 -> tr.fx.copy(delayMix = value)
                            8 -> tr.fx.copy(delayFeedback = value)
                            9 -> tr.fx.copy(delayDiv = value.toInt())
                            10 -> tr.fx.copy(reverbMix = value)
                            11 -> tr.fx.copy(reverbSize = value)
                            else -> tr.fx
                        }
                        tr.copy(fx = fx)
                    }
                }
            )
        }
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
        engine.pushSongBlocks(s.songBlocks)

        uiState.update {
            it.copy(
                engineRunning = ok,
                speakerGuardActive = isSpeaker,
                statusMessage = if (ok) {
                    if (isSpeaker) "AAudio Pro ready · Tap ● on any track to record"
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

    private fun saveCurrentProject() {
        val snapshot = uiState.value
        uiState.update { it.copy(statusMessage = "Saving \"${snapshot.projectName}\"...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = projectStore.saveProject(snapshot, engine)
            val list = projectStore.listProjects()
            uiState.update {
                it.copy(
                    savedProjects = list,
                    statusMessage = res.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> "Save failed: ${err.message}" },
                    ),
                )
            }
        }
    }

    private fun loadSavedProject(slug: String) {
        val current = uiState.value
        uiState.update { it.copy(statusMessage = "Loading session...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = projectStore.loadProject(slug, current, engine)
            uiState.update { prev ->
                res.fold(
                    onSuccess = { loaded -> loaded },
                    onFailure = { err -> prev.copy(statusMessage = "Load failed: ${err.message}") },
                )
            }
        }
    }

    private fun exportMixdown() {
        val s = uiState.value
        val useSong = s.songBlocks.isNotEmpty()
        uiState.update { it.copy(statusMessage = "Rendering stereo mixdown WAV...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.exportMixdownToMusic(this@MainActivity, useSong, s.loopBars, s.projectName)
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

    private fun exportStems() {
        val s = uiState.value
        val useSong = s.songBlocks.isNotEmpty()
        val names = s.tracks.map { it.name }
        uiState.update { it.copy(statusMessage = "Rendering individual track stems...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.exportStemsToMusic(this@MainActivity, names, useSong, s.loopBars, s.projectName)
            uiState.update {
                it.copy(
                    statusMessage = res.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> "Stem export failed: ${err.message}" },
                    )
                )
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
                    uiState.update { it.copy(otaBusy = false, otaStatus = "Unreachable: ${err.message}") }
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
                        uiState.update { it.copy(otaStatus = "Downloading ${info.version} (0%)...") }
                        val dl = otaUpdater.downloadAndInstall(info, host) { pct ->
                            uiState.update { it.copy(otaStatus = "Downloading ${info.version} ($pct%)...") }
                        }
                        dl.fold(
                            onSuccess = { msg -> uiState.update { it.copy(otaBusy = false, otaStatus = msg) } },
                            onFailure = { err -> uiState.update { it.copy(otaBusy = false, otaStatus = "DL err: ${err.message}") } },
                        )
                    }
                },
            )
        }
    }

    private fun pollEngineTelemetry() {
        val raw = engine.nativePollTelemetry()
        // 21 header + 7 track peaks + 16 audio clip states = 44 floats
        if (raw.size < 44) return

        uiState.update { prev ->
            val updatedTracks = prev.tracks.mapIndexed { tIdx, tr ->
                val peak = raw[21 + tIdx]
                if (tIdx < 4) {
                    val updatedClips = tr.clips.mapIndexed { sIdx, clip ->
                        val code = raw[28 + tIdx * 4 + sIdx].toInt()
                        val newState = ClipState.fromCode(code)
                        val shouldRefreshPeaks =
                            newState == ClipState.RECORDING ||
                                (newState != clip.state && newState != ClipState.EMPTY) ||
                                (newState != ClipState.EMPTY && clip.peaks.isEmpty())
                        val peaks = when {
                            newState == ClipState.EMPTY -> emptyList()
                            shouldRefreshPeaks -> engine.nativeGetClipPeaks(tIdx, sIdx).toList()
                            else -> clip.peaks
                        }
                        clip.copy(state = newState, peaks = peaks)
                    }
                    tr.copy(peak = peak, clips = updatedClips)
                } else {
                    tr.copy(peak = peak)
                }
            }

            val linState = ClipState.fromCode(raw[20].toInt())
            val linPeaks = when {
                linState == ClipState.EMPTY -> emptyList()
                linState == ClipState.RECORDING || linState != prev.linearState || prev.linearPeaks.isEmpty() ->
                    engine.nativeGetLinearPeaks().toList()
                else -> prev.linearPeaks
            }

            prev.copy(
                engineRunning = raw[0] > 0.5f,
                playing = raw[1] > 0.5f,
                isCountIn = raw[2] > 0.5f,
                countInBeat = raw[3].toInt(),
                bar = raw[4].toInt(),
                beat = raw[5].toInt(),
                step16 = raw[6].toInt(),
                loopProgress = raw[7],
                bpm = raw[8],
                loopBars = raw[9].toInt(),
                sampleRate = raw[10].toInt(),
                framesPerBurst = raw[11].toInt(),
                estimatedLatencyMs = raw[12],
                inputPeak = raw[13],
                masterPeakL = raw[14],
                masterPeakR = raw[15],
                activeScene = raw[16].toInt().coerceIn(0, 3),
                songMode = raw[17] > 0.5f,
                currentSongBlock = raw[18].toInt(),
                songProgress = raw[19],
                linearState = linState,
                linearPeaks = linPeaks,
                tracks = updatedTracks,
            )
        }
    }
}
