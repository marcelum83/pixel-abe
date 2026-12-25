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

static constexpr int kAudioLayers = 6;     // Tracks 0..5: Jam Audio Layers (Guitar, Vocal, Bass, etc.)
static constexpr int kDrumTrackIdx = 6;    // Track 6: 808/909 Drum Machine
static constexpr int kSynthTrackIdx = 7;   // Track 7: 4-Voice Poly Synth
static constexpr int kTotalTracks = 8;
static constexpr int kWaveformBins = 72;
static constexpr int32_t kMaxLayerSeconds = 72; // Supports up to 32 bars @ 110+ BPM or FREE jam
static constexpr int kMaxArrangeClips = 64;

enum class LayerState : int32_t {
    Empty = 0,
    CountIn = 1,
    Recording = 2,
    Playing = 3,
    Stopped = 4,
};

enum class InputChannelMode : int32_t {
    MonoLeft = 0,
    MonoRight = 1,
    MonoSum = 2,
    Stereo = 3,
};

struct AudioLayer {
    std::vector<float> samples;
    std::atomic<int32_t> lengthFrames{0};
    std::atomic<int32_t> lengthBars{0};
    std::atomic<int32_t> state{static_cast<int32_t>(LayerState::Empty)};
    std::array<float, kWaveformBins> peaks{};
    int64_t recCursor = 0;
    int64_t targetRecFrames = 0;
    bool overdubActive = false;
};

struct TrackChannel {
    TrackFxRack fx;
    std::atomic<float> gain{0.85f};
    std::atomic<float> pan{0.0f};
    std::atomic<bool> muted{false};
    std::atomic<bool> solo{false};
    std::atomic<bool> monitorEnabled{false};
    std::atomic<float> peakMeter{0.0f};
    float smoothedGain = 0.85f;
};

