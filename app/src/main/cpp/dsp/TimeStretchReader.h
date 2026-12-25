#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace pixelabe {

/**
 * Zero-Allocation Real-Time Audio Layer Reader supporting:
 * 1. Non-destructive Crop Region [startSample .. startSample + regionLen) with 64-sample seam crossfade.
 * 2. Bit-exact direct readout when BPM == recordedBpm & 1x forward.
 * 3. Tape Modes: Half-Speed (0.5x), Normal (1x), Double-Speed (2x), and Reverse (REV).
 * 4. Pitch-Preserving Dual-Grain Hann-Window OLA Time-Stretch when project BPM != recordedBpm.
 */
class TimeStretchReader {
public:
    static constexpr int32_t kGrainLen = 2048;

    void reset() noexcept {
        phase_ = 0;
        grainAStart_ = 0.0;
        grainBStart_ = 0.0;
        initialized_ = false;
    }

    inline float readSample(
        const std::vector<float>& buf,
        int32_t lengthFrames,
        int64_t logicalPos,
        float bpmRatio,
        int32_t speedMode,
        bool reverse) noexcept {
        return readSampleRegion(buf, 0, lengthFrames, logicalPos, bpmRatio, speedMode, reverse);
    }

    inline float readSampleRegion(
        const std::vector<float>& buf,
        int32_t startSample,
        int32_t regionLen,
        int64_t logicalPos,
        float bpmRatio,
        int32_t speedMode,
        bool reverse) noexcept {
        if (regionLen <= 4 || startSample < 0) return 0.0f;
        const int32_t bufSize = static_cast<int32_t>(buf.size());
        if (startSample + regionLen > bufSize) {
            regionLen = bufSize - startSample;
            if (regionLen <= 4) return 0.0f;
        }

        const double len = static_cast<double>(regionLen);
        const float tapeSpeed = (speedMode == 0) ? 0.5f : (speedMode == 2 ? 2.0f : 1.0f);
        const bool needsStretch = (std::fabs(bpmRatio - 1.0f) > 0.004f);

        double targetPos = std::fmod(static_cast<double>(logicalPos) * static_cast<double>(bpmRatio) * static_cast<double>(tapeSpeed), len);
        if (targetPos < 0.0) targetPos += len;
        if (reverse) {
            targetPos = (len - 1.0) - targetPos;
            if (targetPos < 0.0) targetPos += len;
        }

        if (!needsStretch) {
            initialized_ = false;
            return sampleRegionLinear(buf, startSample, regionLen, targetPos);
        }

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

        const float wA = hannWindow(ageA);
        const float wB = hannWindow(ageB);

        const float out = sampleRegionLinear(buf, startSample, regionLen, posA) * wA +
                          sampleRegionLinear(buf, startSample, regionLen, posB) * wB;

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

    static inline float sampleRegionLinear(const std::vector<float>& buf, int32_t start, int32_t len, double pos) noexcept {
        const int32_t i0 = static_cast<int32_t>(pos) % len;
        const int32_t i1 = (i0 + 1) % len;
        const float frac = static_cast<float>(pos - std::floor(pos));
        float s = buf[start + i0] + (buf[start + i1] - buf[start + i0]) * frac;

        // 64-sample click-free seam envelope for non-destructive cropped regions
        constexpr int32_t kFade = 64;
        if (len > kFade * 3) {
            if (i0 < kFade) {
                s *= static_cast<float>(i0) / static_cast<float>(kFade);
            } else if (i0 > len - kFade) {
                s *= static_cast<float>(len - i0) / static_cast<float>(kFade);
            }
        }
        return s;
    }

    int32_t phase_ = 0;
    double grainAStart_ = 0.0;
    double grainBStart_ = 0.0;
    bool initialized_ = false;
};

} // namespace pixelabe
