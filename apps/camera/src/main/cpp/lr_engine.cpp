// ABSOLUTE LR — burst engine (LR Night / LR HDR).
//
// Pipeline, after the approach published for HDR+ (Hasinoff et al., SIGGRAPH Asia 2016),
// adapted to ISP-processed YUV frames, which is what an independent app can stream:
//   1. Pick the sharpest of the first frames as reference.
//   2. Align every frame to it: global translation (coarse-to-fine), then per-tile
//      refinement on 64x64 tiles; offsets are interpolated between tile centres.
//   3. Robust per-pixel merge: frames that disagree with the reference (motion,
//      misalignment) get a weight that falls off with the difference relative to the
//      measured noise level, so moving subjects don't ghost.
//   4. Adaptive sharpening (only where local contrast is above noise).
//   5. Local tone mapping: shadows are lifted from a low-frequency luminance map,
//      highlights pass through a soft shoulder. Chroma gets a light denoise.
//   6. YUV -> RGB into an ARGB_8888 Bitmap, rotated to the capture orientation.
//
// No AI and no invented detail: every output pixel is a weighted average of real
// sensor-derived samples plus tone curves.

#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

#define LOG_TAG "LrEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kTile = 64;

struct Frame {
    std::vector<uint8_t> y, u, v;   // planar; u/v at half resolution
};

struct Engine {
    int w = 0, h = 0, cw = 0, ch = 0;
    int maxFrames = 0;
    std::vector<Frame> frames;
};

struct Offset { int dx = 0, dy = 0; };

inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

// Box-downsample luma by `f` (integer factor) into floats.
std::vector<float> downsample(const uint8_t* src, int w, int h, int f, int& ow, int& oh) {
    ow = w / f; oh = h / f;
    std::vector<float> out((size_t) ow * oh);
    const float inv = 1.0f / (f * f);
    for (int y = 0; y < oh; ++y) {
        for (int x = 0; x < ow; ++x) {
            int s = 0;
            for (int j = 0; j < f; ++j) {
                const uint8_t* row = src + (size_t) (y * f + j) * w + x * f;
                for (int i = 0; i < f; ++i) s += row[i];
            }
            out[(size_t) y * ow + x] = s * inv;
        }
    }
    return out;
}

std::vector<float> downsampleF(const std::vector<float>& src, int w, int h, int f, int& ow, int& oh) {
    ow = w / f; oh = h / f;
    std::vector<float> out((size_t) ow * oh);
    const float inv = 1.0f / (f * f);
    for (int y = 0; y < oh; ++y)
        for (int x = 0; x < ow; ++x) {
            float s = 0;
            for (int j = 0; j < f; ++j)
                for (int i = 0; i < f; ++i) s += src[(size_t) (y * f + j) * w + x * f + i];
            out[(size_t) y * ow + x] = s * inv;
        }
    return out;
}

// Mean absolute difference between a block of `a` and `b` shifted by (dx, dy). Samples every `step`.
float blockSad(const float* a, const float* b, int w, int h, int x0, int y0, int bw, int bh, int dx, int dy, int step) {
    float s = 0; int n = 0;
    for (int y = y0; y < y0 + bh; y += step) {
        int yb = y + dy;
        if (y < 0 || y >= h || yb < 0 || yb >= h) continue;
        for (int x = x0; x < x0 + bw; x += step) {
            int xb = x + dx;
            if (x < 0 || x >= w || xb < 0 || xb >= w) continue;
            s += std::fabs(a[(size_t) y * w + x] - b[(size_t) yb * w + xb]);
            ++n;
        }
    }
    return n > 0 ? s / n : 1e9f;
}

float blockSad8(const uint8_t* a, const uint8_t* b, int w, int h, int x0, int y0, int bw, int bh, int dx, int dy, int step) {
    int s = 0; int n = 0;
    for (int y = y0; y < y0 + bh; y += step) {
        int yb = y + dy;
        if (y < 0 || y >= h || yb < 0 || yb >= h) continue;
        const uint8_t* ra = a + (size_t) y * w;
        const uint8_t* rb = b + (size_t) yb * w;
        for (int x = x0; x < x0 + bw; x += step) {
            int xb = x + dx;
            if (x < 0 || x >= w || xb < 0 || xb >= w) continue;
            s += std::abs((int) ra[x] - (int) rb[xb]);
            ++n;
        }
    }
    return n > 0 ? (float) s / n : 1e9f;
}

