#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <vector>

#include "Amp.h"
#include "Bass.h"
#include "Dsp.h"
#include "Guitar.h"
#include "Vocal.h"

enum FxIndex : int32_t {
    kFxGuitar = 0,
    kFxGuitarAmount,
    kFxGate,
    kFxGateDb,
    kFxCompressor,
    kFxCompressorAmount,
    kFxPedal,
    kFxPedalDrive,
    kFxPedalTone,
    kFxPedalLevel,
    kFxAmp,
    kFxAmpGain,
    kFxAmpBass,
    kFxAmpMid,
    kFxAmpTreble,
    kFxAmpPresence,
    kFxAmpLevel,
    kFxMod,
    kFxModRate,
    kFxModDepth,
    kFxModMix,
    kFxDelay,
    kFxDelayMs,
    kFxDelayFeedback,
    kFxDelayMix,
    kFxBassMode,
    kFxBassModel,
    kFxBassSub,
    kFxBassAttack,
    kFxBassPedal,
    kFxBassPedalDrive,
    kFxBassPedalBlend,
    kFxBassAmp,
    kFxBassAmpDrive,
    kFxBassLow,
    kFxBassMid,
    kFxBassHigh,
    kFxBassLevel,
    kFxVoiceMode,
    kFxVoiceType,
    kFxVoiceOctave,
    kFxVoiceSensitivity,
    kFxVoiceDynamics,
    kFxVoiceLevel,
    kFxVoiceBlend,
    kFxVoiceTune,
    kFxVocalMode,
    kFxVocalTune,
    kFxVocalKey,
    kFxVocalScale,
    kFxVocalAmount,
    kFxVocalSpeed,
    kFxVocalClarity,
    kFxVocalBody,
    kFxVocalDeess,
    kFxVocalComp,
    kFxVocalLevel,
    kFxCount
};

enum FxMod : int32_t {
    kModOff = 0,
    kModChorus = 1,
    kModEnsemble = 2,
    kModFlanger = 3,
    kModPhaser = 4,
    kModTremolo = 5,
    kModDouble = 6,
    kModRotary = 7
};

enum FxDelay : int32_t {
    kDelayOff = 0,
    kDelayDigital = 1,
    kDelayTape = 2,
    kDelayPingPong = 3,
    kDelayReverse = 4
};

struct FxSettings {
    std::array<float, kFxCount> v{};
    int32_t asInt(int32_t index) const { return static_cast<int32_t>(v[static_cast<size_t>(index)] + 0.5f); }
    float at(int32_t index) const { return v[static_cast<size_t>(index)]; }
    bool active() const;
};

class FxParams {
public:
    void store(const float *values, int32_t count);
    FxSettings load() const;
    uint32_t version() const { return mVersion.load(std::memory_order_acquire); }

private:
    std::array<std::atomic<float>, kFxCount> mValues{};
    std::atomic<uint32_t> mVersion{0};
};

class TrackFx {
public:
    void prepare(int32_t sampleRate);
    void configure(const FxSettings &settings);
    void reset();
    bool active() const { return mActive; }
    bool needsOctave() const { return mActive && !mBassMode && !mVoiceMode && !mVocalMode && mGuitar.twelve(); }
    bool needsBass() const { return mActive && mBassMode; }
    bool needsVoice() const { return mActive && mVoiceMode; }
    bool needsVocal() const { return mActive && mVocalMode && mVocalTune; }
    int32_t latency() const { return mActive && !mBassMode && !mVoiceMode && !mVocalMode ? (mAmp ? mAmpLeft.latency() : 0) + (mPedal ? mPedalLeft.latency() : 0) : 0; }
    void process(const float *input, const float *octave, const float *layerA, const float *layerB, float *left, float *right,
                 int32_t frames);
    uint32_t appliedVersion = 0xffffffffu;

private:
    struct Smooth {
        float current = 0.0f;
        float target = 0.0f;
        void snap() { current = target; }
        float next(float k) {
            current += (target - current) * k;
            return current;
        }
    };

