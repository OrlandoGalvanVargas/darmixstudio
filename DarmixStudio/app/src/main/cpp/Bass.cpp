#include "Bass.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <cstdlib>
#include <initializer_list>
#include <utility>

namespace {

    constexpr double kPi = 3.14159265358979323846;
    constexpr size_t kHarmonics = 12;
    constexpr float kShapeStart = 52.0f;
    constexpr float kShapeFull = 57.0f;
    constexpr float kShapeStrength = 1.0f;
    constexpr float kMaxCut = -30.0f;
    constexpr float kMaxBoost = 6.0f;
    constexpr float kReleaseFactor = 0.85f;
    constexpr size_t kFillAhead = 6;
    constexpr size_t kBands = 4;
    constexpr float kBandSlope = 15.0f;
    constexpr double kCombStart = 4.0;
    constexpr double kGenericCorner = 400.0;
    constexpr float kGenericSlope = 18.0f;
    constexpr float kGenericFloor = 40.0f;
    constexpr double kClickCorner = 1500.0;
    constexpr float kClickTime = 0.04f;
    constexpr float kClickBoost = 2.5f;
    constexpr float kGrainDrive = 3.0f;
    constexpr float kRingFloor = 0.35f;
    constexpr float kRingTime = 0.4f;
    constexpr float kCombDepth = 24.0f;
    constexpr float kAttackLift = 12.0f;
    constexpr float kAttackFrames = 2.0f;
    constexpr size_t kFillBehind = 8;
    constexpr size_t kSpan = 6;
    constexpr float kSpanDecay = 0.3f;
    constexpr float kSteadyMax = 12.0f;
    constexpr size_t kStableHarmonics = 24;
    constexpr double kStableMaxHz = 4000.0;
    constexpr size_t kStableSpan = 8;
    constexpr size_t kPitchSpan = 6;
    constexpr size_t kTailFrames = 3;
    constexpr double kOnsetLag = 0.08;
    constexpr float kPickMix = 0.5f;
    constexpr double kPickTime = 0.012;
    constexpr float kOnsetFloor = 0.02f;
    constexpr float kOnsetRatio = 3.0f;
    constexpr double kOnsetGap = 0.05;
    constexpr size_t kPitchHarmonics = 6;
    constexpr float kMaxBoostFundamental = 12.0f;
    constexpr size_t kAnchorFrom = 1;
    constexpr size_t kAnchorTo = 3;
    constexpr std::array<float, 3> kAnchors{64.0f, 85.0f, 118.0f};
    constexpr std::array<std::array<float, kHarmonics>, 3> kTargets{{
                                                                            std::array<float, kHarmonics>{0.7f, -2.2f, -8.6f, -7.8f, -7.4f, -14.8f, -19.9f, -21.5f, -27.9f, -38.6f, -42.6f, -46.6f},
                                                                            std::array<float, kHarmonics>{0.0f, -4.1f, -12.5f, -11.9f, -14.9f, -22.2f, -26.3f, -32.6f, -38.2f, -41.9f, -45.9f, -49.9f},
                                                                            std::array<float, kHarmonics>{-4.5f, -6.4f, -25.7f, -23.9f, -37.3f, -42.9f, -50.2f, -56.3f, -59.5f, -63.9f, -67.9f, -71.9f}
                                                                    }};

    float wrapPhase(float p) {
        const auto twoPi = static_cast<float>(2.0 * kPi);
        p -= twoPi * std::floor((p + static_cast<float>(kPi)) / twoPi);
        return p;
    }

    float dbToGain(float db) { return std::pow(10.0f, db / 20.0f); }

    double logCosh(double x) {
        const double a = std::fabs(x);
        return a + std::log1p(std::exp(-2.0 * a)) - 0.6931471805599453;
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

    enum Kind { kHp, kLp, kPeak, kLowShelf, kHighShelf };

    struct Band {
        Kind kind;
        double frequency;
        double gainDb;
        double q;
    };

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

    std::vector<float> shiftDown(const std::vector<float> &source) {
        const auto length = static_cast<int64_t>(source.size());
        constexpr int n = 4096;
        constexpr int analysisHop = 1024;
        constexpr int synthesisHop = 512;
        constexpr int bins = n / 2 + 1;
        constexpr int offset = n / 2;

        std::vector<float> window(n);
        for (int i = 0; i < n; ++i) window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));

        const int64_t frames = length / analysisHop + 3;
        const auto stretchedSize = static_cast<size_t>(length / 2 + 2 * n);
        std::vector<float> stretched(stretchedSize, 0.0f);
        std::vector<float> norm(stretchedSize, 0.0f);

        Fft fft(n);
        std::vector<std::complex<float>> buffer(n);
        std::vector<float> magnitude(bins);
        std::vector<float> previousMagnitude(bins, 0.0f);
        std::vector<float> phase(bins);
        std::vector<float> previousPhase(bins, 0.0f);
        std::vector<float> synthPhase(bins, 0.0f);
        std::vector<float> outPhase(bins);
        std::vector<int> peakOf(bins);
        bool first = true;
        double fluxAverage = 0.0;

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
            double flux = 0.0;
            double total = 0.0;
            for (int k = 0; k < bins; ++k) {
                magnitude[static_cast<size_t>(k)] = std::abs(buffer[static_cast<size_t>(k)]);
                phase[static_cast<size_t>(k)] = std::arg(buffer[static_cast<size_t>(k)]);
                const double rise = magnitude[static_cast<size_t>(k)] - previousMagnitude[static_cast<size_t>(k)];
                if (rise > 0.0) flux += rise;
                total += magnitude[static_cast<size_t>(k)];
            }
            const double relative = total > 1e-9 ? flux / total : 0.0;
            const bool transient = !first && relative > 0.35 && relative > fluxAverage * 2.0;
            fluxAverage = fluxAverage * 0.9 + relative * 0.1;

            for (int k = 0; k < bins; ++k) {
                const float omega = static_cast<float>(2.0 * kPi * k / n);
                if (first || transient) {
                    synthPhase[static_cast<size_t>(k)] = phase[static_cast<size_t>(k)];
                } else {
                    const float delta = wrapPhase(phase[static_cast<size_t>(k)] - previousPhase[static_cast<size_t>(k)] -
                                                  omega * static_cast<float>(analysisHop));
                    const float instant = omega + delta / static_cast<float>(analysisHop);
                    synthPhase[static_cast<size_t>(k)] = wrapPhase(synthPhase[static_cast<size_t>(k)] + instant * static_cast<float>(synthesisHop));
                }
            }
            if (!transient && !first) {
                int lastPeak = 0;
                for (int k = 0; k < bins; ++k) {
                    const float c = magnitude[static_cast<size_t>(k)];
                    const float l = k > 0 ? magnitude[static_cast<size_t>(k - 1)] : -1.0f;
                    const float r = k + 1 < bins ? magnitude[static_cast<size_t>(k + 1)] : -1.0f;
                    if (c > l && c >= r) lastPeak = k;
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
            } else {
                for (int k = 0; k < bins; ++k) outPhase[static_cast<size_t>(k)] = synthPhase[static_cast<size_t>(k)];
            }
            previousPhase = phase;
            previousMagnitude = magnitude;
            first = false;
            if (energy <= 1e-12f) continue;

            for (int k = 0; k < bins; ++k) {
                const std::complex<float> v = std::polar(magnitude[static_cast<size_t>(k)], outPhase[static_cast<size_t>(k)]);
                buffer[static_cast<size_t>(k)] = v;
                if (k > 0 && k < n / 2) buffer[static_cast<size_t>(n - k)] = std::conj(v);
            }
            fft.inverse(buffer);
            const int64_t outBegin = m * synthesisHop - n / 2 + offset;
            for (int i = 0; i < n; ++i) {
                const int64_t idx = outBegin + i;
                if (idx < 0 || idx >= static_cast<int64_t>(stretchedSize)) continue;
                const float w = window[static_cast<size_t>(i)];
                stretched[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].real() * w;
                norm[static_cast<size_t>(idx)] += w * w;
            }
        }
        float normMax = 0.0f;
        for (float v : norm) normMax = std::max(normMax, v);
        const float floorNorm = normMax * 0.1f;
        for (size_t i = 0; i < stretched.size(); ++i) stretched[i] /= std::max(norm[i], floorNorm);

