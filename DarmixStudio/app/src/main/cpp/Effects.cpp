#include "Effects.h"

#include <algorithm>
#include <cmath>

namespace {

constexpr double kTwoPi = 6.283185307179586;
constexpr double kPi = 3.141592653589793;

float dbToGain(float db) { return std::pow(10.0f, db / 20.0f); }

float clamp01(float v) { return std::clamp(v, 0.0f, 1.0f); }

constexpr float kGateMargin = 4.0f;
constexpr float kGateCeiling = 0.0112f;

size_t nextPow2(size_t v) {
    size_t p = 1;
    while (p < v) p <<= 1;
    return p;
}

double modRateHz(int32_t type, float rate) {
    if (type == kModTremolo) return 1.0 * std::pow(12.0, static_cast<double>(clamp01(rate)));
    return 0.05 * std::pow(100.0, static_cast<double>(clamp01(rate)));
}

}

bool FxSettings::active() const {
    return asInt(kFxGuitar) != kGuitarOriginal || at(kFxGate) > 0.5f || at(kFxCompressor) > 0.5f ||
           asInt(kFxPedal) != kPedalOff || asInt(kFxAmp) != kAmpOff || asInt(kFxMod) != kModOff ||
           asInt(kFxDelay) != kDelayOff || at(kFxBassMode) > 0.5f || at(kFxVoiceMode) > 0.5f || at(kFxVocalMode) > 0.5f;
}

void FxParams::store(const float *values, int32_t count) {
    for (int32_t i = 0; i < kFxCount; ++i) {
        mValues[static_cast<size_t>(i)].store(i < count ? values[i] : 0.0f, std::memory_order_relaxed);
    }
    mVersion.fetch_add(1, std::memory_order_acq_rel);
}

FxSettings FxParams::load() const {
    FxSettings s;
    for (int32_t i = 0; i < kFxCount; ++i) s.v[static_cast<size_t>(i)] = mValues[static_cast<size_t>(i)].load(std::memory_order_relaxed);
    return s;
}

void TrackFx::Line::allocate(size_t minimum) {
    const size_t size = nextPow2(std::max<size_t>(minimum, 16));
    buffer.assign(size, 0.0f);
    mask = size - 1;
    write = 0;
}

void TrackFx::Line::clear() {
    std::fill(buffer.begin(), buffer.end(), 0.0f);
    write = 0;
}

float TrackFx::Line::tap(double delay) const {
    const double d = std::clamp(delay, 1.0, static_cast<double>(mask - 3));
    const double position = static_cast<double>(write) - d;
    const double floorPos = std::floor(position);
    const float t = static_cast<float>(position - floorPos);
    const auto base = static_cast<int64_t>(floorPos);
    const float ym1 = buffer[static_cast<size_t>(base - 1) & mask];
    const float y0 = buffer[static_cast<size_t>(base) & mask];
    const float y1 = buffer[static_cast<size_t>(base + 1) & mask];
    const float y2 = buffer[static_cast<size_t>(base + 2) & mask];
    const float c1 = 0.5f * (y1 - ym1);
    const float c2 = ym1 - 2.5f * y0 + 2.0f * y1 - 0.5f * y2;
    const float c3 = 0.5f * (y2 - ym1) + 1.5f * (y0 - y1);
    return ((c3 * t + c2) * t + c1) * t + y0;
}

