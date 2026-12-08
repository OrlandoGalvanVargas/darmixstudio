#include "MatchEq.h"

#include <algorithm>
#include <cmath>
#include <complex>

#include "Dsp.h"

namespace MatchEq {

namespace {

constexpr int kAnalysisSize = 8192;
constexpr int kFilterFft = 16384;
constexpr int kFilterLength = 4096;
constexpr double kPi = 3.14159265358979323846;

struct Point {
    double hz;
    double db;
};

constexpr Point kStudioCurve[] = {
        {20.0, -30.0}, {40.0, -18.0}, {70.0, -9.0}, {100.0, -3.5}, {150.0, 0.0}, {250.0, 0.5},
        {400.0, 0.5}, {700.0, 0.0}, {1000.0, -2.0}, {1600.0, -5.0}, {2500.0, -8.5}, {4000.0, -12.5},
        {6300.0, -16.5}, {10000.0, -22.5}, {16000.0, -32.0}, {20000.0, -40.0}};

double interpolateLog(const std::vector<double> &freqs, const std::vector<double> &values, double f) {
    if (f <= freqs.front()) return values.front();
    if (f >= freqs.back()) return values.back();
    const auto it = std::upper_bound(freqs.begin(), freqs.end(), f);
    const size_t i = static_cast<size_t>(it - freqs.begin());
    const double l0 = std::log(freqs[i - 1]);
    const double l1 = std::log(freqs[i]);
    const double t = (std::log(f) - l0) / (l1 - l0);
    return values[i - 1] + t * (values[i] - values[i - 1]);
}

std::vector<float> bandLevels(const std::vector<double> &psd, int32_t sampleRate) {
    std::vector<float> out(kGridPoints, -200.0f);
    const double binHz = static_cast<double>(sampleRate) / kAnalysisSize;
    const int bins = kAnalysisSize / 2 + 1;
    for (int i = 0; i < kGridPoints; ++i) {
        const double f = gridFrequency(i);
        if (f >= 0.5 * sampleRate * 0.98) continue;
        const double lo = f / std::pow(2.0, 1.0 / 6.0);
        const double hi = f * std::pow(2.0, 1.0 / 6.0);
        int a = static_cast<int>(std::ceil(lo / binHz));
        int b = static_cast<int>(std::floor(hi / binHz));
        a = std::clamp(a, 1, bins - 1);
        b = std::clamp(b, 1, bins - 1);
        if (b < a) {
            a = b = std::clamp(static_cast<int>(std::lround(f / binHz)), 1, bins - 1);
        }
        double acc = 0.0;
        for (int k = a; k <= b; ++k) acc += psd[static_cast<size_t>(k)];
        out[static_cast<size_t>(i)] = static_cast<float>(10.0 * std::log10(acc / (b - a + 1) + 1e-30));
    }
    return out;
}

}

float gridFrequency(int index) {
    return static_cast<float>(20.0 * std::pow(2.0, index / 6.0));
}

Profile analyze(const float *samples, size_t count, int32_t sampleRate) {
    Profile profile;
    if (count < static_cast<size_t>(kAnalysisSize) * 4 || sampleRate <= 0) return profile;
    const Fft fft(kAnalysisSize);
    const int bins = kAnalysisSize / 2 + 1;
    const int hop = kAnalysisSize / 2;
    std::vector<float> window(kAnalysisSize);
    for (int i = 0; i < kAnalysisSize; ++i) {
        window[static_cast<size_t>(i)] = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * i / kAnalysisSize));
    }

    const size_t frames = (count - kAnalysisSize) / hop + 1;
    std::vector<std::vector<float>> spectra(frames, std::vector<float>(static_cast<size_t>(bins)));
    std::vector<double> energy(frames, 0.0);
    std::vector<std::complex<float>> buffer(kAnalysisSize);
    for (size_t f = 0; f < frames; ++f) {
        const size_t start = f * hop;
        for (int i = 0; i < kAnalysisSize; ++i) {
            buffer[static_cast<size_t>(i)] = {samples[start + static_cast<size_t>(i)] * window[static_cast<size_t>(i)], 0.0f};
        }
        fft.forward(buffer);
        double e = 0.0;
        for (int k = 0; k < bins; ++k) {
            const float p = std::norm(buffer[static_cast<size_t>(k)]);
            spectra[f][static_cast<size_t>(k)] = p;
            e += p;
        }
        energy[f] = 10.0 * std::log10(e + 1e-30);
    }

    std::vector<double> sorted = energy;
    std::sort(sorted.begin(), sorted.end());
    auto quantile = [&](double q) { return sorted[static_cast<size_t>(q * static_cast<double>(sorted.size() - 1))]; };
    const double loud = quantile(0.95);
    const double quiet = quantile(0.10);
    const double gate = std::max(loud - 30.0, quiet + 6.0);
    const double quietLimit = quantile(0.15);

    std::vector<double> active(static_cast<size_t>(bins), 0.0);
    std::vector<double> noise(static_cast<size_t>(bins), 0.0);
    size_t activeCount = 0;
    size_t noiseCount = 0;
    for (size_t f = 0; f < frames; ++f) {
        if (energy[f] >= gate) {
            for (int k = 0; k < bins; ++k) active[static_cast<size_t>(k)] += spectra[f][static_cast<size_t>(k)];
            ++activeCount;
        }
        if (energy[f] <= quietLimit) {
            for (int k = 0; k < bins; ++k) noise[static_cast<size_t>(k)] += spectra[f][static_cast<size_t>(k)];
            ++noiseCount;
        }
    }
    if (activeCount < 3) return profile;
    for (double &v : active) v /= static_cast<double>(activeCount);
    profile.signalDb = bandLevels(active, sampleRate);
    if (noiseCount > 0 && loud - quiet > 15.0) {
        for (double &v : noise) v /= static_cast<double>(noiseCount);
        profile.noiseDb = bandLevels(noise, sampleRate);
    }
    profile.valid = true;
    return profile;
}

