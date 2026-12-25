package com.pixelabe.daw.model

import androidx.compose.ui.graphics.Color

enum class StudioTab(val label: String) {
    TRACKS("TRACKS"),
    PLAY("PLAY"),
    FX("FX"),
    SONG("SONG"),
}

enum class PlayInstrument(val label: String) {
    DRUMS("808 DRUMS"),
    SYNTH("POLY SYNTH"),
}

enum class SynthScale(val label: String, val intervals: List<Int>) {
    MINOR("Minor", listOf(0, 2, 3, 5, 7, 8, 10, 12, 14, 15, 17, 19)),
    MAJOR("Major", listOf(0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19)),
    PENTA("Penta", listOf(0, 3, 5, 7, 10, 12, 15, 17, 19, 22, 24, 27)),
    BLUES("Blues", listOf(0, 3, 5, 6, 7, 10, 12, 15, 17, 18, 19, 22)),
}

enum class ClipState(val code: Int) {
    EMPTY(0),
    COUNT_IN(1),
    RECORDING(2),
    QUEUED_PLAY(3),
    PLAYING(4),
    STOPPED(5);

    companion object {
        fun fromCode(code: Int): ClipState = entries.firstOrNull { it.code == code } ?: EMPTY
    }
}

enum class InputChannelMode(val code: Int, val label: String) {
    MONO_LEFT(0, "Ch 1 (L)"),
    MONO_RIGHT(1, "Ch 2 (R)"),
    MONO_SUM(2, "Mono L+R"),
    STEREO(3, "Stereo"),
}

data class AudioDeviceOption(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val isBuiltInSpeaker: Boolean,
    val isUsb: Boolean,
)

data class ClipSlotUi(
    val scene: Int,
    val state: ClipState = ClipState.EMPTY,
    val peaks: List<Float> = emptyList(),
)

data class FxRackUiState(
    val eqLowDb: Float = 0f,         // param 0: -12..12
    val eqMidDb: Float = 0f,         // param 1: -12..12
    val eqHighDb: Float = 0f,        // param 2: -12..12
    val filterCutoff: Float = 1f,    // param 3: 0..1
    val filterReso: Float = 0.08f,   // param 4: 0..0.82
    val drive: Float = 0f,           // param 5: 0..1
    val comp: Float = 0f,            // param 6: 0..1
    val delayMix: Float = 0f,        // param 7: 0..0.85
    val delayFeedback: Float = 0.35f,// param 8: 0..0.82
    val delayDiv: Int = 1,           // param 9: 0=1/8, 1=3/16, 2=1/4, 3=1/2
    val reverbMix: Float = 0f,       // param 10: 0..0.85
    val reverbSize: Float = 0.55f,   // param 11: 0.1..0.92
) {
    fun hasActiveFx(): Boolean =
        kotlin.math.abs(eqLowDb) > 0.3f ||
            kotlin.math.abs(eqMidDb) > 0.3f ||
            kotlin.math.abs(eqHighDb) > 0.3f ||
            filterCutoff < 0.96f ||
            drive > 0.02f ||
            comp > 0.02f ||
            delayMix > 0.02f ||
            reverbMix > 0.02f
}

data class TrackUiState(
    val index: Int,
    val name: String,
    val subtitle: String,
    val accent: Color,
    val isAudioLoopTrack: Boolean,
    val gain: Float = 0.85f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val monitor: Boolean = false,
    val peak: Float = 0f,
    val fx: FxRackUiState = FxRackUiState(),
    val clips: List<ClipSlotUi> = List(4) { ClipSlotUi(it) },
)

data class DrumUiState(
    val enabled: Boolean = false,
    // 4 scenes x 6 pads x 16 steps
    val patterns: List<List<List<Boolean>>> = defaultDrumPatterns(),
    val customSampleNames: List<String?> = List(6) { null },
    val selectedPad: Int = 0,
)

data class SynthUiState(
    val enabled: Boolean = false,
    val waveMix: Float = 0.35f,      // param 0
    val cutoff: Float = 0.72f,       // param 1
    val decay: Float = 0.45f,        // param 2
    val drive: Float = 0.15f,        // param 3
    val scale: SynthScale = SynthScale.MINOR,
    val rootMidi: Int = 48,          // C3
    val recordToSeq: Boolean = false,
    // 4 scenes x 16 steps (-1 = rest, 24..108 = MIDI note)
    val seqNotes: List<List<Int>> = List(4) { List(16) { -1 } },
)

