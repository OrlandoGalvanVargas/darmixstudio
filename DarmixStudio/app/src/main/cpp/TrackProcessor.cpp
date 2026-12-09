#include "TrackProcessor.h"

#include <algorithm>
#include <deque>
#include <cmath>
#include <complex>

#include "Dereverb.h"
#include "Dsp.h"
#include "Expander.h"
#include "MatchEq.h"
#include "Loudness.h"

namespace {

constexpr int kFftSize = 2048;
constexpr int kHop = 512;
constexpr int kBins = kFftSize / 2 + 1;
constexpr int kTimeSmooth = 3;
constexpr int kFreqSmooth = 3;
constexpr double kPi = 3.14159265358979323846;

float toDb(float linear) {
    return 20.0f * std::log10(std::max(linear, 1e-9f));
}

float quietFloorDb(const std::vector<float> &x, int32_t sampleRate) {
    const size_t block = static_cast<size_t>(sampleRate / 20);
    if (x.size() < block * 4) return -120.0f;
    std::vector<float> levels;
    levels.reserve(x.size() / block);
    for (size_t start = 0; start + block <= x.size(); start += block) {
        double sum = 0.0;
        for (size_t i = start; i < start + block; ++i) sum += static_cast<double>(x[i]) * x[i];
        levels.push_back(static_cast<float>(10.0 * std::log10(sum / block + 1e-20)));
    }
    std::sort(levels.begin(), levels.end());
    const size_t count = std::max<size_t>(1, levels.size() / 10);
    double acc = 0.0;
    for (size_t i = 0; i < count; ++i) acc += levels[i];
    return static_cast<float>(acc / count);
}

void applyHighPass(std::vector<float> &x, int32_t sampleRate, float frequency) {
    if (frequency < 10.0f) return;
    Biquad first;
    Biquad second;
    first.set(BiquadDesign::highPass(sampleRate, frequency, 0.54119610));
    second.set(BiquadDesign::highPass(sampleRate, frequency, 1.30656296));
    for (float &v : x) v = second.process(first.process(v));
}

void applyEqualizer(std::vector<float> &x, const ProcessingParams &p) {
    struct Band {
        BiquadCoefficients c;
        float gain;
    };
    const double sr = p.sampleRate;
    const Band bands[] = {
            {BiquadDesign::peaking(sr, 100.0, p.eqLowDb, 0.8), p.eqLowDb},
            {BiquadDesign::peaking(sr, 250.0, p.eqMudDb, 1.0), p.eqMudDb},
            {BiquadDesign::peaking(sr, 500.0, p.eqBoxDb, 1.2), p.eqBoxDb},
            {BiquadDesign::peaking(sr, 3000.0, p.eqAttackDb, 0.9), p.eqAttackDb},
            {BiquadDesign::highShelf(sr, 8000.0, p.eqAirDb, 0.8), p.eqAirDb}
    };
    for (const Band &band : bands) {
        if (std::fabs(band.gain) < 0.05f) continue;
        Biquad filter;
        filter.set(band.c);
        for (float &v : x) v = filter.process(v);
    }
}

void applyCompressor(std::vector<float> &x, int32_t sampleRate, float amount) {
    if (amount <= 0.01f || x.empty()) return;
    float peak = 0.0f;
    for (float v : x) peak = std::max(peak, std::fabs(v));
    if (peak <= 1e-6f) return;
    const float peakDb = toDb(peak);
    const float threshold = peakDb - 6.0f - 18.0f * amount;
    const float ratio = 1.0f + 3.0f * amount;
    const float knee = 6.0f;
    const float attack = std::exp(-1.0f / (0.008f * sampleRate));
    const float release = std::exp(-1.0f / (0.15f * sampleRate));
    float envelope = -120.0f;
    for (float &v : x) {
        const float level = toDb(std::fabs(v));
        const float coefficient = level > envelope ? attack : release;
        envelope = coefficient * envelope + (1.0f - coefficient) * level;
        const float over = envelope - threshold;
        float reduction = 0.0f;
        if (over >= knee / 2.0f) {
            reduction = over * (1.0f - 1.0f / ratio);
        } else if (over > -knee / 2.0f) {
            const float t = over + knee / 2.0f;
            reduction = (1.0f - 1.0f / ratio) * t * t / (2.0f * knee);
        }
        v *= std::pow(10.0f, -reduction / 20.0f);
    }
}

std::vector<float> hannWindow() {
    std::vector<float> w(kFftSize);
    for (int i = 0; i < kFftSize; ++i) {
        w[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / kFftSize));
    }
    return w;
}

