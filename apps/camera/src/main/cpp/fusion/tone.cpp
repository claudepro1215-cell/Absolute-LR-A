// Scene analysis, exposure and local tone mapping.
//
// Everything is solved on a small linear picture of the scene (1/8 of the raw size, built from the merged
// guide, so highlights recovered from short exposures are present). The result is a gain field expressed as
// a local linear function of log-luminance, which follows edges when applied at full resolution.
#include "colorspace.h"
#include "fusion.h"
#include "pool.h"

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

constexpr float kEps = 1.f / 4096.f;

void boxLow(const Plane& s, Plane* o, int r) {
    const int w = s.w, h = s.h;
    Plane t(w, h);
    o->resize(w, h);
    const float k = 1.f / (2 * r + 1);
    for (int y = 0; y < h; ++y) {
        const float* p = s.row(y);
        float* d = t.row(y);
        double a = 0;
        for (int x = -r; x <= r; ++x) a += p[clampi(x, 0, w - 1)];
        for (int x = 0; x < w; ++x) { d[x] = (float) (a * k); a += p[std::min(x + r + 1, w - 1)] - p[std::max(x - r, 0)]; }
    }
    std::vector<double> acc((size_t) w, 0.0);
    for (int y = -r; y <= r; ++y) { const float* p = t.row(clampi(y, 0, h - 1)); for (int x = 0; x < w; ++x) acc[(size_t) x] += p[x]; }
    for (int y = 0; y < h; ++y) {
        float* d = o->row(y);
        const float *a = t.row(std::min(y + r + 1, h - 1)), *b = t.row(std::max(y - r, 0));
        for (int x = 0; x < w; ++x) { d[x] = (float) (acc[(size_t) x] * k); acc[(size_t) x] += a[x] - b[x]; }
    }
}

/** Guided filter coefficients: p ≈ a·I + b in every window. */
void guidedCoeffs(const Plane& I, const Plane& p, int r, float eps, Plane* a, Plane* b) {
    const size_t n = (size_t) I.w * I.h;
    Plane mI, mp, mII, mIp, t(I.w, I.h);
    boxLow(I, &mI, r); boxLow(p, &mp, r);
    for (size_t i = 0; i < n; ++i) t.d[i] = I.d[i] * I.d[i];
    boxLow(t, &mII, r);
    for (size_t i = 0; i < n; ++i) t.d[i] = I.d[i] * p.d[i];
    boxLow(t, &mIp, r);
    Plane a0(I.w, I.h), b0(I.w, I.h);
    for (size_t i = 0; i < n; ++i) {
        const float v = std::max(mII.d[i] - mI.d[i] * mI.d[i], 0.f), c = mIp.d[i] - mI.d[i] * mp.d[i];
        a0.d[i] = c / (v + eps);
        b0.d[i] = mp.d[i] - a0.d[i] * mI.d[i];
    }
    boxLow(a0, a, r); boxLow(b0, b, r);
}

Plane down(const Plane& s) {
    const int w = std::max(1, (s.w + 1) / 2), h = std::max(1, (s.h + 1) / 2);
    Plane t(w, s.h), o(w, h);
    for (int y = 0; y < s.h; ++y) {
        const float* p = s.row(y);
        float* d = t.row(y);
        for (int x = 0; x < w; ++x) {
            const int c = std::min(2 * x, s.w - 1);
            d[x] = 0.0625f * (p[std::max(c - 2, 0)] + p[std::min(c + 2, s.w - 1)]) + 0.25f * (p[std::max(c - 1, 0)] + p[std::min(c + 1, s.w - 1)]) + 0.375f * p[c];
        }
    }
    for (int y = 0; y < h; ++y) {
        const int c = std::min(2 * y, s.h - 1);
        const float *a = t.row(std::max(c - 2, 0)), *b = t.row(std::max(c - 1, 0)), *m = t.row(c), *e = t.row(std::min(c + 1, s.h - 1)), *f = t.row(std::min(c + 2, s.h - 1));
        float* d = o.row(y);
        for (int x = 0; x < w; ++x) d[x] = 0.0625f * (a[x] + f[x]) + 0.25f * (b[x] + e[x]) + 0.375f * m[x];
    }
    return o;
}

