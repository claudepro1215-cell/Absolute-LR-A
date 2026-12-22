// Colour looks, baked into a 3-D table so that an elaborate rendering costs the same as a simple one.
//
// The table is indexed by display-encoded Display P3 (after tone mapping) and returns the finished
// display-encoded colour. Looks work in Oklab, which keeps hue stable while saturation changes. Colours that
// do not fit the display are brought in by reducing chroma at constant hue and lightness.
#include "colorspace.h"
#include "fusion.h"

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

struct LookDef {
    float sat, vib, contrast, black, skinCap;
    float hue[6];       // extra chroma for red, orange, yellow, green, cyan, blue
    float greenShift;   // degrees: foliage away from neon yellow-green
    float warm;         // small warm shift of highlights
};

// Natural is not a weaker Vivid. It starts from the measured colour and leaves it alone: no hue is pushed, all colours keep their
// proportions, and the only curve is the one a print needs. Vivid starts from what one remembers of a scene: deeper blues and
// greens, more contrast, with skin and lights held back.
constexpr LookDef kNaturalDef = {0.02f, 0.05f, 0.13f, 0.004f, 0.03f, {0.f, 0.f, 0.f, 0.f, 0.f, 0.f}, 0.f, 0.f};
constexpr LookDef kVividDef = {0.13f, 0.36f, 0.24f, 0.010f, 0.07f, {0.07f, 0.03f, 0.03f, 0.07f, 0.07f, 0.14f}, 4.f, 0.f};

LookDef mixOf(const LookDef& a, const LookDef& b, float t) {
    LookDef o = a;
    auto m = [t](float x, float y) { return x + (y - x) * t; };
    o.sat = m(a.sat, b.sat); o.vib = m(a.vib, b.vib); o.contrast = m(a.contrast, b.contrast); o.black = m(a.black, b.black); o.skinCap = m(a.skinCap, b.skinCap);
    for (int i = 0; i < 6; ++i) o.hue[i] = m(a.hue[i], b.hue[i]);
    o.greenShift = m(a.greenShift, b.greenShift); o.warm = m(a.warm, b.warm);
    return o;
}

LookDef lookDef(const Params& p) {
    switch (p.look) {
        case kNatural: return kNaturalDef;
        case kAuto: return mixOf(kNaturalDef, kVividDef, clampf(p.lookMix, 0.f, 1.f));
        // the eye adapts to the screen: a hint of curve is what makes a straight copy look like the scene and not like fog
        case kReal: return {0.f, 0.f, 0.05f, 0.f, 0.f, {0.f, 0.f, 0.f, 0.f, 0.f, 0.f}, 0.f, 0.f};
        case kPro: return {0.f, 0.f, 0.07f, 0.002f, 0.f, {0.f, 0.f, 0.f, 0.f, 0.f, 0.f}, 0.f, 0.f};
        case kDynamic: return {0.08f, 0.26f, 0.34f, 0.014f, 0.06f, {0.05f, 0.02f, 0.02f, 0.05f, 0.05f, 0.10f}, 4.f, 0.f};
        case kCustom:
            return {0.45f * p.saturation, 0.10f + 0.25f * std::max(p.saturation, 0.f), clampf(0.14f + 0.28f * p.contrast, -0.3f, 0.45f), 0.006f, 0.08f, {0, 0, 0, 0, 0, 0}, 0.f, 0.f};
        case kNeutral: return {0, 0, 0, 0, 0, {0, 0, 0, 0, 0, 0}, 0.f, 0.f};
        case kVivid:
        default: return kVividDef;
    }
}

constexpr float kTop = 1.15f;  // the table covers encoded values slightly above white

}  // namespace