void TrackFx::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    const auto sr = static_cast<float>(sampleRate);
    mSmoothK = 1.0f - std::exp(-1.0f / (0.02f * sr));
    mGuitar.prepare(sampleRate);
    mVocal.prepare(sampleRate);
    mBass.prepare(sampleRate);
    mPedalLeft.prepare(sampleRate);
    mPedalRight.prepare(sampleRate);
    mAmpLeft.prepare(sampleRate);
    mAmpRight.prepare(sampleRate);
    mModLeft.allocate(static_cast<size_t>(0.08 * sampleRate));
    mModRight.allocate(static_cast<size_t>(0.08 * sampleRate));
    mHornLine.allocate(static_cast<size_t>(0.01 * sampleRate));
    mDelayLeft.allocate(static_cast<size_t>(2.6 * sampleRate));
    mDelayRight.allocate(static_cast<size_t>(2.6 * sampleRate));
    mCompAttack = 1.0f - std::exp(-1.0f / (0.004f * sr));
    mCompRelease = 1.0f - std::exp(-1.0f / (0.12f * sr));
    mCompGainAttack = 1.0f - std::exp(-1.0f / (0.003f * sr));
    mCompGainRelease = 1.0f - std::exp(-1.0f / (0.08f * sr));
    mGateAttack = 1.0f - std::exp(-1.0f / (0.001f * sr));
    mGateRelease = 1.0f - std::exp(-1.0f / (0.08f * sr));
    mGateEnvRelease = 1.0f - std::exp(-1.0f / (0.03f * sr));
    mGateBlockSize = std::max(1, sampleRate / 100);
    mRotaryLow.set(BiquadDesign::lowPass(sampleRate, 800.0, 0.707));
    mRotaryLow2.set(BiquadDesign::lowPass(sampleRate, 800.0, 0.707));
    mRotaryHigh.set(BiquadDesign::highPass(sampleRate, 800.0, 0.707));
    mRotaryHigh2.set(BiquadDesign::highPass(sampleRate, 800.0, 0.707));
    for (auto &f : mDelayHp) f.set(BiquadDesign::highPass(sampleRate, 150.0, 0.707));
    reset();
}

void TrackFx::reset() {
    mGuitar.reset();
    mBass.reset();
    mVocal.reset();
    mVocalLevel.snap();
    mGateEnvelope = 0.0f;
    mGateGain = mGate ? 0.0f : 1.0f;
    mGateHold = 0;
    mGateOpen = false;
    mGateBlockSum = 0.0;
    mGateBlockCount = 0;
    mGateSpanMin = 1.0f;
    mGateSpanCount = 0;
    mGateMins.fill(1.0f);
    mGateMinIndex = 0;
    mCompEnvelopeDb = -120.0f;
    mCompGainDb = 0.0f;
    mPedalLeft.reset();
    mPedalRight.reset();
    mAmpLeft.reset();
    mAmpRight.reset();
    mModLeft.clear();
    mModRight.clear();
    mFlangeFeedbackL = 0.0f;
    mFlangeFeedbackR = 0.0f;
    for (auto &stage : mPhaserState) stage.fill(0.0f);
    mPhaserFeedback = {};
    mRotaryLow.reset();
    mRotaryLow2.reset();
    mRotaryHigh.reset();
    mRotaryHigh2.reset();
    mHornLine.clear();
    mHornSpeed = mHornTarget;
    mDrumSpeed = mDrumTarget;
    for (int ch = 0; ch < 2; ++ch) {
        mDelayHp[static_cast<size_t>(ch)].reset();
        mDelayLp[static_cast<size_t>(ch)].reset();
    }
    mDelayLeft.clear();
    mDelayRight.clear();
    mDelayCurrent = mDelayTarget;
    mGrainStart = {0, 0};
    mGrainAge = {0.0, mGrainLength * 0.5};
    mModMix.snap();
    mDelayFeedback.snap();
    mDelayMix.snap();
    mVoiceLevel.snap();
    mVoiceBlend.snap();
    mIdleFrames = 0;
}

