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

// Transport & Groove Metronome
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
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetTimeSignature(JNIEnv*, jobject, jint beatsPerBar) {
    engine().setTimeSignature(beatsPerBar);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetCountInBars(JNIEnv*, jobject, jint bars) {
    engine().setCountInBars(bars);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetMetronome(JNIEnv*, jobject, jboolean enabled) {
    engine().setMetronome(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetMetronomeVolume(JNIEnv*, jobject, jfloat vol) {
    engine().setMetronomeVolume(vol);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetClickStyle(JNIEnv*, jobject, jint style) {
    engine().setClickStyle(style);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetAccentFirstBeat(JNIEnv*, jobject, jboolean accent) {
    engine().setAccentFirstBeat(accent == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSwing(JNIEnv*, jobject, jfloat swing) {
    engine().setSwing(swing);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLatencyCompMs(JNIEnv*, jobject, jfloat ms) {
    engine().setLatencyCompMs(ms);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStartLatencyCalibration(JNIEnv*, jobject) {
    engine().startLatencyCalibration();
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
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetInputNoiseGate(JNIEnv*, jobject, jfloat amount) {
    engine().setInputNoiseGate(amount);
}

// Track Mix, FX Rack & 64-Step Parameter Automation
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
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetAutoRecord(JNIEnv*, jobject, jboolean enabled) {
    engine().setAutoRecordEnabled(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearTrackAutomation(JNIEnv*, jobject, jint tr) {
    engine().clearTrackAutomation(tr);
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeGetTrackLiveFx(JNIEnv* env, jobject, jint tr) {
    const auto v = engine().getTrackLiveFx(tr);
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(v.size()));
    if (out && !v.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(v.size()), v.data());
    return out;
}

// JAM Layers (0..5), Crop, Duplicate, Trigger Conditions, CAPTURE, Tape FX & Undo
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeRecordLayer(JNIEnv*, jobject, jint layer, jboolean overdub) {
    engine().recordLayer(layer, overdub == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeCaptureRetrospective(JNIEnv*, jobject, jint layer, jint bars) {
    return engine().captureRetrospective(layer, bars) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLayerCrop(JNIEnv*, jobject, jint layer, jfloat s, jfloat e) {
    engine().setLayerCrop(layer, s, e);
}

JNIEXPORT jfloat JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeAutoTrimLayerStart(JNIEnv*, jobject, jint layer) {
    return engine().autoTrimLayerStart(layer);
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeDuplicateLayer(JNIEnv*, jobject, jint src, jint dst) {
    return engine().duplicateLayer(src, dst) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLayerTriggerCondition(JNIEnv*, jobject, jint layer, jint cond) {
    engine().setLayerTriggerCondition(layer, cond);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLayerTapeMode(JNIEnv*, jobject, jint layer, jint speedMode, jboolean rev) {
    engine().setLayerTapeMode(layer, speedMode, rev == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetLayerNudgeMs(JNIEnv*, jobject, jint layer, jfloat ms) {
    engine().setLayerNudgeMs(layer, ms);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeToggleLayerPlay(JNIEnv*, jobject, jint layer) {
    engine().toggleLayerPlay(layer);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearLayer(JNIEnv*, jobject, jint layer) {
    engine().clearLayer(layer);
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeUndoLastRecording(JNIEnv*, jobject) {
    return engine().undoLastRecording() ? JNI_TRUE : JNI_FALSE;
}

// Ableton Follow Actions (Scenes A..D)
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetFollowEnabled(JNIEnv*, jobject, jboolean en) {
    engine().setFollowEnabled(en == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetActiveScene(JNIEnv*, jobject, jint sc) {
    engine().setActiveScene(sc);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetFollowSceneConfig(
    JNIEnv*, jobject, jint sc, jint mask, jint repeats, jint nextAction) {
    engine().setFollowSceneConfig(sc, static_cast<uint32_t>(mask), repeats, nextAction);
}

// Audio-to-MIDI Extraction (Guitar/Voice -> PolySynth, Claps/Taps -> Drums)
JNIEXPORT jintArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExtractLayerToSynth(JNIEnv* env, jobject, jint layer) {
    const auto notes = engine().extractLayerToSynth(layer);
    jintArray out = env->NewIntArray(static_cast<jsize>(notes.size()));
    if (out && !notes.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(notes.size()), notes.data());
    return out;
}

JNIEXPORT jintArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExtractLayerToDrums(JNIEnv* env, jobject, jint layer, jint targetPad) {
    const auto grid = engine().extractLayerToDrums(layer, targetPad);
    jintArray out = env->NewIntArray(static_cast<jsize>(grid.size()));
    if (out && !grid.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(grid.size()), grid.data());
    return out;
}

// Chromatic Tuner
JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativePollTuner(JNIEnv* env, jobject) {
    const auto r = engine().pollTuner();
    float buf[5] = {
        r.detected ? 1.0f : 0.0f,
        r.freqHz,
        static_cast<float>(r.midiNote),
        r.cents,
        r.confidence,
    };
    jfloatArray out = env->NewFloatArray(5);
    if (out) env->SetFloatArrayRegion(out, 0, 5, buf);
    return out;
}

// ABE Drum Rack / 808 (Track 6)
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetDrumEnabled(JNIEnv*, jobject, jboolean en) {
    engine().setDrumEnabled(en == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetDrumStep(JNIEnv*, jobject, jint pad, jint st, jboolean on) {
    engine().setDrumStep(pad, st, on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeTriggerDrumPad(JNIEnv*, jobject, jint pad, jfloat vel) {
    engine().triggerDrumPad(pad, vel);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearDrums(JNIEnv*, jobject) {
    engine().clearDrums();
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLoadDrumPadWav(JNIEnv* env, jobject, jint pad, jstring path) {
    return engine().loadDrumPadWav(pad, jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearDrumPadSample(JNIEnv*, jobject, jint pad) {
    engine().clearDrumPadSample(pad);
}

// Poly Synth (Track 7)
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthEnabled(JNIEnv*, jobject, jboolean en) {
    engine().setSynthEnabled(en == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthParam(JNIEnv*, jobject, jint pid, jfloat v) {
    engine().setSynthParam(pid, v);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetSynthSeqStep(JNIEnv*, jobject, jint st, jint midi) {
    engine().setSynthSeqStep(st, midi);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeClearSynth(JNIEnv*, jobject) {
    engine().clearSynth();
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSynthNoteOn(JNIEnv*, jobject, jint midi, jfloat vel) {
    engine().synthNoteOn(midi, vel);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSynthNoteOff(JNIEnv*, jobject, jint midi) {
    engine().synthNoteOff(midi);
}

// Non-Destructive ARRANGE Timeline
JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSetArrangeClips(
    JNIEnv* env, jobject,
    jintArray tracksArr, jintArray startsArr, jintArray trimsArr, jintArray lengthsArr,
    jfloatArray gainsArr, jint totalBars) {
    const jsize n = env->GetArrayLength(tracksArr);
    jint* tr = env->GetIntArrayElements(tracksArr, nullptr);
    jint* st = env->GetIntArrayElements(startsArr, nullptr);
    jint* tm = env->GetIntArrayElements(trimsArr, nullptr);
    jint* ln = env->GetIntArrayElements(lengthsArr, nullptr);
    jfloat* gn = env->GetFloatArrayElements(gainsArr, nullptr);
    std::vector<pixelabe::ArrangeClip> clips;
    clips.reserve(n);
    for (jsize i = 0; i < n; ++i) {
        clips.push_back({tr[i], st[i], tm[i], ln[i], gn[i]});
    }
    env->ReleaseIntArrayElements(tracksArr, tr, JNI_ABORT);
    env->ReleaseIntArrayElements(startsArr, st, JNI_ABORT);
    env->ReleaseIntArrayElements(trimsArr, tm, JNI_ABORT);
    env->ReleaseIntArrayElements(lengthsArr, ln, JNI_ABORT);
    env->ReleaseFloatArrayElements(gainsArr, gn, JNI_ABORT);
    engine().setArrangeClips(clips, totalBars);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeStartArrange(JNIEnv*, jobject, jint startBar) {
    engine().startArrangePlayback(startBar);
}

JNIEXPORT void JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExitArrange(JNIEnv*, jobject) {
    engine().exitArrangeMode();
}

// Telemetry (49 floats) & Waveforms
JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativePollTelemetry(JNIEnv* env, jobject) {
    const auto t = engine().getTelemetry();
    constexpr int kLen = 29 + pixelabe::kTotalTracks + (pixelabe::kAudioLayers * 2); // 49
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
    buf[10] = t.freeLength ? 1.0f : 0.0f;
    buf[11] = static_cast<float>(t.sampleRate);
    buf[12] = static_cast<float>(t.framesPerBurst);
    buf[13] = t.estimatedLatencyMs;
    buf[14] = t.inputPeak;
    buf[15] = t.masterPeakL;
    buf[16] = t.masterPeakR;
    buf[17] = t.arrangeMode ? 1.0f : 0.0f;
    buf[18] = static_cast<float>(t.arrangeBar);
    buf[19] = t.arrangeProgress;
    buf[20] = t.canUndo ? 1.0f : 0.0f;
    buf[21] = static_cast<float>(t.recordingLayer);
    buf[22] = t.captureReady ? 1.0f : 0.0f;
    buf[23] = static_cast<float>(t.calibrationState);
    buf[24] = t.calibratedLatencyMs;
    buf[25] = t.followEnabled ? 1.0f : 0.0f;
    buf[26] = static_cast<float>(t.activeScene);
    buf[27] = static_cast<float>(t.scenePassCount);
    buf[28] = static_cast<float>(t.loopPassCount);

    for (int i = 0; i < pixelabe::kTotalTracks; ++i) buf[29 + i] = t.trackPeaks[i];
    for (int l = 0; l < pixelabe::kAudioLayers; ++l) buf[37 + l] = static_cast<float>(t.layerStates[l]);
    for (int l = 0; l < pixelabe::kAudioLayers; ++l) buf[43 + l] = static_cast<float>(t.layerBars[l]);

    jfloatArray out = env->NewFloatArray(kLen);
    if (out) env->SetFloatArrayRegion(out, 0, kLen, buf);
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeGetLayerPeaks(JNIEnv* env, jobject, jint layer) {
    const auto p = engine().getLayerPeaks(layer);
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(p.size()));
    if (out && !p.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(p.size()), p.data());
    return out;
}

// WAV Save/Load & Offline Export
JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeSaveLayerWav(JNIEnv* env, jobject, jint layer, jstring path) {
    return engine().saveLayerWav(layer, jstrToStd(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeLoadLayerWav(JNIEnv* env, jobject, jint layer, jstring path, jint barsHint, jfloat bpmHint) {
    return engine().loadLayerWav(layer, jstrToStd(env, path), barsHint, bpmHint) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExportMixdown(
    JNIEnv* env, jobject, jstring path, jboolean useArrange, jint fallbackBars) {
    return engine().exportMixdownWav(jstrToStd(env, path), useArrange == JNI_TRUE, fallbackBars) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_pixelabe_daw_audio_NativeEngine_nativeExportStem(
    JNIEnv* env, jobject, jint trackIdx, jstring path, jboolean useArrange, jint fallbackBars) {
    return engine().exportTrackStemWav(trackIdx, jstrToStd(env, path), useArrange == JNI_TRUE, fallbackBars) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
