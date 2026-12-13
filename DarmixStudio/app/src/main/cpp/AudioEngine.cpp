#include "AudioEngine.h"

#include <oboe/OboeExtensions.h>

#include "Limiter.h"
#include "Loudness.h"
#include "Octave.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <ctime>

namespace {

constexpr int32_t kMaxFrames = 16384;
constexpr size_t kRingCapacity = 1 << 21;
constexpr double kPi = 3.14159265358979323846;
constexpr float kDcBlockCoefficient = 0.9995f;
constexpr float kLimiterCeiling = 0.966f;

void atomicMax(std::atomic<float> &target, float value) {
    float current = target.load(std::memory_order_relaxed);
    while (value > current &&
           !target.compare_exchange_weak(current, value, std::memory_order_relaxed)) {
    }
}

double median(std::vector<double> values) {
    if (values.empty()) return 0.0;
    std::sort(values.begin(), values.end());
    const size_t mid = values.size() / 2;
    if (values.size() % 2 == 1) return values[mid];
    return 0.5 * (values[mid - 1] + values[mid]);
}

double percentile(std::vector<double> values, double p) {
    if (values.empty()) return 0.0;
    std::sort(values.begin(), values.end());
    const double idx = p * static_cast<double>(values.size() - 1);
    const size_t lo = static_cast<size_t>(std::floor(idx));
    const size_t hi = std::min(values.size() - 1, lo + 1);
    const double frac = idx - static_cast<double>(lo);
    return values[lo] * (1.0 - frac) + values[hi] * frac;
}

}

oboe::DataCallbackResult OutputCallback::onAudioReady(oboe::AudioStream *, void *audioData, int32_t numFrames) {
    return mEngine.renderOutput(static_cast<float *>(audioData), numFrames);
}

void OutputCallback::onErrorAfterClose(oboe::AudioStream *, oboe::Result error) {
    mEngine.onStreamError(error);
}

oboe::DataCallbackResult InputCallback::onAudioReady(oboe::AudioStream *, void *audioData, int32_t numFrames) {
    return mEngine.captureInput(static_cast<const float *>(audioData), numFrames);
}

void InputCallback::onErrorAfterClose(oboe::AudioStream *, oboe::Result error) {
    mEngine.onStreamError(error);
}

AudioEngine::AudioEngine()
        : mOutputCallback(*this),
          mInputCallback(*this),
          mMixLeft(kMaxFrames),
          mMixRight(kMaxFrames),
          mInputScratch(kMaxFrames),
          mReverbInput(kMaxFrames),
          mFxDry(kMaxFrames),
          mFxOctave(kMaxFrames),
          mFxLeft(kMaxFrames),
          mFxRight(kMaxFrames),
          mFxBass(kMaxFrames),
          mFxSub(kMaxFrames),
          mRing(kRingCapacity) {
    mCurrentSetOwner = std::make_unique<TrackSet>();
    mReverb.prepare(48000);
    mTrackSet.store(mCurrentSetOwner.get(), std::memory_order_release);
}

AudioEngine::~AudioEngine() {
    close();
    finishRecording();
}

int32_t AudioEngine::open(const EngineConfig &config) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mConfig = config;
    mWantOpen = true;
    return openLocked();
}

void AudioEngine::close() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    mWantOpen = false;
    closeLocked();
}

oboe::Result AudioEngine::openOutputLocked(bool exclusive) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(exclusive ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::Float)
            ->setFormatConversionAllowed(true)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setChannelConversionAllowed(true)
            ->setSampleRate(mConfig.sampleRate)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(&mOutputCallback)
            ->setErrorCallback(&mOutputCallback);
    if (mConfig.outputDeviceId > 0) builder.setDeviceId(mConfig.outputDeviceId);
    return builder.openStream(mOut);
}

oboe::Result AudioEngine::openInputLocked(int32_t preset, bool exclusive) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(exclusive ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::Float)
            ->setFormatConversionAllowed(true)
            ->setChannelCount(oboe::ChannelCount::Mono)
            ->setChannelConversionAllowed(true)
            ->setSampleRate(mSampleRate)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            ->setInputPreset(static_cast<oboe::InputPreset>(preset))
            ->setDataCallback(&mInputCallback)
            ->setErrorCallback(&mInputCallback);
    if (mConfig.inputDeviceId > 0) builder.setDeviceId(mConfig.inputDeviceId);
    return builder.openStream(mIn);
}

int32_t AudioEngine::openLocked() {
    closeLocked();

    oboe::Result result = openOutputLocked(mConfig.exclusive);
    if (result != oboe::Result::OK && mConfig.exclusive) result = openOutputLocked(false);
    if (result != oboe::Result::OK) {
        mOut.reset();
        return -1;
    }

    mSampleRate = mOut->getSampleRate();
    mLimiterRelease = 1.0f - std::exp(-1.0f / (0.08f * static_cast<float>(mSampleRate)));
    mLimiterGain = 1.0f;
    mReverb.prepare(mSampleRate);
    mAppliedReverbType = -1;
    mOutChannels = mOut->getChannelCount();
    const int32_t burst = mOut->getFramesPerBurst();
    if (mOut->getPerformanceMode() == oboe::PerformanceMode::LowLatency && burst > 0) {
        mOut->setBufferSizeInFrames(burst * 2);
    }

    std::vector<int32_t> presets{mConfig.inputPreset};
    for (int32_t p : {static_cast<int32_t>(oboe::InputPreset::Unprocessed),
                      static_cast<int32_t>(oboe::InputPreset::VoicePerformance),
                      static_cast<int32_t>(oboe::InputPreset::Camcorder),
                      static_cast<int32_t>(oboe::InputPreset::Generic)}) {
        if (std::find(presets.begin(), presets.end(), p) == presets.end()) presets.push_back(p);
    }

    result = oboe::Result::ErrorInternal;
    for (int32_t preset : presets) {
        result = openInputLocked(preset, mConfig.exclusive);
        if (result != oboe::Result::OK && mConfig.exclusive) result = openInputLocked(preset, false);
        if (result == oboe::Result::OK) {
            mActivePreset = preset;
            break;
        }
    }
    if (result != oboe::Result::OK) {
        mIn.reset();
        mOut->close();
        mOut.reset();
        return -2;
    }
    mInChannels = mIn->getChannelCount();

    mTuner = std::make_unique<oboe::LatencyTuner>(*mOut);
    mOutFramesCounter.store(0, std::memory_order_release);
    mInFramesCounter.store(0, std::memory_order_release);
    mTransport.store(kStopped, std::memory_order_release);
    mCommand.store(kCmdNone, std::memory_order_release);
    mStreamsActive.store(true, std::memory_order_release);

    if (mIn->requestStart() != oboe::Result::OK || mOut->requestStart() != oboe::Result::OK) {
        closeLocked();
        return -3;
    }
    return 0;
}

void AudioEngine::closeLocked() {
    mStreamsActive.store(false, std::memory_order_release);
    mTransport.store(kStopped, std::memory_order_release);
    int32_t rec = mRecState.load(std::memory_order_acquire);
    if (rec == kRecArmed || rec == kRecActive) {
        mRecState.store(kRecStopping, std::memory_order_release);
    }
    if (mOut) {
        mOut->stop();
        mOut->close();
        mOut.reset();
    }
    if (mIn) {
        mIn->stop();
        mIn->close();
        mIn.reset();
    }
    mTuner.reset();
    collectGarbageLocked(true);
}

void AudioEngine::onStreamError(oboe::Result) {
    if (mRestartPending.exchange(true, std::memory_order_acq_rel)) return;
    std::thread([this]() {
        std::this_thread::sleep_for(std::chrono::milliseconds(350));
        {
            std::lock_guard<std::mutex> lock(mControlMutex);
            closeLocked();
            if (mWantOpen) {
                for (int attempt = 0; attempt < 5; ++attempt) {
                    if (openLocked() == 0) break;
                    std::this_thread::sleep_for(std::chrono::milliseconds(300));
                }
            }
        }
        mRestartCount.fetch_add(1, std::memory_order_acq_rel);
        mRestartPending.store(false, std::memory_order_release);
    }).detach();
}

void AudioEngine::issueCommand(int32_t command, int64_t frame, int64_t countInEnd, int64_t countInStart) {
    mCommandFrame.store(frame, std::memory_order_relaxed);
    mCommandCountInEnd.store(countInEnd, std::memory_order_relaxed);
    mCommandCountInStart.store(countInStart, std::memory_order_relaxed);
    mCommand.store(command, std::memory_order_release);
}

void AudioEngine::play(int64_t fromFrame) {
    if (mRecState.load(std::memory_order_acquire) != kRecIdle) return;
    issueCommand(kCmdPlay, fromFrame, INT64_MIN);
}

