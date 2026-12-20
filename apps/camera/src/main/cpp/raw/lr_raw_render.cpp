// RAW render: shading/WB → demosaic → denoise → colour → tone → look → output.
#include "lr_raw.h"
#include "parallel.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>

namespace lr {

namespace {

// colour of each CFA position (index (y&1)*2+(x&1)): 0 R, 1 G, 2 B
constexpr int kCfaColor[4][4] = {
    {0, 1, 1, 2},  // RGGB
    {1, 0, 2, 1},  // GRBG
    {1, 2, 0, 1},  // GBRG
    {2, 1, 1, 0},  // BGGR
};

inline int chan4(int cfa, int pos) {
    const int c = kCfaColor[cfa & 3][pos];
    if (c == 0) return 0;
    if (c == 2) return 3;
    return (pos >> 1) == 0 ? 1 : 2;  // green on even / odd row
}

// ---------------------------------------------------------------- box / guided filters

/** Separable box mean with radius r (window 2r+1), clamped borders. */
void boxMean(const Plane& src, Plane& dst, int r) {
    const int w = src.w, h = src.h;
    Plane tmp(w, h);
    dst = Plane(w, h);
    parallelFor(h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* s = src.row(y);
            float* t = tmp.row(y);
            double acc = 0;
            for (int x = -r; x <= r; ++x) acc += s[std::min(std::max(x, 0), w - 1)];
            for (int x = 0; x < w; ++x) {
                t[x] = (float) (acc / (2 * r + 1));
                acc += s[std::min(x + r + 1, w - 1)] - s[std::max(x - r, 0)];
            }
        }
    });
    parallelFor(w, [&](int x0, int x1) {
        std::vector<double> acc((size_t) (x1 - x0), 0.0);
        for (int y = -r; y <= r; ++y) {
            const float* t = tmp.row(std::min(std::max(y, 0), h - 1));
            for (int x = x0; x < x1; ++x) acc[(size_t) (x - x0)] += t[x];
        }
        for (int y = 0; y < h; ++y) {
            float* d = dst.row(y);
            const float* add = tmp.row(std::min(y + r + 1, h - 1));
            const float* sub = tmp.row(std::max(y - r, 0));
            for (int x = x0; x < x1; ++x) {
                double& a = acc[(size_t) (x - x0)];
                d[x] = (float) (a / (2 * r + 1));
                a += add[x] - sub[x];
            }
        }
    }, 16);
}

Plane mulPlanes(const Plane& a, const Plane& b) {
    Plane o(a.w, a.h);
    for (size_t i = 0; i < o.d.size(); ++i) o.d[i] = a.d[i] * b.d[i];
    return o;
}

/**
 * Guided filter (He et al.): output = mean(a)·I + mean(b), edge-preserving.
 * eps is per pixel (noise variance can vary across the frame).
 */
Plane guided(const Plane& I, const Plane& p, int r, const Plane& eps) {
    Plane mI, mp, mII, mIp;
    boxMean(I, mI, r);
    boxMean(p, mp, r);
    boxMean(mulPlanes(I, I), mII, r);
    boxMean(mulPlanes(I, p), mIp, r);
    Plane a(I.w, I.h), b(I.w, I.h);
    for (size_t i = 0; i < a.d.size(); ++i) {
        const float varI = std::max(mII.d[i] - mI.d[i] * mI.d[i], 0.f);
        const float cov = mIp.d[i] - mI.d[i] * mp.d[i];
        a.d[i] = cov / (varI + eps.d[i]);
        b.d[i] = mp.d[i] - a.d[i] * mI.d[i];
    }
    Plane ma, mb;
    boxMean(a, ma, r);
    boxMean(b, mb, r);
    Plane o(I.w, I.h);
    for (size_t i = 0; i < o.d.size(); ++i) o.d[i] = ma.d[i] * I.d[i] + mb.d[i];
    return o;
}

Plane downBox2(const Plane& s) {
    Plane d(std::max(1, s.w / 2), std::max(1, s.h / 2));
    parallelFor(d.h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* a = s.row(std::min(2 * y, s.h - 1));
            const float* b = s.row(std::min(2 * y + 1, s.h - 1));
            float* o = d.row(y);
            for (int x = 0; x < d.w; ++x) {
                const int x0 = std::min(2 * x, s.w - 1), x1 = std::min(2 * x + 1, s.w - 1);
                o[x] = 0.25f * (a[x0] + a[x1] + b[x0] + b[x1]);
            }
        }
    });
    return d;
}

/** Bilinear sample of a plane that covers the same area at a lower resolution. */
inline float sampleUp(const Plane& s, float fx, float fy) {
    fx = clampf(fx, 0.f, (float) (s.w - 1));
    fy = clampf(fy, 0.f, (float) (s.h - 1));
    const int x0 = (int) fx, y0 = (int) fy;
    const int x1 = std::min(x0 + 1, s.w - 1), y1 = std::min(y0 + 1, s.h - 1);
    const float tx = fx - x0, ty = fy - y0;
    const float a = s.at(x0, y0) + (s.at(x1, y0) - s.at(x0, y0)) * tx;
    const float b = s.at(x0, y1) + (s.at(x1, y1) - s.at(x0, y1)) * tx;
    return a + (b - a) * ty;
}

