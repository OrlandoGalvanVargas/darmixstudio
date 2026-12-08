#pragma once

#include <cmath>
#include <complex>
#include <cstdint>
#include <vector>

class Fft {
public:
    explicit Fft(int size);

    int size() const { return mSize; }
    void forward(std::vector<std::complex<float>> &data) const { transform(data, false); }
    void inverse(std::vector<std::complex<float>> &data) const { transform(data, true); }

private:
    void transform(std::vector<std::complex<float>> &data, bool inverse) const;

    int mSize;
    std::vector<int> mBitReverse;
    std::vector<std::complex<float>> mTwiddles;
};

struct BiquadCoefficients {
    double b0 = 1.0;
    double b1 = 0.0;
    double b2 = 0.0;
    double a1 = 0.0;
    double a2 = 0.0;
};

class Biquad {
public:
    void set(const BiquadCoefficients &c) { mC = c; }
    void reset() { mZ1 = mZ2 = 0.0; }

    float process(float input) {
        const double x = input;
        const double y = mC.b0 * x + mZ1;
        mZ1 = mC.b1 * x - mC.a1 * y + mZ2;
        mZ2 = mC.b2 * x - mC.a2 * y;
        return static_cast<float>(y);
    }

private:
    BiquadCoefficients mC;
    double mZ1 = 0.0;
    double mZ2 = 0.0;
};

namespace BiquadDesign {
BiquadCoefficients highPass(double sampleRate, double frequency, double q);
BiquadCoefficients lowPass(double sampleRate, double frequency, double q);
BiquadCoefficients peaking(double sampleRate, double frequency, double gainDb, double q);
BiquadCoefficients lowShelf(double sampleRate, double frequency, double gainDb, double slope);
BiquadCoefficients highShelf(double sampleRate, double frequency, double gainDb, double slope);
double magnitudeDb(const BiquadCoefficients &c, double sampleRate, double frequency);
}
