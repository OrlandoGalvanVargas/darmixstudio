#include "Dereverb.h"

#include <algorithm>
#include <cmath>
#include <complex>

#include "Dsp.h"

namespace {

constexpr int kFft = 2048;
constexpr int kHop = 256;
constexpr int kBins = kFft / 2 + 1;
constexpr double kPi = 3.14159265358979323846;

double roomDecay(double frequency, double rt60) {
    double factor = 1.0;
    if (frequency > 1000.0) factor = std::max(0.55, 1.0 - 0.15 * std::log2(frequency / 1000.0));
    if (frequency < 200.0) factor = 1.15;
    return rt60 * factor;
}

double estimateRt60(const std::vector<float> &x, int32_t sampleRate) {
    const int block = sampleRate / 200;
    if (block <= 0) return 0.0;
    Biquad hp;
    Biquad lp;
    hp.set(BiquadDesign::highPass(sampleRate, 400.0, 0.707));
    lp.set(BiquadDesign::lowPass(sampleRate, 4000.0, 0.707));
    std::vector<double> envelope;
    envelope.reserve(x.size() / static_cast<size_t>(block) + 1);
    double acc = 0.0;
    int count = 0;
    for (float v : x) {
        const float y = lp.process(hp.process(v));
        acc += static_cast<double>(y) * y;
        if (++count == block) {
            envelope.push_back(10.0 * std::log10(acc / block + 1e-20));
            acc = 0.0;
            count = 0;
        }
    }
    if (envelope.size() < 400) return 0.0;
    std::vector<double> sorted = envelope;
    std::sort(sorted.begin(), sorted.end());
    const double floorDb = sorted[sorted.size() / 10];
    const double framesPerSecond = static_cast<double>(sampleRate) / block;
    const int span = static_cast<int>(framesPerSecond * 0.1);
    std::vector<double> rates;
    for (size_t i = 0; i + static_cast<size_t>(span) < envelope.size(); i += static_cast<size_t>(span / 2)) {
        if (envelope[i] < floorDb + 25.0) continue;
        double sx = 0.0;
        double sy = 0.0;
        double sxx = 0.0;
        double sxy = 0.0;
        bool falling = true;
        for (int j = 0; j < span; ++j) {
            const double y = envelope[i + static_cast<size_t>(j)];
            if (j > 0 && y > envelope[i + static_cast<size_t>(j) - 1] + 1.5) falling = false;
            sx += j;
            sy += y;
            sxx += static_cast<double>(j) * j;
            sxy += j * y;
        }
        if (!falling || envelope[i + static_cast<size_t>(span) - 1] < floorDb + 10.0) continue;
        const double slope = (span * sxy - sx * sy) / (span * sxx - sx * sx);
        const double rate = -slope * framesPerSecond;
        if (rate > 5.0) rates.push_back(rate);
    }
    if (rates.size() < 8) return 0.0;
    std::sort(rates.begin(), rates.end());
    const double fastest = rates[static_cast<size_t>(0.9 * static_cast<double>(rates.size() - 1))];
    return std::clamp(60.0 / fastest, 0.2, 1.2);
}

}

