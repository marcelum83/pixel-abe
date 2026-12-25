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
    if (std::fabs(x) <= 0.85f) return x;
    return (x > 0 ? 0.85f : -0.85f) + 0.12f * std::tanh((std::fabs(x) - 0.85f) / 0.12f) * (x > 0 ? 1.0f : -1.0f);
}

inline int16_t floatToPcm16(float x) noexcept {
    return static_cast<int16_t>(std::lrintf(std::clamp(x, -1.0f, 1.0f) * 32767.0f));
}
} // namespace

AudioEngine::AudioEngine() {
    allocatePools(48000);
    inputScratch_.resize(4096 * 2, 0.0f);
    monoScratch_.resize(4096, 0.0f);
}

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::allocatePools(int32_t sampleRate) {
    const int32_t sr = std::max(44100, sampleRate);
    const size_t maxClipFrames = static_cast<size_t>(sr) * kMaxClipSeconds;
    for (int t = 0; t < kAudioTracks; ++t) {
        for (auto& clip : tracks_[t].clips) {
            if (clip.samples.size() < maxClipFrames) {
                clip.samples.assign(maxClipFrames, 0.0f);
            }
        }
    }
    const size_t maxLinFrames = static_cast<size_t>(sr) * kMaxLinearSeconds;
    if (linearSamples_.size() < maxLinFrames) {
        linearSamples_.assign(maxLinFrames, 0.0f);
    }
    for (auto& tr : tracks_) {
        tr.fx.prepare(sr);
    }
    drums_.prepare(sr);
    synth_.prepare(sr);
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
    if (outputDeviceId > 0) outBuilder.setDeviceId(outputDeviceId);

    oboe::Result outRes = outBuilder.openStream(outStream_);
    if (outRes != oboe::Result::OK) {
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
    allocatePools(sr);

    const int32_t reqInCh = (inputChannelMode == static_cast<int32_t>(InputChannelMode::MonoLeft))
        ? oboe::ChannelCount::Mono
        : oboe::ChannelCount::Stereo;

    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setSampleRate(sr)
        ->setChannelCount(reqInCh)
        ->setInputPreset(oboe::InputPreset::VoicePerformance);
    if (inputDeviceId > 0) inBuilder.setDeviceId(inputDeviceId);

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
             inStream_->getSampleRate(), inStream_->getChannelCount(),
             inStream_->getFramesPerBurst(), oboe::convertToText(inStream_->getAudioApi()));
    } else {
        inStream_.reset();
    }

    const float outMs = (static_cast<float>(outStream_->getBufferSizeInFrames()) / static_cast<float>(sr)) * 1000.0f;
    const float inMs = inStream_
        ? (static_cast<float>(inStream_->getFramesPerBurst() * 2) / static_cast<float>(sr)) * 1000.0f
        : 0.0f;
    estimatedLatencyMs_.store(outMs + inMs);

    running_.store(true);
    if (outStream_->requestStart() != oboe::Result::OK) {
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

void AudioEngine::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    LOGE("Oboe error after close: %s", oboe::convertToText(error));
    running_.store(false);
}

void AudioEngine::setPlaying(bool play) {
    if (play) {
        songMode_.store(false);
        lastStep16_ = -1;
        if (!clock_.isPlaying()) {
            // Auto-resume any stopped clips in active scene
            const int sc = activeScene_.load();
            for (int t = 0; t < kAudioTracks; ++t) {
                auto& clip = tracks_[t].clips[sc];
                if (clip.lengthFrames.load() > 0) {
                    clip.playCursor = 0;
                    clip.state.store(static_cast<int32_t>(ClipState::Playing));
                }
            }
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
    if (static_cast<ClipState>(linearState_.load()) == ClipState::Recording) {
        finalizeLinearRecording();
    }
    songMode_.store(false);
    linearRecArmed_.store(false);
    lastStep16_ = -1;
    clock_.stop();
    for (int t = 0; t < kAudioTracks; ++t) {
        for (auto& clip : tracks_[t].clips) {
            const auto st = static_cast<ClipState>(clip.state.load());
            if (st == ClipState::Playing || st == ClipState::QueuedPlay) {
                clip.state.store(static_cast<int32_t>(ClipState::Stopped));
                clip.playCursor = 0;
            } else if (st == ClipState::CountIn || st == ClipState::Recording) {
                clip.state.store(clip.lengthFrames.load() > 0
                    ? static_cast<int32_t>(ClipState::Stopped)
                    : static_cast<int32_t>(ClipState::Empty));
            }
        }
    }
    if (linearLength_.load() > 0) {
        linearState_.store(static_cast<int32_t>(ClipState::Stopped));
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
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].gain.store(std::clamp(gain, 0.0f, 1.5f));
}

void AudioEngine::setTrackPan(int track, float pan) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].pan.store(std::clamp(pan, -1.0f, 1.0f));
}

void AudioEngine::setTrackMute(int track, bool muted) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].muted.store(muted);
}

void AudioEngine::setTrackSolo(int track, bool solo) {
    if (track < 0 || track >= kTotalTracks) return;
    tracks_[track].solo.store(solo);
}