Plane up(const Plane& s, int w, int h) {
    Plane o(w, h);
    for (int y = 0; y < h; ++y) {
        const float fy = std::min(y * 0.5f, (float) (s.h - 1));
        const int y0 = (int) fy, y1 = std::min(y0 + 1, s.h - 1);
        const float ty = fy - y0;
        const float *a = s.row(y0), *b = s.row(y1);
        float* d = o.row(y);
        for (int x = 0; x < w; ++x) {
            const float fx = std::min(x * 0.5f, (float) (s.w - 1));
            const int x0 = (int) fx, x1 = std::min(x0 + 1, s.w - 1);
            const float tx = fx - x0;
            d[x] = (a[x0] * (1 - tx) + a[x1] * tx) * (1 - ty) + (b[x0] * (1 - tx) + b[x1] * tx) * ty;
        }
    }
    return o;
}

inline float display(float v) { return std::pow(clampf(v, 0.f, 1.f), 1.f / 2.2f); }

/** Exposure fusion (Mertens) of virtual exposures of one linear luminance plane; display-encoded result. */
/**
 * Where the brightest part of a scene should land before the curve (0.88 of the screen, which still tells a cloud from another). What is
 * above asks for a shorter exposure, only there. With 1.8, which the curve allows, a picture burnt twice as much as those of the cameras.
 */
constexpr float kLit = 0.9f;

Plane fuse(const Plane& Y, float gain, const std::vector<float>& stops, bool photo) {
    const size_t n = (size_t) Y.w * Y.h, K = stops.size();
    std::vector<Plane> E(K, Plane(Y.w, Y.h)), W(K, Plane(Y.w, Y.h));
    for (size_t k = 0; k < K; ++k) {
        // the exposure of the scene is the photo; the others only lend what it cannot show, or all the contrast would go
        const float g = gain * std::exp2(stops[k]), pref = stops[k] == 0.f ? (photo ? 3.f : 1.25f) : 1.f;
        for (size_t i = 0; i < n; ++i) {
            const float e = photo ? encodeSrgb(Film::at(Y.d[i] * g)) : display(Y.d[i] * g), q = (e - 0.5f) / 0.2f;
            E[k].d[i] = e;
            W[k].d[i] = pref * std::exp(-0.5f * q * q) + 1e-4f;
        }
    }
    for (size_t i = 0; i < n; ++i) { float s = 0; for (size_t k = 0; k < K; ++k) s += W[k].d[i]; for (size_t k = 0; k < K; ++k) W[k].d[i] /= s; }
    if (K == 1) return E[0];
    std::vector<Plane> acc;
    for (size_t k = 0; k < K; ++k) {
        std::vector<Plane> pe{std::move(E[k])}, pw{std::move(W[k])};
        while (std::min(pe.back().w, pe.back().h) > 6) { pe.push_back(down(pe.back())); pw.push_back(down(pw.back())); }
        if (acc.empty()) for (const Plane& p : pe) acc.emplace_back(p.w, p.h);
        for (size_t l = 0; l < pe.size(); ++l) {
            Plane& o = acc[l];
            const size_t m = (size_t) o.w * o.h;
            if (l + 1 < pe.size()) {
                const Plane u = up(pe[l + 1], o.w, o.h);
                for (size_t i = 0; i < m; ++i) o.d[i] += pw[l].d[i] * (pe[l].d[i] - u.d[i]);
            } else {
                for (size_t i = 0; i < m; ++i) o.d[i] += pw[l].d[i] * pe[l].d[i];
            }
        }
    }
    for (size_t l = acc.size() - 1; l > 0; --l) {
        const Plane u = up(acc[l], acc[l - 1].w, acc[l - 1].h);
        for (size_t i = 0; i < u.d.size(); ++i) acc[l - 1].d[i] += u.d[i];
    }
    for (size_t i = 0; i < n; ++i) acc[0].d[i] = clampf(acc[0].d[i], 0.f, 1.f);
    return std::move(acc[0]);
}