Plane upsample(const Plane& s, int w, int h) {
    Plane o(w, h);
    const float sx = (float) s.w / w, sy = (float) s.h / h;
    parallelFor(h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            float* r = o.row(y);
            const float fy = (y + 0.5f) * sy - 0.5f;
            for (int x = 0; x < w; ++x) r[x] = sampleUp(s, (x + 0.5f) * sx - 0.5f, fy);
        }
    });
    return o;
}

// ---------------------------------------------------------------- pyramids (tone mapping)

Plane pyrDown(const Plane& s) {
    // [1 3 3 1]/8 separable on the 2× grid
    const int w = std::max(1, s.w / 2), h = std::max(1, s.h / 2);
    Plane t(w, s.h), o(w, h);
    auto cx = [&](int x) { return std::min(std::max(x, 0), s.w - 1); };
    auto cy = [&](int y) { return std::min(std::max(y, 0), s.h - 1); };
    parallelFor(s.h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* r = s.row(y);
            float* d = t.row(y);
            for (int x = 0; x < w; ++x)
                d[x] = (r[cx(2 * x - 1)] + 3 * r[cx(2 * x)] + 3 * r[cx(2 * x + 1)] + r[cx(2 * x + 2)]) * 0.125f;
        }
    });
    parallelFor(h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* a = t.row(cy(2 * y - 1));
            const float* b = t.row(cy(2 * y));
            const float* c = t.row(cy(2 * y + 1));
            const float* d = t.row(cy(2 * y + 2));
            float* r = o.row(y);
            for (int x = 0; x < w; ++x) r[x] = (a[x] + 3 * b[x] + 3 * c[x] + d[x]) * 0.125f;
        }
    });
    return o;
}

// ---------------------------------------------------------------- colour

const float kSrgbToP3[9] = {0.8224621f, 0.1775380f, 0.0f, 0.0331941f, 0.9668058f, 0.0f, 0.0170827f, 0.0723974f, 0.9105199f};
const float kP3Lum[3] = {0.2289746f, 0.6917385f, 0.0792869f};
const float kP3ToXyz[9] = {0.4865709f, 0.2656677f, 0.1982173f, 0.2289746f, 0.6917385f, 0.0792869f, 0.0f, 0.0451134f, 1.0439444f};
const float kOkM1[9] = {0.8189330101f, 0.3618667424f, -0.1288597137f, 0.0329845436f, 0.9293118715f, 0.0361456387f,
                        0.0482003018f, 0.2643662691f, 0.6338517070f};
const float kOkM2[9] = {0.2104542553f, 0.7936177850f, -0.0040720468f, 1.9779984951f, -2.4285922050f, 0.4505937099f,
                        0.0259040371f, 0.7827717662f, -0.8086757660f};

void mul33(const float* a, const float* b, float* o) {
    for (int i = 0; i < 3; ++i)
        for (int j = 0; j < 3; ++j) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
}

bool inv33(const float* m, float* o) {
    const double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
    const double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
    if (std::fabs(det) < 1e-12) return false;
    const double k = 1.0 / det;
    o[0] = (float) ((e * i - f * h) * k); o[1] = (float) ((c * h - b * i) * k); o[2] = (float) ((b * f - c * e) * k);
    o[3] = (float) ((f * g - d * i) * k); o[4] = (float) ((a * i - c * g) * k); o[5] = (float) ((c * d - a * f) * k);
    o[6] = (float) ((d * h - e * g) * k); o[7] = (float) ((b * g - a * h) * k); o[8] = (float) ((a * e - b * d) * k);
    return true;
}

struct Oklab {
    float p3ToLms[9], lmsToP3[9], m2inv[9];
    Oklab() {
        mul33(kOkM1, kP3ToXyz, p3ToLms);
        inv33(p3ToLms, lmsToP3);
        inv33(kOkM2, m2inv);
    }
    inline void fromRgb(float r, float g, float b, float& L, float& A, float& B) const {
        const float* m = p3ToLms;
        const float l = std::cbrt(std::max(0.f, m[0] * r + m[1] * g + m[2] * b));
        const float mm = std::cbrt(std::max(0.f, m[3] * r + m[4] * g + m[5] * b));
        const float s = std::cbrt(std::max(0.f, m[6] * r + m[7] * g + m[8] * b));
        L = kOkM2[0] * l + kOkM2[1] * mm + kOkM2[2] * s;
        A = kOkM2[3] * l + kOkM2[4] * mm + kOkM2[5] * s;
        B = kOkM2[6] * l + kOkM2[7] * mm + kOkM2[8] * s;
    }
    inline void toRgb(float L, float A, float B, float& r, float& g, float& b) const {
        const float* q = m2inv;
        float l = q[0] * L + q[1] * A + q[2] * B;
        float m = q[3] * L + q[4] * A + q[5] * B;
        float s = q[6] * L + q[7] * A + q[8] * B;
        l = l * l * l; m = m * m * m; s = s * s * s;
        const float* p = lmsToP3;
        r = p[0] * l + p[1] * m + p[2] * s;
        g = p[3] * l + p[4] * m + p[5] * s;
        b = p[6] * l + p[7] * m + p[8] * s;
    }
};

const Oklab& oklab() {
    static const Oklab ok;
    return ok;
}