void AudioEngine::setTrackMonitor(int track, bool monitor) {
    if (track < 0 || track >= kTotalTracks) return;
    if (outputIsSpeaker_.load()) {
        tracks_[track].monitorEnabled.store(false);
        return;
    }
    tracks_[track].monitorEnabled.store(monitor);
}

void AudioEngine::setTrackFxParam(int track, int paramId, float value) {
    if (track < 0 || track >= kTotalTracks) return;
    auto& p = tracks_[track].fx.params;
    switch (paramId) {
        case 0: p.eqLowDb.store(std::clamp(value, -12.0f, 12.0f)); break;
        case 1: p.eqMidDb.store(std::clamp(value, -12.0f, 12.0f)); break;
        case 2: p.eqHighDb.store(std::clamp(value, -12.0f, 12.0f)); break;
        case 3: p.filterCutoff.store(std::clamp(value, 0.0f, 1.0f)); break;
        case 4: p.filterReso.store(std::clamp(value, 0.0f, 0.82f)); break;
        case 5: p.drive.store(std::clamp(value, 0.0f, 1.0f)); break;
        case 6: p.comp.store(std::clamp(value, 0.0f, 1.0f)); break;
        case 7: p.delayMix.store(std::clamp(value, 0.0f, 0.85f)); break;
        case 8: p.delayFeedback.store(std::clamp(value, 0.0f, 0.82f)); break;
        case 9: p.delayDiv.store(std::clamp(static_cast<int32_t>(value), 0, 3)); break;
        case 10: p.reverbMix.store(std::clamp(value, 0.0f, 0.85f)); break;
        case 11: p.reverbSize.store(std::clamp(value, 0.1f, 0.92f)); break;
        default: break;
    }
}

void AudioEngine::setActiveScene(int scene) {
    if (scene < 0 || scene >= kMaxScenes) return;
    activeScene_.store(scene);
    if (clock_.isPlaying() && !songMode_.load()) {
        launchScene(scene);
    }
}

void AudioEngine::tapClip(int track, int scene) {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return;
    songMode_.store(false);
    activeScene_.store(scene);
    auto& tr = tracks_[track];
    auto& slot = tr.clips[scene];
    const auto st = static_cast<ClipState>(slot.state.load());

    if (st == ClipState::Recording) {
        recStopRequested_.store(true);
        return;
    }
    if (st == ClipState::CountIn) {
        recTrack_.store(-1);
        recScene_.store(-1);
        recQueuedForBar_.store(false);
        slot.state.store(static_cast<int32_t>(ClipState::Empty));
        return;
    }
    if (st == ClipState::Empty) {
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
        slot.state.store(static_cast<int32_t>(ClipState::CountIn));

        if (!clock_.isPlaying()) {
            recQueuedForBar_.store(false);
            lastStep16_ = -1;
            clock_.start(true);
        } else {
            recQueuedForBar_.store(true);
        }
        return;
    }
    if (st == ClipState::Playing) {
        slot.state.store(static_cast<int32_t>(ClipState::Stopped));
        slot.playCursor = 0;
        return;
    }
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
            lastStep16_ = -1;
            clock_.start(false);
        } else {
            slot.state.store(static_cast<int32_t>(ClipState::QueuedPlay));
        }
    }
}

void AudioEngine::clearClip(int track, int scene) {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return;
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
    songMode_.store(false);
    activeScene_.store(scene);
    const bool wasPlaying = clock_.isPlaying();
    bool anyFound = drums_.isEnabled() || synth_.isEnabled();

    for (int t = 0; t < kAudioTracks; ++t) {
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
        lastStep16_ = -1;
        clock_.start(false);
    }
}

// ── Drums & Synth ────────────────────────────────────────────────────────

void AudioEngine::setDrumEnabled(bool enabled) { drums_.setEnabled(enabled); }
void AudioEngine::setDrumStep(int scene, int pad, int step, bool active) { drums_.setStep(scene, pad, step, active); }
void AudioEngine::triggerDrumPad(int pad, float velocity) { drums_.triggerPad(pad, velocity); }
void AudioEngine::clearDrumScene(int scene) { drums_.clearScene(scene); }
void AudioEngine::clearDrumPadSample(int pad) { drums_.clearPadSample(pad); }

bool AudioEngine::loadDrumPadWav(int pad, const std::string& wavPath) {
    std::vector<float> pcm;
    if (!readMonoWavResampled(wavPath, pcm, sampleRate_.load() * 4)) return false;
    drums_.loadPadSample(pad, std::move(pcm));
    return true;
}

void AudioEngine::setSynthEnabled(bool enabled) { synth_.setEnabled(enabled); }
void AudioEngine::setSynthSeqStep(int scene, int step, int midiNote) { synth_.setSeqStep(scene, step, midiNote); }
void AudioEngine::clearSynthScene(int scene) { synth_.clearScene(scene); }
void AudioEngine::synthNoteOn(int midiNote, float velocity) { synth_.triggerNote(midiNote, velocity); }
void AudioEngine::synthNoteOff(int midiNote) { synth_.releaseNote(midiNote); }

void AudioEngine::setSynthParam(int paramId, float value) {
    switch (paramId) {
        case 0: synth_.setWaveMix(value); break;
        case 1: synth_.setCutoff(value); break;
        case 2: synth_.setDecay(value); break;
        case 3: synth_.setDrive(value); break;
        default: break;
    }
}

