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
import com.pixelabe.daw.model.AudioDeviceOption
import com.pixelabe.daw.model.InputChannelMode
import com.pixelabe.daw.model.SongBlockUi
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
    external fun nativeSetMetronome(enabled: Boolean)
    external fun nativeSetLatencyCompMs(ms: Float)
    external fun nativeSetMasterGain(gain: Float)
    external fun nativeSetInputGain(gain: Float)

    external fun nativeSetTrackGain(track: Int, gain: Float)
    external fun nativeSetTrackPan(track: Int, pan: Float)
    external fun nativeSetTrackMute(track: Int, muted: Boolean)
    external fun nativeSetTrackSolo(track: Int, solo: Boolean)
    external fun nativeSetTrackMonitor(track: Int, monitor: Boolean)
    external fun nativeSetTrackFx(track: Int, paramId: Int, value: Float)

    external fun nativeSetActiveScene(scene: Int)
    external fun nativeTapClip(track: Int, scene: Int)
    external fun nativeClearClip(track: Int, scene: Int)
    external fun nativeLaunchScene(scene: Int)

    // Drums (Track 4)
    external fun nativeSetDrumEnabled(enabled: Boolean)
    external fun nativeSetDrumStep(scene: Int, pad: Int, step: Int, on: Boolean)
    external fun nativeTriggerDrumPad(pad: Int, velocity: Float)
    external fun nativeClearDrumScene(scene: Int)
    external fun nativeLoadDrumPadWav(pad: Int, path: String): Boolean
    external fun nativeClearDrumPadSample(pad: Int)

    // Poly Synth (Track 5)
    external fun nativeSetSynthEnabled(enabled: Boolean)
    external fun nativeSetSynthParam(paramId: Int, value: Float)
    external fun nativeSetSynthSeqStep(scene: Int, step: Int, midiNote: Int)
    external fun nativeClearSynthScene(scene: Int)
    external fun nativeSynthNoteOn(midiNote: Int, velocity: Float)
    external fun nativeSynthNoteOff(midiNote: Int)

    // Song Arrangement & Linear Overdub (Track 6)
    external fun nativeSetSongBlocks(scenes: IntArray, bars: IntArray)
    external fun nativeStartSong(recordLinear: Boolean)
    external fun nativeClearLinear()

    // Telemetry & Waveforms
    external fun nativePollTelemetry(): FloatArray
    external fun nativeGetClipPeaks(track: Int, scene: Int): FloatArray
    external fun nativeGetLinearPeaks(): FloatArray

    // WAV Persistence & Offline Rendering
    external fun nativeSaveClipWav(track: Int, scene: Int, path: String): Boolean
    external fun nativeLoadClipWav(track: Int, scene: Int, path: String): Boolean
    external fun nativeSaveLinearWav(path: String): Boolean
    external fun nativeLoadLinearWav(path: String): Boolean
    external fun nativeExportMixdown(path: String, useSong: Boolean, fallbackBars: Int): Boolean
    external fun nativeExportStem(trackIdx: Int, path: String, useSong: Boolean, fallbackBars: Int): Boolean

    fun pushSongBlocks(blocks: List<SongBlockUi>) {
        val scenes = IntArray(blocks.size) { blocks[it].scene }
        val bars = IntArray(blocks.size) { blocks[it].bars }
        nativeSetSongBlocks(scenes, bars)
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
        useSong: Boolean,
        fallbackBars: Int,
        projectPrefix: String = "PixelABE",
    ): Result<String> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safePrefix = projectPrefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "PixelABE" }
        val filename = "${safePrefix}_Mix_${stamp}.wav"
        val tmpFile = File(context.cacheDir, filename)
        val ok = nativeExportMixdown(tmpFile.absolutePath, useSong, fallbackBars)
        if (!ok || !tmpFile.exists()) {
            return Result.failure(IllegalStateException("Mixdown failed (add audio, drums, or synth first)"))
        }
        return copyWavToMusic(context, tmpFile, filename, "${Environment.DIRECTORY_MUSIC}/PixelABE")
    }

    fun exportStemsToMusic(
        context: Context,
        trackNames: List<String>,
        useSong: Boolean,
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
            if (nativeExportStem(i, tmp.absolutePath, useSong, fallbackBars) && tmp.exists()) {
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
