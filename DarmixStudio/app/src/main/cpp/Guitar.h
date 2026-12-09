#pragma once

#include <array>
#include <cstdint>
#include <vector>

#include "Dsp.h"

enum GuitarType : int32_t {
    kGuitarOriginal = 0,
    kGuitarDreadnought = 1,
    kGuitarTwelveAcoustic = 2,
    kGuitarJumbo = 3,
    kGuitarConcert = 4,
    kGuitarRoundShoulder = 5,
    kGuitarAuditorium = 6,
    kGuitarStrat = 7,
    kGuitarTele = 8,
    kGuitarLesPaul = 9,
    kGuitarCasino = 10,
    kGuitarRickenbacker = 11,
    kGuitarFlyingV = 12,
    kGuitarDeanMl = 13,
    kGuitarActive = 14,
    kGuitarCount = 15
};

class GuitarModel {
public:
    void prepare(int32_t sampleRate);
    void configure(int32_t type, float amount);
    void reset();
    float process(float x, float octave, float &right);
    bool twelve() const { return mTwelve; }
    int32_t type() const { return mType; }
    float drive() const { return mType == kGuitarOriginal ? 1.0f : 1.0f + (mDrive - 1.0f) * mAmountTarget; }

private:
    int32_t mSampleRate = 48000;
    int32_t mType = kGuitarOriginal;
    bool mElectric = false;
    bool mTwelve = false;
    float mAmountTarget = 1.0f;
    float mAmount = 1.0f;
    float mSmoothK = 0.001f;
    std::array<Biquad, 10> mEq;
    int mEqCount = 0;
    Biquad mExciterHp1;
    Biquad mExciterHp2;
    Biquad mExciterLp;
    Biquad mClickHp;
    float mClickFast = 0.0f;
    float mClickSlow = 0.0f;
    float mClickAttack = 0.0f;
    float mClickRelease = 0.0f;
    float mClickSlowK = 0.0f;
    float mPeakSlow = 0.0f;
    float mPeakFast = 0.0f;
    float mPeakSlowK = 0.0f;
    float mPeakRelease = 0.0f;
    float mExciter = 0.0f;
    float mOutput = 1.0f;
    float mDrive = 1.0f;
    float mOctaveLevel = 0.0f;
    float mSustain = 0.0f;
    float mSustainEnvelope = 0.0f;
    float mSustainAttack = 0.0f;
    float mSustainRelease = 0.0f;
    Biquad mShiftHp;
    Biquad mShiftLp;
    Biquad mMidHp;
    Biquad mMidLp;
    Biquad mHighHp;
    Biquad mHighLp;
    Biquad mTilt;
    double mMidEnergy = 0.0;
    double mHighEnergy = 0.0;
    float mTiltDb = 0.0f;
    float mTiltApplied = 0.0f;
    float mTiltSlow = 0.0f;
    float mTiltFast = 0.0f;
    float mLevelK = 0.0f;
    float mLevel = 0.0f;
    double mWarmup = 0.0;
    int32_t mTiltCounter = 0;
    void trackTilt(float x);
    std::vector<float> mSpread;
    size_t mSpreadMask = 0;
    size_t mSpreadWrite = 0;
    double mSpreadPhase = 0.0;
    float spreadTap(double delay) const;
};