// ── Song Arrangement (Scene-Blocks + Linear Overdub) ─────────────────────

void AudioEngine::setSongBlocks(const std::vector<SongBlock>& blocks) {
    const int nextBuf = 1 - activeSongBuf_.load(std::memory_order_acquire);
    const int count = std::min<int>(static_cast<int>(blocks.size()), kMaxSongBlocks);
    for (int i = 0; i < count; ++i) {
        songBlocks_[nextBuf][i] = {
            std::clamp(blocks[i].scene, 0, kMaxScenes - 1),
            std::clamp(blocks[i].bars, 1, 16),
        };
    }
    songBlockCounts_[nextBuf] = count;
    activeSongBuf_.store(nextBuf, std::memory_order_release);
}

void AudioEngine::startSongPlayback(bool recordLinearOverdub) {
    const int buf = activeSongBuf_.load(std::memory_order_acquire);
    const int count = songBlockCounts_[buf];
    if (count <= 0) return;

    stopTransport();
    curSongBlockIdx_ = 0;
    curSongBlockBar_ = 0;
    songSamplePos_ = 0;

    int totalBars = 0;
    for (int i = 0; i < count; ++i) totalBars += songBlocks_[buf][i].bars;
    songTotalSamples_ = clock_.samplesPerBar() * std::max(1, totalBars);

    const int firstScene = songBlocks_[buf][0].scene;
    activeScene_.store(firstScene);
    for (int t = 0; t < kAudioTracks; ++t) {
        auto& clip = tracks_[t].clips[firstScene];
        if (clip.lengthFrames.load() > 0) {
            clip.playCursor = 0;
            clip.state.store(static_cast<int32_t>(ClipState::Playing));
        }
    }

    linearCursor_ = 0;
    if (recordLinearOverdub) {
        linearRecArmed_.store(true);
        linearState_.store(static_cast<int32_t>(ClipState::CountIn));
    } else if (linearLength_.load() > 0) {
        linearRecArmed_.store(false);
        linearState_.store(static_cast<int32_t>(ClipState::Playing));
    }

    songMode_.store(true);
    lastStep16_ = -1;
    clock_.start(recordLinearOverdub);
}

void AudioEngine::clearLinearOverdub() {
    linearRecArmed_.store(false);
    linearState_.store(static_cast<int32_t>(ClipState::Empty));
    linearLength_.store(0);
    linearCursor_ = 0;
    linearPeaks_.fill(0.0f);
}

// ── Real-Time Helpers ────────────────────────────────────────────────────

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
            if (mode == InputChannelMode::MonoRight) s = r;
            else if (mode == InputChannelMode::MonoSum || mode == InputChannelMode::Stereo) s = 0.5f * (l + r);
            else s = l;
        }
        s = softLimit(s * inGain);
        monoScratch_[i] = s;
        peak = std::max(peak, std::fabs(s));
    }
    inputPeak_.store(std::max(peak, inputPeak_.load() * 0.85f));
    inputRing_.write(monoScratch_.data(), static_cast<size_t>(got));
}

void AudioEngine::recomputePeaks(
    const std::vector<float>& samples,
    int32_t length,
    std::array<float, kWaveformBins>& outPeaks) {
    outPeaks.fill(0.0f);
    if (length <= 0) return;
    const int32_t binSize = std::max(1, length / kWaveformBins);
    for (int b = 0; b < kWaveformBins; ++b) {
        const int32_t start = b * binSize;
        if (start >= length) break;
        const int32_t end = std::min(length, start + binSize);
        float p = 0.0f;
        for (int32_t i = start; i < end; i += 4) {
            p = std::max(p, std::fabs(samples[i]));
        }
        outPeaks[b] = std::min(1.0f, p);
    }
}

void AudioEngine::finalizeRecordingClip(int track, int scene) {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return;
    auto& slot = tracks_[track].clips[scene];
    const int64_t recorded = slot.recCursor;

    const int32_t trim = std::min<int32_t>(latencyCompSamples_.load(), static_cast<int32_t>(std::max<int64_t>(0, recorded - 256)));
    if (trim > 0 && recorded > trim) {
        std::memmove(slot.samples.data(), slot.samples.data() + trim, static_cast<size_t>(recorded - trim) * sizeof(float));
        for (int64_t i = recorded - trim; i < recorded; ++i) slot.samples[i] = 0.0f;
    }

    const int32_t fade = std::min<int32_t>(240, static_cast<int32_t>(recorded / 8));
    for (int32_t i = 0; i < fade; ++i) {
        const float w = static_cast<float>(i) / static_cast<float>(std::max(1, fade));
        slot.samples[i] *= w;
        slot.samples[recorded - 1 - i] *= w;
    }

    slot.lengthFrames.store(static_cast<int32_t>(recorded));
    recomputePeaks(slot.samples, static_cast<int32_t>(recorded), slot.peaks);
    slot.playCursor = clock_.sampleInLoop() % std::max<int64_t>(1, recorded);
    slot.state.store(recorded > 0 ? static_cast<int32_t>(ClipState::Playing) : static_cast<int32_t>(ClipState::Empty));

    recTrack_.store(-1);
    recScene_.store(-1);
    recQueuedForBar_.store(false);
    recStopRequested_.store(false);
}

