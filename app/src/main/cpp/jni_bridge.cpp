#include <jni.h>
#include <memory>
#include <string>
#include <vector>

#include "engine/AudioEngine.h"

namespace {
std::unique_ptr<pixelabe::AudioEngine> gEngine;

pixelabe::AudioEngine& engine() {
    if (!gEngine) gEngine = std::make_unique<pixelabe::AudioEngine>();
    return *gEngine;
}

std::string jstrToStd(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStart(
    JNIEnv*, jobject, jint inId, jint outId, jint chMode, jboolean isSpeaker) {
    return engine().start(inId, outId, chMode, isSpeaker == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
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
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackGain(JNIEnv*, jobject, jint tr, jfloat g) {
    engine().setTrackGain(tr, g);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackPan(JNIEnv*, jobject, jint tr, jfloat p) {
    engine().setTrackPan(tr, p);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackMute(JNIEnv*, jobject, jint tr, jboolean m) {
    engine().setTrackMute(tr, m == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackSolo(JNIEnv*, jobject, jint tr, jboolean s) {
    engine().setTrackSolo(tr, s == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackMonitor(JNIEnv*, jobject, jint tr, jboolean m) {
    engine().setTrackMonitor(tr, m == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTrackFx(JNIEnv*, jobject, jint tr, jint paramId, jfloat val) {
    engine().setTrackFxParam(tr, paramId, val);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetActiveScene(JNIEnv*, jobject, jint scene) {
    engine().setActiveScene(scene);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeTapClip(JNIEnv*, jobject, jint tr, jint sc) {
    engine().tapClip(tr, sc);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearClip(JNIEnv*, jobject, jint tr, jint sc) {
    engine().clearClip(tr, sc);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLaunchScene(JNIEnv*, jobject, jint sc) {
    engine().launchScene(sc);
}

// Drums
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetDrumEnabled(JNIEnv*, jobject, jboolean en) {
    engine().setDrumEnabled(en == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetDrumStep(JNIEnv*, jobject, jint sc, jint pad, jint st, jboolean on) {
    engine().setDrumStep(sc, pad, st, on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeTriggerDrumPad(JNIEnv*, jobject, jint pad, jfloat vel) {
    engine().triggerDrumPad(pad, vel);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearDrumScene(JNIEnv*, jobject, jint sc) {
    engine().clearDrumScene(sc);
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLoadDrumPadWav(JNIEnv* env, jobject, jint pad, jstring path) {
    return engine().loadDrumPadWav(pad, jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearDrumPadSample(JNIEnv*, jobject, jint pad) {
    engine().clearDrumPadSample(pad);
}

// Synth
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthEnabled(JNIEnv*, jobject, jboolean en) {
    engine().setSynthEnabled(en == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthParam(JNIEnv*, jobject, jint pid, jfloat v) {
    engine().setSynthParam(pid, v);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthSeqStep(JNIEnv*, jobject, jint sc, jint st, jint midi) {
    engine().setSynthSeqStep(sc, st, midi);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearSynthScene(JNIEnv*, jobject, jint sc) {
    engine().clearSynthScene(sc);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSynthNoteOn(JNIEnv*, jobject, jint midi, jfloat vel) {
    engine().synthNoteOn(midi, vel);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSynthNoteOff(JNIEnv*, jobject, jint midi) {
    engine().synthNoteOff(midi);
}

// Song Arrangement & Linear Overdub
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSongBlocks(JNIEnv* env, jobject, jintArray scenesArr, jintArray barsArr) {
    const jsize n = env->GetArrayLength(scenesArr);
    jint* sc = env->GetIntArrayElements(scenesArr, nullptr);
    jint* br = env->GetIntArrayElements(barsArr, nullptr);
    std::vector<pixelabe::SongBlock> blocks;
    blocks.reserve(n);
    for (jsize i = 0; i < n; ++i) blocks.push_back({sc[i], br[i]});
    env->ReleaseIntArrayElements(scenesArr, sc, JNI_ABORT);
    env->ReleaseIntArrayElements(barsArr, br, JNI_ABORT);
    engine().setSongBlocks(blocks);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStartSong(JNIEnv*, jobject, jboolean recLinear) {
    engine().startSongPlayback(recLinear == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearLinear(JNIEnv*, jobject) {
    engine().clearLinearOverdub();
}

// Telemetry & Waveforms
JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativePollTelemetry(JNIEnv* env, jobject) {
    const auto t = engine().getTelemetry();
    // [0..20] header (21 floats) + [21..27] 7 track peaks + [28..43] 4*4 audio clip states = 44 floats
    constexpr int kLen = 21 + pixelabe::kTotalTracks + (pixelabe::kAudioTracks * pixelabe::kMaxScenes);
    float buf[kLen];
    buf[0] = t.running ? 1.0f : 0.0f;
    buf[1] = t.playing ? 1.0f : 0.0f;
    buf[2] = t.isCountIn ? 1.0f : 0.0f;
    buf[3] = static_cast<float>(t.countInBeat);
    buf[4] = static_cast<float>(t.bar);
    buf[5] = static_cast<float>(t.beat);
    buf[6] = static_cast<float>(t.step16);
    buf[7] = t.loopProgress;
    buf[8] = t.bpm;
    buf[9] = static_cast<float>(t.loopBars);
    buf[10] = static_cast<float>(t.sampleRate);
    buf[11] = static_cast<float>(t.framesPerBurst);
    buf[12] = t.estimatedLatencyMs;
    buf[13] = t.inputPeak;
    buf[14] = t.masterPeakL;
    buf[15] = t.masterPeakR;
    buf[16] = static_cast<float>(t.activeScene);
    buf[17] = t.songMode ? 1.0f : 0.0f;
    buf[18] = static_cast<float>(t.currentSongBlock);
    buf[19] = t.songProgress;
    buf[20] = static_cast<float>(t.linearState);

    for (int i = 0; i < pixelabe::kTotalTracks; ++i) buf[21 + i] = t.trackPeaks[i];
    int idx = 21 + pixelabe::kTotalTracks;
    for (int tr = 0; tr < pixelabe::kAudioTracks; ++tr)
        for (int sc = 0; sc < pixelabe::kMaxScenes; ++sc)
            buf[idx++] = static_cast<float>(t.clipStates[tr][sc]);

    jfloatArray out = env->NewFloatArray(kLen);
    if (out) env->SetFloatArrayRegion(out, 0, kLen, buf);
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeGetClipPeaks(JNIEnv* env, jobject, jint tr, jint sc) {
    const auto p = engine().getClipPeaks(tr, sc);
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(p.size()));
    if (out && !p.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(p.size()), p.data());
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeGetLinearPeaks(JNIEnv* env, jobject) {
    const auto p = engine().getLinearPeaks();
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(p.size()));
    if (out && !p.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(p.size()), p.data());
    return out;
}

// WAV Save/Load & Export
JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSaveClipWav(JNIEnv* env, jobject, jint tr, jint sc, jstring path) {
    return engine().saveClipWav(tr, sc, jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLoadClipWav(JNIEnv* env, jobject, jint tr, jint sc, jstring path) {
    return engine().loadClipWav(tr, sc, jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSaveLinearWav(JNIEnv* env, jobject, jstring path) {
    return engine().saveLinearWav(jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLoadLinearWav(JNIEnv* env, jobject, jstring path) {
    return engine().loadLinearWav(jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExportMixdown(
    JNIEnv* env, jobject, jstring path, jboolean useSong, jint fallbackBars) {
    return engine().exportMixdownWav(jstrToStd(env, path), useSong == JNI_TRUE, fallbackBars) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExportStem(
    JNIEnv* env, jobject, jint trackIdx, jstring path, jboolean useSong, jint fallbackBars) {
    return engine().exportTrackStemWav(trackIdx, jstrToStd(env, path), useSong == JNI_TRUE, fallbackBars) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