inline float hueWeight(float a, float b, float C, float hueDeg, int power) {
    if (C < 1e-5f) return 0.f;
    const float h = hueDeg * (float) M_PI / 180.f;
    float c = (a * std::cos(h) + b * std::sin(h)) / C;
    if (c <= 0) return 0.f;
    float r = c;
    for (int i = 1; i < power; ++i) r *= c;
    return r;
}

}  // namespace

// ================================================================= shading + WB

Plane applyShadingAndWb(Plane& bayer, const RawMeta& meta, int cropX, int cropY, int srcW, int srcH, float tempShift, float tintShift) {
    const int w = bayer.w, h = bayer.h;
    float wb[4] = {meta.wb[0], meta.wb[1], meta.wb[2], meta.wb[3]};
    if (tempShift != 0 || tintShift != 0) {
        const float t = std::exp2(0.35f * tempShift), gT = std::exp2(-0.2f * tintShift);
        wb[0] *= t; wb[3] /= t; wb[1] *= gT; wb[2] *= gT;
    }
    float gain[4];
    int ch[4];
    for (int pos = 0; pos < 4; ++pos) { ch[pos] = chan4(meta.cfa, pos); gain[pos] = wb[ch[pos]]; }
    const bool lsc = meta.lscW >= 2 && meta.lscH >= 2 && (int) meta.lsc.size() >= meta.lscW * meta.lscH * 4;
    Plane mask(w / 2, h / 2);
    parallelFor(h / 2, [&](int q0, int q1) {
        for (int qy = q0; qy < q1; ++qy) {
            for (int qx = 0; qx < w / 2; ++qx) {
                float mx = 0;
                for (int py = 0; py < 2; ++py)
                    for (int px = 0; px < 2; ++px) mx = std::max(mx, bayer.at(2 * qx + px, 2 * qy + py));
                mask.row(qy)[qx] = smoothstep(0.90f, 0.99f, mx);
            }
        }
        for (int y = 2 * q0; y < 2 * q1; ++y) {
            float* r = bayer.row(y);
            const float fy = lsc ? (float) (y + cropY) / std::max(1, srcH - 1) * (meta.lscH - 1) : 0.f;
            const int y0 = (int) fy, y1 = std::min(y0 + 1, meta.lscH - 1);
            const float ty = fy - y0;
            for (int x = 0; x < w; ++x) {
                const int pos = ((y & 1) << 1) | (x & 1);
                float g = gain[pos];
                if (lsc) {
                    const float fx = (float) (x + cropX) / std::max(1, srcW - 1) * (meta.lscW - 1);
                    const int x0 = (int) fx, x1 = std::min(x0 + 1, meta.lscW - 1);
                    const float tx = fx - x0;
                    const int c = ch[pos];
                    const float* m = meta.lsc.data();
                    const float a = m[((size_t) y0 * meta.lscW + x0) * 4 + c] * (1 - tx) + m[((size_t) y0 * meta.lscW + x1) * 4 + c] * tx;
                    const float b = m[((size_t) y1 * meta.lscW + x0) * 4 + c] * (1 - tx) + m[((size_t) y1 * meta.lscW + x1) * 4 + c] * tx;
                    g *= a + (b - a) * ty;
                }
                r[x] = std::max(r[x], 0.f) * g;
            }
        }
    }, 8);
    return mask;
}

// ================================================================= demosaic

