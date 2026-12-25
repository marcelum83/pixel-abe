#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <vector>

namespace pixelabe {

static constexpr int kDrumPads = 6;   // 0=Kick, 1=Snare, 2=CHat, 3=OHat, 4=Clap, 5=Perc
static constexpr int kDrumSteps = 16;
static constexpr int kDrumScenes = 4;

/**
 * 6-Channel Hybrid C++ 808/909 Drum Synthesizer + Custom WAV One-Shot Sampler + 16-Step Sequencer.
 * Zero allocations on the audio callback thread.
 */
class DrumEngine {
public:
    DrumEngine() {
        // Starter musical groove on Scene A (so user hears a beat immediately when enabled)
        // Kick on 0, 4, 8, 12; Snare on 4, 12; CHat on every 2nd step
        setStep(0, 0, 0, true);
        setStep(0, 0, 6, true);
        setStep(0, 0, 8, true);
        setStep(0, 0, 10, true);
        setStep(0, 1, 4, true);
        setStep(0, 1, 12, true);
        for (int s = 0; s < 16; s += 2) setStep(0, 2, s, true);
        setStep(0, 3, 14, true);
    }

    void prepare(int32_t sampleRate) noexcept {
        sr_ = std::max(8000, sampleRate);
    }

    void setStep(int scene, int pad, int step, bool active) noexcept {
        if (scene < 0 || scene >= kDrumScenes || pad < 0 || pad >= kDrumPads || step < 0 || step >= kDrumSteps) return;
        patterns_[scene][pad][step].store(active, std::memory_order_relaxed);
    }

    bool getStep(int scene, int pad, int step) const noexcept {
        if (scene < 0 || scene >= kDrumScenes || pad < 0 || pad >= kDrumPads || step < 0 || step >= kDrumSteps) return false;
        return patterns_[scene][pad][step].load(std::memory_order_relaxed);
    }

    void clearScene(int scene) noexcept {
        if (scene < 0 || scene >= kDrumScenes) return;
        for (int p = 0; p < kDrumPads; ++p) {
            for (int s = 0; s < kDrumSteps; ++s) {
                patterns_[scene][p][s].store(false, std::memory_order_relaxed);
            }
        }
    }

    void setEnabled(bool en) noexcept { enabled_.store(en, std::memory_order_relaxed); }
    bool isEnabled() const noexcept { return enabled_.load(std::memory_order_relaxed); }

    void triggerPad(int pad, float velocity = 1.0f) noexcept {
        if (pad < 0 || pad >= kDrumPads) return;
        pendingTrig_[pad].store(std::clamp(velocity, 0.1f, 1.0f), std::memory_order_release);
    }

    /** Load custom mono 48kHz float WAV one-shot onto a pad (called from UI/IO thread). */
    void loadPadSample(int pad, std::vector<float> samples) {
        if (pad < 0 || pad >= kDrumPads) return;
        // Double-buffer swap: write into inactive slot then flip atomic index
        const int nextSlot = 1 - activeSampleBuf_[pad].load(std::memory_order_acquire);
        sampleStorage_[pad][nextSlot] = std::move(samples);
        sampleVoiceActive_[pad].store(false, std::memory_order_relaxed);
        activeSampleBuf_[pad].store(nextSlot, std::memory_order_release);
        useSample_[pad].store(!sampleStorage_[pad][nextSlot].empty(), std::memory_order_release);
    }

    void clearPadSample(int pad) {
        if (pad < 0 || pad >= kDrumPads) return;
        useSample_[pad].store(false, std::memory_order_release);
    }

    void onStepTick(int scene, int step16) noexcept {
        if (!enabled_.load(std::memory_order_relaxed)) return;
        if (scene < 0 || scene >= kDrumScenes || step16 < 0 || step16 >= kDrumSteps) return;
        for (int p = 0; p < kDrumPads; ++p) {
            if (patterns_[scene][p][step16].load(std::memory_order_relaxed)) {
                fireVoice(p, (step16 % 4 == 0) ? 1.0f : 0.82f);
            }
        }
    }

    inline float renderSample() noexcept {
        // Drain UI pad triggers
        for (int p = 0; p < kDrumPads; ++p) {
            const float v = pendingTrig_[p].exchange(0.0f, std::memory_order_acq_rel);
            if (v > 0.0f) {
                fireVoice(p, v);
            }
        }

        float sum = 0.0f;
        for (int p = 0; p < kDrumPads; ++p) {
            if (useSample_[p].load(std::memory_order_acquire)) {
                sum += renderCustomSample(p);
            } else {
                sum += renderSynthVoice(p);
            }
        }
        return sum * 0.72f;
    }

private:
    void fireVoice(int pad, float vel) noexcept {
        // Closed hat chokes Open hat
        if (pad == 2) {
            env_[3] = 0.0f;
            sampleVoiceActive_[3].store(false, std::memory_order_relaxed);
        }
        if (useSample_[pad].load(std::memory_order_acquire)) {
            samplePos_[pad] = 0;
            sampleVel_[pad] = vel;
            sampleVoiceActive_[pad].store(true, std::memory_order_relaxed);
            return;
        }
        vel_[pad] = vel;
        env_[pad] = 1.0f;
        phase_[pad] = 0.0f;
        age_[pad] = 0;
    }

    inline float nextNoise() noexcept {
        rng_ = rng_ * 1664525u + 1013904223u;
        return (static_cast<float>(rng_ >> 9) / 4194304.0f) - 1.0f;
    }