void magnitudes(const Fft &fft, const std::vector<float> &x, int64_t center, const std::vector<float> &window,
                std::vector<std::complex<float>> &buffer, std::vector<float> &out) {
    const int64_t start = center - kFftSize / 2;
    const int64_t n = static_cast<int64_t>(x.size());
    for (int i = 0; i < kFftSize; ++i) {
        const int64_t idx = start + i;
        const float sample = (idx >= 0 && idx < n) ? x[static_cast<size_t>(idx)] : 0.0f;
        buffer[static_cast<size_t>(i)] = {sample * window[static_cast<size_t>(i)], 0.0f};
    }
    fft.forward(buffer);
    for (int k = 0; k < kBins; ++k) out[static_cast<size_t>(k)] = std::abs(buffer[static_cast<size_t>(k)]);
}

bool estimateNoise(const Fft &fft, const std::vector<float> &x, const ProcessingParams &p,
                   const std::vector<float> &window, std::vector<float> &noiseMedian) {
    const int64_t n = static_cast<int64_t>(x.size());
    const int64_t margin = p.sampleRate / 20;
    const int64_t prerollEnd = std::min<int64_t>(p.prerollFrames - margin, n);
    const bool usePreroll = prerollEnd - margin >= static_cast<int64_t>(p.sampleRate) * 4 / 10;

    std::vector<int64_t> centers;
    if (usePreroll) {
        for (int64_t c = margin + kFftSize / 2; c + kFftSize / 2 <= prerollEnd; c += kHop / 2) centers.push_back(c);
    } else {
        const int64_t total = (n + kHop - 1) / kHop;
        const int64_t stride = std::max<int64_t>(1, total / 3000);
        for (int64_t f = 0; f < total; f += stride) centers.push_back(f * kHop);
    }
    if (centers.size() < 8) return false;

    std::vector<std::vector<float>> perBin(kBins);
    for (auto &v : perBin) v.reserve(centers.size());
    std::vector<std::complex<float>> buffer(kFftSize);
    std::vector<float> mags(kBins);
    for (int64_t c : centers) {
        magnitudes(fft, x, c, window, buffer, mags);
        for (int k = 0; k < kBins; ++k) perBin[static_cast<size_t>(k)].push_back(mags[static_cast<size_t>(k)]);
    }

    const double q = usePreroll ? 0.5 : 0.1;
    const double rayleighQuantile = std::sqrt(-2.0 * std::log(1.0 - q));
    const double rayleighMedian = std::sqrt(2.0 * std::log(2.0));
    noiseMedian.assign(kBins, 0.0f);
    for (int k = 0; k < kBins; ++k) {
        auto &values = perBin[static_cast<size_t>(k)];
        const size_t idx = static_cast<size_t>(q * static_cast<double>(values.size() - 1));
        std::nth_element(values.begin(), values.begin() + static_cast<std::ptrdiff_t>(idx), values.end());
        const double sigma = values[idx] / rayleighQuantile;
        noiseMedian[static_cast<size_t>(k)] = static_cast<float>(sigma * rayleighMedian);
    }
    return true;
}

double expintE1(double x) {
    if (x <= 0.0) return 50.0;
    if (x < 1.0) {
        const double euler = 0.5772156649015329;
        double sum = 0.0;
        double term = 1.0;
        for (int n = 1; n < 30; ++n) {
            term *= -x / n;
            sum += -term / n;
        }
        return -euler - std::log(x) + sum;
    }
    const double num = x * x + 2.334733 * x + 0.250621;
    const double den = x * x + 3.330657 * x + 1.681534;
    return num / den * std::exp(-x) / x;
}