        constexpr int half = 8;
        std::array<float, 2 * half> kernel{};
        for (int t = 0; t < 2 * half; ++t) {
            const double x = (t - half) + 0.5;
            const double sinc = std::sin(kPi * x) / (kPi * x);
            const double w = 0.42 + 0.5 * std::cos(kPi * x / (half + 0.5)) + 0.08 * std::cos(2.0 * kPi * x / (half + 0.5));
            kernel[static_cast<size_t>(t)] = static_cast<float>(sinc * w);
        }
        float sum = 0.0f;
        for (float k : kernel) sum += k;
        for (float &k : kernel) k /= sum;

        std::vector<float> out(source.size(), 0.0f);
        for (int64_t i = 0; i < length; ++i) {
            const int64_t base = i / 2 + offset;
            if ((i & 1) == 0) {
                if (base < static_cast<int64_t>(stretchedSize)) out[static_cast<size_t>(i)] = stretched[static_cast<size_t>(base)];
            } else {
                float acc = 0.0f;
                for (int t = 0; t < 2 * half; ++t) {
                    const int64_t idx = base + t - half + 1;
                    if (idx >= 0 && idx < static_cast<int64_t>(stretchedSize)) acc += kernel[static_cast<size_t>(t)] * stretched[static_cast<size_t>(idx)];
                }
                out[static_cast<size_t>(i)] = acc;
            }
        }
        return out;
    }

    void transplantEnvelope(const std::vector<float> &reference, std::vector<float> &target, int32_t sampleRate) {
        const size_t n = target.size();
        if (n == 0) return;
        double refEnergy = 0.0;
        double tgtEnergy = 0.0;
        for (size_t i = 0; i < n; ++i) {
            refEnergy += static_cast<double>(reference[i]) * reference[i];
            tgtEnergy += static_cast<double>(target[i]) * target[i];
        }
        if (tgtEnergy <= 1e-12) return;
        const auto match = static_cast<float>(std::sqrt(refEnergy / tgtEnergy));
        for (float &v : target) v *= match;
        const auto k = static_cast<float>(1.0 - std::exp(-1.0 / (0.004 * sampleRate)));
        std::vector<float> ref(n);
        std::vector<float> tgt(n);
        float a = 0.0f;
        float b = 0.0f;
        for (size_t i = 0; i < n; ++i) {
            a += (reference[i] * reference[i] - a) * k;
            b += (target[i] * target[i] - b) * k;
            ref[i] = a;
            tgt[i] = b;
        }
        a = 0.0f;
        for (size_t i = n; i-- > 0;) {
            a += (reference[i] * reference[i] - a) * k;
            ref[i] = std::max(ref[i], a * 0.5f);
        }
        const auto release = static_cast<float>(1.0 - std::exp(-1.0 / (0.02 * sampleRate)));
        float g = 1.0f;
        for (size_t i = 0; i < n; ++i) {
            const float limit = std::sqrt((2.25f * ref[i] + 1e-12f) / (tgt[i] + 1e-12f));
            const float targetGain = std::min(1.0f, limit);
            g = targetGain < g ? targetGain : g + (targetGain - g) * release;
            target[i] *= g;
        }
    }

    struct PitchTrack {
        std::vector<float> f0;
        int32_t sampleRate = 48000;
        std::vector<float> level;
        size_t frames = 0;
        size_t hop = 0;
        size_t lead = 0;
        float maxLevel = 1e-9f;

        float bassAt(size_t i) const {
            const size_t fr = i >= lead ? (i - lead) / hop : 0;
            return fr < frames && f0[fr] > 0.0f && level[fr] > maxLevel * 0.02f ? f0[fr] * 0.5f : 0.0f;
        }

        float levelAt(size_t i) const {
            const size_t fr = i >= lead ? (i - lead) / hop : 0;
            return fr < frames ? level[fr] : 0.0f;
        }
    };

    PitchTrack trackPitch(const std::vector<float> &input, int32_t sampleRate) {
        PitchTrack track;
        const size_t n = input.size();
        if (n < 4096) return track;
        constexpr int factor = 4;
        const double rate = static_cast<double>(sampleRate) / factor;
        std::array<Biquad, 4> lp;
        for (auto &f : lp) f.set(BiquadDesign::lowPass(sampleRate, 1800.0, 0.7071));
        std::vector<float> low(n / factor);
        for (size_t i = 0; i < n; ++i) {
            float v = input[i];
            for (auto &f : lp) v = f.process(v);
            if (i % factor == 0 && i / factor < low.size()) low[i / factor] = v;
        }
        const int window = static_cast<int>(0.064 * rate);
        const int hop = static_cast<int>(0.01 * rate);
        const int tauMin = static_cast<int>(rate / 700.0);
        const int tauMax = static_cast<int>(rate / 65.0);
        const size_t frames = low.size() > static_cast<size_t>(window + tauMax) ? (low.size() - window - tauMax) / hop : 0;
        track.f0.assign(frames + 1, 0.0f);
        track.level.assign(frames + 1, 0.0f);
        std::vector<double> d(static_cast<size_t>(tauMax + 2));
        for (size_t fr = 0; fr < frames; ++fr) {
            const size_t start = fr * static_cast<size_t>(hop);
            double energy = 0.0;
            for (int j = 0; j < window; ++j) energy += static_cast<double>(low[start + j]) * low[start + j];
            track.level[fr] = static_cast<float>(std::sqrt(energy / window));
            track.maxLevel = std::max(track.maxLevel, track.level[fr]);
            d[0] = 1.0;
            double running = 0.0;
            int chosen = -1;
            for (int tau = 1; tau <= tauMax; ++tau) {
                double s = 0.0;
                for (int j = 0; j < window; ++j) {
                    const double diff = static_cast<double>(low[start + j]) - low[start + j + static_cast<size_t>(tau)];
                    s += diff * diff;
                }
                running += s;
                d[static_cast<size_t>(tau)] = running > 0.0 ? s * tau / running : 1.0;
            }
            for (int tau = tauMin; tau < tauMax; ++tau) {
                if (d[static_cast<size_t>(tau)] < 0.2) {
                    while (tau + 1 < tauMax && d[static_cast<size_t>(tau + 1)] < d[static_cast<size_t>(tau)]) ++tau;
                    chosen = tau;
                    break;
                }
            }
            if (chosen > 0) {
                const double a = d[static_cast<size_t>(chosen - 1)];
                const double b = d[static_cast<size_t>(chosen)];
                const double c = d[static_cast<size_t>(chosen + 1)];
                const double denom = a - 2.0 * b + c;
                const double shift = std::fabs(denom) > 1e-12 ? 0.5 * (a - c) / denom : 0.0;
                track.f0[fr] = static_cast<float>(rate / (chosen + std::clamp(shift, -0.5, 0.5)));
            }
        }
        track.sampleRate = sampleRate;
        track.frames = frames;
        track.hop = static_cast<size_t>(hop) * factor;
        track.lead = static_cast<size_t>(window / 2) * factor;
        return track;
    }

    float registerWeight(float bassFreq) {
        return bassFreq > 0.0f ? std::clamp((bassFreq - kShapeStart) / (kShapeFull - kShapeStart), 0.0f, 1.0f) : 0.0f;
    }

    void targetProfile(float bassFreq, std::array<float, kHarmonics> &out) {
        const float x = std::log2(std::max(bassFreq, 1.0f));
        size_t lo = 0;
        while (lo + 2 < kAnchors.size() && x > std::log2(kAnchors[lo + 1])) ++lo;
        const float a = std::log2(kAnchors[lo]);
        const float b = std::log2(kAnchors[lo + 1]);
        const float t = std::clamp((x - a) / (b - a), 0.0f, 1.0f);
        for (size_t m = 0; m < kHarmonics; ++m) out[m] = kTargets[lo][m] + (kTargets[lo + 1][m] - kTargets[lo][m]) * t;
    }

    float powerSum(const std::array<float, kHarmonics> &db, size_t from, size_t to) {
        double s = 0.0;
        for (size_t m = from; m <= to; ++m) s += std::pow(10.0, db[m] / 10.0);
        return static_cast<float>(10.0 * std::log10(s + 1e-30));
    }

    struct ShapeResult {
        std::vector<float> core;
    };

    ShapeResult shapeHarmonics(std::vector<float> &signal, const PitchTrack &track, int32_t sampleRate) {
        ShapeResult result;
        const auto length = static_cast<int64_t>(signal.size());
        if (length < 4096 || track.frames == 0) return result;
        constexpr int n = 4096;
        constexpr int hop = 1024;
        constexpr int bins = n / 2 + 1;
        const double binHz = static_cast<double>(sampleRate) / n;
        std::vector<float> window(n);
        for (int i = 0; i < n; ++i) window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));
        Fft fft(n);
        std::vector<std::complex<float>> buffer(n);
        const auto frames = static_cast<size_t>(length / hop + 8);

        auto load = [&](size_t f) {
            const int64_t begin = static_cast<int64_t>(f) * hop - n / 2;
            bool any = false;
            for (int i = 0; i < n; ++i) {
                const int64_t idx = begin + i;
                const float v = idx >= 0 && idx < length ? signal[static_cast<size_t>(idx)] : 0.0f;
                any = any || v != 0.0f;
                buffer[static_cast<size_t>(i)] = {v * window[static_cast<size_t>(i)], 0.0f};
            }
            return any;
        };

        std::vector<float> freqs(frames, 0.0f);
        std::vector<int> segment(frames, -1);
        std::vector<std::array<float, kHarmonics>> measured(frames);
        std::vector<std::array<float, kBands>> bandLevel(frames);
        int segmentId = -1;
        float previous = 0.0f;
        for (size_t f = 0; f < frames; ++f) {
            const int64_t center = std::clamp<int64_t>(static_cast<int64_t>(f) * hop, 0, length - 1);
            const float freq = track.bassAt(static_cast<size_t>(center));
            if (freq <= 0.0f || !load(f)) {
                previous = 0.0f;
                continue;
            }
            fft.forward(buffer);
            for (size_t m = 0; m < kHarmonics; ++m) {
                const double h = static_cast<double>(m + 1) * freq;
                const int k0 = std::max(1, static_cast<int>(std::floor((h - 0.3 * freq) / binHz)));
                const int k1 = std::min(bins - 1, static_cast<int>(std::ceil((h + 0.3 * freq) / binHz)));
                float peak = 1e-12f;
                for (int k = k0; k <= k1; ++k) peak = std::max(peak, std::abs(buffer[static_cast<size_t>(k)]));
                measured[f][m] = 20.0f * std::log10(peak);
            }
            for (size_t b = 0; b < kBands; ++b) {
                const double lo = static_cast<double>(kHarmonics) * std::pow(2.0, static_cast<double>(b)) * freq;
                const int k0 = std::max(1, static_cast<int>(std::ceil(lo / binHz)));
                const int k1 = std::min(bins - 1, static_cast<int>(std::floor(2.0 * lo / binHz)));
                float peak = 1e-12f;
                for (int k = k0; k <= k1; ++k) peak = std::max(peak, std::abs(buffer[static_cast<size_t>(k)]));
                bandLevel[f][b] = 20.0f * std::log10(peak);
            }
            if (previous <= 0.0f || std::fabs(freq / previous - 1.0f) > 0.06f) ++segmentId;
            segment[f] = segmentId;
            freqs[f] = freq;
            previous = freq;
        }

        std::vector<std::array<float, kHarmonics>> gains(frames);
        std::vector<std::array<float, kBands>> bandGains(frames);
        std::array<float, kBands> heldBands{};
        std::vector<float> fundamental(frames, 0.0f);
        std::array<float, kHarmonics> envelope{};
        std::array<float, kHarmonics> target{};
        std::array<float, kHarmonics> held{};
        float heldFreq = 0.0f;
        std::vector<float> heldFreqs(frames, 0.0f);
        for (size_t f = 0; f < frames; ++f) {
            if (segment[f] < 0) {
                for (float &g : held) g *= kReleaseFactor;
                for (float &g : heldBands) g *= kReleaseFactor;
                gains[f] = held;
                bandGains[f] = heldBands;
                heldFreqs[f] = heldFreq;
                continue;
            }
            const size_t from = f >= kSpan ? f - kSpan : 0;
            const size_t to = std::min(frames - 1, f + kSpan);
            envelope = measured[f];
            for (size_t j = from; j <= to; ++j) {
                if (segment[j] != segment[f]) continue;
                for (size_t m = 0; m < kHarmonics; ++m) envelope[m] = std::max(envelope[m], measured[j][m] - kSpanDecay * std::fabs(static_cast<float>(j) - static_cast<float>(f)));
            }
            const float freq = freqs[f];
            targetProfile(freq, target);
            const float envelopeRef = powerSum(envelope, kAnchorFrom, kAnchorTo);
            const float targetRef = powerSum(target, kAnchorFrom, kAnchorTo);
            const float weight = registerWeight(freq);
            double before = 0.0;
            double after = 0.0;
            std::array<float, kHarmonics> g{};
            for (size_t m = 0; m < kHarmonics; ++m) {
                const float wanted = kShapeStrength * ((target[m] - targetRef) - (envelope[m] - envelopeRef));
                g[m] = std::clamp(wanted, kMaxCut, m == 0 ? kMaxBoostFundamental : kMaxBoost);
                before += std::pow(10.0, envelope[m] / 10.0);
                after += std::pow(10.0, (envelope[m] + g[m]) / 10.0);
            }
            const float keep = std::clamp(static_cast<float>(10.0 * std::log10((before + 1e-30) / (after + 1e-30))), kMaxCut, 0.0f);
            for (size_t m = 0; m < kHarmonics; ++m) {
                const float steady = std::min(envelope[m] - measured[f][m], kSteadyMax);
                g[m] = (g[m] + keep + steady) * weight;
            }
            std::array<float, kBands> bg{};
            for (size_t b = 0; b < kBands; ++b) {
                const float wanted = (target[kHarmonics - 1] - kBandSlope * (static_cast<float>(b) + 0.5f) - targetRef) - (bandLevel[f][b] - envelopeRef);
                bg[b] = (std::clamp(wanted, kMaxCut, 0.0f) + keep) * weight;
            }
            gains[f] = g;
            bandGains[f] = bg;
            heldBands = bg;
            held = g;
            heldFreq = freq;
            heldFreqs[f] = freq;
        }

        std::vector<float> frameWeight(frames, 0.0f);
        std::vector<float> attackLift(frames, 0.0f);
        size_t segmentStart = 0;
        for (size_t f = 0; f < frames; ++f) {
            if (segment[f] < 0) continue;
            if (f == 0 || segment[f - 1] != segment[f]) segmentStart = f;
            frameWeight[f] = registerWeight(freqs[f]);
            attackLift[f] = kAttackLift * std::exp(-static_cast<float>(f - segmentStart) / kAttackFrames);
        }
        std::vector<float> voicedFreqs = heldFreqs;
        std::vector<std::array<float, kHarmonics>> voicedGains = gains;
        std::vector<std::array<float, kBands>> voicedBands = bandGains;
        for (size_t f = 0; f < frames; ++f) {
            if (segment[f] >= 0) continue;
            size_t source = frames;
            for (size_t j = f + 1; j < frames && j <= f + kFillAhead; ++j) {
                if (segment[j] >= 0) {
                    source = j;
                    break;
                }
            }
            if (source == frames) {
                for (size_t j = f; j > 0 && f - j < kFillBehind; --j) {
                    if (segment[j - 1] >= 0) {
                        source = j - 1;
                        break;
                    }
                }
            }
            if (source == frames) {
                heldFreqs[f] = 0.0f;
                continue;
            }
            heldFreqs[f] = voicedFreqs[source];
            frameWeight[f] = frameWeight[source];
            attackLift[f] = source > f ? kAttackLift : 0.0f;
            gains[f] = voicedGains[source];
            bandGains[f] = voicedBands[source];
        }

        std::vector<float> out(signal.size(), 0.0f);
        std::vector<float> core(signal.size(), 0.0f);
        std::vector<float> norm(signal.size(), 0.0f);
        std::vector<std::complex<float>> low(n);
        for (size_t f = 0; f < frames; ++f) {
            if (!load(f)) continue;
            fft.forward(buffer);
            const float freq = heldFreqs[f];
            const auto &g = gains[f];
            const auto &bg = bandGains[f];
            const float comb = kCombDepth * frameWeight[f];
            const float lift = attackLift[f] * frameWeight[f];
            for (auto &v : low) v = {0.0f, 0.0f};
            for (int k = 0; k < bins; ++k) {
                float db = 0.0f;
                float coreShare = 0.0f;
                if (freq <= 0.0f) {
                    const double hz = std::max(k * binHz, 1.0);
                    db = -std::min(kGenericFloor, kGenericSlope * static_cast<float>(std::max(0.0, std::log2(hz / kGenericCorner))));
                } else {
                    const double h = k * binHz / freq;
                    if (h <= 1.0) {
                        db = g[0];
                    } else if (h >= static_cast<double>(kHarmonics)) {
                        const double o = std::log2(h / static_cast<double>(kHarmonics));
                        if (o <= 0.5) {
                            db = g[kHarmonics - 1] + (bg[0] - g[kHarmonics - 1]) * static_cast<float>(o / 0.5);
                        } else {
                            const double pos = std::min(o - 0.5, static_cast<double>(kBands - 1));
                            const auto lower = std::min(static_cast<size_t>(pos), kBands - 1);
                            const size_t upper = std::min(lower + 1, kBands - 1);
                            const auto frac = static_cast<float>(pos - static_cast<double>(lower));
                            db = bg[lower] + (bg[upper] - bg[lower]) * frac;
                        }
                        db = std::min(db + lift, 0.0f);
                    } else {
                        const auto lower = static_cast<size_t>(std::floor(h));
                        const auto frac = static_cast<float>(h - static_cast<double>(lower));
                        db = g[lower - 1] + (g[lower] - g[lower - 1]) * frac;
                    }
                    coreShare = static_cast<float>(std::clamp((1.7 - h) / 0.4, 0.0, 1.0));
                    if (h > kCombStart) {
                        const double offset = std::fabs(h - std::round(h));
                        db -= comb * static_cast<float>(std::clamp((offset - 0.12) / 0.2, 0.0, 1.0));
                    }
                }
                const std::complex<float> v = buffer[static_cast<size_t>(k)] * dbToGain(db);
                buffer[static_cast<size_t>(k)] = v;
                low[static_cast<size_t>(k)] = v * coreShare;
                if (k > 0 && k < n / 2) {
                    buffer[static_cast<size_t>(n - k)] = std::conj(v);
                    low[static_cast<size_t>(n - k)] = std::conj(low[static_cast<size_t>(k)]);
                }
            }
            for (int k = 0; k < n; ++k) {
                const std::complex<float> l = low[static_cast<size_t>(k)];
                buffer[static_cast<size_t>(k)] += std::complex<float>(-l.imag(), l.real());
            }
            fft.inverse(buffer);
            const int64_t begin = static_cast<int64_t>(f) * hop - n / 2;
            for (int i = 0; i < n; ++i) {
                const int64_t idx = begin + i;
                if (idx < 0 || idx >= length) continue;
                const float w = window[static_cast<size_t>(i)];
                out[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].real() * w;
                core[static_cast<size_t>(idx)] += buffer[static_cast<size_t>(i)].imag() * w;
                norm[static_cast<size_t>(idx)] += w * w;
            }
        }
        for (size_t i = 0; i < signal.size(); ++i) {
            if (norm[i] > 1e-6f) {
                signal[i] = out[i] / norm[i];
                core[i] /= norm[i];
            }
        }
        result.core = std::move(core);
        return result;
    }

    std::vector<size_t> detectOnsets(const std::vector<float> &input, int32_t sampleRate) {
        std::vector<size_t> onsets;
        const size_t n = input.size();
        if (n == 0) return onsets;
        Biquad first;
        Biquad second;
        first.set(BiquadDesign::highPass(sampleRate, 1500.0, 0.7071));
        second.set(BiquadDesign::highPass(sampleRate, 1500.0, 0.7071));
        const double sr = sampleRate;
        const auto fastK = static_cast<float>(1.0 - std::exp(-1.0 / (0.001 * sr)));
        const auto slowK = static_cast<float>(1.0 - std::exp(-1.0 / (0.04 * sr)));
        std::vector<float> fast(n);
        std::vector<float> slow(n);
        float fe = 0.0f;
        float se = 0.0f;
        float peak = 0.0f;
        for (size_t i = 0; i < n; ++i) {
            const float v = std::fabs(second.process(first.process(input[i])));
            fe += (v - fe) * fastK;
            se += (v - se) * slowK;
            fast[i] = fe;
            slow[i] = se;
            peak = std::max(peak, fe);
        }
        const float floor = std::max(1e-5f, peak * kOnsetFloor);
        const auto gap = static_cast<size_t>(kOnsetGap * sr);
        bool any = false;
        size_t last = 0;
        for (size_t i = 0; i < n; ++i) {
            if (fast[i] > floor && fast[i] > kOnsetRatio * slow[i] && (!any || i - last > gap)) {
                onsets.push_back(i);
                last = i;
                any = true;
            }
        }
        return onsets;
    }

    struct NoteSpan {
        int64_t start = 0;
        int64_t end = 0;
        bool plucked = true;
    };

    void resynthesize(std::vector<float> &signal, std::vector<float> &core, const PitchTrack &track,
                      const std::vector<size_t> &onsets) {
        const auto length = static_cast<int64_t>(signal.size());
        if (length < 4096 || track.frames == 0) return;
        constexpr int n = 4096;
        constexpr int hop = 512;
        constexpr int bins = n / 2 + 1;
        constexpr size_t count = kStableHarmonics;
        const double sr = track.sampleRate;
        const double binHz = sr / n;
        std::vector<float> window(n);
        double windowSum = 0.0;
        for (int i = 0; i < n; ++i) {
            window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / n));
            windowSum += window[static_cast<size_t>(i)];
        }
        Fft fft(n);
        std::vector<std::complex<float>> buffer(n);
        std::vector<float> db(bins);
        const auto frames = static_cast<size_t>(length / hop + 1);
        std::vector<float> freqs(frames, 0.0f);
        std::vector<float> pitch(frames, 0.0f);
        std::vector<std::array<float, count>> level(frames);
        std::vector<std::array<float, count>> theta(frames);
        std::vector<std::array<bool, count>> valid(frames);
        for (size_t f = 0; f < frames; ++f) {
            valid[f].fill(false);
            const int64_t center = static_cast<int64_t>(f) * hop;
            const float freq = track.bassAt(static_cast<size_t>(std::min<int64_t>(center, length - 1)));
            freqs[f] = freq;
            if (freq <= 0.0f) continue;
            for (int i = 0; i < n; ++i) {
                const int64_t idx = center - n / 2 + i;
                const float v = idx >= 0 && idx < length ? signal[static_cast<size_t>(idx)] : 0.0f;
                buffer[static_cast<size_t>((i + n / 2) % n)] = {v * window[static_cast<size_t>(i)], 0.0f};
            }
            fft.forward(buffer);
            for (int k = 0; k < bins; ++k) db[static_cast<size_t>(k)] = 20.0f * std::log10(std::abs(buffer[static_cast<size_t>(k)]) + 1e-12f);
            double num = 0.0;
            double den = 0.0;
            for (size_t m = 0; m < count; ++m) {
                const double h = static_cast<double>(m + 1) * freq;
                if (h > kStableMaxHz) break;
                const int k0 = std::max(1, static_cast<int>(std::floor((h - 0.3 * freq) / binHz)));
                const int k1 = std::min(bins - 2, static_cast<int>(std::ceil((h + 0.3 * freq) / binHz)));
                int best = -1;
                for (int k = k0; k <= k1; ++k) {
                    if (best < 0 || db[static_cast<size_t>(k)] > db[static_cast<size_t>(best)]) best = k;
                }
                if (best <= k0 || best >= k1) continue;
                const float a = db[static_cast<size_t>(best - 1)];
                const float b = db[static_cast<size_t>(best)];
                const float c = db[static_cast<size_t>(best + 1)];
                const float denom = a - 2.0f * b + c;
                const float p = std::fabs(denom) > 1e-9f ? std::clamp(0.5f * (a - c) / denom, -0.5f, 0.5f) : 0.0f;
                level[f][m] = b - 0.25f * (a - c) * p;
                theta[f][m] = std::arg(buffer[static_cast<size_t>(best)]);
                valid[f][m] = true;
                if (m >= 1 && m < kPitchHarmonics) {
                    const double w = std::pow(10.0, level[f][m] / 10.0);
                    num += w * (best + p) * binHz / static_cast<double>(m + 1);
                    den += w;
                }
            }
            if (den > 0.0) pitch[f] = static_cast<float>(num / den);
        }

        std::vector<float> clean(pitch);
        for (size_t f = 0; f < frames; ++f) {
            if (pitch[f] <= 0.0f) continue;
            std::vector<float> around;
            for (size_t g = f >= 3 ? f - 3 : 0; g <= std::min(frames - 1, f + 3); ++g) {
                if (pitch[g] > 0.0f) around.push_back(pitch[g]);
            }
            std::nth_element(around.begin(), around.begin() + static_cast<std::ptrdiff_t>(around.size() / 2), around.end());
            const float median = around[around.size() / 2];
            const float ratio = pitch[f] / median;
            if (std::fabs(ratio - 2.0f) < 0.12f || std::fabs(ratio - 0.5f) < 0.03f) clean[f] = median;
        }

        std::vector<NoteSpan> notes;
        std::vector<size_t> noteFrom;
        std::vector<size_t> noteTo;
        size_t onsetIndex = 0;
        const auto lag = static_cast<int64_t>(kOnsetLag * sr);
        size_t frame = 0;
        while (frame < frames) {
            if (clean[frame] <= 0.0f) {
                ++frame;
                continue;
            }
            size_t g = frame;
            while (g + 1 < frames && clean[g + 1] > 0.0f && std::fabs(clean[g + 1] / clean[g] - 1.0f) <= 0.06f) ++g;
            const int64_t firstCenter = static_cast<int64_t>(frame) * hop;
            const int64_t lastCenter = static_cast<int64_t>(g) * hop;
            const bool afterGap = frame == 0 || clean[frame - 1] <= 0.0f;
            int64_t start = afterGap ? firstCenter - hop / 2 : firstCenter - hop / 2;
            bool plucked = afterGap;
            while (onsetIndex < onsets.size() && static_cast<int64_t>(onsets[onsetIndex]) < firstCenter - lag) ++onsetIndex;
            if (onsetIndex < onsets.size() && static_cast<int64_t>(onsets[onsetIndex]) <= firstCenter + hop) {
                start = static_cast<int64_t>(onsets[onsetIndex]);
                plucked = true;
                ++onsetIndex;
            }
            const bool beforeGap = g + 1 >= frames || clean[g + 1] <= 0.0f;
            int64_t end = beforeGap ? lastCenter + static_cast<int64_t>(kTailFrames) * hop : lastCenter + hop / 2;
            size_t pieceFrom = frame;
            int64_t pieceStart = std::max<int64_t>(start, 0);
            bool piecePlucked = plucked;
            while (onsetIndex < onsets.size() && static_cast<int64_t>(onsets[onsetIndex]) < lastCenter - 2 * hop) {
                const auto at = static_cast<int64_t>(onsets[onsetIndex]);
                const auto split = static_cast<size_t>((at + hop / 2) / hop);
                if (split > pieceFrom + 1 && split <= g) {
                    notes.push_back({pieceStart, at, piecePlucked});
                    noteFrom.push_back(pieceFrom);
                    noteTo.push_back(split - 1);
                    pieceFrom = split;
                    pieceStart = at;
                    piecePlucked = true;
                }
                ++onsetIndex;
            }
            notes.push_back({pieceStart, std::min<int64_t>(end, length), piecePlucked});
            noteFrom.push_back(pieceFrom);
            noteTo.push_back(g);
            frame = g + 1;
        }
        for (size_t k = 0; k + 1 < notes.size(); ++k) {
            if (notes[k].end > notes[k + 1].start) notes[k].end = notes[k + 1].start;
        }

        std::vector<float> synth(signal.size(), 0.0f);
        std::vector<float> first(signal.size(), 0.0f);
        std::vector<float> blend(signal.size(), 0.0f);
        const auto attackOnset = static_cast<int64_t>(0.0015 * sr);
        const auto fade = static_cast<int64_t>(0.008 * sr);
        const auto releaseFade = static_cast<int64_t>(0.04 * sr);
        const auto pickTime = static_cast<float>(kPickTime * sr);
        std::vector<double> phase;
        std::vector<float> notePitch;
        std::vector<std::array<float, count>> amp;
        for (size_t k = 0; k < notes.size(); ++k) {
            const int64_t start = std::clamp<int64_t>(notes[k].start, 0, length - 1);
            const int64_t limit = std::min<int64_t>(notes[k].end, length);
            if (limit - start < hop) continue;
            const bool plucked = notes[k].plucked;
            const bool joined = k + 1 < notes.size() && notes[k + 1].start <= limit;
            const int64_t end = joined ? std::min<int64_t>(limit + fade / 2, length) : limit;
            const int64_t release = joined ? fade : releaseFade;
            const size_t fa = noteFrom[k];
            const size_t fb = noteTo[k];
            const size_t firstVoiced = fa;
            const size_t lastVoiced = fb;
            const auto cleanFrom = static_cast<size_t>(std::clamp<int64_t>((start + n / 2 + hop - 1) / hop, static_cast<int64_t>(fa), static_cast<int64_t>(fb)));
            const auto cleanTo = static_cast<size_t>(std::clamp<int64_t>((limit - n / 2) / hop, static_cast<int64_t>(fa), static_cast<int64_t>(fb)));
            size_t ca = std::max(cleanFrom, firstVoiced);
            size_t cb = std::min(cleanTo, lastVoiced);
            if (ca > cb) {
                ca = firstVoiced;
                cb = lastVoiced;
            }
            const size_t total = static_cast<size_t>(end - start);
            const auto spanFrames = static_cast<size_t>((end - start) / hop + 2);
            notePitch.assign(spanFrames, 0.0f);
            amp.assign(spanFrames, {});
            std::vector<float> pool;
            for (size_t f = ca; f <= cb; ++f) {
                if (clean[f] > 0.0f) pool.push_back(clean[f]);
            }
            float meanPitch = clean[firstVoiced];
            if (!pool.empty()) {
                std::nth_element(pool.begin(), pool.begin() + static_cast<std::ptrdiff_t>(pool.size() / 2), pool.end());
                meanPitch = pool[pool.size() / 2];
            }
            for (size_t j = 0; j < spanFrames; ++j) {
                const size_t f = std::clamp(fa + j, ca, cb);
                double ps = 0.0;
                int pu = 0;
                for (size_t i = f >= kPitchSpan ? f - kPitchSpan : 0; i <= std::min(cb, f + kPitchSpan); ++i) {
                    if (i < ca || clean[i] <= 0.0f || std::fabs(clean[i] / meanPitch - 1.0f) > 0.08f) continue;
                    ps += clean[i];
                    ++pu;
                }
                notePitch[j] = pu > 0 ? static_cast<float>(ps / pu) : meanPitch;
                for (size_t m = 0; m < count; ++m) {
                    double s = 0.0;
                    int u = 0;
                    for (size_t i = f >= kStableSpan ? f - kStableSpan : 0; i <= std::min(cb, f + kStableSpan); ++i) {
                        if (i < ca || !valid[i][m]) continue;
                        s += level[i][m];
                        ++u;
                    }
                    amp[j][m] = u > 0 ? static_cast<float>(std::pow(10.0, s / u / 20.0) * 2.0 / windowSum) : 0.0f;
                }
            }
            phase.assign(total, 0.0);
            double ph = 0.0;
            for (size_t t = 0; t < total; ++t) {
                const double pos = static_cast<double>(start + static_cast<int64_t>(t)) / hop - static_cast<double>(fa);
                const auto j = static_cast<size_t>(std::clamp(pos, 0.0, static_cast<double>(spanFrames - 2)));
                const double frac = std::clamp(pos - static_cast<double>(j), 0.0, 1.0);
                const double fr = notePitch[j] + (notePitch[j + 1] - notePitch[j]) * frac;
                phase[t] = ph;
                ph += 2.0 * kPi * fr / sr;
            }
            std::array<double, count> offset{};
            std::array<double, count> offsetCos{};
            std::array<double, count> offsetSin{};
            for (size_t m = 0; m < count; ++m) {
                size_t f = ca;
                while (f <= cb && !valid[f][m]) ++f;
                if (f <= cb) {
                    const int64_t at = std::clamp<int64_t>(static_cast<int64_t>(f) * hop - start, 0, static_cast<int64_t>(total) - 1);
                    offset[m] = theta[f][m] - static_cast<double>(m + 1) * phase[static_cast<size_t>(at)];
                }
                offsetCos[m] = std::cos(offset[m]);
                offsetSin[m] = std::sin(offset[m]);
            }
            const float weight = registerWeight(meanPitch);
            const int64_t attack = plucked ? attackOnset : fade;
            for (size_t t = 0; t < total; ++t) {
                const int64_t idx = start + static_cast<int64_t>(t);
                if (idx >= length) break;
                const double pos = static_cast<double>(idx) / hop - static_cast<double>(fa);
                const auto j = static_cast<size_t>(std::clamp(pos, 0.0, static_cast<double>(spanFrames - 2)));
                const auto frac = static_cast<float>(std::clamp(pos - static_cast<double>(j), 0.0, 1.0));
                const auto ti = static_cast<int64_t>(t);
                float gate = std::min(1.0f, static_cast<float>(ti + 1) / static_cast<float>(attack));
                const float closing = std::clamp(static_cast<float>(end - idx) / static_cast<float>(release), 0.0f, 1.0f);
                gate = std::clamp(std::min(gate, closing), 0.0f, 1.0f);
                const double c1 = std::cos(phase[t]);
                const double s1 = std::sin(phase[t]);
                double ck = c1;
                double sk = s1;
                double acc = 0.0;
                for (size_t m = 0; m < count; ++m) {
                    const float a = amp[j][m] + (amp[j + 1][m] - amp[j][m]) * frac;
                    if (a > 0.0f) {
                        const double v = a * (ck * offsetCos[m] - sk * offsetSin[m]);
                        acc += v;
                        if (m == 0) first[static_cast<size_t>(idx)] += static_cast<float>(v * gate);
                    }
                    const double nc = ck * c1 - sk * s1;
                    sk = sk * c1 + ck * s1;
                    ck = nc;
                }
                synth[static_cast<size_t>(idx)] += static_cast<float>(acc * gate);
                const float pick = plucked ? kPickMix * std::exp(-static_cast<float>(ti) / pickTime) : 0.0f;
                const float b = weight * (1.0f - pick) * (release == fade ? 1.0f : closing);
                if (idx < limit) blend[static_cast<size_t>(idx)] = b;
                else blend[static_cast<size_t>(idx)] = std::max(blend[static_cast<size_t>(idx)], b * gate);
            }
        }
        const auto smooth = static_cast<float>(1.0 - std::exp(-1.0 / (0.002 * sr)));
        float b = 0.0f;
        for (size_t i = 0; i < signal.size(); ++i) {
            b += (blend[i] - b) * smooth;
            signal[i] += (synth[i] - signal[i]) * b;
            if (i < core.size()) core[i] += (first[i] - core[i]) * b;
        }
    }

    std::vector<float> synthesizeSub(const PitchTrack &track, const ShapeResult &shape, size_t n, int32_t sampleRate,
                                     const std::vector<float> &shifted) {
        std::vector<float> sub(n, 0.0f);
        if (track.frames == 0) return sub;
        const double sr = sampleRate;
        double phase = 0.0;
        float freq = 0.0f;
        float amp = 0.0f;
        float weight = 0.0f;
        const auto glide = static_cast<float>(1.0 - std::exp(-1.0 / (0.008 * sr)));
        const auto attack = static_cast<float>(1.0 - std::exp(-1.0 / (0.005 * sr)));
        const auto release = static_cast<float>(1.0 - std::exp(-1.0 / (0.06 * sr)));
        const auto weightSmooth = static_cast<float>(1.0 - std::exp(-1.0 / (0.01 * sr)));
        std::vector<float> body(n, 0.0f);
        std::vector<float> blend(n, 0.0f);
        for (size_t i = 0; i < n; ++i) {
            const float target = track.bassAt(i);
            const bool valid = target > 0.0f;
            const float targetAmp = valid ? track.levelAt(i) : 0.0f;
            if (valid) freq = freq <= 0.0f ? target : freq + (target - freq) * glide;
            weight += (registerWeight(freq) - weight) * weightSmooth;
            amp += (targetAmp - amp) * (targetAmp > amp ? attack : release);
            if (freq > 0.0f) {
                phase += 2.0 * kPi * freq / sr;
                if (phase > 2.0 * kPi) phase -= 2.0 * kPi;
            }
            const double s = std::sin(phase) + 0.25 * std::sin(2.0 * phase) + 0.08 * std::sin(3.0 * phase);
            body[i] = static_cast<float>(std::tanh(1.4 * s) / std::tanh(1.4)) * amp;
            blend[i] = weight;
        }
        double subEnergy = 0.0;
        double shiftEnergy = 0.0;
        for (size_t i = 0; i < n; ++i) {
            subEnergy += static_cast<double>(body[i]) * body[i];
            shiftEnergy += static_cast<double>(shifted[i]) * shifted[i];
        }
        const auto g = subEnergy > 1e-12 ? static_cast<float>(std::sqrt(shiftEnergy / subEnergy)) : 0.0f;
        for (size_t i = 0; i < n; ++i) {
            const float c = i < shape.core.size() ? shape.core[i] : 0.0f;
            sub[i] = body[i] * g * (1.0f - blend[i]) + c * blend[i];
        }
        return sub;
    }

}

