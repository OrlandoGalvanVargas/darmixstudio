#pragma once

#include <cstdint>
#include <deque>
#include <utility>
#include <vector>

#include "Loudness.h"

class LookaheadLimiter {
public:
    void prepare(int32_t sampleRate, float ceilingDb, float releaseMs);
    bool push(float left, float right, float &outLeft, float &outRight);
    int32_t latency() const { return mLookahead; }
    float maxReductionDb() const { return mMaxReductionDb; }

private:
    int32_t mLookahead = 72;
    float mCeiling = 0.89f;
    float mRelease = 0.0f;
    TruePeakDetector mDetectorL;
    TruePeakDetector mDetectorR;
    std::vector<float> mDelayL;
    std::vector<float> mDelayR;
    std::vector<float> mAverageWindow;
    std::deque<std::pair<int64_t, float>> mMinimum;
    int64_t mIndex = 0;
    double mAverageSum = 0.0;
    float mGain = 1.0f;
    float mMaxReductionDb = 0.0f;
};
