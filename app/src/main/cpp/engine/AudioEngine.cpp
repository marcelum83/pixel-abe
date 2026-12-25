#include "engine/AudioEngine.h"

#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "PixelABE", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "PixelABE", __VA_ARGS__)

namespace pixelabe {

namespace {
inline float softClip(float x) noexcept {
    if (x > 1.5f) return 1.0f;
    if (x < -1.5f) return -1.0f;
    return x - (x * x * x) * (4.0f / 27.0f);
}

inline void writeLe16(std::ofstream& out, uint16_t v) {
    char b[2] = {static_cast<char>(v & 0xFF), static_cast<char>((v >> 8) & 0xFF)};
    out.write(b, 2);
}

inline void writeLe32(std::ofstream& out, uint32_t v) {
    char b[4] = {
        static_cast<char>(v & 0xFF),
        static_cast<char>((v >> 8) & 0xFF),
        static_cast<char>((v >> 16) & 0xFF),
        static_cast<char>((v >> 24) & 0xFF),
    };
    out.write(b, 4);
}

inline uint16_t readLe16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

inline uint32_t readLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}
} // namespace

AudioEngine::AudioEngine() {
    allocatePools(48000);
}

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::allocatePools(int32_t sr) {
    const size_t maxLayerFrames = static_cast<size_t>(sr) * kMaxLayerSeconds;
    for (int l = 0; l < kAudioLayers; ++l) {
        if (layers_[l].samples.size() != maxLayerFrames) {
            layers_[l].samples.assign(maxLayerFrames, 0.0f);
        }
    }
    if (undoSamples_.size() != maxLayerFrames) {
        undoSamples_.assign(maxLayerFrames, 0.0f);
    }
    for (int t = 0; t < kTotalTracks; ++t) {
        tracks_[t].fx.prepare(sr);
    }
    drums_.prepare(sr);
    synth_.prepare(sr);
    inputScratch_.resize(8192, 0.0f);
    monoScratch_.resize(4096, 0.0f);
}

bool AudioEngine::start(int32_t inputDeviceId, int32_t outputDeviceId, int32_t inputChannelMode, bool outputIsBuiltInSpeaker) {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    stop();

    outputIsSpeaker_.store(outputIsBuiltInSpeaker, std::memory_order_relaxed);
    inputChannelMode_.store(inputChannelMode, std::memory_order_relaxed);
    if (outputIsBuiltInSpeaker) {
        for (auto& tr : tracks_) tr.monitorEnabled.store(false, std::memory_order_relaxed);
    }

    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    if (outputDeviceId > 0) outBuilder.setDeviceId(outputDeviceId);

    oboe::Result outRes = outBuilder.openStream(outStream_);
    if (outRes != oboe::Result::OK || !outStream_) {
        outBuilder.setSharingMode(oboe::SharingMode::Shared);
        outRes = outBuilder.openStream(outStream_);
        if (outRes != oboe::Result::OK || !outStream_) {
            LOGE("Failed to open output stream: %s", oboe::convertToText(outRes));
            return false;
        }
    }

    const int32_t sr = outStream_->getSampleRate();
    const int32_t burst = std::max(64, outStream_->getFramesPerBurst());
    outStream_->setBufferSizeInFrames(burst * 2);

    sampleRate_.store(sr, std::memory_order_relaxed);
    framesPerBurst_.store(burst, std::memory_order_relaxed);
    clock_.configure(sr);
    allocatePools(sr);
    inputRing_.clear();

    const int32_t inCh = (inputChannelMode == static_cast<int32_t>(InputChannelMode::MonoLeft)) ? 1 : 2;
    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setSampleRate(sr)
        ->setChannelCount(inCh)
        ->setInputPreset(oboe::InputPreset::VoicePerformance);
    if (inputDeviceId > 0) inBuilder.setDeviceId(inputDeviceId);

    oboe::Result inRes = inBuilder.openStream(inStream_);
    if (inRes != oboe::Result::OK || !inStream_) {
        inBuilder.setChannelCount(1);
        inRes = inBuilder.openStream(inStream_);
    }

    if (inRes == oboe::Result::OK && inStream_) {
        inStream_->requestStart();
        LOGI("Oboe input open: sr=%d ch=%d burst=%d api=%s",
             inStream_->getSampleRate(),
             inStream_->getChannelCount(),
             inStream_->getFramesPerBurst(),
             oboe::convertToText(inStream_->getAudioApi()));
    } else {
        LOGE("Oboe input failed (playback still active): %s", oboe::convertToText(inRes));
        inStream_.reset();
    }

    const oboe::Result startRes = outStream_->requestStart();
    if (startRes != oboe::Result::OK) {
        LOGE("Failed to start output stream: %s", oboe::convertToText(startRes));
        stop();
        return false;
    }

    const float estMs = (static_cast<float>(outStream_->getBufferSizeInFrames()) / static_cast<float>(sr)) * 1000.0f * 2.0f;
    estimatedLatencyMs_.store(estMs, std::memory_order_relaxed);
    running_.store(true, std::memory_order_release);
    LOGI("Oboe output started: sr=%d burst=%d api=%s estLatency=%.1fms",
         sr, burst, oboe::convertToText(outStream_->getAudioApi()), estMs);
    return true;
}

void AudioEngine::stop() {
    running_.store(false, std::memory_order_release);
    if (inStream_) {
        inStream_->requestStop();
        inStream_->close();
        inStream_.reset();
    }
    if (outStream_) {
        outStream_->requestStop();
        outStream_->close();
        outStream_.reset();
    }
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    LOGE("Oboe stream error after close: %s", oboe::convertToText(error));
    running_.store(false, std::memory_order_release);
}

// ── Transport & Groove Metronome ───────────────────────────────────────────

void AudioEngine::setPlaying(bool play) {
    if (play) {
        if (!clock_.isPlaying()) {
            clock_.start(false);
        }
    } else {
        stopTransport();
    }
}

void AudioEngine::stopTransport() {
    const int rl = recLayer_.load(std::memory_order_acquire);
    if (rl >= 0 && rl < kAudioLayers) {
        if (layers_[rl].state.load(std::memory_order_relaxed) == static_cast<int32_t>(LayerState::Recording)) {
            finalizeLayerRecording(rl, true);
        } else {
            layers_[rl].state.store(
                layers_[rl].lengthFrames.load(std::memory_order_relaxed) > 0
                    ? static_cast<int32_t>(LayerState::Stopped)
                    : static_cast<int32_t>(LayerState::Empty),
                std::memory_order_release);
        }
    }
    recLayer_.store(-1, std::memory_order_release);
    recWaitingForBoundary_.store(false, std::memory_order_release);
    recManualStop_.store(false, std::memory_order_release);
    arrangeMode_.store(false, std::memory_order_release);
    clock_.stop();
}

