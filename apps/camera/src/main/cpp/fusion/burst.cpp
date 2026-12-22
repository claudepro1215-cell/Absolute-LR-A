// Frame ingest: crops, unpacks and owns the RAW data.
#include "fusion.h"
#include "pool.h"

#include <cstring>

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

}  // namespace lrf
