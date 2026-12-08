#pragma once

#include <cstdint>
#include <vector>

struct DereverbResult {
    bool applied = false;
    float reductionDb = 0.0f;
    float rt60 = 0.0f;
};

DereverbResult dereverberate(std::vector<float> &x, int32_t sampleRate, float amount);