LookLut::LookLut(const Params& p) : t_((size_t) N * N * N * 3) {
    const LookDef d = lookDef(p);
    const Oklab& ok = oklab();
    static const float kHue[6] = {25, 55, 100, 140, 200, 262};
    Pool::get().ranges(N, 1, [&](int a0, int a1) {
        for (int ri = a0; ri < a1; ++ri)
            for (int gi = 0; gi < N; ++gi)
                for (int bi = 0; bi < N; ++bi) {
                    float rgb[3] = {decodeSrgb(kTop * ri / (N - 1)), decodeSrgb(kTop * gi / (N - 1)), decodeSrgb(kTop * bi / (N - 1))};
                    float lab[3];
                    ok.from(rgb, lab);
                    float L = lab[0], A = lab[1], B = lab[2];
                    float C = std::sqrt(A * A + B * B);
                    if (p.look != kNeutral) {
                        const float l = clampf(L, 0.f, 1.f);
                        // black point, then a soft S around the middle; very bright input rolls off instead of clipping
                        float x = std::max(0.f, (l - d.black) / (1.f - d.black));
                        x = clampf(x + 2.f * d.contrast * (x - x * x) * (2.f * x - 1.f) * (1.f - 0.35f * smoothstep(0.7f, 1.f, x)), 0.f, 1.f);
                        float gain = 1.f + d.sat + d.vib * std::pow(1.f - std::min(C / 0.22f, 1.f), 1.5f);
                        for (int k = 0; k < 6; ++k) gain += d.hue[k] * hueLobe(A, B, C, kHue[k], 6);
                        const float skin = hueLobe(A, B, C, 55.f, 10) * (1.f - smoothstep(0.10f, 0.18f, C));
                        gain = gain * (1.f - skin) + std::min(gain, 1.f + d.skinCap) * skin;
                        // no colour boost where noise lives, and none towards white (no neon highlights)
                        gain = 1.f + (gain - 1.f) * smoothstep(0.04f, 0.22f, l) * (1.f - 0.7f * smoothstep(0.80f, 1.0f, l));
                        // already strong colours get less: detail inside flowers and signs survives
                        gain = 1.f + (gain - 1.f) * (1.f - 0.75f * smoothstep(0.16f, 0.30f, C));
                        const float sh = d.greenShift * hueLobe(A, B, C, 122.f, 6) * 0.01745329f;
                        const float cs = std::cos(sh), sn = std::sin(sh);
                        const float a2 = (A * cs - B * sn) * gain, b2 = (A * sn + B * cs) * gain;
                        A = a2; B = b2; L = x;
                    }
                    lab[0] = L; lab[1] = A; lab[2] = B;
                    ok.to(lab, rgb);
                    const float tol = 5e-4f;
                    auto fits = [&](const float* c) { return c[0] >= -tol && c[1] >= -tol && c[2] >= -tol && c[0] <= 1 + tol && c[1] <= 1 + tol && c[2] <= 1 + tol; };
                    if (!fits(rgb)) {
                        // bring it in along a line towards mid lightness: a bright red gives up some lightness
                        // instead of losing all its colour. Near-neutral highlights keep their lightness.
                        const float C2 = std::sqrt(A * A + B * B), pull = p.look == kNeutral ? 0.f : 0.75f * smoothstep(0.04f, 0.20f, C2);
                        const float Lc = std::min(L, 0.9999f), L0 = Lc + (0.60f - Lc) * pull;
                        float lo = 0, hi = 1;
                        for (int it = 0; it < 12; ++it) {
                            const float m = 0.5f * (lo + hi);
                            const float q[3] = {L0 + (Lc - L0) * m, A * m, B * m};
                            ok.to(q, rgb);
                            if (fits(rgb)) lo = m; else hi = m;
                        }
                        const float q[3] = {L0 + (Lc - L0) * lo, A * lo, B * lo};
                        ok.to(q, rgb);
                    }
                    float* o = &t_[((size_t) (ri * N + gi) * N + bi) * 3];
                    for (int c = 0; c < 3; ++c) o[c] = encodeSrgb(clampf(rgb[c], 0.f, 1.f));
                }
    });
}

void LookLut::apply(const float* r, const float* g, const float* b, const float* sat, float* out, int n) const {
    // sRGB encoding by table on the square root (dense where the curve bends)
    struct Enc {
        float t[2049];
        Enc() { for (int i = 0; i <= 2048; ++i) { const float s = i / 2048.f * 1.25f; t[i] = std::min(encodeSrgb(s * s), kTop); } }
    };
    static const Enc enc;
    const float k = (N - 1) / kTop;
    auto e = [&](float v) {
        const float s = std::sqrt(std::max(v, 0.f)) * (2048.f / 1.25f);
        const float f = std::min(s, 2047.f);
        const int i = (int) f;
        return enc.t[i] + (enc.t[i + 1] - enc.t[i]) * (f - i);
    };
    const float* T = t_.data();
    for (int i = 0; i < n; ++i) {
        float x = e(r[i]), y = e(g[i]), z = e(b[i]);
        if (sat) {
            const float l = 0.23f * x + 0.69f * y + 0.08f * z, s = sat[i];
            x = clampf(l + s * (x - l), 0.f, kTop); y = clampf(l + s * (y - l), 0.f, kTop); z = clampf(l + s * (z - l), 0.f, kTop);
        }
        x *= k; y *= k; z *= k;
        const int xi = std::min((int) x, N - 2), yi = std::min((int) y, N - 2), zi = std::min((int) z, N - 2);
        const float fx = x - xi, fy = y - yi, fz = z - zi;
        // tetrahedral interpolation: neutral greys stay neutral
        const float* c0 = T + ((size_t) (xi * N + yi) * N + zi) * 3;
        constexpr int X = N * N * 3, Y = N * 3, Z = 3;
        const float *c1, *c2, *c3 = c0 + X + Y + Z;
        float w0, w1, w2, w3;
        if (fx >= fy) {
            if (fy >= fz) { c1 = c0 + X; c2 = c0 + X + Y; w0 = 1 - fx; w1 = fx - fy; w2 = fy - fz; w3 = fz; }
            else if (fx >= fz) { c1 = c0 + X; c2 = c0 + X + Z; w0 = 1 - fx; w1 = fx - fz; w2 = fz - fy; w3 = fy; }
            else { c1 = c0 + Z; c2 = c0 + X + Z; w0 = 1 - fz; w1 = fz - fx; w2 = fx - fy; w3 = fy; }
        } else {
            if (fz >= fy) { c1 = c0 + Z; c2 = c0 + Y + Z; w0 = 1 - fz; w1 = fz - fy; w2 = fy - fx; w3 = fx; }
            else if (fz >= fx) { c1 = c0 + Y; c2 = c0 + Y + Z; w0 = 1 - fy; w1 = fy - fz; w2 = fz - fx; w3 = fx; }
            else { c1 = c0 + Y; c2 = c0 + X + Y; w0 = 1 - fy; w1 = fy - fx; w2 = fx - fz; w3 = fz; }
        }
        for (int c = 0; c < 3; ++c) out[3 * i + c] = w0 * c0[c] + w1 * c1[c] + w2 * c2[c] + w3 * c3[c];
    }
}

}  // namespace lrf
