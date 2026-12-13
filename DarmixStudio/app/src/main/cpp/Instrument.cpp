#include "Instrument.h"

#include <fluidsynth.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <numeric>
#include <thread>

#include "NoteNet.h"

namespace {

constexpr int32_t kModelRate = 22050;
constexpr int32_t kHop = 256;
constexpr int32_t kFps = kModelRate / kHop;
constexpr int32_t kOverlapFrames = 30;
constexpr int32_t kOverlapSamples = kOverlapFrames * kHop;
constexpr int32_t kWindowHop = NoteNet::kWindow - kOverlapSamples;
constexpr int32_t kTrimFrames = kOverlapFrames / 2;
constexpr int32_t kKeptFrames = NoteNet::kFrames - 2 * kTrimFrames;
constexpr int32_t kNotes = NoteNet::kNotes;
constexpr int32_t kMidiOffset = 21;
constexpr int32_t kMinNoteFrames = 11;
constexpr int32_t kEnergyTolerance = 11;
constexpr double kLead = 0.01;

const InstrumentSpec kSpecs[kInstrumentCount] = {
    {0, 0, 0, 21, 108, kLinePoly, 22.0f, 0.92f},
    {0, 1, 0, 21, 108, kLinePoly, 22.0f, 0.92f},
    {11, 1, 0, 21, 108, kLinePoly, 28.0f, 0.85f},
    {0, 4, 0, 28, 103, kLinePoly, 26.0f, 0.9f},
    {8, 4, 0, 28, 103, kLinePoly, 26.0f, 0.9f},
    {0, 5, 0, 28, 103, kLinePoly, 26.0f, 0.9f},
    {0, 6, 0, 29, 89, kLinePoly, 40.0f, 0.7f},
    {0, 7, 0, 29, 96, kLinePoly, 30.0f, 0.85f},
    {0, 8, 0, 60, 108, kLinePoly, 30.0f, 0.85f},
    {0, 10, 12, 60, 108, kLinePoly, 30.0f, 0.85f},
    {0, 16, 0, 24, 96, kLinePoly, 60.0f, 0.55f},
    {0, 17, 0, 24, 96, kLinePoly, 60.0f, 0.55f},
    {0, 18, 0, 24, 96, kLinePoly, 60.0f, 0.55f},
    {0, 19, 0, 24, 96, kLinePoly, 60.0f, 0.55f},
    {0, 21, 0, 41, 89, kLinePoly, 40.0f, 0.7f},
    {0, 22, 0, 60, 96, kLineTop, 40.0f, 0.7f},
    {0, 11, 0, 53, 89, kLinePoly, 26.0f, 0.9f},
    {0, 12, 0, 45, 96, kLinePoly, 26.0f, 0.9f},
    {0, 13, 0, 53, 96, kLinePoly, 26.0f, 0.9f},
    {0, 14, 0, 60, 77, kLinePoly, 30.0f, 0.85f},
    {0, 108, 0, 48, 96, kLinePoly, 28.0f, 0.88f},
    {0, 114, 0, 48, 88, kLinePoly, 28.0f, 0.88f},
    {0, 40, 0, 55, 103, kLineTop, 38.0f, 0.75f},
    {0, 42, -12, 36, 76, kLineTop, 38.0f, 0.75f},
    {0, 48, 0, 28, 96, kLinePoly, 38.0f, 0.75f},
    {0, 49, 0, 28, 96, kLinePoly, 38.0f, 0.75f},
    {0, 45, 0, 28, 96, kLinePoly, 30.0f, 0.85f},
    {0, 46, 0, 24, 103, kLinePoly, 28.0f, 0.88f},
    {12, 48, 0, 28, 96, kLinePoly, 38.0f, 0.75f},
    {0, 56, 0, 54, 84, kLineTop, 36.0f, 0.78f},
    {0, 59, 0, 54, 84, kLineTop, 36.0f, 0.78f},
    {0, 57, 0, 40, 72, kLineTop, 36.0f, 0.78f},
    {1, 60, 0, 41, 77, kLineTop, 36.0f, 0.78f},
    {0, 61, 0, 40, 84, kLinePoly, 36.0f, 0.78f},
    {0, 65, 0, 49, 81, kLineTop, 36.0f, 0.78f},
    {0, 66, 0, 44, 76, kLineTop, 36.0f, 0.78f},
    {0, 71, 0, 50, 91, kLineTop, 36.0f, 0.78f},
    {0, 73, 12, 60, 96, kLineTop, 36.0f, 0.78f},
    {0, 75, 12, 60, 96, kLineTop, 36.0f, 0.78f},
    {0, 52, 0, 40, 84, kLinePoly, 40.0f, 0.7f},
    {0, 53, 0, 40, 84, kLinePoly, 40.0f, 0.7f},
    {0, 80, 0, 36, 96, kLineTop, 40.0f, 0.7f},
    {0, 89, 0, 28, 96, kLinePoly, 40.0f, 0.7f},
    {0, 90, 0, 28, 96, kLinePoly, 34.0f, 0.8f},
    {0, 25, 0, 40, 88, kLinePoly, 26.0f, 0.88f},
    {8, 25, 0, 40, 88, kLinePoly, 26.0f, 0.88f},
    {0, 26, 0, 40, 86, kLinePoly, 28.0f, 0.85f},
    {0, 27, 0, 40, 88, kLinePoly, 30.0f, 0.82f},
    {8, 27, 0, 40, 88, kLinePoly, 30.0f, 0.82f},
    {0, 28, 0, 40, 84, kLinePoly, 34.0f, 0.78f},
    {8, 28, 0, 40, 88, kLinePoly, 34.0f, 0.78f},
    {0, 29, 0, 40, 88, kLinePoly, 70.0f, 0.4f},
    {0, 30, 0, 40, 88, kLinePoly, 72.0f, 0.38f},
    {0, 31, 0, 52, 96, kLinePoly, 40.0f, 0.7f},
    {8, 24, 0, 60, 81, kLinePoly, 28.0f, 0.85f},
    {16, 25, 0, 55, 88, kLinePoly, 30.0f, 0.82f},
    {0, 105, 0, 48, 84, kLinePoly, 30.0f, 0.82f},
    {0, 104, 0, 48, 84, kLinePoly, 32.0f, 0.8f},
    {8, 26, 0, 40, 88, kLineTop, 32.0f, 0.8f},
    {0, 32, -12, 28, 55, kLineBottom, 40.0f, 0.72f},
    {0, 33, -12, 28, 55, kLineBottom, 40.0f, 0.72f},
    {0, 34, -12, 28, 55, kLineBottom, 42.0f, 0.7f},
    {0, 35, -12, 28, 55, kLineBottom, 40.0f, 0.72f},
    {0, 36, -12, 28, 60, kLineBottom, 44.0f, 0.7f},
    {0, 38, -12, 28, 55, kLineBottom, 50.0f, 0.6f},
    {0, 39, -12, 28, 55, kLineBottom, 50.0f, 0.6f},
    {8, 38, -12, 28, 55, kLineBottom, 50.0f, 0.6f},
};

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

double frameTime(int32_t frame) {
    const double original = static_cast<double>(frame) * kHop / kModelRate;
    const double offset = static_cast<double>(kHop) / kModelRate *
                          (NoteNet::kFrames - static_cast<double>(NoteNet::kWindow) / kHop) + 0.0018;
    return original - offset * std::floor(static_cast<double>(frame) / NoteNet::kFrames);
}

}

