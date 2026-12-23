// Noise and sharpness on merged tiles, driven by the noise that the merge says is left at every pixel.
//
// Noise: non-local means on luminance (repeated structure is averaged with itself, so texture stays) and a
// wider joint filter on colour differences, where noise blotches are large and detail is scarce.
// Sharpness: Richardson-Lucy deconvolution of the blur the capture adds (lens + pixel + merge kernel).
// It restores contrast that was really there; the part of the correction that noise could explain is dropped
// and overshoot is limited, so there are no halos.
#include "fusion.h"
#include "pool.h"

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

/** Separable box mean, window 2r+1, clamped borders. O(1) per pixel. */
void boxMean(const float* s, float* d, int w, int h, int r, std::vector<float>& tmp) {
    tmp.resize((size_t) w * h + (size_t) w);
    float* t = tmp.data();
    float* acc = tmp.data() + (size_t) w * h;
    const float k = 1.f / (2 * r + 1);
    for (int y = 0; y < h; ++y) {
        const float* p = s + (size_t) y * w;
        float* o = t + (size_t) y * w;
        float a = 0;
        for (int x = -r; x <= r; ++x) a += p[clampi(x, 0, w - 1)];
        for (int x = 0; x < w; ++x) {
            o[x] = a * k;
            a += p[std::min(x + r + 1, w - 1)] - p[std::max(x - r, 0)];
        }
    }
    std::fill(acc, acc + w, 0.f);
    for (int y = -r; y <= r; ++y) { const float* p = t + (size_t) clampi(y, 0, h - 1) * w; for (int x = 0; x < w; ++x) acc[x] += p[x]; }
    for (int y = 0; y < h; ++y) {
        float* o = d + (size_t) y * w;
        const float* add = t + (size_t) std::min(y + r + 1, h - 1) * w;
        const float* sub = t + (size_t) std::max(y - r, 0) * w;
        for (int x = 0; x < w; ++x) { o[x] = acc[x] * k; acc[x] += add[x] - sub[x]; }
    }
}

/** Separable symmetric blur with kernel k[0..r] (k[0] centre). */
void blurSym(const float* s, float* d, int w, int h, const float* k, int r, std::vector<float>& tmp) {
    tmp.resize((size_t) w * h + 2 * ((size_t) w + 16));
    float* t = tmp.data();
    float* line = tmp.data() + (size_t) w * h + 8;
    for (int y = 0; y < h; ++y) {
        const float* p = s + (size_t) y * w;
        std::memcpy(line, p, sizeof(float) * (size_t) w);
        for (int i = 1; i <= r; ++i) { line[-i] = p[std::min(i, w - 1)]; line[w - 1 + i] = p[std::max(w - 1 - i, 0)]; }
        float* o = t + (size_t) y * w;
        for (int x = 0; x < w; ++x) o[x] = k[0] * line[x];
        for (int i = 1; i <= r; ++i) { const float ki = k[i]; for (int x = 0; x < w; ++x) o[x] += ki * (line[x - i] + line[x + i]); }
    }
    for (int y = 0; y < h; ++y) {
        float* o = d + (size_t) y * w;
        const float* c = t + (size_t) y * w;
        for (int x = 0; x < w; ++x) o[x] = k[0] * c[x];
        for (int i = 1; i <= r; ++i) {
            const float ki = k[i];
            const float* a = t + (size_t) reflect(y - i, h) * w;
            const float* b = t + (size_t) reflect(y + i, h) * w;
            for (int x = 0; x < w; ++x) o[x] += ki * (a[x] + b[x]);
        }
    }
}

int gaussKernel(float sigma, float* k) {
    const int r = std::min(7, std::max(1, (int) std::ceil(sigma * 2.8f)));
    float s = 0;
    for (int i = 0; i <= r; ++i) { k[i] = std::exp(-0.5f * i * i / (sigma * sigma)); s += i ? 2 * k[i] : k[i]; }
    for (int i = 0; i <= r; ++i) k[i] /= s;
    return r;
}

}  // namespace