float presenceIndicator(float zeta) {
    const float zetaMin = 0.1f;
    const float zetaMax = 0.3162f;
    if (zeta <= zetaMin) return 0.0f;
    if (zeta >= zetaMax) return 1.0f;
    return std::log(zeta / zetaMin) / std::log(zetaMax / zetaMin);
}

void spectralDenoise(std::vector<float> &x, const ProcessingParams &p, bool &fromPreroll) {
    const Fft fft(kFftSize);
    const std::vector<float> window = hannWindow();
    std::vector<float> noise;
    const int64_t margin = p.sampleRate / 20;
    fromPreroll = p.prerollFrames - 2 * margin >= static_cast<int64_t>(p.sampleRate) * 4 / 10;
    if (!estimateNoise(fft, x, p, window, noise)) return;

    const double rayleighMedian = std::sqrt(2.0 * std::log(2.0));
    const double overSubtraction = std::pow(10.0, (p.noiseSensitivityDb - 6.0) / 10.0);
    std::vector<float> noisePower(kBins);
    for (int k = 0; k < kBins; ++k) {
        const double sigma = noise[static_cast<size_t>(k)] / rayleighMedian;
        const double scale = p.estimator >= 1 ? 1.0 : overSubtraction;
        noisePower[static_cast<size_t>(k)] = static_cast<float>(std::max(2.0 * sigma * sigma * scale, 1e-14));
    }
    const float floorGain = std::pow(10.0f, -std::max(0.0f, p.noiseAmountDb) / 20.0f);
    const float alpha = 0.98f;
    const float overSubtractionF = p.estimator >= 1 ? static_cast<float>(overSubtraction) : 1.0f;

    const int64_t n = static_cast<int64_t>(x.size());
    const int64_t frames = (n + kFftSize) / kHop + 1;
    const int64_t offset = -kFftSize;
    const int ring = 2 * kTimeSmooth + 1;

    std::vector<std::vector<std::complex<float>>> spectra(static_cast<size_t>(ring), std::vector<std::complex<float>>(kFftSize));
    std::vector<std::vector<float>> gains(static_cast<size_t>(ring), std::vector<float>(kBins, 1.0f));
    std::vector<float> previousClean(kBins, 0.0f);
    std::vector<float> output(static_cast<size_t>(n), 0.0f);
    std::vector<std::complex<float>> buffer(kFftSize);
    std::vector<float> combined(kBins);
    std::vector<float> smoothed(kBins);

    float timeWeights[2 * kTimeSmooth + 1];
    for (int d = -kTimeSmooth; d <= kTimeSmooth; ++d) {
        timeWeights[d + kTimeSmooth] = d == 0 ? 2.0f : (std::abs(d) == 1 ? 1.0f : 0.0f);
    }
    float freqWeights[2 * kFreqSmooth + 1];
    for (int d = -kFreqSmooth; d <= kFreqSmooth; ++d) {
        freqWeights[d + kFreqSmooth] = d == 0 ? 2.0f : (std::abs(d) == 1 ? 1.0f : 0.0f);
    }

    const bool tracking = p.estimator >= 1;
    const bool omlsa = p.estimator == 1;
    const std::vector<float> baseNoise = noisePower;
    std::vector<float> smoothedPower(kBins, 0.0f);
    std::vector<float> minimumPower(kBins, 0.0f);
    std::vector<float> windowMinimum(kBins, 0.0f);
    std::vector<float> presenceAverage(kBins, 0.0f);
    std::vector<float> zeta(kBins, 0.0f);
    std::vector<float> previousPrior(kBins, 0.0f);
    std::vector<float> localZeta(kBins, 0.0f);
    std::vector<float> globalZeta(kBins, 0.0f);
    const int minimumWindow = static_cast<int>(3.0 * p.sampleRate / kHop);
    int64_t analyzed = 0;

    auto analyze = [&](int64_t frame) {
        const size_t slot = static_cast<size_t>(frame % ring);
        auto &spec = spectra[slot];
        auto &gain = gains[slot];
        const int64_t start = offset + frame * kHop;
        for (int i = 0; i < kFftSize; ++i) {
            const int64_t idx = start + i;
            const float sample = (idx >= 0 && idx < n) ? x[static_cast<size_t>(idx)] : 0.0f;
            spec[static_cast<size_t>(i)] = {sample * window[static_cast<size_t>(i)], 0.0f};
        }
        fft.forward(spec);
        if (!tracking) {
            for (int k = 0; k < kBins; ++k) {
                const float power = std::norm(spec[static_cast<size_t>(k)]);
                const float lambda = noisePower[static_cast<size_t>(k)];
                const float posterior = power / lambda;
                const float prior = std::min(alpha * previousClean[static_cast<size_t>(k)] / lambda +
                                             (1.0f - alpha) * std::max(posterior - 1.0f, 0.0f), 1.0e6f);
                const float g = std::max(prior / (1.0f + prior), floorGain);
                gain[static_cast<size_t>(k)] = g;
                previousClean[static_cast<size_t>(k)] = g * g * power;
            }
            return;
        }

        for (int k = 0; k < kBins; ++k) {
            const float c = 0.5f * std::norm(spec[static_cast<size_t>(k)]) +
                            0.25f * std::norm(spec[static_cast<size_t>(std::max(0, k - 1))]) +
                            0.25f * std::norm(spec[static_cast<size_t>(std::min(kBins - 1, k + 1))]);
            const size_t kk = static_cast<size_t>(k);
            smoothedPower[kk] = analyzed == 0 ? c : 0.8f * smoothedPower[kk] + 0.2f * c;
            if (analyzed == 0) {
                minimumPower[kk] = smoothedPower[kk];
                windowMinimum[kk] = smoothedPower[kk];
            } else {
                minimumPower[kk] = std::min(minimumPower[kk], smoothedPower[kk]);
                windowMinimum[kk] = std::min(windowMinimum[kk], smoothedPower[kk]);
            }
            const float ratio = smoothedPower[kk] / std::max(minimumPower[kk], 1e-20f);
            const float indicator = ratio > 5.0f ? 1.0f : 0.0f;
            presenceAverage[kk] = 0.2f * presenceAverage[kk] + 0.8f * indicator;
            const float smoothing = 0.95f + 0.05f * presenceAverage[kk];
            const float power = std::norm(spec[kk]);
            float lambda = smoothing * noisePower[kk] + (1.0f - smoothing) * power;
            lambda = std::clamp(lambda, baseNoise[kk] * 0.25f, baseNoise[kk] * 4.0f);
            noisePower[kk] = lambda;
        }
        if (analyzed > 0 && analyzed % minimumWindow == 0) {
            for (int k = 0; k < kBins; ++k) {
                const size_t kk = static_cast<size_t>(k);
                minimumPower[kk] = std::min(windowMinimum[kk], smoothedPower[kk]);
                windowMinimum[kk] = smoothedPower[kk];
            }
        }

        if (!omlsa) {
            for (int k = 0; k < kBins; ++k) {
                const size_t kk = static_cast<size_t>(k);
                const float power = std::norm(spec[kk]);
                const float lambda = noisePower[kk] * overSubtractionF;
                const float posterior = power / lambda;
                const float prior = std::min(alpha * previousClean[kk] / lambda +
                                             (1.0f - alpha) * std::max(posterior - 1.0f, 0.0f), 1.0e6f);
                const float g = std::max(prior / (1.0f + prior), floorGain);
                gain[kk] = g;
                previousClean[kk] = g * g * power;
            }
            ++analyzed;
            return;
        }

        for (int k = 0; k < kBins; ++k) {
            const size_t kk = static_cast<size_t>(k);
            zeta[kk] = 0.7f * zeta[kk] + 0.3f * previousPrior[kk];
        }
        for (int k = 0; k < kBins; ++k) {
            float local = 0.0f;
            int localCount = 0;
            for (int d = -1; d <= 1; ++d) {
                const int b = k + d;
                if (b < 0 || b >= kBins) continue;
                local += zeta[static_cast<size_t>(b)];
                ++localCount;
            }
            localZeta[static_cast<size_t>(k)] = local / static_cast<float>(localCount);
        }
        {
            const int half = 15;
            double running = 0.0;
            int count = 0;
            for (int b = 0; b <= std::min(half, kBins - 1); ++b) {
                running += zeta[static_cast<size_t>(b)];
                ++count;
            }
            for (int k = 0; k < kBins; ++k) {
                globalZeta[static_cast<size_t>(k)] = static_cast<float>(running / count);
                const int add = k + half + 1;
                const int remove = k - half;
                if (add < kBins) {
                    running += zeta[static_cast<size_t>(add)];
                    ++count;
                }
                if (remove >= 0) {
                    running -= zeta[static_cast<size_t>(remove)];
                    --count;
                }
            }
        }

        for (int k = 0; k < kBins; ++k) {
            const size_t kk = static_cast<size_t>(k);
            const float power = std::norm(spec[kk]);
            const float lambda = noisePower[kk] * overSubtractionF;
            const float posterior = std::min(power / lambda, 1.0e6f);
            const float prior = std::clamp(alpha * previousClean[kk] / lambda +
                                           (1.0f - alpha) * std::max(posterior - 1.0f, 0.0f), 0.003f, 1.0e6f);
            const float v = prior / (1.0f + prior) * posterior;
            const float lsaGain = std::min(1.0f, static_cast<float>(prior / (1.0f + prior) *
                                                                    std::exp(0.5 * expintE1(std::max(v, 1e-8f)))));
            const float absence = std::clamp(
                    1.0f - presenceIndicator(localZeta[kk]) * presenceIndicator(globalZeta[kk]), 0.0f, 0.95f);
            const float odds = absence / (1.0f - absence) * (1.0f + prior) * std::exp(-std::min(v, 80.0f));
            const float presence = 1.0f / (1.0f + odds);
            const float g = std::pow(lsaGain, presence) * std::pow(floorGain, 1.0f - presence);
            gain[kk] = std::max(g, floorGain);
            previousClean[kk] = lsaGain * lsaGain * power;
            previousPrior[kk] = prior;
        }
        ++analyzed;
    };

    for (int64_t f = 0; f < std::min<int64_t>(kTimeSmooth, frames); ++f) analyze(f);

    for (int64_t frame = 0; frame < frames; ++frame) {
        const int64_t ahead = frame + kTimeSmooth;
        if (ahead < frames) analyze(ahead);

        std::fill(combined.begin(), combined.end(), 0.0f);
        float weightSum = 0.0f;
        for (int d = -kTimeSmooth; d <= kTimeSmooth; ++d) {
            const int64_t t = frame + d;
            const float w = timeWeights[d + kTimeSmooth];
            if (t < 0 || t >= frames || w == 0.0f) continue;
            const auto &g = gains[static_cast<size_t>(t % ring)];
            for (int k = 0; k < kBins; ++k) combined[static_cast<size_t>(k)] += w * g[static_cast<size_t>(k)];
            weightSum += w;
        }
        for (int k = 0; k < kBins; ++k) {
            float acc = 0.0f;
            float total = 0.0f;
            for (int d = -kFreqSmooth; d <= kFreqSmooth; ++d) {
                const int b = k + d;
                const float w = freqWeights[d + kFreqSmooth];
                if (b < 0 || b >= kBins || w == 0.0f) continue;
                acc += w * combined[static_cast<size_t>(b)];
                total += w;
            }
            smoothed[static_cast<size_t>(k)] = acc / (total * weightSum);
        }

        buffer = spectra[static_cast<size_t>(frame % ring)];
        for (int k = 0; k < kBins; ++k) {
            buffer[static_cast<size_t>(k)] *= smoothed[static_cast<size_t>(k)];
            if (k > 0 && k < kFftSize / 2) {
                buffer[static_cast<size_t>(kFftSize - k)] = std::conj(buffer[static_cast<size_t>(k)]);
            }
        }
        fft.inverse(buffer);

        const int64_t start = offset + frame * kHop;
        for (int i = 0; i < kFftSize; ++i) {
            const int64_t idx = start + i;
            if (idx < 0 || idx >= n) continue;
            output[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].real() * window[static_cast<size_t>(i)];
        }
    }

    const float norm = 1.0f / 1.5f;
    for (int64_t i = 0; i < n; ++i) x[static_cast<size_t>(i)] = output[static_cast<size_t>(i)] * norm;
}

}