void AudioEngine::setBpm(float bpm) { clock_.setBpm(bpm); }
void AudioEngine::setLoopBars(int bars) { clock_.setLoopBars(bars); }
void AudioEngine::setTimeSignature(int beatsPerBar) { clock_.setTimeSignature(beatsPerBar); }
void AudioEngine::setCountInBars(int bars) { clock_.setCountInBars(bars); }
void AudioEngine::setMetronome(bool enabled) { clock_.setMetronome(enabled); }
void AudioEngine::setMetronomeVolume(float vol) { clock_.setMetronomeVolume(vol); }
void AudioEngine::setClickStyle(int style) { clock_.setClickStyle(style); }
void AudioEngine::setAccentFirstBeat(bool accent) { clock_.setAccentFirstBeat(accent); }
void AudioEngine::setSwing(float swing) { clock_.setSwing(swing); }

void AudioEngine::setLatencyCompMs(float ms) {
    const float clamped = std::clamp(ms, 0.0f, 150.0f);
    const int32_t sr = sampleRate_.load(std::memory_order_relaxed);
    latencyCompSamples_.store(static_cast<int32_t>(std::lround((clamped / 1000.0f) * sr)), std::memory_order_relaxed);
}

void AudioEngine::setMasterGain(float gain) { masterGain_.store(std::clamp(gain, 0.0f, 1.5f), std::memory_order_relaxed); }
void AudioEngine::setInputGain(float gain) { inputGain_.store(std::clamp(gain, 0.25f, 8.0f), std::memory_order_relaxed); }

// ── Track Mix & Guitar FX ──────────────────────────────────────────────────

void AudioEngine::setTrackGain(int track, float gain) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].gain.store(std::clamp(gain, 0.0f, 1.5f), std::memory_order_relaxed);
}

void AudioEngine::setTrackPan(int track, float pan) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].pan.store(std::clamp(pan, -1.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setTrackMute(int track, bool muted) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].muted.store(muted, std::memory_order_relaxed);
}

void AudioEngine::setTrackSolo(int track, bool solo) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].solo.store(solo, std::memory_order_relaxed);
}

void AudioEngine::setTrackMonitor(int track, bool monitor) {
    if (track < 0 || track >= kAudioLayers) return;
    if (outputIsSpeaker_.load(std::memory_order_relaxed)) {
        tracks_[track].monitorEnabled.store(false, std::memory_order_relaxed);
        return;
    }
    tracks_[track].monitorEnabled.store(monitor, std::memory_order_relaxed);
}

void AudioEngine::setTrackFxParam(int track, int paramId, float value) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].fx.setParam(paramId, value);
}

// ── JAM Layer Recording, Auto-Looping & Undo ───────────────────────────────

void AudioEngine::snapshotForUndo(int layerIdx) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    const auto& layer = layers_[layerIdx];
    const int32_t len = layer.lengthFrames.load(std::memory_order_relaxed);
    if (len > 0 && static_cast<size_t>(len) <= undoSamples_.size()) {
        std::memcpy(undoSamples_.data(), layer.samples.data(), static_cast<size_t>(len) * sizeof(float));
    }
    undoLayerIdx_.store(layerIdx, std::memory_order_relaxed);
    undoLengthFrames_.store(len, std::memory_order_relaxed);
    undoLengthBars_.store(layer.lengthBars.load(std::memory_order_relaxed), std::memory_order_relaxed);
    undoPrevState_.store(layer.state.load(std::memory_order_relaxed), std::memory_order_release);
}

void AudioEngine::beginLayerCapture(int layerIdx) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    auto& layer = layers_[layerIdx];
    const bool overdub = recOverdubMode_.load(std::memory_order_relaxed) &&
                         layer.lengthFrames.load(std::memory_order_relaxed) > 0;
    layer.overdubActive = overdub;
    layer.recCursor = 0;
    if (overdub) {
        layer.targetRecFrames = layer.lengthFrames.load(std::memory_order_relaxed);
    } else if (clock_.isFreeLength()) {
        layer.targetRecFrames = static_cast<int64_t>(layer.samples.size());
    } else {
        layer.targetRecFrames = std::min<int64_t>(clock_.samplesPerLoop(), static_cast<int64_t>(layer.samples.size()));
    }
    layer.state.store(static_cast<int32_t>(LayerState::Recording), std::memory_order_release);
}

void AudioEngine::recordLayer(int layerIdx, bool overdubMode) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    arrangeMode_.store(false, std::memory_order_release);

    const int curRec = recLayer_.load(std::memory_order_acquire);
    // If already recording this layer, close loop cleanly right now (essential for FREE mode or early punch-out)
    if (curRec == layerIdx) {
        recManualStop_.store(true, std::memory_order_release);
        return;
    }

    snapshotForUndo(layerIdx);
    recLayer_.store(layerIdx, std::memory_order_release);
    recOverdubMode_.store(overdubMode, std::memory_order_release);
    recManualStop_.store(false, std::memory_order_release);

    if (!clock_.isPlaying()) {
        layers_[layerIdx].state.store(static_cast<int32_t>(LayerState::CountIn), std::memory_order_release);
        recWaitingForBoundary_.store(false, std::memory_order_release);
        clock_.start(true);
        if (clock_.countInBars() == 0) {
            beginLayerCapture(layerIdx);
        }
    } else {
        // Keep jam running uninterrupted; arm layer for next bar/loop start!
        layers_[layerIdx].state.store(static_cast<int32_t>(LayerState::CountIn), std::memory_order_release);
        recWaitingForBoundary_.store(true, std::memory_order_release);
    }
}

void AudioEngine::toggleLayerPlay(int layerIdx) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    auto& layer = layers_[layerIdx];
    const auto st = static_cast<LayerState>(layer.state.load(std::memory_order_acquire));
    if (st == LayerState::Playing) {
        layer.state.store(static_cast<int32_t>(LayerState::Stopped), std::memory_order_release);
    } else if (st == LayerState::Stopped && layer.lengthFrames.load(std::memory_order_relaxed) > 0) {
        layer.state.store(static_cast<int32_t>(LayerState::Playing), std::memory_order_release);
        if (!clock_.isPlaying()) clock_.start(false);
    }
}

