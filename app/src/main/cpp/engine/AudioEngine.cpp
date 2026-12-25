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
inline float softLimit(float x) noexcept {
    // Smooth transparent master ceiling at ~0.95 (-0.45 dBFS)
    if (std::fabs(x) <= 0.85f) return x;
    return 0.85f + 0.12f * std::tanh((x - (x > 0 ? 0.85f : -0.85f)) / 0.12f) * (x > 0 ? 1.0f : -1.0f);
}

inline int16_t floatToPcm16(float x) noexcept {
    const float clamped = std::clamp(x, -1.0f, 1.0f);
    return static_cast<int16_t>(std::lrintf(clamped * 32767.0f));
}
} // namespace

AudioEngine::AudioEngine() {
    allocateClipPools(48000);
    inputScratch_.resize(4096 * 2, 0.0f);
    monoScratch_.resize(4096, 0.0f);
}

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::allocateClipPools(int32_t sampleRate) {
    const size_t maxFrames = static_cast<size_t>(std::max(44100, sampleRate)) * kMaxClipSeconds;
    for (auto& track : tracks_) {
        for (auto& clip : track.clips) {
            if (clip.samples.size() < maxFrames) {
                clip.samples.assign(maxFrames, 0.0f);
            }
        }
    }
}

bool AudioEngine::start(
    int32_t inputDeviceId,
    int32_t outputDeviceId,
    int32_t inputChannelMode,
    bool outputIsBuiltInSpeaker) {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    if (running_.load()) {
        stop();
    }

    outputIsSpeaker_.store(outputIsBuiltInSpeaker);
    inputChannelMode_.store(inputChannelMode);
    inputRing_.clear();

    // 1. Open Low-Latency Stereo Output Stream (AAudio fast path)
    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    if (outputDeviceId > 0) {
        outBuilder.setDeviceId(outputDeviceId);
    }

    oboe::Result outRes = outBuilder.openStream(outStream_);
    if (outRes != oboe::Result::OK) {
        // Fallback to Shared mode if Exclusive is busy
        outBuilder.setSharingMode(oboe::SharingMode::Shared);
        outRes = outBuilder.openStream(outStream_);
    }
    if (outRes != oboe::Result::OK || !outStream_) {
        LOGE("Failed to open Oboe output stream: %s", oboe::convertToText(outRes));
        return false;
    }

    const int32_t sr = outStream_->getSampleRate();
    const int32_t burst = std::max(64, outStream_->getFramesPerBurst());
    outStream_->setBufferSizeInFrames(burst * 2);

    sampleRate_.store(sr);
    framesPerBurst_.store(burst);
    clock_.configure(sr);
    allocateClipPools(sr);

    // 2. Open Low-Latency Input Stream matching the exact output sample rate
    const int32_t reqInChannels = (inputChannelMode == static_cast<int32_t>(InputChannelMode::MonoLeft))
        ? oboe::ChannelCount::Mono
        : oboe::ChannelCount::Stereo;

    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setSampleRate(sr)
        ->setChannelCount(reqInChannels)
        ->setInputPreset(oboe::InputPreset::VoicePerformance);
    if (inputDeviceId > 0) {
        inBuilder.setDeviceId(inputDeviceId);
    }

    oboe::Result inRes = inBuilder.openStream(inStream_);
    if (inRes != oboe::Result::OK) {
        inBuilder.setSharingMode(oboe::SharingMode::Shared);
        inBuilder.setInputPreset(oboe::InputPreset::Generic);
        inRes = inBuilder.openStream(inStream_);
    }
    if (inRes != oboe::Result::OK) {
        inBuilder.setChannelCount(oboe::ChannelCount::Mono);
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
        LOGE("Oboe input unavailable (%s); continuing playback-only.", oboe::convertToText(inRes));
        inStream_.reset();
    }

    // Estimate round-trip latency
    const float outMs = (static_cast<float>(outStream_->getBufferSizeInFrames()) / static_cast<float>(sr)) * 1000.0f;
    const float inMs = inStream_
        ? (static_cast<float>(inStream_->getFramesPerBurst() * 2) / static_cast<float>(sr)) * 1000.0f
        : 0.0f;
    estimatedLatencyMs_.store(outMs + inMs);

    running_.store(true);
    oboe::Result startRes = outStream_->requestStart();
    if (startRes != oboe::Result::OK) {
        LOGE("Failed to start Oboe output stream: %s", oboe::convertToText(startRes));
        running_.store(false);
        return false;
    }

    LOGI("Oboe output started: sr=%d burst=%d api=%s estLatency=%.1fms",
         sr, burst, oboe::convertToText(outStream_->getAudioApi()), outMs + inMs);
    return true;
}

