#pragma once

#include <cstring>

#include <oboe/Oboe.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#include "Pitch.h"
#include "Reverb.h"
#include "SpscRing.h"
#include "WavIO.h"

struct EngineConfig {
    int32_t sampleRate = 48000;
    int32_t inputDeviceId = 0;
    int32_t outputDeviceId = 0;
    int32_t inputPreset = 9;
    bool exclusive = true;
};

struct Track {
    int32_t id = 0;
    std::vector<float> samples;
    std::atomic<int64_t> startFrame{0};
    std::atomic<float> gain{1.0f};
    std::atomic<float> pan{0.0f};
    std::atomic<bool> mute{false};
    std::atomic<bool> solo{false};
    std::atomic<float> send{0.0f};
    std::atomic<int64_t> trimStart{0};
    std::atomic<int64_t> trimEnd{-1};
    std::atomic<int64_t> fadeIn{0};
    std::atomic<int64_t> fadeOut{0};
    float currentLeft = 0.0f;
    float currentRight = 0.0f;
    float currentSend = 0.0f;
};

struct TrackWindow {
    int64_t begin = 0;
    int64_t end = 0;
    int64_t fadeIn = 0;
    int64_t fadeOut = 0;

    static TrackWindow of(const Track &track) {
        TrackWindow w;
        const int64_t length = static_cast<int64_t>(track.samples.size());
        const int64_t rawEnd = track.trimEnd.load(std::memory_order_relaxed);
        w.begin = std::clamp<int64_t>(track.trimStart.load(std::memory_order_relaxed), 0, length);
        w.end = rawEnd < 0 ? length : std::clamp<int64_t>(rawEnd, w.begin, length);
        const int64_t span = w.end - w.begin;
        w.fadeIn = std::clamp<int64_t>(track.fadeIn.load(std::memory_order_relaxed), 0, span);
        w.fadeOut = std::clamp<int64_t>(track.fadeOut.load(std::memory_order_relaxed), 0, span - w.fadeIn);
        return w;
    }

    float gainAt(int64_t index) const {
        if (index < begin + fadeIn) {
            const double t = static_cast<double>(index - begin + 1) / static_cast<double>(fadeIn + 1);
            return static_cast<float>(std::sin(t * 1.5707963267948966));
        }
        if (index >= end - fadeOut) {
            const double t = static_cast<double>(end - index) / static_cast<double>(fadeOut + 1);
            return static_cast<float>(std::sin(t * 1.5707963267948966));
        }
        return 1.0f;
    }

    bool needsEnvelope(int64_t from, int64_t to) const {
        return from < begin + fadeIn || to > end - fadeOut;
    }
};

struct TrackSet {
    std::vector<Track *> tracks;
};

struct RecordingResult {
    bool valid = false;
    int64_t startFrame = 0;
    int64_t lengthFrames = 0;
    bool timestampBased = false;
    int64_t overruns = 0;
    int32_t estimateCount = 0;
    double spreadFrames = 0.0;
};

struct ExportRequest {
    std::string mixPath;
    std::string mix16Path;
    int64_t startFrame = 0;
    int64_t endFrame = 0;
    float targetLufs = -14.0f;
    float ceilingDbtp = -1.0f;
    std::vector<int32_t> stemIds;
    std::vector<std::string> stemPaths;
};

struct ExportResult {
    bool ok = false;
    double loudnessBefore = -120.0;
    double loudnessAfter = -120.0;
    double truePeakAfter = -120.0;
    double gainDb = 0.0;
    double maxReductionDb = 0.0;
    int64_t frames = 0;
};

enum TransportState : int32_t {
    kStopped = 0,
    kPlaying = 1,
    kRecording = 2
};

class AudioEngine;

class OutputCallback : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    explicit OutputCallback(AudioEngine &engine) : mEngine(engine) {}
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream *stream, oboe::Result error) override;

private:
    AudioEngine &mEngine;
};

class InputCallback : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    explicit InputCallback(AudioEngine &engine) : mEngine(engine) {}
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *stream, void *audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream *stream, oboe::Result error) override;

private:
    AudioEngine &mEngine;
};

class AudioEngine {
public:
    AudioEngine();
    ~AudioEngine();

    int32_t open(const EngineConfig &config);
    void close();

    void play(int64_t fromFrame);
    bool beginRecording(const std::string &path, int64_t fromFrame, int64_t countInFrames);
    void stop();
    RecordingResult finishRecording();
    bool recordingPending() const;

    bool addTrack(int32_t id, const std::string &path, int64_t startFrame);
    void removeTrack(int32_t id);
    void clearTracks();
    void setTrackParams(int32_t id, float gain, float pan, bool mute, bool solo, float send);
    void setReverb(int32_t type, float returnLevel);
    ExportResult exportMix(const ExportRequest &request);
    void setTrackStart(int32_t id, int64_t startFrame);
    void setTrackEdit(int32_t id, int64_t trimStart, int64_t trimEnd, int64_t fadeIn, int64_t fadeOut);
    void setLoop(bool enabled, int64_t start, int64_t end);
    PitchReading tunerReading();
    void setReferenceTone(bool enabled, float frequency);
    std::vector<float> trackPeaks(int32_t id, int32_t buckets);
    int64_t trackLength(int32_t id);

    void setMetronome(bool enabled, float bpm, int32_t beatsPerBar, float gain);
    void setMasterGain(float gain);

    int64_t position() const { return mPosition.load(std::memory_order_acquire); }
    int32_t transport() const { return mTransport.load(std::memory_order_acquire); }
    float consumeInputPeak() { return mInputPeak.exchange(0.0f, std::memory_order_acq_rel); }
    float consumeOutputPeak() { return mOutputPeak.exchange(0.0f, std::memory_order_acq_rel); }
    int32_t restartCount() const { return mRestartCount.load(std::memory_order_acquire); }
    std::vector<int32_t> streamInfo();
    std::vector<double> latencyInfo();

