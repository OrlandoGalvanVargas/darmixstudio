#include "Amp.h"

#include <algorithm>
#include <cmath>
#include <complex>

namespace {

constexpr double kPi = 3.14159265358979323846;

float dbToGain(float db) { return std::pow(10.0f, db / 20.0f); }

constexpr std::array<std::array<float, 6>, kAmpModelCount> kLoudness = {{
    {0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f},
    {-0.9f, 1.7f, 4.2f, 6.5f, 8.5f, 10.3f},
    {1.6f, 5.4f, 8.8f, 11.5f, 13.5f, 14.9f},
    {8.0f, 9.9f, 11.1f, 11.7f, 12.1f, 12.3f},
    {6.8f, 9.5f, 11.2f, 12.2f, 12.6f, 12.9f},
    {8.7f, 11.0f, 12.5f, 13.6f, 14.3f, 14.8f},
    {3.3f, 6.8f, 9.4f, 11.2f, 12.3f, 13.1f},
    {8.9f, 10.2f, 10.9f, 11.3f, 11.5f, 11.7f},
    {0.6f, 0.6f, 0.6f, 0.6f, 0.6f, 0.6f}
}};

float loudnessDb(int32_t model, float gain) {
    const auto &row = kLoudness[static_cast<size_t>(std::clamp(model, 0, kAmpModelCount - 1))];
    const float pos = std::clamp(gain, 0.0f, 1.0f) * 5.0f;
    const auto i = std::min(static_cast<size_t>(pos), static_cast<size_t>(4));
    const float t = pos - static_cast<float>(i);
    return row[i] + (row[i + 1] - row[i]) * t;
}


double logCosh(double x) {
    const double a = std::fabs(x);
    return a + std::log1p(std::exp(-2.0 * a)) - 0.6931471805599453;
}

float padeTanh(float x) {
    const float x2 = x * x;
    return x * (135135.0f + x2 * (17325.0f + x2 * (378.0f + x2))) / (135135.0f + x2 * (62370.0f + x2 * (3150.0f + 28.0f * x2)));
}

float fastTanh(float x) {
    constexpr float kEdge = 4.97f;
    static const float kScale = 1.0f / padeTanh(kEdge);
    if (x >= kEdge) return 1.0f;
    if (x <= -kEdge) return -1.0f;
    return padeTanh(x) * kScale;
}

float adaaTanh(float x, float &previous) {
    const double d = static_cast<double>(x) - static_cast<double>(previous);
    double y;
    if (std::fabs(d) < 1e-4) {
        y = std::tanh(0.5 * (static_cast<double>(x) + static_cast<double>(previous)));
    } else {
        y = (logCosh(x) - logCosh(previous)) / d;
    }
    previous = x;
    return static_cast<float>(y);
}

double cubicClip(double x) {
    if (x >= 1.0) return 1.0;
    if (x <= -1.0) return -1.0;
    return 1.5 * (x - x * x * x / 3.0);
}

double cubicIntegral(double x) {
    const double a = std::fabs(x);
    if (a >= 1.0) return a - 0.375;
    return 1.5 * (0.5 * x * x - x * x * x * x / 12.0);
}

float adaaCubic(float x, float &previous) {
    const double d = static_cast<double>(x) - static_cast<double>(previous);
    double y;
    if (std::fabs(d) < 1e-5) {
        y = cubicClip(0.5 * (static_cast<double>(x) + static_cast<double>(previous)));
    } else {
        y = (cubicIntegral(x) - cubicIntegral(previous)) / d;
    }
    previous = x;
    return static_cast<float>(y);
}

constexpr double k = 1e3;
constexpr double nF = 1e-9;
constexpr double pF = 1e-12;

const std::array<double, 7> kStackTwin = {250 * k, 250 * k, 10 * k, 100 * k, 120 * pF, 100 * nF, 47 * nF};
const std::array<double, 7> kStackBassman = {250 * k, 1000 * k, 25 * k, 56 * k, 250 * pF, 20 * nF, 20 * nF};
const std::array<double, 7> kStackMarshall = {220 * k, 1000 * k, 22 * k, 33 * k, 470 * pF, 22 * nF, 22 * nF};
const std::array<double, 7> kStackMesa = {250 * k, 250 * k, 25 * k, 100 * k, 250 * pF, 100 * nF, 47 * nF};
const std::array<double, 7> kStackVox = {1000 * k, 1000 * k, 10 * k, 100 * k, 50 * pF, 22 * nF, 22 * nF};

struct Band {
    int type;
    double frequency;
    double gainDb;
    double q;
};

enum BandType { kHp = 0, kLp = 1, kPeak = 2, kLowShelf = 3, kHighShelf = 4 };

BiquadCoefficients design(const Band &b, double sr) {
    const double f = std::min(b.frequency, 0.45 * sr);
    switch (b.type) {
        case kHp:
            return BiquadDesign::highPass(sr, f, b.q);
        case kLp:
            return BiquadDesign::lowPass(sr, f, b.q);
        case kLowShelf:
            return BiquadDesign::lowShelf(sr, f, b.gainDb, b.q);
        case kHighShelf:
            return BiquadDesign::highShelf(sr, f, b.gainDb, b.q);
        default:
            return BiquadDesign::peaking(sr, f, b.gainDb, b.q);
    }
}

const Band kCabFender[] = {{kHp, 70, 0, 0.707}, {kPeak, 110, 1.5, 1.0}, {kPeak, 3000, 1.0, 1.2}, {kPeak, 5000, 0.5, 2.0}, {kLp, 7000, 0, 0.707}, {kLp, 9000, 0, 0.5}};
const Band kCabBassman[] = {{kHp, 60, 0, 0.707}, {kPeak, 120, 2.0, 1.0}, {kPeak, 2500, 2.5, 1.0}, {kLp, 6000, 0, 0.707}, {kLp, 8000, 0, 0.5}};
const Band kCabVox[] = {{kHp, 85, 0, 0.707}, {kPeak, 130, 1.5, 1.0}, {kPeak, 500, -2.0, 0.9}, {kPeak, 2400, 4.0, 1.1}, {kPeak, 4200, 2.0, 2.0}, {kLp, 6800, 0, 0.707}};
const Band kCabGreenback[] = {{kHp, 80, 0, 0.707}, {kPeak, 110, 4.0, 1.2}, {kPeak, 450, -3.0, 1.0}, {kPeak, 2000, 3.0, 1.2}, {kPeak, 3600, 2.0, 2.0}, {kLp, 5000, 0, 0.9}};
const Band kCabV30[] = {{kHp, 75, 0, 0.707}, {kPeak, 105, 4.0, 1.2}, {kPeak, 400, -3.0, 1.0}, {kPeak, 2600, 5.0, 1.3}, {kLp, 5500, 0, 0.8}, {kLp, 7000, 0, 0.5}};
const Band kCabG12T[] = {{kHp, 80, 0, 0.707}, {kPeak, 110, 3.0, 1.2}, {kPeak, 700, -2.0, 1.0}, {kPeak, 3000, 2.5, 1.2}, {kPeak, 5000, 2.0, 2.0}, {kLp, 6500, 0, 0.707}};
const Band kCabJc[] = {{kHp, 70, 0, 0.707}, {kPeak, 100, 1.0, 1.0}, {kPeak, 3500, 2.0, 1.0}, {kLp, 8000, 0, 0.707}};

template <size_t N>
int loadBands(std::array<Biquad, N> &target, const Band *bands, int count, double sr) {
    const int n = std::min<int>(count, static_cast<int>(N));
    for (int i = 0; i < n; ++i) target[static_cast<size_t>(i)].set(design(bands[i], sr));
    return n;
}

}