void AudioEngine::stop() {
    running_.store(false);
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
    clock_.stop();
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result error) {
    LOGE("Oboe stream error after close: %s", oboe::convertToText(error));
    running_.store(false);
}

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
    const int rt = recTrack_.load();
    const int rs = recScene_.load();
    if (rt >= 0 && rs >= 0) {
        finalizeRecordingClip(rt, rs);
    }
    clock_.stop();
    for (auto& track : tracks_) {
        for (auto& clip : track.clips) {
            const auto st = static_cast<ClipState>(clip.state.load());
            if (st == ClipState::Playing || st == ClipState::QueuedPlay) {
                clip.state.store(static_cast<int32_t>(ClipState::Stopped));
                clip.playCursor = 0;
            } else if (st == ClipState::CountIn || st == ClipState::Recording) {
                clip.state.store(clip.lengthFrames.load() > 0
                    ? static_cast<int32_t>(ClipState::Stopped)
                    : static_cast<int32_t>(ClipState::Empty));
            }
            clip.quantizedStopPending = false;
        }
    }
}

void AudioEngine::setBpm(float bpm) { clock_.setBpm(bpm); }
void AudioEngine::setLoopBars(int bars) { clock_.setLoopBars(bars); }
void AudioEngine::setMetronome(bool enabled) { clock_.setMetronome(enabled); }
void AudioEngine::setMasterGain(float gain) { masterGain_.store(std::clamp(gain, 0.0f, 1.5f)); }
void AudioEngine::setInputGain(float gain) { inputGain_.store(std::clamp(gain, 0.25f, 6.0f)); }

void AudioEngine::setLatencyCompMs(float ms) {
    const float clamped = std::clamp(ms, 0.0f, 200.0f);
    latencyCompSamples_.store(static_cast<int32_t>((clamped / 1000.0f) * sampleRate_.load()));
}

void AudioEngine::setTrackGain(int track, float gain) {
    if (track < 0 || track >= kMaxTracks) return;
    tracks_[track].gain.store(std::clamp(gain, 0.0f, 1.5f));
}

void AudioEngine::setTrackPan(int track, float pan) {
    if (track < 0 || track >= kMaxTracks) return;
    tracks_[track].pan.store(std::clamp(pan, -1.0f, 1.0f));
}

void AudioEngine::setTrackMute(int track, bool muted) {
    if (track < 0 || track >= kMaxTracks) return;
    tracks_[track].muted.store(muted);
}

void AudioEngine::setTrackSolo(int track, bool solo) {
    if (track < 0 || track >= kMaxTracks) return;
    tracks_[track].solo.store(solo);
}

void AudioEngine::setTrackMonitor(int track, bool monitor) {
    if (track < 0 || track >= kMaxTracks) return;
    // Feedback guard: never allow raw mic passthrough on built-in speaker
    if (outputIsSpeaker_.load()) {
        tracks_[track].monitorEnabled.store(false);
        return;
    }
    tracks_[track].monitorEnabled.store(monitor);
}