const InstrumentSpec &instrumentSpec(int32_t type) {
    return kSpecs[std::clamp(type, 0, kInstrumentCount - 1)];
}

std::vector<float> resampleTo(const std::vector<float> &input, int32_t inputRate, int32_t outputRate) {
    if (inputRate == outputRate || input.empty()) return input;
    const int64_t g = std::gcd(static_cast<int64_t>(inputRate), static_cast<int64_t>(outputRate));
    const int64_t up = outputRate / g;
    const int64_t down = inputRate / g;
    const double ratio = static_cast<double>(outputRate) / inputRate;
    const double cutoff = std::min(1.0, ratio) * 0.94;
    const double halfWidth = 24.0 / std::min(1.0, ratio);
    const int32_t taps = static_cast<int32_t>(std::ceil(halfWidth)) * 2 + 2;
    const double beta = 9.0;
    const double norm = besselI0(beta);
    const size_t outLength = static_cast<size_t>(std::floor(static_cast<double>(input.size()) * ratio));
    std::vector<float> out(outLength);
    const bool table = up <= 2048;
    std::vector<float> coefficients;
    auto kernel = [&](double x) {
        if (std::fabs(x) >= halfWidth) return 0.0;
        const double t = x / halfWidth;
        const double window = besselI0(beta * std::sqrt(std::max(0.0, 1.0 - t * t))) / norm;
        const double arg = 3.141592653589793 * cutoff * x;
        const double sinc = std::fabs(arg) < 1e-9 ? 1.0 : std::sin(arg) / arg;
        return cutoff * sinc * window;
    };
    const int32_t first = -static_cast<int32_t>(std::ceil(halfWidth));
    if (table) {
        coefficients.resize(static_cast<size_t>(up) * taps);
        for (int64_t phase = 0; phase < up; ++phase) {
            const double frac = static_cast<double>(phase) / up;
            for (int32_t k = 0; k < taps; ++k) {
                coefficients[static_cast<size_t>(phase) * taps + k] = static_cast<float>(kernel(frac - (first + k)));
            }
        }
    }
    const int64_t length = static_cast<int64_t>(input.size());
    for (size_t n = 0; n < outLength; ++n) {
        const int64_t numerator = static_cast<int64_t>(n) * down;
        const int64_t base = numerator / up;
        const int64_t phase = numerator % up;
        double acc = 0.0;
        if (table) {
            const float *c = coefficients.data() + static_cast<size_t>(phase) * taps;
            for (int32_t k = 0; k < taps; ++k) {
                const int64_t idx = base + first + k;
                if (idx < 0 || idx >= length) continue;
                acc += static_cast<double>(c[k]) * input[static_cast<size_t>(idx)];
            }
        } else {
            const double frac = static_cast<double>(phase) / up;
            for (int32_t k = 0; k < taps; ++k) {
                const int64_t idx = base + first + k;
                if (idx < 0 || idx >= length) continue;
                acc += kernel(frac - (first + k)) * input[static_cast<size_t>(idx)];
            }
        }
        out[n] = static_cast<float>(acc);
    }
    return out;
}