BassSource renderBassSource(const std::vector<float> &input, int32_t sampleRate) {
    BassSource result;
    if (input.empty()) return result;
    std::vector<float> source(input.size());
    Biquad hp;
    hp.set(BiquadDesign::highPass(sampleRate, 60.0, 0.7071));
    for (size_t i = 0; i < input.size(); ++i) source[i] = hp.process(input[i]);
    result.shifted = shiftDown(source);
    transplantEnvelope(source, result.shifted, sampleRate);
    const PitchTrack track = trackPitch(source, sampleRate);
    const std::vector<float> plain = result.shifted;
    ShapeResult shape = shapeHarmonics(result.shifted, track, sampleRate);
    resynthesize(result.shifted, shape.core, track, detectOnsets(source, sampleRate));
    result.sub = synthesizeSub(track, shape, input.size(), sampleRate, plain);
    return result;
}

void BassChain::prepare(int32_t sampleRate) {
    mSampleRate = sampleRate;
    const auto sr = static_cast<float>(sampleRate);
    mEnvAttack = 1.0f - std::exp(-1.0f / (0.002f * sr));
    mEnvRelease = 1.0f - std::exp(-1.0f / (0.03f * sr));
    mPeakRelease = 1.0f - std::exp(-1.0f / (1.5f * sr));
    mFastK = 1.0f - std::exp(-1.0f / (0.001f * sr));
    mSlowK = 1.0f - std::exp(-1.0f / (0.03f * sr));
    mClickHp1.set(BiquadDesign::highPass(sampleRate, kClickCorner, 0.7071));
    mClickHp2.set(BiquadDesign::highPass(sampleRate, kClickCorner, 0.7071));
    mClickDecay = std::exp(-1.0f / (kClickTime * sr));
    mGrainHp1.set(BiquadDesign::highPass(sampleRate, 200.0, 0.7071));
    mGrainHp2.set(BiquadDesign::highPass(sampleRate, 200.0, 0.7071));
    mGrainEnvK = 1.0f - std::exp(-1.0f / (0.02f * sr));
    mRingDecay = std::exp(-1.0f / (kRingTime * sr));
    reset();
}

