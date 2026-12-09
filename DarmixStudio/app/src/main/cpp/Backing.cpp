#include "Backing.h"

#include <algorithm>
#include <cstdio>
#include <cmath>
#include <numeric>

namespace {

constexpr int32_t kWindow = 2048;
constexpr int32_t kHop = 512;
constexpr double kPi = 3.141592653589793;

double besselI0(double x) {
    double sum = 1.0;
    double term = 1.0;
    const double q = x * x / 4.0;
    for (int k = 1; k < 64; ++k) {
        term *= q / (static_cast<double>(k) * static_cast<double>(k));
        sum += term;
        if (term < sum * 1e-12) break;
    }
    return sum;
}

}

TempoEstimate estimateTempo(const std::vector<float> &raw, double fps) {
    TempoEstimate result;
    const int32_t n = static_cast<int32_t>(raw.size());
    if (n < static_cast<int32_t>(fps * 6.0)) return result;
    std::vector<double> o(static_cast<size_t>(n), 0.0);
    const int32_t half = std::max(1, static_cast<int32_t>(fps * 0.25));
    std::vector<double> prefix(static_cast<size_t>(n) + 1, 0.0);
    for (int32_t i = 0; i < n; ++i) prefix[static_cast<size_t>(i) + 1] = prefix[static_cast<size_t>(i)] + raw[static_cast<size_t>(i)];
    for (int32_t i = 0; i < n; ++i) {
        const int32_t a = std::max(0, i - half);
        const int32_t b = std::min(n, i + half + 1);
        const double mean = (prefix[static_cast<size_t>(b)] - prefix[static_cast<size_t>(a)]) / (b - a);
        o[static_cast<size_t>(i)] = std::max(0.0, raw[static_cast<size_t>(i)] - mean);
    }
    double sum = 0.0;
    double squares = 0.0;
    for (double v : o) {
        sum += v;
        squares += v * v;
    }
    const double deviation = std::sqrt(std::max(1e-12, squares / n - (sum / n) * (sum / n)));
    for (double &v : o) v /= deviation;

    const int32_t minLag = std::max(2, static_cast<int32_t>(std::floor(fps * 60.0 / 220.0)));
    const int32_t maxLag = std::min(n / 3, static_cast<int32_t>(std::ceil(fps * 60.0 / 45.0)));
    if (maxLag <= minLag + 2) return result;
    std::vector<double> ac(static_cast<size_t>(maxLag) + 2, 0.0);
    double zero = 0.0;
    for (int32_t i = 0; i < n; ++i) zero += o[static_cast<size_t>(i)] * o[static_cast<size_t>(i)];
    for (int32_t lag = minLag - 1; lag <= maxLag + 1; ++lag) {
        double s = 0.0;
        for (int32_t i = 0; i + lag < n; ++i) s += o[static_cast<size_t>(i)] * o[static_cast<size_t>(i + lag)];
        ac[static_cast<size_t>(lag)] = s / (n - lag);
    }
    int32_t best = minLag;
    double bestScore = -1e30;
    for (int32_t lag = minLag; lag <= maxLag; ++lag) {
        const double bpm = 60.0 * fps / lag;
        const double prior = std::exp(-0.5 * std::pow(std::log2(bpm / 120.0) / 1.0, 2.0));
        const double score = ac[static_cast<size_t>(lag)] * prior;
        if (score > bestScore) {
            bestScore = score;
            best = lag;
        }
    }
    double period = best;
    {
        const double a = ac[static_cast<size_t>(best - 1)];
        const double b = ac[static_cast<size_t>(best)];
        const double c = ac[static_cast<size_t>(best + 1)];
        const double d = a - 2.0 * b + c;
        if (d < 0.0) period += std::clamp(0.5 * (a - c) / d, -0.5, 0.5);
    }
    result.confidence = zero > 0.0 ? std::clamp(ac[static_cast<size_t>(best)] / (zero / n), 0.0, 1.0) : 0.0;

    const double tightness = 100.0;
    std::vector<double> score(static_cast<size_t>(n), 0.0);
    std::vector<int32_t> back(static_cast<size_t>(n), -1);
    const int32_t lo = static_cast<int32_t>(std::round(period / 2.0));
    const int32_t hi = static_cast<int32_t>(std::round(period * 2.0));
    for (int32_t i = 0; i < n; ++i) {
        double bestPrev = 0.0;
        int32_t link = -1;
        for (int32_t p = i - hi; p <= i - lo; ++p) {
            if (p < 0) continue;
            const double penalty = std::log(static_cast<double>(i - p) / period);
            const double candidate = score[static_cast<size_t>(p)] - tightness * penalty * penalty;
            if (link < 0 || candidate > bestPrev) {
                bestPrev = candidate;
                link = p;
            }
        }
        score[static_cast<size_t>(i)] = o[static_cast<size_t>(i)] + (link >= 0 ? std::max(0.0, bestPrev) : 0.0);
        back[static_cast<size_t>(i)] = link >= 0 && bestPrev > 0.0 ? link : -1;
    }
    int32_t end = n - 1;
    double endScore = -1e30;
    for (int32_t i = std::max(0, n - static_cast<int32_t>(std::ceil(period))); i < n; ++i) {
        if (score[static_cast<size_t>(i)] > endScore) {
            endScore = score[static_cast<size_t>(i)];
            end = i;
        }
    }
    std::vector<int32_t> beats;
    for (int32_t i = end; i >= 0; i = back[static_cast<size_t>(i)]) beats.push_back(i);
    std::reverse(beats.begin(), beats.end());
    if (beats.size() < 4) return result;

    std::vector<double> strength;
    for (int32_t b : beats) {
        double m = 0.0;
        for (int32_t k = std::max(0, b - 2); k <= std::min(n - 1, b + 2); ++k) m = std::max(m, o[static_cast<size_t>(k)]);
        strength.push_back(m);
    }
    std::vector<double> sorted = strength;
    std::nth_element(sorted.begin(), sorted.begin() + static_cast<std::ptrdiff_t>(sorted.size() / 2), sorted.end());
    const double floor = 0.25 * sorted[sorted.size() / 2];
    size_t first = 0;
    while (first < beats.size() && strength[first] < floor) ++first;
    size_t last = beats.size();
    while (last > first && strength[last - 1] < floor) --last;
    if (last - first < 4) return result;
    std::vector<double> gaps;
    for (size_t i = first + 1; i < last; ++i) gaps.push_back(beats[i] - beats[i - 1]);
    std::nth_element(gaps.begin(), gaps.begin() + static_cast<std::ptrdiff_t>(gaps.size() / 2), gaps.end());
    const double medianGap = gaps[gaps.size() / 2];
    double refined = medianGap;
    {
        double total = 0.0;
        int32_t count = 0;
        for (size_t i = first + 1; i < last; ++i) {
            const double g = beats[i] - beats[i - 1];
            if (std::fabs(g - medianGap) < 0.15 * medianGap) {
                total += g;
                ++count;
            }
        }
        if (count > 0) refined = total / count;
    }
    result.bpm = 60.0 * fps / refined;
    result.firstBeat = std::max(0.0, (beats[first] * static_cast<double>(kHop) + kHop / 2.0) / (fps * kHop));
    result.beats = static_cast<int32_t>(last - first);
    return result;
}