NoteActivations transcribeNotes(const std::vector<float> &samples, int32_t sampleRate, std::atomic<float> *progress) {
    NoteActivations result;
    std::vector<float> audio = resampleTo(samples, sampleRate, kModelRate);
    const size_t originalLength = audio.size();
    audio.insert(audio.begin(), static_cast<size_t>(kOverlapSamples / 2), 0.0f);
    const size_t windows = audio.empty() ? 0 : (audio.size() + kWindowHop - 1) / kWindowHop;
    const int32_t totalFrames = static_cast<int32_t>(std::floor(static_cast<double>(originalLength) * kFps / kModelRate));
    if (windows == 0 || totalFrames <= 0) return result;
    std::vector<float> notes(windows * kKeptFrames * kNotes);
    std::vector<float> onsets(windows * kKeptFrames * kNotes);
    std::atomic<size_t> next{0};
    std::atomic<size_t> done{0};
    std::atomic<bool> failed{false};
    const unsigned hardware = std::max(1u, std::thread::hardware_concurrency());
    const unsigned workers = std::max(1u, std::min<unsigned>(std::min(hardware, 6u), static_cast<unsigned>(windows)));
    auto work = [&]() {
        NoteNet net(notenet::kModel, notenet::kModelSize);
        if (!net.valid()) {
            failed = true;
            return;
        }
        std::vector<float> window(NoteNet::kWindow);
        std::vector<float> contour(static_cast<size_t>(NoteNet::kFrames) * NoteNet::kContours);
        std::vector<float> note(static_cast<size_t>(NoteNet::kFrames) * kNotes);
        std::vector<float> onset(static_cast<size_t>(NoteNet::kFrames) * kNotes);
        for (size_t w = next++; w < windows; w = next++) {
            const size_t begin = w * kWindowHop;
            std::fill(window.begin(), window.end(), 0.0f);
            const size_t count = std::min<size_t>(NoteNet::kWindow, audio.size() - begin);
            std::copy(audio.begin() + static_cast<std::ptrdiff_t>(begin),
                      audio.begin() + static_cast<std::ptrdiff_t>(begin + count), window.begin());
            net.run(window.data(), contour.data(), note.data(), onset.data());
            const size_t dst = w * kKeptFrames * kNotes;
            const size_t src = static_cast<size_t>(kTrimFrames) * kNotes;
            std::copy(note.begin() + static_cast<std::ptrdiff_t>(src),
                      note.begin() + static_cast<std::ptrdiff_t>(src + kKeptFrames * kNotes), notes.begin() + static_cast<std::ptrdiff_t>(dst));
            std::copy(onset.begin() + static_cast<std::ptrdiff_t>(src),
                      onset.begin() + static_cast<std::ptrdiff_t>(src + kKeptFrames * kNotes), onsets.begin() + static_cast<std::ptrdiff_t>(dst));
            const size_t finished = ++done;
            if (progress != nullptr) progress->store(static_cast<float>(finished) / static_cast<float>(windows), std::memory_order_relaxed);
        }
    };
    std::vector<std::thread> pool;
    for (unsigned i = 1; i < workers; ++i) pool.emplace_back(work);
    work();
    for (auto &t : pool) t.join();
    if (failed) return result;
    const int32_t frames = std::min<int32_t>(totalFrames, static_cast<int32_t>(windows * kKeptFrames));
    notes.resize(static_cast<size_t>(frames) * kNotes);
    onsets.resize(static_cast<size_t>(frames) * kNotes);
    result.frames = frames;
    result.note = std::move(notes);
    result.onset = std::move(onsets);
    return result;
}

