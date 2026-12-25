#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace pixelabe {

/**
 * Lock-free Single-Producer / Single-Consumer ring buffer for float audio frames.
 * Capacity must be a power of two. Safe for real-time audio callbacks (zero allocations/locks).
 */
template <size_t CapacitySamples>
class SpscFloatRing {
    static_assert((CapacitySamples & (CapacitySamples - 1)) == 0, "Capacity must be power of two");

public:
    void clear() noexcept {
        readIdx_.store(0, std::memory_order_relaxed);
        writeIdx_.store(0, std::memory_order_relaxed);
    }

    size_t availableToRead() const noexcept {
        const size_t w = writeIdx_.load(std::memory_order_acquire);
        const size_t r = readIdx_.load(std::memory_order_relaxed);
        return (w - r) & kMask;
    }

    size_t availableToWrite() const noexcept {
        const size_t w = writeIdx_.load(std::memory_order_relaxed);
        const size_t r = readIdx_.load(std::memory_order_acquire);
        return (r - w - 1) & kMask;
    }

    size_t write(const float* src, size_t count) noexcept {
        const size_t avail = availableToWrite();
        const size_t toWrite = count < avail ? count : avail;
        if (toWrite == 0) return 0;

        const size_t w = writeIdx_.load(std::memory_order_relaxed);
        const size_t firstPart = std::min(toWrite, CapacitySamples - w);
        std::memcpy(&buffer_[w], src, firstPart * sizeof(float));
        if (toWrite > firstPart) {
            std::memcpy(&buffer_[0], src + firstPart, (toWrite - firstPart) * sizeof(float));
        }
        writeIdx_.store((w + toWrite) & kMask, std::memory_order_release);
        return toWrite;
    }

    size_t read(float* dst, size_t count) noexcept {
        const size_t avail = availableToRead();
        const size_t toRead = count < avail ? count : avail;
        if (toRead == 0) return 0;

        const size_t r = readIdx_.load(std::memory_order_relaxed);
        const size_t firstPart = std::min(toRead, CapacitySamples - r);
        std::memcpy(dst, &buffer_[r], firstPart * sizeof(float));
        if (toRead > firstPart) {
            std::memcpy(dst + firstPart, &buffer_[0], (toRead - firstPart) * sizeof(float));
        }
        readIdx_.store((r + toRead) & kMask, std::memory_order_release);
        return toRead;
    }

private:
    static constexpr size_t kMask = CapacitySamples - 1;
    alignas(64) std::atomic<size_t> readIdx_{0};
    alignas(64) std::atomic<size_t> writeIdx_{0};
    float buffer_[CapacitySamples]{};
};

} // namespace pixelabe
