#pragma once

#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "engine/LockFreeQueue.h"
#include "engine/TransportClock.h"

namespace pixelabe {

static constexpr int kMaxTracks = 8;
static constexpr int kMaxScenes = 4;
static constexpr int kWaveformBins = 64;
static constexpr int32_t kMaxClipSeconds = 32; // up to 32s per clip (~1.5M samples @ 48kHz)

enum class ClipState : int32_t {
    Empty = 0,
    CountIn = 1,
    Recording = 2,
    QueuedPlay = 3,
    Playing = 4,
    Stopped = 5,
};

enum class InputChannelMode : int32_t {
    MonoLeft = 0,
    MonoRight = 1,
    MonoSum = 2,
    Stereo = 3,
};

struct ClipSlot {
    // Pre-allocated mono float32 audio storage for lock-free recording/playback
    std::vector<float> samples;
    std::atomic<int32_t> lengthFrames{0};
    std::atomic<int32_t> state{static_cast<int32_t>(ClipState::Empty)};
    std::array<float, kWaveformBins> peaks{};
    int64_t playCursor = 0;
    int64_t recCursor = 0;
    int64_t targetRecFrames = 0;
    bool quantizedStopPending = false;
};

struct TrackChannel {
    std::array<ClipSlot, kMaxScenes> clips;
    std::atomic<float> gain{0.85f};
    std::atomic<float> pan{0.0f};
    std::atomic<bool> muted{false};
    std::atomic<bool> solo{false};
    std::atomic<bool> armed{false};
    std::atomic<bool> monitorEnabled{false};
    std::atomic<float> peakMeter{0.0f};
    float smoothedGain = 0.85f;
};

struct EngineTelemetry {
    bool running = false;
    bool playing = false;
    bool isCountIn = false;
    int32_t countInBeat = 0;
    int32_t bar = 0;
    int32_t beat = 0;
    float loopProgress = 0.0f;
    float bpm = 115.0f;
    int32_t loopBars = 4;
    int32_t sampleRate = 48000;
    int32_t framesPerBurst = 192;
    float estimatedLatencyMs = 0.0f;
    float inputPeak = 0.0f;
    float masterPeakL = 0.0f;
    float masterPeakR = 0.0f;
    bool speakerGuardActive = true;
    int32_t activeRecTrack = -1;
    int32_t activeRecScene = -1;
    std::array<float, kMaxTracks> trackPeaks{};
    std::array<std::array<int32_t, kMaxScenes>, kMaxTracks> clipStates{};
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start(int32_t inputDeviceId, int32_t outputDeviceId, int32_t inputChannelMode, bool outputIsBuiltInSpeaker);
    void stop();

    // Transport controls
    void setPlaying(bool play);
    void stopTransport();
    void setBpm(float bpm);
    void setLoopBars(int bars);
    void setMetronome(bool enabled);
    void setLatencyCompMs(float ms);
    void setMasterGain(float gain);
    void setInputGain(float gain);

    // Track controls
    void setTrackGain(int track, float gain);
    void setTrackPan(int track, float pan);
    void setTrackMute(int track, bool muted);
    void setTrackSolo(int track, bool solo);
    void setTrackMonitor(int track, bool monitor);

    // Session Clip & Scene actions
    void tapClip(int track, int scene);
    void clearClip(int track, int scene);
    void launchScene(int scene);
    void stopAllClips();

    // Telemetry & Waveform peaks
    EngineTelemetry getTelemetry() const;
    std::vector<float> getClipPeaks(int track, int scene) const;

    // WAV Export (48kHz 16-bit stereo mixdown of currently active/last recorded clips)
    bool exportMixdownWav(const std::string& path, int barsToRender) const;

    // Oboe callbacks
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    void allocateClipPools(int32_t sampleRate);
    void drainInputStream(int32_t numFrames);
    void finalizeRecordingClip(int track, int scene);
    void recomputeClipPeaks(ClipSlot& slot);
    void handleBarBoundary();

    std::shared_ptr<oboe::AudioStream> outStream_;
    std::shared_ptr<oboe::AudioStream> inStream_;
    mutable std::mutex lifecycleMutex_;

    TransportClock clock_;
    std::array<TrackChannel, kMaxTracks> tracks_;

    // Duplex input audio ring (mono float32 after channel-select)
    SpscFloatRing<32768> inputRing_;
    std::vector<float> inputScratch_;
    std::vector<float> monoScratch_;

    std::atomic<bool> running_{false};
    std::atomic<bool> outputIsSpeaker_{true};
    std::atomic<int32_t> inputChannelMode_{static_cast<int32_t>(InputChannelMode::MonoLeft)};
    std::atomic<float> masterGain_{0.9f};
    std::atomic<float> inputGain_{2.0f};
    std::atomic<int32_t> latencyCompSamples_{0};

    // Pending single-slot recording state (owned by audio thread, requested via atomics)
    std::atomic<int32_t> recTrack_{-1};
    std::atomic<int32_t> recScene_{-1};
    std::atomic<bool> recQueuedForBar_{false};
    std::atomic<bool> recStopRequested_{false};

    // Telemetry atomics
    std::atomic<int32_t> sampleRate_{48000};
    std::atomic<int32_t> framesPerBurst_{192};
    std::atomic<float> estimatedLatencyMs_{0.0f};
    std::atomic<float> inputPeak_{0.0f};
    std::atomic<float> masterPeakL_{0.0f};
    std::atomic<float> masterPeakR_{0.0f};
    std::atomic<int32_t> telemetryBar_{0};
    std::atomic<int32_t> telemetryBeat_{0};
    std::atomic<int32_t> telemetryCountInBeat_{0};
    std::atomic<bool> telemetryPlaying_{false};
    std::atomic<bool> telemetryCountIn_{false};
    std::atomic<float> telemetryLoopProgress_{0.0f};
};

} // namespace pixelabe
