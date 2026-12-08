#include "Punch.h"

#include <algorithm>
#include <cmath>
#include <vector>

#include "WavIO.h"

namespace {

constexpr double kHalfPi = 1.5707963267948966;

float sampleAt(const std::vector<float> &x, int64_t start, int64_t frame) {
    const int64_t index = frame - start;
    if (index < 0 || index >= static_cast<int64_t>(x.size())) return 0.0f;
    return x[static_cast<size_t>(index)];
}

}

PunchResult punchComposite(const std::string &basePath, int64_t baseStart, const std::string &insertPath, int64_t insertStart,
                           int64_t from, int64_t to, int64_t fadeFrames, const std::string &outPath) {
    PunchResult result;
    WavData base;
    WavData insert;
    if (!readWavMono(basePath, base) || !readWavMono(insertPath, insert)) return result;
    if (base.sampleRate != insert.sampleRate || base.samples.empty() || insert.samples.empty() || to <= from) return result;

    const int64_t half = std::max<int64_t>(1, fadeFrames / 2);
    const int64_t insertEnd = insertStart + static_cast<int64_t>(insert.samples.size());
    const int64_t punchIn = std::max(from, insertStart + half);
    const int64_t punchOut = std::min(to, insertEnd - half);
    if (punchOut - punchIn < 2 * half) return result;

    const int64_t baseEnd = baseStart + static_cast<int64_t>(base.samples.size());
    const int64_t start = std::min(baseStart, punchIn - half);
    const int64_t end = std::max(baseEnd, punchOut + half);

    std::vector<float> out(static_cast<size_t>(end - start));
    for (int64_t frame = start; frame < end; ++frame) {
        double w;
        if (frame < punchIn - half || frame >= punchOut + half) {
            w = 0.0;
        } else if (frame < punchIn + half) {
            w = std::sin(kHalfPi * static_cast<double>(frame - (punchIn - half) + 1) / static_cast<double>(2 * half + 1));
        } else if (frame >= punchOut - half) {
            w = std::sin(kHalfPi * static_cast<double>((punchOut + half) - frame) / static_cast<double>(2 * half + 1));
        } else {
            w = 1.0;
        }
        const double keep = std::sqrt(std::max(0.0, 1.0 - w * w));
        const double value = keep * sampleAt(base.samples, baseStart, frame) + w * sampleAt(insert.samples, insertStart, frame);
        out[static_cast<size_t>(frame - start)] = std::isfinite(value) ? static_cast<float>(value) : 0.0f;
    }

    WavWriter writer;
    if (!writer.open(outPath, base.sampleRate) || !writer.write(out.data(), out.size()) || !writer.close()) return result;
    result.ok = true;
    result.startFrame = start;
    result.lengthFrames = static_cast<int64_t>(out.size());
    return result;
}
