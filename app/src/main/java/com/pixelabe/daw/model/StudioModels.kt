package com.pixelabe.daw.model

import androidx.compose.ui.graphics.Color

enum class StudioMode(val label: String) {
    JAM("JAM"),
    ARRANGE("ARRANGE"),
}

enum class JamOverlay {
    NONE,
    GROOVE,
    DRUMS_SYNTH,
    FX,
    CLIP_EDIT,
    FOLLOW,
    TUNER,
    PROJECTS,
}

enum class TriggerConditionOption(val code: Int, val label: String) {
    ALWAYS(0, "Always"),
    ONE_OF_TWO(1, "1st / 2"),
    TWO_OF_TWO(2, "2nd / 2"),
    ONE_OF_FOUR(3, "1st / 4"),
    LAST_OF_FOUR(4, "Fill 4/4"),
    PROB_50(5, "50%"),
    PROB_75(6, "75%"),
}

enum class FollowActionOption(val code: Int, val label: String) {
    STAY(0, "Loop ∞"),
    NEXT(1, "→ Next"),
    PREV(2, "← Prev"),
    FIRST(3, "→ A"),
    RANDOM_ANY(4, "🎲 Any A–D"),
    RANDOM_OTHER(5, "🎲 Other"),
    STOP(6, "■ Stop"),
}

data class FollowSceneUi(
    val sceneIndex: Int,
    val name: String,
    val trackMask: Int, // bits 0..7
    val repeatCount: Int,
    val nextAction: FollowActionOption,
)

enum class PlayInstrument(val label: String) {
    DRUMS("ABE DRUMS"),
    SYNTH("POLY SYNTH"),
}

enum class AbeDrumKit(val slug: String?, val label: String) {
    SYNTH_808(null, "808 Synth"),
    STUDIO_ACOUSTIC("Studio_Acoustic_Kit", "Acoustic"),
    DUSTY_LOFI("Dusty_LoFi_Vinyl_Kit", "Lo-Fi Vinyl"),
    ANALOG_808("Analog_808_Sub_Kit", "Analog Sub"),
    NEON_CYBER("Neon_Meridian_Cyber_Kit", "Neon Cyber"),
    INDUSTRIAL("Industrial_Glitch_Foley_Kit", "Glitch"),
}

enum class ClickStyleOption(val code: Int, val label: String) {
    CLASSIC(0, "Classic Click"),
    WOODBLOCK(1, "Woodblock"),
    CLOSED_HAT(2, "Hi-Hat"),
    RIMSHOT(3, "Rimshot"),
    KICK_SNARE(4, "Kick & Snare"),
    GROOVE_808(5, "808 Groove"),
}

enum class TimeSignatureOption(val beatsPerBar: Int, val label: String) {
    FOUR_FOUR(4, "4/4"),
    THREE_FOUR(3, "3/4"),
    SIX_EIGHT(6, "6/8"),
}

enum class AmpSimMode(val code: Int, val label: String) {
    OFF(0, "Direct"),
    CLEAN(1, "Clean Twin"),
    CRUNCH(2, "Crunch"),
    LEAD(3, "Lead Stack"),
}

enum class SynthScale(val label: String, val intervals: List<Int>) {
    MINOR("Minor", listOf(0, 2, 3, 5, 7, 8, 10, 12, 14, 15, 17, 19)),
    MAJOR("Major", listOf(0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19)),
    PENTA("Penta", listOf(0, 3, 5, 7, 10, 12, 15, 17, 19, 22, 24, 27)),
    BLUES("Blues", listOf(0, 3, 5, 6, 7, 10, 12, 15, 17, 18, 19, 22)),
}

enum class LayerState(val code: Int) {
    EMPTY(0),
    COUNT_IN(1),
    RECORDING(2),
    PLAYING(3),
    STOPPED(4);

