#pragma once

#include <array>
#include <cstdint>
#include <vector>

#include "Dsp.h"

enum BassModelType : int32_t {
    kBassPrecision = 0,
    kBassJazz = 1,
    kBassHofner = 2,
    kBassRickenbacker = 3,
    kBassSix = 4,
    kBassActive = 5,
    kBassUpright = 6,
    kBassAcoustic = 7,
    kBassModelCount = 8
};

enum BassPedalType : int32_t {
    kBassPedalOff = 0,
    kBassPedalOverdrive = 1,
    kBassPedalFuzz = 2,
    kBassPedalMuff = 3,
    kBassPedalCount = 4
};

enum BassAmpType : int32_t {
    kBassAmpDirect = 0,
    kBassAmpTube = 1,
    kBassAmpSvt = 2,
    kBassAmpCount = 3
};

struct BassSource {
    std::vector<float> shifted;
    std::vector<float> sub;
};

BassSource renderBassSource(const std::vector<float> &input, int32_t sampleRate);

struct BassControls {
    int32_t model = kBassPrecision;
    float sub = 0.4f;
    float attack = 0.3f;
    int32_t pedal = kBassPedalOff;
    float pedalDrive = 0.5f;
    float pedalBlend = 0.5f;
    int32_t amp = kBassAmpDirect;
    float ampDrive = 0.3f;
    float bass = 0.5f;
    float mid = 0.5f;
    float treble = 0.5f;
    float levelDb = 0.0f;
};

class BassChain {
public:
    void prepare(int32_t sampleRate);
    void configure(const BassControls &controls);
    void reset();
    float process(float shifted, float sub, float original);

private:
    int32_t mSampleRate = 48000;
    BassControls mControls;
    std::array<Biquad, 8> mModel;
    int mModelCount = 0;
    float mDecayShape = 0.0f;
    float mEnvelope = 0.0f;
    float mPeak = 0.0f;
    float mEnvAttack = 0.0f;
    float mEnvRelease = 0.0f;
    float mPeakRelease = 0.0f;
    float mModelTrim = 1.0f;
    float mSubGain = 0.0f;
    Biquad mClickHp1;
    Biquad mClickHp2;
    Biquad mGrainHp1;
    Biquad mGrainHp2;
    float mGrainEnv = 0.0f;
    float mGrainEnvK = 0.0f;
    float mBright = 0.0f;
    float mRing = 0.0f;
    float mRingDecay = 0.99995f;
    float mFast = 0.0f;
    float mSlow = 0.0f;
    float mFastK = 0.0f;
    float mSlowK = 0.0f;
    float mClickGain = 0.0f;
    float mClickHpGain = 1.0f;
    float mClickDecay = 0.9995f;
    Biquad mPedalHp;
    Biquad mPedalLp;
    Biquad mPedalMid;
    float mPedalGain = 1.0f;
    float mPedalOut = 1.0f;
    float mPedalPrev1 = 0.0f;
    float mPedalPrev2 = 0.0f;
    std::array<Biquad, 3> mAmpEq;
    std::array<Biquad, 5> mCab;
    int mCabCount = 0;
    float mAmpGain = 1.0f;
    float mAmpComp = 1.0f;
    float mAmpPrev = 0.0f;
    float mLevel = 1.0f;
};
