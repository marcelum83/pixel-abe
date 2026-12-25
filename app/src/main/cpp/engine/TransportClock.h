#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

namespace pixelabe {

/**
 * Sample-accurate master transport clock + zero-allocation metronome click synthesizer.
 * Runs exclusively on the real-time audio callback thread.
 */
class TransportClock {
public:
    static constexpr int kBeatsPerBar = 4;

    void configure(int32_t sampleRate) noexcept {
        sampleRate_ = std::max(8000, sampleRate);
        recomputeLengths();
    }

    void setBpm(float bpm) noexcept {
        bpm_ = std::clamp(bpm, 40.0f, 220.0f);
        recomputeLengths();
    }

    void setLoopBars(int bars) noexcept {
        loopBars_ = std::clamp(bars, 1, 16);
        recomputeLengths();
    }

    void setMetronome(bool enabled) noexcept { metronomeEnabled_ = enabled; }
    void setMetronomeVolume(float vol) noexcept { metronomeVol_ = std::clamp(vol, 0.0f, 1.0f); }

    void start(bool withCountIn) noexcept {
        playing_ = true;
        sampleInLoop_ = 0;
        if (withCountIn) {
            countInSamplesLeft_ = samplesPerBeat_ * kBeatsPerBar;
            lastCountInBeat_ = -1;
        } else {
            countInSamplesLeft_ = 0;
            triggerClick(true);
        }
        lastBeatIndex_ = 0;
    }

    void stop() noexcept {
        playing_ = false;
        countInSamplesLeft_ = 0;
        sampleInLoop_ = 0;
        lastBeatIndex_ = -1;
        lastCountInBeat_ = -1;
        clickSamplesLeft_ = 0;
    }

    struct TickResult {
        bool isCountIn = false;
        bool barWrapped = false;
        bool countInFinished = false;
        float clickSample = 0.0f;
    };

    TickResult advanceOneSample() noexcept {
        TickResult res{};
        if (!playing_) return res;

        if (countInSamplesLeft_ > 0) {
            res.isCountIn = true;
            const int64_t elapsed = (samplesPerBeat_ * kBeatsPerBar) - countInSamplesLeft_;
            const int beat = static_cast<int>(elapsed / std::max<int64_t>(1, samplesPerBeat_));
            if (beat != lastCountInBeat_) {
                lastCountInBeat_ = beat;
                triggerClick(beat == 0);
            }
            --countInSamplesLeft_;
            if (countInSamplesLeft_ == 0) {
                res.countInFinished = true;
                sampleInLoop_ = 0;
                lastBeatIndex_ = 0;
                triggerClick(true);
            }
            res.clickSample = nextClickSample(true);
            return res;
        }

        const int beatIdx = static_cast<int>(sampleInLoop_ / std::max<int64_t>(1, samplesPerBeat_));
        if (beatIdx != lastBeatIndex_) {
            lastBeatIndex_ = beatIdx;
            if (metronomeEnabled_) {
                triggerClick((beatIdx % kBeatsPerBar) == 0);
            }
        }

        res.clickSample = nextClickSample(metronomeEnabled_);

        ++sampleInLoop_;
        if (sampleInLoop_ >= samplesPerLoop_) {
            sampleInLoop_ = 0;
            res.barWrapped = true;
        }
        return res;
    }

    bool isPlaying() const noexcept { return playing_; }
    bool isCountIn() const noexcept { return playing_ && countInSamplesLeft_ > 0; }
    float bpm() const noexcept { return bpm_; }
    int loopBars() const noexcept { return loopBars_; }
    int32_t sampleRate() const noexcept { return sampleRate_; }
    int64_t samplesPerBeat() const noexcept { return samplesPerBeat_; }
    int64_t samplesPerBar() const noexcept { return samplesPerBar_; }
    int64_t samplesPerLoop() const noexcept { return samplesPerLoop_; }
    int64_t sampleInLoop() const noexcept { return sampleInLoop_; }

    int currentBar() const noexcept {
        if (!playing_ || samplesPerBar_ <= 0) return 0;
        return static_cast<int>(sampleInLoop_ / samplesPerBar_);
    }

    int currentBeatInBar() const noexcept {
        if (!playing_ || samplesPerBeat_ <= 0) return 0;
        if (countInSamplesLeft_ > 0) {
            const int64_t elapsed = (samplesPerBeat_ * kBeatsPerBar) - countInSamplesLeft_;
            return static_cast<int>(elapsed / samplesPerBeat_) % kBeatsPerBar;
        }
        return static_cast<int>((sampleInLoop_ / samplesPerBeat_) % kBeatsPerBar);
    }

    int countInBeatRemaining() const noexcept {
        if (countInSamplesLeft_ <= 0 || samplesPerBeat_ <= 0) return 0;
        return static_cast<int>((countInSamplesLeft_ + samplesPerBeat_ - 1) / samplesPerBeat_);
    }

private:
    void recomputeLengths() noexcept {
        samplesPerBeat_ = static_cast<int64_t>(std::llround((60.0 / static_cast<double>(bpm_)) * sampleRate_));
        samplesPerBeat_ = std::max<int64_t>(1024, samplesPerBeat_);
        samplesPerBar_ = samplesPerBeat_ * kBeatsPerBar;
        samplesPerLoop_ = samplesPerBar_ * loopBars_;
        if (sampleInLoop_ >= samplesPerLoop_) {
            sampleInLoop_ = sampleInLoop_ % samplesPerLoop_;
        }
    }

    void triggerClick(bool accent) noexcept {
        clickFreq_ = accent ? 1320.0f : 880.0f;
        clickPhase_ = 0.0f;
        clickTotalSamples_ = static_cast<int>(sampleRate_ * 0.025f);
        clickSamplesLeft_ = clickTotalSamples_;
    }

    float nextClickSample(bool audible) noexcept {
        if (clickSamplesLeft_ <= 0) return 0.0f;
        const float env = static_cast<float>(clickSamplesLeft_) / static_cast<float>(std::max(1, clickTotalSamples_));
        const float s = std::sin(clickPhase_) * env * env * metronomeVol_ * 0.45f;
        clickPhase_ += (2.0f * 3.1415926535f * clickFreq_) / static_cast<float>(sampleRate_);
        --clickSamplesLeft_;
        return audible ? s : 0.0f;
    }

    int32_t sampleRate_ = 48000;
    float bpm_ = 115.0f;
    int loopBars_ = 4;
    bool playing_ = false;
    bool metronomeEnabled_ = true;
    float metronomeVol_ = 0.65f;

    int64_t samplesPerBeat_ = 25043;
    int64_t samplesPerBar_ = 100174;
    int64_t samplesPerLoop_ = 400696;
    int64_t sampleInLoop_ = 0;
    int64_t countInSamplesLeft_ = 0;
    int lastBeatIndex_ = -1;
    int lastCountInBeat_ = -1;

    float clickFreq_ = 880.0f;
    float clickPhase_ = 0.0f;
    int clickSamplesLeft_ = 0;
    int clickTotalSamples_ = 1200;
};

} // namespace pixelabe