float percentile(std::vector<float>& v, float p) {
    if (v.empty()) return 0;
    const size_t k = std::min(v.size() - 1, (size_t) (p * (float) (v.size() - 1)));
    std::nth_element(v.begin(), v.begin() + (long) k, v.end());
    return v[k];
}

/** Metering weights: centre-weighted, faces first. */
Plane meterWeights(int w, int h, const int* faces, int nf) {
    Plane m(w, h);
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) {
            const float dx = (x - 0.5f * w) / (0.5f * w), dy = (y - 0.5f * h) / (0.5f * h);
            m.row(y)[x] = 1.f + 1.5f * std::exp(-2.f * (dx * dx + dy * dy));
        }
    for (int f = 0; f < nf; ++f)
        for (int y = clampi(faces[f * 4 + 1] / 8, 0, h - 1); y <= clampi(faces[f * 4 + 3] / 8, 0, h - 1); ++y)
            for (int x = clampi(faces[f * 4] / 8, 0, w - 1); x <= clampi(faces[f * 4 + 2] / 8, 0, w - 1); ++x) m.row(y)[x] += 8.f;
    return m;
}

}  // namespace

Rgb lowScene(const Guide& g, const SensorMeta& s, const Params& p, Plane* burnt) {
    const int lw = std::max(1, g.rgb.g.w / 4), lh = std::max(1, g.rgb.g.h / 4);
    *burnt = Plane(lw, lh);
    Rgb o{Plane(lw, lh), Plane(lw, lh), Plane(lw, lh)};
    float m[9];
    renderMatrix(s, p, m);
    Pool::get().ranges(lh, 4, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y)
            for (int x = 0; x < lw; ++x) {
                float r = 0, gg = 0, b = 0;
                int cl[3] = {0, 0, 0};
                for (int j = 0; j < 4; ++j) {
                    const float *pr = g.rgb.r.row(4 * y + j) + 4 * x, *pg = g.rgb.g.row(4 * y + j) + 4 * x, *pb = g.rgb.b.row(4 * y + j) + 4 * x;
                    for (int i = 0; i < 4; ++i) { r += pr[i]; gg += pg[i]; b += pb[i]; }
                    for (int k = 0; k < 3; ++k) { const uint8_t* c = g.clipped[k].row(4 * y + j) + 4 * x; cl[k] += c[0] + c[1] + c[2] + c[3]; }
                }
                r *= 0.0625f; gg *= 0.0625f; b *= 0.0625f;
                constexpr float full = 1.f / (16.f * 255.f);
                burnt->row(y)[x] = cl[0] | cl[1] | cl[2] ? recoverColour(cl[0] * full, cl[1] * full, cl[2] * full, &r, &gg, &b) : 0.f;
                o.r.row(y)[x] = std::max(0.f, m[0] * r + m[1] * gg + m[2] * b);
                o.g.row(y)[x] = std::max(0.f, m[3] * r + m[4] * gg + m[5] * b);
                o.b.row(y)[x] = std::max(0.f, m[6] * r + m[7] * gg + m[8] * b);
            }
    });
    return o;
}