Rgb demosaic(const Plane& bay, int cfa) {
    const int w = bay.w, h = bay.h, P = 4, PW = w + 2 * P, PH = h + 2 * P;
    auto refl = [](int v, int n) { if (v < 0) v = -v; if (v >= n) v = 2 * (n - 1) - v; return std::min(std::max(v, 0), n - 1); };
    std::vector<float> raw((size_t) PW * PH), G((size_t) PW * PH);
    parallelFor(PH, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* s = bay.row(refl(y - P, h));
            float* d = &raw[(size_t) y * PW];
            for (int x = 0; x < PW; ++x) d[x] = s[refl(x - P, w)];
        }
    });
    auto col = [&](int x, int y) { return kCfaColor[cfa & 3][((y & 1) << 1) | (x & 1)]; };  // P is even: parity preserved
    const float eps = 1e-3f;

    // 1. green everywhere: Hamilton–Adams directional estimates, soft-weighted by local gradients
    parallelFor(PH - 4, [&](int a, int b) {
        for (int y = a + 2; y < b + 2; ++y) {
            const float* r = &raw[(size_t) y * PW];
            const float* up = r - PW;
            const float* dn = r + PW;
            const float* up2 = r - 2 * PW;
            const float* dn2 = r + 2 * PW;
            float* g = &G[(size_t) y * PW];
            for (int x = 2; x < PW - 2; ++x) {
                if (col(x, y) == 1) { g[x] = r[x]; continue; }
                const float gh = 0.5f * (r[x - 1] + r[x + 1]) + 0.25f * (2 * r[x] - r[x - 2] - r[x + 2]);
                const float gv = 0.5f * (up[x] + dn[x]) + 0.25f * (2 * r[x] - up2[x] - dn2[x]);
                const float dh = std::fabs(r[x - 1] - r[x + 1]) + std::fabs(2 * r[x] - r[x - 2] - r[x + 2]) +
                                 0.5f * (std::fabs(up[x - 1] - up[x + 1]) + std::fabs(dn[x - 1] - dn[x + 1]));
                const float dv = std::fabs(up[x] - dn[x]) + std::fabs(2 * r[x] - up2[x] - dn2[x]) +
                                 0.5f * (std::fabs(up[x - 1] - dn[x - 1]) + std::fabs(up[x + 1] - dn[x + 1]));
                const float wh = 1.f / ((dh + eps) * (dh + eps)), wv = 1.f / ((dv + eps) * (dv + eps));
                float v = (wh * gh + wv * gv) / (wh + wv);
                // limit overshoot to the range of the four green neighbours (prevents zipper on edges)
                const float lo = std::min(std::min(r[x - 1], r[x + 1]), std::min(up[x], dn[x]));
                const float hi = std::max(std::max(r[x - 1], r[x + 1]), std::max(up[x], dn[x]));
                const float m = 0.5f * (hi - lo);
                g[x] = clampf(v, lo - m, hi + m);
            }
        }
    });

    // 2. red and blue from colour differences (R−G, B−G), which are smooth
    Rgb out{Plane(w, h), Plane(w, h), Plane(w, h)};
    parallelFor(h, [&](int a, int b) {
        for (int oy = a; oy < b; ++oy) {
            const int y = oy + P;
            for (int ox = 0; ox < w; ++ox) {
                const int x = ox + P;
                auto R = [&](int xx, int yy) { return raw[(size_t) yy * PW + xx]; };
                auto Gv = [&](int xx, int yy) { return G[(size_t) yy * PW + xx]; };
                auto cd = [&](int xx, int yy) { return R(xx, yy) - Gv(xx, yy); };
                const int c = col(x, y);
                const float g = Gv(x, y);
                float rr, bb;
                if (c == 1) {
                    // horizontal neighbours carry one chroma colour, vertical the other
                    const int hc = col(x + 1, y);
                    const float hv = 0.5f * (cd(x - 1, y) + cd(x + 1, y));
                    const float vv = 0.5f * (cd(x, y - 1) + cd(x, y + 1));
                    if (hc == 0) { rr = g + hv; bb = g + vv; } else { bb = g + hv; rr = g + vv; }
                } else {
                    const float own = R(x, y) - g;
                    const float d1 = std::fabs(cd(x - 1, y - 1) - cd(x + 1, y + 1)) + std::fabs(Gv(x - 1, y - 1) - Gv(x + 1, y + 1));
                    const float d2 = std::fabs(cd(x + 1, y - 1) - cd(x - 1, y + 1)) + std::fabs(Gv(x + 1, y - 1) - Gv(x - 1, y + 1));
                    const float w1 = 1.f / (d1 + eps), w2 = 1.f / (d2 + eps);
                    const float other = (w1 * 0.5f * (cd(x - 1, y - 1) + cd(x + 1, y + 1)) + w2 * 0.5f * (cd(x + 1, y - 1) + cd(x - 1, y + 1))) / (w1 + w2);
                    if (c == 0) { rr = g + own; bb = g + other; } else { bb = g + own; rr = g + other; }
                }
                out.r.row(oy)[ox] = rr;
                out.g.row(oy)[ox] = g;
                out.b.row(oy)[ox] = bb;
            }
        }
    });

    // 3. false-colour suppression: 3×3 median of the colour differences
    auto median9 = [](float* p) {
        auto s = [&](int i, int j) { if (p[i] > p[j]) std::swap(p[i], p[j]); };
        s(1, 2); s(4, 5); s(7, 8); s(0, 1); s(3, 4); s(6, 7); s(1, 2); s(4, 5); s(7, 8);
        s(0, 3); s(5, 8); s(4, 7); s(3, 6); s(1, 4); s(2, 5); s(4, 7); s(4, 2); s(6, 4); s(4, 2);
        return p[4];
    };
    Plane cr(w, h), cb(w, h);
    for (size_t i = 0; i < cr.d.size(); ++i) { cr.d[i] = out.r.d[i] - out.g.d[i]; cb.d[i] = out.b.d[i] - out.g.d[i]; }
    parallelFor(h, [&](int a, int b) {
        float v1[9], v2[9];
        for (int y = a; y < b; ++y) {
            for (int x = 0; x < w; ++x) {
                int k = 0;
                for (int dy = -1; dy <= 1; ++dy) {
                    const int yy = std::min(std::max(y + dy, 0), h - 1);
                    for (int dx = -1; dx <= 1; ++dx) {
                        const int xx = std::min(std::max(x + dx, 0), w - 1);
                        v1[k] = cr.at(xx, yy);
                        v2[k] = cb.at(xx, yy);
                        ++k;
                    }
                }
                const float g = out.g.row(y)[x];
                out.r.row(y)[x] = g + median9(v1);
                out.b.row(y)[x] = g + median9(v2);
            }
        }
    });
    return out;
}

// ================================================================= denoise

