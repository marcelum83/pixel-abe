#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace pixelabe {

/**
 * Zero-Allocation Real-Time Audio Layer Reader supporting:
 * 1. Bit-exact direct readout when BPM == recordedBpm & 1x forward (zero coloration).
 * 2. Tape Modes: Half-Speed (0.5x octave-down), Normal (1x), Double-Speed (2x), and Reverse (REV).
 * 3. Pitch-Preserving Dual-Grain Hann-Window OLA Time-Stretch when project BPM != recordedBpm!
 */
class TimeStretchReader {
public:
    static constexpr int32_t kGrainLen = 2048; // ~42.6ms @ 48kHz — warm & transparent on guitar/bass

    void reset() noexcept {
        phase_ = 0;
        grainAStart_ = 0.0;
        grainBStart_ = 0.0;
        initialized_ = false;
    }

    /**
     * Read one sample for the given logical timeline position `logicalPos` inside a loop of `lengthFrames`.
     * - `bpmRatio = currentBpm / recordedBpm` (e.g. 1.10 when sped up 10%).
     * - `speedMode`: 0 = 0.5x Half-Speed Tape, 1 = 1x Normal, 2 = 2x Double-Speed Tape.
     * - `reverse`: true plays backwards.
     */
    inline float readSample(
        const std::vector<float>& buf,
        int32_t lengthFrames,
        int64_t logicalPos,
        float bpmRatio,
        int32_t speedMode,
        bool reverse) noexcept {
        if (lengthFrames <= 4) return 0.0f;

        const double len = static_cast<double>(lengthFrames);
        const float tapeSpeed = (speedMode == 0) ? 0.5f : (speedMode == 2 ? 2.0f : 1.0f);
        const bool needsStretch = (std::fabs(bpmRatio - 1.0f) > 0.004f);

        // Compute normalized target anchor position [0, len) on the source recording
        double targetPos = std::fmod(static_cast<double>(logicalPos) * static_cast<double>(bpmRatio) * static_cast<double>(tapeSpeed), len);
        if (targetPos < 0.0) targetPos += len;
        if (reverse) {
            targetPos = (len - 1.0) - targetPos;
            if (targetPos < 0.0) targetPos += len;
        }

        // Fast bit-exact / tape-interpolated path when no pitch-preserving BPM stretch is needed
        if (!needsStretch) {
            initialized_ = false;
            return sampleLinear(buf, lengthFrames, targetPos);
        }

        // Dual-Grain Overlap-Add Pitch-Preserving Time-Stretch:
        // Grain A & Grain B run 180° out of phase; each reads at natural tapeSpeed (preserving original pitch!)
        // while snapping its anchor to `targetPos` every kGrainLen samples so tempo stays 100% locked!
        if (!initialized_) {
            phase_ = 0;
            grainAStart_ = targetPos;
            grainBStart_ = targetPos;
            initialized_ = true;
        }

        const int32_t halfGrain = kGrainLen / 2;
        if (phase_ == 0) {
            grainAStart_ = targetPos;
        } else if (phase_ == halfGrain) {
            grainBStart_ = targetPos;
        }

        const int32_t ageA = phase_;
        const int32_t ageB = (phase_ + halfGrain) % kGrainLen;

        const double dir = reverse ? -1.0 : 1.0;
        const double posA = wrapPos(grainAStart_ + dir * static_cast<double>(ageA) * static_cast<double>(tapeSpeed), len);
        const double posB = wrapPos(grainBStart_ + dir * static_cast<double>(ageB) * static_cast<double>(tapeSpeed), len);

        // Hann window: sin²(pi * age / kGrainLen) — sums cleanly to 1.0 for 50% overlap!
        const float wA = hannWindow(ageA);
        const float wB = hannWindow(ageB);

        const float out = sampleLinear(buf, lengthFrames, posA) * wA +
                          sampleLinear(buf, lengthFrames, posB) * wB;

        phase_ = (phase_ + 1) % kGrainLen;
        return out;
    }

private:
    static inline double wrapPos(double p, double len) noexcept {
        double r = std::fmod(p, len);
        if (r < 0.0) r += len;
        return r;
    }

    static inline float hannWindow(int32_t age) noexcept {
        const float s = std::sin(3.1415926535f * static_cast<float>(age) / static_cast<float>(kGrainLen));
        return s * s;
    }

    static inline float sampleLinear(const std::vector<float>& buf, int32_t len, double pos) noexcept {
        const int32_t i0 = static_cast<int32_t>(pos) % len;
        const int32_t i1 = (i0 + 1) % len;
        const float frac = static_cast<float>(pos - std::floor(pos));
        return buf[i0] + (buf[i1] - buf[i0]) * frac;
    }

    int32_t phase_ = 0;
    double grainAStart_ = 0.0;
    double grainBStart_ = 0.0;
    bool initialized_ = false;
};

} // namespace pixelabe