void BassChain::reset() {
    for (auto &b : mModel) b.reset();
    mEnvelope = 0.0f;
    mPeak = 0.0f;
    mClickHp1.reset();
    mClickHp2.reset();
    mFast = 0.0f;
    mSlow = 0.0f;
    mClickGain = 0.0f;
    mGrainHp1.reset();
    mGrainHp2.reset();
    mGrainEnv = 0.0f;
    mRing = 0.0f;
    mPedalHp.reset();
    mPedalLp.reset();
    mPedalMid.reset();
    mPedalPrev1 = 0.0f;
    mPedalPrev2 = 0.0f;
    for (auto &b : mAmpEq) b.reset();
    for (auto &b : mCab) b.reset();
    mAmpPrev = 0.0f;
}

void BassChain::configure(const BassControls &c) {
    const bool modelChanged = c.model != mControls.model;
    const bool pedalChanged = c.pedal != mControls.pedal;
    const bool ampChanged = c.amp != mControls.amp;
    mControls = c;
    const double sr = mSampleRate;

    std::array<Band, 8> bands{};
    int bandCount = 0;
    auto setBands = [&](std::initializer_list<Band> list) {
        bandCount = 0;
        for (const Band &b : list) {
            if (bandCount < static_cast<int>(bands.size())) bands[static_cast<size_t>(bandCount++)] = b;
        }
    };
    float decay = 0.0f;
    float trim = 0.0f;
    float bright = 0.0f;
    switch (std::clamp(c.model, 0, kBassModelCount - 1)) {
        case kBassJazz:
            setBands({{kHp, 32, 0, 0.707}, {kPeak, 60, 3.0, 1.0}, {kPeak, 400, -3.0, 0.8}, {kPeak, 1800, 2.5, 1.0}, {kLp, 6000, 0, 1.5}});
            trim = 0.0f;
            bright = 0.8f;
            break;
        case kBassHofner:
            setBands({{kHp, 38, 0, 0.707}, {kPeak, 110, 4.0, 0.9}, {kPeak, 300, 1.5, 1.0}, {kPeak, 1000, -2.0, 1.0}, {kLp, 1600, 0, 0.8}, {kLp, 2500, 0, 0.6}});
            decay = 0.6f;
            trim = 0.5f;
            bright = 0.0f;
            break;
        case kBassRickenbacker:
            setBands({{kHp, 35, 0, 0.707}, {kPeak, 100, 2.0, 1.0}, {kPeak, 1200, 4.0, 1.0}, {kPeak, 2500, 3.0, 1.2}, {kLp, 5000, 0, 2.0}});
            trim = -1.5f;
            bright = 1.3f;
            break;
        case kBassSix:
            setBands({{kHp, 55, 0, 0.707}, {kPeak, 800, 1.5, 1.0}, {kPeak, 1500, 3.0, 1.0}, {kLp, 5000, 0, 1.5}});
            trim = 1.0f;
            bright = 1.0f;
            break;
        case kBassActive:
            setBands({{kHp, 30, 0, 0.707}, {kPeak, 70, 3.0, 1.0}, {kPeak, 500, -4.0, 0.8}, {kPeak, 2500, 4.0, 1.0}, {kLp, 8000, 0, 0.8}});
            trim = -1.0f;
            bright = 1.1f;
            break;
        case kBassUpright:
            setBands({{kHp, 35, 0, 0.707}, {kPeak, 90, 4.0, 1.0}, {kPeak, 250, 2.0, 1.0}, {kPeak, 1000, -4.0, 0.8}, {kLp, 1200, 0, 0.707}, {kPeak, 2500, 2.0, 2.0}});
            decay = 0.5f;
            trim = 1.0f;
            bright = 0.15f;
            break;
        case kBassAcoustic:
            setBands({{kHp, 40, 0, 0.707}, {kPeak, 100, 3.0, 1.2}, {kPeak, 400, -2.0, 1.0}, {kPeak, 2500, 3.0, 1.0}, {kLp, 6000, 0, 0.707}});
            decay = 0.3f;
            trim = 0.0f;
            bright = 0.65f;
            break;
        default:
            setBands({{kHp, 32, 0, 0.707}, {kPeak, 80, 3.0, 1.0}, {kPeak, 250, -1.0, 1.0}, {kPeak, 700, 3.0, 1.0}, {kLp, 4000, 0, 1.2}});
            trim = 0.0f;
            bright = 0.55f;
            break;
    }
    mModelCount = std::min(bandCount, static_cast<int>(mModel.size()));
    for (int i = 0; i < mModelCount; ++i) mModel[static_cast<size_t>(i)].set(designBand(bands[static_cast<size_t>(i)], sr));
    mDecayShape = decay;
    mModelTrim = dbToGain(trim);
    mBright = bright;
    mSubGain = std::clamp(c.sub, 0.0f, 1.0f);
    mClickHpGain = std::clamp(c.attack, 0.0f, 1.0f);

    const float drive = std::clamp(c.pedalDrive, 0.0f, 1.0f);
    switch (c.pedal) {
        case kBassPedalOverdrive:
            mPedalHp.set(BiquadDesign::highPass(sr, 150.0, 0.7071));
            mPedalLp.set(BiquadDesign::lowPass(sr, 3500.0, 0.7071));
            mPedalMid.set(BiquadDesign::peaking(sr, 800.0, 3.0, 0.8));
            mPedalGain = dbToGain(6.0f + 24.0f * drive);
            mPedalOut = 0.24f;
            break;
        case kBassPedalFuzz:
            mPedalHp.set(BiquadDesign::highPass(sr, 120.0, 0.7071));
            mPedalLp.set(BiquadDesign::lowPass(sr, 3000.0, 0.7071));
            mPedalMid.set(BiquadDesign::peaking(sr, 1000.0, 2.0, 0.8));
            mPedalGain = dbToGain(20.0f + 25.0f * drive);
            mPedalOut = 0.15f;
            break;
        case kBassPedalMuff:
            mPedalHp.set(BiquadDesign::highPass(sr, 100.0, 0.7071));
            mPedalLp.set(BiquadDesign::lowPass(sr, 4000.0, 0.7071));
            mPedalMid.set(BiquadDesign::peaking(sr, 1000.0, -6.0, 0.7));
            mPedalGain = dbToGain(18.0f + 26.0f * drive);
            mPedalOut = 0.18f;
            break;
        default:
            break;
    }

    const float ampDrive = std::clamp(c.ampDrive, 0.0f, 1.0f);
    const double bassDb = (std::clamp(c.bass, 0.0f, 1.0f) - 0.5) * 24.0;
    const double midDb = (std::clamp(c.mid, 0.0f, 1.0f) - 0.5) * 20.0;
    const double trebleDb = (std::clamp(c.treble, 0.0f, 1.0f) - 0.5) * 24.0;
    mAmpEq[0].set(BiquadDesign::lowShelf(sr, 60.0, bassDb, 0.7));
    mAmpEq[1].set(BiquadDesign::peaking(sr, 800.0, midDb, 0.7));
    mAmpEq[2].set(BiquadDesign::highShelf(sr, 3000.0, trebleDb, 0.7));
    std::array<Band, 6> cab{};
    int cabCount = 0;
    auto setCab = [&](std::initializer_list<Band> list) {
        cabCount = 0;
        for (const Band &b : list) {
            if (cabCount < static_cast<int>(cab.size())) cab[static_cast<size_t>(cabCount++)] = b;
        }
    };
    switch (c.amp) {
        case kBassAmpTube:
            mAmpGain = dbToGain(2.0f + 16.0f * ampDrive);
            setCab({{kHp, 40, 0, 0.707}, {kPeak, 100, 2.0, 1.0}, {kPeak, 1500, -2.0, 1.0}, {kLp, 3500, 0, 0.8}});
            break;
        case kBassAmpSvt:
            mAmpGain = dbToGain(6.0f + 24.0f * ampDrive);
            setCab({{kHp, 45, 0, 0.707}, {kPeak, 80, 3.0, 1.0}, {kPeak, 600, -2.0, 1.0}, {kPeak, 2500, 3.0, 1.2}, {kLp, 5000, 0, 0.8}});
            break;
        default:
            mAmpGain = 1.0f;
            break;
    }
    mCabCount = std::min(cabCount, static_cast<int>(mCab.size()));
    for (int i = 0; i < mCabCount; ++i) mCab[static_cast<size_t>(i)].set(designBand(cab[static_cast<size_t>(i)], sr));
    const float reference = 0.25f;
    mAmpComp = c.amp == kBassAmpDirect ? 1.0f : reference / std::tanh(mAmpGain * reference);
    mLevel = dbToGain(std::clamp(c.levelDb, -24.0f, 12.0f));

    if (modelChanged) {
        for (auto &b : mModel) b.reset();
    }
    if (pedalChanged) {
        mPedalHp.reset();
        mPedalLp.reset();
        mPedalMid.reset();
    }
    if (ampChanged) {
        for (auto &b : mCab) b.reset();
    }
}