void TrackFx::configure(const FxSettings &settings) {
    const FxSettings previous = mSettings;
    const bool wasActive = mActive;
    mSettings = settings;
    mActive = settings.active();

    mGuitar.configure(settings.asInt(kFxGuitar), settings.at(kFxGuitarAmount));
    const bool vocalMode = settings.at(kFxVocalMode) > 0.5f;
    const bool voiceMode = !vocalMode && settings.at(kFxVoiceMode) > 0.5f;
    const bool bassMode = !vocalMode && !voiceMode && settings.at(kFxBassMode) > 0.5f;
    if (vocalMode != mVocalMode) mVocal.reset();
    mVocalMode = vocalMode;
    mVocalTune = settings.at(kFxVocalTune) > 0.5f;
    mVocal.configure(settings.at(kFxVocalClarity), settings.at(kFxVocalBody), settings.at(kFxVocalDeess), settings.at(kFxVocalComp));
    mVocalLevel.target = dbToGain(std::clamp(settings.at(kFxVocalLevel), -24.0f, 12.0f));
    if (bassMode != mBassMode) mBass.reset();
    mBassMode = bassMode;
    mVoiceMode = voiceMode;
    mVoiceLevel.target = dbToGain(std::clamp(settings.at(kFxVoiceLevel), -24.0f, 12.0f));
    mVoiceBlend.target = clamp01(settings.at(kFxVoiceBlend));
    BassControls bass;
    bass.model = std::clamp(settings.asInt(kFxBassModel), 0, kBassModelCount - 1);
    bass.sub = settings.at(kFxBassSub);
    bass.attack = settings.at(kFxBassAttack);
    bass.pedal = std::clamp(settings.asInt(kFxBassPedal), 0, kBassPedalCount - 1);
    bass.pedalDrive = settings.at(kFxBassPedalDrive);
    bass.pedalBlend = settings.at(kFxBassPedalBlend);
    bass.amp = std::clamp(settings.asInt(kFxBassAmp), 0, kBassAmpCount - 1);
    bass.ampDrive = settings.at(kFxBassAmpDrive);
    bass.bass = settings.at(kFxBassLow);
    bass.mid = settings.at(kFxBassMid);
    bass.treble = settings.at(kFxBassHigh);
    bass.levelDb = settings.at(kFxBassLevel);
    mBass.configure(bass);

    mGate = settings.at(kFxGate) > 0.5f;
    mGateUserThreshold = dbToGain(std::clamp(settings.at(kFxGateDb), -90.0f, -20.0f));
    mGateThreshold = std::max(mGateThreshold, mGateUserThreshold);

    mCompressor = settings.at(kFxCompressor) > 0.5f;
    const float compAmount = clamp01(settings.at(kFxCompressorAmount));
    mCompThresholdDb = -14.0f - 18.0f * compAmount;
    mCompRatio = 2.0f + 4.0f * compAmount;
    mCompMakeupDb = (bassMode ? 0.5f : 0.6f) * (-mCompThresholdDb - 8.0f) * (1.0f - 1.0f / mCompRatio);

    PedalControls pedal;
    pedal.model = std::clamp(settings.asInt(kFxPedal), 0, kPedalModelCount - 1);
    pedal.drive = settings.at(kFxPedalDrive);
    pedal.tone = settings.at(kFxPedalTone);
    pedal.level = settings.at(kFxPedalLevel);
    mPedal = pedal.model != kPedalOff;
    mPedalLeft.configure(pedal);
    mPedalRight.configure(pedal);

    AmpControls amp;
    amp.model = std::clamp(settings.asInt(kFxAmp), 0, kAmpModelCount - 1);
    amp.gain = settings.at(kFxAmpGain);
    amp.bass = settings.at(kFxAmpBass);
    amp.mid = settings.at(kFxAmpMid);
    amp.treble = settings.at(kFxAmpTreble);
    amp.presence = settings.at(kFxAmpPresence);
    amp.levelDb = settings.at(kFxAmpLevel);
    mAmp = amp.model != kAmpOff;
    mAmpLeft.configure(amp);
    mAmpRight.configure(amp);

    const int32_t mod = std::clamp(settings.asInt(kFxMod), 0, 7);
    if (mod != mMod) {
        mModLeft.clear();
        mModRight.clear();
        mHornLine.clear();
        mFlangeFeedbackL = 0.0f;
        mFlangeFeedbackR = 0.0f;
        for (auto &stage : mPhaserState) stage.fill(0.0f);
        mPhaserFeedback = {};
    }
    mMod = mod;
    mModRateHz = modRateHz(mod, settings.at(kFxModRate));
    mModDepth = clamp01(settings.at(kFxModDepth));
    mModMix.target = clamp01(settings.at(kFxModMix));
    const float rate = clamp01(settings.at(kFxModRate));
    mHornTarget = 0.8 + 5.9 * rate;
    mDrumTarget = 0.7 + 5.1 * rate;

    const int32_t delayType = std::clamp(settings.asInt(kFxDelay), 0, 4);
    if (delayType != mDelay) {
        const double lp = delayType == kDelayTape ? 2800.0 : (delayType == kDelayPingPong ? 7000.0 : 9000.0);
        for (int ch = 0; ch < 2; ++ch) mDelayLp[static_cast<size_t>(ch)].set(BiquadDesign::lowPass(mSampleRate, lp, 0.707));
        mDelayLeft.clear();
        mDelayRight.clear();
    }
    const bool delayStarted = mDelay == kDelayOff && delayType != kDelayOff;
    mDelay = delayType;
    mDelayTarget = std::clamp(static_cast<double>(settings.at(kFxDelayMs)), 20.0, 2500.0) * mSampleRate / 1000.0;
    mGrainLength = std::clamp(mDelayTarget, 0.08 * mSampleRate, 1.2 * mSampleRate);
    if (delayStarted || previous.asInt(kFxDelay) == kDelayOff || !wasActive) {
        mDelayCurrent = mDelayTarget;
        mGrainStart = {mDelayLeft.write, mDelayLeft.write};
        mGrainAge = {0.0, mGrainLength * 0.5};
    }
    mDelayFeedback.target = std::clamp(settings.at(kFxDelayFeedback), 0.0f, 0.92f);
    mDelayMix.target = clamp01(settings.at(kFxDelayMix));

    if (!wasActive) reset();
}