void AudioEngine::finalizeLinearRecording() {
    const int32_t recorded = static_cast<int32_t>(std::min<int64_t>(linearCursor_, static_cast<int64_t>(linearSamples_.size())));
    const int32_t trim = std::min<int32_t>(latencyCompSamples_.load(), std::max(0, recorded - 256));
    if (trim > 0 && recorded > trim) {
        std::memmove(linearSamples_.data(), linearSamples_.data() + trim, static_cast<size_t>(recorded - trim) * sizeof(float));
        for (int32_t i = recorded - trim; i < recorded; ++i) linearSamples_[i] = 0.0f;
    }
    linearLength_.store(recorded);
    recomputePeaks(linearSamples_, recorded, linearPeaks_);
    linearState_.store(recorded > 0 ? static_cast<int32_t>(ClipState::Stopped) : static_cast<int32_t>(ClipState::Empty));
    linearRecArmed_.store(false);
}

void AudioEngine::handleBarBoundary() {
    if (songMode_.load()) {
        const int buf = activeSongBuf_.load(std::memory_order_acquire);
        const int count = songBlockCounts_[buf];
        if (count > 0) {
            ++curSongBlockBar_;
            if (curSongBlockBar_ >= songBlocks_[buf][curSongBlockIdx_].bars) {
                curSongBlockBar_ = 0;
                ++curSongBlockIdx_;
                if (curSongBlockIdx_ >= count) {
                    // Song finished cleanly!
                    if (static_cast<ClipState>(linearState_.load()) == ClipState::Recording) {
                        finalizeLinearRecording();
                    }
                    stopTransport();
                    return;
                }
                const int nextScene = songBlocks_[buf][curSongBlockIdx_].scene;
                activeScene_.store(nextScene);
                for (int t = 0; t < kAudioTracks; ++t) {
                    for (int s = 0; s < kMaxScenes; ++s) {
                        auto& c = tracks_[t].clips[s];
                        if (s == nextScene && c.lengthFrames.load() > 0) {
                            c.playCursor = 0;
                            c.state.store(static_cast<int32_t>(ClipState::Playing));
                        } else if (static_cast<ClipState>(c.state.load()) == ClipState::Playing) {
                            c.state.store(static_cast<int32_t>(ClipState::Stopped));
                            c.playCursor = 0;
                        }
                    }
                }
            }
        }
        return;
    }

    for (int t = 0; t < kAudioTracks; ++t) {
        for (auto& clip : tracks_[t].clips) {
            if (static_cast<ClipState>(clip.state.load()) == ClipState::QueuedPlay) {
                clip.playCursor = 0;
                clip.state.store(static_cast<int32_t>(ClipState::Playing));
            }
        }
    }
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
    oboe::AudioStream*,
    void* audioData,
    int32_t numFrames) {
    auto* out = static_cast<float*>(audioData);
    std::memset(out, 0, static_cast<size_t>(numFrames) * 2 * sizeof(float));
    if (!running_.load()) return oboe::DataCallbackResult::Continue;

    drainInputStream(numFrames);

    bool anySolo = false;
    for (const auto& t : tracks_) {
        if (t.solo.load()) { anySolo = true; break; }
    }

    const bool speakerGuard = outputIsSpeaker_.load();
    const float mGain = masterGain_.load();
    const float bpm = clock_.bpm();
    float mPeakL = 0.0f, mPeakR = 0.0f;
    std::array<float, kTotalTracks> blockPeaks{};

    for (int32_t i = 0; i < numFrames; ++i) {
        float inSample = 0.0f;
        inputRing_.read(&inSample, 1);

        const int prevBar = clock_.currentBar();
        const auto tick = clock_.advanceOneSample();

        if (tick.countInFinished) {
            if (songMode_.load() && linearRecArmed_.load()) {
                linearCursor_ = 0;
                linearState_.store(static_cast<int32_t>(ClipState::Recording));
            } else {
                const int rt = recTrack_.load();
                const int rs = recScene_.load();
                if (rt >= 0 && rs >= 0) {
                    auto& slot = tracks_[rt].clips[rs];
                    slot.recCursor = 0;
                    slot.targetRecFrames = std::min<int64_t>(clock_.samplesPerLoop(), static_cast<int64_t>(slot.samples.size()));
                    slot.state.store(static_cast<int32_t>(ClipState::Recording));
                }
            }
        }

        const int curBar = clock_.currentBar();
        if (tick.barWrapped || (clock_.isPlaying() && !tick.isCountIn && curBar != prevBar)) {
            handleBarBoundary();
        }

        // Trigger 16th-note step sequencers (Drums & Synth) sample-accurately
        const int curScene = activeScene_.load();
        if (clock_.isPlaying() && !tick.isCountIn) {
            const int64_t barPos = clock_.sampleInLoop() % std::max<int64_t>(1, clock_.samplesPerBar());
            const int step16 = static_cast<int>((barPos * 16) / std::max<int64_t>(1, clock_.samplesPerBar())) & 15;
            if (step16 != lastStep16_) {
                lastStep16_ = step16;
                drums_.onStepTick(curScene, step16);
                synth_.onStepTick(curScene, step16);
            }
            if (songMode_.load()) {
                ++songSamplePos_;
            }
        }

        // Session clip recording
        const int rt = recTrack_.load();
        const int rs = recScene_.load();
        if (rt >= 0 && rs >= 0) {
            auto& rSlot = tracks_[rt].clips[rs];
            if (static_cast<ClipState>(rSlot.state.load()) == ClipState::Recording) {
                if (rSlot.recCursor < rSlot.targetRecFrames &&
                    rSlot.recCursor < static_cast<int64_t>(rSlot.samples.size())) {
                    rSlot.samples[rSlot.recCursor++] = inSample;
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

        // Linear song overdub recording
        if (songMode_.load() && static_cast<ClipState>(linearState_.load()) == ClipState::Recording) {
            if (linearCursor_ < static_cast<int64_t>(linearSamples_.size())) {
                linearSamples_[linearCursor_++] = inSample;
                const int bin = static_cast<int>((linearCursor_ * kWaveformBins) / std::max<int64_t>(1, songTotalSamples_));
                if (bin >= 0 && bin < kWaveformBins) {
                    linearPeaks_[bin] = std::max(linearPeaks_[bin], std::fabs(inSample));
                }
            }
        }

        float mixL = tick.clickSample;
        float mixR = tick.clickSample;

        // Render & FX-process all 7 channels
        for (int t = 0; t < kTotalTracks; ++t) {
            auto& tr = tracks_[t];
            const bool audible = anySolo ? tr.solo.load() : !tr.muted.load();
            const float targetGain = audible ? tr.gain.load() : 0.0f;
            tr.smoothedGain += (targetGain - tr.smoothedGain) * 0.004f;

            float mono = 0.0f;
            if (t < kAudioTracks) {
                if (!speakerGuard && tr.monitorEnabled.load()) mono += inSample;
                if (clock_.isPlaying() && !tick.isCountIn) {
                    for (int s = 0; s < kMaxScenes; ++s) {
                        auto& clip = tr.clips[s];
                        if (static_cast<ClipState>(clip.state.load()) == ClipState::Playing) {
                            const int32_t len = clip.lengthFrames.load();
                            if (len > 0) {
                                if (clip.playCursor >= len) clip.playCursor = 0;
                                mono += clip.samples[clip.playCursor++];
                            }
                        }
                    }
                }
            } else if (t == kDrumTrackIdx) {
                mono = drums_.renderSample();
            } else if (t == kSynthTrackIdx) {
                mono = synth_.renderSample();
            } else if (t == kLinearTrackIdx) {
                if (!speakerGuard && tr.monitorEnabled.load()) mono += inSample;
                if (songMode_.load() && !tick.isCountIn &&
                    static_cast<ClipState>(linearState_.load()) == ClipState::Playing) {
                    const int32_t len = linearLength_.load();
                    if (linearCursor_ < len) mono += linearSamples_[linearCursor_++];
                }
            }

            float chL = mono;
            float chR = mono;
            tr.fx.processSample(chL, chR, bpm);

            const float pan01 = 0.5f * (tr.pan.load() + 1.0f);
            chL *= tr.smoothedGain * std::cos(pan01 * 1.5707963f);
            chR *= tr.smoothedGain * std::sin(pan01 * 1.5707963f);

            blockPeaks[t] = std::max(blockPeaks[t], std::max(std::fabs(chL), std::fabs(chR)));
            mixL += chL;
            mixR += chR;
        }

        const float outL = softLimit(mixL * mGain);
        const float outR = softLimit(mixR * mGain);
        out[i * 2] = outL;
        out[i * 2 + 1] = outR;
        mPeakL = std::max(mPeakL, std::fabs(outL));
        mPeakR = std::max(mPeakR, std::fabs(outR));
    }

    for (int t = 0; t < kTotalTracks; ++t) {
        tracks_[t].peakMeter.store(std::max(blockPeaks[t], tracks_[t].peakMeter.load() * 0.84f));
    }
    masterPeakL_.store(std::max(mPeakL, masterPeakL_.load() * 0.84f));
    masterPeakR_.store(std::max(mPeakR, masterPeakR_.load() * 0.84f));
    telemetryPlaying_.store(clock_.isPlaying());
    telemetryCountIn_.store(clock_.isCountIn());
    telemetryCountInBeat_.store(clock_.countInBeatRemaining());
    telemetryBar_.store(clock_.currentBar());
    telemetryBeat_.store(clock_.currentBeatInBar());
    telemetryStep16_.store(std::max(0, lastStep16_));
    telemetryLoopProgress_.store(clock_.samplesPerLoop() > 0
        ? static_cast<float>(clock_.sampleInLoop()) / static_cast<float>(clock_.samplesPerLoop())
        : 0.0f);
    telemetrySongBlock_.store(curSongBlockIdx_);
    telemetrySongProgress_.store(songTotalSamples_ > 0
        ? std::clamp(static_cast<float>(songSamplePos_) / static_cast<float>(songTotalSamples_), 0.0f, 1.0f)
        : 0.0f);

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
    t.step16 = telemetryStep16_.load();
    t.loopProgress = telemetryLoopProgress_.load();
    t.bpm = clock_.bpm();
    t.loopBars = clock_.loopBars();
    t.sampleRate = sampleRate_.load();
    t.framesPerBurst = framesPerBurst_.load();
    t.estimatedLatencyMs = estimatedLatencyMs_.load();
    t.inputPeak = inputPeak_.load();
    t.masterPeakL = masterPeakL_.load();
    t.masterPeakR = masterPeakR_.load();
    t.activeScene = activeScene_.load();
    t.songMode = songMode_.load();
    t.currentSongBlock = telemetrySongBlock_.load();
    t.songProgress = telemetrySongProgress_.load();
    t.linearState = linearState_.load();

    for (int i = 0; i < kTotalTracks; ++i) t.trackPeaks[i] = tracks_[i].peakMeter.load();
    for (int tr = 0; tr < kAudioTracks; ++tr) {
        for (int sc = 0; sc < kMaxScenes; ++sc) {
            t.clipStates[tr][sc] = tracks_[tr].clips[sc].state.load();
        }
    }
    return t;
}

std::vector<float> AudioEngine::getClipPeaks(int track, int scene) const {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return {};
    const auto& p = tracks_[track].clips[scene].peaks;
    return std::vector<float>(p.begin(), p.end());
}

std::vector<float> AudioEngine::getLinearPeaks() const {
    return std::vector<float>(linearPeaks_.begin(), linearPeaks_.end());
}

// ── WAV I/O, Project Save/Load & Offline Song/Stem Export ────────────────

bool AudioEngine::writeMonoWav(const std::string& path, const float* data, int32_t frames) const {
    if (!data || frames <= 0) return false;
    std::ofstream f(path, std::ios::binary);
    if (!f.is_open()) return false;
    const int32_t sr = sampleRate_.load();
    const uint32_t dataBytes = static_cast<uint32_t>(frames * sizeof(int16_t));
    const uint32_t riffSize = 36 + dataBytes;
    const uint32_t fmtSize = 16;
    const uint16_t pcmFmt = 1, ch = 1, bits = 16, align = 2;
    const uint32_t byteRate = sr * 2;
    f.write("RIFF", 4); f.write(reinterpret_cast<const char*>(&riffSize), 4);
    f.write("WAVEfmt ", 8); f.write(reinterpret_cast<const char*>(&fmtSize), 4);
    f.write(reinterpret_cast<const char*>(&pcmFmt), 2); f.write(reinterpret_cast<const char*>(&ch), 2);
    f.write(reinterpret_cast<const char*>(&sr), 4); f.write(reinterpret_cast<const char*>(&byteRate), 4);
    f.write(reinterpret_cast<const char*>(&align), 2); f.write(reinterpret_cast<const char*>(&bits), 2);
    f.write("data", 4); f.write(reinterpret_cast<const char*>(&dataBytes), 4);
    std::vector<int16_t> buf(2048);
    int32_t pos = 0;
    while (pos < frames) {
        const int32_t n = std::min<int32_t>(2048, frames - pos);
        for (int32_t i = 0; i < n; ++i) buf[i] = floatToPcm16(data[pos + i]);
        f.write(reinterpret_cast<const char*>(buf.data()), static_cast<std::streamsize>(n * sizeof(int16_t)));
        pos += n;
    }
    return f.good();
}

bool AudioEngine::readMonoWavResampled(const std::string& path, std::vector<float>& outSamples, int32_t maxFrames) const {
    std::ifstream f(path, std::ios::binary);
    if (!f.is_open()) return false;
    char hdr[12];
    if (!f.read(hdr, 12) || std::memcmp(hdr, "RIFF", 4) != 0 || std::memcmp(hdr + 8, "WAVE", 4) != 0) return false;

    uint16_t numCh = 1, bits = 16, fmt = 1;
    uint32_t inSr = 48000;
    std::vector<float> rawMono;

    while (f.good()) {
        char chunkId[4];
        uint32_t chunkSize = 0;
        if (!f.read(chunkId, 4) || !f.read(reinterpret_cast<char*>(&chunkSize), 4)) break;
        if (std::memcmp(chunkId, "fmt ", 4) == 0 && chunkSize >= 16) {
            std::vector<char> fmtBuf(chunkSize);
            if (!f.read(fmtBuf.data(), chunkSize)) break;
            std::memcpy(&fmt, fmtBuf.data() + 0, 2);
            std::memcpy(&numCh, fmtBuf.data() + 2, 2);
            std::memcpy(&inSr, fmtBuf.data() + 4, 4);
            std::memcpy(&bits, fmtBuf.data() + 14, 2);
        } else if (std::memcmp(chunkId, "data", 4) == 0) {
            if (fmt != 1 || bits != 16 || numCh == 0) return false;
            const size_t totalInFrames = chunkSize / (numCh * 2);
            std::vector<int16_t> pcm(totalInFrames * numCh);
            f.read(reinterpret_cast<char*>(pcm.data()), static_cast<std::streamsize>(pcm.size() * 2));
            rawMono.resize(totalInFrames);
            for (size_t i = 0; i < totalInFrames; ++i) {
                float acc = 0.0f;
                for (uint16_t c = 0; c < numCh; ++c) acc += pcm[i * numCh + c] / 32768.0f;
                rawMono[i] = acc / static_cast<float>(numCh);
            }
            break;
        } else {
            f.seekg(chunkSize, std::ios::cur);
        }
    }
    if (rawMono.empty()) return false;

    const int32_t targetSr = sampleRate_.load();
    if (static_cast<int32_t>(inSr) == targetSr) {
        const size_t keep = std::min<size_t>(rawMono.size(), static_cast<size_t>(maxFrames));
        outSamples.assign(rawMono.begin(), rawMono.begin() + keep);
        return true;
    }
    const double ratio = static_cast<double>(inSr) / static_cast<double>(targetSr);
    const size_t outCount = std::min<size_t>(static_cast<size_t>(rawMono.size() / ratio), static_cast<size_t>(maxFrames));
    outSamples.resize(outCount);
    for (size_t i = 0; i < outCount; ++i) {
        const double srcPos = i * ratio;
        const size_t idx = std::min(rawMono.size() - 1, static_cast<size_t>(srcPos));
        const size_t idx2 = std::min(rawMono.size() - 1, idx + 1);
        const float frac = static_cast<float>(srcPos - idx);
        outSamples[i] = rawMono[idx] * (1.0f - frac) + rawMono[idx2] * frac;
    }
    return true;
}

bool AudioEngine::saveClipWav(int track, int scene, const std::string& path) const {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return false;
    const auto& clip = tracks_[track].clips[scene];
    const int32_t len = clip.lengthFrames.load();
    return len > 0 && writeMonoWav(path, clip.samples.data(), len);
}

bool AudioEngine::loadClipWav(int track, int scene, const std::string& path) {
    if (track < 0 || track >= kAudioTracks || scene < 0 || scene >= kMaxScenes) return false;
    std::vector<float> pcm;
    auto& clip = tracks_[track].clips[scene];
    if (!readMonoWavResampled(path, pcm, static_cast<int32_t>(clip.samples.size()))) return false;
    std::memcpy(clip.samples.data(), pcm.data(), pcm.size() * sizeof(float));
    clip.lengthFrames.store(static_cast<int32_t>(pcm.size()));
    recomputePeaks(clip.samples, static_cast<int32_t>(pcm.size()), clip.peaks);
    clip.state.store(static_cast<int32_t>(ClipState::Stopped));
    return true;
}

bool AudioEngine::saveLinearWav(const std::string& path) const {
    const int32_t len = linearLength_.load();
    return len > 0 && writeMonoWav(path, linearSamples_.data(), len);
}

bool AudioEngine::loadLinearWav(const std::string& path) {
    std::vector<float> pcm;
    if (!readMonoWavResampled(path, pcm, static_cast<int32_t>(linearSamples_.size()))) return false;
    std::memcpy(linearSamples_.data(), pcm.data(), pcm.size() * sizeof(float));
    linearLength_.store(static_cast<int32_t>(pcm.size()));
    recomputePeaks(linearSamples_, static_cast<int32_t>(pcm.size()), linearPeaks_);
    linearState_.store(static_cast<int32_t>(ClipState::Stopped));
    return true;
}

bool AudioEngine::exportMixdownWav(const std::string& path, bool useSongBlocks, int fallbackBars) const {
    return renderOfflineWav(path, useSongBlocks, fallbackBars, -1);
}

bool AudioEngine::exportTrackStemWav(int trackIndex, const std::string& path, bool useSongBlocks, int fallbackBars) const {
    return renderOfflineWav(path, useSongBlocks, fallbackBars, trackIndex);
}

bool AudioEngine::renderOfflineWav(const std::string& path, bool useSongBlocks, int fallbackBars, int isolatedTrack) const {
    const int32_t sr = sampleRate_.load();
    const int64_t spb = clock_.samplesPerBar();
    if (spb <= 0) return false;

    std::vector<SongBlock> seq;
    const int buf = activeSongBuf_.load(std::memory_order_acquire);
    if (useSongBlocks && songBlockCounts_[buf] > 0) {
        for (int i = 0; i < songBlockCounts_[buf]; ++i) seq.push_back(songBlocks_[buf][i]);
    } else {
        seq.push_back({activeScene_.load(), std::max(1, fallbackBars)});
    }

    int totalBars = 0;
    for (const auto& b : seq) totalBars += b.bars;
    const int64_t totalFrames = spb * std::max(1, totalBars);

    std::ofstream f(path, std::ios::binary);
    if (!f.is_open()) return false;

    const uint32_t dataBytes = static_cast<uint32_t>(totalFrames * 2 * sizeof(int16_t));
    const uint32_t riffSize = 36 + dataBytes;
    const uint32_t fmtSize = 16;
    const uint16_t pcmFmt = 1, ch = 2, bits = 16, align = 4;
    const uint32_t byteRate = sr * 4;
    f.write("RIFF", 4); f.write(reinterpret_cast<const char*>(&riffSize), 4);
    f.write("WAVEfmt ", 8); f.write(reinterpret_cast<const char*>(&fmtSize), 4);
    f.write(reinterpret_cast<const char*>(&pcmFmt), 2); f.write(reinterpret_cast<const char*>(&ch), 2);
    f.write(reinterpret_cast<const char*>(&sr), 4); f.write(reinterpret_cast<const char*>(&byteRate), 4);
    f.write(reinterpret_cast<const char*>(&align), 2); f.write(reinterpret_cast<const char*>(&bits), 2);
    f.write("data", 4); f.write(reinterpret_cast<const char*>(&dataBytes), 4);

    // Offline copies of per-track FX & synth/drum engines so live playback is never disturbed
    std::array<TrackFxRack, kTotalTracks> fxCopy;
    for (int t = 0; t < kTotalTracks; ++t) {
        fxCopy[t].prepare(sr);
        fxCopy[t].params.eqLowDb.store(tracks_[t].fx.params.eqLowDb.load());
        fxCopy[t].params.eqMidDb.store(tracks_[t].fx.params.eqMidDb.load());
        fxCopy[t].params.eqHighDb.store(tracks_[t].fx.params.eqHighDb.load());
        fxCopy[t].params.filterCutoff.store(tracks_[t].fx.params.filterCutoff.load());
        fxCopy[t].params.filterReso.store(tracks_[t].fx.params.filterReso.load());
        fxCopy[t].params.drive.store(tracks_[t].fx.params.drive.load());
        fxCopy[t].params.comp.store(tracks_[t].fx.params.comp.load());
        fxCopy[t].params.delayMix.store(tracks_[t].fx.params.delayMix.load());
        fxCopy[t].params.delayFeedback.store(tracks_[t].fx.params.delayFeedback.load());
        fxCopy[t].params.delayDiv.store(tracks_[t].fx.params.delayDiv.load());
        fxCopy[t].params.reverbMix.store(tracks_[t].fx.params.reverbMix.load());
        fxCopy[t].params.reverbSize.store(tracks_[t].fx.params.reverbSize.load());
    }

    DrumEngine offDrums;
    offDrums.prepare(sr);
    offDrums.setEnabled(drums_.isEnabled());
    for (int sc = 0; sc < kDrumScenes; ++sc)
        for (int p = 0; p < kDrumPads; ++p)
            for (int st = 0; st < kDrumSteps; ++st)
                offDrums.setStep(sc, p, st, drums_.getStep(sc, p, st));

    PolySynth offSynth;
    offSynth.prepare(sr);
    offSynth.setEnabled(synth_.isEnabled());
    for (int sc = 0; sc < kSynthScenes; ++sc)
        for (int st = 0; st < kSynthSteps; ++st)
            offSynth.setSeqStep(sc, st, synth_.getSeqStep(sc, st));

    bool anySolo = false;
    for (const auto& t : tracks_) if (t.solo.load()) { anySolo = true; break; }

    const float bpm = clock_.bpm();
    const float mGain = masterGain_.load();
    const int32_t linLen = linearLength_.load();

    std::vector<int16_t> chunk(2048 * 2);
    int64_t globalPos = 0;
    size_t blkIdx = 0;
    int64_t blkStartFrame = 0;
    int32_t offLastStep = -1;

    while (globalPos < totalFrames) {
        const int64_t n = std::min<int64_t>(2048, totalFrames - globalPos);
        for (int64_t i = 0; i < n; ++i) {
            const int64_t pos = globalPos + i;
            while (blkIdx + 1 < seq.size() && pos >= blkStartFrame + spb * seq[blkIdx].bars) {
                blkStartFrame += spb * seq[blkIdx].bars;
                ++blkIdx;
            }
            const int sc = seq[blkIdx].scene;
            const int64_t localPos = pos - blkStartFrame;
            const int step16 = static_cast<int>(((pos % spb) * 16) / spb) & 15;
            if (step16 != offLastStep) {
                offLastStep = step16;
                offDrums.onStepTick(sc, step16);
                offSynth.onStepTick(sc, step16);
            }

            float mixL = 0.0f, mixR = 0.0f;
            for (int t = 0; t < kTotalTracks; ++t) {
                if (isolatedTrack >= 0 && t != isolatedTrack) continue;
                const auto& tr = tracks_[t];
                if (isolatedTrack < 0 && (anySolo ? !tr.solo.load() : tr.muted.load())) continue;

                float mono = 0.0f;
                if (t < kAudioTracks) {
                    const auto& clip = tr.clips[sc];
                    const int32_t clen = clip.lengthFrames.load();
                    if (clen > 0) mono = clip.samples[localPos % clen];
                } else if (t == kDrumTrackIdx) {
                    mono = offDrums.renderSample();
                } else if (t == kSynthTrackIdx) {
                    mono = offSynth.renderSample();
                } else if (t == kLinearTrackIdx) {
                    if (pos < linLen) mono = linearSamples_[pos];
                }

                float chL = mono, chR = mono;
                fxCopy[t].processSample(chL, chR, bpm);
                const float g = tr.gain.load();
                const float pan01 = 0.5f * (tr.pan.load() + 1.0f);
                mixL += chL * g * std::cos(pan01 * 1.5707963f);
                mixR += chR * g * std::sin(pan01 * 1.5707963f);
            }
            chunk[i * 2] = floatToPcm16(softLimit(mixL * mGain));
            chunk[i * 2 + 1] = floatToPcm16(softLimit(mixR * mGain));
        }
        f.write(reinterpret_cast<const char*>(chunk.data()), static_cast<std::streamsize>(n * 2 * sizeof(int16_t)));
        globalPos += n;
    }
    return f.good();
}

} // namespace pixelabe
