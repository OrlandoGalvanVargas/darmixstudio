#include "Loudness.h"

#include <algorithm>
#include <array>
#include <cmath>

#include "Dsp.h"

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr int kPhases = 4;
constexpr int kTapsPerPhase = 12;
constexpr int kTotalTaps = kPhases * kTapsPerPhase;

BiquadCoefficients kWeightingShelf(double sampleRate) {
    const double gain = 3.999843853973347;
    const double q = 0.7071752369554196;
    const double fc = 1681.974450955533;
    const double k = std::tan(kPi * fc / sampleRate);
    const double vh = std::pow(10.0, gain / 20.0);
    const double vb = std::pow(vh, 0.4996667741545416);
    const double a0 = 1.0 + k / q + k * k;
    BiquadCoefficients c;
    c.b0 = (vh + vb * k / q + k * k) / a0;
    c.b1 = 2.0 * (k * k - vh) / a0;
    c.b2 = (vh - vb * k / q + k * k) / a0;
    c.a1 = 2.0 * (k * k - 1.0) / a0;
    c.a2 = (1.0 - k / q + k * k) / a0;
    return c;
}

BiquadCoefficients kWeightingHighPass(double sampleRate) {
    const double q = 0.5003270373238773;
    const double fc = 38.13547087602444;
    const double k = std::tan(kPi * fc / sampleRate);
    const double a0 = 1.0 + k / q + k * k;
    BiquadCoefficients c;
    c.b0 = 1.0;
    c.b1 = -2.0;
    c.b2 = 1.0;
    c.a1 = 2.0 * (k * k - 1.0) / a0;
    c.a2 = (1.0 - k / q + k * k) / a0;
    return c;
}

void weighted(const float *in, size_t frames, int32_t sampleRate, std::vector<double> &squares) {
    Biquad shelf;
    Biquad highPass;
    shelf.set(kWeightingShelf(sampleRate));
    highPass.set(kWeightingHighPass(sampleRate));
    for (size_t i = 0; i < frames; ++i) {
        const double y = highPass.process(shelf.process(in[i]));
        squares[i] += y * y;
    }
}

const std::array<std::array<float, kTapsPerPhase>, kPhases> &interpolationTable() {
    static const auto table = [] {
        std::array<std::array<float, kTapsPerPhase>, kPhases> t{};
        const double center = (kTotalTaps - 1) / 2.0;
        for (int n = 0; n < kTotalTaps; ++n) {
            const double x = (n - center) / kPhases;
            const double sinc = std::fabs(x) < 1e-12 ? 1.0 : std::sin(kPi * x) / (kPi * x);
            const double window = 0.42 - 0.5 * std::cos(2.0 * kPi * (n + 0.5) / kTotalTaps) +
                                  0.08 * std::cos(4.0 * kPi * (n + 0.5) / kTotalTaps);
            t[static_cast<size_t>(n % kPhases)][static_cast<size_t>(n / kPhases)] = static_cast<float>(sinc * window);
        }
        for (auto &phase : t) {
            double sum = 0.0;
            for (float v : phase) sum += v;
            for (float &v : phase) v = static_cast<float>(v / sum);
        }
        return t;
    }();
    return table;
}

}

double integratedLoudness(const float *left, const float *right, size_t frames, int32_t sampleRate) {
    if (frames == 0 || sampleRate <= 0) return -120.0;
    std::vector<double> squares(frames, 0.0);
    weighted(left, frames, sampleRate, squares);
    if (right != nullptr) weighted(right, frames, sampleRate, squares);

    const size_t block = static_cast<size_t>(0.4 * sampleRate);
    const size_t step = static_cast<size_t>(0.1 * sampleRate);
    std::vector<double> powers;
    if (frames < block) {
        double sum = 0.0;
        for (double v : squares) sum += v;
        powers.push_back(sum / static_cast<double>(frames));
    } else {
        std::vector<double> prefix(frames + 1, 0.0);
        for (size_t i = 0; i < frames; ++i) prefix[i + 1] = prefix[i] + squares[i];
        for (size_t start = 0; start + block <= frames; start += step) {
            powers.push_back((prefix[start + block] - prefix[start]) / static_cast<double>(block));
        }
    }

    auto loudnessOf = [](double power) { return -0.691 + 10.0 * std::log10(std::max(power, 1e-20)); };
    double sum = 0.0;
    size_t count = 0;
    for (double p : powers) {
        if (loudnessOf(p) > -70.0) {
            sum += p;
            ++count;
        }
    }
    if (count == 0) return -120.0;
    const double relativeGate = loudnessOf(sum / static_cast<double>(count)) - 10.0;
    sum = 0.0;
    count = 0;
    for (double p : powers) {
        const double l = loudnessOf(p);
        if (l > -70.0 && l > relativeGate) {
            sum += p;
            ++count;
        }
    }
    if (count == 0) return -120.0;
    return loudnessOf(sum / static_cast<double>(count));
}