data class SongBlockUi(
    val id: Long,
    val scene: Int, // 0..3 (A..D)
    val bars: Int,  // 1, 2, 4, 8
)

data class ProjectSummary(
    val slug: String,
    val name: String,
    val updatedLabel: String,
)

data class StudioUiState(
    val currentTab: StudioTab = StudioTab.TRACKS,
    val playInstrument: PlayInstrument = PlayInstrument.DRUMS,
    val selectedFxTrack: Int = 0,
    val activeScene: Int = 0,
    val engineRunning: Boolean = false,
    val playing: Boolean = false,
    val isCountIn: Boolean = false,
    val countInBeat: Int = 0,
    val bar: Int = 0,
    val beat: Int = 0,
    val step16: Int = 0,
    val loopProgress: Float = 0f,
    val bpm: Float = 115f,
    val loopBars: Int = 4,
    val metronomeEnabled: Boolean = true,
    val latencyCompMs: Float = 20f,
    val inputGain: Float = 2.0f,
    val masterGain: Float = 0.9f,
    val sampleRate: Int = 48000,
    val framesPerBurst: Int = 96,
    val estimatedLatencyMs: Float = 0f,
    val inputPeak: Float = 0f,
    val masterPeakL: Float = 0f,
    val masterPeakR: Float = 0f,
    val speakerGuardActive: Boolean = true,
    val selectedInputId: Int = 0,
    val selectedOutputId: Int = 0,
    val inputChannelMode: InputChannelMode = InputChannelMode.MONO_LEFT,
    val inputDevices: List<AudioDeviceOption> = emptyList(),
    val outputDevices: List<AudioDeviceOption> = emptyList(),
    val tracks: List<TrackUiState> = defaultTracks(),
    val drums: DrumUiState = DrumUiState(),
    val synth: SynthUiState = SynthUiState(),
    val songMode: Boolean = false,
    val currentSongBlock: Int = 0,
    val songProgress: Float = 0f,
    val linearState: ClipState = ClipState.EMPTY,
    val linearPeaks: List<Float> = emptyList(),
    val songBlocks: List<SongBlockUi> = listOf(
        SongBlockUi(1L, scene = 0, bars = 4),
        SongBlockUi(2L, scene = 1, bars = 4),
    ),
    val projectName: String = "Untitled Session",
    val savedProjects: List<ProjectSummary> = emptyList(),
    val statusMessage: String = "Tap ● on any track to record (4-beat count-in)",
    val otaServerHost: String = "192.168.1.137:8081",
    val otaStatus: String = "Idle",
    val otaBusy: Boolean = false,
)

val DRUM_PAD_NAMES = listOf("KICK", "SNARE", "CH", "OH", "CLAP", "PERC")
val SCENE_NAMES = listOf("A", "B", "C", "D")

fun defaultDrumPatterns(): List<List<List<Boolean>>> {
    val scenes = MutableList(4) { MutableList(6) { MutableList(16) { false } } }
    // Starter musical groove on Scene A matching DrumEngine C++ constructor
    listOf(0, 6, 8, 10).forEach { scenes[0][0][it] = true }
    listOf(4, 12).forEach { scenes[0][1][it] = true }
    for (s in 0 until 16 step 2) scenes[0][2][s] = true
    scenes[0][3][14] = true
    return scenes.map { sc -> sc.map { it.toList() } }
}

fun defaultTracks(): List<TrackUiState> = listOf(
    TrackUiState(0, "TRACK 1", "Audio / Guitar", Color(0xFFFF5A5F), isAudioLoopTrack = true),
    TrackUiState(1, "TRACK 2", "Audio / Vocal", Color(0xFFFFB020), isAudioLoopTrack = true),
    TrackUiState(2, "TRACK 3", "Audio / Bass", Color(0xFF1EE3A8), isAudioLoopTrack = true),
    TrackUiState(3, "TRACK 4", "Audio / Layer", Color(0xFF28C8FF), isAudioLoopTrack = true),
    TrackUiState(4, "DRUMS", "808 / Sampler", Color(0xFFFF6B9D), isAudioLoopTrack = false),
    TrackUiState(5, "SYNTH", "4-Voice Poly", Color(0xFFA86BFF), isAudioLoopTrack = false),
    TrackUiState(6, "OVERDUB", "Linear Song", Color(0xFFA8E838), isAudioLoopTrack = false),
)

fun midiToNoteName(midi: Int): String {
    if (midi < 0) return "--"
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val oct = (midi / 12) - 1
    return "${names[midi % 12]}$oct"
}
