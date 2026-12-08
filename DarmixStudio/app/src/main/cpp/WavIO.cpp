#include "WavIO.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace {

constexpr uint16_t kFormatPcm = 1;
constexpr uint16_t kFormatFloat = 3;
constexpr uint16_t kFormatExtensible = 0xFFFE;

void putU16(uint8_t *p, uint16_t v) {
    p[0] = static_cast<uint8_t>(v & 0xFF);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
}

void putU32(uint8_t *p, uint32_t v) {
    for (int i = 0; i < 4; ++i) p[i] = static_cast<uint8_t>((v >> (8 * i)) & 0xFF);
}

uint16_t getU16(const uint8_t *p) {
    return static_cast<uint16_t>(p[0] | (p[1] << 8));
}

uint32_t getU32(const uint8_t *p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

}

WavWriter::~WavWriter() {
    close();
}

bool WavWriter::open(const std::string &path, int32_t sampleRate, int32_t channels, WavFormat format) {
    close();
    mFile = std::fopen(path.c_str(), "wb");
    if (mFile == nullptr) return false;
    mIoBuffer.resize(1 << 18);
    std::setvbuf(mFile, mIoBuffer.data(), _IOFBF, mIoBuffer.size());
    mSampleRate = sampleRate;
    mChannels = std::max(1, channels);
    mFormat = format;
    mFrames = 0;
    return writeHeader();
}

bool WavWriter::writeHeader() {
    const bool isFloat = mFormat == WavFormat::Float32;
    const uint16_t bits = mFormat == WavFormat::Pcm16 ? 16 : (mFormat == WavFormat::Pcm24 ? 24 : 32);
    const uint32_t blockAlign = static_cast<uint32_t>(mChannels) * bits / 8;
    const uint64_t dataBytes64 = mFrames * blockAlign;
    const uint32_t dataBytes = dataBytes64 > 0xFFFFFF00ULL ? 0xFFFFFF00U : static_cast<uint32_t>(dataBytes64);
    uint8_t h[58];
    size_t size = 0;
    std::memcpy(h, "RIFF", 4);
    std::memcpy(h + 8, "WAVE", 4);
    std::memcpy(h + 12, "fmt ", 4);
    if (isFloat) {
        putU32(h + 16, 18);
        putU16(h + 20, kFormatFloat);
    } else {
        putU32(h + 16, 16);
        putU16(h + 20, kFormatPcm);
    }
    putU16(h + 22, static_cast<uint16_t>(mChannels));
    putU32(h + 24, static_cast<uint32_t>(mSampleRate));
    putU32(h + 28, static_cast<uint32_t>(mSampleRate) * blockAlign);
    putU16(h + 32, static_cast<uint16_t>(blockAlign));
    putU16(h + 34, bits);
    if (isFloat) {
        putU16(h + 36, 0);
        std::memcpy(h + 38, "fact", 4);
        putU32(h + 42, 4);
        putU32(h + 46, static_cast<uint32_t>(mFrames));
        std::memcpy(h + 50, "data", 4);
        putU32(h + 54, dataBytes);
        size = 58;
    } else {
        std::memcpy(h + 36, "data", 4);
        putU32(h + 40, dataBytes);
        size = 44;
    }
    putU32(h + 4, static_cast<uint32_t>(size - 8) + dataBytes);
    return std::fwrite(h, 1, size, mFile) == size;
}

float WavWriter::dither() {
    mRandom = mRandom * 1664525u + 1013904223u;
    const float a = static_cast<float>(mRandom >> 8) / 16777216.0f;
    mRandom = mRandom * 1664525u + 1013904223u;
    const float b = static_cast<float>(mRandom >> 8) / 16777216.0f;
    return a - b;
}

bool WavWriter::write(const float *interleaved, size_t frames) {
    if (mFile == nullptr) return false;
    const size_t samples = frames * static_cast<size_t>(mChannels);
    size_t written = 0;
    if (mFormat == WavFormat::Float32) {
        written = std::fwrite(interleaved, sizeof(float), samples, mFile);
    } else {
        const int bytes = mFormat == WavFormat::Pcm16 ? 2 : 3;
        const double scale = mFormat == WavFormat::Pcm16 ? 32767.0 : 8388607.0;
        const double minimum = mFormat == WavFormat::Pcm16 ? -32768.0 : -8388608.0;
        mScratch.resize(samples * static_cast<size_t>(bytes));
        for (size_t i = 0; i < samples; ++i) {
            const double value = std::clamp(static_cast<double>(interleaved[i]) * scale + dither(), minimum, scale);
            const int32_t q = static_cast<int32_t>(std::lround(value));
            uint8_t *dst = mScratch.data() + i * static_cast<size_t>(bytes);
            dst[0] = static_cast<uint8_t>(q & 0xFF);
            dst[1] = static_cast<uint8_t>((q >> 8) & 0xFF);
            if (bytes == 3) dst[2] = static_cast<uint8_t>((q >> 16) & 0xFF);
        }
        written = std::fwrite(mScratch.data(), static_cast<size_t>(bytes), samples, mFile);
    }
    mFrames += written / static_cast<size_t>(mChannels);
    return written == samples;
}

