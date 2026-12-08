#pragma once

#include <cstdint>
#include <vector>

struct ProcessingParams {
    int32_t sampleRate = 48000;
    float highPassHz = 70.0f;
    bool noiseReduction = true;
    float noiseAmountDb = 18.0f;
    float noiseSensitivityDb = 4.0f;
    float eqLowDb = 0.0f;
    float eqMudDb = -3.0f;
    float eqBoxDb = -2.0f;
    float eqAttackDb = 1.5f;
    float eqAirDb = 2.0f;
    float compression = 0.3f;
    bool normalize = true;
    float targetLufs = -20.0f;
    float ceilingDbtp = -1.0f;
    int64_t prerollFrames = 0;
    int32_t estimator = -1;
    float matchAmount = 0.0f;
    std::vector<float> matchTarget;
    float dereverbAmount = 0.0f;
    float silenceRangeDb = 0.0f;
};

struct ProcessingStats {
    bool ok = false;
    float noiseBeforeDb = -120.0f;
    float noiseAfterDb = -120.0f;
    float peakDb = -120.0f;
    float gainDb = 0.0f;
    bool profileFromPreroll = false;
    float loudnessLufs = -120.0f;
    bool adaptiveNoise = false;
    bool matchApplied = false;
    float matchBoostDb = 0.0f;
    float matchCutDb = 0.0f;
    float dereverbDb = 0.0f;
};

ProcessingStats processTrack(const std::vector<float> &input, std::vector<float> &output, const ProcessingParams &params);
