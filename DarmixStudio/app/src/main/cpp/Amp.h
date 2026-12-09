#pragma once

#include <array>
#include <cstdint>
#include <vector>

#include "Dsp.h"

enum AmpModel : int32_t {
    kAmpOff = 0,
    kAmpTape = 1,
    kAmpTwin = 2,
    kAmpJcm800 = 3,
    kAmpMarkIIC = 4,
    kAmpAc30 = 5,
    kAmpBassman = 6,
    kAmpRandall = 7,
    kAmpJc120 = 8,
    kAmpModelCount = 9
};

enum PedalModel : int32_t {
    kPedalOff = 0,
    kPedalScreamer = 1,
    kPedalFuzz = 2,
    kPedalTreble = 3,
    kPedalSixBand = 4,
    kPedalModelCount = 5
};

struct AmpControls {
    int32_t model = kAmpOff;
    float gain = 0.5f;
    float bass = 0.5f;
    float mid = 0.5f;
    float treble = 0.5f;
    float presence = 0.5f;
    float levelDb = 0.0f;
};

struct PedalControls {
    int32_t model = kPedalOff;
    float drive = 0.5f;
    float tone = 0.5f;
    float level = 0.5f;
};

class ToneStack {
public:
    void design(double sampleRate, const std::array<double, 7> &parts, double treble, double mid, double bass);
    void reset() { mZ.fill(0.0); }
    float process(float x);

private:
    std::array<double, 4> mB{};
    std::array<double, 4> mA{};
    std::array<double, 3> mZ{};
};

class HalfbandResampler {
public:
    static constexpr int kTaps = 31;
    void prepare();
    void reset();
    void up(float x, float &y0, float &y1);
    float down(float x0, float x1);
    static constexpr int latencyBase() { return (kTaps - 1) / 2; }

private:
    std::array<float, kTaps> mCoefficients{};
    std::array<int, kTaps> mActive{};
    int mActiveCount = 0;
    std::array<float, kTaps * 2> mUpHistory{};
    std::array<float, kTaps * 2> mDownHistory{};
    int mUpIndex = 0;
    int mDownIndex = 0;
};

class Oversampler {
public:
    static constexpr int kFactor = 4;
    void prepare();
    void reset();
    void up(float x, std::array<float, kFactor> &out);
    float down(const std::array<float, kFactor> &in);
    static constexpr int latency() { return HalfbandResampler::latencyBase() + HalfbandResampler::latencyBase() / 2; }

private:
    HalfbandResampler mOuter;
    HalfbandResampler mInner;
};

class PedalSim {
public:
    void prepare(int32_t sampleRate);
    void configure(const PedalControls &controls);
    void reset();
    float process(float x);
    int32_t latency() const { return clips() ? Oversampler::latency() : 0; }

private:
    bool clips() const { return mControls.model == kPedalScreamer || mControls.model == kPedalFuzz || mControls.model == kPedalTreble; }
    float processCore(float x);
    int32_t mSampleRate = 48000;
    Oversampler mOversampler;
    PedalControls mControls;
    std::array<Biquad, 6> mFilters;
    int mFilterCount = 0;
    Biquad mClipHp;
    Biquad mTone;
    Biquad mPost;
    float mGain = 1.0f;
    float mOutput = 1.0f;
    float mPrevious = 0.0f;
    float mPrevious2 = 0.0f;
};

class AmpSim {
public:
    void prepare(int32_t sampleRate);
    void configure(const AmpControls &controls);
    void reset();
    float process(float x);
    int32_t latency() const { return mOversampled ? Oversampler::latency() : 0; }

private:
    struct Stage {
        float gain = 1.0f;
        float bias = 0.0f;
        float offset = 0.0f;
        bool hard = false;
        Biquad hp;
        Biquad lp;
        float adaa = 0.0f;
    };

    float runStages(std::array<Stage, 3> &stages, int count, float x);
    float processCore(float x);

    int32_t mSampleRate = 48000;
    AmpControls mControls;
    bool mOversampled = false;
    Oversampler mResampler;
    std::array<Biquad, 4> mPre;
    int mPreCount = 0;
    std::array<Stage, 3> mFirst;
    int mFirstCount = 0;
    std::array<Stage, 3> mSecond;
    int mSecondCount = 0;
    bool mUseStack = false;
    ToneStack mStack;
    std::array<Biquad, 5> mEq;
    int mEqCount = 0;
    float mStackGain = 1.0f;
    float mPower = 1.0f;
    float mPowerAdaa = 0.0f;
    Biquad mPresence;
    std::array<Biquad, 6> mCab;
    int mCabCount = 0;
    float mDcX = 0.0f;
    float mDcY = 0.0f;
    float mCompensation = 1.0f;
    float mLevel = 1.0f;
};
