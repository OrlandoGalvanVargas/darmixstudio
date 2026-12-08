#pragma once

#include <cstdint>
#include <string>

struct PunchResult {
    bool ok = false;
    int64_t startFrame = 0;
    int64_t lengthFrames = 0;
};

PunchResult punchComposite(const std::string &basePath, int64_t baseStart, const std::string &insertPath, int64_t insertStart,
                           int64_t from, int64_t to, int64_t fadeFrames, const std::string &outPath);