void denoise(Rgb& img, const Plane& ws, const RawMeta& meta, float strength) {
    if (strength <= 0) return;
    const int w = img.g.w, h = img.g.h;
    const float gbar = std::max(0.1f, 0.25f * (meta.wb[0] + meta.wb[1] + meta.wb[2] + meta.wb[3]));
    Plane Y(w, h), var(w, h);
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y) {
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                const float yy = 0.25f * (img.r.d[i] + 2 * img.g.d[i] + img.b.d[i]);
                Y.d[i] = yy;
                const float n = std::max(1.f, ws.at(std::min(x / 2, ws.w - 1), std::min(y / 2, ws.h - 1)));
                var.d[i] = gbar * gbar * (meta.noiseS * std::max(yy, 0.f) / gbar + meta.noiseO) * 0.375f / n;
            }
        }
    });
    // luma: self-guided filter, eps proportional to local noise variance; keep a little grain
    Plane epsY;
    boxMean(var, epsY, 2);
    for (float& e : epsY.d) e = std::max(e * 2.5f * strength, 1e-6f);
    Plane Yd = guided(Y, Y, 2, epsY);
    const float keep = 0.18f;
    for (size_t i = 0; i < Yd.d.size(); ++i) Yd.d[i] += keep * (Y.d[i] - Yd.d[i]);

    // chroma: half resolution, guided by denoised luma
    Plane cr(w, h), cb(w, h);
    for (size_t i = 0; i < cr.d.size(); ++i) { cr.d[i] = img.r.d[i] - img.g.d[i]; cb.d[i] = img.b.d[i] - img.g.d[i]; }
    Plane Yh = downBox2(Yd), crh = downBox2(cr), cbh = downBox2(cb), vh = downBox2(var);
    Plane epsC;
    boxMean(vh, epsC, 4);
    for (float& e : epsC.d) e = std::max(e * 6.f * strength, 1e-6f);
    Plane crd = guided(Yh, crh, 4, epsC), cbd = guided(Yh, cbh, 4, epsC);
    // Only what the filter removed at half resolution is taken out of the full-resolution chroma:
    // where there is no noise to remove, fine coloured texture stays untouched.
    for (size_t i = 0; i < crd.d.size(); ++i) { crd.d[i] -= crh.d[i]; cbd.d[i] -= cbh.d[i]; }
    // Wiener-style: remove the residual only as far as its local energy is explained by noise;
    // a residual well above the noise is real colour detail and is kept.
    {
        Plane e1 = mulPlanes(crd, crd), e2 = mulPlanes(cbd, cbd), E1, E2;
        boxMean(e1, E1, 2);
        boxMean(e2, E2, 2);
        for (size_t i = 0; i < crd.d.size(); ++i) {
            const float nc = 1.5f * vh.d[i] * strength;
            crd.d[i] *= std::min(1.f, nc / std::max(E1.d[i], 1e-12f));
            cbd.d[i] *= std::min(1.f, nc / std::max(E2.d[i], 1e-12f));
        }
    }
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y) {
            const float fy = (y + 0.5f) * 0.5f - 0.5f;
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                const float fx = (x + 0.5f) * 0.5f - 0.5f;
                const float c1 = cr.d[i] + sampleUp(crd, fx, fy), c2 = cb.d[i] + sampleUp(cbd, fx, fy);
                const float g = Yd.d[i] - 0.25f * (c1 + c2);
                img.g.d[i] = g;
                img.r.d[i] = g + c1;
                img.b.d[i] = g + c2;
            }
        }
    });
}

// ================================================================= colour

void toLinearP3(Rgb& img, const RawMeta& meta, const Plane& hl) {
    float m[9];
    mul33(kSrgbToP3, meta.ccm, m);
    const int w = img.g.w, h = img.g.h;
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y) {
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                float r = img.r.d[i], g = img.g.d[i], bb = img.b.d[i];
                const float k = hl.w ? hl.at(std::min(x / 2, hl.w - 1), std::min(y / 2, hl.h - 1)) : 0.f;
                if (k > 0) {  // clipped highlights: rebuild toward neutral instead of magenta
                    const float mx = std::max(r, std::max(g, bb));
                    r += (mx - r) * k; g += (mx - g) * k; bb += (mx - bb) * k;
                }
                img.r.d[i] = std::max(0.f, m[0] * r + m[1] * g + m[2] * bb);
                img.g.d[i] = std::max(0.f, m[3] * r + m[4] * g + m[5] * bb);
                img.b.d[i] = std::max(0.f, m[6] * r + m[7] * g + m[8] * bb);
            }
        }
    });
}

// ================================================================= tone