void TrackFx::gate(float &l, float &r) {
    const float level = std::max(std::fabs(l), std::fabs(r));
    mGateBlockSum += static_cast<double>(level) * level;
    if (++mGateBlockCount >= mGateBlockSize) {
        const auto rms = static_cast<float>(std::sqrt(mGateBlockSum / mGateBlockCount));
        mGateBlockSum = 0.0;
        mGateBlockCount = 0;
        if (rms > 1e-7f) mGateSpanMin = std::min(mGateSpanMin, rms);
        if (++mGateSpanCount >= 10) {
            mGateMins[mGateMinIndex] = mGateSpanMin;
            mGateMinIndex = (mGateMinIndex + 1) % mGateMins.size();
            mGateSpanMin = 1.0f;
            mGateSpanCount = 0;
            float floor = 1.0f;
            for (float v : mGateMins) floor = std::min(floor, v);
            const float adaptive = std::min(floor * kGateMargin, kGateCeiling);
            mGateThreshold = std::max(mGateUserThreshold, adaptive);
        }
    }
    mGateEnvelope += (level - mGateEnvelope) * (level > mGateEnvelope ? 0.5f : mGateEnvRelease);
    if (mGateEnvelope > mGateThreshold) {
        mGateOpen = true;
        mGateHold = static_cast<int32_t>(0.04f * static_cast<float>(mSampleRate));
    } else if (mGateEnvelope < mGateThreshold * 0.5f) {
        if (mGateHold > 0) {
            --mGateHold;
        } else {
            mGateOpen = false;
        }
    }
    const float target = mGateOpen ? 1.0f : 0.0f;
    mGateGain += (target - mGateGain) * (target > mGateGain ? mGateAttack : mGateRelease);
    l *= mGateGain;
    r *= mGateGain;
}

void TrackFx::compress(float &l, float &r) {
    const float peak = std::max(std::fabs(l), std::fabs(r));
    const float levelDb = 20.0f * std::log10(peak + 1e-9f);
    mCompEnvelopeDb += (levelDb - mCompEnvelopeDb) * (levelDb > mCompEnvelopeDb ? mCompAttack : mCompRelease);
    const float over = mCompEnvelopeDb - mCompThresholdDb;
    const float knee = 6.0f;
    float reduction = 0.0f;
    if (over > knee * 0.5f) {
        reduction = over * (1.0f - 1.0f / mCompRatio);
    } else if (over > -knee * 0.5f) {
        const float t = over + knee * 0.5f;
        reduction = (1.0f - 1.0f / mCompRatio) * t * t / (2.0f * knee);
    }
    const float target = -reduction;
    mCompGainDb += (target - mCompGainDb) * (target < mCompGainDb ? mCompGainAttack : mCompGainRelease);
    const float g = dbToGain(mCompGainDb + mCompMakeupDb);
    l *= g;
    r *= g;
}