    inline float renderCustomSample(int p) noexcept {
        if (!sampleVoiceActive_[p].load(std::memory_order_relaxed)) return 0.0f;
        const int slot = activeSampleBuf_[p].load(std::memory_order_acquire);
        const auto& buf = sampleStorage_[p][slot];
        if (samplePos_[p] >= buf.size()) {
            sampleVoiceActive_[p].store(false, std::memory_order_relaxed);
            return 0.0f;
        }
        return buf[samplePos_[p]++] * sampleVel_[p];
    }

    inline float renderSynthVoice(int p) noexcept {
        if (env_[p] < 0.0005f) return 0.0f;
        const float t = static_cast<float>(age_[p]) / static_cast<float>(sr_);
        ++age_[p];
        float out = 0.0f;

        switch (p) {
            case 0: { // 808 Kick: pitch sweep 165Hz -> 48Hz + punchy click
                const float freq = 48.0f + 120.0f * std::exp(-t * 36.0f);
                phase_[0] += (2.0f * 3.14159265f * freq) / static_cast<float>(sr_);
                const float click = (t < 0.004f) ? nextNoise() * 0.45f * (1.0f - t / 0.004f) : 0.0f;
                env_[0] *= std::exp(-1.0f / (sr_ * 0.24f));
                out = std::tanh((std::sin(phase_[0]) * 1.35f + click) * env_[0]);
                break;
            }
            case 1: { // 909 Snare: 195Hz body + bright snapped noise
                const float bodyFreq = 195.0f + 90.0f * std::exp(-t * 45.0f);
                phase_[1] += (2.0f * 3.14159265f * bodyFreq) / static_cast<float>(sr_);
                const float body = std::sin(phase_[1]) * std::exp(-t * 22.0f);
                const float n = nextNoise();
                snareHp_ = 0.72f * (snareHp_ + n - snarePrevN_);
                snarePrevN_ = n;
                const float noise = snareHp_ * std::exp(-t * 14.0f);
                env_[1] *= std::exp(-1.0f / (sr_ * 0.14f));
                out = (body * 0.65f + noise * 0.85f) * env_[1];
                break;
            }
            case 2: { // Closed Hi-Hat
                const float n = nextNoise();
                hatHp_ = 0.86f * (hatHp_ + n - hatPrevN_);
                hatPrevN_ = n;
                env_[2] *= std::exp(-1.0f / (sr_ * 0.032f));
                out = hatHp_ * env_[2] * 0.7f;
                break;
            }
            case 3: { // Open Hi-Hat
                const float n = nextNoise();
                ohatHp_ = 0.88f * (ohatHp_ + n - ohatPrevN_);
                ohatPrevN_ = n;
                env_[3] *= std::exp(-1.0f / (sr_ * 0.22f));
                out = ohatHp_ * env_[3] * 0.65f;
                break;
            }
            case 4: { // 808 Clap (3 staggered bursts + tail)
                float burst = 0.0f;
                if (t < 0.036f) {
                    const float local = std::fmod(t, 0.012f);
                    burst = std::exp(-local * 260.0f);
                } else {
                    burst = std::exp(-(t - 0.036f) * 16.0f) * 0.75f;
                }
                const float n = nextNoise();
                clapBp_ = 0.78f * (clapBp_ + n - clapPrevN_);
                clapPrevN_ = n;
                env_[4] *= std::exp(-1.0f / (sr_ * 0.17f));
                out = clapBp_ * burst * env_[4] * 0.95f;
                break;
            }
            case 5: { // Woody Perc / Rim
                const float freq = 620.0f + 240.0f * std::exp(-t * 60.0f);
                phase_[5] += (2.0f * 3.14159265f * freq) / static_cast<float>(sr_);
                env_[5] *= std::exp(-1.0f / (sr_ * 0.055f));
                out = std::sin(phase_[5] + 0.6f * std::sin(phase_[5] * 2.4f)) * env_[5] * 0.75f;
                break;
            }
        }
        return out * vel_[p];
    }

    int32_t sr_ = 48000;
    uint32_t rng_ = 0x13579BDFu;
    std::atomic<bool> enabled_{false};
    std::array<std::array<std::array<std::atomic<bool>, kDrumSteps>, kDrumPads>, kDrumScenes> patterns_{};
    std::array<std::atomic<float>, kDrumPads> pendingTrig_{};

    std::array<float, kDrumPads> env_{};
    std::array<float, kDrumPads> vel_{};
    std::array<float, kDrumPads> phase_{};
    std::array<int32_t, kDrumPads> age_{};
    float snareHp_ = 0.0f, snarePrevN_ = 0.0f;
    float hatHp_ = 0.0f, hatPrevN_ = 0.0f;
    float ohatHp_ = 0.0f, ohatPrevN_ = 0.0f;
    float clapBp_ = 0.0f, clapPrevN_ = 0.0f;

    // Double-buffered WAV one-shot sample storage per pad
    std::array<std::array<std::vector<float>, 2>, kDrumPads> sampleStorage_{};
    std::array<std::atomic<int>, kDrumPads> activeSampleBuf_{};
    std::array<std::atomic<bool>, kDrumPads> useSample_{};
    std::array<std::atomic<bool>, kDrumPads> sampleVoiceActive_{};
    std::array<size_t, kDrumPads> samplePos_{};
    std::array<float, kDrumPads> sampleVel_{};
};

} // namespace pixelabe
