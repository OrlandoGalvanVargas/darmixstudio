#include "NoteNet.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <limits>

namespace {

enum Code {
    kPad = 1, kConv, kNeg, kRelu, kSigmoid, kSqrt, kLog, kAdd, kSub, kMul, kDiv, kEqual, kWhere,
    kTranspose, kConcat, kSlice, kReduceSum, kReduceMin, kReduceMax, kCopy
};

struct Reader {
    const uint8_t *p;
    const uint8_t *end;
    bool ok = true;

    int32_t i32() {
        if (end - p < 4) { ok = false; return 0; }
        int32_t v;
        std::memcpy(&v, p, 4);
        p += 4;
        return v;
    }

    void floats(float *dst, size_t n) {
        if (static_cast<size_t>(end - p) < n * 4) { ok = false; return; }
        std::memcpy(dst, p, n * 4);
        p += n * 4;
    }
};

struct Strides {
    size_t s[4];
};

Strides stridesOf(const int *shape) {
    Strides st{};
    st.s[3] = 1;
    st.s[2] = static_cast<size_t>(shape[3]);
    st.s[1] = st.s[2] * static_cast<size_t>(shape[2]);
    st.s[0] = st.s[1] * static_cast<size_t>(shape[1]);
    return st;
}

Strides broadcastStrides(const int *shape, const int *out) {
    Strides st = stridesOf(shape);
    for (int d = 0; d < 4; ++d) {
        if (shape[d] == 1 && out[d] != 1) st.s[d] = 0;
    }
    return st;
}

inline int reflect(int i, int n) {
    if (n == 1) return 0;
    while (i < 0 || i >= n) {
        if (i < 0) i = -i;
        if (i >= n) i = 2 * n - 2 - i;
    }
    return i;
}

}

NoteNet::NoteNet(const uint8_t *bytes, size_t size) {
    Reader r{bytes, bytes + size};
    if (r.i32() != 0x42504d31) return;
    int tensorCount = r.i32();
    int opCount = r.i32();
    if (!r.ok || tensorCount <= 0 || opCount <= 0) return;
    mTensors.resize(static_cast<size_t>(tensorCount));
    mConstants.resize(static_cast<size_t>(tensorCount));
    for (int t = 0; t < tensorCount; ++t) {
        Tensor &tensor = mTensors[static_cast<size_t>(t)];
        tensor.size = 1;
        for (int d = 0; d < 4; ++d) {
            tensor.shape[d] = r.i32();
            tensor.size *= static_cast<size_t>(std::max(tensor.shape[d], 0));
        }
        tensor.constant = r.i32();
        tensor.lastUse = -1;
        if (tensor.constant) {
            mConstants[static_cast<size_t>(t)].resize(tensor.size);
            r.floats(mConstants[static_cast<size_t>(t)].data(), tensor.size);
        }
        if (!r.ok) return;
    }
    mOps.resize(static_cast<size_t>(opCount));
    for (int o = 0; o < opCount; ++o) {
        Op &op = mOps[static_cast<size_t>(o)];
        op.code = r.i32();
        int n = r.i32();
        for (int i = 0; i < n; ++i) op.inputs.push_back(r.i32());
        op.output = r.i32();
        int k = r.i32();
        for (int i = 0; i < k; ++i) op.ints.push_back(r.i32());
        if (!r.ok) return;
        for (int in : op.inputs) {
            if (in < 0 || in >= tensorCount) return;
            mTensors[static_cast<size_t>(in)].lastUse = o;
        }
        if (op.output < 0 || op.output >= tensorCount) return;
    }
    int outCount = r.i32();
    if (!r.ok || outCount != 3) return;
    for (int &out : mOutputs) {
        out = r.i32();
        if (out < 0 || out >= tensorCount) return;
        mTensors[static_cast<size_t>(out)].lastUse = opCount;
    }
    if (!r.ok) return;
    mInput = 0;
    if (mTensors[0].size != static_cast<size_t>(kWindow)) return;
    if (mTensors[static_cast<size_t>(mOutputs[2])].size != static_cast<size_t>(kFrames * kContours)) return;
    if (mTensors[static_cast<size_t>(mOutputs[1])].size != static_cast<size_t>(kFrames * kNotes)) return;
    if (mTensors[static_cast<size_t>(mOutputs[0])].size != static_cast<size_t>(kFrames * kNotes)) return;
    mBuffers.resize(static_cast<size_t>(tensorCount));
    mValid = true;
}

const float *NoteNet::data(int id) const {
    const Tensor &t = mTensors[static_cast<size_t>(id)];
    return t.constant ? mConstants[static_cast<size_t>(id)].data() : mBuffers[static_cast<size_t>(id)].data();
}

