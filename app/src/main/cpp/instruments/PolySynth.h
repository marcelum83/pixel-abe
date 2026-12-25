#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>

namespace pixelabe {

static constexpr int kSynthVoices = 4;
static constexpr int kSynthSteps = 16;
static constexpr int kSynthScenes = 4;

/**
 * 4-Voice Polyphonic Subtractive/FM Synth + 16-Step Note Sequencer.
 * Zero allocations on the audio callback thread.
 */
class PolySynth {
public:
    PolySynth() {
        for (int sc = 0; sc < kSynthScenes; ++sc) {
            for (int st = 0; st < kSynthSteps; ++st) {
                seqNotes_[sc][st].store(-1, std::memory_order_relaxed);
            }
        }
    }

    void prepare(int32_t sampleRate) noexcept {
        sr_ = std::max(8000, sampleRate);
    }

    // Macro parameters
    void setWaveMix(float v) noexcept { waveMix_.store(std::clamp(v, 0.0f, 1.0f), std::memory_order_relaxed); }
    void setCutoff(float v) noexcept { cutoff_.store(std::clamp(v, 0.05f, 1.0f), std::memory_order_relaxed); }
    void setDecay(float v) noexcept { decay_.store(std::clamp(v, 0.05f, 1.0f), std::memory_order_relaxed); }
    void setDrive(float v) noexcept { drive_.store(std::clamp(v, 0.0f, 1.0f), std::memory_order_relaxed); }
    void setEnabled(bool en) noexcept { enabled_.store(en, std::memory_order_relaxed); }
    bool isEnabled() const noexcept { return enabled_.load(std::memory_order_relaxed); }

    void setSeqStep(int scene, int step, int midiNote) noexcept {
        if (scene < 0 || scene >= kSynthScenes || step < 0 || step >= kSynthSteps) return;
        seqNotes_[scene][step].store(midiNote, std::memory_order_relaxed);
    }

    int getSeqStep(int scene, int step) const noexcept {
        if (scene < 0 || scene >= kSynthScenes || step < 0 || step >= kSynthSteps) return -1;
        return seqNotes_[scene][step].load(std::memory_order_relaxed);
    }

    void clearScene(int scene) noexcept {
        if (scene < 0 || scene >= kSynthScenes) return;
        for (int st = 0; st < kSynthSteps; ++st) {
            seqNotes_[scene][st].store(-1, std::memory_order_relaxed);
        }
    }

    void triggerNote(int midiNote, float velocity = 0.85f) noexcept {
        pendingNote_.store(midiNote, std::memory_order_relaxed);
        pendingVel_.store(std::clamp(velocity, 0.1f, 1.0f), std::memory_order_release);
    }

    void releaseNote(int midiNote) noexcept {
        pendingRelease_.store(midiNote, std::memory_order_release);
    }

    void onStepTick(int scene, int step16) noexcept {
        if (!enabled_.load(std::memory_order_relaxed)) return;
        if (scene < 0 || scene >= kSynthScenes || step16 < 0 || step16 >= kSynthSteps) return;
        const int note = seqNotes_[scene][step16].load(std::memory_order_relaxed);
        if (note >= 24 && note <= 108) {
            allocateVoice(note, 0.78f, true);
        }
    }

