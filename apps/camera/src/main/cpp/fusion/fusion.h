// ABSOLUTE LR — LR Fusion 2, the RAW engine.
//
// Bayer burst (frames may have different exposures) →
//   hot and dead pixels                      defects.cpp
//   sub-pixel alignment                      align.cpp
//   check of declared noise and exposure     noise.cpp
//   half-resolution robust merge             merge.cpp   (guide, ghost masks, instant preview, scene analysis)
//   full-resolution kernel merge             merge.cpp   (every raw sample lands where the scene really was)
//   noise-aware denoise, deconvolution       detail.cpp
//   exposure, local tone mapping             tone.cpp
//   colour, region-aware look                color.cpp
//   streaming JPEG / Ultra HDR               jpeg.cpp
//
// Everything after the half-resolution pass runs in independent tiles: memory stays flat whatever
// the output size, and progress is the real fraction of finished tiles.
//
// Nothing here generates detail. With scale = 2 the extra pixels come from the sub-pixel movement
// between frames (multi-frame super-resolution), not from interpolation of a single frame.
//
// Platform independent (no JNI): the same code is measured on the host (tools/fusion-lab).
#pragma once

#include <algorithm>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <functional>
#include <memory>
#include <string>
#include <vector>

namespace lrf {

// ------------------------------------------------------------------ data

struct Plane {
    int w = 0, h = 0;
    std::vector<float> d;
    Plane() = default;
    Plane(int w_, int h_, float v = 0.f) : w(w_), h(h_), d((size_t) w_ * h_, v) {}
    void resize(int w_, int h_) { w = w_; h = h_; if (d.size() < (size_t) w_ * h_) d.resize((size_t) w_ * h_); }
    float* row(int y) { return d.data() + (size_t) y * w; }
    const float* row(int y) const { return d.data() + (size_t) y * w; }
    bool empty() const { return w == 0 || h == 0; }
};

/** 8-bit plane for ghost masks and region maps. */
struct Plane8 {
    int w = 0, h = 0;
    std::vector<uint8_t> d;
    Plane8() = default;
    Plane8(int w_, int h_, uint8_t v = 0) : w(w_), h(h_), d((size_t) w_ * h_, v) {}
    uint8_t* row(int y) { return d.data() + (size_t) y * w; }
    const uint8_t* row(int y) const { return d.data() + (size_t) y * w; }
};

struct Rgb { Plane r, g, b; };

struct FrameMeta {
    float ev = 1.f;             // exposure (time × ISO) relative to the nominal exposure of the burst
    float noiseS = 2e-4f;       // sensor noise at this frame's ISO: var = S·x + O, x in [0,1]
    float noiseO = 1e-6f;
    bool refCandidate = true;   // may be chosen as the reference (close to the shutter press)
};

struct SensorMeta {
    int cfa = 0;                             // 0 RGGB, 1 GRBG, 2 GBRG, 3 BGGR (Camera2 order)
    float black[4] = {64, 64, 64, 64};       // per CFA position (y&1)*2 + (x&1)
    float white = 1023;
    float wb[4] = {2, 1, 1, 1.6f};           // R, G_even, G_odd, B
    float ccm[9] = {1, 0, 0, 0, 1, 0, 0, 0, 1};  // white-balanced camera RGB → linear sRGB
    int lscW = 0, lscH = 0;
    std::vector<float> lsc;                  // lscW·lscH·4 gains, interleaved R, Ge, Go, B, over the full array
};

/** kPhoto: the rendering of LR (see Film in colorspace.h). kNeutral: the scene as it is, for the tests of fidelity. */
enum Look : int { kPhoto = 0, kNeutral = 4 };

struct Params {
    int scale = 1;              // 1, or 2 = multi-frame super-resolution
    int rotation = 0;           // clockwise degrees applied to the picture
    int cropW = 0, cropH = 0;   // centred crop of the rotated output (0 = none)
    bool mirror = false;        // flip left-right (selfies)
    // exposure
    float exposureGain = 1.f;   // brings the nominal exposure to the brightness auto-exposure wanted
    float keyTarget = 0.18f;    // fallback target for the scene key (log-average); 0 = no automatic exposure
    float previewKey = 0.f;     // log-average luminance measured on the viewfinder (0 = unknown): the photo matches it
    float evComp = 0.f;
    float hdr = 0.6f;           // 0..1 how much deep shadows may be opened where the scene does not fit
    float light = 99.f;         // light of the scene, EV at ISO 100 (99 = unknown, taken for daylight): the night stays night, but not black
    float faceLight = 0.f;      // stops at most that a face darker than it should is lifted, only there (selfies against the light)
    // detail
    float denoise = 1.f;        // multiplier of the noise-model strength
    float sharpen = 1.f;        // multiplier of the deconvolution
    float clarity = 0.f;        // extra local contrast on top of the look
    float ghost = 1.f;          // >1 rejects moving areas more strictly
    // look
    int look = kPhoto;
    float saturation = 0, contrast = 0, temperature = 0, tint = 0;  // by hand, −1..1
    bool regions = true;        // sky / foliage / skin aware processing
    // output
    int jpegQuality = 96;
    bool chroma444 = true;
    bool ultraHdr = true;       // append a gain map
    bool wide = false;          // write Display P3. Off: sRGB, which looks the same in apps that ignore colour profiles (chats, webs)
    int threads = 0;            // 0 = all cores
    int tile = 256;             // raw pixels per tile side (the picture must not depend on it: see fusion_test)
};

struct Stats {
    int frames = 0, used = 0, reference = 0;
    float mergeWeight = 0;      // mean number of frames that contributed (reference included)
    float ghostPct = 0;         // % of the picture where alternates were rejected
    float noiseRaw = 0, noiseMerged = 0;  // σ at mid-grey, in 1/1000 of full scale
    float noiseCheck = 1;       // measured ÷ declared sensor noise (variance)
    float flicker = 0;          // bands of artificial light that were corrected (relative σ)
    int defects = 0;            // hot or dead pixels of the sensor that were repaired
    float soft = 0;             // frames' worth left out for being blurred (shake, focus)
    float black = 0;            // correction of the declared black level, raw units (the largest of the four)
    float aeGain = 1, sceneKey = 0, finalKey = 0, clippedPct = 0, highlightStops = 0;
    float skyPct = 0, foliagePct = 0, skinPct = 0, detailPct = 0, motionPx = 0;
    bool neural = false;        // the learned denoiser processed the picture
    float hdrBoostStops = 0;
    float faceStops = 0;        // light added to the faces
    int msAlign = 0, msGuide = 0, msAnalyse = 0, msTiles = 0, msNeural = 0, msTotal = 0;
    int outW = 0, outH = 0;
    size_t peakBytes = 0;       // engine working set estimate, raw frames included
};

/** Called with the finished fraction (0..1). Return false to cancel. */
using Progress = std::function<bool(float)>;

/** Receives the compressed file. Return false on error. */
using Sink = std::function<bool(const uint8_t*, size_t)>;

/** Optional learned denoiser for the merged picture (see neural/). Replaces the classic detail stage on 1× output. */
struct NeuralDenoiser {
    virtual ~NeuralDenoiser() = default;
    /** rgb: interleaved linear RGB tile, sigma: per-pixel noise σ of the green channel, wbR/wbB: white-balance gains
     *  (they tell how much noisier red and blue are). In place. */
    virtual bool run(float* rgb, const float* sigma, int w, int h, float wbR, float wbB) = 0;
};

// ------------------------------------------------------------------ burst

class Burst {
public:
    /** Frames are cropped to [cropX, cropY, w, h] of a srcW×srcH sensor image (offsets even). */
    Burst(int srcW, int srcH, int cropX, int cropY, int w, int h);