void AudioEngine::stop() {
    if (!mStreamsActive.load(std::memory_order_acquire)) {
        mTransport.store(kStopped, std::memory_order_release);
        int32_t rec = mRecState.load(std::memory_order_acquire);
        if (rec == kRecArmed || rec == kRecActive) {
            mRecState.store(kRecStopping, std::memory_order_release);
        }
        return;
    }
    issueCommand(kCmdStop, 0, INT64_MIN);
}

bool AudioEngine::beginRecording(const std::string &path, int64_t fromFrame, int64_t countInFrames, bool countClicks) {
    std::lock_guard<std::mutex> recordLock(mRecordMutex);
    if (!mStreamsActive.load(std::memory_order_acquire)) return false;
    if (mWriterThread.joinable()) return false;
    if (mRecState.load(std::memory_order_acquire) != kRecIdle) return false;
    if (!mWriter.open(path, mSampleRate)) return false;

    mRing.reset();
    mRecStartCaptured.store(false, std::memory_order_release);
    mRecordStartInputFrame = 0;
    mFallbackTimeline.store(0, std::memory_order_release);
    mOverruns.store(0, std::memory_order_release);
    mEstimates.clear();
    mRecState.store(kRecArmed, std::memory_order_release);
    mWriterThread = std::thread(&AudioEngine::writerLoop, this);

    const int64_t countIn = std::max<int64_t>(0, countInFrames);
    const bool clicks = countClicks && countIn > 0;
    issueCommand(kCmdRecord, fromFrame - countIn, clicks ? fromFrame : INT64_MIN, clicks ? fromFrame - countIn : INT64_MIN);
    return true;
}

bool AudioEngine::recordingPending() const {
    return mRecState.load(std::memory_order_acquire) != kRecIdle;
}

bool AudioEngine::estimateTimeline(int64_t inputFrame, double &timelineFrame) {
    std::unique_lock<std::mutex> lock(mControlMutex, std::try_to_lock);
    if (!lock.owns_lock() || !mIn || !mOut) return false;
    auto inStamp = mIn->getTimestamp(CLOCK_MONOTONIC);
    auto outStamp = mOut->getTimestamp(CLOCK_MONOTONIC);
    if (!inStamp || !outStamp) return false;
    const double sr = static_cast<double>(mSampleRate);
    const double captureNs = static_cast<double>(inStamp.value().timestamp) +
                             static_cast<double>(inputFrame - inStamp.value().position) * 1.0e9 / sr;
    const double outFrame = static_cast<double>(outStamp.value().position) +
                            (captureNs - static_cast<double>(outStamp.value().timestamp)) * sr / 1.0e9;
    timelineFrame = outFrame + static_cast<double>(mTimelineDelta.load(std::memory_order_acquire));
    return std::isfinite(timelineFrame);
}

void AudioEngine::writerLoop() {
    std::vector<float> chunk(16384);
    using clock = std::chrono::steady_clock;
    auto nextStamp = clock::now();
    auto stoppingSince = clock::time_point{};
    bool stoppingSeen = false;

    while (true) {
        const size_t n = mRing.read(chunk.data(), chunk.size());
        if (n > 0) mWriter.write(chunk.data(), n);

        const int32_t state = mRecState.load(std::memory_order_acquire);
        const auto now = clock::now();

        if (state == kRecActive && mRecStartCaptured.load(std::memory_order_acquire) && now >= nextStamp &&
            mEstimates.size() < 600) {
            double estimate = 0.0;
            if (estimateTimeline(mRecordStartInputFrame, estimate)) mEstimates.push_back(estimate);
            const auto interval = mEstimates.size() < 25 ? std::chrono::milliseconds(40)
                                                         : std::chrono::milliseconds(400);
            nextStamp = now + interval;
        }

        if (state == kRecStopping) {
            if (!stoppingSeen) {
                stoppingSeen = true;
                stoppingSince = now;
            } else if (now - stoppingSince > std::chrono::milliseconds(600)) {
                mRecState.store(kRecDone, std::memory_order_release);
            }
        }

        if (state == kRecDone && mRing.available() == 0) break;
        if (n == 0) std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
}

RecordingResult AudioEngine::finishRecording() {
    std::lock_guard<std::mutex> recordLock(mRecordMutex);
    RecordingResult result;
    if (!mWriterThread.joinable()) return result;

    const int32_t state = mRecState.load(std::memory_order_acquire);
    if (state == kRecArmed || state == kRecActive) stop();
    mWriterThread.join();
    mWriter.close();

    result.lengthFrames = static_cast<int64_t>(mWriter.framesWritten());
    result.overruns = mOverruns.load(std::memory_order_acquire);
    const bool captured = mRecStartCaptured.load(std::memory_order_acquire);

    if (!mEstimates.empty()) {
        const double m = median(mEstimates);
        result.startFrame = static_cast<int64_t>(std::llround(m));
        result.timestampBased = true;
        result.estimateCount = static_cast<int32_t>(mEstimates.size());
        result.spreadFrames = percentile(mEstimates, 0.9) - percentile(mEstimates, 0.1);
    } else {
        double latencyFrames = 0.0;
        {
            std::lock_guard<std::mutex> lock(mControlMutex);
            if (mOut) {
                auto l = mOut->calculateLatencyMillis();
                if (l) latencyFrames += l.value() * mSampleRate / 1000.0;
            }
            if (mIn) {
                auto l = mIn->calculateLatencyMillis();
                if (l) latencyFrames += l.value() * mSampleRate / 1000.0;
            }
        }
        result.startFrame = mFallbackTimeline.load(std::memory_order_acquire) -
                            static_cast<int64_t>(std::llround(latencyFrames));
        result.timestampBased = false;
    }

    result.valid = captured && result.lengthFrames > 0;
    mRecState.store(kRecIdle, std::memory_order_release);
    return result;
}

bool AudioEngine::addTrack(int32_t id, const std::string &path, int64_t startFrame) {
    WavData data;
    if (!readWavMono(path, data)) return false;
    auto track = std::make_shared<Track>();
    track->id = id;
    track->samples = std::move(data.samples);
    track->startFrame.store(startFrame, std::memory_order_release);
    track->fx.prepare(mSampleRate > 0 ? mSampleRate : data.sampleRate);

    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it != mTracks.end()) {
        Retired r;
        r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
        r.track = std::move(it->second);
        mTracks.erase(it);
        publishLocked();
        mRetired.push_back(std::move(r));
    }
    mTracks.emplace(id, std::move(track));
    publishLocked();
    collectGarbageLocked(false);
    return true;
}

void AudioEngine::removeTrack(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    std::shared_ptr<Track> owned = std::move(it->second);
    mTracks.erase(it);
    publishLocked();
    Retired r;
    r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
    r.track = std::move(owned);
    mRetired.push_back(std::move(r));
    collectGarbageLocked(false);
}

void AudioEngine::clearTracks() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    std::vector<std::shared_ptr<Track>> owned;
    for (auto &entry : mTracks) owned.push_back(std::move(entry.second));
    mTracks.clear();
    publishLocked();
    const uint64_t epoch = mCallbackEpoch.load(std::memory_order_acquire);
    for (auto &t : owned) {
        Retired r;
        r.epoch = epoch;
        r.track = std::move(t);
        mRetired.push_back(std::move(r));
    }
    collectGarbageLocked(false);
}

void AudioEngine::publishLocked() {
    auto set = std::make_unique<TrackSet>();
    set->tracks.reserve(mTracks.size());
    for (auto &entry : mTracks) set->tracks.push_back(entry.second.get());
    mTrackSet.store(set.get(), std::memory_order_release);
    Retired r;
    r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
    r.set = std::move(mCurrentSetOwner);
    mRetired.push_back(std::move(r));
    mCurrentSetOwner = std::move(set);
}

void AudioEngine::collectGarbageLocked(bool force) {
    const uint64_t epoch = mCallbackEpoch.load(std::memory_order_acquire);
    const bool idle = force || !mStreamsActive.load(std::memory_order_acquire);
    mRetired.erase(std::remove_if(mRetired.begin(), mRetired.end(), [&](const Retired &r) {
        return idle || epoch >= r.epoch + 2;
    }), mRetired.end());
}

void AudioEngine::setReverb(int32_t type, float returnLevel) {
    mReverbType.store(std::clamp(type, 0, 2), std::memory_order_release);
    mReverbReturn.store(std::clamp(returnLevel, 0.0f, 2.0f), std::memory_order_release);
}

