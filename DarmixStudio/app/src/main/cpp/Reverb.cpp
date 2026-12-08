#include "Reverb.h"

#include <algorithm>
#include <cmath>

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr float kRtCalibration = 1.15f;
constexpr float kDenormalLimit = 1e-20f;
constexpr float kBaseLengthsMs[StereoReverb::kLines] = {29.7f, 37.1f, 41.1f, 43.7f, 53.0f, 59.9f, 67.7f, 73.1f};
constexpr float kDiffuserMs[StereoReverb::kDiffusers] = {4.7f, 3.6f, 12.7f, 9.3f};
constexpr float kLeftSigns[StereoReverb::kLines] = {1.f, -1.f, 1.f, -1.f, 1.f, 1.f, -1.f, -1.f};
constexpr float kRightSigns[StereoReverb::kLines] = {1.f, 1.f, -1.f, -1.f, -1.f, 1.f, 1.f, -1.f};

struct Preset {
    float scale;
    float rt60;
    float damp;
    float preDelayMs;
    float modDepthMs;
    float modRateHz;
    float diffusion;
    float lowPassHz;
    float outputGain;
};

constexpr Preset kPresets[3] = {
        {0.45f, 0.55f, 0.45f, 6.0f, 0.0f, 0.0f, 0.55f, 7000.0f, 0.45f},
        {0.72f, 1.6f, 0.2f, 18.0f, 0.25f, 0.6f, 0.72f, 10000.0f, 0.32f},
        {1.0f, 2.3f, 0.35f, 28.0f, 0.4f, 0.35f, 0.65f, 8500.0f, 0.28f}
};

void hadamard8(float *v) {
    for (int span = 1; span < 8; span <<= 1) {
        for (int i = 0; i < 8; i += span << 1) {
            for (int j = i; j < i + span; ++j) {
                const float a = v[j];
                const float b = v[j + span];
                v[j] = a + b;
                v[j + span] = a - b;
            }
        }
    }
    const float norm = 0.35355339f;
    for (int i = 0; i < 8; ++i) v[i] *= norm;
}

}

float StereoReverb::DelayLine::read(float delay) const {
    const size_t size = buffer.size();
    float position = static_cast<float>(write) - delay;
    while (position < 0.0f) position += static_cast<float>(size);
    const size_t i0 = static_cast<size_t>(position) % size;
    const size_t i1 = (i0 + 1) % size;
    const float frac = position - std::floor(position);
    return buffer[i0] + (buffer[i1] - buffer[i0]) * frac;
}

void StereoReverb::DelayLine::push(float v) {
    buffer[write] = v;
    write = (write + 1) % buffer.size();
}

float StereoReverb::Allpass::process(float x) {
    const float delayed = buffer[index];
    const float y = -gain * x + delayed;
    buffer[index] = x + gain * y;
    index = (index + 1) % length;
    return y;
}

void StereoReverb::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    const float maxDelaySamples = 0.080f * sampleRate + 64.0f;
    for (auto &line : mLines) {
        line.buffer.assign(static_cast<size_t>(maxDelaySamples) + 8, 0.0f);
        line.write = 0;
    }
    for (int i = 0; i < kDiffusers; ++i) {
        mDiffusers[static_cast<size_t>(i)].buffer.assign(static_cast<size_t>(0.015f * sampleRate) + 8, 0.0f);
    }
    mPreDelay.buffer.assign(static_cast<size_t>(0.05f * sampleRate) + 8, 0.0f);
    mPreDelay.write = 0;
    setType(mType);
}

void StereoReverb::setType(int32_t type) {
    mType = std::clamp(type, 0, 2);
    const Preset &p = kPresets[mType];
    const float sr = static_cast<float>(mSampleRate);
    for (int i = 0; i < kLines; ++i) {
        const float length = kBaseLengthsMs[i] * p.scale * 0.001f * sr;
        mLengths[static_cast<size_t>(i)] = length;
        mFeedback[static_cast<size_t>(i)] = std::pow(10.0f, -3.0f * length / (p.rt60 * kRtCalibration * sr));
        mModPhase[static_cast<size_t>(i)] = static_cast<float>(i) * 0.785f;
    }
    for (int i = 0; i < kDiffusers; ++i) {
        auto &d = mDiffusers[static_cast<size_t>(i)];
        d.length = std::min(d.buffer.size(), static_cast<size_t>(kDiffuserMs[i] * p.scale * 0.001f * sr) + 1);
        d.gain = p.diffusion;
        d.index = 0;
    }
    mDamp = p.damp;
    mModDepth = p.modDepthMs * 0.001f * sr;
    mModRate = p.modRateHz;
    mPreDelaySamples = p.preDelayMs * 0.001f * sr;
    mInputHighPass.set(BiquadDesign::highPass(mSampleRate, 180.0, 0.7071));
    mInputLowPass.set([&] {
        const double w0 = 2.0 * kPi * p.lowPassHz / mSampleRate;
        const double alpha = std::sin(w0) / (2.0 * 0.7071);
        const double cosW = std::cos(w0);
        const double a0 = 1.0 + alpha;
        BiquadCoefficients c;
        c.b0 = (1.0 - cosW) / 2.0 / a0;
        c.b1 = (1.0 - cosW) / a0;
        c.b2 = c.b0;
        c.a1 = -2.0 * cosW / a0;
        c.a2 = (1.0 - alpha) / a0;
        return c;
    }());
    mOutputGain = p.outputGain;
    reset();
}

void StereoReverb::reset() {
    for (auto &line : mLines) std::fill(line.buffer.begin(), line.buffer.end(), 0.0f);
    for (auto &d : mDiffusers) std::fill(d.buffer.begin(), d.buffer.end(), 0.0f);
    std::fill(mPreDelay.buffer.begin(), mPreDelay.buffer.end(), 0.0f);
    mDampState.fill(0.0f);
    mInputHighPass.reset();
    mInputLowPass.reset();
}

void StereoReverb::process(float input, float &left, float &right) {
    float x = mInputLowPass.process(mInputHighPass.process(input));
    mPreDelay.push(x);
    x = mPreDelay.read(mPreDelaySamples);
    for (auto &d : mDiffusers) x = d.process(x);

    float taps[kLines];
    const float phaseStep = 2.0f * static_cast<float>(kPi) * mModRate / static_cast<float>(mSampleRate);
    for (int i = 0; i < kLines; ++i) {
        const size_t ii = static_cast<size_t>(i);
        float delay = mLengths[ii];
        if (mModDepth > 0.0f && (i & 1) == 0) {
            mModPhase[ii] += phaseStep;
            if (mModPhase[ii] > 6.2831853f) mModPhase[ii] -= 6.2831853f;
            delay += mModDepth * std::sin(mModPhase[ii]);
        }
        const float y = mLines[ii].read(delay);
        float damped = y * (1.0f - mDamp) + mDampState[ii] * mDamp;
        if (std::fabs(damped) < kDenormalLimit) damped = 0.0f;
        mDampState[ii] = damped;
        taps[i] = mDampState[ii] * mFeedback[ii];
    }

    float l = 0.0f;
    float r = 0.0f;
    for (int i = 0; i < kLines; ++i) {
        l += kLeftSigns[i] * taps[i];
        r += kRightSigns[i] * taps[i];
    }

    hadamard8(taps);
    for (int i = 0; i < kLines; ++i) {
        mLines[static_cast<size_t>(i)].push(taps[i] + x * 0.5f);
    }
    left = l * mOutputGain;
    right = r * mOutputGain;
}
