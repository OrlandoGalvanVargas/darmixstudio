#pragma once

#include <complex>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "Dsp.h"
#include "Loudness.h"
#include "WavIO.h"

struct TempoEstimate {
    double bpm = 0.0;
    double firstBeat = 0.0;
    double confidence = 0.0;
    int32_t beats = 0;
};

TempoEstimate estimateTempo(const std::vector<float> &onset, double framesPerSecond);

struct ImportResult {
    bool ok = false;
    int64_t frames = 0;
    double loudness = -120.0;
    TempoEstimate tempo;
};

class AudioImporter {
public:
    bool begin(const std::string &path, int32_t inputRate, int32_t outputRate);
    bool push(const float *samples, size_t count);
    ImportResult finish();
    void cancel();

private:
    void emit(float value);
    void analyze(float value);

    std::string mPath;
    WavWriter mWriter;
    LoudnessMeter mMeter;
    int32_t mOutputRate = 48000;
    int64_t mUp = 1;
    int64_t mDown = 1;
    int32_t mTaps = 0;
    int32_t mFirst = 0;
    bool mPassthrough = true;
    std::vector<float> mTable;
    std::vector<float> mInput;
    int64_t mInputBase = 0;
    int64_t mInputCount = 0;
    int64_t mOutputIndex = 0;
    std::vector<float> mBlock;
    int64_t mWritten = 0;
    bool mFailed = false;

    std::unique_ptr<Fft> mFft;
    std::vector<float> mWindow;
    std::vector<float> mFrame;
    std::vector<float> mPrevious;
    std::vector<std::complex<float>> mSpectrum;
    int32_t mFrameFill = 0;
    int32_t mHopCounter = 0;
    std::vector<float> mOnset;
};
