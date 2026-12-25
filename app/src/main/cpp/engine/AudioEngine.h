#pragma once

#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "dsp/TrackFxRack.h"
#include "engine/LockFreeQueue.h"
#include "engine/TransportClock.h"
#include "instruments/DrumEngine.h"
#include "instruments/PolySynth.h"

namespace pixelabe {

static constexpr int kAudioTracks = 4;   // Tracks 0..3: Audio Loop Tracks (each has 4 scenes A..D)
static constexpr int kDrumTrackIdx = 4;  // Track 4: 808/909 Drum Machine
static constexpr int kSynthTrackIdx = 5; // Track 5: 4-Voice Poly Synth
static constexpr int kLinearTrackIdx = 6;// Track 6: Linear Song Overdub Track
static constexpr int kTotalTracks = 7;
static constexpr int kMaxScenes = 4;
static constexpr int kWaveformBins = 64;
static constexpr int32_t kMaxClipSeconds = 24;
static constexpr int32_t kMaxLinearSeconds = 120;
static constexpr int kMaxSongBlocks = 32;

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
    std::vector<float> samples;
    std::atomic<int32_t> lengthFrames{0};
    std::atomic<int32_t> state{static_cast<int32_t>(ClipState::Empty)};
    std::array<float, kWaveformBins> peaks{};
    int64_t playCursor = 0;
    int64_t recCursor = 0;
    int64_t targetRecFrames = 0;
};

struct TrackChannel {
    std::array<ClipSlot, kMaxScenes> clips; // used for tracks 0..3
    TrackFxRack fx;
    std::atomic<float> gain{0.85f};
    std::atomic<float> pan{0.0f};
    std::atomic<bool> muted{false};
    std::atomic<bool> solo{false};
    std::atomic<bool> monitorEnabled{false};
    std::atomic<float> peakMeter{0.0f};
    float smoothedGain = 0.85f;
};

struct SongBlock {
    int32_t scene = 0; // 0..3
    int32_t bars = 4;  // 1..16
};

struct EngineTelemetry {
    bool running = false;
    bool playing = false;
    bool isCountIn = false;
    int32_t countInBeat = 0;
    int32_t bar = 0;
    int32_t beat = 0;
    int32_t step16 = 0;
    float loopProgress = 0.0f;
    float bpm = 115.0f;
    int32_t loopBars = 4;
    int32_t sampleRate = 48000;
    int32_t framesPerBurst = 96;
    float estimatedLatencyMs = 0.0f;
    float inputPeak = 0.0f;
    float masterPeakL = 0.0f;
    float masterPeakR = 0.0f;
    int32_t activeScene = 0;
    bool songMode = false;
    int32_t currentSongBlock = 0;
    float songProgress = 0.0f;
    int32_t linearState = 0; // ClipState code
    std::array<float, kTotalTracks> trackPeaks{};
    std::array<std::array<int32_t, kMaxScenes>, kAudioTracks> clipStates{};
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start(int32_t inputDeviceId, int32_t outputDeviceId, int32_t inputChannelMode, bool outputIsBuiltInSpeaker);
    void stop();

    // Transport & Session
    void setPlaying(bool play);
    void stopTransport();
    void setBpm(float bpm);
    void setLoopBars(int bars);
    void setMetronome(bool enabled);
    void setLatencyCompMs(float ms);
    void setMasterGain(float gain);
    void setInputGain(float gain);

    // Track controls (track 0..6)
    void setTrackGain(int track, float gain);
    void setTrackPan(int track, float pan);
    void setTrackMute(int track, bool muted);
    void setTrackSolo(int track, bool solo);
    void setTrackMonitor(int track, bool monitor);

    // Per-Track FX Rack (track 0..6, paramId 0..11)
    void setTrackFxParam(int track, int paramId, float value);

    // Session Clips (tracks 0..3, scenes 0..3)
    void setActiveScene(int scene);
    void tapClip(int track, int scene);
    void clearClip(int track, int scene);
    void launchScene(int scene);

    // Drum Engine (track 4)
    void setDrumEnabled(bool enabled);
    void setDrumStep(int scene, int pad, int step, bool active);
    void triggerDrumPad(int pad, float velocity);
    void clearDrumScene(int scene);
    bool loadDrumPadWav(int pad, const std::string& wavPath);
    void clearDrumPadSample(int pad);

    // Poly Synth (track 5)
    void setSynthEnabled(bool enabled);
    void setSynthParam(int paramId, float value);
    void setSynthSeqStep(int scene, int step, int midiNote);
    void clearSynthScene(int scene);
    void synthNoteOn(int midiNote, float velocity);
    void synthNoteOff(int midiNote);

