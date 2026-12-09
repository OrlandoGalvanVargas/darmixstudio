#pragma once

#include <cstdint>
#include <vector>

#include "Dsp.h"

struct VocalAnalysis {
    double hopSeconds = 0.01;
    std::vector<float> frequency;
    std::vector<float> clarity;
    int32_t key = 0;
    int32_t scale = 1;
};

struct VocalTuning {
    int32_t key = -1;
    int32_t scale = 1;
    float amount = 0.8f;
    float speedMs = 40.0f;

    bool operator==(const VocalTuning &o) const {
        return key == o.key && scale == o.scale && amount == o.amount && speedMs == o.speedMs;
    }
};

enum VocalScale : int32_t {
    kScaleChromatic = 0,
    kScaleMajor = 1,
    kScaleMinor = 2
};

VocalAnalysis analyzeVocal(const std::vector<float> &samples, int32_t sampleRate);

std::vector<float> tuneVocal(const std::vector<float> &samples, int32_t sampleRate, const VocalAnalysis &analysis,
                             const VocalTuning &tuning);

class VocalChain {
public:
    void prepare(int32_t sampleRate);
    void configure(float clarity, float body, float deess, float compression);
    void reset();
    float process(float x);

private:
    int32_t mSampleRate = 48000;
    Biquad mHighPass1;
    Biquad mHighPass2;
    Biquad mBody;
    Biquad mPresence;
    Biquad mAir;
    Biquad mSplitLow1;
    Biquad mSplitLow2;
    Biquad mSplitHigh1;
    Biquad mSplitHigh2;
    float mDeess = 0.4f;
    float mSibilance = 0.0f;
    float mBroad = 0.0f;
    float mSibAttack = 0.0f;
    float mSibRelease = 0.0f;
    float mThresholdDb = -20.0f;
    float mRatio = 3.0f;
    float mMakeupDb = 0.0f;
    float mEnvelopeDb = -120.0f;
    float mGainDb = 0.0f;
    float mAttack = 0.0f;
    float mRelease = 0.0f;
    float mGainAttack = 0.0f;
    float mGainRelease = 0.0f;
};
