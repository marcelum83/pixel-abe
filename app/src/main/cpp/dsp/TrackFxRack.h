#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace pixelabe {

/**
 * Per-Track Guitar & Studio FX Parameter IDs:
 * 0: eqLowDb (-12..12)
 * 1: eqMidDb (-12..12)
 * 2: eqHighDb (-12..12)
 * 3: filterCutoff (0..1)
 * 4: filterReso (0..0.82)
 * 5: ampMode (0=Off, 1=Clean Twin, 2=Crunch, 3=Lead Stack)
 * 6: drive (0..1)         -- Overdrive / Distortion
 * 7: comp (0..1)          -- Studio Compressor
 * 8: chorusMix (0..1)     -- Stereo BBD Guitar Chorus
 * 9: phaserMix (0..1)     -- 4-Stage Stereo Phaser
 * 10: delayMix (0..0.85)
 * 11: delayFeedback (0..0.82)
 * 12: delayDiv (0=1/8, 1=3/16, 2=1/4, 3=1/2)
 * 13: reverbMix (0..0.85)
 * 14: reverbSize (0.1..0.92)
 * 15: noiseGate (0..1)    -- Smooth Input/Track Noise Gate (silences room hiss & pickup hum)
 * 16: octaveMix (0..1)    -- Boss OC-2 Analog Sub-Octave Bass Pedal (guitar -> bass!)
 */
struct FxParams {
    std::atomic<float> eqLowDb{0.0f};
    std::atomic<float> eqMidDb{0.0f};
    std::atomic<float> eqHighDb{0.0f};
    std::atomic<float> filterCutoff{1.0f};
    std::atomic<float> filterReso{0.08f};
    std::atomic<int32_t> ampMode{0};
    std::atomic<float> drive{0.0f};
    std::atomic<float> comp{0.0f};
    std::atomic<float> chorusMix{0.0f};
    std::atomic<float> phaserMix{0.0f};
    std::atomic<float> delayMix{0.0f};
    std::atomic<float> delayFeedback{0.35f};
    std::atomic<int32_t> delayDiv{1};
    std::atomic<float> reverbMix{0.0f};
    std::atomic<float> reverbSize{0.55f};
    std::atomic<float> noiseGate{0.0f};
    std::atomic<float> octaveMix{0.0f};
};

/**
 * Lock-free stereo Guitar & Studio FX Rack:
 * Noise Gate -> OC-2 Sub-Octave Bass Pedal -> Amp Sim (w/ Cab Filter) -> Overdrive/Distortion ->
 * 3-Band EQ -> Resonant Filter -> Compressor -> Stereo Chorus -> 4-Stage Phaser ->
 * Tempo-Synced Ping-Pong Delay -> Stereo Reverb.
 * Zero allocations on the real-time audio callback thread.
 */
class TrackFxRack {
public:
    FxParams params;