Regions findRegions(const Guide& g, const Rgb& low, const FrameMeta& ref, int rotation, const int* faces, int nf, Stats* st) {
    const int w = low.g.w, h = low.g.h;
    Regions R{Plane(w, h), Plane(w, h), Plane(w, h)};
    std::vector<float> lum;
    lum.reserve((size_t) w * h);
    for (size_t i = 0; i < low.g.d.size(); ++i) lum.push_back(kP3Lum[0] * low.r.d[i] + kP3Lum[1] * low.g.d[i] + kP3Lum[2] * low.b.d[i]);
    const float p90 = std::max(percentile(lum, 0.90f), 1e-5f), k = 0.62f / p90;
    Plane sky(w, h), tex(w, h);
    const Oklab& ok = oklab();
    Pool::get().ranges(h, 4, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y)
            for (int x = 0; x < w; ++x) {
                // texture: relative spread of the 4×4 quads behind this pixel, above what noise explains
                float m = 0, v = 0, wsum = 0;
                for (int j = 0; j < 4; ++j)
                    for (int i = 0; i < 4; ++i) { const float q = std::max(g.rgb.g.row(4 * y + j)[4 * x + i], 0.f); m += q; v += q * q; wsum += g.weight.row(4 * y + j)[4 * x + i]; }
                m *= 0.0625f; v = v * 0.0625f - m * m;
                const float nv = 0.5f * (ref.noiseS * m + ref.noiseO) * 16.f / std::max(wsum, 1.f);
                const float rel = std::sqrt(std::max(v - 1.5f * nv, 0.f)) / (m + 0.01f);
                tex.row(y)[x] = rel;
                float rgb[3] = {low.r.row(y)[x] * k, low.g.row(y)[x] * k, low.b.row(y)[x] * k}, lab[3];
                ok.from(rgb, lab);
                const float L = lab[0], C = std::sqrt(lab[1] * lab[1] + lab[2] * lab[2]);
                const float smooth = 1.f - smoothstep(0.05f, 0.14f, rel);
                const float blue = hueLobe(lab[1], lab[2], C, 252.f, 4) * smoothstep(0.018f, 0.05f, C) * smoothstep(0.25f, 0.42f, L);
                const float white = smoothstep(0.80f, 0.95f, L) * (1.f - smoothstep(0.03f, 0.07f, C));
                sky.row(y)[x] = std::max(blue, 0.85f * white) * smooth;
                R.foliage.row(y)[x] = hueLobe(lab[1], lab[2], C, 122.f, 5) * smoothstep(0.035f, 0.08f, C) * smoothstep(0.10f, 0.22f, L) * smoothstep(0.02f, 0.07f, rel);
                R.skin.row(y)[x] = 0;
            }
    });
    // sky must be connected to the top edge of the picture (depends on how the phone was held)
    std::vector<int> stack;
    std::vector<uint8_t> seen((size_t) w * h, 0);
    auto push = [&](int x, int y, float t) {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        const size_t i = (size_t) y * w + x;
        if (!seen[i] && sky.d[i] > t) { seen[i] = 1; stack.push_back((int) i); }
    };
    const int band = std::max(1, (rotation == 90 || rotation == 270 ? w : h) / 16);
    for (int b = 0; b < band; ++b) {
        if (rotation == 0) for (int x = 0; x < w; ++x) push(x, b, 0.45f);
        else if (rotation == 180) for (int x = 0; x < w; ++x) push(x, h - 1 - b, 0.45f);
        else if (rotation == 90) for (int y = 0; y < h; ++y) push(b, y, 0.45f);
        else for (int y = 0; y < h; ++y) push(w - 1 - b, y, 0.45f);
    }
    size_t area = 0;
    while (!stack.empty()) {
        const int i = stack.back(), x = i % w, y = i / w;
        stack.pop_back(); ++area;
        push(x + 1, y, 0.30f); push(x - 1, y, 0.30f); push(x, y + 1, 0.30f); push(x, y - 1, 0.30f);
    }
    const bool real = area > (size_t) w * h / 40;
    for (size_t i = 0; i < seen.size(); ++i) R.sky.d[i] = real && seen[i] ? smoothstep(0.25f, 0.6f, sky.d[i]) : 0.f;
    for (int f = 0; f < nf; ++f) {
        const float cx = 0.5f * (faces[f * 4] + faces[f * 4 + 2]) / 8, cy = 0.5f * (faces[f * 4 + 1] + faces[f * 4 + 3]) / 8;
        const float rx = std::max(1.f, 0.72f * (faces[f * 4 + 2] - faces[f * 4]) / 8), ry = std::max(1.f, 0.78f * (faces[f * 4 + 3] - faces[f * 4 + 1]) / 8);
        for (int y = clampi((int) (cy - 1.6f * ry), 0, h - 1); y <= clampi((int) (cy + 1.6f * ry), 0, h - 1); ++y)
            for (int x = clampi((int) (cx - 1.6f * rx), 0, w - 1); x <= clampi((int) (cx + 1.6f * rx), 0, w - 1); ++x) {
                const float d = std::sqrt((x - cx) * (x - cx) / (rx * rx) + (y - cy) * (y - cy) / (ry * ry));
                float rgb[3] = {low.r.row(y)[x] * k, low.g.row(y)[x] * k, low.b.row(y)[x] * k}, lab[3];
                ok.from(rgb, lab);
                const float C = std::sqrt(lab[1] * lab[1] + lab[2] * lab[2]);
                const float s = (1.f - smoothstep(0.8f, 1.5f, d)) * hueLobe(lab[1], lab[2], C, 55.f, 3) * smoothstep(0.012f, 0.035f, C);
                R.skin.row(y)[x] = std::max(R.skin.row(y)[x], s);
            }
    }
    for (Plane* p : {&R.sky, &R.foliage, &R.skin}) { Plane t; boxLow(*p, &t, 1); *p = std::move(t); }
    if (st) {
        double a = 0, b = 0, c = 0, d = 0;
        for (size_t i = 0; i < tex.d.size(); ++i) { a += R.sky.d[i]; b += R.foliage.d[i]; c += R.skin.d[i]; d += tex.d[i] > 0.12f; }
        const double q = 100.0 / (double) tex.d.size();
        st->skyPct = (float) (a * q); st->foliagePct = (float) (b * q); st->skinPct = (float) (c * q); st->detailPct = (float) (d * q);
    }
    return R;
}

