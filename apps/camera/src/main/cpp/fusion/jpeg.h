// Baseline JPEG writer: 16-bit input, float DCT (no 8-bit step, so smooth skies do not band), 4:4:4 or 4:2:0,
// one restart interval per MCU row so rows compress in parallel. Also builds the Ultra HDR container.
#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace lrf {

class JpegWriter {
public:
    /** components: 3 = colour, 1 = greyscale (gain maps). */
    JpegWriter(int width, int height, int components, int quality, bool chroma444);

    int mcuHeight() const { return mh_; }
    /**
     * Encodes rows [y0, y0 + rows). y0 must be a multiple of mcuHeight(), and so must rows except at the bottom.
     * px: interleaved 16-bit display-encoded samples, stride in samples. Uses the worker pool.
     */
    void encodeRows(const uint16_t* px, size_t stride, int y0, int rows);

    /** Compressed picture without SOI and application segments: DQT … EOI. */
    std::vector<uint8_t> body() const;

private:
    void encodeMcuRow(const uint16_t* px, size_t stride, int row, int rowsLeft);
    int w_, h_, comps_, mh_, mw_;
    bool sub_;
    int mcusX_, mcusY_;
    uint8_t qt_[2][64];        // natural order
    float fdiv_[2][64];
    std::vector<std::vector<uint8_t>> seg_;
};

/** Everything that goes before the compressed data. */
struct JpegMeta {
    std::vector<uint8_t> exif;     // TIFF block (without "Exif\0\0"); empty = none
    std::string xmpExtra;          // attributes and namespaces added to the rdf:Description of the primary image
    bool displayP3 = true;
};

struct GainMapMeta {
    float minStops = 0.f, maxStops = 0.f, gamma = 1.f, offset = 1.f / 64.f;
};

/** SOI + metadata + body, optionally followed by the gain-map JPEG (Ultra HDR v1). */
std::vector<uint8_t> assembleJpeg(const JpegWriter& primary, const JpegMeta& meta, const JpegWriter* gainMap, const GainMapMeta& gm);

/** Compact ICC v4 profile of Display P3. */
const std::vector<uint8_t>& displayP3Icc();

}  // namespace lrf
