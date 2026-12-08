#pragma once

#include <array>
#include <cstdint>
#include <vector>

#include "Dsp.h"

enum ReverbType : int32_t {
    kReverbRoom = 0,
    kReverbPlate = 1,
    kReverbHall = 2
};

class StereoReverb {
public:
    static constexpr int kLines = 8;
    static constexpr int kDiffusers = 4;

    void prepare(int32_t sampleRate);
    void setType(int32_t type);
    int32_t type() const { return mType; }
    void reset();
    void process(float input, float &left, float &right);

private:
    struct DelayLine {
        std::vector<float> buffer;
        size_t write = 0;
        float read(float delay) const;
        void push(float v);
    };

    struct Allpass {
        std::vector<float> buffer;
        size_t index = 0;
        size_t length = 1;
        float gain = 0.6f;
        float process(float x);
    };

    int32_t mSampleRate = 48000;
    int32_t mType = kReverbRoom;
    std::array<DelayLine, kLines> mLines;
    std::array<float, kLines> mLengths{};
    std::array<float, kLines> mFeedback{};
    std::array<float, kLines> mDampState{};
    std::array<float, kLines> mModPhase{};
    float mDamp = 0.3f;
    float mModDepth = 0.0f;
    float mModRate = 0.0f;
    std::array<Allpass, kDiffusers> mDiffusers;
    DelayLine mPreDelay;
    float mPreDelaySamples = 0.0f;
    Biquad mInputHighPass;
    Biquad mInputLowPass;
    float mOutputGain = 0.3f;
};
