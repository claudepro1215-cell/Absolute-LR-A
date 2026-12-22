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

/** exp(−x) for x ≥ 0, good to 1 % and branch-free. */
inline float expNeg(float x) {
    const float t = std::max(0.f, 1.f - x * (1.f / 16.f));
    const float t2 = t * t, t4 = t2 * t2, t8 = t4 * t4;
    return t8 * t8;
}

}  // namespace

void denoiseTile(Tile& t, float strength, const float* texture, std::vector<Plane>& sc) {
    if (strength <= 0.01f) return;
    const int w = t.r.w, h = t.r.h;
    const size_t n = (size_t) w * h;
    if (sc.size() < 18) sc.resize(18);
    for (int i = 0; i < 18; ++i) sc[(size_t) i].resize(w, h);
    float *Y = sc[0].d.data(), *iv = sc[1].d.data(), *num = sc[2].d.data(), *den = sc[3].d.data(), *d2 = sc[4].d.data(), *db = sc[5].d.data();
    float *Cr = sc[6].d.data(), *Cb = sc[7].d.data();
    std::vector<float>& tmp = sc[8].d;
    const float *R = t.r.d.data(), *G = t.g.d.data(), *B = t.b.d.data(), *S = t.sigma.d.data();
    // How much is asked for at every pixel: nothing where the merge already left it clean (texture is worth more than the last
    // bit of noise), and less where the frames agree that there is texture. A wall takes more than letters or cloth.
    float *am = sc[16].d.data(), *ik = sc[17].d.data();
    for (size_t i = 0; i < n; ++i) am[i] = S[i] / (std::max(G[i], 0.f) + 0.02f);
    boxMean(am, ik, w, h, 6, tmp);
    float amount = 0, deep = 0;
    const float hFlat = LRF_KNOB("NLH", 0.80f), hTex = LRF_KNOB("NLHT", 0.50f), aFlat = LRF_KNOB("NLA", 0.92f), aTex = LRF_KNOB("NLAT", 0.90f);
    for (size_t i = 0; i < n; ++i) {
        const float rel = ik[i], a = strength * smoothstep(LRF_KNOB("AMA", 0.003f), LRF_KNOB("AMB", 0.010f), rel), x = texture ? texture[i] : 0.f;
        amount = std::max(amount, a); deep = std::max(deep, rel);
        ik[i] = 1.f / std::max((hFlat + (hTex - hFlat) * x) * a, 1e-3f);
        am[i] = 1.f - std::min(1.f, a) * (aFlat + (aTex - aFlat) * x);   // what stays: a trace of grain looks natural and hides banding
    }
    for (size_t i = 0; i < n; ++i) { Y[i] = 0.25f * (R[i] + B[i]) + 0.5f * G[i]; Cr[i] = R[i] - G[i]; Cb[i] = B[i] - G[i]; }

    if (amount > 0.02f) {
        // ---- luminance: non-local means, 5×5 patches, ±3 px search, symmetric shifts
        for (size_t i = 0; i < n; ++i) { const float s = S[i] * 0.95f; iv[i] = 1.f / (2.f * s * s + 1e-12f); num[i] = Y[i]; den[i] = 1.f; }
        const int rad = t.scale == 2 ? 4 : 3;
        for (int dy = 0; dy <= rad; ++dy)
            for (int dx = (dy == 0 ? 1 : -rad); dx <= rad; ++dx) {
                const int x0 = std::max(0, -dx), x1 = std::min(w, w - dx), y1 = h - dy;
                std::memset(d2, 0, sizeof(float) * n);
                for (int y = 0; y < y1; ++y) {
                    const float *a = Y + (size_t) y * w, *b = Y + (size_t) (y + dy) * w + dx, *v = iv + (size_t) y * w;
                    float* o = d2 + (size_t) y * w;
                    for (int x = x0; x < x1; ++x) { const float d = a[x] - b[x]; o[x] = d * d * v[x]; }
                }
                boxMean(d2, db, w, h, 2, tmp);
                for (int y = 0; y < y1; ++y) {
                    const float *a = Y + (size_t) y * w, *b = Y + (size_t) (y + dy) * w + dx, *q = db + (size_t) y * w, *kp = ik + (size_t) y * w;
                    float *na = num + (size_t) y * w, *dc = den + (size_t) y * w;
                    float *nb = num + (size_t) (y + dy) * w + dx, *de = den + (size_t) (y + dy) * w + dx;
                    float wt[1024];
                    for (int xs = x0; xs < x1; xs += 1024) {
                        const int m = std::min(1024, x1 - xs);
                        for (int x = 0; x < m; ++x) wt[x] = expNeg(std::max(0.f, q[xs + x] - 1.f) * kp[xs + x]);
                        for (int x = 0; x < m; ++x) { na[xs + x] += wt[x] * b[xs + x]; dc[xs + x] += wt[x]; }
                        for (int x = 0; x < m; ++x) { nb[xs + x] += wt[x] * a[xs + x]; de[xs + x] += wt[x]; }
                    }
                }
            }
        for (size_t i = 0; i < n; ++i) { const float m = num[i] / den[i]; Y[i] = m + am[i] * (Y[i] - m); }
    }

    // ---- colour differences at half resolution, joint with the clean luminance
    {
        const int cw = w / 2, ch = h / 2;
        const size_t cn = (size_t) cw * ch;
        float *y2 = sc[9].d.data(), *c1 = sc[10].d.data(), *c2 = sc[11].d.data(), *v2 = sc[12].d.data(), *n1 = sc[13].d.data(), *n2 = sc[14].d.data(), *dn = sc[15].d.data();
        for (int y = 0; y < ch; ++y) {
            const size_t a = (size_t) (2 * y) * w, b = a + w;
            for (int x = 0; x < cw; ++x) {
                const size_t o = (size_t) y * cw + x;
                y2[o] = 0.25f * (Y[a + 2 * x] + Y[a + 2 * x + 1] + Y[b + 2 * x] + Y[b + 2 * x + 1]);
                c1[o] = 0.25f * (Cr[a + 2 * x] + Cr[a + 2 * x + 1] + Cr[b + 2 * x] + Cr[b + 2 * x + 1]);
                c2[o] = 0.25f * (Cb[a + 2 * x] + Cb[a + 2 * x + 1] + Cb[b + 2 * x] + Cb[b + 2 * x + 1]);
                const float s = 0.25f * (S[a + 2 * x] + S[a + 2 * x + 1] + S[b + 2 * x] + S[b + 2 * x + 1]);
                v2[o] = s * s;
            }
        }
        const float kc = LRF_KNOB("CHV", 11.f) * std::max(0.35f, std::min(strength, 1.6f)), ky = LRF_KNOB("CHY", 4.0f);
        // à trous: 5×5, then dilated by 3 and, when the picture is really noisy, by 7 (±28 raw px) for the large blotches
        const int passes = deep > 0.035f ? 3 : 2;
        for (int pass = 0; pass < passes; ++pass) {
            const int step = pass == 0 ? 1 : pass == 1 ? 3 : 7, rad = 2;
            for (size_t i = 0; i < cn; ++i) { n1[i] = c1[i]; n2[i] = c2[i]; dn[i] = 1.f; }
            for (int dy = -rad; dy <= rad; ++dy)
                for (int dx = -rad; dx <= rad; ++dx) {
                    if (!dx && !dy) continue;
                    const int ox = dx * step, oy = dy * step;
                    const float sp = (dx * dx + dy * dy) > 4 ? 0.55f : 0.85f;
                    for (int y = std::max(0, -oy); y < std::min(ch, ch - oy); ++y) {
                        const size_t p = (size_t) y * cw, q = (size_t) ((ptrdiff_t) (y + oy) * cw + ox);
                        const int xa = std::max(0, -ox), xb = std::min(cw, cw - ox);
                        for (int x = xa; x < xb; ++x) {
                            const float iv2 = 1.f / (v2[p + x] + 1e-12f);
                            const float ey = y2[p + x] - y2[q + x], e1 = c1[p + x] - c1[q + x], e2 = c2[p + x] - c2[q + x];
                            const float wd = sp * expNeg((ey * ey * (1.f / ky) + (e1 * e1 + e2 * e2) * (0.5f / kc)) * iv2 * (pass == 0 ? 1.f : pass == 1 ? 2.f : 4.f));
                            n1[p + x] += wd * c1[q + x]; n2[p + x] += wd * c2[q + x]; dn[p + x] += wd;
                        }
                    }
                }
            for (size_t i = 0; i < cn; ++i) { const float k = 1.f / dn[i]; n1[i] *= k; n2[i] *= k; }
            if (pass + 1 < passes) { std::memcpy(c1, n1, sizeof(float) * cn); std::memcpy(c2, n2, sizeof(float) * cn); }
        }
        // back to full resolution: only what was removed as noise is subtracted, and only as far as noise explains it
        for (int y = 0; y < ch; ++y) {
            const size_t a = (size_t) (2 * y) * w, b = a + w;
            for (int x = 0; x < cw; ++x) {
                const size_t o = (size_t) y * cw + x;
                const size_t id[4] = {a + 2 * x, a + 2 * x + 1, b + 2 * x, b + 2 * x + 1};
                const float lim = 9.f * kc * v2[o];
                for (int c = 0; c < 2; ++c) {
                    float* C = c == 0 ? Cr : Cb;
                    const float target = c == 0 ? n1[o] : n2[o];
                    for (size_t i : id) { const float d = target - C[i]; C[i] += d * lim / (lim + d * d); }
                }
            }
        }
    }
    float *r = t.r.d.data(), *g = t.g.d.data(), *b = t.b.d.data();
    const float kd = LRF_KNOB("CHD", 2.0f);
    for (size_t i = 0; i < n; ++i) {
        // where the signal sinks into the noise its colour is not knowable: fade it out instead of showing blotches
        const float y = std::max(Y[i], 0.f), s2 = kd * S[i] * S[i], q = y * y / (y * y + s2 + 1e-14f);
        Cr[i] *= q; Cb[i] *= q;
        const float gg = Y[i] - 0.25f * (Cr[i] + Cb[i]);
        g[i] = gg; r[i] = gg + Cr[i]; b[i] = gg + Cb[i];
    }
}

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
