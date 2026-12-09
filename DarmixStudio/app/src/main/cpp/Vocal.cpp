#include "Vocal.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <complex>

#include "Instrument.h"

namespace {

constexpr int32_t kAnalysisRate = 16000;
constexpr int32_t kWindow = 768;
constexpr int32_t kHop = 160;
constexpr int32_t kFftSize = 2048;
constexpr double kMinFrequency = 70.0;
constexpr double kMaxFrequency = 1100.0;

constexpr std::array<double, 12> kMajorProfile = {6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88};
constexpr std::array<double, 12> kMinorProfile = {6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17};

double toMidi(double frequency) { return 69.0 + 12.0 * std::log2(frequency / 440.0); }

double correlation(const std::array<double, 12> &a, const std::array<double, 12> &b) {
    double ma = 0.0;
    double mb = 0.0;
    for (int i = 0; i < 12; ++i) {
        ma += a[static_cast<size_t>(i)];
        mb += b[static_cast<size_t>(i)];
    }
    ma /= 12.0;
    mb /= 12.0;
    double num = 0.0;
    double da = 0.0;
    double db = 0.0;
    for (int i = 0; i < 12; ++i) {
        const double x = a[static_cast<size_t>(i)] - ma;
        const double y = b[static_cast<size_t>(i)] - mb;
        num += x * y;
        da += x * x;
        db += y * y;
    }
    return da > 0.0 && db > 0.0 ? num / std::sqrt(da * db) : 0.0;
}

std::array<bool, 12> allowedNotes(int32_t key, int32_t scale) {
    std::array<bool, 12> allowed{};
    if (scale == kScaleChromatic) {
        allowed.fill(true);
        return allowed;
    }
    static const int32_t major[] = {0, 2, 4, 5, 7, 9, 11};
    static const int32_t minor[] = {0, 2, 3, 5, 7, 8, 10};
    const int32_t *steps = scale == kScaleMinor ? minor : major;
    for (int i = 0; i < 7; ++i) allowed[static_cast<size_t>((key + steps[i]) % 12)] = true;
    return allowed;
}

double nearestAllowed(double midi, const std::array<bool, 12> &allowed) {
    const int32_t center = static_cast<int32_t>(std::lround(midi));
    double best = center;
    double distance = 1e9;
    for (int32_t candidate = center - 2; candidate <= center + 2; ++candidate) {
        const int32_t pc = ((candidate % 12) + 12) % 12;
        if (!allowed[static_cast<size_t>(pc)]) continue;
        const double d = std::fabs(midi - candidate);
        if (d < distance) {
            distance = d;
            best = candidate;
        }
    }
    return best;
}

float readLinear(const std::vector<float> &x, double index) {
    if (index < 0.0) return 0.0f;
    const auto i = static_cast<size_t>(index);
    if (i + 1 >= x.size()) return i < x.size() ? x[i] : 0.0f;
    const float frac = static_cast<float>(index - static_cast<double>(i));
    return x[i] + (x[i + 1] - x[i]) * frac;
}

}