bool AudioImporter::begin(const std::string &path, int32_t inputRate, int32_t outputRate) {
    if (inputRate <= 0 || outputRate <= 0) return false;
    mPath = path;
    mOutputRate = outputRate;
    const int64_t g = std::gcd(static_cast<int64_t>(inputRate), static_cast<int64_t>(outputRate));
    mUp = outputRate / g;
    mDown = inputRate / g;
    mPassthrough = inputRate == outputRate;
    mInput.clear();
    mInputBase = 0;
    mInputCount = 0;
    mOutputIndex = 0;
    mWritten = 0;
    mFailed = false;
    mBlock.clear();
    mOnset.clear();
    if (!mPassthrough) {
        const double ratio = static_cast<double>(outputRate) / inputRate;
        const double cutoff = std::min(1.0, ratio) * 0.94;
        const double halfWidth = 24.0 / std::min(1.0, ratio);
        mFirst = -static_cast<int32_t>(std::ceil(halfWidth));
        mTaps = static_cast<int32_t>(std::ceil(halfWidth)) * 2 + 2;
        if (mUp > 4096) return false;
        const double beta = 9.0;
        const double norm = besselI0(beta);
        mTable.assign(static_cast<size_t>(mUp) * mTaps, 0.0f);
        for (int64_t phase = 0; phase < mUp; ++phase) {
            const double frac = static_cast<double>(phase) / mUp;
            for (int32_t k = 0; k < mTaps; ++k) {
                const double x = frac - (mFirst + k);
                if (std::fabs(x) >= halfWidth) continue;
                const double t = x / halfWidth;
                const double window = besselI0(beta * std::sqrt(std::max(0.0, 1.0 - t * t))) / norm;
                const double arg = kPi * cutoff * x;
                const double sinc = std::fabs(arg) < 1e-9 ? 1.0 : std::sin(arg) / arg;
                mTable[static_cast<size_t>(phase) * mTaps + k] = static_cast<float>(cutoff * sinc * window);
            }
        }
    }
    mMeter.prepare(outputRate);
    mFft = std::make_unique<Fft>(kWindow);
    mWindow.resize(kWindow);
    for (int32_t i = 0; i < kWindow; ++i) mWindow[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / kWindow));
    mFrame.assign(kWindow, 0.0f);
    mPrevious.assign(kWindow / 2 + 1, 0.0f);
    mSpectrum.assign(kWindow, {0.0f, 0.0f});
    mFrameFill = 0;
    mHopCounter = 0;
    return mWriter.open(path, outputRate, 1, WavFormat::Pcm16);
}

