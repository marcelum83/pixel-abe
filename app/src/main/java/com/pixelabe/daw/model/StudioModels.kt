package com.pixelabe.daw.model

import androidx.compose.ui.graphics.Color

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

data class TrackUiState(
    val index: Int,
    val name: String,
    val accent: Color,
    val gain: Float = 0.85f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val monitor: Boolean = false,
    val peak: Float = 0f,
    val clips: List<ClipSlotUi> = List(4) { ClipSlotUi(it) },
)

data class StudioUiState(
    val engineRunning: Boolean = false,
    val playing: Boolean = false,
    val isCountIn: Boolean = false,
    val countInBeat: Int = 0,
    val bar: Int = 0,
    val beat: Int = 0,
    val loopProgress: Float = 0f,
    val bpm: Float = 115f,
    val loopBars: Int = 4,
    val metronomeEnabled: Boolean = true,
    val latencyCompMs: Float = 20f,
    val inputGain: Float = 2.0f,
    val masterGain: Float = 0.9f,
    val sampleRate: Int = 48000,
    val framesPerBurst: Int = 192,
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
    val visibleTrackCount: Int = 4,
    val tracks: List<TrackUiState> = defaultTracks(),
    val statusMessage: String = "Tap any empty slot to record (4-beat count-in)",
    val otaServerHost: String = "192.168.1.137:8081",
    val otaStatus: String = "Idle",
    val otaBusy: Boolean = false,
)

fun defaultTracks(): List<TrackUiState> {
    val palette = listOf(
        Color(0xFFFF5A5F), // Coral
        Color(0xFFFFB020), // Amber
        Color(0xFF1EE3A8), // Mint
        Color(0xFF28C8FF), // Cyan
        Color(0xFF6B8CFF), // Cobalt
        Color(0xFFA86BFF), // Violet
        Color(0xFFFF5EC4), // Magenta
        Color(0xFFA8E838), // Lime
    )
    val names = listOf("TRK 1", "TRK 2", "TRK 3", "TRK 4", "TRK 5", "TRK 6", "TRK 7", "TRK 8")
    return List(8) { idx ->
        TrackUiState(index = idx, name = names[idx], accent = palette[idx])
    }
}