void ToneStack::design(double sampleRate, const std::array<double, 7> &parts, double treble, double mid, double bassControl) {
    const double R1 = parts[0], R2 = parts[1], R3 = parts[2], R4 = parts[3];
    const double C1 = parts[4], C2 = parts[5], C3 = parts[6];
    const double t = std::clamp(treble, 0.0, 1.0);
    const double m = std::clamp(mid, 0.0, 1.0);
    const double l = std::exp((std::clamp(bassControl, 0.0, 1.0) - 1.0) * 3.4);

    const double b1 = t * C1 * R1 + m * C3 * R3 + l * (C1 * R2 + C2 * R2) + (C1 * R3 + C2 * R3);
    const double b2 = t * (C1 * C2 * R1 * R4 + C1 * C3 * R1 * R4) - m * m * (C1 * C3 * R3 * R3 + C2 * C3 * R3 * R3) +
                      m * (C1 * C3 * R1 * R3 + C1 * C3 * R3 * R3 + C2 * C3 * R3 * R3) +
                      l * (C1 * C2 * R1 * R2 + C1 * C2 * R2 * R4 + C1 * C3 * R2 * R4) +
                      l * m * (C1 * C3 * R2 * R3 + C2 * C3 * R2 * R3) + (C1 * C2 * R1 * R3 + C1 * C2 * R3 * R4 + C1 * C3 * R3 * R4);
    const double b3 = l * m * (C1 * C2 * C3 * R1 * R2 * R3 + C1 * C2 * C3 * R2 * R3 * R4) -
                      m * m * (C1 * C2 * C3 * R1 * R3 * R3 + C1 * C2 * C3 * R3 * R3 * R4) +
                      m * (C1 * C2 * C3 * R1 * R3 * R3 + C1 * C2 * C3 * R3 * R3 * R4) + t * C1 * C2 * C3 * R1 * R3 * R4 -
                      t * m * C1 * C2 * C3 * R1 * R3 * R4 + t * l * C1 * C2 * C3 * R1 * R2 * R4;
    const double a1 = (C1 * R1 + C1 * R3 + C2 * R3 + C2 * R4 + C3 * R4) + m * C3 * R3 + l * (C1 * R2 + C2 * R2);
    const double a2 = m * (C1 * C3 * R1 * R3 - C2 * C3 * R3 * R4 + C1 * C3 * R3 * R3 + C2 * C3 * R3 * R3) +
                      l * m * (C1 * C3 * R2 * R3 + C2 * C3 * R2 * R3) - m * m * (C1 * C3 * R3 * R3 + C2 * C3 * R3 * R3) +
                      l * (C1 * C2 * R2 * R4 + C1 * C2 * R1 * R2 + C1 * C3 * R2 * R4 + C2 * C3 * R2 * R4) +
                      (C1 * C2 * R1 * R4 + C1 * C3 * R1 * R4 + C1 * C2 * R3 * R4 + C1 * C2 * R1 * R3 + C1 * C3 * R3 * R4 + C2 * C3 * R3 * R4);
    const double a3 = l * m * (C1 * C2 * C3 * R1 * R2 * R3 + C1 * C2 * C3 * R2 * R3 * R4) -
                      m * m * (C1 * C2 * C3 * R1 * R3 * R3 + C1 * C2 * C3 * R3 * R3 * R4) +
                      m * (C1 * C2 * C3 * R3 * R3 * R4 + C1 * C2 * C3 * R1 * R3 * R3 - C1 * C2 * C3 * R1 * R3 * R4) +
                      l * C1 * C2 * C3 * R1 * R2 * R4 + C1 * C2 * C3 * R1 * R3 * R4;

    const double c = 2.0 * sampleRate;
    const std::array<double, 4> num = {0.0, b1, b2, b3};
    const std::array<double, 4> den = {1.0, a1, a2, a3};
    std::array<double, 4> B{};
    std::array<double, 4> A{};
    for (int p = 0; p < 4; ++p) {
        std::array<double, 4> poly = {1.0, 0.0, 0.0, 0.0};
        int degree = 0;
        for (int i = 0; i < p; ++i) {
            for (int j = degree + 1; j > 0; --j) poly[static_cast<size_t>(j)] = poly[static_cast<size_t>(j)] - poly[static_cast<size_t>(j - 1)];
            ++degree;
        }
        for (int i = 0; i < 3 - p; ++i) {
            for (int j = degree + 1; j > 0; --j) poly[static_cast<size_t>(j)] = poly[static_cast<size_t>(j)] + poly[static_cast<size_t>(j - 1)];
            ++degree;
        }
        const double scale = std::pow(c, p);
        for (int j = 0; j < 4; ++j) {
            B[static_cast<size_t>(j)] += num[static_cast<size_t>(p)] * scale * poly[static_cast<size_t>(j)];
            A[static_cast<size_t>(j)] += den[static_cast<size_t>(p)] * scale * poly[static_cast<size_t>(j)];
        }
    }
    for (int j = 0; j < 4; ++j) {
        mB[static_cast<size_t>(j)] = B[static_cast<size_t>(j)] / A[0];
        mA[static_cast<size_t>(j)] = A[static_cast<size_t>(j)] / A[0];
    }
}