float BassChain::process(float shifted, float sub, float original) {
    float x = shifted + mSubGain * sub;

    const float level = std::fabs(original);
    mFast += (level - mFast) * mFastK;
    mSlow += (level - mSlow) * mSlowK;
    const float onset = mFast > 2.0f * mSlow + 1e-4f ? 1.0f : 0.0f;
    mClickGain = onset > mClickGain ? onset : mClickGain * mClickDecay;
    mRing = onset > mRing ? onset : mRing * mRingDecay;
    const float body = mGrainHp2.process(mGrainHp1.process(x));
    mGrainEnv += (std::fabs(body) - mGrainEnv) * mGrainEnvK;
    const float scale = mGrainEnv + 1e-6f;
    const float grain = std::tanh(kGrainDrive * body / scale) * scale;
    const float edge = mClickHp2.process(mClickHp1.process(grain - body));
    x += (mBright * (kRingFloor + (1.0f - kRingFloor) * mRing) + mClickHpGain * kClickBoost * mClickGain) * edge;

    for (int i = 0; i < mModelCount; ++i) x = mModel[static_cast<size_t>(i)].process(x);

    if (mDecayShape > 0.0f) {
        const float a = std::fabs(x);
        mEnvelope += (a - mEnvelope) * (a > mEnvelope ? mEnvAttack : mEnvRelease);
        mPeak = mEnvelope > mPeak ? mEnvelope : mPeak + (mEnvelope - mPeak) * mPeakRelease;
        if (mPeak > 1e-6f) {
            const float ratio = std::clamp(mEnvelope / mPeak, 1e-4f, 1.0f);
            x *= std::pow(ratio, mDecayShape);
        }
    }
    x *= mModelTrim;

    if (mControls.pedal != kBassPedalOff) {
        float wet = mPedalHp.process(x) * mPedalGain;
        if (mControls.pedal == kBassPedalMuff) {
            wet = adaaTanh(wet, mPedalPrev1);
            wet = adaaTanh(wet * 4.0f, mPedalPrev2);
        } else if (mControls.pedal == kBassPedalFuzz) {
            wet = adaaTanh(wet + 0.3f, mPedalPrev1) - std::tanh(0.3f);
            wet = std::clamp(wet * 2.0f, -1.0f, 1.0f);
        } else {
            wet = adaaTanh(wet, mPedalPrev1);
        }
        wet = mPedalLp.process(mPedalMid.process(wet)) * mPedalOut;
        const float blend = std::clamp(mControls.pedalBlend, 0.0f, 1.0f);
        x = (1.0f - blend) * x + blend * wet;
    }

    if (mControls.amp != kBassAmpDirect) {
        x = adaaTanh(x * mAmpGain, mAmpPrev) * mAmpComp;
    }
    for (auto &b : mAmpEq) x = b.process(x);
    for (int i = 0; i < mCabCount; ++i) x = mCab[static_cast<size_t>(i)].process(x);
    return x * mLevel;
}