    void prepare(int32_t sampleRate) {
        sr_ = std::max(8000, sampleRate);
        delayBufLen_ = static_cast<size_t>(sr_ * 2);
        delayL_.assign(delayBufLen_, 0.0f);
        delayR_.assign(delayBufLen_, 0.0f);
        delayWrite_ = 0;

        chorusBufLen_ = std::max<size_t>(512, static_cast<size_t>(sr_ * 0.055f));
        chorusL_.assign(chorusBufLen_, 0.0f);
        chorusR_.assign(chorusBufLen_, 0.0f);
        chorusWrite_ = 0;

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

        lowAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 220.0f / static_cast<float>(sr_));
        highAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 3200.0f / static_cast<float>(sr_));
        cabLpAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 4100.0f / static_cast<float>(sr_));
        cabHpAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 85.0f / static_cast<float>(sr_));
        octTrackAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 340.0f / static_cast<float>(sr_));
        octOutAlpha_ = 1.0f - std::exp(-2.0f * 3.14159265f * 260.0f / static_cast<float>(sr_));
        gateAtkAlpha_ = 1.0f - std::exp(-1.0f / (static_cast<float>(sr_) * 0.002f));
        gateRelAlpha_ = 1.0f - std::exp(-1.0f / (static_cast<float>(sr_) * 0.065f));
        resetState();
    }

    void resetState() noexcept {
        lowStateL_ = lowStateR_ = highStateL_ = highStateR_ = 0.0f;
        cabLpL_ = cabLpR_ = cabHpL_ = cabHpR_ = 0.0f;
        svfIc1L_ = svfIc2L_ = svfIc1R_ = svfIc2R_ = 0.0f;
        compEnv_ = 0.0f;
        gateEnv_ = 0.0f;
        gateGain_ = 1.0f;
        octLp1_ = octLp2_ = octEnv_ = octOutLp1_ = octOutLp2_ = 0.0f;
        octSchmitt_ = false;
        octFlip_ = 1.0f;
        chorusLfo_ = 0.0f;
        phaserLfo_ = 0.0f;
        phaserFbL_ = phaserFbR_ = 0.0f;
        phaserApL_.fill(0.0f);
        phaserApR_.fill(0.0f);
        std::fill(delayL_.begin(), delayL_.end(), 0.0f);
        std::fill(delayR_.begin(), delayR_.end(), 0.0f);
        std::fill(chorusL_.begin(), chorusL_.end(), 0.0f);
        std::fill(chorusR_.begin(), chorusR_.end(), 0.0f);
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

    void setParam(int paramId, float value) noexcept {
        switch (paramId) {
            case 0: params.eqLowDb.store(std::clamp(value, -12.0f, 12.0f), std::memory_order_relaxed); break;
            case 1: params.eqMidDb.store(std::clamp(value, -12.0f, 12.0f), std::memory_order_relaxed); break;
            case 2: params.eqHighDb.store(std::clamp(value, -12.0f, 12.0f), std::memory_order_relaxed); break;
            case 3: params.filterCutoff.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 4: params.filterReso.store(std::clamp(value, 0.0f, 0.82f), std::memory_order_relaxed); break;
            case 5: params.ampMode.store(std::clamp(static_cast<int32_t>(std::lround(value)), 0, 3), std::memory_order_relaxed); break;
            case 6: params.drive.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 7: params.comp.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 8: params.chorusMix.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 9: params.phaserMix.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 10: params.delayMix.store(std::clamp(value, 0.0f, 0.85f), std::memory_order_relaxed); break;
            case 11: params.delayFeedback.store(std::clamp(value, 0.0f, 0.82f), std::memory_order_relaxed); break;
            case 12: params.delayDiv.store(std::clamp(static_cast<int32_t>(std::lround(value)), 0, 3), std::memory_order_relaxed); break;
            case 13: params.reverbMix.store(std::clamp(value, 0.0f, 0.85f), std::memory_order_relaxed); break;
            case 14: params.reverbSize.store(std::clamp(value, 0.1f, 0.92f), std::memory_order_relaxed); break;
            case 15: params.noiseGate.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            case 16: params.octaveMix.store(std::clamp(value, 0.0f, 1.0f), std::memory_order_relaxed); break;
            default: break;
        }
    }

    inline void processSample(float& l, float& r, float bpm) noexcept {
        // 0. Smooth Noise Gate (before Amp/Drive so pickup hum & room noise vanish cleanly)
        const float gateKnob = params.noiseGate.load(std::memory_order_relaxed);
        if (gateKnob > 0.01f) {
            const float lvl = std::max(std::fabs(l), std::fabs(r));
            gateEnv_ += ((lvl > gateEnv_) ? gateAtkAlpha_ : gateRelAlpha_) * (lvl - gateEnv_);
            const float thresh = 0.002f + gateKnob * gateKnob * 0.14f;
            const float targetG = (gateEnv_ >= thresh) ? 1.0f : (gateEnv_ < thresh * 0.65f ? 0.0f : gateGain_);
            gateGain_ += ((targetG > gateGain_) ? gateAtkAlpha_ : gateRelAlpha_) * (targetG - gateGain_);
            l *= gateGain_;
            r *= gateGain_;
        }

        // 0b. Boss OC-2 Analog Sub-Octave Bass Pedal (Guitar -> Fat Sub Bass!)
        const float octMix = params.octaveMix.load(std::memory_order_relaxed);
        if (octMix > 0.01f) {
            const float mono = 0.5f * (l + r);
            // 2-pole low-pass to isolate guitar fundamental for rock-solid octave tracking
            octLp1_ += octTrackAlpha_ * (mono - octLp1_);
            octLp2_ += octTrackAlpha_ * (octLp1_ - octLp2_);
            // Envelope follower of fundamental
            const float absM = std::fabs(mono);
            octEnv_ += ((absM > octEnv_) ? 0.025f : 0.0015f) * (absM - octEnv_);
            // Schmitt trigger + divide-by-2 flip-flop (true analog -1 octave square wave)
            constexpr float kHyst = 0.004f;
            if (!octSchmitt_ && octLp2_ > kHyst) {
                octSchmitt_ = true;
                octFlip_ = -octFlip_;
            } else if (octSchmitt_ && octLp2_ < -kHyst) {
                octSchmitt_ = false;
            }
            // Warm analog bass filter shapes square divider into woody round sub-bass
            const float rawSub = octFlip_ * octEnv_ * 1.45f;
            octOutLp1_ += octOutAlpha_ * (rawSub - octOutLp1_);
            octOutLp2_ += octOutAlpha_ * (octOutLp1_ - octOutLp2_);
            const float sub = std::tanh(octOutLp2_ * 1.35f);
            // At 100% mix, turns guitar into pure solo bass; at 40-60%, thickens riff with octave below!
            const float dryG = 1.0f - octMix * 0.85f;
            const float wetG = octMix * 1.15f;
            l = l * dryG + sub * wetG;
            r = r * dryG + sub * wetG;
        }

        // 1. Guitar Amp Simulation + Speaker Cabinet Filter
        const int amp = params.ampMode.load(std::memory_order_relaxed);
        if (amp > 0) {
            const float pre = (amp == 1) ? 2.1f : (amp == 2 ? 6.5f : 16.0f);
            const float bias = (amp == 1) ? 0.05f : (amp == 2 ? 0.14f : 0.22f);
            const float makeup = (amp == 1) ? 0.85f : (amp == 2 ? 0.68f : 0.56f);
            l = (std::tanh((l + bias * 0.15f) * pre) - std::tanh(bias * 0.15f * pre)) * makeup;
            r = (std::tanh((r + bias * 0.15f) * pre) - std::tanh(bias * 0.15f * pre)) * makeup;
            cabHpL_ += cabHpAlpha_ * (l - cabHpL_);
            cabHpR_ += cabHpAlpha_ * (r - cabHpR_);
            l -= cabHpL_;
            r -= cabHpR_;
            cabLpL_ += cabLpAlpha_ * (l - cabLpL_);
            cabLpR_ += cabLpAlpha_ * (r - cabLpR_);
            l = cabLpL_;
            r = cabLpR_;
        }

        // 2. Overdrive / Distortion pedal
        const float drv = params.drive.load(std::memory_order_relaxed);
        if (drv > 0.01f) {
            const float pre = 1.0f + drv * 18.0f;
            const float norm = 1.0f / std::tanh(pre);
            l = std::tanh(l * pre) * norm;
            r = std::tanh(r * pre) * norm;
        }

        // 3. 3-Band EQ
        const float eqLo = params.eqLowDb.load(std::memory_order_relaxed);
        const float eqMi = params.eqMidDb.load(std::memory_order_relaxed);
        const float eqHi = params.eqHighDb.load(std::memory_order_relaxed);
        if (std::fabs(eqLo) > 0.05f || std::fabs(eqMi) > 0.05f || std::fabs(eqHi) > 0.05f) {
            const float gLo = dbToGain(eqLo);
            const float gMi = dbToGain(eqMi);
            const float gHi = dbToGain(eqHi);

            lowStateL_ += lowAlpha_ * (l - lowStateL_);
            highStateL_ += highAlpha_ * (l - highStateL_);
            l = lowStateL_ * gLo + (highStateL_ - lowStateL_) * gMi + (l - highStateL_) * gHi;

            lowStateR_ += lowAlpha_ * (r - lowStateR_);
            highStateR_ += highAlpha_ * (r - highStateR_);
            r = lowStateR_ * gLo + (highStateR_ - lowStateR_) * gMi + (r - highStateR_) * gHi;
        }

        // 4. Resonant Cytomic SVF Low-Pass Filter
        const float cutNorm = params.filterCutoff.load(std::memory_order_relaxed);
        if (cutNorm < 0.99f) {
            const float freq = 110.0f * std::pow(160.0f, std::clamp(cutNorm, 0.0f, 1.0f));
            const float g = std::tan(3.14159265f * std::min(freq, sr_ * 0.42f) / static_cast<float>(sr_));
            const float reso = std::clamp(params.filterReso.load(std::memory_order_relaxed), 0.0f, 0.85f);
            const float k = 2.0f - 1.85f * reso;
            const float a1 = 1.0f / (1.0f + g * (g + k));
            const float a2 = g * a1;
            const float a3 = g * a2;

            const float v3L = l - svfIc2L_;
            const float v1L = a1 * svfIc1L_ + a2 * v3L;
            const float v2L = svfIc2L_ + a2 * svfIc1L_ + a3 * v3L;
            svfIc1L_ = 2.0f * v1L - svfIc1L_;
            svfIc2L_ = 2.0f * v2L - svfIc2L_;
            l = v2L;

            const float v3R = r - svfIc2R_;
            const float v1R = a1 * svfIc1R_ + a2 * v3R;
            const float v2R = svfIc2R_ + a2 * svfIc1R_ + a3 * v3R;
            svfIc1R_ = 2.0f * v1R - svfIc1R_;
            svfIc2R_ = 2.0f * v2R - svfIc2R_;
            r = v2R;
        }

        // 5. Smooth Feed-Forward Compressor
        const float cmp = params.comp.load(std::memory_order_relaxed);
        if (cmp > 0.01f) {
            const float lvl = std::max(std::fabs(l), std::fabs(r));
            const float coeff = (lvl > compEnv_) ? 0.015f : 0.0008f;
            compEnv_ += coeff * (lvl - compEnv_);
            const float thresh = 0.65f - cmp * 0.45f;
            float gr = 1.0f;
            if (compEnv_ > thresh && compEnv_ > 1e-5f) {
                const float ratio = 1.0f + cmp * 5.0f;
                gr = (thresh + (compEnv_ - thresh) / ratio) / compEnv_;
            }
            const float makeup = 1.0f + cmp * 0.72f;
            l *= gr * makeup;
            r *= gr * makeup;
        }

        // 6. Stereo BBD Guitar Chorus
        const float cMix = params.chorusMix.load(std::memory_order_relaxed);
        if (chorusBufLen_ > 0 && cMix > 0.01f) {
            chorusL_[chorusWrite_] = l;
            chorusR_[chorusWrite_] = r;

            chorusLfo_ += (2.0f * 3.14159265f * 0.75f) / static_cast<float>(sr_);
            if (chorusLfo_ > 6.2831853f) chorusLfo_ -= 6.2831853f;
            const float modL = (0.014f + 0.0055f * std::sin(chorusLfo_)) * static_cast<float>(sr_);
            const float modR = (0.014f + 0.0055f * std::cos(chorusLfo_)) * static_cast<float>(sr_);

            const float wetL = readFrac(chorusL_, chorusWrite_, modL);
            const float wetR = readFrac(chorusR_, chorusWrite_, modR);
            chorusWrite_ = (chorusWrite_ + 1) % chorusBufLen_;

            l = l * (1.0f - cMix * 0.35f) + wetL * cMix * 0.65f;
            r = r * (1.0f - cMix * 0.35f) + wetR * cMix * 0.65f;
        } else if (chorusBufLen_ > 0) {
            chorusL_[chorusWrite_] = l;
            chorusR_[chorusWrite_] = r;
            chorusWrite_ = (chorusWrite_ + 1) % chorusBufLen_;
        }

        // 7. 4-Stage Stereo Guitar Phaser
        const float pMix = params.phaserMix.load(std::memory_order_relaxed);
        if (pMix > 0.01f) {
            phaserLfo_ += (2.0f * 3.14159265f * 0.42f) / static_cast<float>(sr_);
            if (phaserLfo_ > 6.2831853f) phaserLfo_ -= 6.2831853f;
            const float sweepL = 320.0f + 1650.0f * (0.5f + 0.5f * std::sin(phaserLfo_));
            const float sweepR = 320.0f + 1650.0f * (0.5f + 0.5f * std::sin(phaserLfo_ + 1.1f));
            const float aL = (1.0f - 3.14159265f * sweepL / sr_) / (1.0f + 3.14159265f * sweepL / sr_);
            const float aR = (1.0f - 3.14159265f * sweepR / sr_) / (1.0f + 3.14159265f * sweepR / sr_);

            float xL = l + phaserFbL_ * 0.48f;
            float xR = r + phaserFbR_ * 0.48f;
            for (int st = 0; st < 4; ++st) {
                const float yL = -aL * xL + phaserApL_[st];
                phaserApL_[st] = xL + aL * yL;
                xL = yL;

                const float yR = -aR * xR + phaserApR_[st];
                phaserApR_[st] = xR + aR * yR;
                xR = yR;
            }
            phaserFbL_ = std::clamp(xL, -1.5f, 1.5f);
            phaserFbR_ = std::clamp(xR, -1.5f, 1.5f);
            l = l * (1.0f - pMix * 0.45f) + xL * pMix * 0.55f;
            r = r * (1.0f - pMix * 0.45f) + xR * pMix * 0.55f;
        }

        // 8. Tempo-Synced Stereo Ping-Pong Delay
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

        // 9. Stereo Schroeder/Freeverb Reverb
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

    static inline float readFrac(const std::vector<float>& buf, size_t writeIdx, float delaySamples) noexcept {
        const size_t len = buf.size();
        const float pos = static_cast<float>(writeIdx) - delaySamples + static_cast<float>(len);
        const size_t i0 = static_cast<size_t>(pos) % len;
        const size_t i1 = (i0 + 1) % len;
        const float frac = pos - std::floor(pos);
        return buf[i0] + (buf[i1] - buf[i0]) * frac;
    }

    int32_t sr_ = 48000;
    float lowAlpha_ = 0.028f, highAlpha_ = 0.34f;
    float cabLpAlpha_ = 0.42f, cabHpAlpha_ = 0.011f;
    float octTrackAlpha_ = 0.044f, octOutAlpha_ = 0.034f;
    float gateAtkAlpha_ = 0.01f, gateRelAlpha_ = 0.0003f;

    float lowStateL_ = 0.0f, lowStateR_ = 0.0f;
    float highStateL_ = 0.0f, highStateR_ = 0.0f;
    float cabLpL_ = 0.0f, cabLpR_ = 0.0f, cabHpL_ = 0.0f, cabHpR_ = 0.0f;
    float svfIc1L_ = 0.0f, svfIc2L_ = 0.0f, svfIc1R_ = 0.0f, svfIc2R_ = 0.0f;
    float compEnv_ = 0.0f;
    float gateEnv_ = 0.0f, gateGain_ = 1.0f;

    // OC-2 Sub-Octave state
    float octLp1_ = 0.0f, octLp2_ = 0.0f, octEnv_ = 0.0f, octOutLp1_ = 0.0f, octOutLp2_ = 0.0f;
    bool octSchmitt_ = false;
    float octFlip_ = 1.0f;

    std::vector<float> chorusL_, chorusR_;
    size_t chorusBufLen_ = 0, chorusWrite_ = 0;
    float chorusLfo_ = 0.0f;

    float phaserLfo_ = 0.0f, phaserFbL_ = 0.0f, phaserFbR_ = 0.0f;
    std::array<float, 4> phaserApL_{};
    std::array<float, 4> phaserApR_{};

    std::vector<float> delayL_, delayR_;
    size_t delayBufLen_ = 0, delayWrite_ = 0;

    std::array<std::vector<float>, 4> combL_{}, combR_{};
    std::array<size_t, 4> combIdxL_{}, combIdxR_{};
    std::array<float, 4> combLpL_{}, combLpR_{};
    std::array<std::vector<float>, 2> apL_{}, apR_{};
    std::array<size_t, 2> apIdxL_{}, apIdxR_{};
};

} // namespace pixelabe