// Sharpness score: mean absolute gradient of a downsampled luma image.
float sharpness(const std::vector<float>& img, int w, int h) {
    double s = 0;
    for (int y = 1; y < h; ++y)
        for (int x = 1; x < w; ++x) {
            const float c = img[(size_t) y * w + x];
            s += std::fabs(c - img[(size_t) y * w + x - 1]) + std::fabs(c - img[(size_t) (y - 1) * w + x]);
        }
    return (float) (s / ((double) w * h));
}

// Noise sigma of 8-bit luma from the median absolute deviation of a high-pass residual.
float estimateNoise(const uint8_t* y, int w, int h) {
    std::vector<float> res;
    res.reserve(200000);
    for (int j = 2; j < h - 2; j += 7)
        for (int i = 2; i < w - 2; i += 7) {
            const uint8_t* p = y + (size_t) j * w + i;
            float avg = (p[-1] + p[1] + p[-w] + p[w]) * 0.25f;
            res.push_back(std::fabs(p[0] - avg));
        }
    if (res.empty()) return 2.0f;
    std::nth_element(res.begin(), res.begin() + res.size() / 2, res.end());
    // residual of a pixel minus mean of 4 neighbours has std = sigma*sqrt(1.25)
    return std::max(0.8f, 1.4826f * res[res.size() / 2] / 1.118f);
}

// Separable box blur (radius r) on a float image, in place, `passes` times (≈ gaussian).
void boxBlur(std::vector<float>& img, int w, int h, int r, int passes) {
    std::vector<float> tmp(img.size());
    for (int p = 0; p < passes; ++p) {
        for (int y = 0; y < h; ++y) {
            const float* src = &img[(size_t) y * w];
            float* dst = &tmp[(size_t) y * w];
            float acc = 0; int n = 0;
            for (int x = -r; x <= r; ++x) if (x >= 0 && x < w) { acc += src[x]; ++n; }
            for (int x = 0; x < w; ++x) {
                dst[x] = acc / n;
                int out = x - r, in = x + r + 1;
                if (out >= 0) { acc -= src[out]; --n; }
                if (in < w) { acc += src[in]; ++n; }
            }
        }
        for (int x = 0; x < w; ++x) {
            float acc = 0; int n = 0;
            for (int y = -r; y <= r; ++y) if (y >= 0 && y < h) { acc += tmp[(size_t) y * w + x]; ++n; }
            for (int y = 0; y < h; ++y) {
                img[(size_t) y * w + x] = acc / n;
                int out = y - r, in = y + r + 1;
                if (out >= 0) { acc -= tmp[(size_t) out * w + x]; --n; }
                if (in < h) { acc += tmp[(size_t) in * w + x]; ++n; }
            }
        }
    }
}

struct Params {
    float shadowLift;      // 0..1 strength of local shadow lift
    float maxGain;         // max local gain
    float shoulder;        // highlight compression (0 = none)
    float sharpen;         // unsharp amount
    float chromaDenoise;   // 0, 1 or 2 (box radius)
    float targetLuma;      // mid-tone target for the local gain (0..255)
};