    inline float renderSample() noexcept {
        // Drain UI note on/off
        const float pv = pendingVel_.exchange(0.0f, std::memory_order_acq_rel);
        if (pv > 0.0f) {
            allocateVoice(pendingNote_.load(std::memory_order_relaxed), pv, false);
        }
        const int rel = pendingRelease_.exchange(-1, std::memory_order_acq_rel);
        if (rel >= 0) {
            for (auto& v : voices_) {
                if (v.active && v.midiNote == rel) {
                    v.gate = false;
                }
            }
        }

        const float wMix = waveMix_.load(std::memory_order_relaxed);
        const float cut = cutoff_.load(std::memory_order_relaxed);
        const float decSec = 0.08f + decay_.load(std::memory_order_relaxed) * 1.4f;
        const float drv = drive_.load(std::memory_order_relaxed);
        const float decayMul = std::exp(-1.0f / (static_cast<float>(sr_) * decSec));
        const float relMul = std::exp(-1.0f / (static_cast<float>(sr_) * 0.18f));
        const float atkStep = 1.0f / (static_cast<float>(sr_) * 0.008f);

        float sum = 0.0f;
        for (auto& v : voices_) {
            if (!v.active) continue;

            // Envelope
            if (v.attacking) {
                v.env += atkStep;
                if (v.env >= 1.0f) {
                    v.env = 1.0f;
                    v.attacking = false;
                }
            } else if (v.gate && !v.oneShot) {
                v.env = std::max(0.55f, v.env * decayMul);
            } else {
                v.env *= (v.oneShot ? decayMul : relMul);
                if (v.env < 0.0008f) {
                    v.active = false;
                    continue;
                }
            }

            // Oscillator: morph Triangle -> Saw -> Sub-Square
            v.phase += v.freq / static_cast<float>(sr_);
            if (v.phase >= 1.0f) v.phase -= 1.0f;
            const float tri = 1.0f - 4.0f * std::fabs(v.phase - 0.5f);
            const float saw = 2.0f * v.phase - 1.0f;
            const float sq = (v.phase < 0.5f) ? 0.85f : -0.85f;
            float osc = (wMix < 0.5f)
                ? (tri * (1.0f - wMix * 2.0f) + saw * (wMix * 2.0f))
                : (saw * (1.0f - (wMix - 0.5f) * 2.0f) + sq * ((wMix - 0.5f) * 2.0f));

            // Envelope-modulated resonant low-pass filter
            const float fNorm = std::clamp(cut * (0.35f + 0.65f * v.env), 0.04f, 0.98f);
            const float lpAlpha = 1.0f - std::exp(-2.0f * 3.14159265f * (140.0f * std::pow(75.0f, fNorm)) / static_cast<float>(sr_));
            v.lp1 += lpAlpha * (osc - v.lp1);
            v.lp2 += lpAlpha * (v.lp1 - v.lp2);

            sum += v.lp2 * v.env * v.vel;
        }

        sum *= 0.34f;
        if (drv > 0.01f) {
            const float pre = 1.0f + drv * 4.5f;
            sum = std::tanh(sum * pre) / std::tanh(pre);
        }
        return sum;
    }

private:
    struct Voice {
        bool active = false;
        bool gate = false;
        bool attacking = false;
        bool oneShot = false;
        int midiNote = 60;
        float freq = 261.63f;
        float phase = 0.0f;
        float env = 0.0f;
        float vel = 0.8f;
        float lp1 = 0.0f;
        float lp2 = 0.0f;
    };

    void allocateVoice(int midiNote, float vel, bool oneShot) noexcept {
        Voice* target = nullptr;
        for (auto& v : voices_) {
            if (!v.active || v.midiNote == midiNote) {
                target = &v;
                break;
            }
        }
        if (!target) {
            target = &voices_[nextSteal_++ % kSynthVoices];
        }
        target->active = true;
        target->gate = true;
        target->attacking = true;
        target->oneShot = oneShot;
        target->midiNote = midiNote;
        target->freq = 440.0f * std::pow(2.0f, (static_cast<float>(midiNote) - 69.0f) / 12.0f);
        target->vel = vel;
        target->env = 0.0f;
    }

    int32_t sr_ = 48000;
    uint32_t nextSteal_ = 0;
    std::array<Voice, kSynthVoices> voices_{};
    std::atomic<bool> enabled_{false};
    std::atomic<float> waveMix_{0.35f};
    std::atomic<float> cutoff_{0.72f};
    std::atomic<float> decay_{0.42f};
    std::atomic<float> drive_{0.15f};
    std::atomic<int> pendingNote_{60};
    std::atomic<float> pendingVel_{0.0f};
    std::atomic<int> pendingRelease_{-1};
    std::array<std::array<std::atomic<int>, kSynthSteps>, kSynthScenes> seqNotes_{};
};

} // namespace pixelabe
