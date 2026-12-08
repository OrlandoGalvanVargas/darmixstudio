#include "Dsp.h"

#include <utility>

namespace {
constexpr double kPi = 3.14159265358979323846;
}

Fft::Fft(int size) : mSize(size), mBitReverse(static_cast<size_t>(size)), mTwiddles(static_cast<size_t>(size / 2)) {
    int bits = 0;
    while ((1 << bits) < size) ++bits;
    for (int i = 0; i < size; ++i) {
        int r = 0;
        for (int b = 0; b < bits; ++b) {
            if (i & (1 << b)) r |= 1 << (bits - 1 - b);
        }
        mBitReverse[static_cast<size_t>(i)] = r;
    }
    for (int k = 0; k < size / 2; ++k) {
        const double angle = -2.0 * kPi * k / size;
        mTwiddles[static_cast<size_t>(k)] = {static_cast<float>(std::cos(angle)), static_cast<float>(std::sin(angle))};
    }
}

void Fft::transform(std::vector<std::complex<float>> &data, bool inverse) const {
    const int n = mSize;
    for (int i = 0; i < n; ++i) {
        const int j = mBitReverse[static_cast<size_t>(i)];
        if (j > i) std::swap(data[static_cast<size_t>(i)], data[static_cast<size_t>(j)]);
    }
    for (int length = 2; length <= n; length <<= 1) {
        const int half = length >> 1;
        const int step = n / length;
        for (int start = 0; start < n; start += length) {
            for (int k = 0; k < half; ++k) {
                std::complex<float> w = mTwiddles[static_cast<size_t>(k * step)];
                if (inverse) w = std::conj(w);
                std::complex<float> &a = data[static_cast<size_t>(start + k)];
                std::complex<float> &b = data[static_cast<size_t>(start + k + half)];
                const std::complex<float> t = w * b;
                b = a - t;
                a = a + t;
            }
        }
    }
    if (inverse) {
        const float scale = 1.0f / static_cast<float>(n);
        for (auto &v : data) v *= scale;
    }
}

namespace BiquadDesign {

BiquadCoefficients highPass(double sampleRate, double frequency, double q) {
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosW = std::cos(w0);
    const double a0 = 1.0 + alpha;
    BiquadCoefficients c;
    c.b0 = (1.0 + cosW) / 2.0 / a0;
    c.b1 = -(1.0 + cosW) / a0;
    c.b2 = c.b0;
    c.a1 = -2.0 * cosW / a0;
    c.a2 = (1.0 - alpha) / a0;
    return c;
}

BiquadCoefficients lowPass(double sampleRate, double frequency, double q) {
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosW = std::cos(w0);
    const double a0 = 1.0 + alpha;
    BiquadCoefficients c;
    c.b0 = (1.0 - cosW) / 2.0 / a0;
    c.b1 = (1.0 - cosW) / a0;
    c.b2 = c.b0;
    c.a1 = -2.0 * cosW / a0;
    c.a2 = (1.0 - alpha) / a0;
    return c;
}

BiquadCoefficients peaking(double sampleRate, double frequency, double gainDb, double q) {
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cosW = std::cos(w0);
    const double a0 = 1.0 + alpha / a;
    BiquadCoefficients c;
    c.b0 = (1.0 + alpha * a) / a0;
    c.b1 = -2.0 * cosW / a0;
    c.b2 = (1.0 - alpha * a) / a0;
    c.a1 = -2.0 * cosW / a0;
    c.a2 = (1.0 - alpha / a) / a0;
    return c;
}

BiquadCoefficients lowShelf(double sampleRate, double frequency, double gainDb, double slope) {
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double cosW = std::cos(w0);
    const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0);
    const double sqrtA = 2.0 * std::sqrt(a) * alpha;
    const double a0 = (a + 1.0) + (a - 1.0) * cosW + sqrtA;
    BiquadCoefficients c;
    c.b0 = a * ((a + 1.0) - (a - 1.0) * cosW + sqrtA) / a0;
    c.b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW) / a0;
    c.b2 = a * ((a + 1.0) - (a - 1.0) * cosW - sqrtA) / a0;
    c.a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW) / a0;
    c.a2 = ((a + 1.0) + (a - 1.0) * cosW - sqrtA) / a0;
    return c;
}

BiquadCoefficients highShelf(double sampleRate, double frequency, double gainDb, double slope) {
    const double a = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double cosW = std::cos(w0);
    const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0);
    const double sqrtA = 2.0 * std::sqrt(a) * alpha;
    const double a0 = (a + 1.0) - (a - 1.0) * cosW + sqrtA;
    BiquadCoefficients c;
    c.b0 = a * ((a + 1.0) + (a - 1.0) * cosW + sqrtA) / a0;
    c.b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW) / a0;
    c.b2 = a * ((a + 1.0) + (a - 1.0) * cosW - sqrtA) / a0;
    c.a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW) / a0;
    c.a2 = ((a + 1.0) - (a - 1.0) * cosW - sqrtA) / a0;
    return c;
}

double magnitudeDb(const BiquadCoefficients &c, double sampleRate, double frequency) {
    const double w = 2.0 * kPi * frequency / sampleRate;
    const std::complex<double> z1 = std::polar(1.0, -w);
    const std::complex<double> z2 = z1 * z1;
    const std::complex<double> h = (c.b0 + c.b1 * z1 + c.b2 * z2) / (1.0 + c.a1 * z1 + c.a2 * z2);
    return 20.0 * std::log10(std::abs(h));
}

}
