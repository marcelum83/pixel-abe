package com.pixelabe.daw.audio

import android.content.ContentValues
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
    external fun nativeSetMetronome(enabled: Boolean)
    external fun nativeSetLatencyCompMs(ms: Float)
    external fun nativeSetMasterGain(gain: Float)
    external fun nativeSetInputGain(gain: Float)

    external fun nativeSetTrackGain(track: Int, gain: Float)
    external fun nativeSetTrackPan(track: Int, pan: Float)
    external fun nativeSetTrackMute(track: Int, muted: Boolean)
    external fun nativeSetTrackSolo(track: Int, solo: Boolean)
    external fun nativeSetTrackMonitor(track: Int, monitor: Boolean)

    external fun nativeTapClip(track: Int, scene: Int)
    external fun nativeClearClip(track: Int, scene: Int)
    external fun nativeLaunchScene(scene: Int)

    external fun nativePollTelemetry(): FloatArray
    external fun nativeGetClipPeaks(track: Int, scene: Int): FloatArray
    external fun nativeExportMixdown(path: String, barsToRender: Int): Boolean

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

    fun exportMixdownToMusic(context: Context, barsToRender: Int): Result<String> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "PixelABE_${stamp}.wav"
        val tmpFile = File(context.cacheDir, filename)
        val ok = nativeExportMixdown(tmpFile.absolutePath, barsToRender)
        if (!ok || !tmpFile.exists()) {
            return Result.failure(IllegalStateException("Mixdown render failed (record at least one clip first)"))
        }
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, filename)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/PixelABE")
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
            Result.success("Music/PixelABE/$filename")
        } catch (e: Exception) {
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