namespace {

float quietBandFloor(const std::vector<float> &band, size_t from, size_t to, size_t block) {
    std::vector<float> levels;
    for (size_t start = from; start + block <= to; start += block) {
        double sum = 0.0;
        for (size_t i = start; i < start + block; ++i) sum += static_cast<double>(band[i]) * band[i];
        levels.push_back(static_cast<float>(10.0 * std::log10(sum / block + 1e-20)));
    }
    if (levels.empty()) return -200.0f;
    std::sort(levels.begin(), levels.end());
    const size_t count = std::max<size_t>(1, levels.size() / 10);
    double acc = 0.0;
    for (size_t i = 0; i < count; ++i) acc += levels[i];
    return static_cast<float>(acc / count);
}

bool noiseChanges(const std::vector<float> &x, const ProcessingParams &p) {
    const size_t n = x.size();
    const size_t block = static_cast<size_t>(p.sampleRate / 20);
    if (n < block * 60) return false;
    std::vector<float> band(x);
    Biquad first;
    Biquad second;
    first.set(BiquadDesign::highPass(p.sampleRate, 8000.0, 0.54119610));
    second.set(BiquadDesign::highPass(p.sampleRate, 8000.0, 1.30656296));
    for (float &v : band) v = second.process(first.process(v));

    const int64_t margin = p.sampleRate / 20;
    const bool hasPreroll = p.prerollFrames - 2 * margin >= static_cast<int64_t>(p.sampleRate) * 4 / 10;
    const size_t bodyStart = hasPreroll ? static_cast<size_t>(std::min<int64_t>(p.prerollFrames, static_cast<int64_t>(n))) : 0;
    std::vector<float> floors;
    const size_t segment = std::max(block * 20, (n - bodyStart) / 3);
    for (size_t start = bodyStart; start + block * 20 <= n; start += segment) {
        floors.push_back(quietBandFloor(band, start, std::min(n, start + segment), block));
    }
    if (floors.empty()) return false;
    float reference;
    if (hasPreroll) {
        reference = quietBandFloor(band, static_cast<size_t>(margin), static_cast<size_t>(p.prerollFrames - margin), block);
    } else {
        reference = *std::min_element(floors.begin(), floors.end());
    }
    const float highest = *std::max_element(floors.begin(), floors.end());
    return highest - reference > 4.0f;
}

}