DereverbResult dereverberate(std::vector<float> &x, int32_t sampleRate, float amount) {
    DereverbResult result;
    amount = std::clamp(amount, 0.0f, 1.0f);
    const int64_t n = static_cast<int64_t>(x.size());
    if (amount <= 0.01f || n < static_cast<int64_t>(sampleRate)) return result;

    const Fft fft(kFft);
    std::vector<float> window(kFft);
    for (int i = 0; i < kFft; ++i) window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / kFft));

    const double estimated = estimateRt60(x, sampleRate);
    const double nominal = 0.3 + 0.2 * amount;
    const double rt60 = estimated > 0.0 ? std::min(estimated, nominal) : nominal;
    result.rt60 = static_cast<float>(estimated);
    const double hopSeconds = static_cast<double>(kHop) / sampleRate;
    const int lag = std::max(1, static_cast<int>(std::lround(0.08 / hopSeconds)));
    const double overSubtraction = 0.8 + 0.7 * amount;
    const float minGain = static_cast<float>(std::pow(10.0, -(3.0 + 9.0 * amount) / 20.0));
    const double smoothing = 0.55;

    std::vector<double> decay(kBins);
    for (int k = 0; k < kBins; ++k) {
        const double f = static_cast<double>(k) * sampleRate / kFft;
        const double delta = 3.0 * std::log(10.0) / roomDecay(std::max(f, 20.0), rt60);
        decay[static_cast<size_t>(k)] = std::exp(-2.0 * delta * lag * hopSeconds);
    }

    const int64_t frames = (n + kFft) / kHop + 1;
    const int64_t offset = -kFft;
    const int history = lag + 1;
    std::vector<std::vector<double>> past(static_cast<size_t>(history), std::vector<double>(kBins, 0.0));
    std::vector<double> smoothedPower(kBins, 0.0);
    std::vector<float> previousGain(kBins, 1.0f);
    std::vector<float> gain(kBins, 1.0f);
    std::vector<float> rawGain(kBins, 1.0f);
    std::vector<std::complex<float>> buffer(kFft);
    std::vector<float> output(static_cast<size_t>(n), 0.0f);
    double inputEnergy = 0.0;
    double outputEnergy = 0.0;

    for (int64_t t = 0; t < frames; ++t) {
        const int64_t start = offset + t * kHop;
        for (int i = 0; i < kFft; ++i) {
            const int64_t idx = start + i;
            const float s = (idx >= 0 && idx < n) ? x[static_cast<size_t>(idx)] : 0.0f;
            buffer[static_cast<size_t>(i)] = {s * window[static_cast<size_t>(i)], 0.0f};
        }
        fft.forward(buffer);

        auto &current = past[static_cast<size_t>(t % history)];
        const auto &delayed = past[static_cast<size_t>((t + 1) % history)];
        for (int k = 0; k < kBins; ++k) {
            const size_t kk = static_cast<size_t>(k);
            const double p = std::norm(buffer[kk]);
            smoothedPower[kk] = smoothing * smoothedPower[kk] + (1.0 - smoothing) * p;
            const double late = t >= lag ? decay[kk] * delayed[kk] : 0.0;
            current[kk] = smoothedPower[kk];
            float g = 1.0f;
            if (smoothedPower[kk] > 1e-24) {
                g = static_cast<float>(std::max(0.0, 1.0 - overSubtraction * late / smoothedPower[kk]));
            }
            g = std::max(g, minGain);
            rawGain[kk] = g;
        }
        for (int k = 0; k < kBins; ++k) {
            double acc = 0.0;
            double total = 0.0;
            for (int dk = -2; dk <= 2; ++dk) {
                const int b = k + dk;
                if (b < 0 || b >= kBins) continue;
                const double w = 3.0 - std::abs(dk);
                acc += w * rawGain[static_cast<size_t>(b)];
                total += w;
            }
            const float g = static_cast<float>(acc / total);
            const float blended = 0.6f * g + 0.4f * previousGain[static_cast<size_t>(k)];
            previousGain[static_cast<size_t>(k)] = g;
            gain[static_cast<size_t>(k)] = 1.0f - amount * (1.0f - blended);
        }

        for (int k = 0; k < kBins; ++k) {
            const size_t kk = static_cast<size_t>(k);
            inputEnergy += std::norm(buffer[kk]);
            buffer[kk] *= gain[kk];
            outputEnergy += std::norm(buffer[kk]);
            if (k > 0 && k < kFft / 2) buffer[static_cast<size_t>(kFft - k)] = std::conj(buffer[kk]);
        }
        fft.inverse(buffer);
        for (int i = 0; i < kFft; ++i) {
            const int64_t idx = start + i;
            if (idx < 0 || idx >= n) continue;
            output[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].real() * window[static_cast<size_t>(i)];
        }
    }

    const float norm = static_cast<float>(static_cast<double>(kHop) / (0.375 * kFft));
    for (int64_t i = 0; i < n; ++i) {
        const float v = output[static_cast<size_t>(i)] * norm;
        x[static_cast<size_t>(i)] = std::isfinite(v) ? v : 0.0f;
    }
    result.applied = true;
    result.reductionDb = inputEnergy > 0.0 ? static_cast<float>(10.0 * std::log10(outputEnergy / inputEnergy)) : 0.0f;
    return result;
}