void AudioEngine::setTrackParams(int32_t id, float gain, float pan, bool mute, bool solo, float send) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    Track &t = *it->second;
    t.gain.store(std::clamp(gain, 0.0f, 8.0f), std::memory_order_release);
    t.pan.store(std::clamp(pan, -1.0f, 1.0f), std::memory_order_release);
    t.mute.store(mute, std::memory_order_release);
    t.solo.store(solo, std::memory_order_release);
    t.send.store(std::clamp(send, 0.0f, 1.0f), std::memory_order_release);
    collectGarbageLocked(false);
}

void AudioEngine::setTrackEffects(int32_t id, const float *values, int32_t count) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    it->second->fxParams.store(values, count);
}

bool AudioEngine::prepareOctave(int32_t id) {
    std::shared_ptr<Track> track;
    int32_t sampleRate;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
        sampleRate = mSampleRate;
        if (track->octave.load(std::memory_order_acquire) != nullptr) return true;
    }
    std::vector<float> shifted = octaveUp(track->samples, sampleRate);
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (track->octave.load(std::memory_order_acquire) != nullptr) return true;
    if (shifted.size() != track->samples.size()) return false;
    track->octaveOwner = std::move(shifted);
    track->octave.store(track->octaveOwner.data(), std::memory_order_release);
    return true;
}

bool AudioEngine::prepareBass(int32_t id) {
    std::shared_ptr<Track> track;
    int32_t sampleRate;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
        sampleRate = mSampleRate;
        if (track->bassShift.load(std::memory_order_acquire) != nullptr) return true;
    }
    BassSource source = renderBassSource(track->samples, sampleRate);
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (track->bassShift.load(std::memory_order_acquire) != nullptr) return true;
    if (source.shifted.size() != track->samples.size() || source.sub.size() != track->samples.size()) return false;
    track->bassShiftOwner = std::move(source.shifted);
    track->bassSubOwner = std::move(source.sub);
    track->bassSub.store(track->bassSubOwner.data(), std::memory_order_release);
    track->bassShift.store(track->bassShiftOwner.data(), std::memory_order_release);
    return true;
}

bool AudioEngine::hasBass(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    return it != mTracks.end() && it->second->bassShift.load(std::memory_order_acquire) != nullptr;
}

namespace {

InstrumentRender voiceKey(const FxSettings &settings) {
    InstrumentRender key;
    key.type = std::clamp(settings.asInt(kFxVoiceType), 0, kInstrumentCount - 1);
    key.octave = std::clamp(static_cast<int32_t>(std::lround(settings.at(kFxVoiceOctave))), -2, 2);
    key.sensitivity = static_cast<int32_t>(std::lround(std::clamp(settings.at(kFxVoiceSensitivity), 0.0f, 1.0f) * 20.0f));
    key.dynamics = static_cast<int32_t>(std::lround(std::clamp(settings.at(kFxVoiceDynamics), 0.0f, 1.0f) * 20.0f));
    key.tune = static_cast<int32_t>(std::lround(std::clamp(settings.at(kFxVoiceTune), -100.0f, 100.0f)));
    return key;
}

double gatedPower(const float *a, const float *b, size_t length, int32_t sampleRate) {
    const size_t block = static_cast<size_t>(std::max(1, sampleRate / 10));
    std::vector<double> powers;
    for (size_t start = 0; start + block <= length; start += block) {
        double sum = 0.0;
        for (size_t i = start; i < start + block; ++i) {
            const double x = b != nullptr ? 0.5 * (static_cast<double>(a[i]) + b[i]) : a[i];
            sum += x * x;
        }
        powers.push_back(sum / static_cast<double>(block));
    }
    if (powers.empty()) return 0.0;
    const double peak = *std::max_element(powers.begin(), powers.end());
    if (peak <= 1e-12) return 0.0;
    double sum = 0.0;
    size_t count = 0;
    for (double p : powers) {
        if (p > peak * 1e-4) {
            sum += p;
            ++count;
        }
    }
    return count > 0 ? sum / static_cast<double>(count) : 0.0;
}

}

bool AudioEngine::prepareVoice(int32_t id) {
    std::shared_ptr<Track> track;
    int32_t sampleRate;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
        sampleRate = mSampleRate;
    }
    std::lock_guard<std::mutex> work(track->voiceMutex);
    for (int attempt = 0; attempt < 8; ++attempt) {
        const FxSettings settings = track->fxParams.load();
        if (settings.at(kFxVoiceMode) <= 0.5f) return true;
        const InstrumentRender key = voiceKey(settings);
        {
            const VoiceAudio *current = track->voice.load(std::memory_order_acquire);
            if (current != nullptr && current->key == key) return true;
        }
        if (!track->notes) {
            track->voiceProgress.store(0.0f, std::memory_order_relaxed);
            auto activations = std::make_shared<NoteActivations>(transcribeNotes(track->samples, sampleRate, &track->voiceProgress));
            track->notes = activations;
        }
        track->voiceProgress.store(1.0f, std::memory_order_relaxed);
        const InstrumentSpec &spec = instrumentSpec(key.type);
        std::vector<NoteEvent> events = extractNotes(*track->notes, static_cast<float>(key.sensitivity) / 20.0f);
        std::vector<NoteEvent> arranged = arrangeNotes(events, spec, key.octave);
        auto audio = std::make_shared<VoiceAudio>();
        audio->key = key;
        if (!SoundBank::shared().render(arranged, spec, static_cast<float>(key.dynamics) / 20.0f, static_cast<float>(key.tune), sampleRate,
                                        track->samples.size(), audio->left, audio->right)) {
            return false;
        }
        const double guitar = gatedPower(track->samples.data(), nullptr, track->samples.size(), sampleRate);
        const double voice = gatedPower(audio->left.data(), audio->right.data(), audio->left.size(), sampleRate);
        float gain = 1.0f;
        if (guitar > 0.0 && voice > 0.0) gain = static_cast<float>(std::clamp(std::sqrt(guitar / voice), 0.05, 20.0));
        float peak = 0.0f;
        for (size_t i = 0; i < audio->left.size(); ++i) {
            audio->left[i] *= gain;
            audio->right[i] *= gain;
            peak = std::max(peak, std::max(std::fabs(audio->left[i]), std::fabs(audio->right[i])));
        }
        if (peak > 0.98f) {
            const float k = 0.98f / peak;
            for (size_t i = 0; i < audio->left.size(); ++i) {
                audio->left[i] *= k;
                audio->right[i] *= k;
            }
        }
        std::lock_guard<std::mutex> lock(mControlMutex);
        if (track->voiceOwner) {
            Retired r;
            r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
            r.voice = std::move(track->voiceOwner);
            mRetired.push_back(std::move(r));
        }
        track->voiceOwner = std::move(audio);
        track->voice.store(track->voiceOwner.get(), std::memory_order_release);
        collectGarbageLocked(false);
    }
    return hasVoice(id);
}

namespace {

VocalTuning vocalTuningOf(const FxSettings &settings) {
    VocalTuning t;
    t.key = std::clamp(settings.asInt(kFxVocalKey) - 1, -1, 11);
    t.scale = std::clamp(settings.asInt(kFxVocalScale), 0, 2);
    t.amount = std::round(std::clamp(settings.at(kFxVocalAmount), 0.0f, 1.0f) * 50.0f) / 50.0f;
    t.speedMs = std::round(std::clamp(settings.at(kFxVocalSpeed), 0.0f, 400.0f));
    return t;
}

}

bool AudioEngine::prepareVocal(int32_t id) {
    std::shared_ptr<Track> track;
    int32_t sampleRate;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
        sampleRate = mSampleRate;
    }
    std::lock_guard<std::mutex> work(track->vocalMutex);
    for (int attempt = 0; attempt < 8; ++attempt) {
        const FxSettings settings = track->fxParams.load();
        if (settings.at(kFxVocalMode) <= 0.5f || settings.at(kFxVocalTune) <= 0.5f) return true;
        const VocalTuning tuning = vocalTuningOf(settings);
        if (track->vocal.load(std::memory_order_acquire) != nullptr && track->vocalTuning == tuning) return true;
        if (!track->vocalAnalysis) {
            track->vocalAnalysis = std::make_shared<VocalAnalysis>(analyzeVocal(track->samples, sampleRate));
            track->vocalKey.store(track->vocalAnalysis->key, std::memory_order_release);
            track->vocalScale.store(track->vocalAnalysis->scale, std::memory_order_release);
        }
        auto audio = std::make_shared<VoiceAudio>();
        audio->left = tuneVocal(track->samples, sampleRate, *track->vocalAnalysis, tuning);
        if (audio->left.size() != track->samples.size()) return false;
        std::lock_guard<std::mutex> lock(mControlMutex);
        if (track->vocalOwner) {
            Retired r;
            r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
            r.voice = std::move(track->vocalOwner);
            mRetired.push_back(std::move(r));
        }
        track->vocalOwner = std::move(audio);
        track->vocalTuning = tuning;
        track->vocal.store(track->vocalOwner.get(), std::memory_order_release);
        collectGarbageLocked(false);
    }
    return hasVocal(id);
}