/** Brightness (centre-weighted log-average luminance) of the finished picture, looked up on the small scene. */
float renderedKey(const Rgb& low, const Plane& burnt, const ToneMap& t, const LookLut& lut, const Plane& mw, const float* lum) {
    const int w = low.g.w, h = low.g.h;
    std::vector<double> num((size_t) h, 0.0), den((size_t) h, 0.0);
    Pool::get().ranges(h, 8, [&](int y0, int y1) {
        std::vector<float> r((size_t) w), g((size_t) w), b((size_t) w), o((size_t) w * 3);
        for (int y = y0; y < y1; ++y) {
            for (int x = 0; x < w; ++x) {
                const float R = low.r.row(y)[x], G = low.g.row(y)[x], B = low.b.row(y)[x];
                const float k = fastExp2(t.a.row(y)[x] * fastLog2(toneNorm(R, G, B) + kEps) + t.b.row(y)[x]);
                r[(size_t) x] = R * k; g[(size_t) x] = G * k; b[(size_t) x] = B * k;
                burntToWhite(burnt.row(y)[x], &r[(size_t) x], &g[(size_t) x], &b[(size_t) x]);
            }
            lut.apply(r.data(), g.data(), b.data(), nullptr, o.data(), w);
            for (int x = 0; x < w; ++x) {
                const float* c = &o[(size_t) x * 3];
                const float l = lum[0] * decodeSrgb(c[0]) + lum[1] * decodeSrgb(c[1]) + lum[2] * decodeSrgb(c[2]);
                num[(size_t) y] += mw.row(y)[x] * std::log(std::max(l, 1e-4f)); den[(size_t) y] += mw.row(y)[x];
            }
        }
    });
    double a = 0, b = 0;
    for (int y = 0; y < h; ++y) { a += num[(size_t) y]; b += den[(size_t) y]; }
    return (float) std::exp(a / b);
}