void toneMap(Rgb& img, float g0, float hdrStrength, float keyTarget, float evComp, Stats* st) {
    const int w = img.g.w, h = img.g.h;
    Plane Y(w, h);
    for (size_t i = 0; i < Y.d.size(); ++i) Y.d[i] = kP3Lum[0] * img.r.d[i] + kP3Lum[1] * img.g.d[i] + kP3Lum[2] * img.b.d[i];

    // ---- scene analysis on a sparse grid (centre-weighted, like a camera's metering)
    std::vector<float> s;
    s.reserve(Y.d.size() / 16 + 1);
    double logSum = 0, wSum = 0;
    for (int y = 0; y < h; y += 4)
        for (int x = 0; x < w; x += 4) {
            const float v = Y.at(x, y) * g0;
            s.push_back(v);
            const float dx = (x - 0.5f * w) / (0.5f * w), dy = (y - 0.5f * h) / (0.5f * h);
            const float cw = 1.f + 1.5f * std::exp(-(dx * dx + dy * dy) * 2.f);
            logSum += cw * std::log(std::max(v, 1e-4f));
            wSum += cw;
        }
    const float key = (float) std::exp(logSum / std::max(wSum, 1.0));
    auto pct = [&](float p) {
        const size_t k = std::min(s.size() - 1, (size_t) (p * (s.size() - 1)));
        std::nth_element(s.begin(), s.begin() + (long) k, s.end());
        return s[k];
    };
    const float p05 = pct(0.05f), p97 = pct(0.97f), p995 = pct(0.995f);
    size_t clipped = 0;
    for (float v : s) clipped += v >= 1.f;

    // ---- automatic exposure in development: bring the scene key to the target (bounded), plus user EV.
    // Brightening stops before the bright part of the scene (97th percentile) would pass 0.9: dark-dominant
    // scenes (black backgrounds, night streets) are not pushed to grey.
    float gAe = 1.f;
    if (keyTarget > 0) {
        gAe = clampf(keyTarget / std::max(key, 1e-4f), 0.7f, 2.5f);
        if (gAe > 1.f) gAe = std::max(1.f, std::min(gAe, 0.9f / std::max(p97, 1e-4f)));
    }
    const float g = g0 * gAe * std::exp2(evComp);
    const float hi = p995 * gAe * std::exp2(evComp), lo = p05 * gAe * std::exp2(evComp);

    // ---- exposures to fuse: the main one keeps mid-tones; a short one only rescues highlights,
    // a long one only lifts shadows (Mertens weights decide per region, Laplacian blend = no halos)
    std::vector<float> extra;
    if (hi > 0.95f) extra.push_back(0.95f / hi);
    const float stops = clampf(std::log2(0.035f / std::max(lo, 1e-5f)), 0.f, 2.5f) * hdrStrength;
    if (stops > 0.1f) extra.push_back(std::exp2(stops));
    if (st) {
        st->shortGain = extra.empty() || extra[0] >= 1 ? 1.f : extra[0];
        st->longGain = extra.empty() || extra.back() <= 1 ? 1.f : extra.back();
        st->clippedPct = 100.f * (float) clipped / (float) s.size();
        st->aeGain = gAe;
        st->sceneKey = key;
    }

    auto T = [](float v) { return std::pow(clampf(v, 0.f, 1.f), 1.f / 2.2f); };
    auto wexp = [](float e) { return std::exp(-(e - 0.5f) * (e - 0.5f) / (2 * 0.2f * 0.2f)); };
    Plane F(w, h);
    for (size_t i = 0; i < F.d.size(); ++i) F.d[i] = T(Y.d[i] * g);
    if (!extra.empty()) {
        Plane acc;  // Σ_j collapse(GW_j · Lap(e_j − e_mid))
        for (size_t j = 0; j < extra.size(); ++j) {
            Plane d(w, h), W(w, h);
            parallelFor(h, [&](int a, int b) {
                for (int y = a; y < b; ++y)
                    for (int x = 0; x < w; ++x) {
                        const size_t i = (size_t) y * w + x;
                        const float em = F.d[i];
                        float wsum = wexp(em) * 1.1f + 1e-4f;  // slight preference for the main exposure
                        float wj = 0;
                        for (size_t k = 0; k < extra.size(); ++k) {
                            const float wk = wexp(T(Y.d[i] * g * extra[k])) + 1e-4f;
                            wsum += wk;
                            if (k == j) wj = wk;
                        }
                        W.d[i] = wj / wsum;
                        d.d[i] = T(Y.d[i] * g * extra[j]) - em;
                    }
            });
            std::vector<Plane> gd, gw;
            gd.push_back(std::move(d));
            gw.push_back(std::move(W));
            while (std::min(gd.back().w, gd.back().h) > 8) {
                gd.push_back(pyrDown(gd.back()));
                gw.push_back(pyrDown(gw.back()));
            }
            const int K = (int) gd.size() - 1;
            Plane c(gd[K].w, gd[K].h);
            for (size_t i = 0; i < c.d.size(); ++i) c.d[i] = gw[K].d[i] * gd[K].d[i];
            for (int k = K - 1; k >= 0; --k) {
                Plane upD = upsample(gd[k + 1], gd[k].w, gd[k].h);
                Plane upC = upsample(c, gd[k].w, gd[k].h);
                Plane next(gd[k].w, gd[k].h);
                for (size_t i = 0; i < next.d.size(); ++i) next.d[i] = gw[k].d[i] * (gd[k].d[i] - upD.d[i]) + upC.d[i];
                c = std::move(next);
                gd[k + 1] = Plane();
                gw[k + 1] = Plane();
            }
            if (acc.d.empty()) acc = std::move(c);
            else for (size_t i = 0; i < acc.d.size(); ++i) acc.d[i] += c.d[i];
        }
        for (size_t i = 0; i < F.d.size(); ++i) F.d[i] = clampf(F.d[i] + acc.d[i], 0.f, 1.f);
    }
    float maxMul = 1.f;
    for (float e : extra) maxMul = std::max(maxMul, e);
    const float maxRatio = g * maxMul * 1.5f;
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y)
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                const float lin = std::pow(F.d[i], 2.2f);
                const float ratio = std::min(lin / std::max(Y.d[i], 1e-7f), maxRatio);
                img.r.d[i] *= ratio; img.g.d[i] *= ratio; img.b.d[i] *= ratio;
            }
    });
}

