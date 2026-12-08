#pragma once

#include <cstdint>
#include <vector>

struct ExpanderResult {
    bool applied = false;
    float thresholdDb = -120.0f;
    float floorBeforeDb = -120.0f;
    float floorAfterDb = -120.0f;
};

ExpanderResult applyExpander(std::vector<float> &x, int32_t sampleRate, float rangeDb);

struct ActivityRange {
    bool found = false;
    int64_t start = 0;
    int64_t end = 0;
};

ActivityRange detectActivity(const std::vector<float> &x, int32_t sampleRate);