void TrackFx::rotary(float &l, float &r, float mix) {
    const float m = 0.5f * (l + r);
    const float low = mRotaryLow2.process(mRotaryLow.process(m));
    const float high = mRotaryHigh2.process(mRotaryHigh.process(m));
    const double sr = mSampleRate;
    mHornSpeed += (mHornTarget - mHornSpeed) / (0.6 * sr);
    mDrumSpeed += (mDrumTarget - mDrumSpeed) / (3.0 * sr);
    mHornAngle += kTwoPi * mHornSpeed / sr;
    mDrumAngle += kTwoPi * mDrumSpeed / sr;
    if (mHornAngle > kTwoPi) mHornAngle -= kTwoPi;
    if (mDrumAngle > kTwoPi) mDrumAngle -= kTwoPi;
    mHornLine.push(high);
    const double depth = 0.4 + 0.6 * mModDepth;
    float out[2];
    for (int ch = 0; ch < 2; ++ch) {
        const double offset = ch == 0 ? 0.0 : kPi * 0.5;
        const double h = mHornAngle + offset;
        const double d = mDrumAngle + offset;
        const float horn = mHornLine.tap((0.0012 + 0.00045 * depth * std::sin(h)) * sr) *
                           static_cast<float>(1.0 - 0.35 * depth * (0.5 - 0.5 * std::cos(h)));
        const float drum = low * static_cast<float>(1.0 - 0.25 * depth * (0.5 - 0.5 * std::cos(d)));
        out[ch] = horn + drum;
    }
    l = (1.0f - mix) * l + mix * out[0];
    r = (1.0f - mix) * r + mix * out[1];
}

void TrackFx::modulate(float &l, float &r) {
    const float mix = mModMix.next(mSmoothK);
    const double sr = mSampleRate;
    const double step = kTwoPi * mModRateHz / sr;
    const double phase = mModPhase;
    mModPhase += step;
    if (mModPhase > kTwoPi) mModPhase -= kTwoPi;
    const float depth = mModDepth;
    switch (mMod) {
        case kModChorus: {
            mModLeft.push(l);
            mModRight.push(r);
            const double base = 0.009 * sr;
            const double range = (0.0005 + 0.0035 * depth) * sr;
            const float wl = mModLeft.tap(base + range * 0.5 * (1.0 + std::sin(phase)));
            const float wr = mModRight.tap(base + range * 0.5 * (1.0 + std::cos(phase)));
            const float norm = 1.0f / (1.0f + 0.15f * mix);
            l = (l + mix * wl) * norm;
            r = (r + mix * wr) * norm;
            break;
        }
        case kModEnsemble: {
            mModLeft.push(l);
            mModRight.push(r);
            const double slow = mModPhase2;
            mModPhase2 += step * 6.3;
            if (mModPhase2 > kTwoPi) mModPhase2 -= kTwoPi;
            const double base = 0.007 * sr;
            const double range = (0.0005 + 0.0025 * depth) * sr;
            const double fast = 0.1 * range;
            const double third = kTwoPi / 3.0;
            const double d0 = base + range * 0.5 * (1.0 + std::sin(phase)) + fast * std::sin(slow);
            const double d1 = base + range * 0.5 * (1.0 + std::sin(phase + third)) + fast * std::sin(slow + third);
            const double d2 = base + range * 0.5 * (1.0 + std::sin(phase + 2.0 * third)) + fast * std::sin(slow + 2.0 * third);
            const float wl = 0.6f * mModLeft.tap(d0) + 0.4f * mModLeft.tap(d1);
            const float wr = 0.6f * mModRight.tap(d2) + 0.4f * mModRight.tap(d1);
            const float norm = 1.0f / (1.0f + 0.15f * mix);
            l = (l + mix * wl) * norm;
            r = (r + mix * wr) * norm;
            break;
        }
        case kModFlanger: {
            const double base = 0.0006 * sr;
            const double range = (0.0005 + 0.0045 * depth) * sr;
            const float feedback = 0.55f;
            mModLeft.push(l + feedback * mFlangeFeedbackL);
            mModRight.push(r + feedback * mFlangeFeedbackR);
            const float wl = mModLeft.tap(base + range * 0.5 * (1.0 + std::sin(phase)));
            const float wr = mModRight.tap(base + range * 0.5 * (1.0 + std::sin(phase + 1.5707963267948966)));
            mFlangeFeedbackL = std::clamp(wl, -2.0f, 2.0f);
            mFlangeFeedbackR = std::clamp(wr, -2.0f, 2.0f);
            const float norm = 1.0f / (1.0f + 0.6f * mix);
            l = (l + mix * wl) * norm;
            r = (r + mix * wr) * norm;
            break;
        }
        case kModPhaser: {
            if ((mPhaserCounter++ & 7) == 0) {
                const double ratio = 1.0 + 14.0 * depth;
                for (int ch = 0; ch < 2; ++ch) {
                    const double lfo = 0.5 * (1.0 + std::sin(phase + (ch == 0 ? 0.0 : 1.2)));
                    const double f = 250.0 * std::pow(ratio, lfo);
                    const double t = std::tan(3.141592653589793 * std::min(f, 0.45 * sr) / sr);
                    mPhaserCoefficient[static_cast<size_t>(ch)] = static_cast<float>((t - 1.0) / (t + 1.0));
                }
            }
            float *values[2] = {&l, &r};
            for (int ch = 0; ch < 2; ++ch) {
                const float a = mPhaserCoefficient[static_cast<size_t>(ch)];
                auto &state = mPhaserState[static_cast<size_t>(ch)];
                const float dry = *values[ch];
                float x = dry + 0.4f * mPhaserFeedback[static_cast<size_t>(ch)];
                for (float &z : state) {
                    const float y = a * x + z;
                    z = x - a * y;
                    x = y;
                }
                mPhaserFeedback[static_cast<size_t>(ch)] = std::clamp(x, -2.0f, 2.0f);
                const float dryGain = 1.0f - 0.5f * mix;
                const float wetGain = 0.5f * mix;
                *values[ch] = (dryGain * dry + wetGain * x) / std::sqrt(dryGain * dryGain + wetGain * wetGain);
            }
            break;
        }
        case kModTremolo: {
            const double shape = 0.5 - 0.5 * std::cos(phase);
            const double soft = shape * shape * (3.0 - 2.0 * shape);
            const auto g = static_cast<float>(1.0 - depth * soft);
            l *= g;
            r *= g;
            break;
        }
        case kModDouble: {
            mModLeft.push(0.5f * (l + r));
            const double slow = mModPhase2;
            mModPhase2 += kTwoPi * 0.41 / sr;
            if (mModPhase2 > kTwoPi) mModPhase2 -= kTwoPi;
            const double base = (0.012 + 0.025 * clamp01(static_cast<float>((std::log(mModRateHz / 0.05) / std::log(100.0))))) * sr;
            const double wobble = (0.0002 + 0.0012 * depth) * sr * (0.6 * std::sin(phase) + 0.4 * std::sin(slow));
            const float w = mModLeft.tap(base + wobble);
            r = (1.0f - mix) * r + mix * w;
            break;
        }
        case kModRotary:
            rotary(l, r, mix);
            break;
        default:
            break;
    }
}