void AudioEngine::clearLayer(int layerIdx) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    if (recLayer_.load(std::memory_order_acquire) == layerIdx) {
        recLayer_.store(-1, std::memory_order_release);
        recWaitingForBoundary_.store(false, std::memory_order_release);
    }
    snapshotForUndo(layerIdx);
    auto& layer = layers_[layerIdx];
    layer.state.store(static_cast<int32_t>(LayerState::Empty), std::memory_order_release);
    layer.lengthFrames.store(0, std::memory_order_release);
    layer.lengthBars.store(0, std::memory_order_release);
    layer.peaks.fill(0.0f);
}

bool AudioEngine::undoLastRecording() {
    const int idx = undoLayerIdx_.exchange(-1, std::memory_order_acq_rel);
    if (idx < 0 || idx >= kAudioLayers) return false;

    auto& layer = layers_[idx];
    const int32_t prevLen = undoLengthFrames_.load(std::memory_order_relaxed);
    const int32_t prevBars = undoLengthBars_.load(std::memory_order_relaxed);
    const int32_t prevState = undoPrevState_.load(std::memory_order_acquire);

    if (prevLen > 0 && static_cast<size_t>(prevLen) <= layer.samples.size()) {
        std::memcpy(layer.samples.data(), undoSamples_.data(), static_cast<size_t>(prevLen) * sizeof(float));
        layer.lengthFrames.store(prevLen, std::memory_order_release);
        layer.lengthBars.store(prevBars, std::memory_order_release);
        recomputePeaks(layer.samples, prevLen, layer.peaks);
        const int32_t restored = (prevState == static_cast<int32_t>(LayerState::Stopped))
            ? static_cast<int32_t>(LayerState::Stopped)
            : static_cast<int32_t>(LayerState::Playing);
        layer.state.store(restored, std::memory_order_release);
    } else {
        layer.lengthFrames.store(0, std::memory_order_release);
        layer.lengthBars.store(0, std::memory_order_release);
        layer.peaks.fill(0.0f);
        layer.state.store(static_cast<int32_t>(LayerState::Empty), std::memory_order_release);
    }
    return true;
}

// ── Drums & Poly Synth ─────────────────────────────────────────────────────

void AudioEngine::setDrumEnabled(bool enabled) { drums_.setEnabled(enabled); }
void AudioEngine::setDrumStep(int pad, int step, bool active) { drums_.setStep(0, pad, step, active); }
void AudioEngine::triggerDrumPad(int pad, float velocity) { drums_.triggerPad(pad, velocity); }
void AudioEngine::clearDrums() { drums_.clearScene(0); }
void AudioEngine::clearDrumPadSample(int pad) { drums_.clearPadSample(pad); }

bool AudioEngine::loadDrumPadWav(int pad, const std::string& wavPath) {
    std::vector<float> mono;
    if (!readMonoWavResampled(wavPath, mono, sampleRate_.load(std::memory_order_relaxed) * 4)) return false;
    drums_.loadPadSample(pad, std::move(mono));
    return true;
}

void AudioEngine::setSynthEnabled(bool enabled) { synth_.setEnabled(enabled); }

void AudioEngine::setSynthParam(int paramId, float value) {
    switch (paramId) {
        case 0: synth_.setWaveMix(value); break;
        case 1: synth_.setCutoff(value); break;
        case 2: synth_.setDecay(value); break;
        case 3: synth_.setDrive(value); break;
        default: break;
    }
}

void AudioEngine::setSynthSeqStep(int step, int midiNote) { synth_.setSeqStep(0, step, midiNote); }
void AudioEngine::clearSynth() { synth_.clearScene(0); }
void AudioEngine::synthNoteOn(int midiNote, float velocity) { synth_.triggerNote(midiNote, velocity); }
void AudioEngine::synthNoteOff(int midiNote) { synth_.releaseNote(midiNote); }

// ── Non-Destructive ARRANGE Timeline ───────────────────────────────────────

void AudioEngine::setArrangeClips(const std::vector<ArrangeClip>& clips, int totalBars) {
    const int nextBuf = 1 - activeArrangeBuf_.load(std::memory_order_acquire);
    const int count = std::min(static_cast<int>(clips.size()), kMaxArrangeClips);
    for (int i = 0; i < count; ++i) {
        arrangeClips_[nextBuf][i] = clips[i];
    }
    arrangeClipCounts_[nextBuf] = count;
    arrangeTotalBars_[nextBuf] = std::max(4, totalBars);
    activeArrangeBuf_.store(nextBuf, std::memory_order_release);
}

void AudioEngine::startArrangePlayback(int startBar) {
    recLayer_.store(-1, std::memory_order_release);
    recWaitingForBoundary_.store(false, std::memory_order_release);
    const int buf = activeArrangeBuf_.load(std::memory_order_acquire);
    const int clampedBar = std::clamp(startBar, 0, std::max(0, arrangeTotalBars_[buf] - 1));
    arrangeSamplePos_ = static_cast<int64_t>(clampedBar) * clock_.samplesPerBar();
    arrangeMode_.store(true, std::memory_order_release);
    clock_.start(false);
}

void AudioEngine::exitArrangeMode() {
    arrangeMode_.store(false, std::memory_order_release);
}

// ── Real-Time Audio Callback (Zero Allocations) ────────────────────────────

void AudioEngine::drainInputStream(int32_t numFrames) {
    if (!inStream_) return;
    const int32_t ch = std::max(1, inStream_->getChannelCount());
    const int32_t framesToRead = std::min<int32_t>(numFrames * 2, static_cast<int32_t>(inputScratch_.size()) / ch);
    auto res = inStream_->read(inputScratch_.data(), framesToRead, 0);
    if (!res || res.value() <= 0) return;

    const int32_t got = res.value();
    const auto mode = static_cast<InputChannelMode>(inputChannelMode_.load(std::memory_order_relaxed));
    const float inGain = inputGain_.load(std::memory_order_relaxed);
    float pk = 0.0f;
    for (int32_t i = 0; i < got; ++i) {
        float s = 0.0f;
        if (ch == 1) {
            s = inputScratch_[i];
        } else {
            const float l = inputScratch_[i * 2];
            const float r = inputScratch_[i * 2 + 1];
            s = (mode == InputChannelMode::MonoRight) ? r :
                (mode == InputChannelMode::MonoLeft ? l : 0.5f * (l + r));
        }
        s = std::clamp(s * inGain, -1.0f, 1.0f);
        pk = std::max(pk, std::fabs(s));
        monoScratch_[i] = s;
    }
    inputRing_.write(monoScratch_.data(), static_cast<size_t>(got));
    inputPeak_.store(std::max(pk, inputPeak_.load(std::memory_order_relaxed) * 0.85f), std::memory_order_relaxed);
}