VocalAnalysis analyzeVocal(const std::vector<float> &samples, int32_t sampleRate) {
    VocalAnalysis result;
    result.hopSeconds = static_cast<double>(kHop) / kAnalysisRate;
    const std::vector<float> x = resampleTo(samples, sampleRate, kAnalysisRate);
    const int32_t length = static_cast<int32_t>(x.size());
    const int32_t frames = length / kHop + 1;
    result.frequency.assign(static_cast<size_t>(frames), 0.0f);
    result.clarity.assign(static_cast<size_t>(frames), 0.0f);
    if (length < kWindow * 2) return result;

    std::vector<float> rms(static_cast<size_t>(frames), 0.0f);
    float peakRms = 0.0f;
    for (int32_t f = 0; f < frames; ++f) {
        const int32_t start = f * kHop - kWindow / 2;
        double e = 0.0;
        for (int32_t i = 0; i < kWindow; ++i) {
            const int32_t idx = start + i;
            if (idx < 0 || idx >= length) continue;
            e += static_cast<double>(x[static_cast<size_t>(idx)]) * x[static_cast<size_t>(idx)];
        }
        rms[static_cast<size_t>(f)] = static_cast<float>(std::sqrt(e / kWindow));
        peakRms = std::max(peakRms, rms[static_cast<size_t>(f)]);
    }
    const float gate = std::max(1e-4f, peakRms * 0.0056f);

    Fft fft(kFftSize);
    std::vector<std::complex<float>> buffer(kFftSize);
    std::vector<float> segment(kWindow);
    std::vector<double> nsdf(kWindow);
    const int32_t minLag = static_cast<int32_t>(std::floor(kAnalysisRate / kMaxFrequency));
    const int32_t maxLag = std::min(kWindow - 2, static_cast<int32_t>(std::ceil(kAnalysisRate / kMinFrequency)));
    for (int32_t f = 0; f < frames; ++f) {
        if (rms[static_cast<size_t>(f)] < gate) continue;
        const int32_t start = f * kHop - kWindow / 2;
        for (int32_t i = 0; i < kWindow; ++i) {
            const int32_t idx = start + i;
            segment[static_cast<size_t>(i)] = idx >= 0 && idx < length ? x[static_cast<size_t>(idx)] : 0.0f;
        }
        std::fill(buffer.begin(), buffer.end(), std::complex<float>(0.0f, 0.0f));
        for (int32_t i = 0; i < kWindow; ++i) buffer[static_cast<size_t>(i)] = {segment[static_cast<size_t>(i)], 0.0f};
        fft.forward(buffer);
        for (auto &v : buffer) v = {std::norm(v), 0.0f};
        fft.inverse(buffer);
        double m = 0.0;
        for (int32_t i = 0; i < kWindow; ++i) m += 2.0 * segment[static_cast<size_t>(i)] * segment[static_cast<size_t>(i)];
        for (int32_t tau = 0; tau <= maxLag + 1; ++tau) {
            if (tau > 0) {
                const double a = segment[static_cast<size_t>(tau - 1)];
                const double b = segment[static_cast<size_t>(kWindow - tau)];
                m -= a * a + b * b;
            }
            nsdf[static_cast<size_t>(tau)] = m > 1e-12 ? 2.0 * buffer[static_cast<size_t>(tau)].real() / m : 0.0;
        }
        int32_t tau = 1;
        while (tau < maxLag && nsdf[static_cast<size_t>(tau)] > 0.0) ++tau;
        double globalMax = 0.0;
        std::vector<std::pair<int32_t, double>> peaks;
        while (tau < maxLag) {
            while (tau < maxLag && nsdf[static_cast<size_t>(tau)] <= 0.0) ++tau;
            int32_t bestTau = -1;
            double bestValue = 0.0;
            while (tau < maxLag && nsdf[static_cast<size_t>(tau)] > 0.0) {
                if (tau >= minLag && nsdf[static_cast<size_t>(tau)] > bestValue) {
                    bestValue = nsdf[static_cast<size_t>(tau)];
                    bestTau = tau;
                }
                ++tau;
            }
            if (bestTau > 0) {
                peaks.emplace_back(bestTau, bestValue);
                globalMax = std::max(globalMax, bestValue);
            }
        }
        if (peaks.empty() || globalMax < 0.5) continue;
        int32_t chosen = -1;
        for (const auto &p : peaks) {
            if (p.second >= 0.88 * globalMax) {
                chosen = p.first;
                break;
            }
        }
        if (chosen <= 0) continue;
        const double a = nsdf[static_cast<size_t>(chosen - 1)];
        const double b = nsdf[static_cast<size_t>(chosen)];
        const double c = nsdf[static_cast<size_t>(chosen + 1)];
        const double d = a - 2.0 * b + c;
        const double offset = d < 0.0 ? std::clamp(0.5 * (a - c) / d, -0.5, 0.5) : 0.0;
        const double lag = chosen + offset;
        const double value = b - 0.25 * (a - c) * offset;
        if (value < 0.7) continue;
        result.frequency[static_cast<size_t>(f)] = static_cast<float>(kAnalysisRate / lag);
        result.clarity[static_cast<size_t>(f)] = static_cast<float>(value);
    }

    std::vector<float> smoothed = result.frequency;
    for (int32_t f = 0; f < frames; ++f) {
        if (result.frequency[static_cast<size_t>(f)] <= 0.0f) continue;
        std::vector<double> window;
        for (int32_t k = std::max(0, f - 2); k <= std::min(frames - 1, f + 2); ++k) {
            const float v = result.frequency[static_cast<size_t>(k)];
            if (v > 0.0f) window.push_back(toMidi(v));
        }
        if (window.size() < 3) continue;
        std::nth_element(window.begin(), window.begin() + static_cast<std::ptrdiff_t>(window.size() / 2), window.end());
        const double median = window[window.size() / 2];
        double current = toMidi(result.frequency[static_cast<size_t>(f)]);
        if (std::fabs(current - median) > 9.0) current += 12.0 * std::round((median - current) / 12.0);
        smoothed[static_cast<size_t>(f)] = static_cast<float>(440.0 * std::pow(2.0, (current - 69.0) / 12.0));
    }
    result.frequency = smoothed;
    for (int32_t f = 0; f < frames;) {
        if (result.frequency[static_cast<size_t>(f)] <= 0.0f) {
            ++f;
            continue;
        }
        int32_t g = f;
        while (g < frames && result.frequency[static_cast<size_t>(g)] > 0.0f) ++g;
        if (g - f < 4) {
            for (int32_t k = f; k < g; ++k) {
                result.frequency[static_cast<size_t>(k)] = 0.0f;
                result.clarity[static_cast<size_t>(k)] = 0.0f;
            }
        }
        f = g;
    }

    std::array<double, 12> histogram{};
    for (int32_t f = 0; f < frames; ++f) {
        const float v = result.frequency[static_cast<size_t>(f)];
        if (v <= 0.0f) continue;
        const int32_t pc = ((static_cast<int32_t>(std::lround(toMidi(v))) % 12) + 12) % 12;
        histogram[static_cast<size_t>(pc)] += rms[static_cast<size_t>(f)];
    }
    double bestScore = -2.0;
    for (int32_t key = 0; key < 12; ++key) {
        for (int32_t mode = 0; mode < 2; ++mode) {
            std::array<double, 12> profile{};
            const auto &base = mode == 0 ? kMajorProfile : kMinorProfile;
            for (int i = 0; i < 12; ++i) profile[static_cast<size_t>((key + i) % 12)] = base[static_cast<size_t>(i)];
            const double score = correlation(histogram, profile);
            if (score > bestScore) {
                bestScore = score;
                result.key = key;
                result.scale = mode == 0 ? kScaleMajor : kScaleMinor;
            }
        }
    }
    return result;
}