bool AudioEngine::hasVocal(int32_t id) {
    std::shared_ptr<Track> track;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
    }
    const FxSettings settings = track->fxParams.load();
    if (settings.at(kFxVocalMode) <= 0.5f || settings.at(kFxVocalTune) <= 0.5f) return true;
    std::lock_guard<std::mutex> work(track->vocalMutex);
    return track->vocal.load(std::memory_order_acquire) != nullptr && track->vocalTuning == vocalTuningOf(settings);
}

std::vector<int32_t> AudioEngine::vocalInfo(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return {-1, -1};
    return {it->second->vocalKey.load(std::memory_order_acquire), it->second->vocalScale.load(std::memory_order_acquire)};
}

bool AudioEngine::hasVoice(int32_t id) {
    std::shared_ptr<Track> track;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        auto it = mTracks.find(id);
        if (it == mTracks.end()) return false;
        track = it->second;
    }
    const FxSettings settings = track->fxParams.load();
    if (settings.at(kFxVoiceMode) <= 0.5f) return true;
    const VoiceAudio *current = track->voice.load(std::memory_order_acquire);
    return current != nullptr && current->key == voiceKey(settings);
}

float AudioEngine::voiceProgress(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return 0.0f;
    return it->second->voiceProgress.load(std::memory_order_relaxed);
}

bool AudioEngine::hasOctave(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    return it != mTracks.end() && it->second->octave.load(std::memory_order_acquire) != nullptr;
}

void AudioEngine::setTrackStart(int32_t id, int64_t startFrame) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    it->second->startFrame.store(startFrame, std::memory_order_release);
}

void AudioEngine::setTrackEdit(int32_t id, int64_t trimStart, int64_t trimEnd, int64_t fadeIn, int64_t fadeOut) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    it->second->trimStart.store(std::max<int64_t>(0, trimStart), std::memory_order_release);
    it->second->trimEnd.store(trimEnd, std::memory_order_release);
    it->second->fadeIn.store(std::max<int64_t>(0, fadeIn), std::memory_order_release);
    it->second->fadeOut.store(std::max<int64_t>(0, fadeOut), std::memory_order_release);
}

void AudioEngine::setTrackHole(int32_t id, int64_t from, int64_t to) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return;
    const bool valid = from != INT64_MIN && to > from;
    it->second->holeEnd.store(valid ? to : INT64_MIN, std::memory_order_release);
    it->second->holeStart.store(valid ? from : INT64_MIN, std::memory_order_release);
}

void AudioEngine::playPreview(std::vector<float> &&samples) {
    auto clip = std::make_shared<PreviewClip>();
    clip->samples = std::move(samples);
    std::lock_guard<std::mutex> lock(mControlMutex);
    mPreviewSerial = mPreviewSerial == UINT32_MAX ? 1 : mPreviewSerial + 1;
    clip->serial = mPreviewSerial;
    mPreview.store(clip.get(), std::memory_order_release);
    Retired r;
    r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
    r.preview = std::move(mPreviewOwner);
    mRetired.push_back(std::move(r));
    mPreviewOwner = std::move(clip);
    collectGarbageLocked(false);
}

void AudioEngine::stopPreview() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mPreviewOwner) return;
    mPreview.store(nullptr, std::memory_order_release);
    Retired r;
    r.epoch = mCallbackEpoch.load(std::memory_order_acquire);
    r.preview = std::move(mPreviewOwner);
    mRetired.push_back(std::move(r));
    collectGarbageLocked(false);
}

void AudioEngine::setLoop(bool enabled, int64_t start, int64_t end) {
    const bool valid = enabled && start >= 0 && end - start >= mSampleRate / 10;
    mLoopEnabled.store(false, std::memory_order_release);
    if (!valid) return;
    mLoopStart.store(start, std::memory_order_release);
    mLoopEnd.store(end, std::memory_order_release);
    mLoopEnabled.store(true, std::memory_order_release);
}

void AudioEngine::startPluck(float frequency) {
    mToneActiveFrequency = frequency;
    mToneAge = 0;
    const double nyquist = 0.45 * mSampleRate;
    float total = 0.0f;
    for (int h = 0; h < kTonePartials; ++h) {
        const double f = static_cast<double>(frequency) * (h + 1);
        if (f >= nyquist) {
            mToneEnvelope[h] = 0.0f;
            continue;
        }
        const double w = 2.0 * kPi * f / mSampleRate;
        mToneRotRe[h] = std::cos(w);
        mToneRotIm[h] = std::sin(w);
        mToneRe[h] = 1.0;
        mToneIm[h] = 0.0;
        const float amplitude = (h == 0 ? 0.9f : 1.0f) / std::pow(static_cast<float>(h + 1), 1.15f) *
                                (0.55f + 0.45f * std::fabs(std::sin(kPi * (h + 1) * 0.18)));
        const double seconds = 2.4 / (1.0 + 0.35 * h);
        mToneDecay[h] = static_cast<float>(std::exp(-6.9 / (seconds * mSampleRate)));
        mToneAmp[h] = amplitude;
        mToneEnvelope[h] = amplitude;
        total += amplitude;
    }
    if (total > 0.0f) {
        for (int h = 0; h < kTonePartials; ++h) mToneEnvelope[h] /= total * 0.45f;
    }
}

void AudioEngine::setReferenceTone(bool enabled, float frequency) {
    mToneFrequency.store(std::clamp(frequency, 20.0f, 2000.0f), std::memory_order_release);
    mToneEnabled.store(enabled, std::memory_order_release);
}

PitchReading AudioEngine::tunerReading() {
    std::lock_guard<std::mutex> lock(mTunerMutex);
    const int32_t window = PitchDetector::kLongWindow;
    if (!mPitch || mPitchRate != mSampleRate) {
        mPitch = std::make_unique<PitchDetector>(mSampleRate);
        mPitchRate = mSampleRate;
    }
    const uint64_t end = mTunerWrite.load(std::memory_order_acquire);
    if (end < static_cast<uint64_t>(window)) return {};
    std::vector<float> recent(static_cast<size_t>(window));
    const uint64_t start = end - window;
    for (int32_t i = 0; i < window; ++i) {
        recent[static_cast<size_t>(i)] = mTunerRing[static_cast<size_t>((start + static_cast<uint64_t>(i)) & (kTunerCapacity - 1))];
    }
    return mPitch->detect(recent.data(), window, end);
}

std::vector<float> AudioEngine::trackPeaks(int32_t id, int32_t buckets) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    std::vector<float> peaks(static_cast<size_t>(std::max(0, buckets)), 0.0f);
    auto it = mTracks.find(id);
    if (it == mTracks.end() || buckets <= 0) return peaks;
    const auto &s = it->second->samples;
    if (s.empty()) return peaks;
    const double step = static_cast<double>(s.size()) / static_cast<double>(buckets);
    for (int32_t b = 0; b < buckets; ++b) {
        const size_t from = static_cast<size_t>(b * step);
        const size_t to = std::min(s.size(), static_cast<size_t>((b + 1) * step) + 1);
        float peak = 0.0f;
        for (size_t i = from; i < to; ++i) peak = std::max(peak, std::fabs(s[i]));
        peaks[static_cast<size_t>(b)] = peak;
    }
    return peaks;
}

int64_t AudioEngine::trackLength(int32_t id) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    auto it = mTracks.find(id);
    if (it == mTracks.end()) return 0;
    return static_cast<int64_t>(it->second->samples.size());
}

void AudioEngine::setMetronome(bool enabled, float bpm, int32_t beatsPerBar, float gain) {
    mMetronomeBpm.store(std::clamp(bpm, 20.0f, 320.0f), std::memory_order_release);
    mMetronomeBeatsPerBar.store(std::clamp(beatsPerBar, 1, 16), std::memory_order_release);
    mMetronomeGain.store(std::clamp(gain, 0.0f, 1.0f), std::memory_order_release);
    mMetronomeEnabled.store(enabled, std::memory_order_release);
}

void AudioEngine::setMasterGain(float gain) {
    mMasterGain.store(std::clamp(gain, 0.0f, 4.0f), std::memory_order_release);
}