void AudioEngine::tapClip(int track, int scene) {
    if (track < 0 || track >= kMaxTracks || scene < 0 || scene >= kMaxScenes) return;
    auto& tr = tracks_[track];
    auto& slot = tr.clips[scene];
    const auto st = static_cast<ClipState>(slot.state.load());

    // 1. Tapping a currently recording clip finishes it immediately and starts looping it
    if (st == ClipState::Recording) {
        recStopRequested_.store(true);
        return;
    }

    // 2. Tapping a CountIn slot cancels recording
    if (st == ClipState::CountIn) {
        recTrack_.store(-1);
        recScene_.store(-1);
        recQueuedForBar_.store(false);
        slot.state.store(static_cast<int32_t>(ClipState::Empty));
        return;
    }

    // 3. Tapping an EMPTY slot arms and begins quantized recording (with 4-beat count-in if stopped)
    if (st == ClipState::Empty) {
        // Stop any other playing clip in this track (Ableton 1-clip-per-track rule)
        for (int s = 0; s < kMaxScenes; ++s) {
            if (s != scene && static_cast<ClipState>(tr.clips[s].state.load()) == ClipState::Playing) {
                tr.clips[s].state.store(static_cast<int32_t>(ClipState::Stopped));
            }
        }
        slot.recCursor = 0;
        slot.targetRecFrames = std::min<int64_t>(clock_.samplesPerLoop(), static_cast<int64_t>(slot.samples.size()));
        recTrack_.store(track);
        recScene_.store(scene);
        recStopRequested_.store(false);

        if (!clock_.isPlaying()) {
            slot.state.store(static_cast<int32_t>(ClipState::CountIn));
            recQueuedForBar_.store(false);
            clock_.start(true); // 4-beat audible count-in -> record on Bar 1 Beat 1
        } else {
            slot.state.store(static_cast<int32_t>(ClipState::CountIn));
            recQueuedForBar_.store(true); // Wait for next bar boundary cleanly
        }
        return;
    }

    // 4. Tapping a PLAYING clip stops it cleanly
    if (st == ClipState::Playing) {
        slot.state.store(static_cast<int32_t>(ClipState::Stopped));
        slot.playCursor = 0;
        return;
    }

    // 5. Tapping a STOPPED clip launches it (immediately if stopped, or quantized to bar if running)
    if (st == ClipState::Stopped) {
        for (int s = 0; s < kMaxScenes; ++s) {
            if (s != scene) {
                const auto other = static_cast<ClipState>(tr.clips[s].state.load());
                if (other == ClipState::Playing || other == ClipState::QueuedPlay) {
                    tr.clips[s].state.store(static_cast<int32_t>(ClipState::Stopped));
                    tr.clips[s].playCursor = 0;
                }
            }
        }
        if (!clock_.isPlaying()) {
            slot.playCursor = 0;
            slot.state.store(static_cast<int32_t>(ClipState::Playing));
            clock_.start(false);
        } else {
            slot.state.store(static_cast<int32_t>(ClipState::QueuedPlay));
        }
    }
}

void AudioEngine::clearClip(int track, int scene) {
    if (track < 0 || track >= kMaxTracks || scene < 0 || scene >= kMaxScenes) return;
    if (recTrack_.load() == track && recScene_.load() == scene) {
        recTrack_.store(-1);
        recScene_.store(-1);
        recQueuedForBar_.store(false);
    }
    auto& slot = tracks_[track].clips[scene];
    slot.state.store(static_cast<int32_t>(ClipState::Empty));
    slot.lengthFrames.store(0);
    slot.playCursor = 0;
    slot.recCursor = 0;
    slot.peaks.fill(0.0f);
}

void AudioEngine::launchScene(int scene) {
    if (scene < 0 || scene >= kMaxScenes) return;
    const bool wasPlaying = clock_.isPlaying();
    bool anyFound = false;

    for (int t = 0; t < kMaxTracks; ++t) {
        auto& tr = tracks_[t];
        auto& target = tr.clips[scene];
        const bool hasAudio = target.lengthFrames.load() > 0;

        for (int s = 0; s < kMaxScenes; ++s) {
            if (s == scene) continue;
            const auto st = static_cast<ClipState>(tr.clips[s].state.load());
            if (st == ClipState::Playing || st == ClipState::QueuedPlay) {
                tr.clips[s].state.store(static_cast<int32_t>(ClipState::Stopped));
                tr.clips[s].playCursor = 0;
            }
        }
        if (hasAudio) {
            anyFound = true;
            if (!wasPlaying) {
                target.playCursor = 0;
                target.state.store(static_cast<int32_t>(ClipState::Playing));
            } else {
                target.state.store(static_cast<int32_t>(ClipState::QueuedPlay));
            }
        }
    }

    if (anyFound && !wasPlaying) {
        clock_.start(false);
    }
}