std::vector<float> studioTarget() {
    std::vector<double> freqs;
    std::vector<double> values;
    for (const Point &p : kStudioCurve) {
        freqs.push_back(p.hz);
        values.push_back(p.db);
    }
    std::vector<float> out(kGridPoints);
    for (int i = 0; i < kGridPoints; ++i) {
        out[static_cast<size_t>(i)] = static_cast<float>(interpolateLog(freqs, values, gridFrequency(i)));
    }
    return out;
}

Result apply(std::vector<float> &x, int32_t sampleRate, const std::vector<float> &targetDb, float amount,
             float highPassHz) {
    Result result;
    if (amount <= 0.01f || targetDb.size() != static_cast<size_t>(kGridPoints) || x.empty()) return result;
    const Profile profile = analyze(x.data(), x.size(), sampleRate);
    if (!profile.valid) return result;

    const double low = std::max(60.0, static_cast<double>(highPassHz) * 1.5);
    const double high = std::min(16000.0, 0.45 * sampleRate);
    std::vector<double> diff(kGridPoints, 0.0);
    std::vector<bool> usable(kGridPoints, false);
    double offset = 0.0;
    int offsetCount = 0;
    for (int i = 0; i < kGridPoints; ++i) {
        const double f = gridFrequency(i);
        const float s = profile.signalDb[static_cast<size_t>(i)];
        const float t = targetDb[static_cast<size_t>(i)];
        if (f < low || f > high || s < -190.0f || t < -190.0f) continue;
        usable[static_cast<size_t>(i)] = true;
        diff[static_cast<size_t>(i)] = t - s;
        if (f >= 200.0 && f <= 5000.0) {
            offset += t - s;
            ++offsetCount;
        }
    }
    if (offsetCount < 4) return result;
    offset /= offsetCount;

    std::vector<double> correction(kGridPoints, 0.0);
    int first = -1;
    int last = -1;
    for (int i = 0; i < kGridPoints; ++i) {
        if (!usable[static_cast<size_t>(i)]) continue;
        double c = std::clamp(static_cast<double>(amount) * (diff[static_cast<size_t>(i)] - offset), -12.0, 10.0);
        if (!profile.noiseDb.empty()) {
            const double snr = profile.signalDb[static_cast<size_t>(i)] - profile.noiseDb[static_cast<size_t>(i)];
            c = std::min(c, std::max(0.0, snr - 12.0));
        }
        correction[static_cast<size_t>(i)] = c;
        if (first < 0) first = i;
        last = i;
    }
    if (first < 0) return result;
    for (int i = 0; i < first; ++i) {
        const double octaves = (first - i) / 6.0;
        correction[static_cast<size_t>(i)] = correction[static_cast<size_t>(first)] * std::max(0.0, 1.0 - octaves);
    }
    for (int i = last + 1; i < kGridPoints; ++i) {
        const double octaves = (i - last) / 6.0;
        correction[static_cast<size_t>(i)] = correction[static_cast<size_t>(last)] * std::max(0.0, 1.0 - octaves);
    }
    for (int pass = 0; pass < 2; ++pass) {
        std::vector<double> smoothed(correction);
        for (int i = 1; i + 1 < kGridPoints; ++i) {
            smoothed[static_cast<size_t>(i)] = 0.25 * correction[static_cast<size_t>(i - 1)] +
                                               0.5 * correction[static_cast<size_t>(i)] +
                                               0.25 * correction[static_cast<size_t>(i + 1)];
        }
        correction = smoothed;
    }
    for (double c : correction) {
        result.maxBoostDb = std::max(result.maxBoostDb, static_cast<float>(c));
        result.maxCutDb = std::min(result.maxCutDb, static_cast<float>(c));
    }
    if (result.maxBoostDb < 0.1f && result.maxCutDb > -0.1f) return result;

    std::vector<double> gridHz(kGridPoints);
    for (int i = 0; i < kGridPoints; ++i) gridHz[static_cast<size_t>(i)] = gridFrequency(i);

    const Fft fft(kFilterFft);
    const int half = kFilterFft / 2;
    std::vector<std::complex<float>> spectrum(kFilterFft);
    for (int k = 0; k <= half; ++k) {
        const double f = std::max(1.0, static_cast<double>(k) * sampleRate / kFilterFft);
        const double db = interpolateLog(gridHz, correction, f);
        const float logMag = static_cast<float>(db * std::log(10.0) / 20.0);
        spectrum[static_cast<size_t>(k)] = {logMag, 0.0f};
        if (k > 0 && k < half) spectrum[static_cast<size_t>(kFilterFft - k)] = {logMag, 0.0f};
    }
    fft.inverse(spectrum);
    std::vector<std::complex<float>> cepstrum(kFilterFft, {0.0f, 0.0f});
    cepstrum[0] = {spectrum[0].real(), 0.0f};
    for (int n = 1; n < half; ++n) cepstrum[static_cast<size_t>(n)] = {2.0f * spectrum[static_cast<size_t>(n)].real(), 0.0f};
    cepstrum[static_cast<size_t>(half)] = {spectrum[static_cast<size_t>(half)].real(), 0.0f};
    fft.forward(cepstrum);
    for (auto &v : cepstrum) v = std::exp(v);
    fft.inverse(cepstrum);

    std::vector<float> impulse(kFilterLength);
    const int fade = 512;
    for (int n = 0; n < kFilterLength; ++n) {
        float v = cepstrum[static_cast<size_t>(n)].real();
        if (n >= kFilterLength - fade) {
            const double t = static_cast<double>(n - (kFilterLength - fade)) / fade;
            v *= static_cast<float>(0.5 + 0.5 * std::cos(kPi * t));
        }
        impulse[static_cast<size_t>(n)] = v;
    }

    const int block = kFilterFft - kFilterLength;
    std::vector<std::complex<float>> kernel(kFilterFft, {0.0f, 0.0f});
    for (int n = 0; n < kFilterLength; ++n) kernel[static_cast<size_t>(n)] = {impulse[static_cast<size_t>(n)], 0.0f};
    fft.forward(kernel);

    const size_t total = x.size();
    std::vector<float> output(total + kFilterLength, 0.0f);
    std::vector<std::complex<float>> work(kFilterFft);
    for (size_t start = 0; start < total; start += static_cast<size_t>(block)) {
        const size_t len = std::min(static_cast<size_t>(block), total - start);
        std::fill(work.begin(), work.end(), std::complex<float>(0.0f, 0.0f));
        for (size_t i = 0; i < len; ++i) work[i] = {x[start + i], 0.0f};
        fft.forward(work);
        for (int k = 0; k < kFilterFft; ++k) work[static_cast<size_t>(k)] *= kernel[static_cast<size_t>(k)];
        fft.inverse(work);
        const size_t span = std::min(static_cast<size_t>(kFilterFft), output.size() - start);
        for (size_t i = 0; i < span; ++i) output[start + i] += work[i].real();
    }
    for (size_t i = 0; i < total; ++i) x[i] = std::isfinite(output[i]) ? output[i] : 0.0f;
    result.applied = true;
    return result;
}

}