bool WavWriter::close() {
    if (mFile == nullptr) return true;
    bool ok = std::fflush(mFile) == 0;
    ok = ok && std::fseek(mFile, 0, SEEK_SET) == 0;
    ok = ok && writeHeader();
    ok = std::fclose(mFile) == 0 && ok;
    mFile = nullptr;
    return ok;
}

bool readWavMono(const std::string &path, WavData &out) {
    FILE *f = std::fopen(path.c_str(), "rb");
    if (f == nullptr) return false;
    std::fseek(f, 0, SEEK_END);
    const long size = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (size < 44) {
        std::fclose(f);
        return false;
    }
    std::vector<uint8_t> bytes(static_cast<size_t>(size));
    const size_t got = std::fread(bytes.data(), 1, bytes.size(), f);
    std::fclose(f);
    if (got != bytes.size()) return false;
    if (std::memcmp(bytes.data(), "RIFF", 4) != 0 || std::memcmp(bytes.data() + 8, "WAVE", 4) != 0) {
        return false;
    }

    uint16_t format = 0;
    uint16_t channels = 0;
    uint32_t sampleRate = 0;
    uint16_t bits = 0;
    const uint8_t *data = nullptr;
    size_t dataSize = 0;

    size_t pos = 12;
    while (pos + 8 <= bytes.size()) {
        const uint8_t *chunk = bytes.data() + pos;
        uint32_t chunkSize = getU32(chunk + 4);
        const size_t bodyStart = pos + 8;
        const size_t remaining = bytes.size() - bodyStart;
        if (std::memcmp(chunk, "fmt ", 4) == 0 && chunkSize >= 16 && remaining >= 16) {
            const uint8_t *b = chunk + 8;
            format = getU16(b);
            channels = getU16(b + 2);
            sampleRate = getU32(b + 4);
            bits = getU16(b + 14);
            if (format == kFormatExtensible && chunkSize >= 26 && remaining >= 26) {
                format = getU16(b + 24);
            }
        } else if (std::memcmp(chunk, "data", 4) == 0) {
            data = chunk + 8;
            dataSize = std::min<size_t>(chunkSize, remaining);
            if (chunkSize == 0 || chunkSize == 0xFFFFFFFFU) dataSize = remaining;
            break;
        }
        if (chunkSize > remaining) break;
        pos = bodyStart + chunkSize + (chunkSize & 1U);
    }

    if (data == nullptr || channels == 0 || sampleRate == 0) return false;
    const size_t bytesPerSample = bits / 8;
    if (bytesPerSample == 0) return false;
    const size_t frameBytes = bytesPerSample * channels;
    const size_t frames = dataSize / frameBytes;

    out.sampleRate = static_cast<int32_t>(sampleRate);
    out.samples.assign(frames, 0.0f);
    const float invChannels = 1.0f / static_cast<float>(channels);

    for (size_t i = 0; i < frames; ++i) {
        const uint8_t *frame = data + i * frameBytes;
        float acc = 0.0f;
        for (uint16_t c = 0; c < channels; ++c) {
            const uint8_t *s = frame + c * bytesPerSample;
            float v = 0.0f;
            if (format == kFormatFloat && bits == 32) {
                std::memcpy(&v, s, 4);
            } else if (format == kFormatPcm && bits == 16) {
                v = static_cast<float>(static_cast<int16_t>(getU16(s))) / 32768.0f;
            } else if (format == kFormatPcm && bits == 24) {
                const uint32_t u = (static_cast<uint32_t>(s[0]) << 8) |
                                   (static_cast<uint32_t>(s[1]) << 16) |
                                   (static_cast<uint32_t>(s[2]) << 24);
                v = static_cast<float>(static_cast<int32_t>(u) / 256) / 8388608.0f;
            } else if (format == kFormatPcm && bits == 32) {
                v = static_cast<float>(static_cast<int32_t>(getU32(s))) / 2147483648.0f;
            } else {
                return false;
            }
            acc += v;
        }
        out.samples[i] = acc * invChannels;
    }
    return true;
}
