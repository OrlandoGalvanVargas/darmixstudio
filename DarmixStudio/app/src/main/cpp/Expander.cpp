#include "Expander.h"

#include <algorithm>
#include <cmath>
#include <deque>

#include "Dsp.h"

namespace {

constexpr float kDigitalSilenceDb = -110.0f;

float blockFloorDb(const std::vector<float> &x, int32_t sampleRate) {
    const size_t block = static_cast<size_t>(sampleRate / 20);
    if (x.size() < block * 8) return -120.0f;
    std::vector<float> levels;
    for (size_t s = 0; s + block <= x.size(); s += block) {
        double e = 0.0;
        for (size_t i = s; i < s + block; ++i) e += static_cast<double>(x[i]) * x[i];
        const float level = static_cast<float>(10.0 * std::log10(e / block + 1e-20));
        if (level > kDigitalSilenceDb) levels.push_back(level);
    }
    if (levels.empty()) return -120.0f;
    std::sort(levels.begin(), levels.end());
    const size_t count = std::max<size_t>(1, levels.size() / 10);
    double acc = 0.0;
    for (size_t i = 0; i < count; ++i) acc += levels[i];
    return static_cast<float>(acc / count);
}

float percentileDb(const std::vector<float> &env, double q) {
    std::vector<float> sorted;
    sorted.reserve(env.size() / 64 + 1);
    for (size_t i = 0; i < env.size(); i += 64) {
        if (env[i] > kDigitalSilenceDb) sorted.push_back(env[i]);
    }
    if (sorted.empty()) return -120.0f;
    const size_t k = static_cast<size_t>(q * static_cast<double>(sorted.size() - 1));
    std::nth_element(sorted.begin(), sorted.begin() + static_cast<std::ptrdiff_t>(k), sorted.end());
    return sorted[k];
}

}

ExpanderResult applyExpander(std::vector<float> &x, int32_t sampleRate, float rangeDb) {
    ExpanderResult result;
    const size_t n = x.size();
    if (rangeDb <= 0.5f || n < static_cast<size_t>(sampleRate)) return result;
    result.floorBeforeDb = blockFloorDb(x, sampleRate);

    std::vector<float> side(x);
    Biquad hp;
    hp.set(BiquadDesign::highPass(sampleRate, 90.0, 0.707));
    for (float &v : side) v = hp.process(v);

    const float rmsCoefficient = std::exp(-1.0f / (0.010f * static_cast<float>(sampleRate)));
    std::vector<float> env(n);
    double power = 0.0;
    for (size_t i = 0; i < n; ++i) {
        power = rmsCoefficient * power + (1.0 - rmsCoefficient) * static_cast<double>(side[i]) * side[i];
        env[i] = static_cast<float>(10.0 * std::log10(power + 1e-20));
    }

    const float noise = percentileDb(env, 0.08);
    const float loud = percentileDb(env, 0.95);
    if (loud - noise < 18.0f) return result;
    const float threshold = std::min(noise + 10.0f, loud - 12.0f);
    result.thresholdDb = threshold;
    const float ratio = 4.0f;
    const float knee = 6.0f;

    std::vector<float> target(n);
    for (size_t i = 0; i < n; ++i) {
        const float under = threshold - env[i];
        float reduction = 0.0f;
        if (under >= knee / 2.0f) {
            reduction = (under - knee / 4.0f) * (ratio - 1.0f);
        } else if (under > -knee / 2.0f) {
            const float t = under + knee / 2.0f;
            reduction = (ratio - 1.0f) * t * t / (2.0f * knee);
        }
        target[i] = -std::min(reduction, rangeDb);
    }

    const size_t lookahead = static_cast<size_t>(0.006 * sampleRate);
    const size_t hold = static_cast<size_t>(0.080 * sampleRate);
    std::vector<float> opened(n);
    std::deque<size_t> window;
    for (size_t i = 0; i < n; ++i) {
        const size_t ahead = std::min(n - 1, i + lookahead);
        const size_t from = i > hold ? i - hold : 0;
        if (i == 0) {
            for (size_t k = 0; k <= ahead; ++k) {
                while (!window.empty() && target[window.back()] <= target[k]) window.pop_back();
                window.push_back(k);
            }
        } else if (i + lookahead < n) {
            const size_t k = i + lookahead;
            while (!window.empty() && target[window.back()] <= target[k]) window.pop_back();
            window.push_back(k);
        }
        while (!window.empty() && window.front() < from) window.pop_front();
        opened[i] = window.empty() ? target[i] : target[window.front()];
    }

    const float attack = std::exp(-1.0f / (0.002f * static_cast<float>(sampleRate)));
    const float release = std::exp(-1.0f / (0.180f * static_cast<float>(sampleRate)));
    float gainDb = opened[0];
    for (size_t i = 0; i < n; ++i) {
        const float goal = opened[i];
        const float coefficient = goal > gainDb ? attack : release;
        gainDb = coefficient * gainDb + (1.0f - coefficient) * goal;
        x[i] *= std::pow(10.0f, gainDb / 20.0f);
    }
    result.applied = true;
    result.floorAfterDb = blockFloorDb(x, sampleRate);
    return result;
}

ActivityRange detectActivity(const std::vector<float> &x, int32_t sampleRate) {
    ActivityRange range;
    const size_t n = x.size();
    if (n < static_cast<size_t>(sampleRate / 2)) return range;
    std::vector<float> side(x);
    Biquad hp;
    hp.set(BiquadDesign::highPass(sampleRate, 90.0, 0.707));
    for (float &v : side) v = hp.process(v);
    const float coefficient = std::exp(-1.0f / (0.010f * static_cast<float>(sampleRate)));
    std::vector<float> env(n);
    double power = 0.0;
    for (size_t i = 0; i < n; ++i) {
        power = coefficient * power + (1.0 - coefficient) * static_cast<double>(side[i]) * side[i];
        env[i] = static_cast<float>(10.0 * std::log10(power + 1e-20));
    }
    const float noise = percentileDb(env, 0.08);
    const float loud = percentileDb(env, 0.98);
    if (loud - noise < 15.0f) return range;
    const float threshold = std::max(noise + 12.0f, loud - 45.0f);
    const size_t sustain = static_cast<size_t>(0.080 * sampleRate);

    size_t first = n;
    size_t run = 0;
    for (size_t i = 0; i < n; ++i) {
        run = env[i] > threshold ? run + 1 : 0;
        if (run >= sustain) {
            first = i + 1 - run;
            break;
        }
    }
    if (first >= n) return range;
    size_t last = first;
    for (size_t i = n; i-- > first;) {
        if (env[i] > threshold) {
            last = i;
            break;
        }
    }
    const float tailFloor = noise + 4.0f;
    const size_t maxTail = static_cast<size_t>(2.0 * sampleRate);
    size_t end = last;
    while (end + 1 < n && end - last < maxTail && env[end] > tailFloor) ++end;

    const size_t preAttack = static_cast<size_t>(0.040 * sampleRate);
    const size_t afterRelease = static_cast<size_t>(0.120 * sampleRate);
    range.found = true;
    range.start = static_cast<int64_t>(first > preAttack ? first - preAttack : 0);
    range.end = static_cast<int64_t>(std::min(n, end + afterRelease));
    return range;
}
