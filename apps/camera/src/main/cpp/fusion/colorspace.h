// Colour spaces: camera RGB → linear Display P3 → Oklab, and the sRGB transfer curve.
#pragma once

#include "fusion.h"
#include "pool.h"

#include <cmath>

namespace lrf {

constexpr float kSrgbToP3[9] = {0.8224621f, 0.1775380f, 0.f, 0.0331941f, 0.9668058f, 0.f, 0.0170827f, 0.0723974f, 0.9105199f};
constexpr float kP3Lum[3] = {0.2289746f, 0.6917385f, 0.0792869f};
constexpr float kP3ToXyz[9] = {0.4865709f, 0.2656677f, 0.1982173f, 0.2289746f, 0.6917385f, 0.0792869f, 0.f, 0.0451134f, 1.0439444f};

inline void mul33(const float* a, const float* b, float* o) {
    for (int i = 0; i < 3; ++i)
        for (int j = 0; j < 3; ++j) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
}

inline void inv33(const float* m, float* o) {
    const double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
    const double k = 1.0 / (a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g));
    o[0] = (float) ((e * i - f * h) * k); o[1] = (float) ((c * h - b * i) * k); o[2] = (float) ((b * f - c * e) * k);
    o[3] = (float) ((f * g - d * i) * k); o[4] = (float) ((a * i - c * g) * k); o[5] = (float) ((c * d - a * f) * k);
    o[6] = (float) ((d * h - e * g) * k); o[7] = (float) ((b * g - a * h) * k); o[8] = (float) ((a * e - b * d) * k);
}

/** White-balanced camera RGB → linear Display P3 for this capture. */
inline void cameraToP3(const SensorMeta& s, float* m) { mul33(kSrgbToP3, s.ccm, m); }

/** The same, including the temperature / tint chosen by hand. */
inline void renderMatrix(const SensorMeta& s, const Params& p, float* m) {
    cameraToP3(s, m);
    if (p.temperature == 0.f && p.tint == 0.f) return;
    const float t = std::exp2(0.35f * p.temperature), q = std::exp2(-0.2f * p.tint);
    for (int i = 0; i < 3; ++i) { m[i * 3] *= t; m[i * 3 + 1] *= q; m[i * 3 + 2] /= t; }
}

inline float encodeSrgb(float v) { return v <= 0.0031308f ? 12.92f * v : 1.055f * std::pow(v, 1.f / 2.4f) - 0.055f; }
inline float decodeSrgb(float v) { return v <= 0.04045f ? v / 12.92f : std::pow((v + 0.055f) / 1.055f, 2.4f); }

/**
 * Brightness used by tone mapping. Luminance alone lets a saturated red or blue run past the display (petals and
 * neon signs turn into flat pink); looking at the strongest channel too keeps their colour and texture.
 */
inline float toneNorm(float r, float g, float b) {
    const float y = kP3Lum[0] * r + kP3Lum[1] * g + kP3Lum[2] * b, m = 0.62f * std::max(r, std::max(g, b));
    return std::max(y, m);
}

struct Oklab {
    float p3ToLms[9], lmsToP3[9], m2[9], m2inv[9];
    Oklab() {
        const float m1[9] = {0.8189330101f, 0.3618667424f, -0.1288597137f, 0.0329845436f, 0.9293118715f, 0.0361456387f, 0.0482003018f, 0.2643662691f, 0.6338517070f};
        const float q[9] = {0.2104542553f, 0.7936177850f, -0.0040720468f, 1.9779984951f, -2.4285922050f, 0.4505937099f, 0.0259040371f, 0.7827717662f, -0.8086757660f};
        mul33(m1, kP3ToXyz, p3ToLms);
        inv33(p3ToLms, lmsToP3);
        for (int i = 0; i < 9; ++i) m2[i] = q[i];
        inv33(m2, m2inv);
    }
    void from(const float* rgb, float* lab) const {
        float t[3];
        for (int i = 0; i < 3; ++i) t[i] = std::cbrt(std::max(0.f, p3ToLms[i * 3] * rgb[0] + p3ToLms[i * 3 + 1] * rgb[1] + p3ToLms[i * 3 + 2] * rgb[2]));
        for (int i = 0; i < 3; ++i) lab[i] = m2[i * 3] * t[0] + m2[i * 3 + 1] * t[1] + m2[i * 3 + 2] * t[2];
    }
    void to(const float* lab, float* rgb) const {
        float t[3];
        for (int i = 0; i < 3; ++i) { const float v = m2inv[i * 3] * lab[0] + m2inv[i * 3 + 1] * lab[1] + m2inv[i * 3 + 2] * lab[2]; t[i] = v * v * v; }
        for (int i = 0; i < 3; ++i) rgb[i] = lmsToP3[i * 3] * t[0] + lmsToP3[i * 3 + 1] * t[1] + lmsToP3[i * 3 + 2] * t[2];
    }
};
inline const Oklab& oklab() { static const Oklab o; return o; }

/** cos^n lobe around a hue (degrees) for a chroma vector. */
inline float hueLobe(float a, float b, float C, float deg, int n) {
    if (C < 1e-5f) return 0.f;
    const float h = deg * 0.01745329252f, c = (a * std::cos(h) + b * std::sin(h)) / C;
    if (c <= 0) return 0.f;
    float r = 1.f;
    for (int i = 0; i < n; ++i) r *= c;
    return r;
}

/**
 * From light to photograph. A screen in a room is hundreds of times dimmer than the scene, and the eye asks for more contrast and more
 * colour to see the same: a straight copy looks grey. How much more is not a matter of taste that can be guessed: this curve was
 * learnt from RAW files of twenty real cameras of seven makers and the JPEG that each camera made of the same shot. A single curve
 * explains them all with an error of 1.5 % of the screen (tools/fusion-lab/learn_look.py, docs/PHOTON.md).
 */
struct Film {
    static constexpr float n = 1.4937f, s = 0.33655f, c = 1.1059f;
    static float at(float y) { const float u = std::pow(std::max(y, 0.f), n); return std::min(c * u / (u + s), 1.f); }
    static float back(float t) { t = clampf(t, 0.f, 0.999f); return std::pow(s * t / (c - t), 1.f / n); }
    static constexpr float white = 1.8f;   // light that already shows as white (98 %)
};
constexpr float kP3ToSrgb[9] = {1.2249402f, -0.2249402f, 0.f, -0.0420569f, 1.0420569f, 0.f, -0.0196376f, -0.0786361f, 1.0982736f};
constexpr float kSrgbLum[3] = {0.2126390f, 0.7151687f, 0.0721923f};

/** Fast log2 / exp2, relative error below 0.1 %; branch-free so loops vectorise. */
inline float fastLog2(float x) {
    union { float f; int32_t i; } u{x};
    const float e = (float) ((u.i >> 23) - 127);
    u.i = (u.i & 0x007fffff) | 0x3f800000;
    const float t = u.f - 1.f;
    const float q = (((0.0259686f * t -0.0972321f) * t +0.1836464f) * t -0.2762999f) * t +0.4426224f;
    return e + t * (1.f + (1.f - t) * q);
}
inline float fastExp2(float x) {
    x = std::min(std::max(x, -30.f), 30.f);
    const float fl = std::floor(x), t = x - fl;
    union { int32_t i; float f; } u{((int32_t) fl + 127) << 23};
    return u.f * (1.f + t * (0.6931472f + t * (0.2401585f + t * (0.0558282f + t * 0.0108661f))));
}

}  // namespace lrf
