#include "Guitar.h"

#include <algorithm>
#include <cmath>

namespace {

constexpr double kTwoPi = 6.283185307179586;
constexpr float kReferenceTilt = -10.0f;
constexpr float kTiltMin = -9.0f;
constexpr float kTiltMax = 6.0f;
constexpr float kTiltGate = 0.003f;
constexpr float kClickRatio = 3.0f;
constexpr float kCrest = 6.0f;

enum BandKind { kHp, kLp, kPeak, kLowShelf, kHighShelf };

struct Band {
    BandKind kind;
    double frequency;
    double gainDb;
    double q;
};

struct Spec {
    bool electric;
    bool twelve;
    float exciter;
    float outputDb;
    float sustain;
    std::array<Band, 6> bands;
    int count;
    float trimDb;
    float presence = 0.0f;
};

const Band kElectricBase[] = {
    {kHp, 75, 0, 0.707},
    {kPeak, 110, 5.0, 1.0},
    {kPeak, 220, -5.0, 0.7},
    {kPeak, 350, -3.0, 1.0},
    {kHighShelf, 2500, 2.0, 0.7}};

const Band kSteelBase[] = {
    {kPeak, 300, -3.0, 0.8},
    {kPeak, 7000, 2.0, 1.2},
    {kLp, 13000, 0, 0.6}};

Spec specFor(int32_t type) {
    switch (type) {
        case kGuitarDreadnought:
            return {false, false, 0.6f, 0.0f, 0.0f, {{{kPeak, 100, 3.0, 1.2}, {kPeak, 450, -2.0, 1.0}, {kPeak, 2500, 1.5, 1.0}}}, 3, 1.36f, 2.20f};
        case kGuitarTwelveAcoustic:
            return {false, true, 0.7f, 0.0f, 0.0f, {{{kPeak, 200, -2.0, 1.0}, {kPeak, 5000, 3.0, 0.9}}}, 2, 3.02f, 2.46f};
        case kGuitarJumbo:
            return {false, false, 0.5f, 0.0f, 0.0f, {{{kPeak, 90, 4.0, 1.0}, {kPeak, 180, 2.0, 1.0}, {kPeak, 1200, 1.0, 1.0}}}, 3, 0.78f, 3.51f};
        case kGuitarConcert:
            return {false, false, 0.1f, 0.0f, 0.0f, {{{kPeak, 250, -2.5, 0.8}, {kPeak, 6000, 2.0, 0.9}, {kLp, 14000, 0, 0.6}}}, 3, 0.90f, 2.17f};
        case kGuitarRoundShoulder:
            return {false, false, 0.45f, 0.0f, 0.0f, {{{kPeak, 120, 1.0, 1.0}, {kPeak, 800, 2.5, 0.8}, {kPeak, 2000, 2.0, 1.0}}}, 3, 0.31f, 3.15f};
        case kGuitarAuditorium:
            return {false, false, 0.7f, 0.0f, 0.0f, {{{kPeak, 150, -1.0, 1.0}, {kPeak, 7000, 3.0, 1.0}}}, 2, 1.32f, 1.98f};
        case kGuitarStrat:
            return {true, false, 0.5f, 0.0f, 0.5f, {{{kPeak, 700, -2.0, 1.0}, {kLp, 5000, 0, 2.2}}}, 2, 2.7f};
        case kGuitarTele:
            return {true, false, 0.55f, 1.0f, 0.5f, {{{kPeak, 1500, 2.5, 1.0}, {kLp, 6000, 0, 2.5}}}, 2, 1.5f};
        case kGuitarLesPaul:
            return {true, false, 0.4f, 4.0f, 0.7f, {{{kPeak, 250, 2.0, 0.8}, {kPeak, 1000, 1.5, 1.0}, {kLp, 3000, 0, 1.5}}}, 3, 2.5f};
        case kGuitarCasino:
            return {true, false, 0.45f, 2.0f, 0.5f, {{{kPeak, 180, 2.0, 1.0}, {kPeak, 1000, 2.5, 1.0}, {kLp, 3800, 0, 1.8}}}, 3, 1.6f};
        case kGuitarRickenbacker:
            return {true, true, 0.6f, 0.0f, 0.6f, {{{kPeak, 300, -2.0, 1.0}, {kHighShelf, 2500, 3.0, 0.7}, {kLp, 4500, 0, 2.0}}}, 3, 2.5f};
        case kGuitarFlyingV:
            return {true, false, 0.45f, 5.0f, 0.7f, {{{kPeak, 150, -1.0, 1.0}, {kPeak, 800, 2.5, 0.9}, {kLp, 2800, 0, 1.6}}}, 3, 2.5f};
        case kGuitarDeanMl:
            return {true, false, 0.5f, 6.0f, 0.75f, {{{kPeak, 500, -2.0, 1.0}, {kPeak, 2000, 2.0, 1.0}, {kLp, 4200, 0, 1.4}}}, 3, 3.3f};
        case kGuitarActive:
            return {true, false, 0.45f, 6.0f, 0.85f, {{{kPeak, 400, -1.0, 1.0}, {kLp, 4500, 0, 0.9}}}, 2, 3.8f};
        default:
            return {false, false, 0.0f, 0.0f, 0.0f, {}, 0, 0.0f};
    }
}

BiquadCoefficients designBand(const Band &b, double sr) {
    switch (b.kind) {
        case kHp:
            return BiquadDesign::highPass(sr, b.frequency, b.q);
        case kLp:
            return BiquadDesign::lowPass(sr, b.frequency, b.q);
        case kLowShelf:
            return BiquadDesign::lowShelf(sr, b.frequency, b.gainDb, b.q);
        case kHighShelf:
            return BiquadDesign::highShelf(sr, b.frequency, b.gainDb, b.q);
        default:
            return BiquadDesign::peaking(sr, b.frequency, b.gainDb, b.q);
    }
}

}