float ToneStack::process(float input) {
    const double x = input;
    const double y = mB[0] * x + mZ[0];
    mZ[0] = mB[1] * x - mA[1] * y + mZ[1];
    mZ[1] = mB[2] * x - mA[2] * y + mZ[2];
    mZ[2] = mB[3] * x - mA[3] * y;
    return static_cast<float>(y);
}

void HalfbandResampler::prepare() {
    const int center = (kTaps - 1) / 2;
    const double beta = 8.0;
    auto bessel = [](double v) {
        double sum = 1.0;
        double term = 1.0;
        for (int i = 1; i < 30; ++i) {
            term *= (v / (2.0 * i)) * (v / (2.0 * i));
            sum += term;
        }
        return sum;
    };
    double total = 0.0;
    for (int n = 0; n < kTaps; ++n) {
        const double t = n - center;
        const double sinc = t == 0.0 ? 0.5 : std::sin(kPi * 0.5 * t) / (kPi * t);
        const double r = t / center;
        const double w = bessel(beta * std::sqrt(std::max(0.0, 1.0 - r * r))) / bessel(beta);
        mCoefficients[static_cast<size_t>(n)] = static_cast<float>(sinc * w);
        total += sinc * w;
    }
    for (float &c : mCoefficients) c = static_cast<float>(c / total);
    mActiveCount = 0;
    for (int n = 0; n < kTaps; ++n) {
        if (std::fabs(mCoefficients[static_cast<size_t>(n)]) > 1e-9f) mActive[static_cast<size_t>(mActiveCount++)] = n;
    }
    reset();
}