std::vector<float> tuneVocal(const std::vector<float> &x, int32_t sampleRate, const VocalAnalysis &analysis,
                             const VocalTuning &tuning) {
    std::vector<float> out = x;
    const int32_t frames = static_cast<int32_t>(analysis.frequency.size());
    if (frames == 0 || x.empty()) return out;
    const int32_t key = tuning.key >= 0 ? tuning.key % 12 : analysis.key;
    const int32_t scale = tuning.key >= 0 ? tuning.scale : (tuning.scale == kScaleChromatic ? kScaleChromatic : analysis.scale);
    const std::array<bool, 12> allowed = allowedNotes(key, scale);
    const double amount = std::clamp(static_cast<double>(tuning.amount), 0.0, 1.0);
    const double hopMs = analysis.hopSeconds * 1000.0;
    const double alpha = tuning.speedMs <= 0.5f ? 1.0 : 1.0 - std::exp(-hopMs / tuning.speedMs);

    std::vector<double> ratio(static_cast<size_t>(frames), 1.0);
    double previousTarget = -1.0;
    double smoothedShift = 0.0;
    bool voicedBefore = false;
    for (int32_t f = 0; f < frames; ++f) {
        const float v = analysis.frequency[static_cast<size_t>(f)];
        if (v <= 0.0f) {
            voicedBefore = false;
            previousTarget = -1.0;
            continue;
        }
        const double midi = toMidi(v);
        double target = nearestAllowed(midi, allowed);
        if (previousTarget >= 0.0 && std::fabs(midi - previousTarget) <= std::fabs(midi - target) + 0.3 &&
            allowed[static_cast<size_t>(((static_cast<int32_t>(previousTarget) % 12) + 12) % 12)]) {
            target = previousTarget;
        }
        previousTarget = target;
        const double desired = (target - midi) * amount;
        if (!voicedBefore) smoothedShift = desired;
        else smoothedShift += (desired - smoothedShift) * alpha;
        voicedBefore = true;
        ratio[static_cast<size_t>(f)] = std::pow(2.0, std::clamp(smoothedShift, -6.0, 6.0) / 12.0);
    }

    const double hopSamples = analysis.hopSeconds * sampleRate;
    const int64_t total = static_cast<int64_t>(x.size());
    auto frameAt = [&](double sample) { return std::clamp(sample / hopSamples, 0.0, static_cast<double>(frames - 1)); };
    auto interp = [&](const std::vector<double> &values, double sample) {
        const double pos = frameAt(sample);
        const auto i = static_cast<size_t>(pos);
        const size_t j = std::min(i + 1, values.size() - 1);
        const double frac = pos - static_cast<double>(i);
        return values[i] + (values[j] - values[i]) * frac;
    };
    std::vector<double> period(static_cast<size_t>(frames), 0.0);
    for (int32_t f = 0; f < frames; ++f) {
        const float v = analysis.frequency[static_cast<size_t>(f)];
        period[static_cast<size_t>(f)] = v > 0.0f ? sampleRate / static_cast<double>(v) : 0.0;
    }
    const int32_t fade = std::max(1, sampleRate / 125);

    for (int32_t f = 0; f < frames;) {
        if (analysis.frequency[static_cast<size_t>(f)] <= 0.0f) {
            ++f;
            continue;
        }
        int32_t g = f;
        while (g < frames && analysis.frequency[static_cast<size_t>(g)] > 0.0f) ++g;
        bool moves = false;
        for (int32_t k = f; k < g; ++k) {
            if (std::fabs(ratio[static_cast<size_t>(k)] - 1.0) > 1e-4) moves = true;
        }
        if (!moves) {
            f = g;
            continue;
        }
        const int64_t runStart = std::max<int64_t>(0, static_cast<int64_t>((f - 0.5) * hopSamples));
        const int64_t runEnd = std::min<int64_t>(total, static_cast<int64_t>((g - 0.5) * hopSamples));
        f = g;
        if (runEnd - runStart < 4 * fade) continue;

        auto periodAt = [&](double sample) {
            const double pos = frameAt(sample);
            const auto i = static_cast<size_t>(pos);
            const size_t j = std::min(i + 1, period.size() - 1);
            const double a = period[i] > 0.0 ? period[i] : period[j];
            const double b = period[j] > 0.0 ? period[j] : period[i];
            return a + (b - a) * (pos - static_cast<double>(i));
        };

        std::vector<int64_t> marks;
        {
            const double first = periodAt(static_cast<double>(runStart));
            int64_t best = runStart;
            float bestValue = -1e9f;
            for (int64_t i = runStart; i < std::min(runEnd, runStart + static_cast<int64_t>(first)); ++i) {
                if (x[static_cast<size_t>(i)] > bestValue) {
                    bestValue = x[static_cast<size_t>(i)];
                    best = i;
                }
            }
            marks.push_back(best);
            while (true) {
                const double p = periodAt(static_cast<double>(marks.back()));
                if (p < 2.0) break;
                const int64_t predicted = marks.back() + static_cast<int64_t>(std::lround(p));
                if (predicted >= runEnd) break;
                const int64_t radius = std::max<int64_t>(1, static_cast<int64_t>(p / 4.0));
                int64_t pick = predicted;
                float pickValue = -1e9f;
                for (int64_t i = std::max(marks.back() + static_cast<int64_t>(p / 2.0), predicted - radius);
                     i <= std::min(runEnd - 1, predicted + radius); ++i) {
                    if (x[static_cast<size_t>(i)] > pickValue) {
                        pickValue = x[static_cast<size_t>(i)];
                        pick = i;
                    }
                }
                marks.push_back(pick);
            }
        }
        if (marks.size() < 3) continue;

        const auto span = static_cast<size_t>(runEnd - runStart);
        std::vector<float> acc(span, 0.0f);
        std::vector<float> weight(span, 0.0f);
        size_t cursor = 0;
        double ts = static_cast<double>(marks.front());
        while (ts < static_cast<double>(runEnd)) {
            while (cursor + 1 < marks.size() &&
                   std::fabs(static_cast<double>(marks[cursor + 1]) - ts) <= std::fabs(static_cast<double>(marks[cursor]) - ts)) {
                ++cursor;
            }
            const int64_t mark = marks[cursor];
            double localPeriod;
            if (cursor + 1 < marks.size() && cursor > 0) localPeriod = 0.5 * static_cast<double>(marks[cursor + 1] - marks[cursor - 1]);
            else if (cursor + 1 < marks.size()) localPeriod = static_cast<double>(marks[cursor + 1] - marks[cursor]);
            else localPeriod = static_cast<double>(marks[cursor] - marks[cursor - 1]);
            const double r = interp(ratio, ts);
            const int64_t half = static_cast<int64_t>(std::ceil(localPeriod));
            const int64_t center = static_cast<int64_t>(std::floor(ts));
            for (int64_t n = center - half; n <= center + half + 1; ++n) {
                if (n < runStart || n >= runEnd) continue;
                const double offset = static_cast<double>(n) - ts;
                if (std::fabs(offset) >= localPeriod) continue;
                const double w = 0.5 + 0.5 * std::cos(3.141592653589793 * offset / localPeriod);
                const float sample = readLinear(x, static_cast<double>(mark) + offset);
                acc[static_cast<size_t>(n - runStart)] += static_cast<float>(w) * sample;
                weight[static_cast<size_t>(n - runStart)] += static_cast<float>(w);
            }
            ts += std::max(2.0, localPeriod / r);
        }
        for (size_t i = 0; i < span; ++i) {
            const int64_t n = runStart + static_cast<int64_t>(i);
            const float shifted = acc[i] / std::max(weight[i], 0.25f);
            float g2 = 1.0f;
            const int64_t fromStart = n - runStart;
            const int64_t toEnd = runEnd - 1 - n;
            if (fromStart < fade) g2 = static_cast<float>(fromStart) / fade;
            if (toEnd < fade) g2 = std::min(g2, static_cast<float>(toEnd) / fade);
            g2 = 0.5f - 0.5f * std::cos(3.1415927f * g2);
            out[static_cast<size_t>(n)] = x[static_cast<size_t>(n)] * (1.0f - g2) + shifted * g2;
        }
    }
    return out;
}