    /** Copies one RAW16 frame. Returns the frame count or a negative error. */
    int add16(const uint16_t* data, int rowStrideBytes, size_t capacityBytes, const FrameMeta& m);
    /** Copies one MIPI RAW10 frame. */
    int add10(const uint8_t* data, int rowStrideBytes, size_t capacityBytes, const FrameMeta& m);

    int count() const { return (int) frames.size(); }
    size_t bytes() const { return frames.size() * (size_t) w * h * 2; }

    int srcW, srcH, cropX, cropY, w, h;
    struct Frame {
        std::vector<uint16_t> px;
        FrameMeta m;
        std::vector<float> rows;    // correction of the exposure every rowStep rows, see matchExposure (empty = none)
        float rowStep = 128;
        float gain(int y) const {
            if (rows.empty()) return 1.f;
            const float u = std::min(std::max(((float) y + 0.5f) / rowStep - 0.5f, 0.f), (float) (rows.size() - 1));
            const size_t i = std::min((size_t) u, rows.size() - 1), j = std::min(i + 1, rows.size() - 1);
            return rows[i] + (rows[j] - rows[i]) * (u - (float) i);
        }
    };
    std::vector<Frame> frames;

    /** The same rectangle of every frame as a burst of its own (it remembers its place on the sensor). nullptr if it does not fit. */
    std::unique_ptr<Burst> window(int x, int y, int cw, int ch) const;

