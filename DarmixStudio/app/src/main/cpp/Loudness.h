#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

#include "Dsp.h"

double integratedLoudness(const float *left, const float *right, size_t frames, int32_t sampleRate);

double truePeak(const float *samples, size_t frames);

double truePeakStereo(const float *left, const float *right, size_t frames);

class LoudnessMeter {
public:
    void prepare(int32_t sampleRate);
    void push(float left, float right);
    double integrated() const;

private:
    Biquad mShelfL;
    Biquad mShelfR;
    Biquad mHighPassL;
    Biquad mHighPassR;
    size_t mChunkLength = 4800;
    size_t mChunkCount = 0;
    double mChunkSum = 0.0;
    std::vector<double> mChunks;
};

class TruePeakDetector {
public:
    TruePeakDetector();
    float push(float sample);
    void reset();

private:
    std::vector<float> mHistory;
    size_t mIndex = 0;
};