void VocalChain::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    const double sr = sampleRate;
    mHighPass1.set(BiquadDesign::highPass(sr, 85.0, 0.54));
    mHighPass2.set(BiquadDesign::highPass(sr, 85.0, 1.31));
    mSplitLow1.set(BiquadDesign::lowPass(sr, 5500.0, 0.7071));
    mSplitLow2.set(BiquadDesign::lowPass(sr, 5500.0, 0.7071));
    mSplitHigh1.set(BiquadDesign::highPass(sr, 5500.0, 0.7071));
    mSplitHigh2.set(BiquadDesign::highPass(sr, 5500.0, 0.7071));
    const auto k = [&](double seconds) { return static_cast<float>(1.0 - std::exp(-1.0 / (seconds * sr))); };
    mSibAttack = k(0.001);
    mSibRelease = k(0.06);
    mAttack = k(0.004);
    mRelease = k(0.12);
    mGainAttack = k(0.003);
    mGainRelease = k(0.09);
    configure(0.5f, 0.5f, 0.4f, 0.5f);
    reset();
}

void VocalChain::configure(float clarity, float body, float deess, float compression) {
    const double sr = mSampleRate;
    const float c = std::clamp(clarity, 0.0f, 1.0f);
    const float b = std::clamp(body, 0.0f, 1.0f);
    mBody.set(BiquadDesign::peaking(sr, 300.0, -6.0 + 9.0 * b, 0.9));
    mPresence.set(BiquadDesign::peaking(sr, 3500.0, -1.0 + 7.0 * c, 0.8));
    mAir.set(BiquadDesign::highShelf(sr, 10000.0, -1.0 + 7.0 * c, 0.8));
    mDeess = std::clamp(deess, 0.0f, 1.0f);
    const float amount = std::clamp(compression, 0.0f, 1.0f);
    mThresholdDb = -14.0f - 16.0f * amount;
    mRatio = 1.5f + 4.5f * amount;
    mMakeupDb = 0.55f * (-mThresholdDb - 8.0f) * (1.0f - 1.0f / mRatio);
}