void HalfbandResampler::reset() {
    mUpHistory.fill(0.0f);
    mDownHistory.fill(0.0f);
    mUpIndex = 0;
    mDownIndex = 0;
}

void HalfbandResampler::up(float x, float &y0, float &y1) {
    auto push = [&](float v) {
        mUpIndex = (mUpIndex + kTaps - 1) % kTaps;
        mUpHistory[static_cast<size_t>(mUpIndex)] = v;
        mUpHistory[static_cast<size_t>(mUpIndex + kTaps)] = v;
        float acc = 0.0f;
        const float *h = &mUpHistory[static_cast<size_t>(mUpIndex)];
        for (int j = 0; j < mActiveCount; ++j) {
            const int i = mActive[static_cast<size_t>(j)];
            acc += mCoefficients[static_cast<size_t>(i)] * h[i];
        }
        return acc;
    };
    y0 = push(2.0f * x);
    y1 = push(0.0f);
}

float HalfbandResampler::down(float x0, float x1) {
    auto push = [&](float v) {
        mDownIndex = (mDownIndex + kTaps - 1) % kTaps;
        mDownHistory[static_cast<size_t>(mDownIndex)] = v;
        mDownHistory[static_cast<size_t>(mDownIndex + kTaps)] = v;
    };
    push(x0);
    push(x1);
    float acc = 0.0f;
    const float *h = &mDownHistory[static_cast<size_t>(mDownIndex)];
    for (int j = 0; j < mActiveCount; ++j) {
        const int i = mActive[static_cast<size_t>(j)];
        acc += mCoefficients[static_cast<size_t>(i)] * h[i];
    }
    return acc;
}