void AudioEngine::renderMetronome(float *left, float *right, int64_t pos, int32_t numFrames) {
    const bool enabled = mMetronomeEnabled.load(std::memory_order_acquire);
    const int64_t countInEnd = mCountInEnd.load(std::memory_order_acquire);
    const int64_t countInStart = mCountInStart.load(std::memory_order_acquire);
    if (!enabled && pos >= countInEnd) return;
    const double sr = static_cast<double>(mSampleRate);
    const double beatLength = sr * 60.0 / static_cast<double>(mMetronomeBpm.load(std::memory_order_acquire));
    const int64_t beatsPerBar = mMetronomeBeatsPerBar.load(std::memory_order_acquire);
    const float clickGain = mMetronomeGain.load(std::memory_order_acquire);
    const float countGain = std::max(clickGain, 0.35f);
    const double clickLength = 0.035 * sr;
    const double decay = 0.005 * sr;

    for (int32_t i = 0; i < numFrames; ++i) {
        const int64_t frame = pos + i;
        if (!enabled && frame >= countInEnd) break;
        const bool counting = frame < countInEnd && countInStart != INT64_MIN && frame >= countInStart;
        const float gain = counting ? countGain : clickGain;
        const double f = static_cast<double>(counting ? frame - countInStart : frame);
        const double beat = std::floor(f / beatLength);
        const double phase = f - beat * beatLength;
        if (phase >= clickLength) continue;
        const int64_t beatIndex = static_cast<int64_t>(beat);
        const int64_t inBar = ((beatIndex % beatsPerBar) + beatsPerBar) % beatsPerBar;
        const bool accent = inBar == 0;
        const double freq = accent ? 1760.0 : 1320.0;
        const float level = accent ? gain : gain * 0.7f;
        const float s = static_cast<float>(std::sin(2.0 * kPi * freq * phase / sr) * std::exp(-phase / decay)) * level;
        left[i] += s;
        right[i] += s;
    }
}

oboe::DataCallbackResult AudioEngine::renderOutput(float *out, int32_t numFrames) {
    if (mTuner) mTuner->tune();

    const int32_t command = mCommand.exchange(kCmdNone, std::memory_order_acq_rel);
    bool resetEffects = command == kCmdPlay || command == kCmdRecord;
    if (command == kCmdPlay || command == kCmdRecord) {
        const int64_t frame = mCommandFrame.load(std::memory_order_relaxed);
        mPosition.store(frame, std::memory_order_release);
        mTimelineDelta.store(frame - mOutFramesCounter.load(std::memory_order_relaxed), std::memory_order_release);
        mCountInEnd.store(mCommandCountInEnd.load(std::memory_order_relaxed), std::memory_order_release);
        mCountInStart.store(mCommandCountInStart.load(std::memory_order_relaxed), std::memory_order_release);
        if (command == kCmdRecord) {
            int32_t expected = kRecArmed;
            mRecState.compare_exchange_strong(expected, kRecActive, std::memory_order_acq_rel);
            mTransport.store(kRecording, std::memory_order_release);
        } else {
            mTransport.store(kPlaying, std::memory_order_release);
        }
    } else if (command == kCmdStop) {
        mTransport.store(kStopped, std::memory_order_release);
        mCountInEnd.store(INT64_MIN, std::memory_order_release);
        mCountInStart.store(INT64_MIN, std::memory_order_release);
        int32_t rec = mRecState.load(std::memory_order_acquire);
        if (rec == kRecArmed || rec == kRecActive) mRecState.store(kRecStopping, std::memory_order_release);
    }

    PreviewClip *preview = mPreview.load(std::memory_order_acquire);
    if (preview != nullptr && preview->serial != mPreviewApplied) {
        mPreviewApplied = preview->serial;
        mPreviewPosition = 0;
    }

    int32_t offset = 0;
    while (offset < numFrames) {
        int32_t frames = std::min(numFrames - offset, kMaxFrames);
        if (mTransport.load(std::memory_order_acquire) == kPlaying && mLoopEnabled.load(std::memory_order_acquire)) {
            const int64_t loopStart = mLoopStart.load(std::memory_order_relaxed);
            const int64_t loopEnd = mLoopEnd.load(std::memory_order_relaxed);
            if (loopEnd - loopStart >= 64) {
                int64_t current = mPosition.load(std::memory_order_relaxed);
                if (current >= loopEnd) {
                    current = loopStart;
                    mPosition.store(current, std::memory_order_release);
                }
                frames = static_cast<int32_t>(std::min<int64_t>(frames, loopEnd - current));
            }
        }
        float *left = mMixLeft.data();
        float *right = mMixRight.data();
        float *reverbIn = mReverbInput.data();
        std::fill(left, left + frames, 0.0f);
        std::fill(right, right + frames, 0.0f);
        std::fill(reverbIn, reverbIn + frames, 0.0f);

        if (mTransport.load(std::memory_order_acquire) != kStopped) {
            const int64_t pos = mPosition.load(std::memory_order_relaxed);
            TrackSet *set = mTrackSet.load(std::memory_order_acquire);
            bool anySolo = false;
            for (Track *t : set->tracks) anySolo = anySolo || t->solo.load(std::memory_order_relaxed);

            for (Track *t : set->tracks) {
                TrackFx &fx = t->fx;
                const uint32_t fxVersion = t->fxParams.version();
                if (fxVersion != fx.appliedVersion) {
                    fx.configure(t->fxParams.load());
                    fx.appliedVersion = fxVersion;
                }
                if (resetEffects && fx.active()) fx.reset();
                const bool audible = !t->mute.load(std::memory_order_relaxed) &&
                                     (!anySolo || t->solo.load(std::memory_order_relaxed));
                float targetLeft = 0.0f;
                float targetRight = 0.0f;
                float targetSend = 0.0f;
                if (audible) {
                    targetSend = t->gain.load(std::memory_order_relaxed) * t->send.load(std::memory_order_relaxed);
                    const float g = t->gain.load(std::memory_order_relaxed);
                    const double angle = (static_cast<double>(t->pan.load(std::memory_order_relaxed)) + 1.0) * kPi / 4.0;
                    targetLeft = g * static_cast<float>(std::cos(angle) * std::sqrt(2.0));
                    targetRight = g * static_cast<float>(std::sin(angle) * std::sqrt(2.0));
                }
                const float startLeft = t->currentLeft;
                const float startRight = t->currentRight;
                const float startSend = t->currentSend;
                const float stepLeft = (targetLeft - startLeft) / static_cast<float>(frames);
                const float stepRight = (targetRight - startRight) / static_cast<float>(frames);
                const float stepSend = (targetSend - startSend) / static_cast<float>(frames);
                t->currentLeft = targetLeft;
                t->currentRight = targetRight;
                t->currentSend = targetSend;
                if (startLeft == 0.0f && startRight == 0.0f && targetLeft == 0.0f && targetRight == 0.0f) continue;

                const int64_t start = t->startFrame.load(std::memory_order_relaxed);
                const TrackWindow window = TrackWindow::of(*t);
                const int64_t a = std::max(pos, start + window.begin);
                const int64_t b = std::min(pos + frames, start + window.end);
                const float *src = t->samples.data();
                const bool envelope = a < b && window.needsEnvelope(a - start, b - start);

                if (fx.active()) {
                    const float *octaveSrc = fx.needsOctave() ? t->octave.load(std::memory_order_acquire) : nullptr;
                    const float *bassSrc = nullptr;
                    const float *subSrc = nullptr;
                    t->layers(fx, bassSrc, subSrc);
                    float *dry = mFxDry.data();
                    float *oct = mFxOctave.data();
                    float *bassBuf = mFxBass.data();
                    float *subBuf = mFxSub.data();
                    std::fill(dry, dry + frames, 0.0f);
                    if (octaveSrc != nullptr) std::fill(oct, oct + frames, 0.0f);
                    if (bassSrc != nullptr) std::fill(bassBuf, bassBuf + frames, 0.0f);
                    if (subSrc != nullptr) std::fill(subBuf, subBuf + frames, 0.0f);
                    const int64_t lead = fx.latency();
                    const int64_t fa = std::max(pos + lead, start + window.begin);
                    const int64_t fb = std::min(pos + lead + frames, start + window.end);
                    const bool fxEnvelope = fa < fb && window.needsEnvelope(fa - start, fb - start);
                    for (int64_t f = fa; f < fb; ++f) {
                        const int32_t i = static_cast<int32_t>(f - pos - lead);
                        const float g = fxEnvelope ? window.gainAt(f - start) : 1.0f;
                        dry[i] = src[f - start] * g;
                        if (octaveSrc != nullptr) oct[i] = octaveSrc[f - start] * g;
                        if (bassSrc != nullptr) bassBuf[i] = bassSrc[f - start] * g;
                        if (subSrc != nullptr) subBuf[i] = subSrc[f - start] * g;
                    }
                    float *fl = mFxLeft.data();
                    float *fr = mFxRight.data();
                    fx.process(dry, octaveSrc != nullptr ? oct : nullptr, bassSrc != nullptr ? bassBuf : nullptr,
                               subSrc != nullptr ? subBuf : nullptr, fl, fr, frames);
                    for (int32_t i = 0; i < frames; ++i) {
                        const float k = static_cast<float>(i + 1);
                        left[i] += fl[i] * (startLeft + stepLeft * k);
                        right[i] += fr[i] * (startRight + stepRight * k);
                        reverbIn[i] += 0.5f * (fl[i] + fr[i]) * (startSend + stepSend * k);
                    }
                    continue;
                }

                if (a >= b) continue;
                for (int64_t f = a; f < b; ++f) {
                    const int32_t i = static_cast<int32_t>(f - pos);
                    const float s = envelope ? src[f - start] * window.gainAt(f - start) : src[f - start];
                    const float k = static_cast<float>(i + 1);
                    left[i] += s * (startLeft + stepLeft * k);
                    right[i] += s * (startRight + stepRight * k);
                    reverbIn[i] += s * (startSend + stepSend * k);
                }
            }

            resetEffects = false;
            renderMetronome(left, right, pos, frames);
            mPosition.store(pos + frames, std::memory_order_release);
        }

        const int32_t reverbType = mReverbType.load(std::memory_order_acquire);
        if (reverbType != mAppliedReverbType) {
            mReverb.setType(reverbType);
            mAppliedReverbType = reverbType;
        }
        const float reverbReturn = mReverbReturn.load(std::memory_order_relaxed);
        if (reverbReturn > 0.0f) {
            for (int32_t i = 0; i < frames; ++i) {
                float rl = 0.0f;
                float rr = 0.0f;
                mReverb.process(reverbIn[i], rl, rr);
                left[i] += rl * reverbReturn;
                right[i] += rr * reverbReturn;
            }
        }

        if (preview != nullptr && mPreviewPosition < preview->samples.size()) {
            const size_t count = std::min<size_t>(static_cast<size_t>(frames), preview->samples.size() - mPreviewPosition);
            const float *clip = preview->samples.data() + mPreviewPosition;
            for (size_t i = 0; i < count; ++i) {
                left[i] += clip[i];
                right[i] += clip[i];
            }
            mPreviewPosition += count;
        }

        const bool toneOn = mToneEnabled.load(std::memory_order_relaxed);
        if (toneOn || mToneLevel > 1e-5f) {
            const float frequency = mToneFrequency.load(std::memory_order_relaxed);
            const int64_t period = static_cast<int64_t>(2.6 * mSampleRate);
            if (toneOn && (mToneActiveFrequency != frequency || mToneAge >= period)) startPluck(frequency);
            const float target = toneOn ? 1.0f : 0.0f;
            const float step = 1.0f / (0.02f * static_cast<float>(mSampleRate));
            for (int32_t i = 0; i < frames; ++i) {
                if (mToneLevel < target) mToneLevel = std::min(target, mToneLevel + step);
                else if (mToneLevel > target) mToneLevel = std::max(target, mToneLevel - step);
                const float attack = std::min(1.0f, static_cast<float>(mToneAge) / (0.004f * static_cast<float>(mSampleRate)));
                float v = 0.0f;
                for (int h = 0; h < kTonePartials; ++h) {
                    if (mToneEnvelope[h] < 1e-6f) continue;
                    const double re = mToneRe[h] * mToneRotRe[h] - mToneIm[h] * mToneRotIm[h];
                    const double im = mToneRe[h] * mToneRotIm[h] + mToneIm[h] * mToneRotRe[h];
                    mToneRe[h] = re;
                    mToneIm[h] = im;
                    v += static_cast<float>(im) * mToneEnvelope[h];
                    mToneEnvelope[h] *= mToneDecay[h];
                }
                if ((mToneAge & 1023) == 0) {
                    for (int h = 0; h < kTonePartials; ++h) {
                        const double norm = std::sqrt(mToneRe[h] * mToneRe[h] + mToneIm[h] * mToneIm[h]);
                        if (norm > 0.0) {
                            mToneRe[h] /= norm;
                            mToneIm[h] /= norm;
                        }
                    }
                }
                ++mToneAge;
                const float out = v * attack * mToneLevel * 0.32f;
                left[i] += out;
                right[i] += out;
            }
        }

        const float master = mMasterGain.load(std::memory_order_relaxed);
        float peak = 0.0f;
        float *dst = out + static_cast<size_t>(offset) * static_cast<size_t>(mOutChannels);
        for (int32_t i = 0; i < frames; ++i) {
            const float rawL = left[i] * master;
            const float rawR = right[i] * master;
            const float level = std::max(std::fabs(rawL), std::fabs(rawR));
            const float target = level > kLimiterCeiling ? kLimiterCeiling / level : 1.0f;
            if (target < mLimiterGain) {
                mLimiterGain = target;
            } else {
                mLimiterGain = std::min(target, mLimiterGain + (1.0f - mLimiterGain) * mLimiterRelease);
            }
            const float l = std::clamp(rawL * mLimiterGain, -1.0f, 1.0f);
            const float r = std::clamp(rawR * mLimiterGain, -1.0f, 1.0f);
            peak = std::max(peak, std::max(std::fabs(l), std::fabs(r)));
            if (mOutChannels == 1) {
                dst[i] = 0.5f * (l + r);
            } else {
                float *frame = dst + static_cast<size_t>(i) * static_cast<size_t>(mOutChannels);
                frame[0] = l;
                frame[1] = r;
                for (int32_t c = 2; c < mOutChannels; ++c) frame[c] = 0.0f;
            }
        }
        atomicMax(mOutputPeak, peak);
        offset += frames;
    }

    mOutFramesCounter.fetch_add(numFrames, std::memory_order_acq_rel);
    mCallbackEpoch.fetch_add(1, std::memory_order_acq_rel);
    return oboe::DataCallbackResult::Continue;
}