int process(Engine& e, uint32_t* out, int outStride, int rotation, const Params& p, int* stats) {
    const int n = (int) e.frames.size();
    if (n == 0) return -1;
    const int w = e.w, h = e.h, cw = e.cw, ch = e.ch;

    // ---- 1. reference = sharpest of the first three frames (/4 luma)
    std::vector<std::vector<float>> small(n);
    int sw = 0, sh = 0;
    for (int i = 0; i < n; ++i) small[i] = downsample(e.frames[i].y.data(), w, h, 4, sw, sh);
    int ref = 0;
    float best = -1;
    for (int i = 0; i < std::min(n, 3); ++i) {
        float s = sharpness(small[i], sw, sh);
        if (s > best) { best = s; ref = i; }
    }
    if (ref != 0) { std::swap(e.frames[0], e.frames[ref]); std::swap(small[0], small[ref]); }

    const float sigma = estimateNoise(e.frames[0].y.data(), w, h);

    // ---- 2. alignment
    const int tilesX = (w + kTile - 1) / kTile, tilesY = (h + kTile - 1) / kTile;
    std::vector<std::vector<Offset>> offs(n, std::vector<Offset>((size_t) tilesX * tilesY));
    int tw = 0, th = 0;
    std::vector<float> tinyRef = downsampleF(small[0], sw, sh, 4, tw, th);  // /16
    for (int f = 1; f < n; ++f) {
        // global: /16 search ±6, refine at /4 ±3
        std::vector<float> tiny = downsampleF(small[f], sw, sh, 4, tw, th);
        int gx = 0, gy = 0; float bestSad = 1e9f;
        for (int dy = -6; dy <= 6; ++dy)
            for (int dx = -6; dx <= 6; ++dx) {
                float s = blockSad(tinyRef.data(), tiny.data(), tw, th, 6, 6, tw - 12, th - 12, dx, dy, 1);
                if (s < bestSad) { bestSad = s; gx = dx; gy = dy; }
            }
        int bx = gx * 4, by = gy * 4; bestSad = 1e9f;
        int cx = bx, cy = by;
        for (int dy = -3; dy <= 3; ++dy)
            for (int dx = -3; dx <= 3; ++dx) {
                float s = blockSad(small[0].data(), small[f].data(), sw, sh, 24, 24, sw - 48, sh - 48, cx + dx, cy + dy, 2);
                if (s < bestSad) { bestSad = s; bx = cx + dx; by = cy + dy; }
            }
        // per tile: ±2 at /4 (tile = 16x16 there), then ±1 at full resolution
        const uint8_t* ry = e.frames[0].y.data();
        const uint8_t* fy = e.frames[f].y.data();
        for (int ty = 0; ty < tilesY; ++ty)
            for (int tx = 0; tx < tilesX; ++tx) {
                int ox = bx, oy = by; float bs = 1e9f;
                for (int dy = -2; dy <= 2; ++dy)
                    for (int dx = -2; dx <= 2; ++dx) {
                        float s = blockSad(small[0].data(), small[f].data(), sw, sh, tx * 16, ty * 16, 16, 16, bx + dx, by + dy, 1);
                        if (s < bs) { bs = s; ox = bx + dx; oy = by + dy; }
                    }
                int fx = ox * 4, fyo = oy * 4, rx = fx, ryo = fyo; bs = 1e9f;
                for (int dy = -2; dy <= 2; ++dy)
                    for (int dx = -2; dx <= 2; ++dx) {
                        float s = blockSad8(ry, fy, w, h, tx * kTile, ty * kTile, kTile, kTile, fx + dx, fyo + dy, 2);
                        if (s < bs) { bs = s; rx = fx + dx; ryo = fyo + dy; }
                    }
                offs[f][(size_t) ty * tilesX + tx] = {rx, ryo};
            }
    }
    small.clear(); small.shrink_to_fit();

    // ---- 3. robust merge (row-wise; offsets interpolated between tile centres)
    std::vector<float> Y((size_t) w * h), U((size_t) cw * ch), V((size_t) cw * ch);
    const float k = 2.5f * sigma * 1.414f;   // difference of two noisy samples
    const float invK2 = 1.0f / (k * k);
    std::vector<float> uvW((size_t) cw * ch, 0.0f);
    std::fill(U.begin(), U.end(), 0.0f);
    std::fill(V.begin(), V.end(), 0.0f);
    std::vector<int> odx(n), ody(n);
    double totalW = 0; long samples = 0;
    for (int y = 0; y < h; ++y) {
        const float tyf = clampf((y - kTile * 0.5f) / kTile, 0.0f, (float) (tilesY - 1));
        const int ty0 = (int) tyf, ty1 = std::min(ty0 + 1, tilesY - 1);
        const float ay = tyf - ty0;
        const uint8_t* r0 = &e.frames[0].y[(size_t) y * w];
        for (int x = 0; x < w; ++x) {
            const float txf = clampf((x - kTile * 0.5f) / kTile, 0.0f, (float) (tilesX - 1));
            const int tx0 = (int) txf, tx1 = std::min(tx0 + 1, tilesX - 1);
            const float ax = txf - tx0;
            const float refV = r0[x];
            float acc = refV, wsum = 1.0f;
            const bool uvPix = ((x | y) & 1) == 0;
            const int cx = x >> 1, cy = y >> 1;
            float accU = 0, accV = 0, wUV = 0;
            if (uvPix) {
                accU = e.frames[0].u[(size_t) cy * cw + cx];
                accV = e.frames[0].v[(size_t) cy * cw + cx];
                wUV = 1.0f;
            }
            for (int f = 1; f < n; ++f) {
                const auto& o = offs[f];
                const Offset& a = o[(size_t) ty0 * tilesX + tx0];
                const Offset& b = o[(size_t) ty0 * tilesX + tx1];
                const Offset& c = o[(size_t) ty1 * tilesX + tx0];
                const Offset& d = o[(size_t) ty1 * tilesX + tx1];
                const float dxf = (a.dx * (1 - ax) + b.dx * ax) * (1 - ay) + (c.dx * (1 - ax) + d.dx * ax) * ay;
                const float dyf = (a.dy * (1 - ax) + b.dy * ax) * (1 - ay) + (c.dy * (1 - ax) + d.dy * ax) * ay;
                const int sx = x + (int) lrintf(dxf), sy = y + (int) lrintf(dyf);
                if (sx < 0 || sx >= w || sy < 0 || sy >= h) continue;
                const float v = e.frames[f].y[(size_t) sy * w + sx];
                const float diff = v - refV;
                const float wt = 1.0f / (1.0f + diff * diff * invK2);
                acc += wt * v; wsum += wt;
                totalW += wt; ++samples;
                if (uvPix) {
                    const int scx = std::min(std::max(sx >> 1, 0), cw - 1), scy = std::min(std::max(sy >> 1, 0), ch - 1);
                    accU += wt * e.frames[f].u[(size_t) scy * cw + scx];
                    accV += wt * e.frames[f].v[(size_t) scy * cw + scx];
                    wUV += wt;
                }
            }
            Y[(size_t) y * w + x] = acc / wsum;
            if (uvPix) {
                U[(size_t) cy * cw + cx] = accU / wUV - 128.0f;
                V[(size_t) cy * cw + cx] = accV / wUV - 128.0f;
            }
        }
    }
    const float meanWeight = samples > 0 ? (float) (totalW / samples) : 0.0f;
    e.frames.clear(); e.frames.shrink_to_fit();  // free ~200 MB before tone mapping

    // ---- 4. adaptive sharpening on luma
    if (p.sharpen > 0) {
        std::vector<float> blur = Y;
        boxBlur(blur, w, h, 1, 1);
        const float noise2 = (sigma * sigma) / std::max(1.0f, (float) n) * 4.0f;
        for (size_t i = 0; i < Y.size(); ++i) {
            const float detail = Y[i] - blur[i];
            const float g = clampf(detail * detail / (noise2 + 1e-3f), 0.0f, 1.0f);
            Y[i] = clampf(Y[i] + p.sharpen * g * detail, 0.0f, 255.0f);
        }
    }

    // ---- 5. local tone mapping
    int bw = 0, bh = 0;
    std::vector<float> base = downsampleF(Y, w, h, 8, bw, bh);
    boxBlur(base, bw, bh, std::max(2, bw / 80), 3);
    if (p.chromaDenoise > 0) {
        boxBlur(U, cw, ch, (int) p.chromaDenoise, 1);
        boxBlur(V, cw, ch, (int) p.chromaDenoise, 1);
    }
    const float shoulderK = std::max(0.001f, p.shoulder);
    const float shoulderNorm = 1.0f / (1.0f - std::exp(-shoulderK));

    // output dims after rotation
    const int ow = (rotation == 90 || rotation == 270) ? h : w;
    const int ohgt = (rotation == 90 || rotation == 270) ? w : h;
    (void) ohgt;
    double lumSum = 0;
    for (int y = 0; y < h; ++y) {
        const float byf = clampf((y + 0.5f) / 8.0f - 0.5f, 0.0f, (float) (bh - 1));
        const int by0 = (int) byf, by1 = std::min(by0 + 1, bh - 1);
        const float fyb = byf - by0;
        for (int x = 0; x < w; ++x) {
            const float bxf = clampf((x + 0.5f) / 8.0f - 0.5f, 0.0f, (float) (bw - 1));
            const int bx0 = (int) bxf, bx1 = std::min(bx0 + 1, bw - 1);
            const float fxb = bxf - bx0;
            const float b = (base[(size_t) by0 * bw + bx0] * (1 - fxb) + base[(size_t) by0 * bw + bx1] * fxb) * (1 - fyb)
                          + (base[(size_t) by1 * bw + bx0] * (1 - fxb) + base[(size_t) by1 * bw + bx1] * fxb) * fyb;
            float gain = std::pow((p.targetLuma + 4.0f) / (b + 4.0f), p.shadowLift);
            gain = clampf(gain, 1.0f, p.maxGain);
            float yl = Y[(size_t) y * w + x] * gain / 255.0f;
            if (p.shoulder > 0) yl = (1.0f - std::exp(-yl * shoulderK)) * shoulderNorm;
            const float yo = clampf(yl * 255.0f, 0.0f, 255.0f);
            const float cgain = std::pow(gain, 0.75f);
            const float uu = U[(size_t) (y >> 1) * cw + (x >> 1)] * cgain;
            const float vv = V[(size_t) (y >> 1) * cw + (x >> 1)] * cgain;
            const int R = (int) clampf(yo + 1.402f * vv, 0.0f, 255.0f);
            const int G = (int) clampf(yo - 0.344136f * uu - 0.714136f * vv, 0.0f, 255.0f);
            const int B = (int) clampf(yo + 1.772f * uu, 0.0f, 255.0f);
            lumSum += yo;
            int dx, dy;
            switch (rotation) {
                case 90: dx = h - 1 - y; dy = x; break;
                case 180: dx = w - 1 - x; dy = h - 1 - y; break;
                case 270: dx = y; dy = w - 1 - x; break;
                default: dx = x; dy = y; break;
            }
            // ANDROID_BITMAP_FORMAT_RGBA_8888 is R,G,B,A in memory (little-endian ABGR word)
            out[(size_t) dy * outStride + dx] = 0xFF000000u | ((uint32_t) B << 16) | ((uint32_t) G << 8) | (uint32_t) R;
        }
    }
    (void) ow;
    if (stats) {
        stats[0] = n;
        stats[1] = (int) lrintf(sigma * 100);
        stats[2] = (int) lrintf(meanWeight * 1000);
        stats[3] = (int) (lumSum / ((double) w * h));
    }
    LOGI("merged %d frames, sigma %.2f, mean weight %.3f", n, sigma, meanWeight);
    return 0;
}