    struct Line {
        std::vector<float> buffer;
        size_t mask = 0;
        size_t write = 0;
        void allocate(size_t minimum);
        void clear();
        void push(float v) {
            buffer[write] = v;
            write = (write + 1) & mask;
        }
        float tap(double delay) const;
        float at(size_t index) const { return buffer[index & mask]; }
    };

    void gate(float &l, float &r);
    void compress(float &l, float &r);
    void modulate(float &l, float &r);
    void rotary(float &l, float &r, float mix);
    void delay(float &l, float &r);
    float reverseTap(int grain, double length);

    int32_t mSampleRate = 48000;
    float mSmoothK = 0.001f;
    bool mActive = false;
    FxSettings mSettings;

    GuitarModel mGuitar;
    BassChain mBass;
    bool mBassMode = false;
    bool mVoiceMode = false;
    bool mVocalMode = false;
    bool mVocalTune = false;
    VocalChain mVocal;
    Smooth mVocalLevel;
    Smooth mVoiceLevel;
    Smooth mVoiceBlend;

    bool mGate = false;
    float mGateThreshold = 0.001f;
    float mGateEnvelope = 0.0f;
    float mGateGain = 1.0f;
    int32_t mGateHold = 0;
    bool mGateOpen = false;
    float mGateAttack = 0.0f;
    float mGateRelease = 0.0f;
    float mGateEnvRelease = 0.0f;
    float mGateUserThreshold = 0.001f;
    double mGateBlockSum = 0.0;
    int32_t mGateBlockCount = 0;
    int32_t mGateBlockSize = 480;
    float mGateSpanMin = 1.0f;
    int32_t mGateSpanCount = 0;
    std::array<float, 50> mGateMins{};
    size_t mGateMinIndex = 0;

    bool mCompressor = false;
    float mCompThresholdDb = -20.0f;
    float mCompRatio = 3.0f;
    float mCompMakeupDb = 0.0f;
    float mCompEnvelopeDb = -120.0f;
    float mCompGainDb = 0.0f;
    float mCompAttack = 0.0f;
    float mCompRelease = 0.0f;
    float mCompGainAttack = 0.0f;
    float mCompGainRelease = 0.0f;

    PedalSim mPedalLeft;
    PedalSim mPedalRight;
    bool mPedal = false;
    AmpSim mAmpLeft;
    AmpSim mAmpRight;
    bool mAmp = false;

    int32_t mMod = 0;
    double mModRateHz = 1.0;
    float mModDepth = 0.5f;
    Smooth mModMix;
    double mModPhase = 0.0;
    double mModPhase2 = 0.0;
    Line mModLeft;
    Line mModRight;
    float mFlangeFeedbackL = 0.0f;
    float mFlangeFeedbackR = 0.0f;
    std::array<std::array<float, 6>, 2> mPhaserState{};
    std::array<float, 2> mPhaserFeedback{};
    std::array<float, 2> mPhaserCoefficient{};
    uint32_t mPhaserCounter = 0;

    Biquad mRotaryLow;
    Biquad mRotaryLow2;
    Biquad mRotaryHigh;
    Biquad mRotaryHigh2;
    double mHornSpeed = 0.8;
    double mDrumSpeed = 0.7;
    double mHornTarget = 0.8;
    double mDrumTarget = 0.7;
    double mHornAngle = 0.0;
    double mDrumAngle = 0.0;
    Line mHornLine;

    int32_t mDelay = 0;
    double mDelayTarget = 0.0;
    double mDelayCurrent = 0.0;
    Smooth mDelayFeedback;
    Smooth mDelayMix;
    Line mDelayLeft;
    Line mDelayRight;
    std::array<Biquad, 2> mDelayHp;
    std::array<Biquad, 2> mDelayLp;
    double mWowPhase = 0.0;
    double mWowPhase2 = 0.0;
    std::array<size_t, 2> mGrainStart{};
    std::array<double, 2> mGrainAge{};
    double mGrainLength = 0.0;

    int64_t mIdleFrames = 0;
};