std::vector<NoteEvent> extractNotes(const NoteActivations &activations, float sensitivity) {
    std::vector<NoteEvent> events;
    const int32_t n = activations.frames;
    if (n < 3) return events;
    const float s = std::clamp(sensitivity, 0.0f, 1.0f);
    const float onsetThreshold = 0.6f - 0.2f * s;
    const float frameThreshold = 0.38f - 0.16f * s;
    const float *frames = activations.note.data();
    const size_t total = static_cast<size_t>(n) * kNotes;

    std::vector<float> onsets(activations.onset.begin(), activations.onset.end());
    std::vector<float> diff(total, 0.0f);
    float diffMax = 0.0f;
    for (int32_t t = 2; t < n; ++t) {
        for (int32_t f = 0; f < kNotes; ++f) {
            const float x = frames[t * kNotes + f];
            const float d = std::max(0.0f, std::min(x - frames[(t - 1) * kNotes + f], x - frames[(t - 2) * kNotes + f]));
            diff[static_cast<size_t>(t) * kNotes + f] = d;
            diffMax = std::max(diffMax, d);
        }
    }
    const float onsetMax = *std::max_element(onsets.begin(), onsets.end());
    if (diffMax > 0.0f) {
        const float scale = onsetMax / diffMax;
        for (size_t i = 0; i < total; ++i) onsets[i] = std::max(onsets[i], diff[i] * scale);
    }

    std::vector<std::pair<int32_t, int32_t>> peaks;
    for (int32_t t = 1; t < n - 1; ++t) {
        for (int32_t f = 0; f < kNotes; ++f) {
            const float v = onsets[static_cast<size_t>(t) * kNotes + f];
            if (v > onsets[static_cast<size_t>(t - 1) * kNotes + f] && v > onsets[static_cast<size_t>(t + 1) * kNotes + f] &&
                v >= onsetThreshold) {
                peaks.emplace_back(t, f);
            }
        }
    }

    std::vector<float> remaining(frames, frames + total);
    std::vector<std::array<int32_t, 2>> spans;
    std::vector<int32_t> pitches;
    std::vector<float> amplitudes;
    auto mean = [&](int32_t a, int32_t b, int32_t f) {
        double sum = 0.0;
        for (int32_t t = a; t < b; ++t) sum += frames[static_cast<size_t>(t) * kNotes + f];
        return static_cast<float>(sum / std::max(1, b - a));
    };
    auto at = [&](int32_t t, int32_t f) -> float & { return remaining[static_cast<size_t>(t) * kNotes + f]; };

    for (auto it = peaks.rbegin(); it != peaks.rend(); ++it) {
        const int32_t start = it->first;
        const int32_t f = it->second;
        if (start >= n - 1) continue;
        int32_t i = start + 1;
        int32_t k = 0;
        while (i < n - 1 && k < kEnergyTolerance) {
            if (at(i, f) < frameThreshold) ++k;
            else k = 0;
            ++i;
        }
        i -= k;
        if (i - start <= kMinNoteFrames) continue;
        for (int32_t t = start; t < i; ++t) {
            at(t, f) = 0.0f;
            if (f < kNotes - 1) at(t, f + 1) = 0.0f;
            if (f > 0) at(t, f - 1) = 0.0f;
        }
        spans.push_back({start, i});
        pitches.push_back(f + kMidiOffset);
        amplitudes.push_back(mean(start, i, f));
    }

    std::vector<float> rowMax(static_cast<size_t>(n));
    auto refreshRow = [&](int32_t t) {
        const float *row = remaining.data() + static_cast<size_t>(t) * kNotes;
        rowMax[static_cast<size_t>(t)] = *std::max_element(row, row + kNotes);
    };
    for (int32_t t = 0; t < n; ++t) refreshRow(t);
    while (true) {
        int32_t best = -1;
        float bestValue = frameThreshold;
        for (int32_t t = 0; t < n; ++t) {
            if (rowMax[static_cast<size_t>(t)] > bestValue) {
                bestValue = rowMax[static_cast<size_t>(t)];
                best = t;
            }
        }
        if (best < 0) break;
        const float *row = remaining.data() + static_cast<size_t>(best) * kNotes;
        const int32_t f = static_cast<int32_t>(std::max_element(row, row + kNotes) - row);
        const int32_t mid = best;
        at(mid, f) = 0.0f;
        int32_t i = mid + 1;
        int32_t k = 0;
        while (i < n - 1 && k < kEnergyTolerance) {
            if (at(i, f) < frameThreshold) ++k;
            else k = 0;
            at(i, f) = 0.0f;
            if (f < kNotes - 1) at(i, f + 1) = 0.0f;
            if (f > 0) at(i, f - 1) = 0.0f;
            ++i;
        }
        const int32_t forwardEnd = i;
        const int32_t end = i - 1 - k;
        i = mid - 1;
        k = 0;
        while (i > 0 && k < kEnergyTolerance) {
            if (at(i, f) < frameThreshold) ++k;
            else k = 0;
            at(i, f) = 0.0f;
            if (f < kNotes - 1) at(i, f + 1) = 0.0f;
            if (f > 0) at(i, f - 1) = 0.0f;
            --i;
        }
        const int32_t backwardEnd = i;
        const int32_t start = i + 1 + k;
        for (int32_t t = std::max(0, backwardEnd); t <= std::min(n - 1, forwardEnd); ++t) refreshRow(t);
        if (end - start <= kMinNoteFrames) continue;
        spans.push_back({start, end});
        pitches.push_back(f + kMidiOffset);
        amplitudes.push_back(mean(start, end, f));
    }

    events.reserve(spans.size());
    for (size_t e = 0; e < spans.size(); ++e) {
        NoteEvent ev;
        ev.start = frameTime(spans[e][0]);
        ev.end = frameTime(spans[e][1]);
        ev.pitch = pitches[e];
        ev.amplitude = amplitudes[e];
        events.push_back(ev);
    }
    return events;
}

