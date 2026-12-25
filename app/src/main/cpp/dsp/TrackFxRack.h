#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace pixelabe {

struct FxParams {
    std::atomic<float> eqLowDb{0.0f};       // -12 .. +12 dB
    std::atomic<float> eqMidDb{0.0f};       // -12 .. +12 dB
    std::atomic<float> eqHighDb{0.0f};      // -12 .. +12 dB
    std::atomic<float> filterCutoff{1.0f};  // 0.0 (120Hz) .. 1.0 (18kHz, bypass)
    std::atomic<float> filterReso{0.1f};    // 0.0 .. 0.82
    std::atomic<float> drive{0.0f};         // 0.0 .. 1.0 (warm saturation + comp)
    std::atomic<float> comp{0.0f};          // 0.0 .. 1.0
    std::atomic<float> delayMix{0.0f};      // 0.0 .. 0.85
    std::atomic<float> delayFeedback{0.35f};// 0.0 .. 0.82
    std::atomic<int32_t> delayDiv{1};       // 0=1/8, 1=3/16 dotted, 2=1/4, 3=1/2
    std::atomic<float> reverbMix{0.0f};     // 0.0 .. 0.85
    std::atomic<float> reverbSize{0.55f};   // 0.1 .. 0.92
};

/**
 * Lock-free stereo per-track Studio FX Rack:
 * 3-Band EQ -> Resonant SVF Low-Pass -> Warm Drive/Compressor -> Tempo-Synced Stereo Delay -> Freeverb Stereo Reverb.
 * Zero allocations on the audio callback thread.
 */
class TrackFxRack {
public:
    FxParams params;

