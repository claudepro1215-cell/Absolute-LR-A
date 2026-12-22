#include "jpeg.h"
#include "pool.h"

#include <cmath>
#include <cstdio>
#include <cstring>

namespace lrf {

namespace {

const uint8_t kZig[64] = {0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
                          35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63};
const uint8_t kQLum[64] = {16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55, 14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
                           18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92, 49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99};
const uint8_t kQChr[64] = {17, 18, 24, 47, 99, 99, 99, 99, 18, 21, 26, 66, 99, 99, 99, 99, 24, 26, 56, 99, 99, 99, 99, 99, 47, 66, 99, 99, 99, 99, 99, 99,
                           99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99};
const uint8_t kDcBits[2][16] = {{0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0}, {0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0}};
const uint8_t kDcVal[12] = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
const uint8_t kAcBits[2][16] = {{0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d}, {0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77}};
const uint8_t kAcVal[2][162] = {
    {0x01, 0x02, 0x03, 0x00, 0x04, 0x11, 0x05, 0x12, 0x21, 0x31, 0x41, 0x06, 0x13, 0x51, 0x61, 0x07, 0x22, 0x71, 0x14, 0x32, 0x81, 0x91, 0xa1, 0x08, 0x23, 0x42, 0xb1,
     0xc1, 0x15, 0x52, 0xd1, 0xf0, 0x24, 0x33, 0x62, 0x72, 0x82, 0x09, 0x0a, 0x16, 0x17, 0x18, 0x19, 0x1a, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2a, 0x34, 0x35, 0x36, 0x37,
     0x38, 0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a,
     0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9a, 0xa2, 0xa3,
     0xa4, 0xa5, 0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3, 0xc4, 0xc5, 0xc6, 0xc7, 0xc8, 0xc9, 0xca, 0xd2, 0xd3,
     0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda, 0xe1, 0xe2, 0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea, 0xf1, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8, 0xf9, 0xfa},
    {0x00, 0x01, 0x02, 0x03, 0x11, 0x04, 0x05, 0x21, 0x31, 0x06, 0x12, 0x41, 0x51, 0x07, 0x61, 0x71, 0x13, 0x22, 0x32, 0x81, 0x08, 0x14, 0x42, 0x91, 0xa1, 0xb1, 0xc1,
     0x09, 0x23, 0x33, 0x52, 0xf0, 0x15, 0x62, 0x72, 0xd1, 0x0a, 0x16, 0x24, 0x34, 0xe1, 0x25, 0xf1, 0x17, 0x18, 0x19, 0x1a, 0x26, 0x27, 0x28, 0x29, 0x2a, 0x35, 0x36,
     0x37, 0x38, 0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69,
     0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x82, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9a,
     0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3, 0xc4, 0xc5, 0xc6, 0xc7, 0xc8, 0xc9, 0xca,
     0xd2, 0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda, 0xe2, 0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8, 0xf9, 0xfa}};

struct Huff { uint16_t code[256]; uint8_t len[256]; };
struct Tables {
    Huff dc[2], ac[2];
    Tables() {
        auto build = [](const uint8_t* bits, const uint8_t* val, Huff* h) {
            std::memset(h, 0, sizeof(*h));
            uint16_t c = 0;
            int k = 0;
            for (int l = 1; l <= 16; ++l) {
                for (int i = 0; i < bits[l - 1]; ++i, ++k) { h->code[val[k]] = c++; h->len[val[k]] = (uint8_t) l; }
                c = (uint16_t) (c << 1);
            }
        };
        for (int i = 0; i < 2; ++i) { build(kDcBits[i], kDcVal, &dc[i]); build(kAcBits[i], kAcVal[i], &ac[i]); }
    }
};
const Tables& tables() { static const Tables t; return t; }

/** AAN forward DCT on the columns of an 8×8 block (vectorises over the 8 columns). */
void dctColumns(float* d) {
    for (int i = 0; i < 8; ++i) {
        const float s07 = d[i] + d[56 + i], d07 = d[i] - d[56 + i], s16 = d[8 + i] + d[48 + i], d16 = d[8 + i] - d[48 + i];
        const float s25 = d[16 + i] + d[40 + i], d25 = d[16 + i] - d[40 + i], s34 = d[24 + i] + d[32 + i], d34 = d[24 + i] - d[32 + i];
        const float t10 = s07 + s34, t13 = s07 - s34, t11 = s16 + s25, t12 = s16 - s25;
        d[i] = t10 + t11; d[32 + i] = t10 - t11;
        const float z1 = (t12 + t13) * 0.707106781f;
        d[16 + i] = t13 + z1; d[48 + i] = t13 - z1;
        const float u10 = d34 + d25, u11 = d25 + d16, u12 = d16 + d07;
        const float z5 = (u10 - u12) * 0.382683433f, z2 = 0.541196100f * u10 + z5, z4 = 1.306562965f * u12 + z5, z3 = u11 * 0.707106781f;
        const float z11 = d07 + z3, z13 = d07 - z3;
        d[40 + i] = z13 + z2; d[24 + i] = z13 - z2; d[8 + i] = z11 + z4; d[56 + i] = z11 - z4;
    }
}

void transpose(const float* s, float* d) { for (int y = 0; y < 8; ++y) for (int x = 0; x < 8; ++x) d[x * 8 + y] = s[y * 8 + x]; }

struct Bits {
    std::vector<uint8_t>& o;
    uint64_t acc = 0;
    int n = 0;
    explicit Bits(std::vector<uint8_t>& v) : o(v) {}
    inline void put(uint32_t v, int len) {
        acc = (acc << len) | v;
        n += len;
        while (n >= 8) {
            const uint8_t b = (uint8_t) (acc >> (n - 8));
            o.push_back(b);
            if (b == 0xff) o.push_back(0);
            n -= 8;
        }
    }
    void flush() { if (n > 0) put((1u << (8 - n)) - 1, 8 - n); }
};

void encodeBlock(float* blk, const float* fdiv, int table, int* lastDc, Bits& bits) {
    float t[64];
    dctColumns(blk); transpose(blk, t); dctColumns(t); transpose(t, blk);
    int q[64];
    for (int i = 0; i < 64; ++i) { const float v = blk[i] * fdiv[i]; q[i] = (int) (v + (v >= 0 ? 0.5f : -0.5f)); }
    const Tables& T = tables();
    auto mag = [](int v) { v = v < 0 ? -v : v; int s = 0; while (v) { ++s; v >>= 1; } return s; };
    const int diff = q[0] - *lastDc;
    *lastDc = q[0];
    int s = mag(diff);
    bits.put(T.dc[table].code[s], T.dc[table].len[s]);
    if (s) bits.put((uint32_t) (diff < 0 ? diff + (1 << s) - 1 : diff), s);
    int run = 0;
    for (int k = 1; k < 64; ++k) {
        int v = q[kZig[k]];
        if (!v) { ++run; continue; }
        v = std::min(std::max(v, -1023), 1023);
        while (run > 15) { bits.put(T.ac[table].code[0xf0], T.ac[table].len[0xf0]); run -= 16; }
        s = mag(v);
        const int sym = (run << 4) | s;
        bits.put(T.ac[table].code[sym], T.ac[table].len[sym]);
        bits.put((uint32_t) (v < 0 ? v + (1 << s) - 1 : v), s);
        run = 0;
    }
    if (run) bits.put(T.ac[table].code[0], T.ac[table].len[0]);
}

void be16(std::vector<uint8_t>& o, int v) { o.push_back((uint8_t) (v >> 8)); o.push_back((uint8_t) v); }
void be32(std::vector<uint8_t>& o, uint32_t v) { be16(o, (int) (v >> 16)); be16(o, (int) (v & 0xffff)); }
void str(std::vector<uint8_t>& o, const char* s, size_t n) { o.insert(o.end(), s, s + n); }
void segment(std::vector<uint8_t>& o, int marker, const std::vector<uint8_t>& p) {
    o.push_back(0xff); o.push_back((uint8_t) marker);
    be16(o, (int) p.size() + 2);
    o.insert(o.end(), p.begin(), p.end());
}

}  // namespace

JpegWriter::JpegWriter(int w, int h, int comps, int quality, bool c444) : w_(w), h_(h), comps_(comps), sub_(comps == 3 && !c444) {
    mw_ = mh_ = sub_ ? 16 : 8;
    mcusX_ = (w + mw_ - 1) / mw_;
    mcusY_ = (h + mh_ - 1) / mh_;
    seg_.resize((size_t) mcusY_);
    quality = clampi(quality, 1, 100);
    const int scale = quality < 50 ? 5000 / quality : 200 - quality * 2;
    static const float aan[8] = {1.f, 1.387039845f, 1.306562965f, 1.175875602f, 1.f, 0.785694958f, 0.541196100f, 0.275899379f};
    for (int t = 0; t < 2; ++t)
        for (int i = 0; i < 64; ++i) {
            qt_[t][i] = (uint8_t) clampi(((t ? kQChr[i] : kQLum[i]) * scale + 50) / 100, 1, 255);
            fdiv_[t][i] = 1.f / ((float) qt_[t][i] * aan[i >> 3] * aan[i & 7] * 8.f);
        }
}

void JpegWriter::encodeMcuRow(const uint16_t* px, size_t stride, int row, int rowsLeft) {
    std::vector<uint8_t>& out = seg_[(size_t) row];
    out.clear();
    out.reserve((size_t) w_ * mh_ / 2);
    Bits bits(out);
    int dc[3] = {0, 0, 0};
    constexpr float k = 255.f / 65535.f;
    const int M = mh_;
    float ybuf[256], cb[256], cr[256];
    for (int m = 0; m < mcusX_; ++m) {
        const int x0 = m * mw_, nx = std::min(mw_, w_ - x0);
        for (int y = 0; y < M; ++y) {
            const uint16_t* s = px + (size_t) std::min(y, rowsLeft - 1) * stride + (size_t) x0 * comps_;
            float *Y = ybuf + y * M, *B = cb + y * M, *R = cr + y * M;
            if (comps_ == 1) {
                for (int x = 0; x < M; ++x) Y[x] = s[std::min(x, nx - 1)] * k - 128.f;
            } else {
                for (int x = 0; x < M; ++x) {
                    const uint16_t* p = s + 3 * std::min(x, nx - 1);
                    const float r = p[0] * k, g = p[1] * k, b = p[2] * k;
                    Y[x] = 0.299f * r + 0.587f * g + 0.114f * b - 128.f;
                    B[x] = -0.168735892f * r - 0.331264108f * g + 0.5f * b;
                    R[x] = 0.5f * r - 0.418687589f * g - 0.081312411f * b;
                }
            }
        }
        float blk[64];
        if (!sub_) {
            std::memcpy(blk, ybuf, sizeof blk); encodeBlock(blk, fdiv_[0], 0, &dc[0], bits);
            if (comps_ == 3) {
                std::memcpy(blk, cb, sizeof blk); encodeBlock(blk, fdiv_[1], 1, &dc[1], bits);
                std::memcpy(blk, cr, sizeof blk); encodeBlock(blk, fdiv_[1], 1, &dc[2], bits);
            }
        } else {
            for (int b = 0; b < 4; ++b) {
                const float* s = ybuf + (b >> 1) * 8 * 16 + (b & 1) * 8;
                for (int y = 0; y < 8; ++y) std::memcpy(blk + y * 8, s + y * 16, 32);
                encodeBlock(blk, fdiv_[0], 0, &dc[0], bits);
            }
            for (int c = 0; c < 2; ++c) {
                const float* s = c ? cr : cb;
                for (int y = 0; y < 8; ++y)
                    for (int x = 0; x < 8; ++x) blk[y * 8 + x] = 0.25f * (s[32 * y + 2 * x] + s[32 * y + 2 * x + 1] + s[32 * y + 16 + 2 * x] + s[32 * y + 17 + 2 * x]);
                encodeBlock(blk, fdiv_[1], 1, &dc[1 + c], bits);
            }
        }
    }
    bits.flush();
}

void JpegWriter::encodeRows(const uint16_t* px, size_t stride, int y0, int rows) {
    const int first = y0 / mh_, n = (rows + mh_ - 1) / mh_;
    Pool::get().run(n, [&](int i, int) {
        const int row = first + i;
        if (row >= mcusY_) return;
        encodeMcuRow(px + (size_t) i * mh_ * stride, stride, row, std::min(mh_, rows - i * mh_));
    });
}

std::vector<uint8_t> JpegWriter::body() const {
    std::vector<uint8_t> o, p;
    size_t total = 1024;
    for (const auto& s : seg_) total += s.size() + 2;
    o.reserve(total);
    const int tabs = comps_ == 3 ? 2 : 1;
    for (int t = 0; t < tabs; ++t) p.clear(), p.push_back((uint8_t) t), [&] { for (int i = 0; i < 64; ++i) p.push_back(qt_[t][kZig[i]]); }(), segment(o, 0xdb, p);
    p.clear(); p.push_back(8); be16(p, h_); be16(p, w_); p.push_back((uint8_t) comps_);
    for (int c = 0; c < comps_; ++c) { p.push_back((uint8_t) (c + 1)); p.push_back(c == 0 && sub_ ? 0x22 : 0x11); p.push_back(c ? 1 : 0); }
    segment(o, 0xc0, p);
    for (int t = 0; t < tabs; ++t) {
        p.clear(); p.push_back((uint8_t) t); p.insert(p.end(), kDcBits[t], kDcBits[t] + 16); p.insert(p.end(), kDcVal, kDcVal + 12); segment(o, 0xc4, p);
        p.clear(); p.push_back((uint8_t) (0x10 | t)); p.insert(p.end(), kAcBits[t], kAcBits[t] + 16); p.insert(p.end(), kAcVal[t], kAcVal[t] + 162); segment(o, 0xc4, p);
    }
    p.clear(); be16(p, mcusX_); segment(o, 0xdd, p);
    p.clear(); p.push_back((uint8_t) comps_);
    for (int c = 0; c < comps_; ++c) { p.push_back((uint8_t) (c + 1)); p.push_back(c ? 0x11 : 0x00); }
    p.push_back(0); p.push_back(63); p.push_back(0);
    segment(o, 0xda, p);
    for (size_t i = 0; i < seg_.size(); ++i) {
        o.insert(o.end(), seg_[i].begin(), seg_[i].end());
        if (i + 1 < seg_.size()) { o.push_back(0xff); o.push_back((uint8_t) (0xd0 + (i & 7))); }
    }
    o.push_back(0xff); o.push_back(0xd9);
    return o;
}

const std::vector<uint8_t>& displayP3Icc() {
    static const std::vector<uint8_t> icc = [] {
        std::vector<uint8_t> tags, table;
        auto s15 = [](std::vector<uint8_t>& o, double v) { be32(o, (uint32_t) (int32_t) std::lround(v * 65536.0)); };
        auto pad = [](std::vector<uint8_t>& o) { while (o.size() & 3) o.push_back(0); };
        struct Tag { const char* sig; std::vector<uint8_t> d; };
        std::vector<Tag> t;
        auto mluc = [&](const char* text) {
            std::vector<uint8_t> d;
            const size_t n = std::strlen(text);
            str(d, "mluc", 4); be32(d, 0); be32(d, 1); be32(d, 12); str(d, "enUS", 4); be32(d, (uint32_t) n * 2); be32(d, 28);
            for (size_t i = 0; i < n; ++i) { d.push_back(0); d.push_back((uint8_t) text[i]); }
            return d;
        };
        auto xyz = [&](double x, double y, double z) { std::vector<uint8_t> d; str(d, "XYZ ", 4); be32(d, 0); s15(d, x); s15(d, y); s15(d, z); return d; };
        std::vector<uint8_t> para;
        str(para, "para", 4); be32(para, 0); be16(para, 3); be16(para, 0);
        s15(para, 2.4); s15(para, 1 / 1.055); s15(para, 0.055 / 1.055); s15(para, 1 / 12.92); s15(para, 0.04045);
        std::vector<uint8_t> chad;
        str(chad, "sf32", 4); be32(chad, 0);
        for (double v : {1.0478112, 0.0228866, -0.0501270, 0.0295424, 0.9904844, -0.0170491, -0.0092345, 0.0150436, 0.7521316}) s15(chad, v);
        t.push_back({"desc", mluc("Display P3")});
        t.push_back({"cprt", mluc("Public Domain")});
        t.push_back({"wtpt", xyz(0.9642029, 1.0, 0.8249054)});
        t.push_back({"rXYZ", xyz(0.5151187, 0.2411966, -0.0010498)});
        t.push_back({"gXYZ", xyz(0.2919779, 0.6922455, 0.0418854)});
        t.push_back({"bXYZ", xyz(0.1571045, 0.0665741, 0.7840729)});
        t.push_back({"rTRC", para});
        t.push_back({"chad", chad});
        const uint32_t base = 128 + 4 + 12 * (uint32_t) (t.size() + 2);
        be32(table, (uint32_t) t.size() + 2);
        for (auto& g : t) {
            pad(tags);
            const uint32_t off = base + (uint32_t) tags.size();
            str(table, g.sig, 4); be32(table, off); be32(table, (uint32_t) g.d.size());
            if (!std::strcmp(g.sig, "rTRC")) for (const char* s : {"gTRC", "bTRC"}) { str(table, s, 4); be32(table, off); be32(table, (uint32_t) g.d.size()); }
            tags.insert(tags.end(), g.d.begin(), g.d.end());
        }
        pad(tags);
        std::vector<uint8_t> o;
        be32(o, base + (uint32_t) tags.size());
        be32(o, 0); be32(o, 0x04300000); str(o, "mntrRGB XYZ ", 12);
        for (int v : {2026, 1, 1, 0, 0, 0}) be16(o, v);
        str(o, "acsp", 4); be32(o, 0); be32(o, 0); be32(o, 0); be32(o, 0); be32(o, 0); be32(o, 0); be32(o, 0);
        s15(o, 0.9642029); s15(o, 1.0); s15(o, 0.8249054);
        while (o.size() < 128) o.push_back(0);
        o.insert(o.end(), table.begin(), table.end());
        o.insert(o.end(), tags.begin(), tags.end());
        return o;
    }();
    return icc;
}

std::vector<uint8_t> assembleJpeg(const JpegWriter& primary, const JpegMeta& meta, const JpegWriter* gain, const GainMapMeta& gm) {
    // ---- secondary image first: the primary refers to its length
    std::vector<uint8_t> second;
    if (gain) {
        char x[1200];
        std::snprintf(x, sizeof x,
                      "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"ABSOLUTE LR Camera\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
                      "<rdf:Description rdf:about=\"\" xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\" hdrgm:GainMapMin=\"%.6f\" "
                      "hdrgm:GainMapMax=\"%.6f\" hdrgm:Gamma=\"%.6f\" hdrgm:OffsetSDR=\"%.6f\" hdrgm:OffsetHDR=\"%.6f\" hdrgm:HDRCapacityMin=\"0.000000\" "
                      "hdrgm:HDRCapacityMax=\"%.6f\" hdrgm:BaseRenditionIsHDR=\"False\"/></rdf:RDF></x:xmpmeta>",
                      gm.minStops, gm.maxStops, gm.gamma, gm.offset, gm.offset, std::max(gm.maxStops, 0.01f));
        second = {0xff, 0xd8};
        std::vector<uint8_t> p;
        str(p, "http://ns.adobe.com/xap/1.0/\0", 29);
        str(p, x, std::strlen(x));
        segment(second, 0xe1, p);
        const std::vector<uint8_t> b = gain->body();
        second.insert(second.end(), b.begin(), b.end());
    }
    std::vector<uint8_t> o = {0xff, 0xd8}, p;
    if (!meta.exif.empty() && meta.exif.size() < 65000) {
        str(p, "Exif\0\0", 6);
        p.insert(p.end(), meta.exif.begin(), meta.exif.end());
        segment(o, 0xe1, p);
    } else {
        p.clear(); str(p, "JFIF\0", 5); p.push_back(1); p.push_back(2); p.push_back(0); be16(p, 1); be16(p, 1); p.push_back(0); p.push_back(0);
        segment(o, 0xe0, p);
    }
    if (gain || !meta.xmpExtra.empty()) {
        std::string x = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"ABSOLUTE LR Camera\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description rdf:about=\"\"";
        if (gain) x += " xmlns:Container=\"http://ns.google.com/photos/1.0/container/\" xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\" xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"";
        x += meta.xmpExtra;
        if (gain) {
            x += "><Container:Directory><rdf:Seq><rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"Primary\" Item:Mime=\"image/jpeg\"/></rdf:li>"
                 "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Semantic=\"GainMap\" Item:Mime=\"image/jpeg\" Item:Length=\"" + std::to_string(second.size()) +
                 "\"/></rdf:li></rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>";
        } else {
            x += "/></rdf:RDF></x:xmpmeta>";
        }
        p.clear();
        str(p, "http://ns.adobe.com/xap/1.0/\0", 29);
        str(p, x.data(), x.size());
        if (p.size() < 65000) segment(o, 0xe1, p);
    }
    if (meta.displayP3) {
        p.clear(); str(p, "ICC_PROFILE\0", 12); p.push_back(1); p.push_back(1);
        p.insert(p.end(), displayP3Icc().begin(), displayP3Icc().end());
        segment(o, 0xe2, p);
    }
    const std::vector<uint8_t> body = primary.body();
    if (gain) {
        // Multi-Picture Format index: sizes and offset of the second image (relative to this TIFF header)
        constexpr size_t kMpf = 4 + 8 + 2 + 3 * 12 + 4 + 2 * 16;
        const size_t segStart = o.size(), tiff = segStart + 4 + 4;
        const size_t primarySize = segStart + 4 + kMpf + body.size();
        p.clear(); str(p, "MPF\0", 4);
        str(p, "MM\0*", 4); be32(p, 8);
        be16(p, 3);
        be16(p, 0xb000); be16(p, 7); be32(p, 4); str(p, "0100", 4);
        be16(p, 0xb001); be16(p, 4); be32(p, 1); be32(p, 2);
        be16(p, 0xb002); be16(p, 7); be32(p, 32); be32(p, 8 + 2 + 36 + 4);
        be32(p, 0);
        be32(p, 0x00030000); be32(p, (uint32_t) primarySize); be32(p, 0); be32(p, 0);
        be32(p, 0); be32(p, (uint32_t) second.size()); be32(p, (uint32_t) (primarySize - tiff)); be32(p, 0);
        segment(o, 0xe2, p);
    }
    o.insert(o.end(), body.begin(), body.end());
    o.insert(o.end(), second.begin(), second.end());
    return o;
}

}  // namespace lrf