void Oversampler::prepare() {
    mOuter.prepare();
    mInner.prepare();
}

void Oversampler::reset() {
    mOuter.reset();
    mInner.reset();
}

void Oversampler::up(float x, std::array<float, kFactor> &out) {
    float a;
    float b;
    mOuter.up(x, a, b);
    mInner.up(a, out[0], out[1]);
    mInner.up(b, out[2], out[3]);
}

float Oversampler::down(const std::array<float, kFactor> &in) {
    const float a = mInner.down(in[0], in[1]);
    const float b = mInner.down(in[2], in[3]);
    return mOuter.down(a, b);
}

void PedalSim::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    mOversampler.prepare();
    reset();
}

void PedalSim::reset() {
    mOversampler.reset();
    for (auto &f : mFilters) f.reset();
    mClipHp.reset();
    mTone.reset();
    mPost.reset();
    mPrevious = 0.0f;
    mPrevious2 = 0.0f;
}

void PedalSim::configure(const PedalControls &controls) {
    const bool changed = controls.model != mControls.model;
    mControls = controls;
    if (changed) reset();
    const double sr = clips() ? static_cast<double>(mSampleRate) * Oversampler::kFactor : static_cast<double>(mSampleRate);
    const float drive = std::clamp(controls.drive, 0.0f, 1.0f);
    const float tone = std::clamp(controls.tone, 0.0f, 1.0f);
    const float levelDb = -12.0f + 24.0f * std::clamp(controls.level, 0.0f, 1.0f);
    mFilterCount = 0;
    switch (controls.model) {
        case kPedalScreamer:
            mClipHp.set(BiquadDesign::highPass(sr, 720.0, 0.5));
            mGain = dbToGain(6.0f + 34.0f * drive);
            mTone.set(BiquadDesign::lowPass(sr, 700.0 + 4300.0 * tone, 0.707));
            mOutput = dbToGain(levelDb - 7.0f);
            break;
        case kPedalFuzz:
            mClipHp.set(BiquadDesign::highPass(sr, 120.0, 0.707));
            mGain = dbToGain(20.0f + 30.0f * drive);
            mTone.set(BiquadDesign::lowPass(sr, 1500.0 + 4500.0 * tone, 0.707));
            mPost.set(BiquadDesign::highPass(sr, 60.0, 0.707));
            mOutput = dbToGain(levelDb - 19.0f);
            break;
        case kPedalTreble: {
            const Band bands[] = {{kHp, 250.0 + 300.0 * (1.0 - tone), 0, 0.707}, {kHighShelf, 1500.0 + 1500.0 * tone, 14.0, 0.8}};
            mFilterCount = loadBands(mFilters, bands, 2, sr);
            mGain = dbToGain(2.0f + 10.0f * drive);
            mOutput = dbToGain(levelDb - 8.6f);
            break;
        }
        case kPedalSixBand: {
            const double depth = 0.5 + drive;
            const double tilt = (tone - 0.5) * 6.0;
            const Band bands[] = {{kPeak, 100, 4.0 * depth, 1.0},
                                  {kPeak, 200, 2.0 * depth, 1.0},
                                  {kPeak, 400, -5.0 * depth, 0.7},
                                  {kPeak, 800, 5.0 * depth, 2.0},
                                  {kPeak, 1600, 2.0 * depth + tilt * 0.5, 1.0},
                                  {kPeak, 3200, 5.0 * depth + tilt, 1.0}};
            mFilterCount = loadBands(mFilters, bands, 6, sr);
            mGain = 1.0f;
            mOutput = dbToGain(levelDb - 1.7f);
            break;
        }
        default:
            break;
    }
}

float PedalSim::process(float x) {
    if (!clips()) return processCore(x);
    std::array<float, Oversampler::kFactor> buffer{};
    mOversampler.up(x, buffer);
    for (float &v : buffer) v = processCore(v);
    return mOversampler.down(buffer);
}

