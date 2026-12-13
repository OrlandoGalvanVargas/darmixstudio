#include "Pitch.h"

#include <algorithm>
#include <cmath>

#include "Dsp.h"

namespace {
constexpr float kMinFrequency = 50.0f;
constexpr float kMaxFrequency = 1400.0f;
constexpr float kPeakRatio = 0.9f;
constexpr float kMinClarity = 0.6f;
constexpr int kMaxPartials = 14;
constexpr double kReleaseDropDb = 9.0;
constexpr double kMaxInharmonicity = 6e-4;
constexpr double kOutlierCents = 9.0;
constexpr float kQuietDb = -46.0f;
constexpr float kFloorMarginDb = 6.0f;
constexpr float kLockOnsetMs = 300.0f;
constexpr float kLockReleaseSeconds = 0.6f;
constexpr float kLockJumpCents = 80.0f;
constexpr float kCandidateCents = 25.0f;
constexpr int kCandidateReadings = 3;
constexpr float kCandidateMarginDb = 18.0f;
constexpr float kFloorRiseDbPerSecond = 1.0f;
constexpr float kInitialFloorDb = -60.0f;
constexpr float kPartialRelativeFloor = 0.01f;
constexpr double kPartialToleranceCents = 70.0;
constexpr double kPi = 3.14159265358979323846;

}

PitchDetector::PitchDetector(int32_t sampleRate)
    : mSampleRate(sampleRate),
      mCoarseFft(std::make_unique<Fft>(2 * kCoarseWindow)),
      mNsdf(static_cast<size_t>(kCoarseWindow), 0.0f),
      mCentered(static_cast<size_t>(kCoarseWindow), 0.0f),
      mBuffer(static_cast<size_t>(2 * kLongWindow)),
      mMagnitude(static_cast<size_t>(kLongWindow + 1), 0.0f) {}

PitchDetector::~PitchDetector() = default;

float PitchDetector::coarse(const float *x, float &clarity) {
    const int32_t n = kCoarseWindow;
    const int32_t size = 2 * n;
    double mean = 0.0;
    for (int32_t i = 0; i < n; ++i) mean += x[i];
    mean /= n;
    double energy = 0.0;
    std::fill(mBuffer.begin(), mBuffer.begin() + size, std::complex<float>(0.0f, 0.0f));
    for (int32_t i = 0; i < n; ++i) {
        const float v = static_cast<float>(x[i] - mean);
        mCentered[static_cast<size_t>(i)] = v;
        mBuffer[static_cast<size_t>(i)] = {v, 0.0f};
        energy += static_cast<double>(v) * v;
    }
    std::vector<std::complex<float>> work(mBuffer.begin(), mBuffer.begin() + size);
    mCoarseFft->forward(work);
    for (auto &v : work) v = {std::norm(v), 0.0f};
    mCoarseFft->inverse(work);

    const int32_t minLag = std::max(2, static_cast<int32_t>(mSampleRate / kMaxFrequency));
    const int32_t maxLag = std::min(n / 2, static_cast<int32_t>(mSampleRate / kMinFrequency) + 2);
    double m = 2.0 * energy;
    for (int32_t tau = 0; tau <= maxLag + 1; ++tau) {
        if (tau > 0) {
            const float a = mCentered[static_cast<size_t>(tau - 1)];
            const float b = mCentered[static_cast<size_t>(n - tau)];
            m -= static_cast<double>(a) * a + static_cast<double>(b) * b;
        }
        const double r = work[static_cast<size_t>(tau)].real();
        mNsdf[static_cast<size_t>(tau)] = m > 1e-12 ? static_cast<float>(2.0 * r / m) : 0.0f;
    }

    int32_t tau = 1;
    while (tau < maxLag && mNsdf[static_cast<size_t>(tau)] > 0.0f) ++tau;
    std::vector<int32_t> peaks;
    while (tau < maxLag) {
        while (tau < maxLag && mNsdf[static_cast<size_t>(tau)] <= 0.0f) ++tau;
        int32_t best = -1;
        while (tau < maxLag && mNsdf[static_cast<size_t>(tau)] > 0.0f) {
            if (tau >= minLag && (best < 0 || mNsdf[static_cast<size_t>(tau)] > mNsdf[static_cast<size_t>(best)])) best = tau;
            ++tau;
        }
        if (best > 0) peaks.push_back(best);
    }
    clarity = 0.0f;
    if (peaks.empty()) return 0.0f;
    float highest = 0.0f;
    for (int32_t p : peaks) highest = std::max(highest, mNsdf[static_cast<size_t>(p)]);
    int32_t chosen = -1;
    for (int32_t p : peaks) {
        if (mNsdf[static_cast<size_t>(p)] >= kPeakRatio * highest) {
            chosen = p;
            break;
        }
    }
    if (chosen <= 0 || chosen + 1 > maxLag + 1) return 0.0f;
    const float a = mNsdf[static_cast<size_t>(chosen - 1)];
    const float b = mNsdf[static_cast<size_t>(chosen)];
    const float c = mNsdf[static_cast<size_t>(chosen + 1)];
    const float denom = a - 2.0f * b + c;
    const float shift = std::fabs(denom) > 1e-9f ? 0.5f * (a - c) / denom : 0.0f;
    clarity = b;
    const float period = static_cast<float>(chosen) + std::clamp(shift, -1.0f, 1.0f);
    return period > 0.0f ? static_cast<float>(mSampleRate) / period : 0.0f;
}