void copyPlane(const uint8_t* src, int srcRowStride, int srcPixelStride,
               uint8_t* dst, int dstRowStride, int dstPixelStride, int width, int height) {
    for (int y = 0; y < height; ++y) {
        const uint8_t* s = src + (size_t) y * srcRowStride;
        uint8_t* d = dst + (size_t) y * dstRowStride;
        if (srcPixelStride == 1 && dstPixelStride == 1) {
            std::memcpy(d, s, (size_t) width);
        } else {
            for (int x = 0; x < width; ++x) d[(size_t) x * dstPixelStride] = s[(size_t) x * srcPixelStride];
        }
    }
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_dev_absolutelr_camera_engine_NativeEngine_nativeCreate(JNIEnv*, jclass, jint w, jint h, jint maxFrames) {
    auto* e = new Engine();
    e->w = w & ~1; e->h = h & ~1; e->cw = e->w / 2; e->ch = e->h / 2;
    e->maxFrames = maxFrames;
    e->frames.reserve((size_t) maxFrames);
    return reinterpret_cast<jlong>(e);
}

JNIEXPORT jint JNICALL
Java_dev_absolutelr_camera_engine_NativeEngine_nativeAddFrame(JNIEnv* env, jclass, jlong handle,
        jobject yBuf, jint yRowStride, jobject uBuf, jobject vBuf, jint uvRowStride, jint uvPixelStride) {
    auto* e = reinterpret_cast<Engine*>(handle);
    if (!e || (int) e->frames.size() >= e->maxFrames) return -1;
    auto* y = static_cast<uint8_t*>(env->GetDirectBufferAddress(yBuf));
    auto* u = static_cast<uint8_t*>(env->GetDirectBufferAddress(uBuf));
    auto* v = static_cast<uint8_t*>(env->GetDirectBufferAddress(vBuf));
    if (!y || !u || !v) return -2;
    Frame f;
    f.y.resize((size_t) e->w * e->h);
    f.u.resize((size_t) e->cw * e->ch);
    f.v.resize((size_t) e->cw * e->ch);
    copyPlane(y, yRowStride, 1, f.y.data(), e->w, 1, e->w, e->h);
    copyPlane(u, uvRowStride, uvPixelStride, f.u.data(), e->cw, 1, e->cw, e->ch);
    copyPlane(v, uvRowStride, uvPixelStride, f.v.data(), e->cw, 1, e->cw, e->ch);
    e->frames.push_back(std::move(f));
    return (jint) e->frames.size();
}

JNIEXPORT jint JNICALL
Java_dev_absolutelr_camera_engine_NativeEngine_nativeProcess(JNIEnv* env, jclass, jlong handle, jobject bitmap,
        jint rotation, jfloat shadowLift, jfloat maxGain, jfloat shoulder, jfloat sharpen, jfloat chromaDenoise,
        jfloat targetLuma, jintArray statsOut) {
    auto* e = reinterpret_cast<Engine*>(handle);
    if (!e) return -1;
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return -3;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return -4;
    const bool rotated = rotation == 90 || rotation == 270;
    if ((int) info.width != (rotated ? e->h : e->w) || (int) info.height != (rotated ? e->w : e->h)) return -5;
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return -6;
    Params p{shadowLift, maxGain, shoulder, sharpen, chromaDenoise, targetLuma};
    int stats[4] = {0, 0, 0, 0};
    int r = process(*e, static_cast<uint32_t*>(pixels), (int) (info.stride / 4), rotation, p, stats);
    AndroidBitmap_unlockPixels(env, bitmap);
    if (statsOut && env->GetArrayLength(statsOut) >= 4) env->SetIntArrayRegion(statsOut, 0, 4, stats);
    return r;
}

JNIEXPORT void JNICALL
Java_dev_absolutelr_camera_engine_NativeEngine_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Engine*>(handle);
}