// ================================================================= look

void lookTable(int look, float* sat, float* vib, float* contrast, float* clarity, float* hue, float* skinCap, float* sky, float* blackPoint) {
    // hue order: red 25°, orange 55°, yellow 100°, green 140°, cyan 200°, blue 262° (Oklab hue angles)
    switch (look) {
        case kNatural: {
            *sat = 0.02f; *vib = 0.14f; *contrast = 0.17f; *clarity = 0.05f; *skinCap = 0.05f; *sky = 0.02f; *blackPoint = 0.008f;
            const float h[6] = {0.02f, 0, 0.02f, 0.05f, 0.02f, 0.06f};
            std::copy(h, h + 6, hue);
            break;
        }
        case kDynamic: {
            *sat = 0.08f; *vib = 0.28f; *contrast = 0.36f; *clarity = 0.30f; *skinCap = 0.07f; *sky = 0.06f; *blackPoint = 0.018f;
            const float h[6] = {0.05f, 0.02f, 0.04f, 0.09f, 0.05f, 0.10f};
            std::copy(h, h + 6, hue);
            break;
        }
        case kCustom:
        case kVivid:
        default: {
            *sat = 0.16f; *vib = 0.45f; *contrast = 0.26f; *clarity = 0.14f; *skinCap = 0.08f; *sky = 0.06f; *blackPoint = 0.012f;
            const float h[6] = {0.08f, 0.03f, 0.06f, 0.13f, 0.08f, 0.15f};
            std::copy(h, h + 6, hue);
            break;
        }
    }
}

void applyLook(Rgb& img, const LookParams& lp, float sharpen, float noiseHint) {
    const int w = img.g.w, h = img.g.h;
    float sat, vib, contrast, clarity, hue[6], skinCap, sky, bp;
    lookTable(lp.look == kCustom ? kNatural : lp.look, &sat, &vib, &contrast, &clarity, hue, &skinCap, &sky, &bp);
    if (lp.look == kCustom) {
        sat = 0.45f * lp.saturation;
        vib = 0.10f + 0.25f * std::max(lp.saturation, 0.f);
        contrast = clampf(0.12f + 0.28f * lp.contrast, -0.3f, 0.45f);
        clarity = std::max(0.f, 0.25f * lp.contrast);
    }
    if (lp.look == kNeutral) {
        sat = vib = contrast = clarity = skinCap = sky = bp = 0;
        std::fill(hue, hue + 6, 0.f);
    }
    contrast = clampf(contrast, -0.3f, 0.45f);
    const Oklab& ok = oklab();

    // to Oklab, in place: r→L, g→a, b→b
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y)
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                float L, A, B;
                ok.fromRgb(img.r.d[i], img.g.d[i], img.b.d[i], L, A, B);
                img.r.d[i] = L; img.g.d[i] = A; img.b.d[i] = B;
            }
    });
    Plane& L = img.r;

    // local contrast: edge-aware base at 1/4 resolution (no halos at strong edges)
    if (clarity > 0) {
        Plane s = downBox2(downBox2(L));
        Plane e(s.w, s.h);
        std::fill(e.d.begin(), e.d.end(), 0.004f);
        Plane base = guided(s, s, 4, e);
        Plane up = upsample(base, w, h);
        for (size_t i = 0; i < L.d.size(); ++i) {
            const float l = L.d[i];
            L.d[i] = l + clarity * (l - up.d[i]) * 4.f * l * (1.f - l);
        }
    }

    // sharpening: small-radius unsharp mask with noise coring and halo clamp
    if (sharpen > 0) {
        Plane t(w, h), blur(w, h);
        const float k5[5] = {0.0625f, 0.25f, 0.375f, 0.25f, 0.0625f};
        parallelFor(h, [&](int a, int b) {
            for (int y = a; y < b; ++y)
                for (int x = 0; x < w; ++x) {
                    float s = 0;
                    for (int j = -2; j <= 2; ++j) s += k5[j + 2] * L.at(std::min(std::max(x + j, 0), w - 1), y);
                    t.row(y)[x] = s;
                }
        });
        parallelFor(h, [&](int a, int b) {
            for (int y = a; y < b; ++y)
                for (int x = 0; x < w; ++x) {
                    float s = 0;
                    for (int j = -2; j <= 2; ++j) s += k5[j + 2] * t.at(x, std::min(std::max(y + j, 0), h - 1));
                    blur.row(y)[x] = s;
                }
        });
        const float core = std::max(0.0015f, 1.5f * noiseHint);
        Plane outL(w, h);
        parallelFor(h, [&](int a, int b) {
            for (int y = a; y < b; ++y)
                for (int x = 0; x < w; ++x) {
                    const float l = L.at(x, y);
                    float d = l - blur.at(x, y);
                    const float ad = std::fabs(d) - core;
                    d = ad > 0 ? std::copysign(ad, d) : 0.f;
                    float lo = l, hi = l;
                    for (int dy = -1; dy <= 1; ++dy)
                        for (int dx = -1; dx <= 1; ++dx) {
                            const float v = L.at(std::min(std::max(x + dx, 0), w - 1), std::min(std::max(y + dy, 0), h - 1));
                            lo = std::min(lo, v); hi = std::max(hi, v);
                        }
                    outL.row(y)[x] = clampf(l + sharpen * d, lo - 0.01f, hi + 0.01f);
                }
        });
        L = std::move(outL);
    }

    static const float kHue[6] = {25, 55, 100, 140, 200, 262};
    parallelFor(h, [&](int a, int b) {
        for (int y = a; y < b; ++y)
            for (int x = 0; x < w; ++x) {
                const size_t i = (size_t) y * w + x;
                float l = clampf(img.r.d[i], 0.f, 1.f);
                const float A = img.g.d[i], B = img.b.d[i];
                const float C = std::sqrt(A * A + B * B);
                // black point, then tone curve (S around the middle; keeps 0 and 1 fixed)
                if (bp > 0) l = std::max(0.f, (l - bp) / (1.f - bp));
                l = clampf(l + 2.f * contrast * (l - l * l) * (2.f * l - 1.f), 0.f, 1.f);
                float gain = 1.f + sat + vib * std::pow(1.f - std::min(C / 0.22f, 1.f), 1.5f);
                for (int k = 0; k < 6; ++k) gain += hue[k] * hueWeight(A, B, C, kHue[k], 6);
                // skin: hue ~55°, moderate chroma → cap the boost
                const float skin = hueWeight(A, B, C, 55.f, 10) * (1.f - smoothstep(0.10f, 0.18f, C));
                gain = gain * (1.f - skin) + std::min(gain, 1.f + skinCap) * skin;
                // no colour boost in deep shadows (noise) or near white (neon highlights)
                gain = 1.f + (gain - 1.f) * smoothstep(0.03f, 0.20f, l) * (1.f - 0.6f * smoothstep(0.82f, 1.0f, l));
                // deeper sky
                if (sky > 0) l *= 1.f - sky * hueWeight(A, B, C, 262.f, 6) * smoothstep(0.02f, 0.08f, C);
                float a2 = A * gain, b2 = B * gain, r, g, bb;
                ok.toRgb(l, a2, b2, r, g, bb);
                const float tol = 1e-4f;
                if (r < -tol || g < -tol || bb < -tol || r > 1 + tol || g > 1 + tol || bb > 1 + tol) {
                    // gamut map: largest chroma scale that fits, at constant lightness and hue
                    float lo = 0.f, hi = 1.f;
                    for (int it = 0; it < 8; ++it) {
                        const float mid = 0.5f * (lo + hi);
                        ok.toRgb(l, a2 * mid, b2 * mid, r, g, bb);
                        if (r < -tol || g < -tol || bb < -tol || r > 1 + tol || g > 1 + tol || bb > 1 + tol) hi = mid; else lo = mid;
                    }
                    ok.toRgb(l, a2 * lo, b2 * lo, r, g, bb);
                }
                img.r.d[i] = clampf(r, 0.f, 1.f);
                img.g.d[i] = clampf(g, 0.f, 1.f);
                img.b.d[i] = clampf(bb, 0.f, 1.f);
            }
    });
}

