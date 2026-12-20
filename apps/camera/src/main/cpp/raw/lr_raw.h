// ABSOLUTE LR — RAW engine.
//
// Burst of RAW_SENSOR (Bayer) frames → align + robust merge in the Bayer domain → lens shading and
// white balance → edge-directed demosaic → noise-model-driven denoise → camera matrix to linear
// Display P3 → local tone mapping (two-exposure fusion on a Laplacian pyramid) → LR looks in Oklab
// → sharpening without halos → 8-bit Display-P3 output.
//
// Nothing here generates detail: every output pixel comes from captured sensor data. Platform
// independent (no JNI) so the whole pipeline is tested on the host.
#pragma once

#include <cstdint>
#include <vector>

namespace lr {

enum Look : int { kNatural = 0, kVivid = 1, kDynamic = 2, kCustom = 3, kNeutral = 4 /* tests: no look */ };

struct RawMeta {
    int cfa = 0;                // 0 RGGB, 1 GRBG, 2 GBRG, 3 BGGR (Camera2 SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)
    float black[4] = {64, 64, 64, 64};  // per CFA position, index = (y&1)*2 + (x&1)
    float white = 1023;
    float wb[4] = {2, 1, 1, 1.6f};      // R, G_even, G_odd, B (RggbChannelVector order)
    float ccm[9] = {1, 0, 0, 0, 1, 0, 0, 0, 1};  // white-balanced camera RGB → linear sRGB (row-major)
    float noiseS = 2e-4f, noiseO = 1e-6f;          // var = S·x + O, x normalised to [0,1]
    int lscW = 0, lscH = 0;     // lens-shading gain map over the full pixel array
    std::vector<float> lsc;     // lscW·lscH·4, interleaved R, G_even, G_odd, B
};

struct LookParams {
    int look = kVivid;
    // Custom only, each in [-1, 1]
    float saturation = 0, contrast = 0, temperature = 0, tint = 0;
};

struct ProcessParams {
    int rotation = 0;           // clockwise degrees applied to the output: 0, 90, 180, 270
    float exposureGain = 1;     // linear gain that brings the burst to the intended brightness
    float hdrStrength = 0.6f;   // 0..1: how far shadows may be lifted by local tone mapping
    float sharpen = 0.6f;       // 0..1.5
    float denoise = 1.0f;       // multiplier of the noise-model denoise strength
    float mergeStrength = 1.0f; // >1 merges more aggressively (more noise reduction, more ghosting risk)
    float keyTarget = 0.20f;    // automatic exposure: scene log-average luminance target (0 = off)
    float evComp = 0.f;         // user exposure compensation, stops
    int cropW = 0, cropH = 0;   // centred crop of the rotated output (0 = none)
    LookParams look;
};

struct Stats {
    int frames = 0;
    float meanMergeWeight = 0;  // 1 = all alternate frames fully used
    float noiseSigma = 0;       // single-frame noise σ at mid-grey, normalised ×1000
    float shortGain = 1, longGain = 1;
    float clippedPct = 0;
    float aeGain = 1, sceneKey = 0;
    int msAlign = 0, msMerge = 0, msDemosaic = 0, msFinish = 0;
};

/** A single float plane. */
struct Plane {
    int w = 0, h = 0;
    std::vector<float> d;
    Plane() = default;
    Plane(int w_, int h_) : w(w_), h(h_), d((size_t) w_ * h_) {}
    float* row(int y) { return d.data() + (size_t) y * w; }
    const float* row(int y) const { return d.data() + (size_t) y * w; }
    float at(int x, int y) const { return d[(size_t) y * w + x]; }
};

class RawBurst {
public:
    /** Frames are cropped to [cropX, cropY, w, h] of a srcW×srcH sensor image (crop offsets even). */
    RawBurst(int srcW, int srcH, int cropX, int cropY, int w, int h, int maxFrames);

    /** Copies one RAW16 frame. Returns the frame count, or a negative error. */
    int add(const uint16_t* data, int rowStrideBytes, size_t capacityBytes);
    int count() const { return (int) frames_.size(); }
    int width() const { return w_; }
    int height() const { return h_; }

    /** Output size after rotation and crop. */
    void outputSize(const ProcessParams& p, int* ow, int* oh) const;

    /**
     * Runs the pipeline into RGBA8888 (Display-P3 primaries, sRGB transfer).
     * Frees the raw frames as soon as they are merged. Single use.
     */
    int process(const RawMeta& meta, const ProcessParams& p, uint8_t* out, int outStrideBytes, Stats* stats);

    // ---- stages, public for tests
    /** Robust align-and-merge. Returns normalised Bayer (black removed, /range) and the per-quad merge weight sum. */
    Plane merge(const RawMeta& meta, float strength, Plane* weightSum, Stats* stats);

private:
    int srcW_, srcH_, cropX_, cropY_, w_, h_, maxFrames_;
    std::vector<std::vector<uint16_t>> frames_;
};

// ---- render stages (lr_raw_render.cpp), exposed for tests
struct Rgb { Plane r, g, b; };

/** Lens shading + white balance on the merged Bayer, in place. Returns a highlight mask (half-res, 0..1). */
Plane applyShadingAndWb(Plane& bayer, const RawMeta& meta, int cropX, int cropY, int srcW, int srcH, float tempShift, float tintShift);
/** Edge-directed demosaic with colour-difference interpolation and false-colour suppression. */
Rgb demosaic(const Plane& bayer, int cfa);
/** Noise-model-driven luma/chroma denoise in white-balanced camera RGB. */
void denoise(Rgb& img, const Plane& weightSum, const RawMeta& meta, float strength);
/** Camera RGB → linear Display P3, with highlight reconstruction toward neutral. */
void toLinearP3(Rgb& img, const RawMeta& meta, const Plane& highlightMask);
/** Global exposure + two-exposure fusion. */
void toneMap(Rgb& img, float exposureGain, float hdrStrength, float keyTarget, float evComp, Stats* stats);
/** Oklab look, clarity, sharpening and gamut mapping; result stays linear P3 in img. */
void applyLook(Rgb& img, const LookParams& look, float sharpen, float noiseHint);
/** Linear P3 → 8-bit (sRGB transfer), rotated and cropped. */
void writeOutput(const Rgb& img, int rotation, int cropW, int cropH, uint8_t* out, int strideBytes);

void lookTable(int look, float* sat, float* vib, float* contrast, float* clarity, float* hueGains /*6*/, float* skinCap, float* skyDeepen, float* blackPoint);

}  // namespace lr
