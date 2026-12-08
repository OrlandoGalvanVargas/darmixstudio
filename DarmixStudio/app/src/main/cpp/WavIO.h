#pragma once

#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

enum class WavFormat {
    Float32,
    Pcm24,
    Pcm16
};

class WavWriter {
public:
    ~WavWriter();

    bool open(const std::string &path, int32_t sampleRate, int32_t channels = 1, WavFormat format = WavFormat::Float32);
    bool write(const float *interleaved, size_t frames);
    bool close();
    bool isOpen() const { return mFile != nullptr; }
    uint64_t framesWritten() const { return mFrames; }

private:
    bool writeHeader();
    float dither();

    FILE *mFile = nullptr;
    int32_t mSampleRate = 48000;
    int32_t mChannels = 1;
    WavFormat mFormat = WavFormat::Float32;
    uint64_t mFrames = 0;
    uint32_t mRandom = 0x12345678u;
    std::vector<char> mIoBuffer;
    std::vector<uint8_t> mScratch;
};

struct WavData {
    int32_t sampleRate = 0;
    std::vector<float> samples;
};

bool readWavMono(const std::string &path, WavData &out);