void LoudnessMeter::prepare(int32_t sampleRate) {
    mShelfL.set(kWeightingShelf(sampleRate));
    mShelfR.set(kWeightingShelf(sampleRate));
    mHighPassL.set(kWeightingHighPass(sampleRate));
    mHighPassR.set(kWeightingHighPass(sampleRate));
    mShelfL.reset();
    mShelfR.reset();
    mHighPassL.reset();
    mHighPassR.reset();
    mChunkLength = static_cast<size_t>(std::max(1, sampleRate / 10));
    mChunkCount = 0;
    mChunkSum = 0.0;
    mChunks.clear();
}

void LoudnessMeter::push(float left, float right) {
    const double l = mHighPassL.process(mShelfL.process(left));
    const double r = mHighPassR.process(mShelfR.process(right));
    mChunkSum += l * l + r * r;
    if (++mChunkCount == mChunkLength) {
        mChunks.push_back(mChunkSum / static_cast<double>(mChunkLength));
        mChunkSum = 0.0;
        mChunkCount = 0;
    }
}

double LoudnessMeter::integrated() const {
    std::vector<double> powers;
    if (mChunks.size() < 4) {
        double sum = 0.0;
        for (double c : mChunks) sum += c;
        if (mChunks.empty()) return -120.0;
        powers.push_back(sum / static_cast<double>(mChunks.size()));
    } else {
        for (size_t i = 0; i + 4 <= mChunks.size(); ++i) {
            powers.push_back((mChunks[i] + mChunks[i + 1] + mChunks[i + 2] + mChunks[i + 3]) / 4.0);
        }
    }
    auto loudnessOf = [](double power) { return -0.691 + 10.0 * std::log10(std::max(power, 1e-20)); };
    double sum = 0.0;
    size_t count = 0;
    for (double p : powers) {
        if (loudnessOf(p) > -70.0) {
            sum += p;
            ++count;
        }
    }
    if (count == 0) return -120.0;
    const double gate = loudnessOf(sum / static_cast<double>(count)) - 10.0;
    sum = 0.0;
    count = 0;
    for (double p : powers) {
        const double l = loudnessOf(p);
        if (l > -70.0 && l > gate) {
            sum += p;
            ++count;
        }
    }
    return count == 0 ? -120.0 : loudnessOf(sum / static_cast<double>(count));
}

TruePeakDetector::TruePeakDetector() : mHistory(kTapsPerPhase, 0.0f) {}

void TruePeakDetector::reset() {
    std::fill(mHistory.begin(), mHistory.end(), 0.0f);
    mIndex = 0;
}

float TruePeakDetector::push(float sample) {
    mHistory[mIndex] = sample;
    const auto &table = interpolationTable();
    float peak = 0.0f;
    for (int phase = 0; phase < kPhases; ++phase) {
        float acc = 0.0f;
        size_t idx = mIndex;
        for (int tap = 0; tap < kTapsPerPhase; ++tap) {
            acc += table[static_cast<size_t>(phase)][static_cast<size_t>(tap)] * mHistory[idx];
            idx = idx == 0 ? mHistory.size() - 1 : idx - 1;
        }
        peak = std::max(peak, std::fabs(acc));
    }
    mIndex = (mIndex + 1) % mHistory.size();
    return std::max(peak, std::fabs(sample));
}

double truePeak(const float *samples, size_t frames) {
    TruePeakDetector detector;
    float peak = 0.0f;
    for (size_t i = 0; i < frames; ++i) peak = std::max(peak, detector.push(samples[i]));
    for (int i = 0; i < kTapsPerPhase; ++i) peak = std::max(peak, detector.push(0.0f));
    return 20.0 * std::log10(std::max(static_cast<double>(peak), 1e-9));
}

double truePeakStereo(const float *left, const float *right, size_t frames) {
    return std::max(truePeak(left, frames), truePeak(right, frames));
}