float *NoteNet::alloc(int id) {
    std::vector<float> &b = mBuffers[static_cast<size_t>(id)];
    b.assign(mTensors[static_cast<size_t>(id)].size, 0.0f);
    return b.data();
}

void NoteNet::run(const float *input, float *contour, float *note, float *onset) {
    if (!mValid) return;
    std::memcpy(alloc(mInput), input, sizeof(float) * kWindow);
    for (size_t o = 0; o < mOps.size(); ++o) {
        exec(mOps[o]);
        for (int in : mOps[o].inputs) {
            const Tensor &t = mTensors[static_cast<size_t>(in)];
            if (!t.constant && t.lastUse == static_cast<int>(o)) {
                std::vector<float>().swap(mBuffers[static_cast<size_t>(in)]);
            }
        }
    }
    std::memcpy(onset, data(mOutputs[0]), sizeof(float) * kFrames * kNotes);
    std::memcpy(note, data(mOutputs[1]), sizeof(float) * kFrames * kNotes);
    std::memcpy(contour, data(mOutputs[2]), sizeof(float) * kFrames * kContours);
    for (int out : mOutputs) std::vector<float>().swap(mBuffers[static_cast<size_t>(out)]);
}

void NoteNet::exec(const Op &op) {
    const Tensor &outT = mTensors[static_cast<size_t>(op.output)];
    const int *os = outT.shape;
    switch (op.code) {
        case kCopy: {
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            std::memcpy(dst, src, sizeof(float) * outT.size);
            break;
        }
        case kNeg: case kRelu: case kSigmoid: case kSqrt: case kLog: {
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            size_t n = outT.size;
            if (op.code == kNeg) for (size_t i = 0; i < n; ++i) dst[i] = -src[i];
            else if (op.code == kRelu) for (size_t i = 0; i < n; ++i) dst[i] = src[i] > 0.0f ? src[i] : 0.0f;
            else if (op.code == kSigmoid) for (size_t i = 0; i < n; ++i) dst[i] = 1.0f / (1.0f + std::exp(-src[i]));
            else if (op.code == kSqrt) for (size_t i = 0; i < n; ++i) dst[i] = std::sqrt(std::max(src[i], 0.0f));
            else for (size_t i = 0; i < n; ++i) dst[i] = std::log(src[i]);
            break;
        }
        case kAdd: case kSub: case kMul: case kDiv: case kEqual: {
            const Tensor &ta = mTensors[static_cast<size_t>(op.inputs[0])];
            const Tensor &tb = mTensors[static_cast<size_t>(op.inputs[1])];
            const float *a = data(op.inputs[0]);
            const float *b = data(op.inputs[1]);
            float *dst = alloc(op.output);
            if (ta.size == outT.size && tb.size == outT.size) {
                size_t n = outT.size;
                switch (op.code) {
                    case kAdd: for (size_t i = 0; i < n; ++i) dst[i] = a[i] + b[i]; break;
                    case kSub: for (size_t i = 0; i < n; ++i) dst[i] = a[i] - b[i]; break;
                    case kMul: for (size_t i = 0; i < n; ++i) dst[i] = a[i] * b[i]; break;
                    case kDiv: for (size_t i = 0; i < n; ++i) dst[i] = a[i] / b[i]; break;
                    default: for (size_t i = 0; i < n; ++i) dst[i] = a[i] == b[i] ? 1.0f : 0.0f; break;
                }
                break;
            }
            Strides sa = broadcastStrides(ta.shape, os);
            Strides sb = broadcastStrides(tb.shape, os);
            size_t idx = 0;
            for (int i0 = 0; i0 < os[0]; ++i0)
                for (int i1 = 0; i1 < os[1]; ++i1)
                    for (int i2 = 0; i2 < os[2]; ++i2) {
                        size_t baseA = i0 * sa.s[0] + i1 * sa.s[1] + i2 * sa.s[2];
                        size_t baseB = i0 * sb.s[0] + i1 * sb.s[1] + i2 * sb.s[2];
                        for (int i3 = 0; i3 < os[3]; ++i3, ++idx) {
                            float x = a[baseA + i3 * sa.s[3]];
                            float y = b[baseB + i3 * sb.s[3]];
                            float v;
                            switch (op.code) {
                                case kAdd: v = x + y; break;
                                case kSub: v = x - y; break;
                                case kMul: v = x * y; break;
                                case kDiv: v = x / y; break;
                                default: v = x == y ? 1.0f : 0.0f; break;
                            }
                            dst[idx] = v;
                        }
                    }
            break;
        }
        case kWhere: {
            const Tensor &tc = mTensors[static_cast<size_t>(op.inputs[0])];
            const Tensor &tx = mTensors[static_cast<size_t>(op.inputs[1])];
            const Tensor &ty = mTensors[static_cast<size_t>(op.inputs[2])];
            const float *c = data(op.inputs[0]);
            const float *x = data(op.inputs[1]);
            const float *y = data(op.inputs[2]);
            float *dst = alloc(op.output);
            Strides sc = broadcastStrides(tc.shape, os);
            Strides sx = broadcastStrides(tx.shape, os);
            Strides sy = broadcastStrides(ty.shape, os);
            size_t idx = 0;
            for (int i0 = 0; i0 < os[0]; ++i0)
                for (int i1 = 0; i1 < os[1]; ++i1)
                    for (int i2 = 0; i2 < os[2]; ++i2)
                        for (int i3 = 0; i3 < os[3]; ++i3, ++idx) {
                            size_t ic = i0 * sc.s[0] + i1 * sc.s[1] + i2 * sc.s[2] + i3 * sc.s[3];
                            size_t ix = i0 * sx.s[0] + i1 * sx.s[1] + i2 * sx.s[2] + i3 * sx.s[3];
                            size_t iy = i0 * sy.s[0] + i1 * sy.s[1] + i2 * sy.s[2] + i3 * sy.s[3];
                            dst[idx] = c[ic] != 0.0f ? x[ix] : y[iy];
                        }
            break;
        }
        case kTranspose: {
            const Tensor &ti = mTensors[static_cast<size_t>(op.inputs[0])];
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            Strides si = stridesOf(ti.shape);
            size_t s[4];
            for (int d = 0; d < 4; ++d) s[d] = si.s[op.ints[static_cast<size_t>(d)]];
            size_t idx = 0;
            for (int i0 = 0; i0 < os[0]; ++i0)
                for (int i1 = 0; i1 < os[1]; ++i1)
                    for (int i2 = 0; i2 < os[2]; ++i2) {
                        size_t base = i0 * s[0] + i1 * s[1] + i2 * s[2];
                        for (int i3 = 0; i3 < os[3]; ++i3, ++idx) dst[idx] = src[base + i3 * s[3]];
                    }
            break;
        }
        case kConcat: {
            int axis = op.ints[0];
            float *dst = alloc(op.output);
            size_t outer = 1;
            for (int d = 0; d < axis; ++d) outer *= static_cast<size_t>(os[d]);
            size_t outInner = outT.size / outer;
            size_t offset = 0;
            for (int in : op.inputs) {
                const Tensor &ti = mTensors[static_cast<size_t>(in)];
                const float *src = data(in);
                size_t inner = ti.size / outer;
                for (size_t o = 0; o < outer; ++o) {
                    std::memcpy(dst + o * outInner + offset, src + o * inner, sizeof(float) * inner);
                }
                offset += inner;
            }
            break;
        }
        case kSlice: {
            const Tensor &ti = mTensors[static_cast<size_t>(op.inputs[0])];
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            Strides si = stridesOf(ti.shape);
            const int *st = op.ints.data();
            const int *sp = op.ints.data() + 4;
            size_t idx = 0;
            for (int i0 = 0; i0 < os[0]; ++i0)
                for (int i1 = 0; i1 < os[1]; ++i1)
                    for (int i2 = 0; i2 < os[2]; ++i2) {
                        size_t base = (st[0] + i0 * sp[0]) * si.s[0] + (st[1] + i1 * sp[1]) * si.s[1] +
                                      (st[2] + i2 * sp[2]) * si.s[2] + st[3] * si.s[3];
                        for (int i3 = 0; i3 < os[3]; ++i3, ++idx) dst[idx] = src[base + i3 * sp[3]];
                    }
            break;
        }
        case kPad: {
            const Tensor &ti = mTensors[static_cast<size_t>(op.inputs[0])];
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            bool reflectMode = op.ints[0] != 0;
            const int *before = op.ints.data() + 1;
            float value;
            int32_t raw = op.ints[9];
            std::memcpy(&value, &raw, 4);
            const int *is = ti.shape;
            Strides si = stridesOf(is);
            size_t idx = 0;
            for (int i0 = 0; i0 < os[0]; ++i0)
                for (int i1 = 0; i1 < os[1]; ++i1)
                    for (int i2 = 0; i2 < os[2]; ++i2)
                        for (int i3 = 0; i3 < os[3]; ++i3, ++idx) {
                            int c[4] = {i0 - before[0], i1 - before[1], i2 - before[2], i3 - before[3]};
                            bool inside = true;
                            for (int d = 0; d < 4; ++d) {
                                if (c[d] < 0 || c[d] >= is[d]) {
                                    if (reflectMode) c[d] = reflect(c[d], is[d]);
                                    else inside = false;
                                }
                            }
                            dst[idx] = inside ? src[c[0] * si.s[0] + c[1] * si.s[1] + c[2] * si.s[2] + c[3] * si.s[3]] : value;
                        }
            break;
        }
        case kReduceSum: case kReduceMin: case kReduceMax: {
            const Tensor &ti = mTensors[static_cast<size_t>(op.inputs[0])];
            const float *src = data(op.inputs[0]);
            float *dst = alloc(op.output);
            const int *is = ti.shape;
            int ks[4];
            for (int d = 0; d < 4; ++d) ks[d] = op.ints[static_cast<size_t>(d)] ? 1 : is[d];
            Strides sk = stridesOf(ks);
            float init = op.code == kReduceSum ? 0.0f
                         : op.code == kReduceMin ? std::numeric_limits<float>::infinity()
                                                 : -std::numeric_limits<float>::infinity();
            std::fill(dst, dst + outT.size, init);
            size_t idx = 0;
            for (int i0 = 0; i0 < is[0]; ++i0)
                for (int i1 = 0; i1 < is[1]; ++i1)
                    for (int i2 = 0; i2 < is[2]; ++i2)
                        for (int i3 = 0; i3 < is[3]; ++i3, ++idx) {
                            size_t o = (ks[0] == 1 ? 0 : i0 * sk.s[0]) + (ks[1] == 1 ? 0 : i1 * sk.s[1]) +
                                       (ks[2] == 1 ? 0 : i2 * sk.s[2]) + (ks[3] == 1 ? 0 : i3 * sk.s[3]);
                            float v = src[idx];
                            if (op.code == kReduceSum) dst[o] += v;
                            else if (op.code == kReduceMin) dst[o] = std::min(dst[o], v);
                            else dst[o] = std::max(dst[o], v);
                        }
            break;
        }
        case kConv: {
            const Tensor &ti = mTensors[static_cast<size_t>(op.inputs[0])];
            const Tensor &tw = mTensors[static_cast<size_t>(op.inputs[1])];
            const float *src = data(op.inputs[0]);
            const float *w = data(op.inputs[1]);
            const float *bias = op.ints[6] ? data(op.inputs[2]) : nullptr;
            float *dst = alloc(op.output);
            const int sh = op.ints[0], sw = op.ints[1], pt = op.ints[2], pl = op.ints[3];
            const int C = ti.shape[1], H = ti.shape[2], W = ti.shape[3];
            const int O = os[1], OH = os[2], OW = os[3];
            const int KH = tw.shape[2], KW = tw.shape[3];
            for (int o = 0; o < O; ++o) {
                float *out = dst + static_cast<size_t>(o) * OH * OW;
                float b = bias ? bias[o] : 0.0f;
                std::fill(out, out + static_cast<size_t>(OH) * OW, b);
                for (int c = 0; c < C; ++c) {
                    const float *in = src + static_cast<size_t>(c) * H * W;
                    const float *wk = w + (static_cast<size_t>(o) * C + c) * KH * KW;
                    for (int kh = 0; kh < KH; ++kh) {
                        for (int kw = 0; kw < KW; ++kw) {
                            const float k = wk[kh * KW + kw];
                            if (k == 0.0f) continue;
                            int owStart = 0;
                            int shift = kw - pl;
                            if (shift < 0) owStart = (-shift + sw - 1) / sw;
                            int owEnd = OW;
                            int lim = (W - 1 - shift);
                            if (lim < 0) continue;
                            owEnd = std::min(OW, lim / sw + 1);
                            if (owStart >= owEnd) continue;
                            for (int oh = 0; oh < OH; ++oh) {
                                int ih = oh * sh + kh - pt;
                                if (ih < 0 || ih >= H) continue;
                                const float *row = in + static_cast<size_t>(ih) * W + shift;
                                float *orow = out + static_cast<size_t>(oh) * OW;
                                if (sw == 1) {
                                    for (int ow = owStart; ow < owEnd; ++ow) orow[ow] += k * row[ow];
                                } else {
                                    for (int ow = owStart; ow < owEnd; ++ow) orow[ow] += k * row[ow * sw];
                                }
                            }
                        }
                    }
                }
            }
            break;
        }
        default:
            break;
    }
}