void GuitarModel::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    mSmoothK = 1.0f - std::exp(-1.0f / (0.02f * static_cast<float>(sampleRate)));
    mExciterHp1.set(BiquadDesign::highPass(sampleRate, 2500.0, 0.707));
    mExciterHp2.set(BiquadDesign::highPass(sampleRate, 2500.0, 0.707));
    mExciterLp.set(BiquadDesign::lowPass(sampleRate, 9000.0, 0.707));
    mClickHp.set(BiquadDesign::highPass(sampleRate, 3000.0, 0.707));
    mClickAttack = 1.0f - std::exp(-1.0f / (0.0002f * static_cast<float>(sampleRate)));
    mClickRelease = 1.0f - std::exp(-1.0f / (0.02f * static_cast<float>(sampleRate)));
    mClickSlowK = 1.0f - std::exp(-1.0f / (0.15f * static_cast<float>(sampleRate)));
    mPeakSlowK = 1.0f - std::exp(-1.0f / (0.3f * static_cast<float>(sampleRate)));
    mPeakRelease = 1.0f - std::exp(-1.0f / (0.03f * static_cast<float>(sampleRate)));
    mShiftHp.set(BiquadDesign::highPass(sampleRate, 220.0, 0.707));
    mShiftLp.set(BiquadDesign::lowPass(sampleRate, 7500.0, 0.707));
    size_t size = 1;
    while (size < static_cast<size_t>(0.012 * sampleRate)) size <<= 1;
    mSpread.assign(size, 0.0f);
    mSpreadMask = size - 1;
    mSustainAttack = 1.0f - std::exp(-1.0f / (0.002f * static_cast<float>(sampleRate)));
    mSustainRelease = 1.0f - std::exp(-1.0f / (0.2f * static_cast<float>(sampleRate)));
    mMidHp.set(BiquadDesign::highPass(sampleRate, 500.0, 0.707));
    mMidLp.set(BiquadDesign::lowPass(sampleRate, 2000.0, 0.707));
    mHighHp.set(BiquadDesign::highPass(sampleRate, 3000.0, 0.707));
    mHighLp.set(BiquadDesign::lowPass(sampleRate, 8000.0, 0.707));
    mTiltSlow = 1.0f - std::exp(-1.0f / (4.0f * static_cast<float>(sampleRate)));
    mTiltFast = 1.0f - std::exp(-1.0f / (0.25f * static_cast<float>(sampleRate)));
    mLevelK = 1.0f - std::exp(-1.0f / (0.05f * static_cast<float>(sampleRate)));
    reset();
}