static void suppressCrackle(std::vector<float> &x, int32_t sampleRate) {
    const size_t n = x.size();
    if (n < 64) return;
    const double sr = sampleRate;
    Biquad lp1;
    Biquad lp2;
    Biquad hp1;
    Biquad hp2;
    Biquad bandHp;
    Biquad bandLp;
    lp1.set(BiquadDesign::lowPass(sr, 7000.0, 0.7071));
    lp2.set(BiquadDesign::lowPass(sr, 7000.0, 0.7071));
    hp1.set(BiquadDesign::highPass(sr, 7000.0, 0.7071));
    hp2.set(BiquadDesign::highPass(sr, 7000.0, 0.7071));
    bandHp.set(BiquadDesign::highPass(sr, 2000.0, 0.7071));
    bandLp.set(BiquadDesign::lowPass(sr, 6000.0, 0.7071));
    std::vector<float> low(n);
    std::vector<float> high(n);
    std::vector<float> gain(n);
    const double k = 1.0 - std::exp(-1.0 / (0.001 * sr));
    double eh = 0.0;
    double em = 0.0;
    const double floorPower = 1e-9;
    const double limit = std::pow(10.0, 0.0 / 10.0);
    bool any = false;
    for (size_t i = 0; i < n; ++i) {
        const float v = x[i];
        low[i] = lp2.process(lp1.process(v));
        high[i] = hp2.process(hp1.process(v));
        const float mid = bandLp.process(bandHp.process(v));
        eh += (static_cast<double>(high[i]) * high[i] - eh) * k;
        em += (static_cast<double>(mid) * mid - em) * k;
        const double ratio = (eh + floorPower) / (em + floorPower);
        double g = 1.0;
        if (ratio > limit && eh > 1e-7) g = std::sqrt(limit / ratio);
        gain[i] = static_cast<float>(g);
        any = any || g < 0.999;
    }
    if (!any) return;
    const size_t hold = static_cast<size_t>(0.0015 * sr);
    std::vector<float> held(n);
    std::deque<size_t> window;
    for (size_t i = 0; i < n + hold; ++i) {
        if (i < n) {
            while (!window.empty() && gain[window.back()] >= gain[i]) window.pop_back();
            window.push_back(i);
        }
        if (i >= hold) {
            const size_t center = i - hold;
            while (!window.empty() && window.front() + 2 * hold < i) window.pop_front();
            if (center < n) held[center] = gain[window.front()];
        }
    }
    const float release = static_cast<float>(1.0 - std::exp(-1.0 / (0.012 * sr)));
    float state = 1.0f;
    for (size_t i = 0; i < n; ++i) {
        const float target = held[i];
        state = target < state ? target : state + (target - state) * release;
        held[i] = state;
    }
    state = 1.0f;
    for (size_t i = n; i-- > 0;) {
        const float target = held[i];
        state = target < state ? target : state + (target - state) * release * 4.0f;
        held[i] = std::min(held[i], state);
    }
    for (size_t i = 0; i < n; ++i) x[i] = low[i] + high[i] * held[i];
}