void AudioEngine::stopAllClips() {
    stopTransport();
}

void AudioEngine::drainInputStream(int32_t numFrames) {
    if (!inStream_) return;
    const int32_t inCh = std::max(1, inStream_->getChannelCount());
    const int32_t needed = std::min<int32_t>(numFrames, static_cast<int32_t>(monoScratch_.size()));
    if (static_cast<int32_t>(inputScratch_.size()) < needed * inCh) return;

    auto res = inStream_->read(inputScratch_.data(), needed, 0);
    if (!res || res.value() <= 0) return;

    const int32_t got = res.value();
    const auto mode = static_cast<InputChannelMode>(inputChannelMode_.load());
    const float inGain = inputGain_.load();
    float peak = 0.0f;

    for (int32_t i = 0; i < got; ++i) {
        float s = 0.0f;
        if (inCh == 1) {
            s = inputScratch_[i];
        } else {
            const float l = inputScratch_[i * inCh];
            const float r = inputScratch_[i * inCh + 1];
            if (mode == InputChannelMode::MonoRight) {
                s = r;
            } else if (mode == InputChannelMode::MonoSum || mode == InputChannelMode::Stereo) {
                s = 0.5f * (l + r);
            } else {
                s = l;
            }
        }
        s = softLimit(s * inGain);
        monoScratch_[i] = s;
        peak = std::max(peak, std::fabs(s));
    }
    inputPeak_.store(std::max(peak, inputPeak_.load() * 0.85f));
    inputRing_.write(monoScratch_.data(), static_cast<size_t>(got));
}

void AudioEngine::recomputeClipPeaks(ClipSlot& slot) {
    const int32_t len = slot.lengthFrames.load();
    slot.peaks.fill(0.0f);
    if (len <= 0) return;
    const int32_t binSize = std::max(1, len / kWaveformBins);
    for (int b = 0; b < kWaveformBins; ++b) {
        const int32_t start = b * binSize;
        if (start >= len) break;
        const int32_t end = std::min(len, start + binSize);
        float p = 0.0f;
        for (int32_t i = start; i < end; i += 4) {
            p = std::max(p, std::fabs(slot.samples[i]));
        }
        slot.peaks[b] = std::min(1.0f, p);
    }
}

void AudioEngine::finalizeRecordingClip(int track, int scene) {
    if (track < 0 || track >= kMaxTracks || scene < 0 || scene >= kMaxScenes) return;
    auto& slot = tracks_[track].clips[scene];
    int64_t recorded = slot.recCursor;

    // Apply optional latency compensation trim at start of recorded take
    const int32_t trim = std::min<int32_t>(latencyCompSamples_.load(), static_cast<int32_t>(std::max<int64_t>(0, recorded - 256)));
    if (trim > 0 && recorded > trim) {
        std::memmove(slot.samples.data(), slot.samples.data() + trim, static_cast<size_t>(recorded - trim) * sizeof(float));
        // Pad tail with short fade-out to preserve exact loop length
        const int64_t newTail = recorded - trim;
        for (int64_t i = newTail; i < recorded; ++i) {
            slot.samples[i] = 0.0f;
        }
    }

    // 5ms click-free fade-in / fade-out at loop edges
    const int32_t fadeSamples = std::min<int32_t>(240, static_cast<int32_t>(recorded / 8));
    for (int32_t i = 0; i < fadeSamples; ++i) {
        const float w = static_cast<float>(i) / static_cast<float>(std::max(1, fadeSamples));
        slot.samples[i] *= w;
        slot.samples[recorded - 1 - i] *= w;
    }

    slot.lengthFrames.store(static_cast<int32_t>(recorded));
    recomputeClipPeaks(slot);
    slot.playCursor = clock_.sampleInLoop() % std::max<int64_t>(1, recorded);
    slot.state.store(recorded > 0
        ? static_cast<int32_t>(ClipState::Playing)
        : static_cast<int32_t>(ClipState::Empty));

    recTrack_.store(-1);
    recScene_.store(-1);
    recQueuedForBar_.store(false);
    recStopRequested_.store(false);
}

