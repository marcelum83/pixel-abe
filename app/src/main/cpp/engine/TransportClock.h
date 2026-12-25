#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace pixelabe {

enum class ClickStyle : int32_t {
    Classic = 0,
    Woodblock = 1,
    ClosedHat = 2,
    Rimshot = 3,
    KickSnare = 4,
    Groove808 = 5,
};

/**
 * Sample-accurate master transport clock + Musical Groove Metronome synthesizer.
 * Supports 4/4, 3/4, 6/8 time signatures, 1-2 bar count-in, swing, beat-1 accent,
 * and 6 live-switchable groove styles (Classic, Woodblock, Hi-Hat, Rimshot, Kick&Snare, 808 Groove).
 * Zero allocations on the audio callback thread.
 */
class TransportClock {
public:
    void configure(int32_t sampleRate) noexcept {
        sampleRate_ = std::max(8000, sampleRate);
        recomputeLengths();
    }

    void setBpm(float bpm) noexcept {
        bpm_ = std::clamp(bpm, 40.0f, 220.0f);
        recomputeLengths();
    }

    // 4, 8, 16, 32 bars, or 0 for FREE-length mode
    void setLoopBars(int bars) noexcept {
        if (bars <= 0) {
            freeLength_ = true;
            loopBars_ = 8; // display reference until closed
        } else {
            freeLength_ = false;
            loopBars_ = std::clamp(bars, 1, 32);
        }
        recomputeLengths();
    }

    void setTimeSignature(int beatsPerBar) noexcept {
        beatsPerBar_ = (beatsPerBar == 3 || beatsPerBar == 6) ? beatsPerBar : 4;
        recomputeLengths();
    }

    void setCountInBars(int bars) noexcept {
        countInBars_ = std::clamp(bars, 0, 2);
    }

    void setMetronome(bool enabled) noexcept { metronomeEnabled_ = enabled; }
    void setMetronomeVolume(float vol) noexcept { metronomeVol_ = std::clamp(vol, 0.0f, 1.0f); }
    void setClickStyle(int style) noexcept { clickStyle_ = std::clamp(style, 0, 5); }
    void setAccentFirstBeat(bool accent) noexcept { accentBeat1_ = accent; }
    void setSwing(float swing) noexcept { swing_ = std::clamp(swing, 0.0f, 0.65f); }

    void start(bool withCountIn) noexcept {
        playing_ = true;
        sampleInLoop_ = 0;
        totalSamplesElapsed_ = 0;
        lastSubIdx_ = -1;
        if (withCountIn && countInBars_ > 0) {
            countInTotalSamples_ = samplesPerBar_ * countInBars_;
            countInSamplesLeft_ = countInTotalSamples_;
            lastCountInBeat_ = -1;
        } else {
            countInTotalSamples_ = 0;
            countInSamplesLeft_ = 0;
            lastCountInBeat_ = -1;
        }
    }

    void stop() noexcept {
        playing_ = false;
        countInSamplesLeft_ = 0;
        countInTotalSamples_ = 0;
        sampleInLoop_ = 0;
        totalSamplesElapsed_ = 0;
        lastSubIdx_ = -1;
        lastCountInBeat_ = -1;
        resetVoices();
    }

    struct TickResult {
        bool isCountIn = false;
        bool barBoundary = false;
        bool loopWrapped = false;
        bool countInFinished = false;
        int32_t step16 = -1; // 0..15 when a new 16th subdivision triggers, else -1
        float clickSample = 0.0f;
    };