oboe::DataCallbackResult AudioEngine::captureInput(const float *in, int32_t numFrames) {
    const int32_t state = mRecState.load(std::memory_order_acquire);
    const bool recording = state == kRecActive;
    if (recording && !mRecStartCaptured.load(std::memory_order_relaxed)) {
        mRecordStartInputFrame = mInFramesCounter.load(std::memory_order_relaxed);
        mFallbackTimeline.store(mPosition.load(std::memory_order_acquire), std::memory_order_release);
        mRecStartCaptured.store(true, std::memory_order_release);
    }

    const int32_t channels = std::max(1, mInChannels);
    const float inv = 1.0f / static_cast<float>(channels);
    float *scratch = mInputScratch.data();
    float peak = 0.0f;
    int32_t done = 0;
    while (done < numFrames) {
        const int32_t frames = std::min(numFrames - done, kMaxFrames);
        for (int32_t i = 0; i < frames; ++i) {
            const float *frame = in + static_cast<size_t>(done + i) * static_cast<size_t>(channels);
            float x = frame[0];
            for (int32_t c = 1; c < channels; ++c) x += frame[c];
            x *= inv;
            const float y = x - mDcPreviousInput + kDcBlockCoefficient * mDcPreviousOutput;
            mDcPreviousInput = x;
            mDcPreviousOutput = y;
            scratch[i] = y;
            peak = std::max(peak, std::fabs(y));
        }
        {
            uint64_t write = mTunerWrite.load(std::memory_order_relaxed);
            for (int32_t i = 0; i < frames; ++i) {
                mTunerRing[static_cast<size_t>(write & (kTunerCapacity - 1))] = scratch[i];
                ++write;
            }
            mTunerWrite.store(write, std::memory_order_release);
        }
        if (recording) {
            const size_t written = mRing.write(scratch, static_cast<size_t>(frames));
            if (written < static_cast<size_t>(frames)) mOverruns.fetch_add(1, std::memory_order_relaxed);
        }
        done += frames;
    }
    atomicMax(mInputPeak, peak);

    if (state == kRecStopping) mRecState.store(kRecDone, std::memory_order_release);

    mInFramesCounter.fetch_add(numFrames, std::memory_order_acq_rel);
    return oboe::DataCallbackResult::Continue;
}

namespace {
bool streamUsable(const std::shared_ptr<oboe::AudioStream> &stream) {
    if (!stream || stream->getUnderlyingStream() == nullptr) return false;
    const oboe::StreamState state = stream->getState();
    return state != oboe::StreamState::Closed && state != oboe::StreamState::Closing &&
           state != oboe::StreamState::Disconnected && state != oboe::StreamState::Unknown;
}
}