void AudioEngine::handleBarBoundary() {
    // Activate any queued clip playback cleanly on bar boundary
    for (auto& track : tracks_) {
        for (auto& clip : track.clips) {
            if (static_cast<ClipState>(clip.state.load()) == ClipState::QueuedPlay) {
                clip.playCursor = 0;
                clip.state.store(static_cast<int32_t>(ClipState::Playing));
            }
        }
    }

    // Activate queued clip recording cleanly on bar boundary
    if (recQueuedForBar_.load()) {
        const int rt = recTrack_.load();
        const int rs = recScene_.load();
        if (rt >= 0 && rs >= 0) {
            auto& slot = tracks_[rt].clips[rs];
            slot.recCursor = 0;
            slot.targetRecFrames = std::min<int64_t>(clock_.samplesPerLoop(), static_cast<int64_t>(slot.samples.size()));
            slot.state.store(static_cast<int32_t>(ClipState::Recording));
            recQueuedForBar_.store(false);
        }
    }
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames) {
    auto* out = static_cast<float*>(audioData);
    std::memset(out, 0, static_cast<size_t>(numFrames) * 2 * sizeof(float));

    if (!running_.load()) {
        return oboe::DataCallbackResult::Continue;
    }

    // 1. Non-blocking drain from duplex Oboe input stream
    drainInputStream(numFrames);

    // Determine if any track is soloed
    bool anySolo = false;
    for (const auto& t : tracks_) {
        if (t.solo.load()) {
            anySolo = true;
            break;
        }
    }

    const bool speakerGuard = outputIsSpeaker_.load();
    const float mGain = masterGain_.load();
    float mPeakL = 0.0f;
    float mPeakR = 0.0f;
    std::array<float, kMaxTracks> blockTrackPeaks{};

    for (int32_t i = 0; i < numFrames; ++i) {
        float inSample = 0.0f;
        inputRing_.read(&inSample, 1);

        const auto tick = clock_.advanceOneSample();
        if (tick.countInFinished) {
            const int rt = recTrack_.load();
            const int rs = recScene_.load();
            if (rt >= 0 && rs >= 0) {
                auto& slot = tracks_[rt].clips[rs];
                slot.recCursor = 0;
                slot.targetRecFrames = std::min<int64_t>(clock_.samplesPerLoop(), static_cast<int64_t>(slot.samples.size()));
                slot.state.store(static_cast<int32_t>(ClipState::Recording));
            }
        }
        if (tick.barWrapped) {
            handleBarBoundary();
        }

        // Handle active recording write
        const int rt = recTrack_.load();
        const int rs = recScene_.load();
        if (rt >= 0 && rs >= 0) {
            auto& rSlot = tracks_[rt].clips[rs];
            if (static_cast<ClipState>(rSlot.state.load()) == ClipState::Recording) {
                if (rSlot.recCursor < rSlot.targetRecFrames &&
                    rSlot.recCursor < static_cast<int64_t>(rSlot.samples.size())) {
                    rSlot.samples[rSlot.recCursor++] = inSample;
                    // Update live waveform bin while recording
                    const int bin = static_cast<int>((rSlot.recCursor * kWaveformBins) / std::max<int64_t>(1, rSlot.targetRecFrames));
                    if (bin >= 0 && bin < kWaveformBins) {
                        rSlot.peaks[bin] = std::max(rSlot.peaks[bin], std::fabs(inSample));
                    }
                }
                if (recStopRequested_.load() || rSlot.recCursor >= rSlot.targetRecFrames) {
                    finalizeRecordingClip(rt, rs);
                }
            }
        }

        // Mix all tracks
        float mixL = tick.clickSample;
        float mixR = tick.clickSample;

        for (int t = 0; t < kMaxTracks; ++t) {
            auto& tr = tracks_[t];
            const bool audible = anySolo ? tr.solo.load() : !tr.muted.load();
            const float targetGain = audible ? tr.gain.load() : 0.0f;
            tr.smoothedGain += (targetGain - tr.smoothedGain) * 0.004f;

            float trackSample = 0.0f;

            // Optional low-latency live input monitor (disabled automatically on built-in speaker)
            if (!speakerGuard && tr.monitorEnabled.load()) {
                trackSample += inSample;
            }

            if (clock_.isPlaying() && !tick.isCountIn) {
                for (int s = 0; s < kMaxScenes; ++s) {
                    auto& clip = tr.clips[s];
                    if (static_cast<ClipState>(clip.state.load()) == ClipState::Playing) {
                        const int32_t len = clip.lengthFrames.load();
                        if (len > 0) {
                            if (clip.playCursor >= len) clip.playCursor = 0;
                            trackSample += clip.samples[clip.playCursor++];
                        }
                    }
                }
            }

            const float scaled = trackSample * tr.smoothedGain;
            blockTrackPeaks[t] = std::max(blockTrackPeaks[t], std::fabs(scaled));

            // Equal-power stereo pan
            const float pan01 = 0.5f * (tr.pan.load() + 1.0f);
            mixL += scaled * std::cos(pan01 * 1.5707963f);
            mixR += scaled * std::sin(pan01 * 1.5707963f);
        }

        const float outL = softLimit(mixL * mGain);
        const float outR = softLimit(mixR * mGain);
        out[i * 2] = outL;
        out[i * 2 + 1] = outR;
        mPeakL = std::max(mPeakL, std::fabs(outL));
        mPeakR = std::max(mPeakR, std::fabs(outR));
    }

    // Publish atomic telemetry (relaxed decay for smooth 30fps Compose meters)
    for (int t = 0; t < kMaxTracks; ++t) {
        const float prev = tracks_[t].peakMeter.load();
        tracks_[t].peakMeter.store(std::max(blockTrackPeaks[t], prev * 0.84f));
    }
    masterPeakL_.store(std::max(mPeakL, masterPeakL_.load() * 0.84f));
    masterPeakR_.store(std::max(mPeakR, masterPeakR_.load() * 0.84f));
    telemetryPlaying_.store(clock_.isPlaying());
    telemetryCountIn_.store(clock_.isCountIn());
    telemetryCountInBeat_.store(clock_.countInBeatRemaining());
    telemetryBar_.store(clock_.currentBar());
    telemetryBeat_.store(clock_.currentBeatInBar());
    const float prog = clock_.samplesPerLoop() > 0
        ? static_cast<float>(clock_.sampleInLoop()) / static_cast<float>(clock_.samplesPerLoop())
        : 0.0f;
    telemetryLoopProgress_.store(prog);

    return oboe::DataCallbackResult::Continue;
}