ToneMap solveTone(const Guide& g, const Rgb& low, const Plane& burnt, const FrameMeta& ref, const Params& p, const LookLut& lut, const int* faces, int nf, Stats* st) {
    const int w = low.g.w, h = low.g.h;
    const size_t n = (size_t) w * h;
    Plane Y(w, h), I(w, h);
    for (size_t i = 0; i < n; ++i) { Y.d[i] = toneNorm(low.r.d[i], low.g.d[i], low.b.d[i]); I.d[i] = fastLog2(Y.d[i] + kEps); }
    const Plane mw = meterWeights(w, h, faces, nf);
    std::vector<float> v(Y.d.begin(), Y.d.begin() + (long) n);
    const bool photo = p.look != kNeutral;
    const float* lum = p.wide ? kP3Lum : kSrgbLum;
    const float lo = percentile(v, 0.04f), p15 = percentile(v, 0.15f), p97 = percentile(v, 0.97f), hi = percentile(v, 0.997f);
    double ls = 0, ws = 0, clip = 0;
    for (size_t i = 0; i < n; ++i) { ls += mw.d[i] * std::log(std::max(Y.d[i] * p.exposureGain, 1e-4f)); ws += mw.d[i]; clip += Y.d[i] * p.exposureGain >= 1.f; }
    const float key = (float) std::exp(ls / ws);

    // how far shadows can be lifted before the remaining noise shows
    double wsum = 0;
    for (float q : g.weight.d) wsum += q;
    const float frames = std::max(1.f, (float) (wsum / (double) g.weight.d.size()));
    const float sigLo = std::sqrt((ref.noiseS * lo + ref.noiseO) / frames) / std::max(lo, 1e-6f);
    const float room = clampf(1.25f - 1.6f * sigLo, 0.25f, 1.f);

    auto stopsFor = [&](float gain) {
        const float upS = clampf(std::log2(std::max(hi * gain, 1e-5f) / (photo ? kLit : 0.88f)), 0.f, 4.f);
        // Shadows are part of a photograph: only what would be lost in black is opened, and only if there is a good piece of it
        const float dnS = photo ? clampf(std::log2(0.030f / std::max(p15 * gain, 1e-6f)), 0.f, 2.6f) * clampf(p.hdr, 0.f, 1.f) * room
                                : clampf(std::log2(0.055f / std::max(lo * gain, 1e-6f)), 0.f, 3.2f) * clampf(p.hdr, 0.f, 1.f) * room;
        std::vector<float> s{0.f};
        if (upS > 0.08f) { const int k = std::max(1, (int) std::ceil(upS / 1.6f)); for (int i = 1; i <= k; ++i) s.push_back(-upS * i / k); }
        if (dnS > 0.08f) { const int k = std::max(1, (int) std::ceil(dnS / 1.6f)); for (int i = 1; i <= k; ++i) s.push_back(dnS * i / k); }
        return s;
    };
    auto solve = [&](float gain) {
        const std::vector<float> stops = stopsFor(gain);
        const Plane F = fuse(Y, gain, stops, photo);
        ToneMap t;
        t.gain = gain;
        Plane G(w, h);
        // blacks: the ratio is meaningless where the scene has no light; keep the gain of the darkest readable level
        const float gmax = fastLog2(gain) + *std::max_element(stops.begin(), stops.end()) + 0.4f;
        for (size_t i = 0; i < n; ++i) G.d[i] = std::min(fastLog2(photo ? std::max(decodeSrgb(F.d[i]), 1e-5f) : std::pow(std::max(F.d[i], 0.004f), 2.2f)) - fastLog2(std::max(Y.d[i], 1e-6f)), gmax);
        guidedCoeffs(I, G, 3, 0.06f, &t.a, &t.b);
        return t;
    };

    float gain = p.exposureGain;
    ToneMap t;
    // What this scene asks for by itself: the brightness that the photos of real cameras have (0.47 of the screen, centre-weighted, by
    // the same twenty), less as the light falls, because a night has to look like a night, but one that can be seen.
    float own = gain;
    if (photo && p.keyTarget > 0.f) {
        const float want = 0.47f - 0.15f * smoothstep(7.f, -2.f, p.light);
        auto shown = [&](float g) { double a = 0, b = 0; for (size_t i = 0; i < n; ++i) { a += mw.d[i] * encodeSrgb(Film::at(Y.d[i] * g)); b += mw.d[i]; } return (float) (a / b); };
        const float ev = std::exp2(p.bias), base = p.exposureGain / ev;   // what the camera would have done without the person's correction
        float a = base * 0.5f, b = base * 8.f;
        for (int it = 0; it < 12; ++it) { const float m = std::sqrt(a * b); (shown(m) < want ? a : b) = m; }
        own = std::sqrt(a * b);
        // a black cat is not a grey one: beyond two stops from what the camera measured, only part of the way
        const float far = std::log2(own / base), most = 2.f;
        if (far > most) own = base * std::exp2(most + 0.4f * (far - most));
        // and never at the price of burning what is lit: past white there is only what the local step can bring back
        own = ev * std::min(own, std::max(base, 4.f * Film::white / std::max(p97, 1e-5f)));
    }
    if (p.previewKey > 0.f) {
        // Match the viewfinder: find the exposure whose finished picture (tone and look included) is as bright as
        // what was on screen when the shutter was pressed.
        const float target = clampf(p.previewKey, 0.004f, 0.85f), lim0 = p.exposureGain * 0.35f, lim1 = p.exposureGain * 6.f;
        float power = 1.f;
        for (int it = 0; it < 7; ++it) {
            t = solve(gain);
            const float k = renderedKey(low, burnt, t, lut, mw, lum), f = target / std::max(k, 1e-5f);
            if (std::fabs(f - 1.f) < 0.03f) break;
            const float next = clampf(gain * clampf(std::pow(f, power), 0.4f, 2.5f), lim0, lim1);
            if (next == gain) break;
            gain = next;
        }
        if (photo && p.keyTarget > 0.f) {
            // By day the viewfinder is what was wanted. In the dark it is a poor guide: it lives on 1/30 s frames, and the photo has
            // gathered many times that light. It then only says that nothing should come out darker than it was seen.
            const float trust = std::max(p.trust, 0.35f + 0.40f * smoothstep(3.f, 9.f, p.light));
            const float mixed = std::exp2(trust * std::log2(gain) + (1.f - trust) * std::log2(own));
            gain = std::max(mixed, gain * 0.87f);
        }
        gain *= std::exp2(p.evComp);
    } else {
        if (photo && p.keyTarget > 0.f) {
            gain = own;
        } else if (p.keyTarget > 0.f) {
            // No viewfinder reading: bring the key towards the target, but never push a dark scene to grey.
            float a = clampf(p.keyTarget / std::max(key, 1e-4f), 0.7f, 2.5f);
            if (a > 1.f) a = std::max(1.f, std::min(a, 0.9f / std::max(p97 * p.exposureGain, 1e-4f)));
            gain *= a;
        }
        gain *= std::exp2(p.evComp);
    }
    if (t.a.empty() || t.gain != gain) t = solve(gain);
    Plane ba, bb;
    guidedCoeffs(I, I, 6, 0.35f, &ba, &bb);
    t.base = Plane(w, h);
    for (size_t i = 0; i < n; ++i) t.base.d[i] = ba.d[i] * I.d[i] + bb.d[i];
    t.hdrStops = clampf(std::log2(std::max(hi * gain / (photo ? 1.25f : 1.f), 1e-5f)), 0.f, 2.3f);
    if (st) {
        st->aeGain = gain / p.exposureGain;
        st->sceneKey = key;
        st->finalKey = renderedKey(low, burnt, t, lut, mw, lum);
        st->clippedPct = (float) (100.0 * clip / (double) n);
        st->highlightStops = std::log2(std::max(g.maxLevel, 1.f));
        st->hdrBoostStops = t.hdrStops;
    }
    return t;
}

float lightFaces(const Rgb& low, const Regions& reg, float most, ToneMap* t) {
    const int w = low.g.w, h = low.g.h;
    double sum = 0, n = 0;
    for (size_t i = 0; i < reg.skin.d.size(); ++i) {
        const float m = reg.skin.d[i];
        if (m < 0.3f) continue;
        const float y = fastLog2(toneNorm(low.r.d[i], low.g.d[i], low.b.d[i]) + kEps);
        sum += m * (t->a.d[i] * y + t->b.d[i] + y); n += m;   // log2 of the finished brightness
    }
    if (n < 12) return 0;
    const float now = (float) (sum / n), lift = clampf(0.8f * (-2.6f - now), 0.f, most);   // 2^−2.6 = 16 %: skin of middle tone, well lit
    if (lift < 0.05f) return 0;
    // wide and soft, or it would be seen as a patch
    Plane m = reg.skin;
    for (int k = 0; k < 3; ++k) { Plane q; boxLow(m, &q, std::max(2, std::min(w, h) / 40)); m = std::move(q); }
    for (size_t i = 0; i < m.d.size(); ++i) t->b.d[i] += lift * smoothstep(0.f, 0.55f, m.d[i]);
    return lift;
}

}  // namespace lrf
