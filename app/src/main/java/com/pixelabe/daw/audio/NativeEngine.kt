package com.pixelabe.daw.audio

import android.content.ContentValues
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.pixelabe.daw.model.AbeDrumKit
import com.pixelabe.daw.model.ArrangeClipUi
import com.pixelabe.daw.model.AudioDeviceOption
import com.pixelabe.daw.model.InputChannelMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NativeEngine {

    companion object {
        init {
            System.loadLibrary("pixelabe_engine")
        }
    }

    external fun nativeStart(
        inputDeviceId: Int,
        outputDeviceId: Int,
        inputChannelMode: Int,
        outputIsSpeaker: Boolean,
    ): Boolean

    external fun nativeStop()
    external fun nativeSetPlaying(playing: Boolean)
    external fun nativeStopTransport()
    external fun nativeSetBpm(bpm: Float)
    external fun nativeSetLoopBars(bars: Int)
    external fun nativeSetTimeSignature(beatsPerBar: Int)
    external fun nativeSetCountInBars(bars: Int)
    external fun nativeSetMetronome(enabled: Boolean)
    external fun nativeSetMetronomeVolume(vol: Float)
    external fun nativeSetClickStyle(style: Int)
    external fun nativeSetAccentFirstBeat(accent: Boolean)
    external fun nativeSetSwing(swing: Float)
    external fun nativeSetLatencyCompMs(ms: Float)
    external fun nativeStartLatencyCalibration()
    external fun nativeSetMasterGain(gain: Float)
    external fun nativeSetInputGain(gain: Float)
    external fun nativeSetInputNoiseGate(amount: Float)

    external fun nativeSetTrackGain(track: Int, gain: Float)
    external fun nativeSetTrackPan(track: Int, pan: Float)
    external fun nativeSetTrackMute(track: Int, muted: Boolean)
    external fun nativeSetTrackSolo(track: Int, solo: Boolean)
    external fun nativeSetTrackMonitor(track: Int, monitor: Boolean)
    external fun nativeSetTrackFx(track: Int, paramId: Int, value: Float)
    external fun nativeSetAutoRecord(enabled: Boolean)
    external fun nativeClearTrackAutomation(track: Int)
    external fun nativeGetTrackLiveFx(track: Int): FloatArray

    // JAM Layers (0..5), Crop, Duplicate, Trigger Conditions, CAPTURE, Tape FX & Undo
    external fun nativeRecordLayer(layer: Int, overdub: Boolean)
    external fun nativeCaptureRetrospective(layer: Int, bars: Int): Boolean
    external fun nativeSetLayerCrop(layer: Int, startFrac: Float, endFrac: Float)
    external fun nativeAutoTrimLayerStart(layer: Int): Float
    external fun nativeDuplicateLayer(srcLayer: Int, dstLayer: Int): Boolean
    external fun nativeSetLayerTriggerCondition(layer: Int, condCode: Int)
    external fun nativeSetLayerTapeMode(layer: Int, speedMode: Int, reverse: Boolean)
    external fun nativeSetLayerNudgeMs(layer: Int, ms: Float)
    external fun nativeToggleLayerPlay(layer: Int)
    external fun nativeClearLayer(layer: Int)
    external fun nativeUndoLastRecording(): Boolean

    // Ableton Follow Actions (Scenes A..D)
    external fun nativeSetFollowEnabled(enabled: Boolean)
    external fun nativeSetActiveScene(sceneIdx: Int)
    external fun nativeSetFollowSceneConfig(sceneIdx: Int, trackMask: Int, repeatCount: Int, nextAction: Int)

    // Audio-to-MIDI Extraction (Melody -> Synth, Claps/Taps -> Drums)
    external fun nativeExtractLayerToSynth(layer: Int): IntArray
    external fun nativeExtractLayerToDrums(layer: Int, targetPad: Int): IntArray

    // Chromatic Tuner
    external fun nativePollTuner(): FloatArray

    // ABE Drum Rack / 808 (Track 6)
    external fun nativeSetDrumEnabled(enabled: Boolean)
    external fun nativeSetDrumStep(pad: Int, step: Int, on: Boolean)
    external fun nativeTriggerDrumPad(pad: Int, velocity: Float)
    external fun nativeClearDrums()
    external fun nativeLoadDrumPadWav(pad: Int, path: String): Boolean
    external fun nativeClearDrumPadSample(pad: Int)

    // Poly Synth (Track 7)
    external fun nativeSetSynthEnabled(enabled: Boolean)
    external fun nativeSetSynthParam(paramId: Int, value: Float)
    external fun nativeSetSynthSeqStep(step: Int, midiNote: Int)
    external fun nativeClearSynth()
    external fun nativeSynthNoteOn(midiNote: Int, velocity: Float)
    external fun nativeSynthNoteOff(midiNote: Int)

    // Non-Destructive ARRANGE Timeline
    external fun nativeSetArrangeClips(
        tracks: IntArray,
        starts: IntArray,
        trims: IntArray,
        lengths: IntArray,
        gains: FloatArray,
        totalBars: Int,
    )
    external fun nativeStartArrange(startBar: Int)
    external fun nativeExitArrange()

    // Telemetry & Waveforms
    external fun nativePollTelemetry(): FloatArray
    external fun nativeGetLayerPeaks(layer: Int): FloatArray

    // WAV Persistence & Offline Export
    external fun nativeSaveLayerWav(layer: Int, path: String): Boolean
    external fun nativeLoadLayerWav(layer: Int, path: String, barsHint: Int, bpmHint: Float): Boolean
    external fun nativeExportMixdown(path: String, useArrange: Boolean, fallbackBars: Int): Boolean
    external fun nativeExportStem(trackIdx: Int, path: String, useArrange: Boolean, fallbackBars: Int): Boolean

    fun pushArrangeClips(clips: List<ArrangeClipUi>, totalBars: Int) {
        val tr = IntArray(clips.size) { clips[it].trackIdx }
        val st = IntArray(clips.size) { clips[it].startBar }
        val tm = IntArray(clips.size) { clips[it].trimStartBars }
        val ln = IntArray(clips.size) { clips[it].lengthBars }
        val gn = FloatArray(clips.size) { clips[it].gain }
        nativeSetArrangeClips(tr, st, tm, ln, gn, totalBars)
    }

    /** Load one of the 5 bundled ABE Studio Drum Kits (or switch back to 808 Synth). */
    fun loadAbeDrumKit(context: Context, kit: AbeDrumKit): Result<List<String?>> {
        if (kit.slug == null) {
            for (p in 0 until 6) nativeClearDrumPadSample(p)
            return Result.success(List(6) { null })
        }
        return try {
            val fileNames = listOf("0_kick.wav", "1_snare.wav", "2_chat.wav", "3_ohat.wav", "4_clap.wav", "5_perc.wav")
            val kitCacheDir = File(context.cacheDir, "abe_kits/${kit.slug}").apply { mkdirs() }
            val loadedLabels = MutableList<String?>(6) { null }
            for (pad in 0 until 6) {
                val dst = File(kitCacheDir, fileNames[pad])
                if (!dst.exists() || dst.length() == 0L) {
                    context.assets.open("kits/${kit.slug}/${fileNames[pad]}").use { inp ->
                        dst.outputStream().use { out -> inp.copyTo(out) }
                    }
                }
                if (nativeLoadDrumPadWav(pad, dst.absolutePath)) {
                    loadedLabels[pad] = kit.label
                }
            }
            Result.success(loadedLabels)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun importDrumPadWavFromUri(context: Context, pad: Int, uri: Uri): Result<String> {
        return try {
            val displayName = resolveDisplayName(context, uri) ?: "sample_${pad + 1}.wav"
            val dir = File(context.filesDir, "drum_samples").apply { mkdirs() }
            val dst = File(dir, "pad_${pad}.wav")
            context.contentResolver.openInputStream(uri)?.use { inp ->
                dst.outputStream().use { out -> inp.copyTo(out) }
            } ?: error("Cannot open WAV stream")
            val ok = nativeLoadDrumPadWav(pad, dst.absolutePath)
            if (!ok) error("Unsupported WAV format (use PCM 16/24/32-bit WAV)")
            Result.success(displayName.removeSuffix(".wav").removeSuffix(".WAV"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }

    fun enumerateInputDevices(context: Context): List<AudioDeviceOption> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val list = mutableListOf(
            AudioDeviceOption(0, "System Default Mic / Interface", "Auto", isBuiltInSpeaker = false, isUsb = false)
        )
        am.getDevices(AudioManager.GET_DEVICES_INPUTS).forEach { dev ->
            val (label, isUsb) = deviceTypeLabel(dev.type)
            if (label != null) {
                list += AudioDeviceOption(
                    id = dev.id,
                    name = "${dev.productName} ($label)",
                    typeLabel = label,
                    isBuiltInSpeaker = false,
                    isUsb = isUsb,
                )
            }
        }
        return list
    }

    fun enumerateOutputDevices(context: Context): List<AudioDeviceOption> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasExternal = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
        val list = mutableListOf(
            AudioDeviceOption(
                id = 0,
                name = if (hasExternal) "System Default (Headphones / USB)" else "System Default (Built-in Speaker)",
                typeLabel = "Auto",
                isBuiltInSpeaker = !hasExternal,
                isUsb = false,
            )
        )
        outputs.forEach { dev ->
            val (label, isUsb) = deviceTypeLabel(dev.type)
            if (label != null) {
                list += AudioDeviceOption(
                    id = dev.id,
                    name = "${dev.productName} ($label)",
                    typeLabel = label,
                    isBuiltInSpeaker = dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || dev.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
                    isUsb = isUsb,
                )
            }
        }
        return list
    }

    fun startWithRouting(
        context: Context,
        inputDeviceId: Int,
        outputDeviceId: Int,
        channelMode: InputChannelMode,
    ): Pair<Boolean, Boolean> {
        val outputs = enumerateOutputDevices(context)
        val chosenOut = outputs.firstOrNull { it.id == outputDeviceId } ?: outputs.firstOrNull()
        val isSpeaker = chosenOut?.isBuiltInSpeaker ?: true
        val ok = nativeStart(inputDeviceId, outputDeviceId, channelMode.code, isSpeaker)
        return ok to isSpeaker
    }

    fun exportMixdownToMusic(
        context: Context,
        useArrange: Boolean,
        fallbackBars: Int,
        projectPrefix: String = "PixelABE",
    ): Result<String> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safePrefix = projectPrefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "PixelABE" }
        val filename = "${safePrefix}_Mix_${stamp}.wav"
        val tmpFile = File(context.cacheDir, filename)
        val ok = nativeExportMixdown(tmpFile.absolutePath, useArrange, fallbackBars)
        if (!ok || !tmpFile.exists()) {
            return Result.failure(IllegalStateException("Mixdown failed (record at least one layer first)"))
        }
        return copyWavToMusic(context, tmpFile, filename, "${Environment.DIRECTORY_MUSIC}/PixelABE")
    }

    fun exportStemsToMusic(
        context: Context,
        trackNames: List<String>,
        useArrange: Boolean,
        fallbackBars: Int,
        projectPrefix: String = "PixelABE",
    ): Result<String> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safePrefix = projectPrefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(20).ifBlank { "PixelABE" }
        val folderRel = "${Environment.DIRECTORY_MUSIC}/PixelABE/${safePrefix}_Stems_${stamp}"
        var exported = 0
        for (i in trackNames.indices) {
            val safeTrk = trackNames[i].replace(Regex("[^A-Za-z0-9_-]"), "_")
            val fname = "${i + 1}_${safeTrk}.wav"
            val tmp = File(context.cacheDir, fname)
            if (nativeExportStem(i, tmp.absolutePath, useArrange, fallbackBars) && tmp.exists()) {
                val res = copyWavToMusic(context, tmp, fname, folderRel)
                if (res.isSuccess) exported++
            }
        }
        return if (exported > 0) {
            Result.success("Exported $exported stems → $folderRel")
        } else {
            Result.failure(IllegalStateException("No stems exported"))
        }
    }

    private fun copyWavToMusic(
        context: Context,
        tmpFile: File,
        filename: String,
        relDir: String,
    ): Result<String> {
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, filename)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relDir)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore returned null URI")
            resolver.openOutputStream(uri)?.use { out ->
                tmpFile.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            tmpFile.delete()
            Result.success("$relDir/$filename")
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        }
    }

    private fun deviceTypeLabel(type: Int): Pair<String?, Boolean> = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Mic" to false
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker" to false
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset" to false
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones" to false
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB-C Interface" to true
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-C Headset" to true
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth" to false
        else -> null to false
    }
}