// ================================================================= output

void writeOutput(const Rgb& img, int rotation, int cropW, int cropH, uint8_t* out, int stride) {
    const int w = img.g.w, h = img.g.h;
    const bool rot = rotation == 90 || rotation == 270;
    const int RW = rot ? h : w, RH = rot ? w : h;
    const int ow = std::min(cropW > 0 ? cropW : RW, RW), oh = std::min(cropH > 0 ? cropH : RH, RH);
    const int ox0 = (RW - ow) / 2, oy0 = (RH - oh) / 2;
    static float lut[4097];
    static bool init = false;
    if (!init) {
        for (int i = 0; i <= 4096; ++i) {
            const float v = i / 4096.f;
            lut[i] = 255.f * (v <= 0.0031308f ? 12.92f * v : 1.055f * std::pow(v, 1.f / 2.4f) - 0.055f);
        }
        init = true;
    }
    static const float dither[16] = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    auto enc = [&](float v, float d) {
        const float f = clampf(v, 0.f, 1.f) * 4096.f;
        const int i = std::min((int) f, 4095);
        const float e = lut[i] + (lut[i + 1] - lut[i]) * (f - i) + d;
        return (uint8_t) clampf(e + 0.5f, 0.f, 255.f);
    };
    parallelFor(oh, [&](int a, int b) {
        for (int y = a; y < b; ++y) {
            uint8_t* o = out + (size_t) y * stride;
            const int ry = y + oy0;
            for (int x = 0; x < ow; ++x) {
                const int rx = x + ox0;
                int sx, sy;
                switch (rotation) {
                    case 90: sx = ry; sy = h - 1 - rx; break;
                    case 180: sx = w - 1 - rx; sy = h - 1 - ry; break;
                    case 270: sx = w - 1 - ry; sy = rx; break;
                    default: sx = rx; sy = ry; break;
                }
                const size_t i = (size_t) sy * w + sx;
                const float d = (dither[(y & 3) * 4 + (x & 3)] + 0.5f) / 16.f - 0.5f;
                o[4 * x + 0] = enc(img.r.d[i], d);
                o[4 * x + 1] = enc(img.g.d[i], d);
                o[4 * x + 2] = enc(img.b.d[i], d);
                o[4 * x + 3] = 255;
            }
        }
    });
}

}  // namespace lr