int32_t PitchDetector::samplesSinceOnset(const float *samples, int32_t count) const {
    const int32_t block = 512;
    const int32_t span = std::min(count, kLongWindow);
    const int32_t blocks = span / block;
    if (blocks < 4) return span;
    std::vector<double> level(static_cast<size_t>(blocks));
    const float *x = samples + (count - blocks * block);
    for (int32_t b = 0; b < blocks; ++b) {
        double e = 0.0;
        for (int32_t i = 0; i < block; ++i) {
            const float v = x[b * block + i];
            e += static_cast<double>(v) * v;
        }
        level[static_cast<size_t>(b)] = 10.0 * std::log10(e / block + 1e-20);
    }
    for (int32_t b = blocks - 1; b >= 2; --b) {
        const double before = 0.5 * (level[static_cast<size_t>(b - 1)] + level[static_cast<size_t>(b - 2)]);
        if (level[static_cast<size_t>(b)] - before > 6.0 && level[static_cast<size_t>(b)] > -60.0) {
            return (blocks - b) * block;
        }
    }
    return span;
}

const Fft &PitchDetector::fftFor(int32_t size) {
    auto it = mFfts.find(size);
    if (it == mFfts.end()) it = mFfts.emplace(size, std::make_unique<Fft>(size)).first;
    return *it->second;
}