std::vector<NoteEvent> arrangeNotes(const std::vector<NoteEvent> &input, const InstrumentSpec &spec, int32_t octave) {
    std::vector<NoteEvent> notes;
    for (const NoteEvent &n : input) {
        if (n.pitch < 38 || n.pitch > 90) continue;
        if (n.end - n.start < 0.08) continue;
        notes.push_back(n);
    }
    std::stable_sort(notes.begin(), notes.end(), [](const NoteEvent &a, const NoteEvent &b) { return a.start < b.start; });
    std::vector<NoteEvent> kept;
    for (size_t i = 0; i < notes.size(); ++i) {
        const NoteEvent &n = notes[i];
        bool ghost = false;
        for (size_t j = 0; j < notes.size() && !ghost; ++j) {
            if (j == i) continue;
            const NoteEvent &m = notes[j];
            if (std::fabs(m.start - n.start) >= 0.05) continue;
            const int32_t gap = n.pitch - m.pitch;
            if ((gap == 12 || gap == 19 || gap == 24 || gap == 28 || gap == 31) && n.amplitude < m.amplitude * 0.85f) ghost = true;
        }
        if (!ghost) kept.push_back(n);
    }
    if (spec.line != kLinePoly) {
        const bool top = spec.line == kLineTop;
        auto better = [top](int32_t candidate, int32_t current) { return top ? candidate > current : candidate < current; };
        std::stable_sort(kept.begin(), kept.end(), [top](const NoteEvent &a, const NoteEvent &b) {
            return a.start < b.start || (a.start == b.start && (top ? a.pitch > b.pitch : a.pitch < b.pitch));
        });
        std::vector<NoteEvent> line;
        for (const NoteEvent &n : kept) {
            if (!line.empty() && n.start < line.back().end - 0.03) {
                NoteEvent &last = line.back();
                if (better(n.pitch, last.pitch) && n.start - last.start < 0.06) {
                    last = n;
                } else if (better(n.pitch, last.pitch)) {
                    last.end = n.start;
                    line.push_back(n);
                }
                continue;
            }
            if (!line.empty() && line.back().end > n.start) line.back().end = n.start;
            line.push_back(n);
        }
        kept.clear();
        for (const NoteEvent &n : line) {
            if (n.end - n.start >= 0.04) kept.push_back(n);
        }
    }
    const int32_t shift = spec.transpose + 12 * std::clamp(octave, -2, 2);
    for (NoteEvent &n : kept) {
        int32_t p = n.pitch + shift;
        while (p < spec.low && p + 12 <= 127) p += 12;
        while (p > spec.high && p - 12 >= 0) p -= 12;
        n.pitch = std::clamp(p, 0, 127);
    }
    std::stable_sort(kept.begin(), kept.end(), [](const NoteEvent &a, const NoteEvent &b) { return a.start < b.start; });
    for (size_t i = 0; i < kept.size(); ++i) {
        for (size_t j = i + 1; j < kept.size() && kept[j].start < kept[i].end; ++j) {
            if (kept[j].pitch == kept[i].pitch) {
                kept[i].end = std::max(kept[i].start + 0.02, kept[j].start - 0.005);
                break;
            }
        }
    }
    return kept;
}