    TickResult advanceOneSample() noexcept {
        TickResult res{};
        if (!playing_) return res;

        // 1. Count-in phase (always crisp audible count-in even if metronome is muted during playback)
        if (countInSamplesLeft_ > 0) {
            res.isCountIn = true;
            const int64_t elapsed = countInTotalSamples_ - countInSamplesLeft_;
            const int beat = static_cast<int>(elapsed / std::max<int64_t>(1, samplesPerBeat_));
            if (beat != lastCountInBeat_) {
                lastCountInBeat_ = beat;
                const bool isDownbeat = (beat % beatsPerBar_) == 0;
                fireCountInClick(isDownbeat && accentBeat1_);
            }
            --countInSamplesLeft_;
            if (countInSamplesLeft_ == 0) {
                res.countInFinished = true;
                sampleInLoop_ = 0;
                totalSamplesElapsed_ = 0;
                lastSubIdx_ = -1;
            }
            res.clickSample = renderVoices() * metronomeVol_;
            return res;
        }

        // 2. Active groove / clock playback
        const int64_t posInBar = sampleInLoop_ % std::max<int64_t>(1, samplesPerBar_);
        if (posInBar == 0 && totalSamplesElapsed_ > 0) {
            res.barBoundary = true;
        }

        // 4 subdivisions per beat (16th notes in 4/4, 12 in 3/4, etc.) with musical swing on odd 16ths
        const int subsPerBar = beatsPerBar_ * 4;
        const int64_t posInBeat = posInBar % std::max<int64_t>(1, samplesPerBeat_);
        const int beatInBar = static_cast<int>(posInBar / std::max<int64_t>(1, samplesPerBeat_));
        const double beatFrac = static_cast<double>(posInBeat) / static_cast<double>(std::max<int64_t>(1, samplesPerBeat_));

        // Swing delays the 2nd and 4th 16th inside each beat (and 8th groove feels natural)
        const double swOffset = static_cast<double>(swing_) * 0.14;
        int subInBeat = 0;
        if (beatFrac >= 0.75 + swOffset) subInBeat = 3;
        else if (beatFrac >= 0.50) subInBeat = 2;
        else if (beatFrac >= 0.25 + swOffset) subInBeat = 1;
        else subInBeat = 0;

        const int subIdx = beatInBar * 4 + subInBeat;
        if (subIdx != lastSubIdx_) {
            lastSubIdx_ = subIdx;
            res.step16 = (subIdx * 16 / std::max(1, subsPerBar)) % 16;
            if (metronomeEnabled_) {
                triggerGrooveSub(beatInBar, subInBeat, subIdx);
            }
        }

        res.clickSample = renderVoices() * metronomeVol_;

        ++totalSamplesElapsed_;
        ++sampleInLoop_;
        if (!freeLength_ && sampleInLoop_ >= samplesPerLoop_) {
            sampleInLoop_ = 0;
            res.loopWrapped = true;
            res.barBoundary = true;
        }
        return res;
    }

    bool isPlaying() const noexcept { return playing_; }
    bool isCountIn() const noexcept { return playing_ && countInSamplesLeft_ > 0; }
    bool isFreeLength() const noexcept { return freeLength_; }
    float bpm() const noexcept { return bpm_; }
    int loopBars() const noexcept { return loopBars_; }
    int beatsPerBar() const noexcept { return beatsPerBar_; }
    int countInBars() const noexcept { return countInBars_; }
    int clickStyle() const noexcept { return clickStyle_; }
    float swing() const noexcept { return swing_; }
    int32_t sampleRate() const noexcept { return sampleRate_; }
    int64_t samplesPerBeat() const noexcept { return samplesPerBeat_; }
    int64_t samplesPerBar() const noexcept { return samplesPerBar_; }
    int64_t samplesPerLoop() const noexcept { return samplesPerLoop_; }
    int64_t sampleInLoop() const noexcept { return sampleInLoop_; }
    int64_t totalSamplesElapsed() const noexcept { return totalSamplesElapsed_; }

    int currentBar() const noexcept {
        if (!playing_ || samplesPerBar_ <= 0) return 0;
        return static_cast<int>(sampleInLoop_ / samplesPerBar_);
    }

    int currentBeatInBar() const noexcept {
        if (!playing_ || samplesPerBeat_ <= 0) return 0;
        if (countInSamplesLeft_ > 0) {
            const int64_t elapsed = countInTotalSamples_ - countInSamplesLeft_;
            return static_cast<int>(elapsed / samplesPerBeat_) % beatsPerBar_;
        }
        return static_cast<int>((sampleInLoop_ / samplesPerBeat_) % beatsPerBar_);
    }