void deconvolveTile(Tile& t, const float* amountMap, float amount, std::vector<Plane>& sc) {
    if (amount <= 0.01f) return;
    const int w = t.r.w, h = t.r.h;
    const size_t n = (size_t) w * h;
    if (sc.size() < 16) sc.resize(16);
    for (int i = 0; i < 6; ++i) sc[(size_t) i].resize(w, h);
    float *Y = sc[0].d.data(), *E = sc[1].d.data(), *a = sc[2].d.data(), *q = sc[3].d.data(), *e2 = sc[4].d.data();
    std::vector<float>& tmp = sc[8].d;
    float *R = t.r.d.data(), *G = t.g.d.data(), *B = t.b.d.data();
    const float* S = t.sigma.d.data();
    const float off = 0.002f;
    for (size_t i = 0; i < n; ++i) { Y[i] = std::max(0.25f * (R[i] + B[i]) + 0.5f * G[i], 0.f) + off; E[i] = Y[i]; }
    float k[8], k1[8];
    const float sigma = t.scale == 2 ? LRF_KNOB("RLS2", 1.15f) : LRF_KNOB("RLS", 0.60f);
    const int its = t.scale == 2 ? 12 : 10;
    const int r = gaussKernel(sigma, k), r1 = gaussKernel(t.scale == 2 ? 1.6f : 1.0f, k1);
    for (int it = 0; it < its; ++it) {
        blurSym(E, a, w, h, k, r, tmp);
        for (size_t i = 0; i < n; ++i) q[i] = Y[i] / std::max(a[i], 1e-4f);
        blurSym(q, a, w, h, k, r, tmp);
        for (size_t i = 0; i < n; ++i) E[i] *= a[i];
    }
    for (size_t i = 0; i < n; ++i) { const float d = E[i] - Y[i]; q[i] = d * d; }
    blurSym(q, e2, w, h, k1, r1, tmp);
    // Overshoot is what texture needs and what a clean, strong edge shows as a halo. They are told apart by the gradients around:
    // all in one direction and large against the brightness = the border of a letter or a tooth, which gets little room.
    sc[6].resize(w, h); sc[7].resize(w, h); sc[9].resize(w, h);
    float *xx = sc[6].d.data(), *yy = sc[7].d.data(), *xy = sc[9].d.data();
    for (int y = 0; y < h; ++y) {
        const float *c = Y + (size_t) y * w, *u = Y + (size_t) std::max(y - 1, 0) * w, *d = Y + (size_t) std::min(y + 1, h - 1) * w;
        for (int x = 0; x < w; ++x) {
            const size_t i = (size_t) y * w + x;
            const float k = 1.f / (c[x] + 0.01f), gx = (c[std::min(x + 1, w - 1)] - c[std::max(x - 1, 0)]) * k, gy = (d[x] - u[x]) * k;
            xx[i] = gx * gx; yy[i] = gy * gy; xy[i] = gx * gy;
        }
    }
    for (float* m : {xx, yy, xy}) { boxMean(m, a, w, h, t.scale == 2 ? 4 : 2, tmp); std::memcpy(m, a, sizeof(float) * n); }
    const float g0 = LRF_KNOB("EDG0", 0.05f), g1 = LRF_KNOB("EDG1", 0.20f), roomTex = LRF_KNOB("ROOM", 0.35f), roomEdge = LRF_KNOB("ROOME", 0.03f);
    const float nk = LRF_KNOB("RLN", 1.3f);
    for (int y = 0; y < h; ++y) {
        const float *yc = Y + (size_t) y * w, *yu = Y + (size_t) std::max(y - 1, 0) * w, *yd = Y + (size_t) std::min(y + 1, h - 1) * w;
        for (int x = 0; x < w; ++x) {
            const size_t i = (size_t) y * w + x;
            const int xa = std::max(x - 1, 0), xb = std::min(x + 1, w - 1);
            const float lo = std::min(std::min(std::min(yc[xa], yc[xb]), std::min(yu[x], yd[x])), yc[x]);
            const float hi = std::max(std::max(std::max(yc[xa], yc[xb]), std::max(yu[x], yd[x])), yc[x]);
            const float s = S[i] * nk, wt = e2[i] / (e2[i] + s * s + 1e-14f);
            const float am = amount * (amountMap ? amountMap[i] : 1.f);
            float v = Y[i] + am * wt * (E[i] - Y[i]);
            const float tr = xx[i] + yy[i], df = xx[i] - yy[i], coh = (df * df + 4.f * xy[i] * xy[i]) / (tr * tr + 1e-9f);
            const float edge = smoothstep(g0, g1, tr) * smoothstep(0.5f, 0.85f, coh);
            // a thin line is a peak or a valley across: that one may go beyond its neighbours, the flat side of a border may not
            const float c0 = yc[x], l0 = yc[xa], r0 = yc[xb], u0 = yu[x], d0 = yd[x];
            const float peak = std::max(std::max(std::min(c0 - l0, c0 - r0), std::min(c0 - u0, c0 - d0)), std::max(std::min(c0 - yu[xa], c0 - yd[xb]), std::min(c0 - yu[xb], c0 - yd[xa])));
            const float dip = std::max(std::max(std::min(l0 - c0, r0 - c0), std::min(u0 - c0, d0 - c0)), std::max(std::min(yu[xa] - c0, yd[xb] - c0), std::min(yu[xb] - c0, yd[xa] - c0)));
            const float thin = edge * LRF_KNOB("THIN", 1.f) * std::max(0.f, std::max(peak, dip));
            const float room = (roomTex + (roomEdge - roomTex) * edge) * (hi - lo) + thin + 0.01f * hi;
            v = clampf(v, std::max(lo - room, 0.25f * lo), hi + room);
            const float f = v / Y[i];
            R[i] *= f; G[i] *= f; B[i] *= f;
        }
    }
}

}  // namespace lrf
