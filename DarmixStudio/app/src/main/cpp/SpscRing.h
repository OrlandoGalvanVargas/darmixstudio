#pragma once

#include <algorithm>
#include <atomic>
#include <cstddef>
#include <cstring>
#include <vector>

class SpscRing {
public:
    explicit SpscRing(size_t capacityPowerOfTwo)
            : mBuffer(capacityPowerOfTwo), mMask(capacityPowerOfTwo - 1) {}

    size_t write(const float *data, size_t count) {
        const size_t w = mWrite.load(std::memory_order_relaxed);
        const size_t r = mRead.load(std::memory_order_acquire);
        const size_t free = mBuffer.size() - (w - r);
        const size_t n = std::min(count, free);
        const size_t start = w & mMask;
        const size_t first = std::min(n, mBuffer.size() - start);
        std::memcpy(mBuffer.data() + start, data, first * sizeof(float));
        if (n > first) {
            std::memcpy(mBuffer.data(), data + first, (n - first) * sizeof(float));
        }
        mWrite.store(w + n, std::memory_order_release);
        return n;
    }

    size_t read(float *data, size_t count) {
        const size_t r = mRead.load(std::memory_order_relaxed);
        const size_t w = mWrite.load(std::memory_order_acquire);
        const size_t n = std::min(count, w - r);
        const size_t start = r & mMask;
        const size_t first = std::min(n, mBuffer.size() - start);
        std::memcpy(data, mBuffer.data() + start, first * sizeof(float));
        if (n > first) {
            std::memcpy(data + first, mBuffer.data(), (n - first) * sizeof(float));
        }
        mRead.store(r + n, std::memory_order_release);
        return n;
    }

    size_t available() const {
        return mWrite.load(std::memory_order_acquire) - mRead.load(std::memory_order_acquire);
    }

    void reset() {
        mRead.store(0, std::memory_order_release);
        mWrite.store(0, std::memory_order_release);
    }

private:
    std::vector<float> mBuffer;
    const size_t mMask;
    std::atomic<size_t> mWrite{0};
    std::atomic<size_t> mRead{0};
};