EngineTelemetry AudioEngine::getTelemetry() const {
    EngineTelemetry t{};
    t.running = running_.load();
    t.playing = telemetryPlaying_.load();
    t.isCountIn = telemetryCountIn_.load();
    t.countInBeat = telemetryCountInBeat_.load();
    t.bar = telemetryBar_.load();
    t.beat = telemetryBeat_.load();
    t.loopProgress = telemetryLoopProgress_.load();
    t.bpm = clock_.bpm();
    t.loopBars = clock_.loopBars();
    t.sampleRate = sampleRate_.load();
    t.framesPerBurst = framesPerBurst_.load();
    t.estimatedLatencyMs = estimatedLatencyMs_.load();
    t.inputPeak = inputPeak_.load();
    t.masterPeakL = masterPeakL_.load();
    t.masterPeakR = masterPeakR_.load();
    t.speakerGuardActive = outputIsSpeaker_.load();
    t.activeRecTrack = recTrack_.load();
    t.activeRecScene = recScene_.load();

    for (int i = 0; i < kMaxTracks; ++i) {
        t.trackPeaks[i] = tracks_[i].peakMeter.load();
        for (int s = 0; s < kMaxScenes; ++s) {
            t.clipStates[i][s] = tracks_[i].clips[s].state.load();
        }
    }
    return t;
}

