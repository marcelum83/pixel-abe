#include <jni.h>
#include <memory>
#include <string>

#include "engine/AudioEngine.h"

namespace {
std::unique_ptr<pixelabe::AudioEngine> gEngine;

pixelabe::AudioEngine& engine() {
    if (!gEngine) {
        gEngine = std::make_unique<pixelabe::AudioEngine>();
    }
    return *gEngine;
}
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStart(
    JNIEnv*, jobject,
    jint inputDeviceId, jint outputDeviceId, jint inputChannelMode, jboolean outputIsSpeaker) {
    return engine().start(inputDeviceId, outputDeviceId, inputChannelMode, outputIsSpeaker == JNI_TRUE)
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStop(JNIEnv*, jobject) {
    if (gEngine) gEngine->stop();
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetPlaying(JNIEnv*, jobject, jboolean playing) {
    engine().setPlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStopTransport(JNIEnv*, jobject) {
    engine().stopTransport();
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetBpm(JNIEnv*, jobject, jfloat bpm) {
    engine().setBpm(bpm);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLoopBars(JNIEnv*, jobject, jint bars) {
    engine().setLoopBars(bars);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetMetronome(JNIEnv*, jobject, jboolean enabled) {
    engine().setMetronome(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLatencyCompMs(JNIEnv*, jobject, jfloat ms) {
    engine().setLatencyCompMs(ms);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetMasterGain(JNIEnv*, jobject, jfloat gain) {
    engine().setMasterGain(gain);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetInputGain(JNIEnv*, jobject, jfloat gain) {
    engine().setInputGain(gain);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackGain(JNIEnv*, jobject, jint track, jfloat gain) {
    engine().setTrackGain(track, gain);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackPan(JNIEnv*, jobject, jint track, jfloat pan) {
    engine().setTrackPan(track, pan);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackMute(JNIEnv*, jobject, jint track, jboolean muted) {
    engine().setTrackMute(track, muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackSolo(JNIEnv*, jobject, jint track, jboolean solo) {
    engine().setTrackSolo(track, solo == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackMonitor(JNIEnv*, jobject, jint track, jboolean monitor) {
    engine().setTrackMonitor(track, monitor == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeTapClip(JNIEnv*, jobject, jint track, jint scene) {
    engine().tapClip(track, scene);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearClip(JNIEnv*, jobject, jint track, jint scene) {
    engine().clearClip(track, scene);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLaunchScene(JNIEnv*, jobject, jint scene) {
    engine().launchScene(scene);
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativePollTelemetry(JNIEnv* env, jobject) {
    const auto t = engine().getTelemetry();
    // Packed flat float array for zero-object-allocation 30fps polling:
    // [0..14] header floats + [15..22] 8 track peaks + [23..54] 8*4 clip states = 55 floats
    constexpr int kLen = 15 + pixelabe::kMaxTracks + (pixelabe::kMaxTracks * pixelabe::kMaxScenes);
    float buf[kLen];
    buf[0] = t.running ? 1.0f : 0.0f;
    buf[1] = t.playing ? 1.0f : 0.0f;
    buf[2] = t.isCountIn ? 1.0f : 0.0f;
    buf[3] = static_cast<float>(t.countInBeat);
    buf[4] = static_cast<float>(t.bar);
    buf[5] = static_cast<float>(t.beat);
    buf[6] = t.loopProgress;
    buf[7] = t.bpm;
    buf[8] = static_cast<float>(t.loopBars);
    buf[9] = static_cast<float>(t.sampleRate);
    buf[10] = static_cast<float>(t.framesPerBurst);
    buf[11] = t.estimatedLatencyMs;
    buf[12] = t.inputPeak;
    buf[13] = t.masterPeakL;
    buf[14] = t.masterPeakR;
    for (int i = 0; i < pixelabe::kMaxTracks; ++i) {
        buf[15 + i] = t.trackPeaks[i];
    }
    int idx = 15 + pixelabe::kMaxTracks;
    for (int tr = 0; tr < pixelabe::kMaxTracks; ++tr) {
        for (int sc = 0; sc < pixelabe::kMaxScenes; ++sc) {
            buf[idx++] = static_cast<float>(t.clipStates[tr][sc]);
        }
    }
    jfloatArray out = env->NewFloatArray(kLen);
    if (out) {
        env->SetFloatArrayRegion(out, 0, kLen, buf);
    }
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeGetClipPeaks(JNIEnv* env, jobject, jint track, jint scene) {
    const auto peaks = engine().getClipPeaks(track, scene);
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(peaks.size()));
    if (out && !peaks.empty()) {
        env->SetFloatArrayRegion(out, 0, static_cast<jsize>(peaks.size()), peaks.data());
    }
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExportMixdown(
    JNIEnv* env, jobject, jstring pathStr, jint barsToRender) {
    const char* chars = env->GetStringUTFChars(pathStr, nullptr);
    std::string path = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(pathStr, chars);
    return engine().exportMixdownWav(path, barsToRender) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