void AudioEngine::recomputePeaks(const std::vector<float>& samples, int32_t length, std::array<float, kWaveformBins>& outPeaks) {
    if (length <= 0) {
        outPeaks.fill(0.0f);
        return;
    }
    const int32_t binSize = std::max(1, length / kWaveformBins);
    for (int b = 0; b < kWaveformBins; ++b) {
        const int32_t s0 = b * binSize;
        const int32_t s1 = std::min(length, s0 + binSize);
        float mx = 0.0f;
        for (int32_t i = s0; i < s1; i += 4) {
            mx = std::max(mx, std::fabs(samples[i]));
        }
        outPeaks[b] = std::min(1.0f, mx);
    }
}

void AudioEngine::finalizeLayerRecording(int layerIdx, bool manualStop) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return;
    auto& layer = layers_[layerIdx];
    const int64_t rawFrames = layer.overdubActive ? layer.targetRecFrames : layer.recCursor;
    if (rawFrames <= 64) {
        layer.state.store(static_cast<int32_t>(LayerState::Empty), std::memory_order_release);
        recLayer_.store(-1, std::memory_order_release);
        return;
    }

    const int64_t spb = std::max<int64_t>(1, clock_.samplesPerBar());
    int32_t finalFrames = static_cast<int32_t>(rawFrames);
    int32_t bars = std::max(1, static_cast<int32_t>(std::llround(static_cast<double>(rawFrames) / static_cast<double>(spb))));

    if (!layer.overdubActive) {
        // Snap cleanly to whole bar boundary (for FREE mode or manual stop)
        if (clock_.isFreeLength() || manualStop) {
            finalFrames = static_cast<int32_t>(std::min<int64_t>(
                static_cast<int64_t>(bars) * spb,
                static_cast<int64_t>(layer.samples.size())));
            // If user stopped slightly before the bar ended, zero-pad tail smoothly
            if (rawFrames < finalFrames) {
                std::fill(layer.samples.begin() + rawFrames, layer.samples.begin() + finalFrames, 0.0f);
            }
            // If this is the first recorded layer in FREE mode, lock master loop length to it!
            bool anyOther = false;
            for (int i = 0; i < kAudioLayers; ++i) {
                if (i != layerIdx && layers_[i].lengthFrames.load(std::memory_order_relaxed) > 0) {
                    anyOther = true;
                    break;
                }
            }
            if (clock_.isFreeLength() && !anyOther) {
                clock_.setLoopBars(std::clamp(bars, 1, 32));
            }
        }

        // Apply latency compensation shift left + 128-sample click-free loop crossfade
        const int32_t trim = std::clamp(latencyCompSamples_.load(std::memory_order_relaxed), 0, std::max(0, finalFrames / 8));
        if (trim > 0 && finalFrames > trim) {
            std::memmove(layer.samples.data(), layer.samples.data() + trim, static_cast<size_t>(finalFrames - trim) * sizeof(float));
            std::fill(layer.samples.begin() + (finalFrames - trim), layer.samples.begin() + finalFrames, 0.0f);
        }
        const int32_t fade = std::min(128, finalFrames / 8);
        for (int32_t i = 0; i < fade; ++i) {
            const float g = static_cast<float>(i) / static_cast<float>(fade);
            layer.samples[i] *= g;
            layer.samples[finalFrames - 1 - i] *= g;
        }
        layer.lengthFrames.store(finalFrames, std::memory_order_release);
        layer.lengthBars.store(bars, std::memory_order_release);
    }

    recomputePeaks(layer.samples, layer.lengthFrames.load(std::memory_order_relaxed), layer.peaks);
    layer.overdubActive = false;
    layer.state.store(static_cast<int32_t>(LayerState::Playing), std::memory_order_release);
    recLayer_.store(-1, std::memory_order_release);
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream*,
    void* audioData,
    int32_t numFrames) {
    auto* out = static_cast<float*>(audioData);
    drainInputStream(numFrames);

    const bool speakerGuard = outputIsSpeaker_.load(std::memory_order_relaxed);
    const float masterG = masterGain_.load(std::memory_order_relaxed);
    const float bpm = clock_.bpm();
    const bool isArrange = arrangeMode_.load(std::memory_order_acquire);

    bool anySolo = false;
    for (int t = 0; t < kTotalTracks; ++t) {
        if (tracks_[t].solo.load(std::memory_order_relaxed)) {
            anySolo = true;
            break;
        }
    }

    std::array<float, kTotalTracks> trPeaks{};
    float outPkL = 0.0f, outPkR = 0.0f;

    const int arrBuf = activeArrangeBuf_.load(std::memory_order_acquire);
    const int arrCount = arrangeClipCounts_[arrBuf];
    const int arrTotalBars = std::max(1, arrangeTotalBars_[arrBuf]);
    const int64_t spb = std::max<int64_t>(1, clock_.samplesPerBar());
    const int64_t arrTotalSamples = static_cast<int64_t>(arrTotalBars) * spb;

    for (int32_t f = 0; f < numFrames; ++f) {
        float micIn = 0.0f;
        inputRing_.read(&micIn, 1);

        const auto tick = clock_.advanceOneSample();

        // Trigger step instruments on new 16th subdivision
        if (clock_.isPlaying() && !tick.isCountIn && tick.step16 >= 0) {
            telemetryStep16_.store(tick.step16, std::memory_order_relaxed);
            if (!isArrange) {
                drums_.onStepTick(0, tick.step16);
                synth_.onStepTick(0, tick.step16);
            } else {
                const int curBar = static_cast<int>(arrangeSamplePos_ / spb);
                bool drumHere = false, synthHere = false;
                for (int c = 0; c < arrCount; ++c) {
                    const auto& cl = arrangeClips_[arrBuf][c];
                    if (curBar >= cl.startBar && curBar < cl.startBar + cl.lengthBars) {
                        if (cl.trackIdx == kDrumTrackIdx) drumHere = true;
                        if (cl.trackIdx == kSynthTrackIdx) synthHere = true;
                    }
                }
                if (drumHere) drums_.onStepTick(0, tick.step16);
                if (synthHere) synth_.onStepTick(0, tick.step16);
            }
        }

        // Recording state transitions (count-in finish, bar-aligned punch-in, or manual stop)
        const int rl = recLayer_.load(std::memory_order_acquire);
        if (rl >= 0 && rl < kAudioLayers) {
            if (tick.countInFinished) {
                beginLayerCapture(rl);
            } else if (recWaitingForBoundary_.load(std::memory_order_acquire) && tick.barBoundary) {
                recWaitingForBoundary_.store(false, std::memory_order_release);
                beginLayerCapture(rl);
            } else if (recManualStop_.exchange(false, std::memory_order_acq_rel)) {
                if (layers_[rl].state.load(std::memory_order_relaxed) == static_cast<int32_t>(LayerState::Recording)) {
                    finalizeLayerRecording(rl, true);
                } else {
                    layers_[rl].state.store(
                        layers_[rl].lengthFrames.load(std::memory_order_relaxed) > 0
                            ? static_cast<int32_t>(LayerState::Stopped)
                            : static_cast<int32_t>(LayerState::Empty),
                        std::memory_order_release);
                    recLayer_.store(-1, std::memory_order_release);
                }
            }
        }

        float mixL = tick.clickSample;
        float mixR = tick.clickSample;

        // 1. Audio Layers (0..5)
        for (int t = 0; t < kAudioLayers; ++t) {
            auto& tr = tracks_[t];
            auto& layer = layers_[t];
            const bool audible = anySolo ? tr.solo.load(std::memory_order_relaxed) : !tr.muted.load(std::memory_order_relaxed);
            const float targetGain = audible ? tr.gain.load(std::memory_order_relaxed) : 0.0f;
            tr.smoothedGain += 0.005f * (targetGain - tr.smoothedGain);

            float sig = 0.0f;
            const auto st = static_cast<LayerState>(layer.state.load(std::memory_order_relaxed));

            if (!isArrange) {
                if (clock_.isPlaying() && !tick.isCountIn) {
                    if (st == LayerState::Recording) {
                        if (layer.recCursor < layer.targetRecFrames) {
                            if (layer.overdubActive) {
                                const float existing = layer.samples[layer.recCursor];
                                sig = existing;
                                layer.samples[layer.recCursor] = std::clamp(existing + micIn, -1.0f, 1.0f);
                            } else {
                                layer.samples[layer.recCursor] = micIn;
                            }
                            ++layer.recCursor;
                            if ((layer.recCursor & 2047) == 0) {
                                recomputePeaks(layer.samples, static_cast<int32_t>(layer.recCursor), layer.peaks);
                            }
                            if (layer.recCursor >= layer.targetRecFrames) {
                                finalizeLayerRecording(t, false);
                            }
                        }
                    } else if (st == LayerState::Playing) {
                        const int32_t len = layer.lengthFrames.load(std::memory_order_relaxed);
                        if (len > 0) {
                            // Phase-locked to master clock so all 4/8/16/32-bar loops stay sample-tight!
                            const int64_t pos = clock_.totalSamplesElapsed() % len;
                            sig = layer.samples[pos];
                        }
                    }
                }
            } else if (clock_.isPlaying()) {
                // Non-Destructive ARRANGE Timeline playback
                const int curBar = static_cast<int>(arrangeSamplePos_ / spb);
                const int32_t layerLen = layer.lengthFrames.load(std::memory_order_relaxed);
                if (layerLen > 0) {
                    for (int c = 0; c < arrCount; ++c) {
                        const auto& cl = arrangeClips_[arrBuf][c];
                        if (cl.trackIdx == t && curBar >= cl.startBar && curBar < cl.startBar + cl.lengthBars) {
                            const int64_t offsetInClip = arrangeSamplePos_ - static_cast<int64_t>(cl.startBar) * spb;
                            const int64_t srcPos = (static_cast<int64_t>(cl.trimStartBars) * spb + offsetInClip) % layerLen;
                            sig += layer.samples[srcPos] * cl.gain;
                        }
                    }
                }
            }

            // Live Guitar Monitor (unlocked automatically when headphones/USB-C interface detected)
            if (!speakerGuard && tr.monitorEnabled.load(std::memory_order_relaxed)) {
                sig += micIn;
            }

            float l = sig, r = sig;
            tr.fx.processSample(l, r, bpm);
            const float pan = tr.pan.load(std::memory_order_relaxed);
            const float gL = tr.smoothedGain * std::cos((pan + 1.0f) * 0.25f * 3.14159265f) * 1.4142f;
            const float gR = tr.smoothedGain * std::sin((pan + 1.0f) * 0.25f * 3.14159265f) * 1.4142f;
            l *= gL;
            r *= gR;
            trPeaks[t] = std::max(trPeaks[t], std::max(std::fabs(l), std::fabs(r)));
            mixL += l;
            mixR += r;
        }

        // 2. Track 6: 808 Drums / Sampler
        {
            auto& tr = tracks_[kDrumTrackIdx];
            const bool audible = anySolo ? tr.solo.load(std::memory_order_relaxed) : !tr.muted.load(std::memory_order_relaxed);
            tr.smoothedGain += 0.005f * ((audible ? tr.gain.load(std::memory_order_relaxed) : 0.0f) - tr.smoothedGain);
            const float d = drums_.renderSample();
            float l = d, r = d;
            tr.fx.processSample(l, r, bpm);
            l *= tr.smoothedGain;
            r *= tr.smoothedGain;
            trPeaks[kDrumTrackIdx] = std::max(trPeaks[kDrumTrackIdx], std::max(std::fabs(l), std::fabs(r)));
            mixL += l;
            mixR += r;
        }

        // 3. Track 7: 4-Voice Poly Synth
        {
            auto& tr = tracks_[kSynthTrackIdx];
            const bool audible = anySolo ? tr.solo.load(std::memory_order_relaxed) : !tr.muted.load(std::memory_order_relaxed);
            tr.smoothedGain += 0.005f * ((audible ? tr.gain.load(std::memory_order_relaxed) : 0.0f) - tr.smoothedGain);
            const float s = synth_.renderSample();
            float l = s, r = s;
            tr.fx.processSample(l, r, bpm);
            l *= tr.smoothedGain;
            r *= tr.smoothedGain;
            trPeaks[kSynthTrackIdx] = std::max(trPeaks[kSynthTrackIdx], std::max(std::fabs(l), std::fabs(r)));
            mixL += l;
            mixR += r;
        }

        if (isArrange && clock_.isPlaying()) {
            ++arrangeSamplePos_;
            if (arrangeSamplePos_ >= arrTotalSamples) {
                arrangeSamplePos_ = 0; // Loop full arrangement seamlessly
            }
        }

        mixL = softClip(mixL * masterG);
        mixR = softClip(mixR * masterG);
        outPkL = std::max(outPkL, std::fabs(mixL));
        outPkR = std::max(outPkR, std::fabs(mixR));
        out[f * 2] = mixL;
        out[f * 2 + 1] = mixR;
    }

    for (int t = 0; t < kTotalTracks; ++t) {
        const float prev = tracks_[t].peakMeter.load(std::memory_order_relaxed);
        tracks_[t].peakMeter.store(std::max(trPeaks[t], prev * 0.85f), std::memory_order_relaxed);
    }
    masterPeakL_.store(std::max(outPkL, masterPeakL_.load(std::memory_order_relaxed) * 0.85f), std::memory_order_relaxed);
    masterPeakR_.store(std::max(outPkR, masterPeakR_.load(std::memory_order_relaxed) * 0.85f), std::memory_order_relaxed);
    telemetryPlaying_.store(clock_.isPlaying(), std::memory_order_relaxed);
    telemetryCountIn_.store(clock_.isCountIn(), std::memory_order_relaxed);
    telemetryCountInBeat_.store(clock_.countInBeatRemaining(), std::memory_order_relaxed);
    telemetryBar_.store(clock_.currentBar(), std::memory_order_relaxed);
    telemetryBeat_.store(clock_.currentBeatInBar(), std::memory_order_relaxed);

    const float loopProg = (clock_.samplesPerLoop() > 0 && !clock_.isFreeLength())
        ? static_cast<float>(clock_.sampleInLoop()) / static_cast<float>(clock_.samplesPerLoop())
        : (spb > 0 ? static_cast<float>(clock_.totalSamplesElapsed() % spb) / static_cast<float>(spb) : 0.0f);
    telemetryLoopProgress_.store(loopProg, std::memory_order_relaxed);

    if (isArrange) {
        telemetryArrangeBar_.store(static_cast<int32_t>(arrangeSamplePos_ / spb), std::memory_order_relaxed);
        telemetryArrangeProgress_.store(
            arrTotalSamples > 0 ? static_cast<float>(arrangeSamplePos_) / static_cast<float>(arrTotalSamples) : 0.0f,
            std::memory_order_relaxed);
    }

    return oboe::DataCallbackResult::Continue;
}