std::vector<float> AudioEngine::getClipPeaks(int track, int scene) const {
    if (track < 0 || track >= kMaxTracks || scene < 0 || scene >= kMaxScenes) return {};
    const auto& p = tracks_[track].clips[scene].peaks;
    return std::vector<float>(p.begin(), p.end());
}

bool AudioEngine::exportMixdownWav(const std::string& path, int barsToRender) const {
    const int32_t sr = sampleRate_.load();
    const int64_t totalFrames = clock_.samplesPerBar() * std::max(1, barsToRender);
    if (totalFrames <= 0) return false;

    std::ofstream f(path, std::ios::binary);
    if (!f.is_open()) return false;

    const uint32_t dataBytes = static_cast<uint32_t>(totalFrames * 2 * sizeof(int16_t));
    const uint32_t riffSize = 36 + dataBytes;
    const uint16_t audioFmt = 1;
    const uint16_t channels = 2;
    const uint32_t byteRate = sr * channels * sizeof(int16_t);
    const uint16_t blockAlign = channels * sizeof(int16_t);
    const uint16_t bitsPerSample = 16;

    f.write("RIFF", 4);
    f.write(reinterpret_cast<const char*>(&riffSize), 4);
    f.write("WAVEfmt ", 8);
    const uint32_t fmtSize = 16;
    f.write(reinterpret_cast<const char*>(&fmtSize), 4);
    f.write(reinterpret_cast<const char*>(&audioFmt), 2);
    f.write(reinterpret_cast<const char*>(&channels), 2);
    f.write(reinterpret_cast<const char*>(&sr), 4);
    f.write(reinterpret_cast<const char*>(&byteRate), 4);
    f.write(reinterpret_cast<const char*>(&blockAlign), 2);
    f.write(reinterpret_cast<const char*>(&bitsPerSample), 2);
    f.write("data", 4);
    f.write(reinterpret_cast<const char*>(&dataBytes), 4);

    bool anySolo = false;
    for (const auto& t : tracks_) {
        if (t.solo.load()) { anySolo = true; break; }
    }

    // Pick currently playing clip per track (or first non-empty clip if paused)
    std::array<int, kMaxTracks> chosenScene{};
    chosenScene.fill(-1);
    for (int t = 0; t < kMaxTracks; ++t) {
        for (int s = 0; s < kMaxScenes; ++s) {
            if (static_cast<ClipState>(tracks_[t].clips[s].state.load()) == ClipState::Playing) {
                chosenScene[t] = s;
                break;
            }
        }
        if (chosenScene[t] < 0) {
            for (int s = 0; s < kMaxScenes; ++s) {
                if (tracks_[t].clips[s].lengthFrames.load() > 0) {
                    chosenScene[t] = s;
                    break;
                }
            }
        }
    }

    const float mGain = masterGain_.load();
    std::vector<int16_t> chunk(2048 * 2);
    int64_t written = 0;
    while (written < totalFrames) {
        const int64_t n = std::min<int64_t>(2048, totalFrames - written);
        for (int64_t i = 0; i < n; ++i) {
            const int64_t pos = written + i;
            float l = 0.0f, r = 0.0f;
            for (int t = 0; t < kMaxTracks; ++t) {
                const int s = chosenScene[t];
                if (s < 0) continue;
                const auto& tr = tracks_[t];
                if (anySolo ? !tr.solo.load() : tr.muted.load()) continue;
                const auto& clip = tr.clips[s];
                const int32_t len = clip.lengthFrames.load();
                if (len <= 0) continue;
                const float sample = clip.samples[pos % len] * tr.gain.load();
                const float pan01 = 0.5f * (tr.pan.load() + 1.0f);
                l += sample * std::cos(pan01 * 1.5707963f);
                r += sample * std::sin(pan01 * 1.5707963f);
            }
            chunk[i * 2] = floatToPcm16(softLimit(l * mGain));
            chunk[i * 2 + 1] = floatToPcm16(softLimit(r * mGain));
        }
        f.write(reinterpret_cast<const char*>(chunk.data()), static_cast<std::streamsize>(n * 2 * sizeof(int16_t)));
        written += n;
    }
    return f.good();
}

} // namespace pixelabe