    void prepare(int32_t sampleRate) {
        sr_ = std::max(8000, sampleRate);
        // 2 seconds stereo delay ring buffer
        delayBufLen_ = static_cast<size_t>(sr_ * 2);
        delayL_.assign(delayBufLen_, 0.0f);
        delayR_.assign(delayBufLen_, 0.0f);
        delayWrite_ = 0;

        // Schroeder/Freeverb-style 4 parallel combs + 2 allpasses per channel
        constexpr int kCombBase[4] = {1116, 1188, 1277, 1356};
        constexpr int kApBase[2] = {556, 441};
        const float scale = static_cast<float>(sr_) / 44100.0f;
        for (int c = 0; c < 4; ++c) {
            const size_t nL = std::max<size_t>(64, static_cast<size_t>(kCombBase[c] * scale));
            const size_t nR = std::max<size_t>(64, static_cast<size_t>((kCombBase[c] + 23) * scale));
            combL_[c].assign(nL, 0.0f);
            combR_[c].assign(nR, 0.0f);
            combIdxL_[c] = 0;
            combIdxR_[c] = 0;
            combLpL_[c] = 0.0f;
            combLpR_[c] = 0.0f;
        }
        for (int a = 0; a < 2; ++a) {
            const size_t nL = std::max<size_t>(32, static_cast<size_t>(kApBase[a] * scale));
            const size_t nR = std::max<size_t>(32, static_cast<size_t>((kApBase[a] + 17) * scale));
            apL_[a].assign(nL, 0.0f);
            apR_[a].assign(nR, 0.0f);
            apIdxL_[a] = 0;
            apIdxR_[a] = 0;
        }

        // Fixed 3-band crossover one-pole coefficients (220Hz & 3200Hz)
        lowAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 220.0f / static_cast<float>(sr_));
        highAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 3200.0f / static_cast<float>(sr_));
        resetState();
    }

    void resetState() noexcept {
        lowStateL_ = lowStateR_ = 0.0f;
        highStateL_ = highStateR_ = 0.0f;
        svfIc1L_ = svfIc2L_ = svfIc1R_ = svfIc2R_ = 0.0f;
        compEnv_ = 0.0f;
        std::fill(delayL_.begin(), delayL_.end(), 0.0f);
        std::fill(delayR_.begin(), delayR_.end(), 0.0f);
        for (int c = 0; c < 4; ++c) {
            std::fill(combL_[c].begin(), combL_[c].end(), 0.0f);
            std::fill(combR_[c].begin(), combR_[c].end(), 0.0f);
            combLpL_[c] = combLpR_[c] = 0.0f;
        }
        for (int a = 0; a < 2; ++a) {
            std::fill(apL_[a].begin(), apL_[a].end(), 0.0f);
            std::fill(apR_[a].begin(), apR_[a].end(), 0.0f);
        }
    }

    inline void processSample(float& l, float& r, float bpm) noexcept {
        // 1. 3-Band Tilt/Crossover EQ (zero-cost musical bands)
        const float eqLo = params.eqLowDb.load(std::memory_order_relaxed);
        const float eqMi = params.eqMidDb.load(std::memory_order_relaxed);
        const float eqHi = params.eqHighDb.load(std::memory_order_relaxed);
        if (std::fabs(eqLo) > 0.05f || std::fabs(eqMi) > 0.05f || std::fabs(eqHi) > 0.05f) {
            const float gLo = dbToGain(eqLo);
            const float gMi = dbToGain(eqMi);
            const float gHi = dbToGain(eqHi);

            lowStateL_ += lowAlpha_ * (l - lowStateL_);
            highStateL_ += highAlpha_ * (l - highStateL_);
            const float midL = highStateL_ - lowStateL_;
            const float hiL = l - highStateL_;
            l = lowStateL_ * gLo + midL * gMi + hiL * gHi;

            lowStateR_ += lowAlpha_ * (r - lowStateR_);
            highStateR_ += highAlpha_ * (r - highStateR_);
            const float midR = highStateR_ - lowStateR_;
            const float hiR = r - highStateR_;
            r = lowStateR_ * gLo + midR * gMi + hiR * gHi;
        }

        // 2. Resonant State-Variable Low-Pass Filter (Cytomic TPT SVF)
        const float cutNorm = params.filterCutoff.load(std::memory_order_relaxed);
        if (cutNorm < 0.99f) {
            const float freq = 110.0f * std::pow(160.0f, std::clamp(cutNorm, 0.0f, 1.0f));
            const float g = std::tan(3.14159265f * std::min(freq, sr_ * 0.42f) / static_cast<float>(sr_));
            const float reso = std::clamp(params.filterReso.load(std::memory_order_relaxed), 0.0f, 0.85f);
            const float k = 2.0f - 1.85f * reso;
            const float a1 = 1.0f / (1.0f + g * (g + k));
            const float a2 = g * a1;
            const float a3 = g * a2;

            // Left
            const float v3L = l - svfIc2L_;
            const float v1L = a1 * svfIc1L_ + a2 * v3L;
            const float v2L = svfIc2L_ + a2 * svfIc1L_ + a3 * v3L;
            svfIc1L_ = 2.0f * v1L - svfIc1L_;
            svfIc2L_ = 2.0f * v2L - svfIc2L_;
            l = v2L;

            // Right
            const float v3R = r - svfIc2R_;
            const float v1R = a1 * svfIc1R_ + a2 * v3R;
            const float v2R = svfIc2R_ + a2 * svfIc1R_ + a3 * v3R;
            svfIc1R_ = 2.0f * v1R - svfIc1R_;
            svfIc2R_ = 2.0f * v2R - svfIc2R_;
            r = v2R;
        }

        // 3. Warm Tube-Style Overdrive / Saturation
        const float drv = params.drive.load(std::memory_order_relaxed);
        if (drv > 0.01f) {
            const float pre = 1.0f + drv * 11.0f;
            const float norm = 1.0f / std::tanh(pre);
            l = std::tanh(l * pre) * norm;
            r = std::tanh(r * pre) * norm;
        }

        // 4. Smooth RMS Feed-Forward Compressor
        const float cmp = params.comp.load(std::memory_order_relaxed);
        if (cmp > 0.01f) {
            const float lvl = std::max(std::fabs(l), std::fabs(r));
            const float coeff = (lvl > compEnv_) ? 0.015f : 0.0008f;
            compEnv_ += coeff * (lvl - compEnv_);
            const float thresh = 0.65f - cmp * 0.45f;
            float gr = 1.0f;
            if (compEnv_ > thresh && compEnv_ > 1e-5f) {
                const float ratio = 1.0f + cmp * 5.0f;
                const float target = thresh + (compEnv_ - thresh) / ratio;
                gr = target / compEnv_;
            }
            const float makeup = 1.0f + cmp * 0.75f;
            l *= gr * makeup;
            r *= gr * makeup;
        }

        // 5. Tempo-Synced Stereo Ping-Pong Delay
        const float dMix = params.delayMix.load(std::memory_order_relaxed);
        if (delayBufLen_ > 0 && dMix > 0.005f) {
            static constexpr float kDivBeats[4] = {0.5f, 0.75f, 1.0f, 2.0f};
            const int divIdx = std::clamp(params.delayDiv.load(std::memory_order_relaxed), 0, 3);
            const float sec = (60.0f / std::clamp(bpm, 40.0f, 220.0f)) * kDivBeats[divIdx];
            const size_t dSamples = std::clamp<size_t>(
                static_cast<size_t>(sec * static_cast<float>(sr_)),
                64,
                delayBufLen_ - 2);
            const size_t readIdx = (delayWrite_ + delayBufLen_ - dSamples) % delayBufLen_;
            const float wetL = delayL_[readIdx];
            const float wetR = delayR_[readIdx];
            const float fb = std::clamp(params.delayFeedback.load(std::memory_order_relaxed), 0.0f, 0.84f);

            // Ping-pong cross-feed
            delayL_[delayWrite_] = l + wetR * fb;
            delayR_[delayWrite_] = r + wetL * fb;
            delayWrite_ = (delayWrite_ + 1) % delayBufLen_;

            l = l * (1.0f - dMix * 0.35f) + wetL * dMix;
            r = r * (1.0f - dMix * 0.35f) + wetR * dMix;
        } else if (delayBufLen_ > 0) {
            delayL_[delayWrite_] = 0.0f;
            delayR_[delayWrite_] = 0.0f;
            delayWrite_ = (delayWrite_ + 1) % delayBufLen_;
        }

        // 6. Stereo Schroeder/Freeverb Reverb
        const float rMix = params.reverbMix.load(std::memory_order_relaxed);
        if (rMix > 0.005f && !combL_[0].empty()) {
            const float room = std::clamp(params.reverbSize.load(std::memory_order_relaxed), 0.1f, 0.92f);
            const float fb = 0.50f + room * 0.42f;
            constexpr float damp = 0.32f;
            const float inMono = (l + r) * 0.25f;

            float accL = 0.0f;
            float accR = 0.0f;
            for (int c = 0; c < 4; ++c) {
                const float outCL = combL_[c][combIdxL_[c]];
                combLpL_[c] = outCL * (1.0f - damp) + combLpL_[c] * damp;
                combL_[c][combIdxL_[c]] = inMono + combLpL_[c] * fb;
                combIdxL_[c] = (combIdxL_[c] + 1) % combL_[c].size();
                accL += outCL;

                const float outCR = combR_[c][combIdxR_[c]];
                combLpR_[c] = outCR * (1.0f - damp) + combLpR_[c] * damp;
                combR_[c][combIdxR_[c]] = inMono + combLpR_[c] * fb;
                combIdxR_[c] = (combIdxR_[c] + 1) % combR_[c].size();
                accR += outCR;
            }
            for (int a = 0; a < 2; ++a) {
                const float bufL = apL_[a][apIdxL_[a]];
                apL_[a][apIdxL_[a]] = accL + bufL * 0.5f;
                accL = bufL - accL * 0.5f;
                apIdxL_[a] = (apIdxL_[a] + 1) % apL_[a].size();

                const float bufR = apR_[a][apIdxR_[a]];
                apR_[a][apIdxR_[a]] = accR + bufR * 0.5f;
                accR = bufR - accR * 0.5f;
                apIdxR_[a] = (apIdxR_[a] + 1) % apR_[a].size();
            }

            l = l * (1.0f - rMix * 0.35f) + accL * rMix * 0.55f;
            r = r * (1.0f - rMix * 0.35f) + accR * rMix * 0.55f;
        }
    }