void GuitarModel::reset() {
    for (auto &b : mEq) b.reset();
    mExciterHp1.reset();
    mExciterHp2.reset();
    mExciterLp.reset();
    mClickHp.reset();
    mClickFast = 0.0f;
    mClickSlow = 0.0f;
    mPeakSlow = 0.0f;
    mPeakFast = 0.0f;
    mShiftHp.reset();
    mShiftLp.reset();
    std::fill(mSpread.begin(), mSpread.end(), 0.0f);
    mSpreadWrite = 0;
    mSustainEnvelope = 0.0f;
    mAmount = mAmountTarget;
    mMidHp.reset();
    mMidLp.reset();
    mHighHp.reset();
    mHighLp.reset();
    mTilt.reset();
    mMidEnergy = 0.0;
    mHighEnergy = 0.0;
    mTiltDb = 0.0f;
    mTiltApplied = 0.0f;
    mLevel = 0.0f;
    mWarmup = 0.0;
    mTiltCounter = 0;
    mTilt.set(BiquadDesign::highShelf(mSampleRate, 2500.0, 0.0, 0.7));
}

void GuitarModel::trackTilt(float x) {
    const float mid = mMidLp.process(mMidHp.process(x));
    const float high = mHighLp.process(mHighHp.process(x));
    mLevel += (std::fabs(x) - mLevel) * mLevelK;
    if (mLevel > kTiltGate) {
        const double k = mWarmup < 1.0 ? mTiltFast : mTiltSlow;
        mWarmup += 1.0 / mSampleRate;
        if (mMidEnergy <= 0.0) {
            mMidEnergy = static_cast<double>(mid) * mid + 1e-12;
            mHighEnergy = static_cast<double>(high) * high + 1e-12;
        } else {
            mMidEnergy += (static_cast<double>(mid) * mid - mMidEnergy) * k;
            mHighEnergy += (static_cast<double>(high) * high - mHighEnergy) * k;
        }
    }
    if (++mTiltCounter < 64) return;
    mTiltCounter = 0;
    if (mWarmup <= 0.05) return;
    const auto measured = static_cast<float>(10.0 * std::log10((mHighEnergy + 1e-20) / (mMidEnergy + 1e-20)));
    mTiltDb = std::clamp(kReferenceTilt - measured, kTiltMin, kTiltMax);
    if (std::fabs(mTiltDb - mTiltApplied) > 0.01f) {
        mTiltApplied += std::clamp(mTiltDb - mTiltApplied, -0.02f, 0.02f);
        mTilt.set(BiquadDesign::highShelf(mSampleRate, 2500.0, mTiltApplied, 0.7));
    }
}

void GuitarModel::configure(int32_t type, float amount) {
    const int32_t clamped = std::clamp(type, 0, kGuitarCount - 1);
    const bool changed = clamped != mType;
    mType = clamped;
    mAmountTarget = std::clamp(amount, 0.0f, 1.0f);
    const Spec spec = specFor(clamped);
    mElectric = spec.electric;
    mTwelve = spec.twelve;
    mExciter = spec.exciter;
    mOutput = std::pow(10.0f, spec.trimDb / 20.0f);
    mDrive = std::pow(10.0f, spec.outputDb / 20.0f);
    mSustain = spec.sustain;
    mOctaveLevel = clamped == kGuitarRickenbacker ? 0.5f : 0.6f;
    const double sr = mSampleRate;
    int n = 0;
    if (clamped != kGuitarOriginal) {
        if (spec.electric) {
            for (const Band &b : kElectricBase) mEq[static_cast<size_t>(n++)].set(designBand(b, sr));
        } else if (clamped != kGuitarConcert) {
            for (const Band &b : kSteelBase) mEq[static_cast<size_t>(n++)].set(designBand(b, sr));
        }
        if (!spec.electric) mEq[static_cast<size_t>(n++)].set(designBand({kPeak, 3500, spec.presence, 0.7}, sr));
        for (int i = 0; i < spec.count && n < static_cast<int>(mEq.size()); ++i) {
            mEq[static_cast<size_t>(n++)].set(designBand(spec.bands[static_cast<size_t>(i)], sr));
        }
    }
    mEqCount = n;
    if (changed) reset();
}