float PedalSim::processCore(float x) {
    switch (mControls.model) {
        case kPedalScreamer: {
            const float mid = mClipHp.process(x);
            const float clipped = adaaTanh(mid * mGain, mPrevious) * 0.5f;
            return mTone.process(x + clipped) * mOutput;
        }
        case kPedalFuzz: {
            const float v = mClipHp.process(x) * mGain;
            const float a = adaaTanh(v + 0.35f, mPrevious) - std::tanh(0.35f);
            const float b = adaaCubic(a * 2.0f, mPrevious2);
            return mPost.process(mTone.process(b)) * mOutput;
        }
        case kPedalTreble: {
            float y = x;
            for (int i = 0; i < mFilterCount; ++i) y = mFilters[static_cast<size_t>(i)].process(y);
            return adaaTanh(y * mGain, mPrevious) / std::max(1.0f, mGain * 0.25f) * mOutput;
        }
        case kPedalSixBand: {
            float y = x;
            for (int i = 0; i < mFilterCount; ++i) y = mFilters[static_cast<size_t>(i)].process(y);
            return y * mOutput;
        }
        default:
            return x;
    }
}

void AmpSim::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    mResampler.prepare();
    reset();
}

void AmpSim::reset() {
    mResampler.reset();
    for (auto &b : mPre) b.reset();
    for (auto &s : mFirst) {
        s.hp.reset();
        s.lp.reset();
        s.adaa = 0.0f;
    }
    for (auto &s : mSecond) {
        s.hp.reset();
        s.lp.reset();
        s.adaa = 0.0f;
    }
    mStack.reset();
    for (auto &b : mEq) b.reset();
    mPresence.reset();
    for (auto &b : mCab) b.reset();
    mPowerAdaa = 0.0f;
    mDcX = 0.0f;
    mDcY = 0.0f;
}