void AudioImporter::analyze(float value) {
    mFrame[static_cast<size_t>(mFrameFill)] = value;
    mFrameFill = (mFrameFill + 1) % kWindow;
    if (++mHopCounter < kHop) return;
    mHopCounter = 0;
    for (int32_t i = 0; i < kWindow; ++i) {
        const float x = mFrame[static_cast<size_t>((mFrameFill + i) % kWindow)];
        mSpectrum[static_cast<size_t>(i)] = {x * mWindow[static_cast<size_t>(i)], 0.0f};
    }
    mFft->forward(mSpectrum);
    const int32_t top = std::min(kWindow / 2, static_cast<int32_t>(8000.0 * kWindow / mOutputRate));
    double flux = 0.0;
    for (int32_t k = 1; k <= top; ++k) {
        const float magnitude = std::log1p(1000.0f * std::abs(mSpectrum[static_cast<size_t>(k)]));
        flux += std::max(0.0f, magnitude - mPrevious[static_cast<size_t>(k)]);
        mPrevious[static_cast<size_t>(k)] = magnitude;
    }
    mOnset.push_back(static_cast<float>(flux));
}

void AudioImporter::emit(float value) {
    mBlock.push_back(value);
    mMeter.push(value, value);
    analyze(value);
    if (mBlock.size() >= 8192) {
        if (!mWriter.write(mBlock.data(), mBlock.size())) mFailed = true;
        mWritten += static_cast<int64_t>(mBlock.size());
        mBlock.clear();
    }
}

bool AudioImporter::push(const float *samples, size_t count) {
    if (mFailed || !mWriter.isOpen()) return false;
    if (mPassthrough) {
        for (size_t i = 0; i < count; ++i) emit(samples[i]);
        return !mFailed;
    }
    mInput.insert(mInput.end(), samples, samples + count);
    mInputCount += static_cast<int64_t>(count);
    while (true) {
        const int64_t numerator = mOutputIndex * mDown;
        const int64_t base = numerator / mUp;
        if (base + mFirst + mTaps > mInputCount) break;
        const int64_t phase = numerator % mUp;
        const float *c = mTable.data() + static_cast<size_t>(phase) * mTaps;
        double acc = 0.0;
        for (int32_t k = 0; k < mTaps; ++k) {
            const int64_t idx = base + mFirst + k;
            if (idx < mInputBase) continue;
            acc += static_cast<double>(c[k]) * mInput[static_cast<size_t>(idx - mInputBase)];
        }
        emit(static_cast<float>(acc));
        ++mOutputIndex;
    }
    const int64_t keepFrom = std::max<int64_t>(mInputBase, (mOutputIndex * mDown) / mUp + mFirst - 1);
    if (keepFrom - mInputBase > 65536) {
        mInput.erase(mInput.begin(), mInput.begin() + static_cast<std::ptrdiff_t>(keepFrom - mInputBase));
        mInputBase = keepFrom;
    }
    return !mFailed;
}

ImportResult AudioImporter::finish() {
    ImportResult result;
    if (!mWriter.isOpen()) return result;
    if (!mPassthrough && !mFailed) {
        const int64_t expected = mInputCount * mUp / mDown;
        std::vector<float> zeros(static_cast<size_t>(mTaps + 4), 0.0f);
        const int64_t realCount = mInputCount;
        push(zeros.data(), zeros.size());
        while (mOutputIndex > expected && !mBlock.empty()) {
            mBlock.pop_back();
            --mOutputIndex;
        }
        mInputCount = realCount;
    }
    if (!mBlock.empty()) {
        if (!mWriter.write(mBlock.data(), mBlock.size())) mFailed = true;
        mWritten += static_cast<int64_t>(mBlock.size());
        mBlock.clear();
    }
    const bool closed = mWriter.close();
    result.ok = closed && !mFailed && mWritten > 0;
    result.frames = mWritten;
    result.loudness = mMeter.integrated();
    result.tempo = estimateTempo(mOnset, static_cast<double>(mOutputRate) / kHop);
    if (!result.ok) std::remove(mPath.c_str());
    return result;
}

void AudioImporter::cancel() {
    mWriter.close();
    std::remove(mPath.c_str());
}
