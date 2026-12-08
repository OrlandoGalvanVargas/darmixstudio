#pragma once

#include <cstdint>
#include <vector>

namespace MatchEq {

constexpr int kGridPoints = 61;

float gridFrequency(int index);

struct Profile {
    bool valid = false;
    std::vector<float> signalDb;
    std::vector<float> noiseDb;
};

Profile analyze(const float *samples, size_t count, int32_t sampleRate);

std::vector<float> studioTarget();

struct Result {
    bool applied = false;
    float maxBoostDb = 0.0f;
    float maxCutDb = 0.0f;
};

Result apply(std::vector<float> &x, int32_t sampleRate, const std::vector<float> &targetDb, float amount,
             float highPassHz);

}