void AmpSim::configure(const AmpControls &controls) {
    const bool changed = controls.model != mControls.model;
    mControls = controls;
    if (changed) reset();
    const int32_t model = controls.model;
    mOversampled = model != kAmpOff && model != kAmpJc120;
    const double sr = mSampleRate;
    const double sr2 = mOversampled ? sr * Oversampler::kFactor : sr;
    const float g = std::clamp(controls.gain, 0.0f, 1.0f);
    const double bass = std::clamp(controls.bass, 0.0f, 1.0f);
    const double mid = std::clamp(controls.mid, 0.0f, 1.0f);
    const double treble = std::clamp(controls.treble, 0.0f, 1.0f);

    auto stage = [&](Stage &s, float db, float bias, bool hard, double hp, double lp) {
        s.gain = dbToGain(db);
        s.bias = bias;
        s.offset = fastTanh(bias);
        s.hard = hard;
        s.hp.set(BiquadDesign::highPass(sr2, hp, 0.6));
        s.lp.set(BiquadDesign::lowPass(sr2, lp, 0.6));
    };
    auto stackFor = [&](const std::array<double, 7> &parts) {
        mUseStack = true;
        mStack.design(sr2, parts, treble, mid, bass);
    };

    mPreCount = 0;
    mFirstCount = 0;
    mSecondCount = 0;
    mUseStack = false;
    mEqCount = 0;
    mCabCount = 0;
    mPower = 0.0f;
    float trimDb = 0.0f;
    float stackMakeupDb = 0.0f;

    switch (model) {
        case kAmpTape: {
            const Band pre[] = {{kHp, 25, 0, 0.707}};
            mPreCount = loadBands(mPre, pre, 1, sr2);
            stage(mFirst[0], 14.0f * g, 0.08f, false, 10.0, 16000.0);
            mFirstCount = 1;
            const Band eq[] = {{kLowShelf, 110, 1.5 + (bass - 0.5) * 8.0, 0.8},
                               {kPeak, 1000, (mid - 0.5) * 8.0, 0.7},
                               {kHighShelf, 4000, (treble - 0.5) * 12.0, 0.7},
                               {kLp, 8000.0 + 8000.0 * treble, 0, 0.6}};
            mEqCount = loadBands(mEq, eq, 4, sr2);
            trimDb = 0.0f;
            break;
        }
        case kAmpTwin: {
            const Band pre[] = {{kHp, 60, 0, 0.707}, {kPeak, 180, -4.0, 0.8}, {kHighShelf, 2500, 1.0, 0.7}};
            mPreCount = loadBands(mPre, pre, 3, sr2);
            stage(mFirst[0], 22.0f * g, 0.12f, false, 20.0, 12000.0);
            mFirstCount = 1;
            stackFor(kStackTwin);
            stackMakeupDb = 6.2f;
            mPower = 1.2f;
            mCabCount = loadBands(mCab, kCabFender, 6, sr);
            trimDb = 9.5f;
            break;
        }
        case kAmpBassman: {
            const Band pre[] = {{kHp, 50, 0, 0.707}, {kPeak, 180, -4.0, 0.8}, {kHighShelf, 2500, 2.0, 0.7}};
            mPreCount = loadBands(mPre, pre, 3, sr2);
            stage(mFirst[0], 6.0f + 26.0f * g, 0.15f, false, 25.0, 9000.0);
            mFirstCount = 1;
            stackFor(kStackBassman);
            stackMakeupDb = 3.5f;
            mPower = 1.6f;
            mCabCount = loadBands(mCab, kCabBassman, 5, sr);
            trimDb = 3.0f;
            break;
        }
        case kAmpAc30: {
            const Band pre[] = {{kHp, 120, 0, 0.707}, {kPeak, 200, -3.0, 0.8}, {kHighShelf, 3000, 1.5, 0.7}};
            mPreCount = loadBands(mPre, pre, 3, sr2);
            stage(mFirst[0], 8.0f + 22.0f * g, 0.1f, false, 40.0, 11000.0);
            mFirstCount = 1;
            mUseStack = true;
            mStack.design(sr2, kStackVox, treble, 0.85, bass);
            const Band eq[] = {{kPeak, 1000, (mid - 0.5) * 12.0, 0.8}};
            mEqCount = loadBands(mEq, eq, 1, sr2);
            stackMakeupDb = 5.9f;
            mPower = 2.2f;
            mCabCount = loadBands(mCab, kCabVox, 6, sr);
            trimDb = 5.0f;
            break;
        }
        case kAmpJcm800: {
            const Band pre[] = {{kHp, 100, 0, 0.707}, {kHighShelf, 2500, 3.0, 0.7}};
            mPreCount = loadBands(mPre, pre, 2, sr2);
            stage(mFirst[0], 10.0f + 18.0f * g, 0.2f, false, 60.0, 10000.0);
            stage(mFirst[1], 6.0f + 14.0f * g, 0.15f, false, 120.0, 7500.0);
            mFirstCount = 2;
            stackFor(kStackMarshall);
            stackMakeupDb = 2.2f;
            mPower = 1.8f;
            mCabCount = loadBands(mCab, kCabGreenback, 6, sr);
            trimDb = 0.0f;
            break;
        }
        case kAmpMarkIIC: {
            const Band pre[] = {{kHp, 80, 0, 0.707}};
            mPreCount = loadBands(mPre, pre, 1, sr2);
            stage(mFirst[0], 10.0f + 10.0f * g, 0.1f, false, 40.0, 12000.0);
            mFirstCount = 1;
            stackFor(kStackMesa);
            stackMakeupDb = 5.0f;
            stage(mSecond[0], 10.0f + 14.0f * g, 0.2f, false, 150.0, 8000.0);
            stage(mSecond[1], 6.0f + 10.0f * g, 0.1f, false, 200.0, 7000.0);
            mSecondCount = 2;
            const Band eq[] = {{kPeak, 80, 2.0, 1.4}, {kPeak, 750, -12.0, 1.0}, {kPeak, 6600, 3.0, 1.4}};
            mEqCount = loadBands(mEq, eq, 3, sr2);
            mPower = 1.5f;
            mCabCount = loadBands(mCab, kCabV30, 6, sr);
            trimDb = -1.0f;
            break;
        }
        case kAmpRandall: {
            const Band pre[] = {{kHp, 90, 0, 0.707}};
            mPreCount = loadBands(mPre, pre, 1, sr2);
            stage(mFirst[0], 14.0f + 16.0f * g, 0.0f, true, 80.0, 9000.0);
            stage(mFirst[1], 8.0f + 14.0f * g, 0.0f, true, 150.0, 7000.0);
            mFirstCount = 2;
            const Band eq[] = {{kLowShelf, 120, (bass - 0.5) * 24.0, 0.7},
                               {kPeak, 650, (mid - 0.5) * 24.0, 0.7},
                               {kHighShelf, 3000, (treble - 0.5) * 24.0, 0.7}};
            mEqCount = loadBands(mEq, eq, 3, sr2);
            mPower = 0.8f;
            mCabCount = loadBands(mCab, kCabG12T, 6, sr);
            trimDb = -5.0f;
            break;
        }
        case kAmpJc120: {
            const Band pre[] = {{kHp, 60, 0, 0.707}, {kHighShelf, 4000, 2.0, 0.7}};
            mPreCount = loadBands(mPre, pre, 2, sr2);
            const Band eq[] = {{kLowShelf, 150, (bass - 0.5) * 20.0, 0.7},
                               {kPeak, 800, (mid - 0.5) * 16.0, 0.7},
                               {kHighShelf, 3500, (treble - 0.5) * 20.0, 0.7}};
            mEqCount = loadBands(mEq, eq, 3, sr2);
            mPower = 0.3f;
            mCabCount = loadBands(mCab, kCabJc, 4, sr);
            trimDb = -0.4f;
            break;
        }
        default:
            break;
    }
    mStackGain = dbToGain(stackMakeupDb);
    mPresence.set(BiquadDesign::highShelf(sr, 3500.0, (std::clamp(controls.presence, 0.0f, 1.0f) - 0.5f) * 12.0f, 0.7));

    mCompensation = 1.0f;
    mLevel = dbToGain(std::clamp(controls.levelDb, -24.0f, 12.0f) + trimDb - loudnessDb(model, g));
}