    oboe::DataCallbackResult renderOutput(float *out, int32_t numFrames);
    oboe::DataCallbackResult captureInput(const float *in, int32_t numFrames);
    void onStreamError(oboe::Result error);

private:
    enum RecState : int32_t {
        kRecIdle = 0,
        kRecArmed = 1,
        kRecActive = 2,
        kRecStopping = 3,
        kRecDone = 4
    };

    enum Command : int32_t {
        kCmdNone = 0,
        kCmdPlay = 1,
        kCmdRecord = 2,
        kCmdStop = 3
    };

    struct Retired {
        uint64_t epoch = 0;
        std::unique_ptr<TrackSet> set;
        std::shared_ptr<Track> track;
    };

    int32_t openLocked();
    void closeLocked();
    oboe::Result openOutputLocked(bool exclusive);
    oboe::Result openInputLocked(int32_t preset, bool exclusive);
    void publishLocked();
    void collectGarbageLocked(bool force);
    void writerLoop();
    bool estimateTimeline(int64_t inputFrame, double &timelineFrame);
    void issueCommand(int32_t command, int64_t frame, int64_t countInEnd);
    void renderMetronome(float *left, float *right, int64_t pos, int32_t numFrames);

    std::mutex mControlMutex;
    EngineConfig mConfig;
    bool mWantOpen = false;

    OutputCallback mOutputCallback;
    InputCallback mInputCallback;
    std::shared_ptr<oboe::AudioStream> mOut;
    std::shared_ptr<oboe::AudioStream> mIn;
    std::unique_ptr<oboe::LatencyTuner> mTuner;
    std::atomic<bool> mStreamsActive{false};
    std::atomic<bool> mRestartPending{false};
    std::atomic<int32_t> mRestartCount{0};

    int32_t mSampleRate = 48000;
    int32_t mOutChannels = 2;
    int32_t mInChannels = 1;
    int32_t mActivePreset = 0;

    std::atomic<int32_t> mCommand{kCmdNone};
    std::atomic<int64_t> mCommandFrame{0};
    std::atomic<int64_t> mCommandCountInEnd{INT64_MIN};

    std::atomic<int32_t> mTransport{kStopped};
    std::atomic<int64_t> mPosition{0};
    std::atomic<int64_t> mTimelineDelta{0};
    std::atomic<int64_t> mCountInEnd{INT64_MIN};
    std::atomic<int64_t> mOutFramesCounter{0};
    std::atomic<int64_t> mInFramesCounter{0};
    std::atomic<uint64_t> mCallbackEpoch{0};

    std::atomic<float> mMasterGain{1.0f};
    static constexpr int32_t kTunerCapacity = 32768;
    std::vector<float> mTunerRing = std::vector<float>(kTunerCapacity, 0.0f);
    std::atomic<uint64_t> mTunerWrite{0};
    std::mutex mTunerMutex;
    std::unique_ptr<PitchDetector> mPitch;
    int32_t mPitchRate = 0;
    std::atomic<bool> mToneEnabled{false};
    std::atomic<float> mToneFrequency{110.0f};
    static constexpr int kTonePartials = 12;
    double mToneRe[kTonePartials] = {};
    double mToneIm[kTonePartials] = {};
    double mToneRotRe[kTonePartials] = {};
    double mToneRotIm[kTonePartials] = {};
    float mToneAmp[kTonePartials] = {};
    float mToneDecay[kTonePartials] = {};
    float mToneEnvelope[kTonePartials] = {};
    float mToneActiveFrequency = 0.0f;
    int64_t mToneAge = 0;
    float mToneLevel = 0.0f;
    void startPluck(float frequency);
    std::atomic<bool> mLoopEnabled{false};
    std::atomic<int64_t> mLoopStart{0};
    std::atomic<int64_t> mLoopEnd{0};
    std::atomic<bool> mMetronomeEnabled{false};
    std::atomic<float> mMetronomeBpm{90.0f};
    std::atomic<int32_t> mMetronomeBeatsPerBar{4};
    std::atomic<float> mMetronomeGain{0.5f};

    std::atomic<float> mInputPeak{0.0f};
    std::atomic<float> mOutputPeak{0.0f};

    std::unordered_map<int32_t, std::shared_ptr<Track>> mTracks;
    std::unique_ptr<TrackSet> mCurrentSetOwner;
    std::atomic<TrackSet *> mTrackSet{nullptr};
    std::vector<Retired> mRetired;

    std::vector<float> mMixLeft;
    std::vector<float> mMixRight;
    std::vector<float> mInputScratch;
    std::vector<float> mReverbInput;
    StereoReverb mReverb;
    std::atomic<int32_t> mReverbType{kReverbRoom};
    std::atomic<float> mReverbReturn{0.0f};
    int32_t mAppliedReverbType = -1;
    float mDcPreviousInput = 0.0f;
    float mDcPreviousOutput = 0.0f;
    float mLimiterGain = 1.0f;
    float mLimiterRelease = 0.0003f;

    std::mutex mRecordMutex;
    SpscRing mRing;
    WavWriter mWriter;
    std::thread mWriterThread;
    std::atomic<int32_t> mRecState{kRecIdle};
    std::atomic<bool> mRecStartCaptured{false};
    int64_t mRecordStartInputFrame = 0;
    std::atomic<int64_t> mFallbackTimeline{0};
    std::atomic<int64_t> mOverruns{0};
    std::vector<double> mEstimates;
};
