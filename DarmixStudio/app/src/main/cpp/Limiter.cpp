#include "Limiter.h"

#include <algorithm>
#include <cmath>

void LookaheadLimiter::prepare(int32_t sampleRate, float ceilingDb, float releaseMs) {
    mLookahead = std::max(8, static_cast<int32_t>(0.0015f * static_cast<float>(sampleRate)));
    mCeiling = std::pow(10.0f, (ceilingDb - 0.15f) / 20.0f);
    mRelease = 1.0f - std::exp(-1.0f / (releaseMs * 0.001f * static_cast<float>(sampleRate)));
    mDetectorL.reset();
    mDetectorR.reset();
    mDelayL.assign(static_cast<size_t>(mLookahead) * 2 + 1, 0.0f);
    mDelayR.assign(static_cast<size_t>(mLookahead) * 2 + 1, 0.0f);
    mAverageWindow.assign(static_cast<size_t>(mLookahead), 0.0f);
    mAverageSum = 0.0;
    mMinimum.clear();
    mIndex = 0;
    mGain = 1.0f;
    mMaxReductionDb = 0.0f;
}

bool LookaheadLimiter::push(float left, float right, float &outLeft, float &outRight) {
    const float peak = std::max(mDetectorL.push(left), mDetectorR.push(right));
    const float required = peak > mCeiling ? mCeiling / peak : 1.0f;

    const size_t size = mDelayL.size();
    const size_t slot = static_cast<size_t>(mIndex % static_cast<int64_t>(size));
    mDelayL[slot] = left;
    mDelayR[slot] = right;

    while (!mMinimum.empty() && mMinimum.back().second >= required) mMinimum.pop_back();
    mMinimum.emplace_back(mIndex, required);
    const int64_t target = mIndex - mLookahead;
    while (!mMinimum.empty() && mMinimum.front().first < target) mMinimum.pop_front();
    ++mIndex;
    if (target < 0) return false;

    const float lookaheadMin = mMinimum.front().second;
    const size_t averageSlot = static_cast<size_t>(target % mLookahead);
    mAverageSum += lookaheadMin - mAverageWindow[averageSlot];
    mAverageWindow[averageSlot] = lookaheadMin;
    const int64_t available = std::min<int64_t>(target + 1, mLookahead);
    const float smooth = static_cast<float>(mAverageSum / static_cast<double>(available));

    if (smooth < mGain) {
        mGain = smooth;
    } else {
        mGain = std::min(smooth, mGain + (smooth - mGain) * mRelease);
    }
    const size_t readSlot = static_cast<size_t>(target % static_cast<int64_t>(size));
    outLeft = mDelayL[readSlot] * mGain;
    outRight = mDelayR[readSlot] * mGain;
    mMaxReductionDb = std::min(mMaxReductionDb, 20.0f * std::log10(std::max(mGain, 1e-6f)));
    return true;
}
