#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <vector>

struct NoteEvent {
    double start = 0.0;
    double end = 0.0;
    int32_t pitch = 0;
    float amplitude = 0.0f;
};

struct DrumHit {
    int64_t frame = 0;
    int32_t note = 0;
    int32_t velocity = 0;
};

struct NoteActivations {
    int32_t frames = 0;
    std::vector<float> note;
    std::vector<float> onset;
};

struct InstrumentSpec {
    int32_t bank;
    int32_t program;
    int32_t transpose;
    int32_t low;
    int32_t high;
    int32_t line;
    float velocityFloor;
    float velocityRange;
};

struct InstrumentRender {
    int32_t type = -1;
    int32_t octave = 0;
    int32_t sensitivity = -1;
    int32_t dynamics = -1;
    int32_t tune = 0;

    bool operator==(const InstrumentRender &o) const {
        return type == o.type && octave == o.octave && sensitivity == o.sensitivity && dynamics == o.dynamics &&
               tune == o.tune;
    }
};

constexpr int32_t kLinePoly = 0;
constexpr int32_t kLineTop = 1;
constexpr int32_t kLineBottom = 2;

constexpr int32_t kInstrumentCount = 67;

const InstrumentSpec &instrumentSpec(int32_t type);

std::vector<float> resampleTo(const std::vector<float> &input, int32_t inputRate, int32_t outputRate);

NoteActivations transcribeNotes(const std::vector<float> &samples, int32_t sampleRate, std::atomic<float> *progress);

std::vector<NoteEvent> extractNotes(const NoteActivations &activations, float sensitivity);

std::vector<NoteEvent> arrangeNotes(const std::vector<NoteEvent> &notes, const InstrumentSpec &spec, int32_t octave);

class SoundBank {
public:
    static SoundBank &shared();

    void setProvider(std::function<std::vector<uint8_t>()> provider);
    bool prepare(int32_t sampleRate);
    bool render(const std::vector<NoteEvent> &notes, const InstrumentSpec &spec, float dynamics, float tuneCents, int32_t sampleRate,
                size_t length, std::vector<float> &left, std::vector<float> &right);

    bool renderDrums(const std::vector<DrumHit> &hits, int32_t kit, int32_t sampleRate, size_t length, std::vector<float> &left,
                     std::vector<float> &right);

private:
    SoundBank() = default;
    bool ensureLoaded(int32_t sampleRate);
    void release();

    std::mutex mMutex;
    std::function<std::vector<uint8_t>()> mProvider;
    void *mSettings = nullptr;
    void *mSynth = nullptr;
    int32_t mFontId = -1;
    int32_t mSampleRate = 0;
};