    // Song Arrangement (Scene-Blocks + Linear Overdub Track 6)
    void setSongBlocks(const std::vector<SongBlock>& blocks);
    void startSongPlayback(bool recordLinearOverdub);
    void clearLinearOverdub();

    // Telemetry & Waveforms
    EngineTelemetry getTelemetry() const;
    std::vector<float> getClipPeaks(int track, int scene) const;
    std::vector<float> getLinearPeaks() const;

    // Project WAV Clip Save/Load & Offline Mixdown / Stem Export
    bool saveClipWav(int track, int scene, const std::string& path) const;
    bool loadClipWav(int track, int scene, const std::string& path);
    bool saveLinearWav(const std::string& path) const;
    bool loadLinearWav(const std::string& path);
    bool exportMixdownWav(const std::string& path, bool useSongBlocks, int fallbackBars) const;
    bool exportTrackStemWav(int trackIndex, const std::string& path, bool useSongBlocks, int fallbackBars) const;

    // Oboe callbacks
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    void allocatePools(int32_t sampleRate);
    void drainInputStream(int32_t numFrames);
    void finalizeRecordingClip(int track, int scene);
    void finalizeLinearRecording();
    void recomputePeaks(const std::vector<float>& samples, int32_t length, std::array<float, kWaveformBins>& outPeaks);
    void handleBarBoundary();
    bool renderOfflineWav(const std::string& path, bool useSongBlocks, int fallbackBars, int isolatedTrack) const;
    bool readMonoWavResampled(const std::string& path, std::vector<float>& outSamples, int32_t maxFrames) const;
    bool writeMonoWav(const std::string& path, const float* data, int32_t frames) const;

    std::shared_ptr<oboe::AudioStream> outStream_;
    std::shared_ptr<oboe::AudioStream> inStream_;
    mutable std::mutex lifecycleMutex_;

    TransportClock clock_;
    std::array<TrackChannel, kTotalTracks> tracks_;
    DrumEngine drums_;
    PolySynth synth_;

    // Linear song overdub clip (Track 6)
    std::vector<float> linearSamples_;
    std::atomic<int32_t> linearLength_{0};
    std::atomic<int32_t> linearState_{static_cast<int32_t>(ClipState::Empty)};
    std::array<float, kWaveformBins> linearPeaks_{};
    int64_t linearCursor_ = 0;

    // Song arrangement blocks (double-buffered for lock-free reads)
    std::array<std::array<SongBlock, kMaxSongBlocks>, 2> songBlocks_{};
    std::array<int32_t, 2> songBlockCounts_{0, 0};
    std::atomic<int32_t> activeSongBuf_{0};
    std::atomic<bool> songMode_{false};
    std::atomic<bool> linearRecArmed_{false};
    int32_t curSongBlockIdx_ = 0;
    int32_t curSongBlockBar_ = 0;
    int64_t songSamplePos_ = 0;
    int64_t songTotalSamples_ = 0;

    SpscFloatRing<32768> inputRing_;
    std::vector<float> inputScratch_;
    std::vector<float> monoScratch_;

    std::atomic<bool> running_{false};
    std::atomic<bool> outputIsSpeaker_{true};
    std::atomic<int32_t> inputChannelMode_{static_cast<int32_t>(InputChannelMode::MonoLeft)};
    std::atomic<float> masterGain_{0.9f};
    std::atomic<float> inputGain_{2.0f};
    std::atomic<int32_t> latencyCompSamples_{960};
    std::atomic<int32_t> activeScene_{0};

    std::atomic<int32_t> recTrack_{-1};
    std::atomic<int32_t> recScene_{-1};
    std::atomic<bool> recQueuedForBar_{false};
    std::atomic<bool> recStopRequested_{false};

    int32_t lastStep16_ = -1;

    // Telemetry atomics
    std::atomic<int32_t> sampleRate_{48000};
    std::atomic<int32_t> framesPerBurst_{96};
    std::atomic<float> estimatedLatencyMs_{0.0f};
    std::atomic<float> inputPeak_{0.0f};
    std::atomic<float> masterPeakL_{0.0f};
    std::atomic<float> masterPeakR_{0.0f};
    std::atomic<int32_t> telemetryBar_{0};
    std::atomic<int32_t> telemetryBeat_{0};
    std::atomic<int32_t> telemetryStep16_{0};
    std::atomic<int32_t> telemetryCountInBeat_{0};
    std::atomic<bool> telemetryPlaying_{false};
    std::atomic<bool> telemetryCountIn_{false};
    std::atomic<float> telemetryLoopProgress_{0.0f};
    std::atomic<int32_t> telemetrySongBlock_{0};
    std::atomic<float> telemetrySongProgress_{0.0f};
};

} // namespace pixelabe
