// Colour, baked into a 3-D table so that an elaborate rendering costs the same as a simple one.
//
// The tone curve changes the contrast of the light. If the colour does not follow, it stays behind and the picture looks washed out,
// which is what this engine did until 1.3. In film, and in every camera, the curve acts on each colour by itself, and contrast and
// colour grow together; the price is that hues turn (skies to cyan, skins to yellow). Here the amount of colour is the one that the
// curve gives channel by channel, and the hue is the one that was measured. Checked against twenty real cameras: 1.37 predicted and
// 1.40 found in the shadows, 1.19 and 1.21 in the middle, 0.96 and 0.98 in the lights.
//
// The table is indexed by display-encoded Display P3 (after tone mapping) and returns the finished colour, in sRGB or P3. What does
// not fit is brought in by reducing colour at constant hue.
#include "colorspace.h"
#include "fusion.h"

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

constexpr float kTop = 1.15f;  // the table covers encoded values slightly above white

}  // namespace

LookLut::LookLut(const Params& p) : t_((size_t) N * N * N * 3) {
    const Oklab& ok = oklab();
    const bool photo = p.look != kNeutral;
    Pool::get().ranges(N, 1, [&](int a0, int a1) {
        for (int ri = a0; ri < a1; ++ri)
            for (int gi = 0; gi < N; ++gi)
                for (int bi = 0; bi < N; ++bi) {
                    float rgb[3] = {decodeSrgb(kTop * ri / (N - 1)), decodeSrgb(kTop * gi / (N - 1)), decodeSrgb(kTop * bi / (N - 1))};
                    float lab[3];
                    ok.from(rgb, lab);
                    float L = lab[0], A = lab[1], B = lab[2];
                    if (photo) {
                        const float C = std::sqrt(A * A + B * B), y = toneNorm(rgb[0], rgb[1], rgb[2]);
                        float gain = 1.f;
                        if (C > 1e-4f && y > 1e-5f) {
                            // the light that made this colour, and what the curve gives of it channel by channel
                            const float k = Film::back(std::min(y, 0.995f)) / y;
                            float each[3], q[3];
                            for (int c = 0; c < 3; ++c) each[c] = Film::at(rgb[c] * k);
                            ok.from(each, q);
                            gain = std::sqrt(q[1] * q[1] + q[2] * q[2]) / C;
                            // in the lights the curve bleaches: only half of it, a sunset is worth its colour
                            if (gain < 1.f) gain = 0.5f + 0.5f * gain;
                            // where noise lives colour is not raised, and a colour that is already strong has no room left
                            const float l = clampf(L, 0.f, 1.f);
                            gain = 1.f + (gain - 1.f) * (gain > 1.f ? smoothstep(0.05f, 0.22f, l) * (1.f - 0.6f * smoothstep(0.16f, 0.30f, C)) : 1.f);
                            // skin forgives less than anything else
                            const float skin = hueLobe(A, B, C, 55.f, 10) * smoothstep(0.02f, 0.05f, C) * (1.f - smoothstep(0.10f, 0.18f, C)) * smoothstep(0.45f, 0.6f, l);
                            gain = gain + (std::min(gain, 1.10f) - gain) * skin;
                        }
                        gain *= 1.f + 0.5f * p.saturation;
                        A *= gain; B *= gain;
                        if (p.contrast != 0.f) { const float x = clampf(L, 0.f, 1.f); L = clampf(x + 0.6f * p.contrast * (x - x * x) * (2.f * x - 1.f), 0.f, 1.f); }
                    }
                    lab[0] = L; lab[1] = A; lab[2] = B;
                    auto out = [&](const float* q, float* o) {
                        float v[3];
                        ok.to(q, v);
                        if (p.wide) { for (int c = 0; c < 3; ++c) o[c] = v[c]; return; }
                        for (int c = 0; c < 3; ++c) o[c] = kP3ToSrgb[c * 3] * v[0] + kP3ToSrgb[c * 3 + 1] * v[1] + kP3ToSrgb[c * 3 + 2] * v[2];
                    };
                    out(lab, rgb);
                    const float tol = 5e-4f;
                    auto fits = [&](const float* c) { return c[0] >= -tol && c[1] >= -tol && c[2] >= -tol && c[0] <= 1 + tol && c[1] <= 1 + tol && c[2] <= 1 + tol; };
                    if (!fits(rgb)) {
                        // bring it in along a line towards mid lightness: a bright red gives up some lightness
                        // instead of losing all its colour. Near-neutral highlights keep their lightness.
                        const float C2 = std::sqrt(A * A + B * B), pull = photo ? 0.75f * smoothstep(0.04f, 0.20f, C2) : 0.f;
                        const float Lc = std::min(L, 0.9999f), L0 = Lc + (0.60f - Lc) * pull;
                        float lo = 0, hi = 1;
                        for (int it = 0; it < 12; ++it) {
                            const float m = 0.5f * (lo + hi);
                            const float q[3] = {L0 + (Lc - L0) * m, A * m, B * m};
                            out(q, rgb);
                            if (fits(rgb)) lo = m; else hi = m;
                        }
                        const float q[3] = {L0 + (Lc - L0) * lo, A * lo, B * lo};
                        out(q, rgb);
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