EngineTelemetry AudioEngine::getTelemetry() const {
    EngineTelemetry t{};
    t.running = running_.load(std::memory_order_acquire);
    t.playing = telemetryPlaying_.load(std::memory_order_relaxed);
    t.isCountIn = telemetryCountIn_.load(std::memory_order_relaxed);
    t.countInBeat = telemetryCountInBeat_.load(std::memory_order_relaxed);
    t.bar = telemetryBar_.load(std::memory_order_relaxed);
    t.beat = telemetryBeat_.load(std::memory_order_relaxed);
    t.step16 = telemetryStep16_.load(std::memory_order_relaxed);
    t.loopProgress = telemetryLoopProgress_.load(std::memory_order_relaxed);
    t.bpm = clock_.bpm();
    t.loopBars = clock_.loopBars();
    t.freeLength = clock_.isFreeLength();
    t.sampleRate = sampleRate_.load(std::memory_order_relaxed);
    t.framesPerBurst = framesPerBurst_.load(std::memory_order_relaxed);
    t.estimatedLatencyMs = estimatedLatencyMs_.load(std::memory_order_relaxed);
    t.inputPeak = inputPeak_.load(std::memory_order_relaxed);
    t.masterPeakL = masterPeakL_.load(std::memory_order_relaxed);
    t.masterPeakR = masterPeakR_.load(std::memory_order_relaxed);
    t.arrangeMode = arrangeMode_.load(std::memory_order_relaxed);
    t.arrangeBar = telemetryArrangeBar_.load(std::memory_order_relaxed);
    t.arrangeProgress = telemetryArrangeProgress_.load(std::memory_order_relaxed);
    t.canUndo = undoLayerIdx_.load(std::memory_order_relaxed) >= 0;
    t.recordingLayer = recLayer_.load(std::memory_order_relaxed);

    for (int i = 0; i < kTotalTracks; ++i) t.trackPeaks[i] = tracks_[i].peakMeter.load(std::memory_order_relaxed);
    for (int l = 0; l < kAudioLayers; ++l) {
        t.layerStates[l] = layers_[l].state.load(std::memory_order_relaxed);
        t.layerBars[l] = layers_[l].lengthBars.load(std::memory_order_relaxed);
    }
    return t;
}