float PitchDetector::refine(const float *samples, int32_t count, float estimate, float levelDb, bool &precise) {
    precise = false;
    const int32_t maximum = estimate < 160.0f && levelDb < kQuietDb ? kLongWindow : kShortWindow;
    const int32_t sinceOnset = samplesSinceOnset(samples, count) - 1024;
    const int32_t n = std::min({maximum, count, std::max(kMinRefineWindow, sinceOnset)});
    if (n < kMinRefineWindow) return estimate;
    int32_t size = 1;
    while (size < 2 * n) size <<= 1;
    const float *x = samples + (count - n);
    double mean = 0.0;
    for (int32_t i = 0; i < n; ++i) mean += x[i];
    mean /= n;
    std::vector<std::complex<float>> work(static_cast<size_t>(size), {0.0f, 0.0f});
    for (int32_t i = 0; i < n; ++i) {
        const float w = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));
        work[static_cast<size_t>(i)] = {static_cast<float>(x[i] - mean) * w, 0.0f};
    }
    fftFor(size).forward(work);
    const int32_t bins = size / 2;
    if (mMagnitude.size() < static_cast<size_t>(bins + 1)) mMagnitude.resize(static_cast<size_t>(bins + 1));
    for (int32_t k = 0; k <= bins; ++k) mMagnitude[static_cast<size_t>(k)] = std::abs(work[static_cast<size_t>(k)]) + 1e-12f;
    const double binHz = static_cast<double>(mSampleRate) / size;

    std::vector<float> sorted(mMagnitude.begin() + 1, mMagnitude.begin() + std::min(bins, static_cast<int32_t>(5000.0 / binHz)));
    std::nth_element(sorted.begin(), sorted.begin() + static_cast<std::ptrdiff_t>(sorted.size() / 2), sorted.end());
    const float floor = sorted[sorted.size() / 2];

    std::vector<double> estimates;
    std::vector<int> harmonics;
    std::vector<float> strengths;
    const double ratio = std::pow(2.0, kPartialToleranceCents / 1200.0);
    for (int h = 1; h <= kMaxPartials; ++h) {
        const double expected = estimate * h;
        if (expected > std::min(5000.0, mSampleRate / 2.2)) break;
        const int32_t lo = std::max(2, static_cast<int32_t>(std::floor(expected / ratio / binHz)));
        const int32_t hi = std::min(bins - 2, static_cast<int32_t>(std::ceil(expected * ratio / binHz)));
        if (hi < lo) continue;
        int32_t peak = -1;
        for (int32_t k = lo; k <= hi; ++k) {
            const float m = mMagnitude[static_cast<size_t>(k)];
            if (m >= mMagnitude[static_cast<size_t>(k - 1)] && m >= mMagnitude[static_cast<size_t>(k + 1)] &&
                (peak < 0 || m > mMagnitude[static_cast<size_t>(peak)])) {
                peak = k;
            }
        }
        if (peak < 0) continue;
        const float magnitude = mMagnitude[static_cast<size_t>(peak)];
        if (magnitude < floor * 10.0f) continue;
        const double a = std::log(mMagnitude[static_cast<size_t>(peak - 1)]);
        const double b = std::log(magnitude);
        const double c = std::log(mMagnitude[static_cast<size_t>(peak + 1)]);
        const double denom = a - 2.0 * b + c;
        const double shift = std::fabs(denom) > 1e-12 ? 0.5 * (a - c) / denom : 0.0;
        const double frequency = (peak + std::clamp(shift, -1.0, 1.0)) * binHz;
        estimates.push_back(frequency / h);
        harmonics.push_back(h);
        strengths.push_back(magnitude);
    }
    if (estimates.empty()) return estimate;
    const float strongest = *std::max_element(strengths.begin(), strengths.end());
    std::vector<double> hs;
    std::vector<double> ys;
    std::vector<double> ws;
    for (size_t i = 0; i < estimates.size(); ++i) {
        if (strengths[i] < strongest * kPartialRelativeFloor) continue;
        const double h = static_cast<double>(harmonics[i]);
        hs.push_back(h);
        ys.push_back(estimates[i]);
        ws.push_back(h * h * std::sqrt(static_cast<double>(strengths[i] / strongest)));
    }
    if (ys.empty()) return estimate;
    precise = ys.size() >= 3;
    std::vector<bool> used(ys.size(), true);
    double f0 = 0.0;
    double slope = 0.0;
    for (int pass = 0; pass < 3; ++pass) {
        double sw = 0.0, sx = 0.0, sy = 0.0, sxx = 0.0, sxy = 0.0;
        int points = 0;
        double lowest = 1e9, highest = 0.0;
        for (size_t i = 0; i < ys.size(); ++i) {
            if (!used[i]) continue;
            const double x = hs[i] * hs[i];
            sw += ws[i];
            sx += ws[i] * x;
            sy += ws[i] * ys[i];
            sxx += ws[i] * x * x;
            sxy += ws[i] * x * ys[i];
            lowest = std::min(lowest, hs[i]);
            highest = std::max(highest, hs[i]);
            ++points;
        }
        if (points == 0 || sw <= 0.0) return estimate;
        const double det = sw * sxx - sx * sx;
        slope = 0.0;
        f0 = sy / sw;
        if (points >= 3 && highest - lowest >= 2.0 && det > 1e-12) {
            const double b = (sw * sxy - sx * sy) / det;
            const double a = (sy - b * sx) / sw;
            if (b > 0.0 && a > 0.0 && b / a <= kMaxInharmonicity * 0.5) {
                f0 = a;
                slope = b;
            }
        }
        bool changed = false;
        for (size_t i = 0; i < ys.size(); ++i) {
            const double model = f0 + slope * hs[i] * hs[i];
            const bool keep = std::fabs(1200.0 * std::log2(ys[i] / model)) <= kOutlierCents;
            if (keep != used[i]) {
                used[i] = keep;
                changed = true;
            }
        }
        if (!changed) break;
    }
    return static_cast<float>(f0);
}

