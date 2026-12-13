#pragma once

#include <complex>
#include <cstdint>
#include <map>
#include <memory>
#include <vector>

class Fft;

struct PitchReading {
    bool valid = false;
    float frequency = 0.0f;
    float clarity = 0.0f;
    float levelDb = -120.0f;
    float onsetAgeMs = 0.0f;
    bool precise = false;
};

class PitchDetector {
public:
    explicit PitchDetector(int32_t sampleRate);
    ~PitchDetector();

    static constexpr int32_t kCoarseWindow = 8192;
    static constexpr int32_t kLongWindow = 16384;
    static constexpr int32_t kShortWindow = 8192;
    static constexpr int32_t kMinRefineWindow = 4096;

    PitchReading detect(const float *samples, int32_t count, uint64_t position);

private:
    float coarse(const float *x, float &clarity);
    float refine(const float *samples, int32_t count, float estimate, float levelDb, bool &precise);
    int32_t samplesSinceOnset(const float *samples, int32_t count) const;
    const Fft &fftFor(int32_t size);
    void trackFloor(float levelDb, uint64_t position);

    int32_t mSampleRate;
    std::unique_ptr<Fft> mCoarseFft;
    std::map<int32_t, std::unique_ptr<Fft>> mFfts;
    std::vector<float> mNsdf;
    std::vector<float> mCentered;
    std::vector<std::complex<float>> mBuffer;
    std::vector<float> mMagnitude;
    float mFloorDb = -120.0f;
    bool mFloorReady = false;
    uint64_t mFloorPosition = 0;
    float mLockHz = 0.0f;
    uint64_t mLockPosition = 0;
    float mCandidateHz = 0.0f;
    int mCandidateCount = 0;
};