    /** Crash-safe copy: 10 bits per sample when the data fits, with a checksum per frame. Returns false on I/O error. */
    bool save(int fd) const;
    /** Reads what save() wrote; frames that arrive incomplete are dropped. nullptr if nothing usable. */
    static std::unique_ptr<Burst> load(int fd);
};

// ------------------------------------------------------------------ stages (exposed for tests)

/** Per-tile motion of one frame relative to the reference, in raw pixels, at tile centres. */
struct Flow {
    int nx = 0, ny = 0, step = 32;
    std::vector<float> dx, dy;
    float medianX = 0, medianY = 0;
    bool usable = true;
    void at(float x, float y, float* fx, float* fy) const;  // bilinear
};

/** Repairs hot and dead pixels in every frame. Returns how many places of the sensor there were. */
int fixDefects(Burst& b, const SensorMeta& s);

int pickReference(const Burst& b, const SensorMeta& s);
/** Aligns every frame to frames[ref]. flows[ref] is zero. */
std::vector<Flow> alignBurst(const Burst& b, const SensorMeta& s, int ref);

/** Noise of the frames ÷ noise that the camera declares for them. 1 = as declared (or not enough to tell). */
struct NoiseCheck {
    float shot = 1, read = 1;   // corrections for noiseS and noiseO
    float measured = 1;         // raw reading, for the diagnostics
    int blocks = 0;
};
NoiseCheck checkNoise(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref);

/** Error of the declared black level at each place of the colour filter and its σ, in raw units. e = 1e9: no way to tell. */
struct Zeros {
    double d[4] = {0, 0, 0, 0}, e[4] = {1e9, 1e9, 1e9, 1e9};
};
/**
 * Measures the zero of the sensor on the burst itself, if it has a frame of the same gain and clearly shorter. It needs no
 * alignment; with [flows] it compares each piece in its place, which helps when the hand moved a lot.
 */
Zeros findZero(const Burst& b, const SensorMeta& s, int ref, const std::vector<Flow>* flows);
/** Leaves in [s] the declared black level corrected by [z], as far as it is sure. Returns the largest correction of the four. */
float applyZero(const Zeros& z, const SensorMeta& declared, SensorMeta* s);

/**
 * Brings every frame to the same exposure, measured on the frames themselves: gain steps are not exactly what the metadata
 * says, and lamps flicker while the rows of the sensor are read (dark bands, different in each frame). With several
 * frames the bands of the reference are removed too. Returns the size of the flicker (relative σ over the rows).
 */
float matchExposure(Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref);

/** What the frames say about the fine contrast of the scene, in cells of 32 raw px (quality.cpp). */
struct Quality {
    std::vector<Plane> worth;   // per frame, 0..1: how much contrast it kept against the best one. Empty with a single frame
    Plane texture;              // how sure it is that there is real texture above the noise that is left after merging, 0..1
    float soft = 0;             // how many frames' worth was left out because it was blurred
};
Quality frameQuality(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref);
void qualityRow(const Plane& q, int y, int gw, float* out);

/** Half-resolution merge: linear, white-balanced, shading-corrected camera RGB, one value per CFA quad. */
struct Guide {
    Rgb rgb;                    // may exceed 1 where shorter exposures recovered highlights
    Plane weight;               // effective number of merged frames per quad
    Plane8 clipped[3];          // red, green, blue: 255 = every frame was saturated here; in between, near that limit
    std::vector<Plane8> mask;   // per frame: 255 = consistent with the reference, 0 = moved
    Plane kA, kB, kC;           // merge-kernel precision matrix per quad (raw-pixel units)
    Plane texture;              // see Quality
    float maxLevel = 1.f;       // highest representable level (short exposures raise it)
};
/** flat: σ (raw px) of the merge kernel where there is no texture. The learned denoiser prefers a tighter one. */
Guide buildGuide(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref, float ghost, Stats* st, float flat = 0.90f);

/** Merged tile in linear white-balanced camera RGB plus the noise σ of its green channel. */
struct Tile {
    int x = 0, y = 0;           // raw-pixel position of the tile's first sample
    int w = 0, h = 0, scale = 1;
    Plane r, g, b, sigma;
    // Difference between the two halves of the burst (green, red − green, blue − green), scaled to have the noise of the merged tile:
    // noise as it really is here, with its grain, and nothing of the scene. Colours are always one value per raw pixel.
    bool halves = false;
    Plane dg, d0, d1;
    float noiseR = 2, noiseB = 2;   // variance of those colour differences against that of green, for a single frame
};
class TileMerger;               // per-thread scratch
std::unique_ptr<TileMerger, void (*)(TileMerger*)> makeMerger();
void mergeTile(TileMerger& m, const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, const Guide& g, int ref, Tile* t);

/** Region maps at 1/8 of the raw size, 0..1. */
struct Regions { Plane sky, foliage, skin; };

/** Exposure and local tone mapping, solved on the guide and applied per pixel as gain = exp2(a·log2Y + b). */
struct ToneMap {
    float gain = 1.f;           // global linear gain
    Plane a, b;                 // edge-aware log-gain coefficients at 1/8 raw
    Plane base;                 // local log-luminance base for clarity
    float white = 1.f;          // scene level that maps to SDR white before the shoulder
    float hdrStops = 0.f;       // headroom stored in the gain map
};
/**
 * Linear P3 scene at 1/8 raw size, averaged from the guide (highlights above 1 included). burnt: how much each point is
 * beyond the limit of the sensor in its three colours, in every frame.
 */
Rgb lowScene(const Guide& g, const SensorMeta& s, const Params& p, Plane* burnt);
/**
 * What can be said of a colour (balanced camera RGB) when some of its channels passed the limit of the sensor in every
 * frame; or, og, ob: how surely each one did, 0..1. The channels that were seen are data and do not change: a red flower
 * with its red burnt is still red, not a white hole. One that was not seen is at least its limit, and at least what a pale
 * light would have between the other two: a bright cloud whose green burnt first does not turn magenta. With the three
 * burnt only the brightness is known, and it goes neutral. Returns how much that is the case.
 */
inline float recoverColour(float or_, float og, float ob, float* r, float* g, float* b) {
    const float R = *r, G = *g, B = *b;
    *r = R + or_ * std::max(0.f, 0.5f * (G + B) - R);
    *g = G + og * std::max(0.f, 0.5f * (R + B) - G);
    *b = B + ob * std::max(0.f, 0.5f * (R + G) - B);
    const float all = or_ * og * ob;
    if (all > 0.f) {
        const float m = std::max(*r, std::max(*g, *b));
        *r += (m - *r) * all; *g += (m - *g) * all; *b += (m - *b) * all;
    }
    return all;
}
/**
 * Where every frame was saturated, all that is known is "at least this bright". The picture shows it white, as the
 * viewfinder does, and not with the grey that the exposure of the scene would give to the limit of the sensor.
 */
inline void burntToWhite(float burnt, float* r, float* g, float* b) {
    const float m = std::max(*r, std::max(*g, *b));
    if (burnt <= 0.f || m >= 1.f) return;
    const float f = 1.f + (1.f / std::max(m, 1e-3f) - 1.f) * burnt;
    *r *= f; *g *= f; *b *= f;
}
Regions findRegions(const Guide& g, const Rgb& low, const FrameMeta& ref, int rotation, const int* faces, int faceCount, Stats* st);

/** Colour rendering baked into a 3-D table: tone-mapped linear P3 → display-encoded sRGB (or P3, see Params::wide). */
class LookLut {
public:
    explicit LookLut(const Params& p);
    void apply(const float* r, const float* g, const float* b, const float* sat, float* out3, int n) const;
private:
    static constexpr int N = 33;
    std::vector<float> t_;
};

/**
 * A face against the light: brings it up to [most] stops towards the brightness of a well exposed one, only where there is skin and
 * softly around it. The rest of the picture does not change. Returns what was lifted.
 */
float lightFaces(const Rgb& low, const Regions& reg, float most, ToneMap* t);
ToneMap solveTone(const Guide& g, const Rgb& low, const Plane& burnt, const FrameMeta& ref, const Params& p, const LookLut& lut, const int* faces, int faceCount, Stats* st);

/** How the noise of a photo is: its share in each of 16 bands of frequency and its size against the model, for brightness and two colours. */
struct NoiseShape { bool known = false; float band[3][16] = {}; float size[3] = {1, 1, 1}; };
NoiseShape measureNoise(const std::vector<Tile>& tiles);
/** Correction of the colour differences at a quarter of the raw size: blots wider than the blocks of the tiles. */
struct WideColour { Plane d0, d1; };
WideColour wideColour(const Guide& g, const FrameMeta& ref, float strength);
/** noise: that of the photo, or null to measure it on the tile itself. */
void denoiseTile(Tile& t, float strength, const NoiseShape* noise, const WideColour* wide = nullptr);
void deconvolveTile(Tile& t, const float* lumW, float amount, std::vector<Plane>& scratch);

// ------------------------------------------------------------------ the phone's own photo

/** A photo of the same scene developed by the phone: RGBA, 8 bits, Display P3, upright like ours. Any size. */
struct PhonePicture { const uint8_t* px = nullptr; int w = 0, h = 0; size_t stride = 0; };
/** Noise that our photo can have, by what is known of the sensor: a scene without smooth places cannot tell it by itself. */
struct BlendNoise {
    float sigma = 1.f;          // of the merged picture at mid-grey (0.18), linear, 1/1000 of full scale (Stats::noiseMerged)
    float gain = 1.f;           // from that linear scale to the finished picture
};
struct BlendStats {
    bool used = false;          // false: it did not match and our photo was left as it was
    float match = 0;            // likeness of the two once aligned, 0..1
    float share = 0;            // how much of the detail finally came from the phone's photo, 0..1
    float shiftPx = 0;          // how far apart they were
    float gain[3] = {1, 1, 1};  // contrast of theirs against ours, from the finest detail to the coarsest
};
/** Improves [rgb] (interleaved, 16 bits, display-encoded P3) with what the phone's photo confirms. See blend.cpp. */
BlendStats blendWithPhone(uint16_t* rgb, int w, int h, const PhonePicture& phone, const BlendNoise& noise);

/** Likeness (0..1) of the detail beyond one frame's resolution between two halves of the burst: evidence that ×2 is worth it. */
float superEvidence(const Burst& b, const SensorMeta& s);

// ------------------------------------------------------------------ whole pipeline

/** Size of the picture after scale, rotation and crop. */
void outputSize(const Burst& b, const Params& p, int* w, int* h);

struct Preview { int w = 0, h = 0; std::vector<uint8_t> rgba; };

/**
 * Develops the burst into a JPEG (Display P3, optional Ultra HDR gain map).
 * faces: x0,y0,x1,y1 per face in raw pixels of the (cropped) frame.
 * preview (optional) receives a small rendering as soon as the scene is analysed.
 * The burst is only read, so a failed attempt can be repeated. Returns 0, or a negative error (−100 = cancelled).
 */
struct FileMeta {
    std::vector<uint8_t> exif;  // TIFF block built by the app
    std::string xmp;            // extra attributes for the primary image (processing history)
};
int develop(Burst& b, const SensorMeta& s, const Params& p, const std::vector<int>& faces, const FileMeta& file, const Sink& sink,
            const Progress& progress, const std::function<void(const Preview&)>& preview, NeuralDenoiser* neural, Stats* st, const PhonePicture* phone = nullptr, BlendStats* blend = nullptr);

/** Same pipeline into interleaved 8-bit RGB (tests, comparisons). */
int developToRgb(Burst& b, const SensorMeta& s, const Params& p, const std::vector<int>& faces, std::vector<uint8_t>* rgb, Stats* st,
                 NeuralDenoiser* neural = nullptr);

}  // namespace lrf