std::vector<int32_t> AudioEngine::streamInfo() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    std::vector<int32_t> info(18, 0);
    info[0] = mSampleRate;
    if (mOut) {
        info[1] = mOut->getFramesPerBurst();
        info[2] = mOut->getBufferSizeInFrames();
        info[3] = mOut->getBufferCapacityInFrames();
        info[4] = mOut->getSharingMode() == oboe::SharingMode::Exclusive ? 1 : 0;
        info[5] = mOut->getPerformanceMode() == oboe::PerformanceMode::LowLatency ? 1 : 0;
        info[6] = streamUsable(mOut) && oboe::OboeExtensions::isMMapUsed(mOut.get()) ? 1 : 0;
        info[7] = mOut->getDeviceId();
        if (streamUsable(mOut)) {
            auto xruns = mOut->getXRunCount();
            info[14] = xruns ? xruns.value() : -1;
        } else {
            info[14] = -1;
        }
        info[15] = mOut->getChannelCount();
    }
    if (mIn) {
        info[8] = mIn->getFramesPerBurst();
        info[9] = mIn->getSharingMode() == oboe::SharingMode::Exclusive ? 1 : 0;
        info[10] = mIn->getPerformanceMode() == oboe::PerformanceMode::LowLatency ? 1 : 0;
        info[11] = streamUsable(mIn) && oboe::OboeExtensions::isMMapUsed(mIn.get()) ? 1 : 0;
        info[12] = mIn->getDeviceId();
        info[13] = mActivePreset;
        info[16] = mIn->getChannelCount();
    }
    info[17] = mStreamsActive.load(std::memory_order_acquire) && streamUsable(mOut) && streamUsable(mIn) ? 1 : 0;
    return info;
}

std::vector<double> AudioEngine::latencyInfo() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    std::vector<double> info{-1.0, -1.0};
    if (mOut) {
        auto l = mOut->calculateLatencyMillis();
        if (l) info[0] = l.value();
    }
    if (mIn) {
        auto l = mIn->calculateLatencyMillis();
        if (l) info[1] = l.value();
    }
    return info;
}

void AudioEngine::resetExport() {
    mExportCancel.store(false, std::memory_order_release);
    mExportProgress.store(0.0f, std::memory_order_release);
}

void AudioEngine::cancelExport() {
    mExportCancel.store(true, std::memory_order_release);
}

float AudioEngine::exportProgress() const {
    return mExportProgress.load(std::memory_order_acquire);
}

