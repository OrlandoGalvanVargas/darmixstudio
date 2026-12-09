#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

class NoteNet {
public:
    static constexpr int kWindow = 43844;
    static constexpr int kFrames = 172;
    static constexpr int kNotes = 88;
    static constexpr int kContours = 264;

    NoteNet(const uint8_t *data, size_t size);
    bool valid() const { return mValid; }
    void run(const float *input, float *contour, float *note, float *onset);

private:
    struct Tensor {
        int shape[4];
        size_t size;
        int constant;
        int lastUse;
    };
    struct Op {
        int code;
        std::vector<int> inputs;
        int output;
        std::vector<int> ints;
    };

    std::vector<Tensor> mTensors;
    std::vector<std::vector<float>> mConstants;
    std::vector<Op> mOps;
    std::vector<std::vector<float>> mBuffers;
    int mInput = 0;
    int mOutputs[3] = {0, 0, 0};
    bool mValid = false;

    const float *data(int id) const;
    float *alloc(int id);
    void exec(const Op &op);
};

namespace notenet {
extern const uint8_t kModel[];
extern const size_t kModelSize;
}