float GuitarModel::spreadTap(double delay) const {
    const double position = static_cast<double>(mSpreadWrite) - delay;
    const double floorPos = std::floor(position);
    const auto base = static_cast<int64_t>(floorPos);
    const float t = static_cast<float>(position - floorPos);
    const float a = mSpread[static_cast<size_t>(base) & mSpreadMask];
    const float b = mSpread[static_cast<size_t>(base + 1) & mSpreadMask];
    return a + (b - a) * t;
}

float GuitarModel::process(float x, float octave, float &right) {
    mAmount += (mAmountTarget - mAmount) * mSmoothK;
    if (mType == kGuitarOriginal) {
        right = x;
        return x;
    }
    trackTilt(x);
    float y = mTilt.process(x);
    for (int i = 0; i < mEqCount; ++i) y = mEq[static_cast<size_t>(i)].process(y);
    if (mExciter > 0.0f) {
        const float h = mExciterHp2.process(mExciterHp1.process(y));
        y += mExciter * mExciterLp.process(std::tanh(5.0f * h) / 5.0f);
    }
    if (!mElectric) {
        const float h = mClickHp.process(y);
        const float a = std::fabs(h);
        mClickFast += (a - mClickFast) * (a > mClickFast ? mClickAttack : mClickRelease);
        mClickSlow += (a - mClickSlow) * mClickSlowK;
        const float limit = kClickRatio * mClickSlow + 1e-4f;
        if (mClickFast > limit) y -= h * (1.0f - limit / mClickFast);
    }
    if (mSustain > 0.0f) {
        const float level = std::fabs(y);
        mSustainEnvelope += (level - mSustainEnvelope) * (level > mSustainEnvelope ? mSustainAttack : mSustainRelease);
        const float threshold = 0.05f;
        const float slope = mSustain * 0.75f;
        const float over = std::max(mSustainEnvelope, threshold) / threshold;
        const float makeup = std::pow(0.2f / threshold, slope * 0.7f);
        y *= std::pow(over, -slope) * makeup;
    }
    y *= mOutput;
    if (!mElectric) {
        const float a = std::fabs(y);
        mPeakSlow += (a * a - mPeakSlow) * mPeakSlowK;
        const float ceiling = kCrest * std::sqrt(mPeakSlow) + 1e-4f;
        mPeakFast = a > mPeakFast ? a : mPeakFast + (a - mPeakFast) * mPeakRelease;
        if (mPeakFast > ceiling) y *= ceiling / mPeakFast;
    }
    const float mixed = x + mAmount * (y - x);
    if (!mTwelve) {
        right = mixed;
        return mixed;
    }
    const float shifted = mShiftLp.process(mShiftHp.process(octave));
    mSpread[mSpreadWrite] = shifted;
    mSpreadWrite = (mSpreadWrite + 1) & mSpreadMask;
    const double m = std::sin(mSpreadPhase);
    mSpreadPhase += kTwoPi * 0.37 / mSampleRate;
    if (mSpreadPhase > kTwoPi) mSpreadPhase -= kTwoPi;
    const double sr = mSampleRate;
    const float l = spreadTap((0.0025 + 0.0002 * m) * sr);
    const float r = spreadTap((0.0065 - 0.0002 * m) * sr);
    const float layer = mAmount * mOctaveLevel;
    right = mixed + layer * r;
    return mixed + layer * l;
}