    companion object {
        fun fromCode(code: Int): LayerState = entries.firstOrNull { it.code == code } ?: EMPTY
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

data class TunerUiState(
    val detected: Boolean = false,
    val freqHz: Float = 0f,
    val midiNote: Int = -1,
    val cents: Float = 0f,
    val confidence: Float = 0f,
)

data class FxRackUiState(
    val eqLowDb: Float = 0f,         // 0
    val eqMidDb: Float = 0f,         // 1
    val eqHighDb: Float = 0f,        // 2
    val filterCutoff: Float = 1f,    // 3
    val filterReso: Float = 0.08f,   // 4
    val ampMode: Int = 0,            // 5
    val drive: Float = 0f,           // 6
    val comp: Float = 0f,            // 7
    val chorusMix: Float = 0f,       // 8
    val phaserMix: Float = 0f,       // 9
    val delayMix: Float = 0f,        // 10
    val delayFeedback: Float = 0.35f,// 11
    val delayDiv: Int = 1,           // 12
    val reverbMix: Float = 0f,       // 13
    val reverbSize: Float = 0.55f,   // 14
    val noiseGate: Float = 0f,       // 15
    val octaveMix: Float = 0f,       // 16 (OC-2 Analog Sub-Bass!)
) {
    fun hasActiveFx(): Boolean =
        ampMode > 0 ||
            noiseGate > 0.02f ||
            octaveMix > 0.02f ||
            kotlin.math.abs(eqLowDb) > 0.3f ||
            kotlin.math.abs(eqMidDb) > 0.3f ||
            kotlin.math.abs(eqHighDb) > 0.3f ||
            filterCutoff < 0.96f ||
            drive > 0.02f ||
            comp > 0.02f ||
            chorusMix > 0.02f ||
            phaserMix > 0.02f ||
            delayMix > 0.02f ||
            reverbMix > 0.02f
}

data class FxPreset(
    val name: String,
    val fx: FxRackUiState,
    val isCustom: Boolean = false,
)

val BUILTIN_FX_PRESETS = listOf(
    FxPreset("Bypass", FxRackUiState()),
    FxPreset(
        "Clean Twin",
        FxRackUiState(noiseGate = 0.18f, ampMode = 1, eqLowDb = 1.5f, eqHighDb = 2.0f, comp = 0.32f, reverbMix = 0.24f, reverbSize = 0.58f),
    ),
    FxPreset(
        "Warm Crunch",
        FxRackUiState(noiseGate = 0.28f, ampMode = 2, drive = 0.30f, eqLowDb = 1.0f, eqMidDb = 2.5f, comp = 0.28f, reverbMix = 0.16f),
    ),
    FxPreset(
        "Lead Stack",
        FxRackUiState(noiseGate = 0.36f, ampMode = 3, drive = 0.55f, eqMidDb = 3.0f, eqHighDb = 1.5f, delayMix = 0.28f, delayFeedback = 0.42f, delayDiv = 1, reverbMix = 0.24f),
    ),
    FxPreset(
        "OC-2 Sub Bass",
        FxRackUiState(noiseGate = 0.22f, octaveMix = 0.92f, eqLowDb = 5.0f, eqHighDb = -3.5f, comp = 0.52f, drive = 0.12f),
    ),
    FxPreset(
        "Octave Fuzz",
        FxRackUiState(noiseGate = 0.32f, octaveMix = 0.52f, ampMode = 2, drive = 0.65f, eqLowDb = 2.5f, reverbMix = 0.18f),
    ),
    FxPreset(
        "Dream Chorus",
        FxRackUiState(noiseGate = 0.15f, ampMode = 1, chorusMix = 0.62f, delayMix = 0.30f, delayFeedback = 0.40f, delayDiv = 1, reverbMix = 0.38f, reverbSize = 0.72f),
    ),
    FxPreset(
        "Funk Phaser",
        FxRackUiState(noiseGate = 0.18f, ampMode = 1, comp = 0.45f, phaserMix = 0.65f, eqHighDb = 2.0f),
    ),
    FxPreset(
        "Ambient Wash",
        FxRackUiState(ampMode = 1, chorusMix = 0.40f, delayMix = 0.48f, delayFeedback = 0.58f, delayDiv = 2, reverbMix = 0.62f, reverbSize = 0.85f),
    ),
)

data class TrackUiState(
    val index: Int,
    val name: String,
    val accent: Color,
    val isAudioLayer: Boolean,
    val gain: Float = 0.85f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val monitor: Boolean = false,
    val peak: Float = 0f,
    val layerState: LayerState = LayerState.EMPTY,
    val recordedBars: Int = 0,
    val clipStartFrac: Float = 0f,
    val clipEndFrac: Float = 1f,
    val speedMode: Int = 1,          // 0=0.5x, 1=1x, 2=2x
    val reverse: Boolean = false,
    val nudgeMs: Float = 0f,         // -80..+80ms micro-timing offset
    val triggerCond: TriggerConditionOption = TriggerConditionOption.ALWAYS,
    val peaks: List<Float> = emptyList(),
    val fx: FxRackUiState = FxRackUiState(),
)

data class DrumUiState(
    val enabled: Boolean = false,
    val activeKit: AbeDrumKit = AbeDrumKit.SYNTH_808,
    val patterns: List<List<Boolean>> = defaultDrumPattern(),
    val customSampleNames: List<String?> = List(6) { null },
    val selectedPad: Int = 0,
)

data class SynthUiState(
    val enabled: Boolean = false,
    val waveMix: Float = 0.35f,
    val cutoff: Float = 0.72f,
    val decay: Float = 0.45f,
    val drive: Float = 0.15f,
    val scale: SynthScale = SynthScale.MINOR,
    val rootMidi: Int = 48,
    val recordToSeq: Boolean = false,
    val seqNotes: List<Int> = List(16) { -1 },
)

data class ArrangeClipUi(
    val id: Long,
    val trackIdx: Int,
    val startBar: Int,
    val trimStartBars: Int,
    val lengthBars: Int,
    val gain: Float = 1f,
)

data class ProjectSummary(
    val slug: String,
    val name: String,
    val updatedLabel: String,
)

data class StudioUiState(
    val mode: StudioMode = StudioMode.JAM,
    val activeOverlay: JamOverlay = JamOverlay.NONE,
    val playInstrument: PlayInstrument = PlayInstrument.DRUMS,
    val selectedLayerCount: Int = 1,
    val activeLayerIndex: Int = 0,
    val selectedFxTrack: Int = 0,
    val editingClipLayer: Int = 0,
    val autoRecEnabled: Boolean = false,
    val followEnabled: Boolean = false,
    val activeScene: Int = 0,
    val scenePassCount: Int = 0,
    val loopPassCount: Int = 0,
    val followScenes: List<FollowSceneUi> = defaultFollowScenes(),
    val overdubMode: Boolean = false,
    // Engine & Transport
    val engineRunning: Boolean = false,
    val playing: Boolean = false,
    val isCountIn: Boolean = false,
    val countInBeat: Int = 0,
    val bar: Int = 0,
    val beat: Int = 0,
    val step16: Int = 0,
    val loopProgress: Float = 0f,
    val bpm: Float = 120f,
    val loopBars: Int = 8,
    val freeLength: Boolean = false,
    val timeSig: TimeSignatureOption = TimeSignatureOption.FOUR_FOUR,
    val countInBars: Int = 2,
    val metronomeEnabled: Boolean = true,
    val metronomeVolume: Float = 0.65f,
    val clickStyle: ClickStyleOption = ClickStyleOption.CLASSIC,
    val accentBeat1: Boolean = true,
    val swing: Float = 0f,
    val latencyCompMs: Float = 20f,
    val calibrationState: Int = 0, // 0=Idle, 1=Measuring, 2=Success, 3=Failed
    val inputGain: Float = 2.2f,
    val inputNoiseGate: Float = 0.15f,
    val sampleRate: Int = 48000,
    val framesPerBurst: Int = 96,
    val estimatedLatencyMs: Float = 0f,
    val inputPeak: Float = 0f,
    val masterPeakL: Float = 0f,
    val masterPeakR: Float = 0f,
    val canUndo: Boolean = false,
    val captureReady: Boolean = false,
    val recordingLayer: Int = -1,
    val tuner: TunerUiState = TunerUiState(),
    val speakerGuardActive: Boolean = true,
    val selectedInputId: Int = 0,
    val selectedOutputId: Int = 0,
    val inputChannelMode: InputChannelMode = InputChannelMode.MONO_LEFT,
    val inputDevices: List<AudioDeviceOption> = emptyList(),
    val outputDevices: List<AudioDeviceOption> = emptyList(),
    // Tracks & Instruments
    val tracks: List<TrackUiState> = defaultTracks(),
    val drums: DrumUiState = DrumUiState(),
    val synth: SynthUiState = SynthUiState(),
    val customPresets: List<FxPreset> = emptyList(),
    // Non-Destructive ARRANGE
    val arrangeMode: Boolean = false,
    val arrangeBar: Int = 0,
    val arrangeProgress: Float = 0f,
    val arrangeTotalBars: Int = 32,
    val arrangeClips: List<ArrangeClipUi> = emptyList(),
    val selectedClipId: Long? = null,
    // Projects & OTA
    val projectName: String = "Guitar Jam 01",
    val savedProjects: List<ProjectSummary> = emptyList(),
    val statusMessage: String = "Noodle over a groove & hit CAPTURE — or press ◉ RECORD",
    val otaServerHost: String = "192.168.1.137:8081",
    val otaStatus: String = "Idle",
    val otaBusy: Boolean = false,
)

val DRUM_PAD_NAMES = listOf("KICK", "SNARE", "CH", "OH", "CLAP", "PERC")

fun defaultDrumPattern(): List<List<Boolean>> {
    val pads = MutableList(6) { MutableList(16) { false } }
    listOf(0, 6, 8, 10).forEach { pads[0][it] = true }
    listOf(4, 12).forEach { pads[1][it] = true }
    for (s in 0 until 16 step 2) pads[2][s] = true
    pads[3][14] = true
    return pads.map { it.toList() }
}

fun defaultFollowScenes(): List<FollowSceneUi> = listOf(
    FollowSceneUi(0, "Scene A", 0b01000001, 4, FollowActionOption.NEXT),
    FollowSceneUi(1, "Scene B", 0b11000111, 4, FollowActionOption.RANDOM_ANY),
    FollowSceneUi(2, "Scene C", 0b01000011, 2, FollowActionOption.NEXT),
    FollowSceneUi(3, "Scene D", 0xFF, 2, FollowActionOption.FIRST),
)

fun defaultTracks(): List<TrackUiState> = listOf(
    TrackUiState(0, "GUITAR LOOP 1", Color(0xFFFF5A5F), isAudioLayer = true),
    TrackUiState(1, "GUITAR LOOP 2", Color(0xFFFFB020), isAudioLayer = true),
    TrackUiState(2, "BASS / LAYER 3", Color(0xFF1EE3A8), isAudioLayer = true),
    TrackUiState(3, "VOCAL / LAYER 4", Color(0xFF28C8FF), isAudioLayer = true),
    TrackUiState(4, "LAYER 5", Color(0xFF6B8CFF), isAudioLayer = true),
    TrackUiState(5, "LAYER 6", Color(0xFFA8E838), isAudioLayer = true),
    TrackUiState(6, "DRUMS", Color(0xFFFF6B9D), isAudioLayer = false),
    TrackUiState(7, "SYNTH", Color(0xFFA86BFF), isAudioLayer = false),
)

fun midiToNoteName(midi: Int): String {
    if (midi < 0) return "--"
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val oct = (midi / 12) - 1
    return "${names[midi % 12]}$oct"
}