void PitchDetector::trackFloor(float levelDb, uint64_t position) {
    if (!mFloorReady || position < mFloorPosition) {
        mFloorDb = std::min(levelDb, kInitialFloorDb);
        mFloorReady = true;
        mFloorPosition = position;
        return;
    }
    const float seconds = std::min(1.0f, static_cast<float>(position - mFloorPosition) / static_cast<float>(mSampleRate));
    mFloorPosition = position;
    if (levelDb < mFloorDb) {
        mFloorDb = levelDb;
    } else {
        mFloorDb = std::min(levelDb, mFloorDb + kFloorRiseDbPerSecond * seconds);
    }
}

PitchReading PitchDetector::detect(const float *samples, int32_t count, uint64_t position) {
    PitchReading reading;
    if (count < kCoarseWindow || mSampleRate <= 0) return reading;
    const float *x = samples + (count - kCoarseWindow);
    double energy = 0.0;
    for (int32_t i = 0; i < kCoarseWindow; ++i) energy += static_cast<double>(x[i]) * x[i];
    reading.levelDb = static_cast<float>(10.0 * std::log10(energy / kCoarseWindow + 1e-20));
    trackFloor(reading.levelDb, position);
    if (reading.levelDb < -70.0f || reading.levelDb < mFloorDb + kFloorMarginDb) return reading;
    auto blockLevel = [&](int32_t from, int32_t length) {
        double e = 0.0;
        for (int32_t i = 0; i < length; ++i) e += static_cast<double>(x[from + i]) * x[from + i];
        return 10.0 * std::log10(e / length + 1e-20);
    };
    const double recent = blockLevel(kCoarseWindow - 2048, 2048);
    const double earlier = blockLevel(kCoarseWindow - 8192, 2048);
    if (earlier - recent > kReleaseDropDb) return reading;

    std::vector<float> filtered(x, x + kCoarseWindow);
    Biquad first;
    Biquad second;
    first.set(BiquadDesign::lowPass(mSampleRate, 1800.0, 0.707));
    second.set(BiquadDesign::lowPass(mSampleRate, 1800.0, 0.707));
    for (float &v : filtered) v = second.process(first.process(v));
    float clarity = 0.0f;
    const float estimate = coarse(filtered.data(), clarity);
    reading.clarity = clarity;
    if (estimate < kMinFrequency || estimate > kMaxFrequency || clarity < kMinClarity) return reading;
    bool precise = false;
    const float refined = refine(samples, count, estimate, reading.levelDb, precise);
    reading.precise = precise;
    if (!std::isfinite(refined) || std::fabs(1200.0f * std::log2(refined / estimate)) > 50.0f) {
        reading.frequency = estimate;
    } else {
        reading.frequency = refined;
    }
    reading.onsetAgeMs = static_cast<float>(samplesSinceOnset(samples, count)) * 1000.0f / static_cast<float>(mSampleRate);
    const bool fresh = mLockHz <= 0.0f || reading.onsetAgeMs < kLockOnsetMs ||
                       position - mLockPosition > static_cast<uint64_t>(kLockReleaseSeconds * static_cast<float>(mSampleRate));
    if (!fresh && std::fabs(1200.0f * std::log2(reading.frequency / mLockHz)) > kLockJumpCents) {
        const bool same = mCandidateHz > 0.0f && std::fabs(1200.0f * std::log2(reading.frequency / mCandidateHz)) <= kCandidateCents;
        mCandidateCount = same ? mCandidateCount + 1 : 1;
        mCandidateHz = reading.frequency;
        if (mCandidateCount < kCandidateReadings || reading.levelDb < mFloorDb + kCandidateMarginDb) return reading;
    }
    mCandidateHz = 0.0f;
    mCandidateCount = 0;
    mLockHz = reading.frequency;
    mLockPosition = position;
    reading.valid = true;
    return reading;
}