ExportResult AudioEngine::exportMix(const ExportRequest &request) {
    ExportResult result;
    std::vector<std::shared_ptr<Track>> tracks;
    std::vector<std::shared_ptr<VoiceAudio>> voices;
    int32_t sampleRate;
    int32_t reverbType;
    float reverbReturn;
    float master;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        for (auto &entry : mTracks) {
            tracks.push_back(entry.second);
            if (entry.second->voiceOwner) voices.push_back(entry.second->voiceOwner);
            if (entry.second->vocalOwner) voices.push_back(entry.second->vocalOwner);
        }
        sampleRate = mSampleRate;
        reverbType = mReverbType.load(std::memory_order_acquire);
        reverbReturn = mReverbReturn.load(std::memory_order_acquire);
        master = mMasterGain.load(std::memory_order_acquire);
    }
    const int64_t start = request.startFrame;
    const int64_t total = request.endFrame - request.startFrame;
    if (total <= 0) return result;
    const double work = static_cast<double>(total) * (2.0 + static_cast<double>(request.stemIds.size()));
    double done = 0.0;
    auto advance = [&](int64_t frames) {
        done += static_cast<double>(frames);
        mExportProgress.store(static_cast<float>(std::min(1.0, done / work)), std::memory_order_release);
    };
    auto cancelled = [&]() { return mExportCancel.load(std::memory_order_acquire); };

    bool anySolo = false;
    for (auto &t : tracks) anySolo = anySolo || t->solo.load(std::memory_order_relaxed);

    struct Mix {
        const Track *track;
        float left;
        float right;
        float send;
        int64_t startFrame;
        std::unique_ptr<TrackFx> fx;
        const float *octave;
        const float *bassShift;
        const float *bassSub;
    };
    const int32_t block = 4096;
    std::vector<float> fxDry(block);
    std::vector<float> fxOctave(block);
    std::vector<float> fxLeft(block);
    std::vector<float> fxRight(block);
    std::vector<float> fxBass(block);
    std::vector<float> fxSub(block);

    auto makeFx = [&](const Track &t) -> std::unique_ptr<TrackFx> {
        const FxSettings settings = t.fxParams.load();
        if (!settings.active()) return nullptr;
        auto fx = std::make_unique<TrackFx>();
        fx->prepare(sampleRate);
        fx->configure(settings);
        fx->reset();
        return fx;
    };

    auto renderFx = [&](TrackFx &fx, const Track &t, const float *octave, const float *bassShift, const float *bassSub,
                        int64_t trackStart, int64_t outPos, int32_t frames) {
        const TrackWindow window = TrackWindow::of(t);
        const int64_t pos = outPos + fx.latency();
        const int64_t a = std::max(pos, trackStart + window.begin);
        const int64_t b = std::min(pos + frames, trackStart + window.end);
        std::fill(fxDry.begin(), fxDry.begin() + frames, 0.0f);
        if (octave != nullptr) std::fill(fxOctave.begin(), fxOctave.begin() + frames, 0.0f);
        if (bassShift != nullptr) std::fill(fxBass.begin(), fxBass.begin() + frames, 0.0f);
        if (bassSub != nullptr) std::fill(fxSub.begin(), fxSub.begin() + frames, 0.0f);
        for (int64_t f = a; f < b; ++f) {
            const auto i = static_cast<size_t>(f - pos);
            const int64_t index = f - trackStart;
            const float g = window.gainAt(index);
            fxDry[i] = t.samples[static_cast<size_t>(index)] * g;
            if (octave != nullptr) fxOctave[i] = octave[index] * g;
            if (bassShift != nullptr) fxBass[i] = bassShift[index] * g;
            if (bassSub != nullptr) fxSub[i] = bassSub[index] * g;
        }
        fx.process(fxDry.data(), octave != nullptr ? fxOctave.data() : nullptr, bassShift != nullptr ? fxBass.data() : nullptr,
                   bassSub != nullptr ? fxSub.data() : nullptr, fxLeft.data(), fxRight.data(), frames);
    };

    auto preroll = [&](TrackFx &fx, const Track &t, const float *octave, const float *bassShift, const float *bassSub, int64_t trackStart) {
        const int64_t span = static_cast<int64_t>(3.0 * sampleRate);
        for (int64_t p = start - span; p < start; p += block) {
            const int32_t frames = static_cast<int32_t>(std::min<int64_t>(block, start - p));
            renderFx(fx, t, octave, bassShift, bassSub, trackStart, p, frames);
        }
    };

    std::vector<Mix> mixes;
    for (auto &t : tracks) {
        const bool audible = !t->mute.load(std::memory_order_relaxed) && (!anySolo || t->solo.load(std::memory_order_relaxed));
        if (!audible) continue;
        const float g = t->gain.load(std::memory_order_relaxed);
        const double angle = (static_cast<double>(t->pan.load(std::memory_order_relaxed)) + 1.0) * kPi / 4.0;
        Mix m{t.get(), g * static_cast<float>(std::cos(angle) * std::sqrt(2.0)),
              g * static_cast<float>(std::sin(angle) * std::sqrt(2.0)),
              g * t->send.load(std::memory_order_relaxed),
              t->startFrame.load(std::memory_order_relaxed), makeFx(*t), nullptr, nullptr, nullptr};
        if (m.fx && m.fx->needsOctave()) m.octave = t->octave.load(std::memory_order_acquire);
        if (m.fx) t->layers(*m.fx, m.bassShift, m.bassSub);
        if (m.fx) preroll(*m.fx, *t, m.octave, m.bassShift, m.bassSub, m.startFrame);
        mixes.push_back(std::move(m));
    }

    const std::string tempPath = request.mixPath + ".raw";
    FILE *temp = std::fopen(tempPath.c_str(), "wb");
    if (temp == nullptr) return result;

    StereoReverb reverb;
    reverb.prepare(sampleRate);
    reverb.setType(reverbType);
    LoudnessMeter before;
    before.prepare(sampleRate);

    std::vector<float> left(block);
    std::vector<float> right(block);
    std::vector<float> send(block);
    std::vector<float> interleaved(static_cast<size_t>(block) * 2);
    const int64_t fadeIn = sampleRate / 100;
    const int64_t fadeOut = sampleRate / 20;
    bool writeOk = true;

    for (int64_t offset = 0; offset < total; offset += block) {
        if (cancelled()) {
            writeOk = false;
            break;
        }
        const int32_t frames = static_cast<int32_t>(std::min<int64_t>(block, total - offset));
        std::fill(left.begin(), left.begin() + frames, 0.0f);
        std::fill(right.begin(), right.begin() + frames, 0.0f);
        std::fill(send.begin(), send.begin() + frames, 0.0f);
        const int64_t pos = start + offset;
        for (Mix &m : mixes) {
            if (m.fx) {
                renderFx(*m.fx, *m.track, m.octave, m.bassShift, m.bassSub, m.startFrame, pos, frames);
                for (int32_t i = 0; i < frames; ++i) {
                    const auto k = static_cast<size_t>(i);
                    left[k] += fxLeft[k] * m.left;
                    right[k] += fxRight[k] * m.right;
                    send[k] += 0.5f * (fxLeft[k] + fxRight[k]) * m.send;
                }
                continue;
            }
            const TrackWindow window = TrackWindow::of(*m.track);
            const int64_t a = std::max(pos, m.startFrame + window.begin);
            const int64_t b = std::min(pos + frames, m.startFrame + window.end);
            for (int64_t f = a; f < b; ++f) {
                const size_t i = static_cast<size_t>(f - pos);
                const int64_t index = f - m.startFrame;
                const float s = m.track->samples[static_cast<size_t>(index)] * window.gainAt(index);
                left[i] += s * m.left;
                right[i] += s * m.right;
                send[i] += s * m.send;
            }
        }
        for (int32_t i = 0; i < frames; ++i) {
            if (reverbReturn > 0.0f) {
                float rl = 0.0f;
                float rr = 0.0f;
                reverb.process(send[static_cast<size_t>(i)], rl, rr);
                left[static_cast<size_t>(i)] += rl * reverbReturn;
                right[static_cast<size_t>(i)] += rr * reverbReturn;
            }
            const int64_t f = offset + i;
            float fade = 1.0f;
            if (f < fadeIn) fade = static_cast<float>(f) / static_cast<float>(fadeIn);
            if (total - f < fadeOut) fade = std::min(fade, static_cast<float>(total - f) / static_cast<float>(fadeOut));
            const float l = left[static_cast<size_t>(i)] * master * fade;
            const float r = right[static_cast<size_t>(i)] * master * fade;
            interleaved[static_cast<size_t>(i) * 2] = l;
            interleaved[static_cast<size_t>(i) * 2 + 1] = r;
            before.push(l, r);
        }
        writeOk = writeOk && std::fwrite(interleaved.data(), sizeof(float), static_cast<size_t>(frames) * 2, temp) ==
                             static_cast<size_t>(frames) * 2;
        advance(frames);
    }
    std::fclose(temp);
    if (!writeOk) {
        std::remove(tempPath.c_str());
        return result;
    }

    result.loudnessBefore = before.integrated();
    double gainDb = 0.0;
    if (request.targetLufs < 0.0f && result.loudnessBefore > -70.0) {
        gainDb = std::min(30.0, static_cast<double>(request.targetLufs) - result.loudnessBefore);
    }
    const float gain = static_cast<float>(std::pow(10.0, gainDb / 20.0));
    result.gainDb = gainDb;

    WavWriter wav24;
    WavWriter wav16;
    const bool open24 = wav24.open(request.mixPath, sampleRate, 2, WavFormat::Pcm24);
    const bool open16 = request.mix16Path.empty() || wav16.open(request.mix16Path, sampleRate, 2, WavFormat::Pcm16);
    temp = std::fopen(tempPath.c_str(), "rb");
    if (!open24 || !open16 || temp == nullptr) {
        if (temp != nullptr) std::fclose(temp);
        std::remove(tempPath.c_str());
        return result;
    }

    LookaheadLimiter limiter;
    limiter.prepare(sampleRate, request.ceilingDbtp, 120.0f);
    LoudnessMeter after;
    after.prepare(sampleRate);
    TruePeakDetector peakL;
    TruePeakDetector peakR;
    float truePeakLinear = 0.0f;
    std::vector<float> outBlock;
    outBlock.reserve(static_cast<size_t>(block) * 2);

    auto emit = [&](float l, float r) {
        outBlock.push_back(l);
        outBlock.push_back(r);
        after.push(l, r);
        truePeakLinear = std::max(truePeakLinear, std::max(peakL.push(l), peakR.push(r)));
        if (outBlock.size() >= static_cast<size_t>(block) * 2) {
            wav24.write(outBlock.data(), outBlock.size() / 2);
            if (!request.mix16Path.empty()) wav16.write(outBlock.data(), outBlock.size() / 2);
            outBlock.clear();
        }
    };

    size_t read;
    while ((read = std::fread(interleaved.data(), sizeof(float), interleaved.size(), temp)) > 0) {
        if (cancelled()) {
            std::fclose(temp);
            std::remove(tempPath.c_str());
            wav24.close();
            wav16.close();
            return result;
        }
        for (size_t i = 0; i + 1 < read; i += 2) {
            float ol;
            float orr;
            if (limiter.push(interleaved[i] * gain, interleaved[i + 1] * gain, ol, orr)) emit(ol, orr);
        }
        advance(static_cast<int64_t>(read / 2));
    }
    for (int32_t i = 0; i < limiter.latency(); ++i) {
        float ol;
        float orr;
        if (limiter.push(0.0f, 0.0f, ol, orr)) emit(ol, orr);
    }
    if (!outBlock.empty()) {
        wav24.write(outBlock.data(), outBlock.size() / 2);
        if (!request.mix16Path.empty()) wav16.write(outBlock.data(), outBlock.size() / 2);
    }
    std::fclose(temp);
    std::remove(tempPath.c_str());
    result.frames = static_cast<int64_t>(wav24.framesWritten());
    const bool closed = wav24.close() && (request.mix16Path.empty() || wav16.close());

    result.loudnessAfter = after.integrated();
    result.truePeakAfter = 20.0 * std::log10(std::max(truePeakLinear, 1e-9f));
    result.maxReductionDb = limiter.maxReductionDb();

    bool stemsOk = true;
    for (size_t s = 0; s < request.stemIds.size() && s < request.stemPaths.size(); ++s) {
        if (cancelled()) return result;
        const Track *track = nullptr;
        for (auto &t : tracks) {
            if (t->id == request.stemIds[s]) track = t.get();
        }
        if (track == nullptr) continue;
        const float g = track->gain.load(std::memory_order_relaxed);
        const int64_t trackStart = track->startFrame.load(std::memory_order_relaxed);
        std::unique_ptr<TrackFx> stemFx = makeFx(*track);
        WavWriter stem;
        if (!stem.open(request.stemPaths[s], sampleRate, stemFx ? 2 : 1, WavFormat::Pcm24)) {
            stemsOk = false;
            continue;
        }
        if (stemFx) {
            const float *octave = stemFx->needsOctave() ? track->octave.load(std::memory_order_acquire) : nullptr;
            const float *bassShift = nullptr;
            const float *bassSub = nullptr;
            track->layers(*stemFx, bassShift, bassSub);
            preroll(*stemFx, *track, octave, bassShift, bassSub, trackStart);
            std::vector<float> stereo(static_cast<size_t>(block) * 2);
            for (int64_t offset = 0; offset < total; offset += block) {
                const int32_t frames = static_cast<int32_t>(std::min<int64_t>(block, total - offset));
                if (cancelled()) break;
                renderFx(*stemFx, *track, octave, bassShift, bassSub, trackStart, start + offset, frames);
                for (int32_t i = 0; i < frames; ++i) {
                    stereo[static_cast<size_t>(i) * 2] = fxLeft[static_cast<size_t>(i)] * g;
                    stereo[static_cast<size_t>(i) * 2 + 1] = fxRight[static_cast<size_t>(i)] * g;
                }
                stem.write(stereo.data(), static_cast<size_t>(frames));
                advance(frames);
            }
            stemsOk = stem.close() && stemsOk;
            continue;
        }
        const TrackWindow window = TrackWindow::of(*track);
        std::vector<float> buffer(static_cast<size_t>(block));
        for (int64_t offset = 0; offset < total; offset += block) {
            const int32_t frames = static_cast<int32_t>(std::min<int64_t>(block, total - offset));
            if (cancelled()) break;
            for (int32_t i = 0; i < frames; ++i) {
                const int64_t idx = start + offset + i - trackStart;
                buffer[static_cast<size_t>(i)] = (idx >= window.begin && idx < window.end)
                                                 ? track->samples[static_cast<size_t>(idx)] * window.gainAt(idx) * g
                                                 : 0.0f;
            }
            stem.write(buffer.data(), static_cast<size_t>(frames));
            advance(frames);
        }
        stemsOk = stem.close() && stemsOk;
    }

    result.ok = closed && stemsOk && result.frames > 0 && !cancelled();
    return result;
}