namespace {

struct MemoryFile {
    const uint8_t *data;
    size_t size;
    size_t pos;
};

const std::vector<uint8_t> *gLoading = nullptr;

void *memoryOpen(const char *) {
    if (gLoading == nullptr) return nullptr;
    return new MemoryFile{gLoading->data(), gLoading->size(), 0};
}

int memoryRead(void *buf, fluid_long_long_t count, void *handle) {
    auto *f = static_cast<MemoryFile *>(handle);
    if (count < 0 || static_cast<size_t>(count) > f->size - f->pos) return FLUID_FAILED;
    std::memcpy(buf, f->data + f->pos, static_cast<size_t>(count));
    f->pos += static_cast<size_t>(count);
    return FLUID_OK;
}

int memorySeek(void *handle, fluid_long_long_t offset, int origin) {
    auto *f = static_cast<MemoryFile *>(handle);
    long long base = origin == SEEK_SET ? 0 : origin == SEEK_CUR ? static_cast<long long>(f->pos) : static_cast<long long>(f->size);
    const long long target = base + offset;
    if (target < 0 || target > static_cast<long long>(f->size)) return FLUID_FAILED;
    f->pos = static_cast<size_t>(target);
    return FLUID_OK;
}

int memoryClose(void *handle) {
    delete static_cast<MemoryFile *>(handle);
    return FLUID_OK;
}

fluid_long_long_t memoryTell(void *handle) {
    return static_cast<fluid_long_long_t>(static_cast<MemoryFile *>(handle)->pos);
}

void quietLog(int, const char *, void *) {}

}

SoundBank &SoundBank::shared() {
    static SoundBank bank;
    return bank;
}

void SoundBank::setProvider(std::function<std::vector<uint8_t>()> provider) {
    std::lock_guard<std::mutex> lock(mMutex);
    mProvider = std::move(provider);
}

void SoundBank::release() {
    if (mSynth != nullptr) delete_fluid_synth(static_cast<fluid_synth_t *>(mSynth));
    if (mSettings != nullptr) delete_fluid_settings(static_cast<fluid_settings_t *>(mSettings));
    mSynth = nullptr;
    mSettings = nullptr;
    mFontId = -1;
    mSampleRate = 0;
}

bool SoundBank::prepare(int32_t sampleRate) {
    std::lock_guard<std::mutex> lock(mMutex);
    return ensureLoaded(sampleRate);
}