ProcessingStats processTrack(const std::vector<float> &input, std::vector<float> &output, const ProcessingParams &params) {
    ProcessingStats stats;
    output = input;
    if (output.empty()) return stats;
    stats.noiseBeforeDb = quietFloorDb(input, params.sampleRate);

    applyHighPass(output, params.sampleRate, params.highPassHz);
    suppressCrackle(output, params.sampleRate);
    if (params.noiseReduction && params.noiseAmountDb > 0.1f) {
        ProcessingParams effective = params;
        if (params.estimator < 0) {
            stats.adaptiveNoise = noiseChanges(output, params);
            effective.estimator = stats.adaptiveNoise ? 1 : 0;
        } else {
            stats.adaptiveNoise = params.estimator == 1;
        }
        spectralDenoise(output, effective, stats.profileFromPreroll);
    }
    if (params.dereverbAmount > 0.01f) {
        const DereverbResult dereverb = dereverberate(output, params.sampleRate, params.dereverbAmount);
        stats.dereverbDb = dereverb.reductionDb;
    }
    if (params.matchAmount > 0.01f) {
        const std::vector<float> target = params.matchTarget.size() == static_cast<size_t>(MatchEq::kGridPoints)
                                          ? params.matchTarget
                                          : MatchEq::studioTarget();
        const MatchEq::Result match = MatchEq::apply(output, params.sampleRate, target, params.matchAmount,
                                                     params.highPassHz);
        stats.matchApplied = match.applied;
        stats.matchBoostDb = match.maxBoostDb;
        stats.matchCutDb = match.maxCutDb;
    }
    applyEqualizer(output, params);
    applyCompressor(output, params.sampleRate, std::clamp(params.compression, 0.0f, 1.0f));
    if (params.silenceRangeDb > 0.5f) applyExpander(output, params.sampleRate, std::min(params.silenceRangeDb, 40.0f));
    if (params.normalize) {
        const double loudness = integratedLoudness(output.data(), output.data(), output.size(), params.sampleRate);
        const double peak = truePeak(output.data(), output.size());
        if (loudness > -100.0) {
            double gain = params.targetLufs - loudness;
            gain = std::min(gain, static_cast<double>(params.ceilingDbtp) - peak);
            gain = std::min(gain, 30.0);
            const float linear = static_cast<float>(std::pow(10.0, gain / 20.0));
            for (float &v : output) v *= linear;
            stats.gainDb = static_cast<float>(gain);
        }
    }
    stats.loudnessLufs = static_cast<float>(integratedLoudness(output.data(), output.data(), output.size(), params.sampleRate));

    float peak = 0.0f;
    for (float v : output) peak = std::max(peak, std::fabs(v));
    for (float &v : output) {
        if (!std::isfinite(v)) v = 0.0f;
    }
    stats.peakDb = toDb(peak);
    stats.noiseAfterDb = quietFloorDb(output, params.sampleRate);
    stats.ok = true;
    return stats;
}