float TrackFx::reverseTap(int grain, double length) {
    const auto g = static_cast<size_t>(grain);
    const double age = mGrainAge[g];
    const size_t index = mGrainStart[g] + mDelayLeft.mask + 1 - 1 - static_cast<size_t>(age);
    const double w = std::sin(kPi * age / length);
    const float value = mDelayLeft.at(index) * static_cast<float>(w * w);
    mGrainAge[g] = age + 1.0;
    if (mGrainAge[g] >= length) {
        mGrainAge[g] = 0.0;
        mGrainStart[g] = mDelayLeft.write;
    }
    return value;
}

void TrackFx::delay(float &l, float &r) {
    const float feedback = mDelayFeedback.next(mSmoothK);
    const float mix = mDelayMix.next(mSmoothK);
    if (mDelay == kDelayReverse) {
        const double length = mGrainLength;
        const float wet = reverseTap(0, length) + reverseTap(1, length);
        mDelayLeft.push(0.5f * (l + r) + feedback * wet);
        l += mix * wet;
        r += mix * wet;
        return;
    }
    mDelayCurrent += (mDelayTarget - mDelayCurrent) * 0.0004;
    double d = mDelayCurrent;
    if (mDelay == kDelayTape) {
        const double sr = mSampleRate;
        d += sr * (0.0005 * std::sin(mWowPhase) + 0.00015 * std::sin(mWowPhase2));
        mWowPhase += kTwoPi * 0.55 / sr;
        mWowPhase2 += kTwoPi * 2.7 / sr;
        if (mWowPhase > kTwoPi) mWowPhase -= kTwoPi;
        if (mWowPhase2 > kTwoPi) mWowPhase2 -= kTwoPi;
    }
    const float wl = mDelayLeft.tap(d);
    const float wr = mDelayRight.tap(d);
    float fl = mDelayLp[0].process(mDelayHp[0].process(wl));
    float fr = mDelayLp[1].process(mDelayHp[1].process(wr));
    if (mDelay == kDelayTape) {
        fl = std::tanh(1.3f * fl) / 1.3f;
        fr = std::tanh(1.3f * fr) / 1.3f;
    }
    if (mDelay == kDelayPingPong) {
        mDelayLeft.push(0.5f * (l + r) + feedback * fr);
        mDelayRight.push(feedback * fl);
    } else {
        mDelayLeft.push(l + feedback * fl);
        mDelayRight.push(r + feedback * fr);
    }
    l += mix * wl;
    r += mix * wr;
}

