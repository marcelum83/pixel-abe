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
import com.pixelabe.daw.model.AbeDrumKit
import com.pixelabe.daw.model.ArrangeClipUi
import com.pixelabe.daw.model.DRUM_PAD_NAMES
import com.pixelabe.daw.model.FxRackUiState
import com.pixelabe.daw.model.JamOverlay
import com.pixelabe.daw.model.LayerState
import com.pixelabe.daw.model.StudioMode
import com.pixelabe.daw.model.StudioUiState
import com.pixelabe.daw.model.TunerUiState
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
    private var nextClipId: Long = 100L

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
                            statusMessage = "Loaded \"$label\" onto ${DRUM_PAD_NAMES[pad]}",
                        )
                    },
                    onFailure = { err -> s.copy(statusMessage = "WAV import failed: ${err.message}") },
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
                customPresets = projectStore.loadCustomPresets(),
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

        // 30fps lock-free telemetry, peaks, and live chromatic tuner poll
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
                    onSelectMode = { mode ->
                        if (mode == StudioMode.ARRANGE) {
                            if (uiState.value.arrangeClips.isEmpty()) syncArrangeFromJam()
                            uiState.update {
                                it.copy(
                                    mode = StudioMode.ARRANGE,
                                    statusMessage = "ARRANGE · Non-destructive timeline (original JAM loops stay safe)",
                                )
                            }
                        } else {
                            engine.nativeExitArrange()
                            uiState.update {
                                it.copy(
                                    mode = StudioMode.JAM,
                                    statusMessage = "JAM · Noodle & hit ✦ CAPTURE or ◉ RECORD",
                                )
                            }
                        }
                    },
                    onSetOverlay = { ov -> uiState.update { it.copy(activeOverlay = ov) } },
                    // JAM Auto-Looping, Retrospective CAPTURE, Tape FX & Micro-Nudge
                    onSelectLoopBars = { bars ->
                        engine.nativeSetLoopBars(bars)
                        uiState.update {
                            it.copy(
                                freeLength = bars == 0,
                                loopBars = if (bars > 0) bars else it.loopBars,
                                statusMessage = if (bars == 0) "FREE length · tap ◉ again to close loop" else "Auto-loop length: $bars bars",
                            )
                        }
                    },
                    onToggleOverdubMode = {
                        uiState.update {
                            val next = !it.overdubMode
                            it.copy(
                                overdubMode = next,
                                statusMessage = if (next) "OVERDUB mode · stacks onto loop" else "REPLACE mode · fresh take (Undo kept)",
                            )
                        }
                    },
                    onUndoRecording = {
                        if (engine.nativeUndoLastRecording()) {
                            uiState.update { it.copy(statusMessage = "Undid last take") }
                        }
                    },
                    onCaptureRetrospective = {
                        val s = uiState.value
                        // If armed layer already has audio, auto-allocate next empty layer so nothing gets lost!
                        var targetLayer = s.activeLayerIndex
                        var nextCount = s.selectedLayerCount
                        if (s.tracks[targetLayer].layerState != LayerState.EMPTY) {
                            val emptyIdx = (0 until 6).firstOrNull { s.tracks[it].layerState == LayerState.EMPTY }
                            if (emptyIdx != null) {
                                targetLayer = emptyIdx
                                nextCount = maxOf(nextCount, emptyIdx + 1)
                            }
                        }
                        val bars = if (s.freeLength) 4 else s.loopBars.coerceAtMost(8)
                        val ok = engine.nativeCaptureRetrospective(targetLayer, bars)
                        uiState.update {
                            if (ok) {
                                it.copy(
                                    selectedLayerCount = nextCount,
                                    activeLayerIndex = targetLayer,
                                    statusMessage = "✦ CAPTURED last $bars bars onto ${it.tracks[targetLayer].name} (beat-aligned!)",
                                )
                            } else {
                                it.copy(statusMessage = "Press ▶ PLAY & noodle over the groove for at least 1 bar, then tap ✦ CAPTURE")
                            }
                        }
                    },
                    onSelectActiveLayer = { idx ->
                        uiState.update { it.copy(activeLayerIndex = idx, statusMessage = "Armed ${it.tracks[idx].name}") }
                    },
                    onToggleLayerPlay = { idx -> engine.nativeToggleLayerPlay(idx) },
                    onClearLayer = { idx ->
                        engine.nativeClearLayer(idx)
                        uiState.update { s ->
                            s.copy(
                                tracks = s.tracks.map {
                                    if (it.index == idx) it.copy(speedMode = 1, reverse = false, nudgeMs = 0f) else it
                                },
                                statusMessage = "Cleared ${s.tracks[idx].name} (tap UNDO to restore)",
                            )
                        }
                    },
                    onAddLayer = {
                        uiState.update { s ->
                            val nextCount = (s.selectedLayerCount + 1).coerceAtMost(6)
                            val newIdx = nextCount - 1
                            s.copy(
                                selectedLayerCount = nextCount,
                                activeLayerIndex = newIdx,
                                statusMessage = "Added & armed ${s.tracks[newIdx].name}",
                            )
                        }
                    },
                    onLayerTapeMode = { idx, spMode, rev ->
                        engine.nativeSetLayerTapeMode(idx, spMode, rev)
                        uiState.update { s ->
                            s.copy(
                                tracks = s.tracks.map { if (it.index == idx) it.copy(speedMode = spMode, reverse = rev) else it },
                                statusMessage = "${s.tracks[idx].name}: ${when (spMode) { 0 -> "½× Half-Speed"; 2 -> "2× Double"; else -> "1×" }}${if (rev) " · REVERSE" else ""}",
                            )
                        }
                    },
                    onLayerNudgeDelta = { idx, deltaMs ->
                        val nextMs = (state.tracks[idx].nudgeMs + deltaMs).coerceIn(-80f, 80f)
                        engine.nativeSetLayerNudgeMs(idx, nextMs)
                        uiState.update { s ->
                            s.copy(
                                tracks = s.tracks.map { if (it.index == idx) it.copy(nudgeMs = nextMs) else it },
                                statusMessage = "${s.tracks[idx].name} timing nudge: %+.0f ms".format(nextMs),
                            )
                        }
                    },
                    onHeroRecord = {
                        val s = uiState.value
                        val target = if (s.recordingLayer >= 0) s.recordingLayer else s.activeLayerIndex
                        engine.nativeRecordLayer(target, s.overdubMode)
                    },
                    onTogglePlay = { engine.nativeSetPlaying(!state.playing) },
                    onStopAll = {
                        engine.nativeStopTransport()
                        uiState.update { it.copy(statusMessage = "Stopped") }
                    },
                    // Groove Metronome Instrument
                    onBpmDelta = { delta ->
                        val next = (state.bpm + delta).coerceIn(40f, 220f)
                        engine.nativeSetBpm(next)
                        uiState.update { it.copy(bpm = next, statusMessage = "Tempo: ${next.toInt()} BPM (pitch-preserving stretch active)") }
                    },
                    onTapTempo = ::handleTapTempo,
                    onSelectTimeSig = { ts ->
                        engine.nativeSetTimeSignature(ts.beatsPerBar)
                        uiState.update { it.copy(timeSig = ts, statusMessage = "Time signature: ${ts.label}") }
                    },
                    onSelectCountInBars = { bars ->
                        engine.nativeSetCountInBars(bars)
                        uiState.update { it.copy(countInBars = bars) }
                    },
                    onToggleMetronome = {
                        val next = !state.metronomeEnabled
                        engine.nativeSetMetronome(next)
                        uiState.update { it.copy(metronomeEnabled = next) }
                    },
                    onMetronomeVolume = { vol ->
                        engine.nativeSetMetronomeVolume(vol)
                        uiState.update { it.copy(metronomeVolume = vol) }
                    },
                    onSelectClickStyle = { style ->
                        engine.nativeSetClickStyle(style.code)
                        if (!state.metronomeEnabled) engine.nativeSetMetronome(true)
                        uiState.update { it.copy(clickStyle = style, metronomeEnabled = true, statusMessage = "Groove: ${style.label}") }
                    },
                    onToggleAccentBeat1 = {
                        val next = !state.accentBeat1
                        engine.nativeSetAccentFirstBeat(next)
                        uiState.update { it.copy(accentBeat1 = next) }
                    },
                    onSwingChange = { sw ->
                        engine.nativeSetSwing(sw)
                        uiState.update { it.copy(swing = sw) }
                    },
                    // Track Mix & Guitar FX
                    onTrackGain = { tr, g ->
                        engine.nativeSetTrackGain(tr, g)
                        uiState.update { s -> s.copy(tracks = s.tracks.map { if (it.index == tr) it.copy(gain = g) else it }) }
                    },
                    onTrackPan = { tr, p ->
                        engine.nativeSetTrackPan(tr, p)
                        uiState.update { s -> s.copy(tracks = s.tracks.map { if (it.index == tr) it.copy(pan = p) else it }) }
                    },
                    onTrackMute = { tr ->
                        val next = !state.tracks[tr].muted
                        engine.nativeSetTrackMute(tr, next)
                        uiState.update { s -> s.copy(tracks = s.tracks.map { if (it.index == tr) it.copy(muted = next) else it }) }
                    },
                    onTrackSolo = { tr ->
                        val next = !state.tracks[tr].solo
                        engine.nativeSetTrackSolo(tr, next)
                        uiState.update { s -> s.copy(tracks = s.tracks.map { if (it.index == tr) it.copy(solo = next) else it }) }
                    },
                    onTrackMonitor = { tr ->
                        if (state.speakerGuardActive) {
                            uiState.update { it.copy(statusMessage = "Plug in headphones or USB-C interface for live guitar monitor") }
                        } else {
                            val next = !state.tracks[tr].monitor
                            engine.nativeSetTrackMonitor(tr, next)
                            uiState.update { s -> s.copy(tracks = s.tracks.map { if (it.index == tr) it.copy(monitor = next) else it }) }
                        }
                    },
                    onSelectFxTrack = { tr -> uiState.update { it.copy(selectedFxTrack = tr) } },
                    onFxParam = ::handleFxParam,
                    onApplyPreset = { trIdx, preset ->
                        ProjectStore.pushFxToEngine(engine, trIdx, preset.fx)
                        uiState.update { s ->
                            s.copy(
                                tracks = s.tracks.map { if (it.index == trIdx) it.copy(fx = preset.fx) else it },
                                statusMessage = "Loaded \"${preset.name}\" on ${s.tracks[trIdx].name}",
                            )
                        }
                    },
                    onSaveCustomPreset = { name, trIdx ->
                        val fx = uiState.value.tracks[trIdx].fx
                        val updated = projectStore.saveCustomPreset(name, fx)
                        uiState.update { it.copy(customPresets = updated, statusMessage = "Saved FX preset \"$name\"") }
                    },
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
                    // ABE Drum Kits & Poly Synth
                    onSelectInstrument = { inst -> uiState.update { it.copy(playInstrument = inst) } },
                    onSelectAbeKit = ::loadAbeKit,
                    onToggleDrums = {
                        val next = !state.drums.enabled
                        engine.nativeSetDrumEnabled(next)
                        uiState.update { it.copy(drums = it.drums.copy(enabled = next)) }
                    },
                    onTriggerDrumPad = { pad -> engine.nativeTriggerDrumPad(pad, 0.95f) },
                    onSelectDrumPad = { pad -> uiState.update { it.copy(drums = it.drums.copy(selectedPad = pad)) } },
                    onToggleDrumStep = { pad, st ->
                        val next = !state.drums.patterns[pad][st]
                        engine.nativeSetDrumStep(pad, st, next)
                        if (next && !state.drums.enabled) engine.nativeSetDrumEnabled(true)
                        uiState.update { s ->
                            val updated = s.drums.patterns.mapIndexed { pIdx, steps ->
                                if (pIdx != pad) steps else steps.mapIndexed { sIdx, v -> if (sIdx == st) next else v }
                            }
                            s.copy(drums = s.drums.copy(enabled = if (next) true else s.drums.enabled, patterns = updated))
                        }
                    },
                    onClearDrums = {
                        engine.nativeClearDrums()
                        uiState.update { s -> s.copy(drums = s.drums.copy(patterns = List(6) { List(16) { false } })) }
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
                            s.copy(drums = s.drums.copy(customSampleNames = names))
                        }
                    },
                    onToggleSynth = {
                        val next = !state.synth.enabled
                        engine.nativeSetSynthEnabled(next)
                        uiState.update { it.copy(synth = it.synth.copy(enabled = next)) }
                    },
                    onSynthParam = { pid, v ->
                        engine.nativeSetSynthParam(pid, v)
                        uiState.update { s ->
                            val syn = when (pid) {
                                0 -> s.synth.copy(waveMix = v)
                                1 -> s.synth.copy(cutoff = v)
                                2 -> s.synth.copy(decay = v)
                                3 -> s.synth.copy(drive = v)
                                else -> s.synth
                            }
                            s.copy(synth = syn)
                        }
                    },
                    onSynthScale = { sc -> uiState.update { it.copy(synth = it.synth.copy(scale = sc)) } },
                    onSynthOctaveDelta = { d ->
                        uiState.update { it.copy(synth = it.synth.copy(rootMidi = (it.synth.rootMidi + d).coerceIn(36, 72))) }
                    },
                    onToggleSynthRecSeq = {
                        uiState.update { s ->
                            val next = !s.synth.recordToSeq
                            if (next && !s.synth.enabled) engine.nativeSetSynthEnabled(true)
                            s.copy(synth = s.synth.copy(recordToSeq = next, enabled = if (next) true else s.synth.enabled))
                        }
                    },
                    onSynthNoteOn = { midi ->
                        engine.nativeSynthNoteOn(midi, 0.85f)
                        val s = uiState.value
                        if (s.synth.recordToSeq) {
                            val st = s.step16.coerceIn(0, 15)
                            engine.nativeSetSynthSeqStep(st, midi)
                            uiState.update { prev ->
                                val seq = prev.synth.seqNotes.mapIndexed { idx, v -> if (idx == st) midi else v }
                                prev.copy(synth = prev.synth.copy(seqNotes = seq))
                            }
                        }
                    },
                    onSynthNoteOff = { midi -> engine.nativeSynthNoteOff(midi) },
                    onClearSynthStep = { st ->
                        engine.nativeSetSynthSeqStep(st, -1)
                        uiState.update { prev ->
                            val seq = prev.synth.seqNotes.mapIndexed { idx, v -> if (idx == st) -1 else v }
                            prev.copy(synth = prev.synth.copy(seqNotes = seq))
                        }
                    },
                    onClearSynth = {
                        engine.nativeClearSynth()
                        uiState.update { prev -> prev.copy(synth = prev.synth.copy(seqNotes = List(16) { -1 })) }
                    },
                    // Non-Destructive ARRANGE
                    onSyncFromJam = ::syncArrangeFromJam,
                    onSetArrangeTotalBars = { bars ->
                        uiState.update { s ->
                            engine.pushArrangeClips(s.arrangeClips, bars)
                            s.copy(arrangeTotalBars = bars)
                        }
                    },
                    onSelectClip = { id -> uiState.update { it.copy(selectedClipId = id) } },
                    onAddClipAt = { trackIdx, startBar ->
                        uiState.update { s ->
                            val srcBars = if (trackIdx < 6 && s.tracks[trackIdx].recordedBars > 0) s.tracks[trackIdx].recordedBars else s.loopBars.coerceAtLeast(4)
                            val clipLen = srcBars.coerceAtMost(s.arrangeTotalBars - startBar).coerceAtLeast(1)
                            val newClip = ArrangeClipUi(nextClipId++, trackIdx, startBar, 0, clipLen)
                            val next = s.arrangeClips + newClip
                            engine.pushArrangeClips(next, s.arrangeTotalBars)
                            s.copy(arrangeClips = next, selectedClipId = newClip.id)
                        }
                    },
                    onMoveClip = { id, delta ->
                        mutateArrangeClips { clips, total ->
                            clips.map { c -> if (c.id != id) c else c.copy(startBar = (c.startBar + delta).coerceIn(0, (total - c.lengthBars).coerceAtLeast(0))) }
                        }
                    },
                    onSplitClip = { id ->
                        uiState.update { s ->
                            val target = s.arrangeClips.firstOrNull { it.id == id } ?: return@update s
                            if (target.lengthBars < 2) return@update s.copy(statusMessage = "Clip must be at least 2 bars to split")
                            val leftLen = target.lengthBars / 2
                            val rightLen = target.lengthBars - leftLen
                            val left = target.copy(lengthBars = leftLen)
                            val right = target.copy(id = nextClipId++, startBar = target.startBar + leftLen, trimStartBars = target.trimStartBars + leftLen, lengthBars = rightLen)
                            val next = s.arrangeClips.flatMap { if (it.id == id) listOf(left, right) else listOf(it) }
                            engine.pushArrangeClips(next, s.arrangeTotalBars)
                            s.copy(arrangeClips = next, selectedClipId = right.id)
                        }
                    },
                    onDuplicateClip = { id ->
                        uiState.update { s ->
                            val target = s.arrangeClips.firstOrNull { it.id == id } ?: return@update s
                            val newStart = (target.startBar + target.lengthBars).coerceAtMost((s.arrangeTotalBars - 1).coerceAtLeast(0))
                            val newLen = target.lengthBars.coerceAtMost((s.arrangeTotalBars - newStart).coerceAtLeast(1))
                            val dup = target.copy(id = nextClipId++, startBar = newStart, lengthBars = newLen)
                            val next = s.arrangeClips + dup
                            engine.pushArrangeClips(next, s.arrangeTotalBars)
                            s.copy(arrangeClips = next, selectedClipId = dup.id)
                        }
                    },
                    onResizeClip = { id, delta ->
                        mutateArrangeClips { clips, total ->
                            clips.map { c -> if (c.id != id) c else c.copy(lengthBars = (c.lengthBars + delta).coerceIn(1, (total - c.startBar).coerceAtLeast(1))) }
                        }
                    },
                    onTrimClipStart = { id ->
                        mutateArrangeClips { clips, _ ->
                            clips.map { c ->
                                if (c.id != id) c
                                else {
                                    val srcMax = uiState.value.tracks.getOrNull(c.trackIdx)?.recordedBars?.coerceAtLeast(4) ?: 8
                                    c.copy(trimStartBars = (c.trimStartBars + 1) % srcMax)
                                }
                            }
                        }
                    },
                    onDeleteClip = { id ->
                        uiState.update { s ->
                            val next = s.arrangeClips.filterNot { it.id == id }
                            engine.pushArrangeClips(next, s.arrangeTotalBars)
                            s.copy(arrangeClips = next, selectedClipId = null)
                        }
                    },
                    onPlayArrange = {
                        val s = uiState.value
                        engine.pushArrangeClips(s.arrangeClips, s.arrangeTotalBars)
                        engine.nativeStartArrange(0)
                    },
                    onStopArrange = { engine.nativeStopTransport() },
                    // Projects & Export
                    onProjectNameChange = { name -> uiState.update { it.copy(projectName = name) } },
                    onSaveProject = ::saveCurrentProject,
                    onLoadProject = ::loadSavedProject,
                    onDeleteProject = { slug ->
                        projectStore.deleteProject(slug)
                        uiState.update { it.copy(savedProjects = projectStore.listProjects()) }
                    },
                    onExportMixdown = ::exportMixdown,
                    onExportStems = ::exportStems,
                    // Audio I/O, Auto-Latency Calibrator, Noise Gate & OTA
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
                    onStartLatencyCalibration = {
                        engine.nativeStartLatencyCalibration()
                        uiState.update { it.copy(calibrationState = 1, statusMessage = "Calibrating exact round-trip latency (3 pings)...") }
                    },
                    onInputGainChange = { gain ->
                        engine.nativeSetInputGain(gain)
                        uiState.update { it.copy(inputGain = gain) }
                    },
                    onInputNoiseGateChange = { gate ->
                        engine.nativeSetInputNoiseGate(gate)
                        uiState.update { it.copy(inputNoiseGate = gate) }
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

    private fun loadAbeKit(kit: AbeDrumKit) {
        uiState.update { it.copy(statusMessage = "Loading ABE ${kit.label} kit...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.loadAbeDrumKit(this@MainActivity, kit)
            uiState.update { s ->
                res.fold(
                    onSuccess = { names ->
                        s.copy(
                            drums = s.drums.copy(activeKit = kit, customSampleNames = names),
                            statusMessage = "Loaded ABE ${kit.label} kit!",
                        )
                    },
                    onFailure = { err -> s.copy(statusMessage = "Kit load failed: ${err.message}") },
                )
            }
        }
    }

    private fun mutateArrangeClips(transform: (List<ArrangeClipUi>, Int) -> List<ArrangeClipUi>) {
        uiState.update { s ->
            val next = transform(s.arrangeClips, s.arrangeTotalBars)
            engine.pushArrangeClips(next, s.arrangeTotalBars)
            s.copy(arrangeClips = next)
        }
    }

    private fun syncArrangeFromJam() {
        val s = uiState.value
        val generated = mutableListOf<ArrangeClipUi>()
        val total = s.arrangeTotalBars.coerceAtLeast(16)
        s.tracks.forEach { tr ->
            if (tr.isAudioLayer && tr.layerState != LayerState.EMPTY) {
                val len = tr.recordedBars.coerceAtLeast(4)
                var bar = 0
                var reps = 0
                while (bar < total && reps < 3) {
                    val clipLen = len.coerceAtMost(total - bar)
                    generated += ArrangeClipUi(nextClipId++, tr.index, bar, 0, clipLen)
                    bar += clipLen
                    reps++
                }
            } else if (tr.index == 6 && s.drums.enabled) {
                generated += ArrangeClipUi(nextClipId++, 6, 0, 0, total.coerceAtMost(24))
            } else if (tr.index == 7 && s.synth.enabled) {
                generated += ArrangeClipUi(nextClipId++, 7, 8.coerceAtMost(total - 4), 0, 8.coerceAtMost(total))
            }
        }
        engine.pushArrangeClips(generated, total)
        uiState.update {
            it.copy(
                arrangeClips = generated,
                selectedClipId = generated.firstOrNull()?.id,
                statusMessage = if (generated.isEmpty()) "Record loops in JAM first, then tap ↻ FROM JAM" else "Built timeline from JAM layers",
            )
        }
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
                            5 -> tr.fx.copy(ampMode = value.toInt())
                            6 -> tr.fx.copy(drive = value)
                            7 -> tr.fx.copy(comp = value)
                            8 -> tr.fx.copy(chorusMix = value)
                            9 -> tr.fx.copy(phaserMix = value)
                            10 -> tr.fx.copy(delayMix = value)
                            11 -> tr.fx.copy(delayFeedback = value)
                            12 -> tr.fx.copy(delayDiv = value.toInt())
                            13 -> tr.fx.copy(reverbMix = value)
                            14 -> tr.fx.copy(reverbSize = value)
                            15 -> tr.fx.copy(noiseGate = value)
                            16 -> tr.fx.copy(octaveMix = value)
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
        engine.nativeSetTimeSignature(s.timeSig.beatsPerBar)
        engine.nativeSetLoopBars(if (s.freeLength) 0 else s.loopBars)
        engine.nativeSetCountInBars(s.countInBars)
        engine.nativeSetMetronome(s.metronomeEnabled)
        engine.nativeSetMetronomeVolume(s.metronomeVolume)
        engine.nativeSetClickStyle(s.clickStyle.code)
        engine.nativeSetAccentFirstBeat(s.accentBeat1)
        engine.nativeSetSwing(s.swing)
        engine.nativeSetLatencyCompMs(s.latencyCompMs)
        engine.nativeSetInputGain(s.inputGain)
        engine.nativeSetInputNoiseGate(s.inputNoiseGate)

        uiState.update {
            it.copy(
                engineRunning = ok,
                speakerGuardActive = isSpeaker,
                statusMessage = if (ok) {
                    if (isSpeaker) "AAudio ready · Noodle & tap ✦ CAPTURE or ◉ RECORD"
                    else "AAudio Pro ready · Headphones/USB-C active (Live Guitar MON unlocked)"
                } else "Audio engine failed to start",
            )
        }
    }

    private fun handleTapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2200L) tapTimes.clear()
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
                it.copy(savedProjects = list, statusMessage = res.fold({ it }, { err -> "Save failed: ${err.message}" }))
            }
        }
    }

    private fun loadSavedProject(slug: String) {
        val current = uiState.value
        uiState.update { it.copy(statusMessage = "Loading session...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = projectStore.loadProject(slug, current, engine)
            uiState.update { prev -> res.fold({ it }, { err -> prev.copy(statusMessage = "Load failed: ${err.message}") }) }
        }
    }

    private fun exportMixdown() {
        val s = uiState.value
        val useArrange = s.mode == StudioMode.ARRANGE && s.arrangeClips.isNotEmpty()
        uiState.update { it.copy(statusMessage = "Rendering stereo mixdown WAV...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.exportMixdownToMusic(this@MainActivity, useArrange, s.loopBars, s.projectName)
            uiState.update { it.copy(statusMessage = res.fold({ p -> "Exported: $p" }, { e -> "Export failed: ${e.message}" })) }
        }
    }

    private fun exportStems() {
        val s = uiState.value
        val useArrange = s.mode == StudioMode.ARRANGE && s.arrangeClips.isNotEmpty()
        val names = s.tracks.map { it.name }
        uiState.update { it.copy(statusMessage = "Rendering individual track stems...") }
        lifecycleScope.launch(Dispatchers.IO) {
            val res = engine.exportStemsToMusic(this@MainActivity, names, useArrange, s.loopBars, s.projectName)
            uiState.update { it.copy(statusMessage = res.fold({ m -> m }, { e -> "Stem export failed: ${e.message}" })) }
        }
    }

    private fun runOtaUpdateCheck() {
        val host = uiState.value.otaServerHost.trim()
        uiState.update { it.copy(otaBusy = true, otaStatus = "Checking $host...") }
        lifecycleScope.launch {
            val check = otaUpdater.checkForUpdate(host)
            check.fold(
                onFailure = { err -> uiState.update { it.copy(otaBusy = false, otaStatus = "Unreachable: ${err.message}") } },
                onSuccess = { (hasNewer, info) ->
                    if (!hasNewer) {
                        uiState.update { it.copy(otaBusy = false, otaStatus = "Up to date (${info.version} · ${info.buildDate})") }
                    } else {
                        uiState.update { it.copy(otaStatus = "Downloading ${info.version} (0%)...") }
                        val dl = otaUpdater.downloadAndInstall(info, otaUpdater.getServerHost()) { pct ->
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
        // 25 header + 8 track peaks + 6 layer states + 6 layer bars = 45 floats
        if (raw.size < 45) return

        val tunerState = if (uiState.value.activeOverlay == JamOverlay.TUNER) {
            val tr = engine.nativePollTuner()
            if (tr.size >= 5) {
                TunerUiState(
                    detected = tr[0] > 0.5f,
                    freqHz = tr[1],
                    midiNote = tr[2].toInt(),
                    cents = tr[3],
                    confidence = tr[4],
                )
            } else uiState.value.tuner
        } else uiState.value.tuner

        uiState.update { prev ->
            val updatedTracks = prev.tracks.mapIndexed { tIdx, tr ->
                val peak = raw[25 + tIdx]
                if (tIdx < 6) {
                    val newState = LayerState.fromCode(raw[33 + tIdx].toInt())
                    val newBars = raw[39 + tIdx].toInt()
                    val needPeaks =
                        newState == LayerState.RECORDING ||
                            (newState != tr.layerState && newState != LayerState.EMPTY) ||
                            (newState != LayerState.EMPTY && tr.peaks.isEmpty())
                    val peaks = when {
                        newState == LayerState.EMPTY -> emptyList()
                        needPeaks -> engine.nativeGetLayerPeaks(tIdx).toList()
                        else -> tr.peaks
                    }
                    tr.copy(peak = peak, layerState = newState, recordedBars = newBars, peaks = peaks)
                } else {
                    tr.copy(peak = peak)
                }
            }

            val calState = raw[23].toInt()
            val calMs = raw[24]
            val latMs = if (calState == 2 && prev.calibrationState == 1) calMs else prev.latencyCompMs
            val calMsg = when {
                calState == 2 && prev.calibrationState == 1 -> "✓ Auto-calibrated round-trip latency: ${"%.1f".format(calMs)} ms!"
                calState == 3 && prev.calibrationState == 1 -> "Latency calibration too quiet — raise volume near mic & retry"
                else -> prev.statusMessage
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
                freeLength = raw[10] > 0.5f,
                sampleRate = raw[11].toInt(),
                framesPerBurst = raw[12].toInt(),
                estimatedLatencyMs = raw[13],
                inputPeak = raw[14],
                masterPeakL = raw[15],
                masterPeakR = raw[16],
                arrangeMode = raw[17] > 0.5f,
                arrangeBar = raw[18].toInt(),
                arrangeProgress = raw[19],
                canUndo = raw[20] > 0.5f,
                recordingLayer = raw[21].toInt(),
                captureReady = raw[22] > 0.5f,
                calibrationState = calState,
                latencyCompMs = latMs,
                tuner = tunerState,
                statusMessage = calMsg,
                tracks = updatedTracks,
            )
        }
    }
}