struct ArrangeClip {
    int32_t trackIdx = 0;      // 0..5 = Audio Layers, 6 = Drums, 7 = Synth
    int32_t startBar = 0;      // 0-indexed bar on song timeline
    int32_t trimStartBars = 0; // non-destructive start offset inside original layer
    int32_t lengthBars = 4;    // non-destructive duration in bars
    float gain = 1.0f;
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
    float bpm = 120.0f;
    int32_t loopBars = 8;
    bool freeLength = false;
    int32_t sampleRate = 48000;
    int32_t framesPerBurst = 96;
    float estimatedLatencyMs = 0.0f;
    float inputPeak = 0.0f;
    float masterPeakL = 0.0f;
    float masterPeakR = 0.0f;
    bool arrangeMode = false;
    int32_t arrangeBar = 0;
    float arrangeProgress = 0.0f;
    bool canUndo = false;
    int32_t recordingLayer = -1;
    std::array<float, kTotalTracks> trackPeaks{};
    std::array<int32_t, kAudioLayers> layerStates{};
    std::array<int32_t, kAudioLayers> layerBars{};
};

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start(int32_t inputDeviceId, int32_t outputDeviceId, int32_t inputChannelMode, bool outputIsBuiltInSpeaker);
    void stop();

    // Transport & Groove Metronome
    void setPlaying(bool play);
    void stopTransport();
    void setBpm(float bpm);
    void setLoopBars(int bars); // 4, 8, 16, 32, or 0 for FREE
    void setTimeSignature(int beatsPerBar);
    void setCountInBars(int bars);
    void setMetronome(bool enabled);
    void setMetronomeVolume(float vol);
    void setClickStyle(int style);
    void setAccentFirstBeat(bool accent);
    void setSwing(float swing);
    void setLatencyCompMs(float ms);
    void setMasterGain(float gain);
    void setInputGain(float gain);

    // Track Mixing & Guitar/Studio FX Rack (tracks 0..7)
    void setTrackGain(int track, float gain);
    void setTrackPan(int track, float pan);
    void setTrackMute(int track, bool muted);
    void setTrackSolo(int track, bool solo);
    void setTrackMonitor(int track, bool monitor);
    void setTrackFxParam(int track, int paramId, float value);

    // JAM Layer Recording / Auto-Looping / Undo (layers 0..5)
    void recordLayer(int layerIdx, bool overdubMode);
    void toggleLayerPlay(int layerIdx);
    void clearLayer(int layerIdx);
    bool undoLastRecording();

    // Drum Machine (Track 6)
    void setDrumEnabled(bool enabled);
    void setDrumStep(int pad, int step, bool active);
    void triggerDrumPad(int pad, float velocity);
    void clearDrums();
    bool loadDrumPadWav(int pad, const std::string& wavPath);
    void clearDrumPadSample(int pad);

    // Poly Synth (Track 7)
    void setSynthEnabled(bool enabled);
    void setSynthParam(int paramId, float value);
    void setSynthSeqStep(int step, int midiNote);
    void clearSynth();
    void synthNoteOn(int midiNote, float velocity);
    void synthNoteOff(int midiNote);

    // Non-Destructive ARRANGE Timeline
    void setArrangeClips(const std::vector<ArrangeClip>& clips, int totalBars);
    void startArrangePlayback(int startBar);
    void exitArrangeMode();

    // Telemetry & Waveforms
    EngineTelemetry getTelemetry() const;
    std::vector<float> getLayerPeaks(int layerIdx) const;

    // WAV Persistence & Offline Mixdown / Stem Export
    bool saveLayerWav(int layerIdx, const std::string& path) const;
    bool loadLayerWav(int layerIdx, const std::string& path, int barsHint);
    bool exportMixdownWav(const std::string& path, bool useArrange, int fallbackBars) const;
    bool exportTrackStemWav(int trackIndex, const std::string& path, bool useArrange, int fallbackBars) const;

    // Oboe callbacks
    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) override;

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    void allocatePools(int32_t sampleRate);
    void drainInputStream(int32_t numFrames);
    void snapshotForUndo(int layerIdx);
    void beginLayerCapture(int layerIdx);
    void finalizeLayerRecording(int layerIdx, bool manualStop);
    void recomputePeaks(const std::vector<float>& samples, int32_t length, std::array<float, kWaveformBins>& outPeaks);
    bool renderOfflineWav(const std::string& path, bool useArrange, int fallbackBars, int isolatedTrack) const;
    bool readMonoWavResampled(const std::string& path, std::vector<float>& outSamples, int32_t maxFrames) const;
    bool writeMonoWav(const std::string& path, const float* data, int32_t frames) const;

    std::shared_ptr<oboe::AudioStream> outStream_;
    std::shared_ptr<oboe::AudioStream> inStream_;
    mutable std::mutex lifecycleMutex_;

    TransportClock clock_;
    std::array<AudioLayer, kAudioLayers> layers_;
    std::array<TrackChannel, kTotalTracks> tracks_;
    DrumEngine drums_;
    PolySynth synth_;

    // Single-level instant Undo buffer for JAM recording / overdub / clear
    std::vector<float> undoSamples_;
    std::atomic<int32_t> undoLayerIdx_{-1};
    std::atomic<int32_t> undoLengthFrames_{0};
    std::atomic<int32_t> undoLengthBars_{0};
    std::atomic<int32_t> undoPrevState_{0};

    // Double-buffered Non-Destructive Arrange Timeline
    std::array<std::array<ArrangeClip, kMaxArrangeClips>, 2> arrangeClips_{};
    std::array<int32_t, 2> arrangeClipCounts_{0, 0};
    std::array<int32_t, 2> arrangeTotalBars_{16, 16};
    std::atomic<int32_t> activeArrangeBuf_{0};
    std::atomic<bool> arrangeMode_{false};
    int64_t arrangeSamplePos_ = 0;

    SpscFloatRing<32768> inputRing_;
    std::vector<float> inputScratch_;
    std::vector<float> monoScratch_;

    std::atomic<bool> running_{false};
    std::atomic<bool> outputIsSpeaker_{true};
    std::atomic<int32_t> inputChannelMode_{static_cast<int32_t>(InputChannelMode::MonoLeft)};
    std::atomic<float> masterGain_{0.90f};
    std::atomic<float> inputGain_{2.2f};
    std::atomic<int32_t> latencyCompSamples_{960};

    // Recording state machine
    std::atomic<int32_t> recLayer_{-1};
    std::atomic<bool> recOverdubMode_{false};
    std::atomic<bool> recWaitingForBoundary_{false};
    std::atomic<bool> recManualStop_{false};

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
    std::atomic<int32_t> telemetryArrangeBar_{0};
    std::atomic<float> telemetryArrangeProgress_{0.0f};
};

} // namespace pixelabe
