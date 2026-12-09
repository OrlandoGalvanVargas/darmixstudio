#include "Octave.h"

#include <algorithm>
#include <cmath>
#include <complex>

#include "Dsp.h"

namespace {

constexpr double kPi = 3.14159265358979323846;

float wrapPhase(float p) {
    const auto twoPi = static_cast<float>(2.0 * kPi);
    p -= twoPi * std::floor((p + static_cast<float>(kPi)) / twoPi);
    return p;
}

}

std::vector<float> octaveUp(const std::vector<float> &input, int32_t sampleRate) {
    const auto length = static_cast<int64_t>(input.size());
    if (length == 0) return {};
    constexpr int n = 4096;
    constexpr int analysisHop = 512;
    constexpr int synthesisHop = 1024;
    constexpr int bins = n / 2 + 1;

    std::vector<float> source(input.size());
    {
        Biquad a;
        Biquad b;
        a.set(BiquadDesign::lowPass(sampleRate, 2600.0, 0.707));
        b.set(BiquadDesign::lowPass(sampleRate, 2600.0, 0.707));
        for (size_t i = 0; i < input.size(); ++i) source[i] = b.process(a.process(input[i]));
        a.reset();
        b.reset();
        for (size_t i = input.size(); i-- > 0;) source[i] = b.process(a.process(source[i]));
    }

    std::vector<float> window(n);
    for (int i = 0; i < n; ++i) window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));

    const int64_t frames = length / analysisHop + 2;
    const int64_t stretchedLength = 2 * length + n;
    std::vector<float> stretched(static_cast<size_t>(stretchedLength) + static_cast<size_t>(n), 0.0f);
    std::vector<float> norm(stretched.size(), 0.0f);

    Fft fft(n);
    std::vector<std::complex<float>> buffer(n);
    std::vector<float> magnitude(bins);
    std::vector<float> phase(bins);
    std::vector<float> previousPhase(bins, 0.0f);
    std::vector<float> synthPhase(bins, 0.0f);
    std::vector<float> outPhase(bins);
    std::vector<int> peakOf(bins);
    bool first = true;

    for (int64_t m = 0; m < frames; ++m) {
        const int64_t center = m * analysisHop;
        const int64_t begin = center - n / 2;
        float energy = 0.0f;
        for (int i = 0; i < n; ++i) {
            const int64_t idx = begin + i;
            const float v = (idx >= 0 && idx < length) ? source[static_cast<size_t>(idx)] : 0.0f;
            buffer[static_cast<size_t>(i)] = {v * window[static_cast<size_t>(i)], 0.0f};
            energy += v * v;
        }
        fft.forward(buffer);
        for (int k = 0; k < bins; ++k) {
            magnitude[static_cast<size_t>(k)] = std::abs(buffer[static_cast<size_t>(k)]);
            phase[static_cast<size_t>(k)] = std::arg(buffer[static_cast<size_t>(k)]);
        }
        for (int k = 0; k < bins; ++k) {
            const float omega = static_cast<float>(2.0 * kPi * k / n);
            if (first) {
                synthPhase[static_cast<size_t>(k)] = phase[static_cast<size_t>(k)];
            } else {
                const float delta = wrapPhase(phase[static_cast<size_t>(k)] - previousPhase[static_cast<size_t>(k)] -
                                              omega * static_cast<float>(analysisHop));
                const float instant = omega + delta / static_cast<float>(analysisHop);
                synthPhase[static_cast<size_t>(k)] = wrapPhase(synthPhase[static_cast<size_t>(k)] +
                                                               instant * static_cast<float>(synthesisHop));
            }
        }
        int lastPeak = 0;
        for (int k = 0; k < bins; ++k) {
            const float c = magnitude[static_cast<size_t>(k)];
            const float l = k > 0 ? magnitude[static_cast<size_t>(k - 1)] : -1.0f;
            const float r = k + 1 < bins ? magnitude[static_cast<size_t>(k + 1)] : -1.0f;
            const float l2 = k > 1 ? magnitude[static_cast<size_t>(k - 2)] : -1.0f;
            const float r2 = k + 2 < bins ? magnitude[static_cast<size_t>(k + 2)] : -1.0f;
            if (c > l && c >= r && c > l2 && c >= r2) lastPeak = k;
            peakOf[static_cast<size_t>(k)] = lastPeak;
        }
        int nextPeak = bins - 1;
        for (int k = bins - 1; k >= 0; --k) {
            const int p = peakOf[static_cast<size_t>(k)];
            if (p == k) nextPeak = k;
            const int chosen = (k - p <= nextPeak - k || nextPeak < k) ? p : nextPeak;
            outPhase[static_cast<size_t>(k)] = synthPhase[static_cast<size_t>(chosen)] +
                                               (phase[static_cast<size_t>(k)] - phase[static_cast<size_t>(chosen)]);
        }
        for (int k = 0; k < bins; ++k) synthPhase[static_cast<size_t>(k)] = outPhase[static_cast<size_t>(k)];
        previousPhase = phase;
        first = false;

        if (energy <= 1e-12f) {
            continue;
        }
        for (int k = 0; k < bins; ++k) {
            const std::complex<float> v = std::polar(magnitude[static_cast<size_t>(k)], outPhase[static_cast<size_t>(k)]);
            buffer[static_cast<size_t>(k)] = v;
            if (k > 0 && k < n / 2) buffer[static_cast<size_t>(n - k)] = std::conj(v);
        }
        fft.inverse(buffer);
        const int64_t outBegin = 2 * center - n / 2 + n / 2;
        for (int i = 0; i < n; ++i) {
            const int64_t idx = outBegin + i;
            if (idx < 0 || idx >= static_cast<int64_t>(stretched.size())) continue;
            const float w = window[static_cast<size_t>(i)];
            stretched[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].real() * w;
            norm[static_cast<size_t>(idx)] += w * w;
        }
    }
    float normMax = 0.0f;
    for (float v : norm) normMax = std::max(normMax, v);
    const float floorNorm = normMax * 0.1f;
    for (size_t i = 0; i < stretched.size(); ++i) stretched[i] /= std::max(norm[i], floorNorm);

    constexpr int taps = 95;
    std::vector<float> kernel(taps);
    float sum = 0.0f;
    for (int i = 0; i < taps; ++i) {
        const double t = i - (taps - 1) / 2.0;
        const double sinc = t == 0.0 ? 1.0 : std::sin(kPi * 0.45 * t) / (kPi * 0.45 * t);
        const double w = 0.42 - 0.5 * std::cos(2.0 * kPi * i / (taps - 1)) + 0.08 * std::cos(4.0 * kPi * i / (taps - 1));
        kernel[static_cast<size_t>(i)] = static_cast<float>(sinc * w);
        sum += kernel[static_cast<size_t>(i)];
    }
    for (float &k : kernel) k /= sum;

    std::vector<float> out(input.size(), 0.0f);
    const int64_t offset = n / 2;
    const int half = (taps - 1) / 2;
    for (int64_t i = 0; i < length; ++i) {
        const int64_t c = 2 * i + offset;
        float acc = 0.0f;
        for (int t = 0; t < taps; ++t) {
            const int64_t idx = c + t - half;
            if (idx >= 0 && idx < static_cast<int64_t>(stretched.size())) acc += kernel[static_cast<size_t>(t)] * stretched[static_cast<size_t>(idx)];
        }
        out[static_cast<size_t>(i)] = acc;
    }
    return out;
}