void VocalChain::reset() {
    mHighPass1.reset();
    mHighPass2.reset();
    mBody.reset();
    mPresence.reset();
    mAir.reset();
    mSplitLow1.reset();
    mSplitLow2.reset();
    mSplitHigh1.reset();
    mSplitHigh2.reset();
    mSibilance = 0.0f;
    mBroad = 0.0f;
    mEnvelopeDb = -120.0f;
    mGainDb = 0.0f;
}

float VocalChain::process(float input) {
    float y = mHighPass2.process(mHighPass1.process(input));
    y = mAir.process(mPresence.process(mBody.process(y)));
    const float low = mSplitLow2.process(mSplitLow1.process(y));
    const float high = mSplitHigh2.process(mSplitHigh1.process(y));
    const float ah = std::fabs(high);
    const float ay = std::fabs(y);
    mSibilance += (ah - mSibilance) * (ah > mSibilance ? mSibAttack : mSibRelease);
    mBroad += (ay - mBroad) * (ay > mBroad ? mSibAttack : mSibRelease);
    float sibGain = 1.0f;
    if (mDeess > 0.0f && mBroad > 1e-5f) {
        const float ratio = mSibilance / mBroad;
        const float threshold = 0.55f - 0.25f * mDeess;
        if (ratio > threshold) sibGain = std::pow(threshold / ratio, 0.6f + 1.4f * mDeess);
        sibGain = std::max(sibGain, 0.2f);
    }
    y = low + high * sibGain;
    const float level = std::fabs(y);
    const float levelDb = level > 1e-6f ? 20.0f * std::log10(level) : -120.0f;
    mEnvelopeDb += (levelDb - mEnvelopeDb) * (levelDb > mEnvelopeDb ? mAttack : mRelease);
    const float over = mEnvelopeDb - mThresholdDb;
    const float targetDb = over > 0.0f ? -over * (1.0f - 1.0f / mRatio) : 0.0f;
    mGainDb += (targetDb - mGainDb) * (targetDb < mGainDb ? mGainAttack : mGainRelease);
    return y * std::pow(10.0f, (mGainDb + mMakeupDb) / 20.0f);
}