// Live Photos: copy an analysis YUV frame into a MediaCodec input Image, plane by plane.
JNIEXPORT void JNICALL
Java_dev_absolutelr_camera_engine_NativeEngine_nativeCopyPlane(JNIEnv* env, jclass,
        jobject src, jint srcRowStride, jint srcPixelStride,
        jobject dst, jint dstRowStride, jint dstPixelStride, jint width, jint height) {
    auto* s = static_cast<uint8_t*>(env->GetDirectBufferAddress(src));
    auto* d = static_cast<uint8_t*>(env->GetDirectBufferAddress(dst));
    if (!s || !d) return;
    const jlong srcCap = env->GetDirectBufferCapacity(src);
    const jlong dstCap = env->GetDirectBufferCapacity(dst);
    // Guard against reading/writing past the end on the last row (strides may exceed the buffer).
    const jlong srcNeed = (jlong) (height - 1) * srcRowStride + (jlong) (width - 1) * srcPixelStride + 1;
    const jlong dstNeed = (jlong) (height - 1) * dstRowStride + (jlong) (width - 1) * dstPixelStride + 1;
    if (srcNeed > srcCap || dstNeed > dstCap) return;
    copyPlane(s, srcRowStride, srcPixelStride, d, dstRowStride, dstPixelStride, width, height);
}

}  // extern "C"