std::vector<float> AudioEngine::getLayerPeaks(int layerIdx) const {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return {};
    return std::vector<float>(layers_[layerIdx].peaks.begin(), layers_[layerIdx].peaks.end());
}

// ── WAV I/O & Offline Mixdown / Stems ──────────────────────────────────────

bool AudioEngine::writeMonoWav(const std::string& path, const float* data, int32_t frames) const {
    if (!data || frames <= 0) return false;
    const int32_t sr = sampleRate_.load(std::memory_order_relaxed);
    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    if (!out) return false;
    const uint32_t dataBytes = static_cast<uint32_t>(frames) * 2u;
    out.write("RIFF", 4);
    writeLe32(out, 36u + dataBytes);
    out.write("WAVEfmt ", 8);
    writeLe32(out, 16u);
    writeLe16(out, 1u);
    writeLe16(out, 1u);
    writeLe32(out, static_cast<uint32_t>(sr));
    writeLe32(out, static_cast<uint32_t>(sr) * 2u);
    writeLe16(out, 2u);
    writeLe16(out, 16u);
    out.write("data", 4);
    writeLe32(out, dataBytes);

    std::vector<int16_t> pcm(static_cast<size_t>(frames));
    for (int32_t i = 0; i < frames; ++i) {
        pcm[i] = static_cast<int16_t>(std::lround(std::clamp(data[i], -1.0f, 1.0f) * 32767.0f));
    }
    out.write(reinterpret_cast<const char*>(pcm.data()), static_cast<std::streamsize>(dataBytes));
    return out.good();
}