void TrackFx::process(const float *input, const float *octave, const float *layerA, const float *layerB, float *left,
                      float *right, int32_t frames) {
    bool silentInput = true;
    for (int32_t i = 0; i < frames; ++i) {
        if (input[i] != 0.0f || (octave != nullptr && octave[i] != 0.0f) || (layerA != nullptr && layerA[i] != 0.0f)) {
            silentInput = false;
            break;
        }
    }
    if (silentInput && mIdleFrames > mSampleRate / 2) {
        std::fill(left, left + frames, 0.0f);
        std::fill(right, right + frames, 0.0f);
        mIdleFrames += frames;
        return;
    }
    const bool stereo = mGuitar.twelve() && !mVoiceMode && !mVocalMode;
    float peak = 0.0f;
    for (int32_t i = 0; i < frames; ++i) {
        float r = 0.0f;
        float l;
        if (mVocalMode) {
            const float source = mVocalTune && layerA != nullptr ? layerA[i] : input[i];
            l = mVocal.process(source) * mVocalLevel.next(mSmoothK);
            r = l;
        } else if (mVoiceMode) {
            const float level = mVoiceLevel.next(mSmoothK);
            const float blend = mVoiceBlend.next(mSmoothK);
            const float guitar = input[i] * blend;
            l = (layerA != nullptr ? layerA[i] * level : 0.0f) + guitar;
            r = (layerB != nullptr ? layerB[i] * level : 0.0f) + guitar;
        } else if (mBassMode) {
            l = layerA != nullptr ? mBass.process(layerA[i], layerB != nullptr ? layerB[i] : 0.0f, input[i]) : 0.0f;
            r = l;
        } else {
            l = mGuitar.process(input[i], octave != nullptr ? octave[i] : 0.0f, r);
        }
        if (mGate && !mVoiceMode && !mVocalMode) gate(l, r);
        if (mCompressor && !mVoiceMode && !mVocalMode) compress(l, r);
        if (!mBassMode && !mVoiceMode && !mVocalMode && (mPedal || mAmp)) {
            const float drive = mGuitar.drive();
            l *= drive;
            r *= drive;
        }
        if (mPedal && !mBassMode && !mVoiceMode && !mVocalMode) {
            l = mPedalLeft.process(l);
            r = stereo ? mPedalRight.process(r) : l;
        }
        if (mAmp && !mBassMode && !mVoiceMode && !mVocalMode) {
            const float settle = 1.0f / std::pow(mGuitar.drive(), 0.75f);
            l = mAmpLeft.process(l) * settle;
            r = stereo ? mAmpRight.process(r) * settle : l;
        }
        if (mMod != kModOff) modulate(l, r);
        if (mDelay != kDelayOff) delay(l, r);
        if (!std::isfinite(l) || !std::isfinite(r)) {
            reset();
            l = 0.0f;
            r = 0.0f;
        }
        left[i] = l;
        right[i] = r;
        peak = std::max(peak, std::max(std::fabs(l), std::fabs(r)));
    }
    if (silentInput && peak < 1e-6f) {
        mIdleFrames += frames;
    } else {
        mIdleFrames = 0;
    }
}
