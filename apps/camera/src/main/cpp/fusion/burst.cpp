// Frame ingest: crops, unpacks and owns the RAW data.
#include "fusion.h"
#include "pool.h"

#include <cerrno>
#include <cstring>
#include <unistd.h>

namespace lrf {

Burst::Burst(int sw, int sh, int cx, int cy, int cw, int ch)
    : srcW(sw), srcH(sh), cropX(cx & ~1), cropY(cy & ~1), w(cw & ~1), h(ch & ~1) {}

int Burst::add16(const uint16_t* data, int rowStride, size_t capacity, const FrameMeta& m) {
    if (!data || rowStride < srcW * 2) return -2;
    if (cropX + w > srcW || cropY + h > srcH) return -3;
    const size_t need = (size_t) (cropY + h - 1) * rowStride + (size_t) (cropX + w) * 2;
    if (need > capacity) return -4;
    Frame f;
    f.m = m;
    f.px.resize((size_t) w * h);
    const uint8_t* base = reinterpret_cast<const uint8_t*>(data);
    for (int y = 0; y < h; ++y)
        std::memcpy(f.px.data() + (size_t) y * w, base + (size_t) (cropY + y) * rowStride + (size_t) cropX * 2, (size_t) w * 2);
    frames.push_back(std::move(f));
    return (int) frames.size();
}

int Burst::add10(const uint8_t* data, int rowStride, size_t capacity, const FrameMeta& m) {
    if (!data || rowStride < srcW * 5 / 4) return -2;
    if (cropX + w > srcW || cropY + h > srcH) return -3;
    if ((size_t) (cropY + h - 1) * rowStride + (size_t) srcW * 5 / 4 > capacity) return -4;
    Frame f;
    f.m = m;
    f.px.resize((size_t) w * h);
    const int first = cropX & ~3, skip = cropX - first;
    std::vector<uint16_t> line((size_t) w + 8);
    for (int y = 0; y < h; ++y) {
        const uint8_t* p = data + (size_t) (cropY + y) * rowStride + (size_t) first * 5 / 4;
        for (int x = 0; x < w + skip; x += 4, p += 5) {  // 4 pixels: 4 high bytes + 1 byte with the 2 low bits of each
            const uint8_t lo = p[4];
            line[(size_t) x] = (uint16_t) ((p[0] << 2) | (lo & 3));
            line[(size_t) x + 1] = (uint16_t) ((p[1] << 2) | ((lo >> 2) & 3));
            line[(size_t) x + 2] = (uint16_t) ((p[2] << 2) | ((lo >> 4) & 3));
            line[(size_t) x + 3] = (uint16_t) ((p[3] << 2) | ((lo >> 6) & 3));
        }
        std::memcpy(f.px.data() + (size_t) y * w, line.data() + skip, (size_t) w * 2);
    }
    frames.push_back(std::move(f));
    return (int) frames.size();
}

std::unique_ptr<Burst> Burst::window(int x, int y, int cw, int ch) const {
    x &= ~1; y &= ~1; cw &= ~3; ch &= ~3;
    if (x < 0 || y < 0 || cw < 128 || ch < 128 || x + cw > w || y + ch > h) return nullptr;
    auto b = std::make_unique<Burst>(srcW, srcH, cropX + x, cropY + y, cw, ch);
    for (const Frame& f : frames) {
        Frame g;
        g.m = f.m;
        g.px.resize((size_t) cw * ch);
        for (int r = 0; r < ch; ++r) std::memcpy(g.px.data() + (size_t) r * cw, f.px.data() + (size_t) (y + r) * w + x, (size_t) cw * 2);
        b->frames.push_back(std::move(g));
    }
    return b;
}

// ---------------------------------------------------------------- crash-safe copy

namespace {

constexpr uint32_t kMagic = 0x324c524c;  // "LRL2"
struct Head { uint32_t magic; int32_t srcW, srcH, cropX, cropY, w, h, frames, bits; };
struct FrameHead { uint32_t magic; float ev, noiseS, noiseO; int32_t refCandidate; uint32_t bytes, sum; };

bool writeAll(int fd, const void* p, size_t n) {
    const uint8_t* q = (const uint8_t*) p;
    while (n > 0) {
        const ssize_t k = ::write(fd, q, std::min(n, (size_t) 8 << 20));
        if (k < 0 && errno == EINTR) continue;
        if (k <= 0) return false;
        q += k; n -= (size_t) k;
    }
    return true;
}
bool readAll(int fd, void* p, size_t n) {
    uint8_t* q = (uint8_t*) p;
    while (n > 0) {
        const ssize_t k = ::read(fd, q, std::min(n, (size_t) 8 << 20));
        if (k < 0 && errno == EINTR) continue;
        if (k <= 0) return false;
        q += k; n -= (size_t) k;
    }
    return true;
}
uint32_t checksum(const std::vector<uint8_t>& d) {
    uint32_t a = 1, b = 0;
    size_t i = 0;
    for (; i + 4 <= d.size(); i += 4) { uint32_t v; std::memcpy(&v, &d[i], 4); a += v; b += a; }
    for (; i < d.size(); ++i) { a += d[i]; b += a; }
    return a ^ (b << 7 | b >> 25);
}

}  // namespace

bool Burst::save(int fd) const {
    uint16_t top = 0;
    for (const Frame& f : frames) for (size_t i = 0; i < f.px.size(); i += 97) top = std::max(top, f.px[i]);
    bool ten = top < 1024;
    if (ten) for (const Frame& f : frames) { uint16_t o = 0; for (uint16_t v : f.px) o |= v; ten = ten && o < 1024; }
    const Head hd{kMagic, srcW, srcH, cropX, cropY, w, h, (int32_t) frames.size(), ten ? 10 : 16};
    if (!writeAll(fd, &hd, sizeof hd)) return false;
    std::vector<uint8_t> buf;
    for (const Frame& f : frames) {
        const size_t n = f.px.size();
        if (ten) {
            buf.resize((n + 3) / 4 * 5);
            Pool::get().ranges((int) ((n + 3) / 4), 1 << 14, [&](int a, int b) {
                for (int i = a; i < b; ++i) {
                    const size_t s = (size_t) i * 4;
                    uint8_t* o = &buf[(size_t) i * 5];
                    uint8_t lo = 0;
                    for (int k = 0; k < 4; ++k) { const uint16_t v = s + k < n ? f.px[s + k] : 0; o[k] = (uint8_t) (v >> 2); lo |= (uint8_t) ((v & 3) << (2 * k)); }
                    o[4] = lo;
                }
            });
        } else {
            buf.resize(n * 2);
            std::memcpy(buf.data(), f.px.data(), n * 2);
        }
        const FrameHead fh{kMagic, f.m.ev, f.m.noiseS, f.m.noiseO, f.m.refCandidate ? 1 : 0, (uint32_t) buf.size(), checksum(buf)};
        if (!writeAll(fd, &fh, sizeof fh) || !writeAll(fd, buf.data(), buf.size())) return false;
    }
    return true;
}

std::unique_ptr<Burst> Burst::load(int fd) {
    Head hd{};
    if (!readAll(fd, &hd, sizeof hd) || hd.magic != kMagic) return nullptr;
    if (hd.w < 128 || hd.h < 128 || hd.w > 20000 || hd.h > 20000 || hd.frames < 1 || hd.frames > 64 || (hd.bits != 10 && hd.bits != 16)) return nullptr;
    auto b = std::make_unique<Burst>(hd.srcW, hd.srcH, hd.cropX, hd.cropY, hd.w, hd.h);
    const size_t n = (size_t) b->w * b->h, need = hd.bits == 10 ? (n + 3) / 4 * 5 : n * 2;
    std::vector<uint8_t> buf(need);
    for (int i = 0; i < hd.frames; ++i) {
        FrameHead fh{};
        if (!readAll(fd, &fh, sizeof fh) || fh.magic != kMagic || fh.bytes != need || !readAll(fd, buf.data(), need) || checksum(buf) != fh.sum) break;
        Frame f;
        f.m.ev = fh.ev; f.m.noiseS = fh.noiseS; f.m.noiseO = fh.noiseO; f.m.refCandidate = fh.refCandidate != 0;
        f.px.resize(n);
        if (hd.bits == 10) {
            for (size_t s = 0; s < n; s += 4) {
                const uint8_t* o = &buf[s / 4 * 5];
                for (size_t k = 0; k < 4 && s + k < n; ++k) f.px[s + k] = (uint16_t) ((o[k] << 2) | ((o[4] >> (2 * k)) & 3));
            }
        } else {
            std::memcpy(f.px.data(), buf.data(), n * 2);
        }
        b->frames.push_back(std::move(f));
    }
    if (b->frames.empty()) return nullptr;
    // without a reference candidate the burst cannot be developed
    bool any = false;
    for (const Frame& f : b->frames) any = any || f.m.refCandidate;
    if (!any) b->frames[0].m.refCandidate = true;
    return b;
}

}  // namespace lrf