bool AudioEngine::readMonoWavResampled(const std::string& path, std::vector<float>& outSamples, int32_t maxFrames) const {
    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    if (bytes.size() < 44 || std::memcmp(bytes.data(), "RIFF", 4) != 0 || std::memcmp(bytes.data() + 8, "WAVE", 4) != 0) return false;

    uint16_t fmt = 1, ch = 1, bps = 16;
    uint32_t fileSr = 48000, dataOff = 0, dataSz = 0;
    size_t pos = 12;
    while (pos + 8 <= bytes.size()) {
        const uint32_t sz = readLe32(bytes.data() + pos + 4);
        if (std::memcmp(bytes.data() + pos, "fmt ", 4) == 0 && pos + 8 + 16 <= bytes.size()) {
            fmt = readLe16(bytes.data() + pos + 8);
            ch = readLe16(bytes.data() + pos + 10);
            fileSr = readLe32(bytes.data() + pos + 12);
            bps = readLe16(bytes.data() + pos + 22);
        } else if (std::memcmp(bytes.data() + pos, "data", 4) == 0) {
            dataOff = static_cast<uint32_t>(pos + 8);
            dataSz = std::min<uint32_t>(sz, static_cast<uint32_t>(bytes.size() - dataOff));
            break;
        }
        pos += 8 + sz + (sz & 1u);
    }
    if (dataOff == 0 || dataSz == 0 || ch == 0) return false;

    const int bytesPerSample = bps / 8;
    const int frameBytes = bytesPerSample * ch;
    if (frameBytes <= 0) return false;
    const int32_t srcFrames = static_cast<int32_t>(dataSz / frameBytes);
    std::vector<float> srcMono(static_cast<size_t>(srcFrames), 0.0f);

    for (int32_t i = 0; i < srcFrames; ++i) {
        float acc = 0.0f;
        for (uint16_t c = 0; c < ch; ++c) {
            const uint8_t* p = bytes.data() + dataOff + static_cast<size_t>(i) * frameBytes + static_cast<size_t>(c) * bytesPerSample;
            if (fmt == 3 && bps == 32) {
                float v = 0.0f;
                std::memcpy(&v, p, 4);
                acc += v;
            } else if (bps == 16) {
                acc += static_cast<float>(static_cast<int16_t>(readLe16(p))) / 32768.0f;
            } else if (bps == 24) {
                int32_t v = (static_cast<int32_t>(p[0]) | (static_cast<int32_t>(p[1]) << 8) | (static_cast<int32_t>(p[2]) << 16));
                if (v & 0x800000) v |= 0xFF000000;
                acc += static_cast<float>(v) / 8388608.0f;
            }
        }
        srcMono[i] = acc / static_cast<float>(ch);
    }

    const int32_t targetSr = sampleRate_.load(std::memory_order_relaxed);
    if (fileSr == static_cast<uint32_t>(targetSr) || fileSr == 0) {
        const int32_t keep = std::min(srcFrames, maxFrames);
        outSamples.assign(srcMono.begin(), srcMono.begin() + keep);
        return !outSamples.empty();
    }

    const double ratio = static_cast<double>(fileSr) / static_cast<double>(targetSr);
    const int32_t dstFrames = std::min(maxFrames, static_cast<int32_t>(static_cast<double>(srcFrames) / ratio));
    outSamples.resize(static_cast<size_t>(std::max(0, dstFrames)));
    for (int32_t i = 0; i < dstFrames; ++i) {
        const double sp = i * ratio;
        const int32_t i0 = std::min(srcFrames - 1, static_cast<int32_t>(sp));
        const int32_t i1 = std::min(srcFrames - 1, i0 + 1);
        const float frac = static_cast<float>(sp - i0);
        outSamples[i] = srcMono[i0] + (srcMono[i1] - srcMono[i0]) * frac;
    }
    return !outSamples.empty();
}

bool AudioEngine::saveLayerWav(int layerIdx, const std::string& path) const {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return false;
    const int32_t len = layers_[layerIdx].lengthFrames.load(std::memory_order_acquire);
    if (len <= 0) return false;
    return writeMonoWav(path, layers_[layerIdx].samples.data(), len);
}

bool AudioEngine::loadLayerWav(int layerIdx, const std::string& path, int barsHint) {
    if (layerIdx < 0 || layerIdx >= kAudioLayers) return false;
    std::vector<float> mono;
    if (!readMonoWavResampled(path, mono, static_cast<int32_t>(layers_[layerIdx].samples.size()))) return false;
    auto& layer = layers_[layerIdx];
    std::memcpy(layer.samples.data(), mono.data(), mono.size() * sizeof(float));
    const int32_t len = static_cast<int32_t>(mono.size());
    layer.lengthFrames.store(len, std::memory_order_release);
    const int64_t spb = std::max<int64_t>(1, clock_.samplesPerBar());
    const int32_t bars = (barsHint > 0) ? barsHint : std::max(1, static_cast<int32_t>(std::llround(static_cast<double>(len) / spb)));
    layer.lengthBars.store(bars, std::memory_order_release);
    recomputePeaks(layer.samples, len, layer.peaks);
    layer.state.store(static_cast<int32_t>(LayerState::Playing), std::memory_order_release);
    return true;
}

bool AudioEngine::exportMixdownWav(const std::string& path, bool useArrange, int fallbackBars) const {
    return renderOfflineWav(path, useArrange, fallbackBars, -1);
}

bool AudioEngine::exportTrackStemWav(int trackIndex, const std::string& path, bool useArrange, int fallbackBars) const {
    if (trackIndex < 0 || trackIndex >= kTotalTracks) return false;
    return renderOfflineWav(path, useArrange, fallbackBars, trackIndex);
}