private:
    static inline float dbToGain(float db) noexcept {
        return std::pow(10.0f, std::clamp(db, -15.0f, 15.0f) / 20.0f);
    }

    int32_t sr_ = 48000;
    float lowAlpha_ = 0.028f;
    float highAlpha_ = 0.34f;
    float lowStateL_ = 0.0f, lowStateR_ = 0.0f;
    float highStateL_ = 0.0f, highStateR_ = 0.0f;
    float svfIc1L_ = 0.0f, svfIc2L_ = 0.0f;
    float svfIc1R_ = 0.0f, svfIc2R_ = 0.0f;
    float compEnv_ = 0.0f;

    std::vector<float> delayL_;
    std::vector<float> delayR_;
    size_t delayBufLen_ = 0;
    size_t delayWrite_ = 0;

    std::array<std::vector<float>, 4> combL_{};
    std::array<std::vector<float>, 4> combR_{};
    std::array<size_t, 4> combIdxL_{};
    std::array<size_t, 4> combIdxR_{};
    std::array<float, 4> combLpL_{};
    std::array<float, 4> combLpR_{};

    std::array<std::vector<float>, 2> apL_{};
    std::array<std::vector<float>, 2> apR_{};
    std::array<size_t, 2> apIdxL_{};
    std::array<size_t, 2> apIdxR_{};
};

} // namespace pixelabe