    int countInBeatRemaining() const noexcept {
        if (countInSamplesLeft_ <= 0 || samplesPerBeat_ <= 0) return 0;
        return static_cast<int>((countInSamplesLeft_ + samplesPerBeat_ - 1) / samplesPerBeat_);
    }

private:
    void recomputeLengths() noexcept {
        // In 6/8, each beat unit is an eighth-note at dotted feel (half a quarter-note)
        const double beatSec = (beatsPerBar_ == 6) ? (30.0 / static_cast<double>(bpm_)) : (60.0 / static_cast<double>(bpm_));
        samplesPerBeat_ = static_cast<int64_t>(std::llround(beatSec * sampleRate_));
        samplesPerBeat_ = std::max<int64_t>(1024, samplesPerBeat_);
        samplesPerBar_ = samplesPerBeat_ * beatsPerBar_;
        samplesPerLoop_ = samplesPerBar_ * loopBars_;
        if (!freeLength_ && sampleInLoop_ >= samplesPerLoop_) {
            sampleInLoop_ = sampleInLoop_ % samplesPerLoop_;
        }
    }

    void resetVoices() noexcept {
        toneEnv_ = kickEnv_ = snareEnv_ = hatEnv_ = 0.0f;
    }

    void fireCountInClick(bool accent) noexcept {
        toneFreq_ = accent ? 1380.0f : 920.0f;
        tonePhase_ = 0.0f;
        toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.018f));
        toneEnv_ = accent ? 0.65f : 0.45f;
    }

    void triggerGrooveSub(int beat, int subInBeat, int subIdx) noexcept {
        const bool isBeat = (subInBeat == 0);
        const bool isEighth = (subInBeat == 0 || subInBeat == 2);
        const bool isBarStart = (beat == 0 && subInBeat == 0);
        const float accMul = (isBarStart && accentBeat1_) ? 1.30f : 1.0f;

        switch (static_cast<ClickStyle>(clickStyle_)) {
            case ClickStyle::Classic:
                if (isBeat) {
                    toneFreq_ = (isBarStart && accentBeat1_) ? 1320.0f : 880.0f;
                    tonePhase_ = 0.0f;
                    toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.016f));
                    toneEnv_ = 0.55f * accMul;
                }
                break;

            case ClickStyle::Woodblock:
                if (isBeat) {
                    toneFreq_ = (isBarStart && accentBeat1_) ? 940.0f : 720.0f;
                    tonePhase_ = 0.0f;
                    toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.022f));
                    toneEnv_ = 0.65f * accMul;
                }
                break;

            case ClickStyle::ClosedHat:
                if (isEighth) {
                    hatDecay_ = std::exp(-1.0f / (sampleRate_ * (isBeat ? 0.032f : 0.020f)));
                    hatEnv_ = (isBeat ? 0.52f : 0.30f) * accMul;
                }
                break;

            case ClickStyle::Rimshot:
                if (isBeat) {
                    toneFreq_ = (isBarStart && accentBeat1_) ? 1750.0f : 1420.0f;
                    tonePhase_ = 0.0f;
                    toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.008f));
                    toneEnv_ = 0.55f * accMul;
                    hatDecay_ = std::exp(-1.0f / (sampleRate_ * 0.010f));
                    hatEnv_ = 0.35f * accMul;
                }
                break;

            case ClickStyle::KickSnare: {
                if (isEighth) {
                    hatDecay_ = std::exp(-1.0f / (sampleRate_ * 0.022f));
                    hatEnv_ = isBeat ? 0.28f : 0.18f;
                }
                if (isBeat) {
                    if (beat == 0 || (beatsPerBar_ == 4 && beat == 2) || (beatsPerBar_ == 6 && beat == 3)) {
                        kickPhase_ = 0.0f;
                        kickFreq_ = 145.0f;
                        kickEnv_ = 0.85f * accMul;
                    } else if ((beatsPerBar_ == 4 && (beat == 1 || beat == 3)) || (beatsPerBar_ == 3 && beat == 2)) {
                        snareEnv_ = 0.65f;
                        toneFreq_ = 195.0f;
                        tonePhase_ = 0.0f;
                        toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.045f));
                        toneEnv_ = 0.35f;
                    }
                }
                break;
            }

            case ClickStyle::Groove808: {
                // Musical 808 backing groove: syncopated kick, crisp snare on 2/4, swung hats
                if (subInBeat == 0 || subInBeat == 2) {
                    const bool open = (beat == beatsPerBar_ - 1 && subInBeat == 2);
                    hatDecay_ = std::exp(-1.0f / (sampleRate_ * (open ? 0.14f : 0.024f)));
                    hatEnv_ = (open ? 0.38f : (isBeat ? 0.32f : 0.22f)) * accMul;
                }
                if (subIdx == 0 || subIdx == 6 || subIdx == 10) {
                    kickPhase_ = 0.0f;
                    kickFreq_ = 155.0f;
                    kickEnv_ = (subIdx == 0 ? 0.90f : 0.72f) * accMul;
                }
                if (beatsPerBar_ == 4 && (subIdx == 4 || subIdx == 12)) {
                    snareEnv_ = 0.72f;
                    toneFreq_ = 190.0f;
                    tonePhase_ = 0.0f;
                    toneDecay_ = std::exp(-1.0f / (sampleRate_ * 0.055f));
                    toneEnv_ = 0.42f;
                } else if (beatsPerBar_ != 4 && isBeat && beat == beatsPerBar_ / 2) {
                    snareEnv_ = 0.68f;
                }
                break;
            }
        }
    }

    inline float nextNoise() noexcept {
        rng_ = rng_ * 1664525u + 1013904223u;
        return static_cast<float>(static_cast<int32_t>(rng_)) * (1.0f / 2147483648.0f);
    }

    float renderVoices() noexcept {
        float out = 0.0f;

        // Pitched click / woodblock / snare body
        if (toneEnv_ > 0.0005f) {
            const float body = std::sin(tonePhase_);
            const float harmonic = (clickStyle_ == 1) ? (0.35f * std::sin(tonePhase_ * 2.75f)) : 0.0f;
            out += (body + harmonic) * toneEnv_;
            tonePhase_ += (2.0f * 3.1415926535f * toneFreq_) / static_cast<float>(sampleRate_);
            toneEnv_ *= toneDecay_;
        }

        // 808 Punchy Kick
        if (kickEnv_ > 0.0005f) {
            out += std::tanh(std::sin(kickPhase_) * 1.6f) * kickEnv_;
            kickPhase_ += (2.0f * 3.1415926535f * kickFreq_) / static_cast<float>(sampleRate_);
            kickFreq_ = 46.0f + (kickFreq_ - 46.0f) * 0.9965f;
            kickEnv_ *= std::exp(-1.0f / (sampleRate_ * 0.16f));
        }

        // Snare noise burst
        if (snareEnv_ > 0.0005f) {
            const float n = nextNoise();
            snareHp_ = n - snareLast_;
            snareLast_ = n * 0.7f;
            out += snareHp_ * snareEnv_ * 0.55f;
            snareEnv_ *= std::exp(-1.0f / (sampleRate_ * 0.085f));
        }

        // Crisp Hi-Hat / Rim metallic transient
        if (hatEnv_ > 0.0005f) {
            const float n = nextNoise();
            const float hp = n - hatLast_;
            hatLast_ = n * 0.88f;
            out += hp * hatEnv_ * 0.45f;
            hatEnv_ *= hatDecay_;
        }

        return std::clamp(out, -1.0f, 1.0f);
    }

    int32_t sampleRate_ = 48000;
    float bpm_ = 120.0f;
    int loopBars_ = 8;
    int beatsPerBar_ = 4;
    int countInBars_ = 2;
    bool freeLength_ = false;
    bool playing_ = false;
    bool metronomeEnabled_ = true;
    bool accentBeat1_ = true;
    int clickStyle_ = 0;
    float swing_ = 0.0f;
    float metronomeVol_ = 0.65f;

    int64_t samplesPerBeat_ = 24000;
    int64_t samplesPerBar_ = 96000;
    int64_t samplesPerLoop_ = 768000;
    int64_t sampleInLoop_ = 0;
    int64_t totalSamplesElapsed_ = 0;
    int64_t countInSamplesLeft_ = 0;
    int64_t countInTotalSamples_ = 0;
    int lastSubIdx_ = -1;
    int lastCountInBeat_ = -1;

    // Synthesis voice states
    float toneFreq_ = 880.0f, tonePhase_ = 0.0f, toneEnv_ = 0.0f, toneDecay_ = 0.99f;
    float kickFreq_ = 55.0f, kickPhase_ = 0.0f, kickEnv_ = 0.0f;
    float snareEnv_ = 0.0f, snareHp_ = 0.0f, snareLast_ = 0.0f;
    float hatEnv_ = 0.0f, hatDecay_ = 0.99f, hatLast_ = 0.0f;
    uint32_t rng_ = 2463534242u;
};

} // namespace pixelabe