bool SoundBank::ensureLoaded(int32_t sampleRate) {
    if (mSynth != nullptr && mSampleRate == sampleRate) return true;
    release();
    if (!mProvider) return false;
    fluid_set_log_function(FLUID_PANIC, quietLog, nullptr);
    fluid_set_log_function(FLUID_ERR, quietLog, nullptr);
    fluid_set_log_function(FLUID_WARN, quietLog, nullptr);
    fluid_set_log_function(FLUID_INFO, quietLog, nullptr);
    fluid_set_log_function(FLUID_DBG, quietLog, nullptr);
    std::vector<uint8_t> data = mProvider();
    if (data.size() < 12) return false;
    fluid_settings_t *settings = new_fluid_settings();
    if (settings == nullptr) return false;
    fluid_settings_setnum(settings, "synth.sample-rate", static_cast<double>(sampleRate));
    fluid_settings_setint(settings, "synth.reverb.active", 0);
    fluid_settings_setint(settings, "synth.chorus.active", 0);
    fluid_settings_setint(settings, "synth.polyphony", 256);
    fluid_settings_setint(settings, "synth.cpu-cores", 1);
    fluid_settings_setint(settings, "synth.dynamic-sample-loading", 0);
    fluid_settings_setnum(settings, "synth.gain", 0.5);
    fluid_synth_t *synth = new_fluid_synth(settings);
    if (synth == nullptr) {
        delete_fluid_settings(settings);
        return false;
    }
    fluid_sfloader_t *loader = new_fluid_defsfloader(settings);
    fluid_sfloader_set_callbacks(loader, memoryOpen, memoryRead, memorySeek, memoryTell, memoryClose);
    fluid_synth_add_sfloader(synth, loader);
    gLoading = &data;
    const int id = fluid_synth_sfload(synth, "darmix.sf2", 1);
    gLoading = nullptr;
    if (id == FLUID_FAILED) {
        delete_fluid_synth(synth);
        delete_fluid_settings(settings);
        return false;
    }
    mSettings = settings;
    mSynth = synth;
    mFontId = id;
    mSampleRate = sampleRate;
    return true;
}

bool SoundBank::render(const std::vector<NoteEvent> &notes, const InstrumentSpec &spec, float dynamics, float tuneCents, int32_t sampleRate,
                       size_t length, std::vector<float> &left, std::vector<float> &right) {
    std::lock_guard<std::mutex> lock(mMutex);
    if (!ensureLoaded(sampleRate)) return false;
    auto *synth = static_cast<fluid_synth_t *>(mSynth);
    fluid_synth_system_reset(synth);
    fluid_synth_set_interp_method(synth, -1, FLUID_INTERP_7THORDER);
    if (fluid_synth_program_select(synth, 0, mFontId, spec.bank, spec.program) != FLUID_OK &&
        fluid_synth_program_select(synth, 0, mFontId, 0, spec.program) != FLUID_OK) {
        return false;
    }
    fluid_synth_cc(synth, 0, 7, 127);
    fluid_synth_cc(synth, 0, 11, 127);
    fluid_synth_cc(synth, 0, 91, 0);
    fluid_synth_cc(synth, 0, 93, 0);

    struct Event {
        int64_t frame;
        int32_t on;
        int32_t key;
        int32_t velocity;
        int32_t bend;
    };
    auto bendValue = [](double cents) {
        return std::clamp(static_cast<int32_t>(std::lround(8192.0 + cents / 200.0 * 8192.0)), 0, 16383);
    };
    fluid_synth_pitch_bend(synth, 0, bendValue(tuneCents));
    std::vector<Event> events;
    events.reserve(notes.size() * 2);
    const float d = std::clamp(dynamics, 0.0f, 1.0f);
    const float spread = 0.4f + 1.2f * d;
    for (const NoteEvent &n : notes) {
        const float raw = std::round(127.0f * n.amplitude);
        const float shaped = 64.0f + (raw - 64.0f) * spread;
        const int32_t velocity = std::clamp(static_cast<int32_t>(std::lround(spec.velocityFloor + spec.velocityRange * shaped)), 1, 127);
        const int64_t a = static_cast<int64_t>(std::llround(std::max(0.0, n.start - kLead) * sampleRate));
        const int64_t b = static_cast<int64_t>(std::llround(std::max(n.start + 0.01, n.end - kLead) * sampleRate));
        if (a >= static_cast<int64_t>(length)) continue;
        events.push_back({a, 1, n.pitch, velocity, -1});
        events.push_back({std::max(a + 1, b), 0, n.pitch, 0, -1});
    }
    std::stable_sort(events.begin(), events.end(), [](const Event &x, const Event &y) {
        return x.frame < y.frame || (x.frame == y.frame && x.on < y.on);
    });
    left.assign(length, 0.0f);
    right.assign(length, 0.0f);
    size_t cursor = 0;
    int64_t position = 0;
    const int64_t total = static_cast<int64_t>(length);
    while (position < total) {
        while (cursor < events.size() && events[cursor].frame <= position) {
            const Event &e = events[cursor++];
            if (e.on) {
                if (e.bend >= 0) fluid_synth_pitch_bend(synth, 0, e.bend);
                fluid_synth_noteon(synth, 0, e.key, e.velocity);
            }
            else fluid_synth_noteoff(synth, 0, e.key);
        }
        int64_t until = std::min<int64_t>(total, position + 512);
        if (cursor < events.size()) until = std::min(until, std::max(position + 1, events[cursor].frame));
        const int count = static_cast<int>(until - position);
        fluid_synth_write_float(synth, count, left.data() + position, 0, 1, right.data() + position, 0, 1);
        position = until;
    }
    fluid_synth_all_sounds_off(synth, 0);
    return true;
}