float AmpSim::runStages(std::array<Stage, 3> &stages, int count, float x) {
    float y = x;
    for (int i = 0; i < count; ++i) {
        Stage &s = stages[static_cast<size_t>(i)];
        const float v = y * s.gain + s.bias;
        y = s.hard ? adaaCubic(v / 1.5f, s.adaa) : fastTanh(v) - s.offset;
        y = s.lp.process(s.hp.process(y));
    }
    return y;
}

float AmpSim::processCore(float x) {
    float y = x;
    for (int i = 0; i < mPreCount; ++i) y = mPre[static_cast<size_t>(i)].process(y);
    y = runStages(mFirst, mFirstCount, y);
    if (mUseStack) y = mStack.process(y) * mStackGain;
    for (int i = 0; i < mEqCount; ++i) y = mEq[static_cast<size_t>(i)].process(y);
    if (mSecondCount > 0) {
        const float norm = 1.0f / std::max(1.0f, mStackGain);
        y = runStages(mSecond, mSecondCount, y * norm);
    }
    if (mPower > 0.0f) y = fastTanh(mPower * y) / mPower;
    return y;
}

float AmpSim::process(float x) {
    if (mControls.model == kAmpOff) return x;
    float y;
    if (mOversampled) {
        std::array<float, Oversampler::kFactor> buffer{};
        mResampler.up(x, buffer);
        for (float &v : buffer) v = processCore(v);
        y = mResampler.down(buffer);
    } else {
        y = processCore(x);
    }
    const float dc = y - mDcX + 0.9985f * mDcY;
    mDcX = y;
    mDcY = dc;
    y = mPresence.process(dc * mCompensation);
    for (int i = 0; i < mCabCount; ++i) y = mCab[static_cast<size_t>(i)].process(y);
    return y * mLevel;
}