bool AudioEngine::renderOfflineWav(const std::string& path, bool useArrange, int fallbackBars, int isolatedTrack) const {
    const int32_t sr = sampleRate_.load(std::memory_order_relaxed);
    const float bpm = clock_.bpm();
    const int64_t spb = std::max<int64_t>(1, clock_.samplesPerBar());

    const int arrBuf = activeArrangeBuf_.load(std::memory_order_acquire);
    const int arrCount = arrangeClipCounts_[arrBuf];
    const bool doArrange = useArrange && arrCount > 0;
    const int totalBars = doArrange ? std::max(1, arrangeTotalBars_[arrBuf]) : std::clamp(fallbackBars, 1, 32);
    const int64_t totalFrames = static_cast<int64_t>(totalBars) * spb;
    if (totalFrames <= 0) return false;

    std::array<TrackFxRack, kTotalTracks> fxCopies;
    for (int t = 0; t < kTotalTracks; ++t) {
        fxCopies[t].prepare(sr);
        const auto& sp = tracks_[t].fx.params;
        auto& dp = fxCopies[t].params;
        dp.eqLowDb.store(sp.eqLowDb.load(std::memory_order_relaxed));
        dp.eqMidDb.store(sp.eqMidDb.load(std::memory_order_relaxed));
        dp.eqHighDb.store(sp.eqHighDb.load(std::memory_order_relaxed));
        dp.filterCutoff.store(sp.filterCutoff.load(std::memory_order_relaxed));
        dp.filterReso.store(sp.filterReso.load(std::memory_order_relaxed));
        dp.ampMode.store(sp.ampMode.load(std::memory_order_relaxed));
        dp.drive.store(sp.drive.load(std::memory_order_relaxed));
        dp.comp.store(sp.comp.load(std::memory_order_relaxed));
        dp.chorusMix.store(sp.chorusMix.load(std::memory_order_relaxed));
        dp.phaserMix.store(sp.phaserMix.load(std::memory_order_relaxed));
        dp.delayMix.store(sp.delayMix.load(std::memory_order_relaxed));
        dp.delayFeedback.store(sp.delayFeedback.load(std::memory_order_relaxed));
        dp.delayDiv.store(sp.delayDiv.load(std::memory_order_relaxed));
        dp.reverbMix.store(sp.reverbMix.load(std::memory_order_relaxed));
        dp.reverbSize.store(sp.reverbSize.load(std::memory_order_relaxed));
    }

    DrumEngine offDrums;
    offDrums.prepare(sr);
    offDrums.setEnabled(drums_.isEnabled());
    for (int p = 0; p < kDrumPads; ++p)
        for (int st = 0; st < kDrumSteps; ++st)
            offDrums.setStep(0, p, st, drums_.getStep(0, p, st));

    PolySynth offSynth;
    offSynth.prepare(sr);
    offSynth.setEnabled(synth_.isEnabled());
    for (int st = 0; st < kSynthSteps; ++st)
        offSynth.setSeqStep(0, st, synth_.getSeqStep(0, st));

    bool anySolo = false;
    for (int t = 0; t < kTotalTracks; ++t)
        if (tracks_[t].solo.load(std::memory_order_relaxed)) { anySolo = true; break; }

    std::vector<int16_t> pcm;
    pcm.reserve(static_cast<size_t>(totalFrames) * 2u);
    const float masterG = masterGain_.load(std::memory_order_relaxed);
    int lastStep = -1;

    for (int64_t f = 0; f < totalFrames; ++f) {
        const int curBar = static_cast<int>(f / spb);
        const int step16 = static_cast<int>(((f % spb) * 16) / spb);
        if (step16 != lastStep) {
            lastStep = step16;
            bool runDrum = !doArrange, runSynth = !doArrange;
            if (doArrange) {
                for (int c = 0; c < arrCount; ++c) {
                    const auto& cl = arrangeClips_[arrBuf][c];
                    if (curBar >= cl.startBar && curBar < cl.startBar + cl.lengthBars) {
                        if (cl.trackIdx == kDrumTrackIdx) runDrum = true;
                        if (cl.trackIdx == kSynthTrackIdx) runSynth = true;
                    }
                }
            }
            if (runDrum) offDrums.onStepTick(0, step16);
            if (runSynth) offSynth.onStepTick(0, step16);
        }

        float mixL = 0.0f, mixR = 0.0f;

        for (int t = 0; t < kAudioLayers; ++t) {
            if (isolatedTrack >= 0 && isolatedTrack != t) continue;
            const bool audible = isolatedTrack >= 0 || (anySolo ? tracks_[t].solo.load() : !tracks_[t].muted.load());
            if (!audible) continue;
            const int32_t len = layers_[t].lengthFrames.load(std::memory_order_relaxed);
            if (len <= 0) continue;

            float sig = 0.0f;
            if (!doArrange) {
                if (layers_[t].state.load(std::memory_order_relaxed) == static_cast<int32_t>(LayerState::Playing)) {
                    sig = layers_[t].samples[f % len];
                }
            } else {
                for (int c = 0; c < arrCount; ++c) {
                    const auto& cl = arrangeClips_[arrBuf][c];
                    if (cl.trackIdx == t && curBar >= cl.startBar && curBar < cl.startBar + cl.lengthBars) {
                        const int64_t off = f - static_cast<int64_t>(cl.startBar) * spb;
                        const int64_t srcPos = (static_cast<int64_t>(cl.trimStartBars) * spb + off) % len;
                        sig += layers_[t].samples[srcPos] * cl.gain;
                    }
                }
            }
            float l = sig, r = sig;
            fxCopies[t].processSample(l, r, bpm);
            const float g = tracks_[t].gain.load(std::memory_order_relaxed);
            const float pan = tracks_[t].pan.load(std::memory_order_relaxed);
            mixL += l * g * std::cos((pan + 1.0f) * 0.25f * 3.14159265f) * 1.4142f;
            mixR += r * g * std::sin((pan + 1.0f) * 0.25f * 3.14159265f) * 1.4142f;
        }

        if (isolatedTrack < 0 || isolatedTrack == kDrumTrackIdx) {
            const float d = offDrums.renderSample();
            if (isolatedTrack >= 0 || (anySolo ? tracks_[kDrumTrackIdx].solo.load() : !tracks_[kDrumTrackIdx].muted.load())) {
                float l = d, r = d;
                fxCopies[kDrumTrackIdx].processSample(l, r, bpm);
                const float g = tracks_[kDrumTrackIdx].gain.load(std::memory_order_relaxed);
                mixL += l * g;
                mixR += r * g;
            }
        }

        if (isolatedTrack < 0 || isolatedTrack == kSynthTrackIdx) {
            const float s = offSynth.renderSample();
            if (isolatedTrack >= 0 || (anySolo ? tracks_[kSynthTrackIdx].solo.load() : !tracks_[kSynthTrackIdx].muted.load())) {
                float l = s, r = s;
                fxCopies[kSynthTrackIdx].processSample(l, r, bpm);
                const float g = tracks_[kSynthTrackIdx].gain.load(std::memory_order_relaxed);
                mixL += l * g;
                mixR += r * g;
            }
        }

        mixL = softClip(mixL * masterG);
        mixR = softClip(mixR * masterG);
        pcm.push_back(static_cast<int16_t>(std::lround(std::clamp(mixL, -1.0f, 1.0f) * 32767.0f)));
        pcm.push_back(static_cast<int16_t>(std::lround(std::clamp(mixR, -1.0f, 1.0f) * 32767.0f)));
    }

    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    if (!out) return false;
    const uint32_t dataBytes = static_cast<uint32_t>(pcm.size()) * 2u;
    out.write("RIFF", 4);
    writeLe32(out, 36u + dataBytes);
    out.write("WAVEfmt ", 8);
    writeLe32(out, 16u);
    writeLe16(out, 1u);
    writeLe16(out, 2u);
    writeLe32(out, static_cast<uint32_t>(sr));
    writeLe32(out, static_cast<uint32_t>(sr) * 4u);
    writeLe16(out, 4u);
    writeLe16(out, 16u);
    out.write("data", 4);
    writeLe32(out, dataBytes);
    out.write(reinterpret_cast<const char*>(pcm.data()), static_cast<std::streamsize>(dataBytes));
    return out.good();
}

} // namespace pixelabe