bool SoundBank::renderDrums(const std::vector<DrumHit> &hits, int32_t kit, int32_t sampleRate, size_t length, std::vector<float> &left,
                            std::vector<float> &right) {
    std::lock_guard<std::mutex> lock(mMutex);
    if (!ensureLoaded(sampleRate)) return false;
    auto *synth = static_cast<fluid_synth_t *>(mSynth);
    constexpr int kChannel = 9;
    fluid_synth_system_reset(synth);
    fluid_synth_set_interp_method(synth, -1, FLUID_INTERP_7THORDER);
    if (fluid_synth_program_select(synth, kChannel, mFontId, 128, kit) != FLUID_OK &&
        fluid_synth_program_select(synth, kChannel, mFontId, 128, 0) != FLUID_OK) {
        return false;
    }
    fluid_synth_cc(synth, kChannel, 7, 127);
    fluid_synth_cc(synth, kChannel, 11, 127);
    fluid_synth_cc(synth, kChannel, 91, 0);
    fluid_synth_cc(synth, kChannel, 93, 0);
    struct Event {
        int64_t frame;
        int32_t on;
        int32_t key;
        int32_t velocity;
    };
    std::vector<Event> events;
    events.reserve(hits.size() * 2);
    const int64_t release = sampleRate / 4;
    for (const DrumHit &h : hits) {
        if (h.frame < 0 || h.frame >= static_cast<int64_t>(length)) continue;
        events.push_back({h.frame, 1, std::clamp(h.note, 0, 127), std::clamp(h.velocity, 1, 127)});
        events.push_back({h.frame + release, 0, std::clamp(h.note, 0, 127), 0});
    }
    std::stable_sort(events.begin(), events.end(), [](const Event &x, const Event &y) {
        return x.frame < y.frame || (x.frame == y.frame && x.on < y.on);
    });
    left.assign(length, 0.0f);
    right.assign(length, 0.0f);
    size_t cursor = 0;
    int64_t position = 0;
    const int64_t total = static_cast<int64_t>(length);
    while (position < total) {
        while (cursor < events.size() && events[cursor].frame <= position) {
            const Event &e = events[cursor++];
            if (e.on) fluid_synth_noteon(synth, kChannel, e.key, e.velocity);
            else fluid_synth_noteoff(synth, kChannel, e.key);
        }
        int64_t until = std::min<int64_t>(total, position + 512);
        if (cursor < events.size()) until = std::min(until, std::max(position + 1, events[cursor].frame));
        const int count = static_cast<int>(until - position);
        fluid_synth_write_float(synth, count, left.data() + position, 0, 1, right.data() + position, 0, 1);
        position = until;
    }
    fluid_synth_all_sounds_off(synth, kChannel);
    return true;
}
