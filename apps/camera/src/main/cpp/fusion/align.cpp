// Sub-pixel burst alignment.
//
// Frames are compared on a half-resolution grey image (low-pass of the mosaic), divided by their
// exposure and passed through a square root so that sensor noise has σ = 1 everywhere. A tile search
// over five pyramid levels finds whole-pixel motion; Lucas-Kanade iterations with six-tap interpolation
// refine it to a few hundredths of a pixel. Tiles without texture cannot be measured, so each result is
// combined with a robust affine model of the camera shake, weighted by how much the tile actually knows
// in each direction (its structure tensor).
#include "fusion.h"
#include "pool.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>

namespace lrf {

namespace {

constexpr int kStep = 32;      // raw px between tile centres
constexpr int kLevels = 5;

Plane downBox(const Plane& s) {
    Plane d(std::max(1, s.w / 2), std::max(1, s.h / 2));
    Pool::get().ranges(d.h, 16, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* a = s.row(std::min(2 * y, s.h - 1));
            const float* b = s.row(std::min(2 * y + 1, s.h - 1));
            float* o = d.row(y);
            const int n = std::min(d.w, s.w / 2);
            for (int x = 0; x < n; ++x) o[x] = 0.25f * (a[2 * x] + a[2 * x + 1] + b[2 * x] + b[2 * x + 1]);
            for (int x = n; x < d.w; ++x) o[x] = a[s.w - 1];
        }
    });
    return d;
}

struct GreyModel { float S, O, clip; };

/**
 * Half-res grey in units of its own noise σ. Each value averages 4×4 raw pixels with weights [1 3 3 1]/8 per axis (every
 * CFA colour counts the same): fine stripes that a plain 2×2 mean would alias into false motion are filtered out first.
 *
 * With different exposures every sample is cut where the longest frame saturates. Cutting the average is not enough: a
 * wall whose green is burnt in one frame and not in the other would have another brightness, and with it other edges.
 */
Plane greyOf(const Burst& b, const Burst::Frame& f, const SensorMeta& s, const GreyModel& gm) {
    const int w = b.w, gw = b.w / 2, gh = b.h / 2;
    float k[4], o[4], cut[4];
    for (int i = 0; i < 4; ++i) {
        const float range = std::max(1.f, s.white - s.black[i]);
        k[i] = 0.25f / range / f.m.ev;
        o[i] = s.black[i] * k[i];
        cut[i] = s.black[i] + gm.clip * f.m.ev * range;
    }
    const float c = gm.O / gm.S, scale = 6.4f / std::sqrt(gm.S);  // σ of the mean = 0.3125·σ of a raw pixel
    Plane g(gw, gh);
    Pool::get().ranges(gh, 16, [&](int y0, int y1) {
        // horizontal pass of one raw row: pair means at the quad positions
        auto line = [&](int y, float* t) {
            const int r = y & 1;
            const uint16_t* p = f.px.data() + (size_t) y * w;
            const float k0 = k[2 * r], k1 = k[2 * r + 1], off = o[2 * r] + o[2 * r + 1], c0 = cut[2 * r], c1 = cut[2 * r + 1];
            for (int x = 1; x < gw - 1; ++x)
                t[x] = k0 * 0.25f * (3.f * std::min((float) p[2 * x], c0) + std::min((float) p[2 * x + 2], c0)) + k1 * 0.25f * (std::min((float) p[2 * x - 1], c1) + 3.f * std::min((float) p[2 * x + 1], c1)) - off;
            for (int x : {0, gw - 1}) t[x] = k0 * std::min((float) p[2 * x], c0) + k1 * std::min((float) p[2 * x + 1], c1) - off;
        };
        const int first = 2 * y0 - 1, last = 2 * y1 + 1;  // raw rows of this band (reflected at the borders, parity kept)
        std::vector<float> t((size_t) (last - first) * gw);
        for (int y = first; y < last; ++y) line(y < 0 ? y + 2 : y >= 2 * gh ? y - 2 : y, &t[(size_t) (y - first) * gw]);
        for (int y = y0; y < y1; ++y) {
            const float* q = &t[(size_t) (2 * y - 1 - first) * gw];
            float* d = g.row(y);
            for (int x = 0; x < gw; ++x) {
                const float v = 0.25f * (q[x] + q[x + 3 * gw]) + 0.75f * (q[x + gw] + q[x + 2 * gw]);
                d[x] = scale * std::sqrt(std::max(v, 0.f) + c);
            }
        }
    });
    return g;
}

/** [1 2 1]² low-pass, rescaled so that noise keeps σ = 1. */
Plane soften(const Plane& s) {
    Plane d(s.w, s.h);
    constexpr float k = 1.f / 6.f;  // (1/16) / (3/8)
    Pool::get().ranges(s.h, 16, [&](int y0, int y1) {
        std::vector<float> t((size_t) s.w);
        for (int y = y0; y < y1; ++y) {
            const float *a = s.row(std::max(y - 1, 0)), *b = s.row(y), *c = s.row(std::min(y + 1, s.h - 1));
            for (int x = 0; x < s.w; ++x) t[(size_t) x] = a[x] + 2.f * b[x] + c[x];
            float* o = d.row(y);
            for (int x = 1; x + 1 < s.w; ++x) o[x] = k * (t[(size_t) x - 1] + 2.f * t[(size_t) x] + t[(size_t) x + 1]);
            o[0] = k * (3.f * t[0] + t[1]);
            o[s.w - 1] = k * (3.f * t[(size_t) s.w - 1] + t[(size_t) s.w - 2]);
        }
    });
    return d;
}

std::vector<Plane> pyramid(Plane&& g) {
    std::vector<Plane> p;
    p.push_back(std::move(g));
    for (int k = 1; k < kLevels; ++k) {
        if (std::min(p.back().w, p.back().h) < 48) break;
        p.push_back(downBox(p.back()));
    }
    return p;
}

float sad16(const Plane& r, const Plane& a, int x0, int y0, int dx, int dy, float limit) {
    constexpr int T = 16;
    float s = 0;
    if (x0 >= 0 && y0 >= 0 && x0 + T <= r.w && y0 + T <= r.h && x0 + dx >= 0 && y0 + dy >= 0 && x0 + dx + T <= a.w && y0 + dy + T <= a.h) {
        for (int y = 0; y < T; ++y) {
            const float* pr = r.row(y0 + y) + x0;
            const float* pa = a.row(y0 + y + dy) + x0 + dx;
            float t = 0;
            for (int x = 0; x < T; ++x) t += std::fabs(pr[x] - pa[x]);
            s += t;
            if ((y & 3) == 3 && s > limit) return s;
        }
        return s;
    }
    for (int y = 0; y < T; ++y) {
        const float* pr = r.row(clampi(y0 + y, 0, r.h - 1));
        const float* pa = a.row(clampi(y0 + y + dy, 0, a.h - 1));
        for (int x = 0; x < T; ++x) s += std::fabs(pr[clampi(x0 + x, 0, r.w - 1)] - pa[clampi(x0 + x + dx, 0, a.w - 1)]);
        if (s > limit) return s;
    }
    return s;
}

struct IntGrid { int nx = 0, ny = 0, step = 8; std::vector<int> dx, dy; };

/** Coarse-to-fine whole-pixel search. Returns offsets at level 0 (half-res px) on the final tile grid. */
IntGrid searchTiles(const std::vector<Plane>& R, const std::vector<Plane>& A, int nx0, int ny0) {
    static const int radius[kLevels] = {1, 1, 2, 2, 4};
    const int top = (int) R.size() - 1;
    IntGrid parent;
    int gdx = 0, gdy = 0;
    for (int k = top; k >= 0; --k) {
        const Plane& r = R[(size_t) k];
        const Plane& a = A[(size_t) k];
        IntGrid g;
        g.step = k == 0 ? kStep / 2 : 8;
        g.nx = k == 0 ? nx0 : std::max(1, (r.w + g.step - 1) / g.step);
        g.ny = k == 0 ? ny0 : std::max(1, (r.h + g.step - 1) / g.step);
        g.dx.assign((size_t) g.nx * g.ny, 0);
        g.dy.assign((size_t) g.nx * g.ny, 0);
        const float penalty = 26.f * std::pow(0.5f, (float) k);  // σ of a level-k pixel is 0.5^k
        const int rad = k == top ? 4 : radius[k];
        Pool::get().run(g.ny, [&](int ty, int) {
            for (int tx = 0; tx < g.nx; ++tx) {
                const int cx = tx * g.step + g.step / 2, cy = ty * g.step + g.step / 2;
                const int x0 = cx - 8, y0 = cy - 8;
                int cdx[6], cdy[6], nc = 0;
                cdx[nc] = 2 * gdx; cdy[nc++] = 2 * gdy;
                float px = 2.f * gdx, py = 2.f * gdy;
                if (k != top) {
                    const float u = (cx * 0.5f) / parent.step - 0.5f, v = (cy * 0.5f) / parent.step - 0.5f;
                    const int u0 = clampi((int) std::floor(u), 0, parent.nx - 1), v0 = clampi((int) std::floor(v), 0, parent.ny - 1);
                    const int u1 = std::min(u0 + 1, parent.nx - 1), v1 = std::min(v0 + 1, parent.ny - 1);
                    const int id[4] = {v0 * parent.nx + u0, v0 * parent.nx + u1, v1 * parent.nx + u0, v1 * parent.nx + u1};
                    const int near = (v - v0 > 0.5f ? 2 : 0) + (u - u0 > 0.5f ? 1 : 0);
                    px = 2.f * parent.dx[(size_t) id[near]]; py = 2.f * parent.dy[(size_t) id[near]];
                    for (int i = 0; i < 4; ++i) { cdx[nc] = 2 * parent.dx[(size_t) id[i]]; cdy[nc++] = 2 * parent.dy[(size_t) id[i]]; }
                }
                auto cost = [&](int dx, int dy, float lim) {
                    const float pen = penalty * std::min(std::fabs(dx - px) + std::fabs(dy - py), 3.f);
                    return sad16(r, a, x0, y0, dx, dy, lim - pen) + pen;
                };
                int bx = cdx[0], by = cdy[0];
                float best = cost(bx, by, 1e30f);
                for (int i = 1; i < nc; ++i) {
                    if (cdx[i] == bx && cdy[i] == by) continue;
                    const float c = cost(cdx[i], cdy[i], best);
                    if (c < best) { best = c; bx = cdx[i]; by = cdy[i]; }
                }
                const int ox = bx, oy = by;
                for (int dy = -rad; dy <= rad; ++dy)
                    for (int dx = -rad; dx <= rad; ++dx) {
                        if (!dx && !dy) continue;
                        const float c = cost(ox + dx, oy + dy, best);
                        if (c < best) { best = c; bx = ox + dx; by = oy + dy; }
                    }
                g.dx[(size_t) ty * g.nx + tx] = bx;
                g.dy[(size_t) ty * g.nx + tx] = by;
            }
        });
        std::vector<int> mx = g.dx, my = g.dy;
        std::nth_element(mx.begin(), mx.begin() + (long) mx.size() / 2, mx.end());
        std::nth_element(my.begin(), my.begin() + (long) my.size() / 2, my.end());
        gdx = mx[mx.size() / 2]; gdy = my[my.size() / 2];
        parent = std::move(g);
    }
    return parent;
}

/** Six-tap windowed sinc (Lanczos 3). A cubic shifts the phase of fine texture by up to 0.3 raw px, which reads as motion. */
struct Taps {
    static constexpr int N = 128;
    float w[N + 1][6];
    Taps() {
        for (int i = 0; i <= N; ++i) {
            const double t = (double) i / N;
            double sum = 0, v[6];
            for (int k = 0; k < 6; ++k) {
                const double x = t - (k - 2), p = 3.14159265358979 * x;
                v[k] = std::fabs(x) < 1e-9 ? 1.0 : std::fabs(x) >= 3 ? 0.0 : 3 * std::sin(p) * std::sin(p / 3) / (p * p);
                sum += v[k];
            }
            for (int k = 0; k < 6; ++k) w[i][k] = (float) (v[k] / sum);
        }
    }
};
inline void sinc6(float t, float* w) {
    static const Taps T;
    const float u = t * Taps::N;
    const int i = std::min((int) u, Taps::N - 1);
    const float f = u - i;
    for (int k = 0; k < 6; ++k) w[k] = T.w[i][k] + (T.w[i + 1][k] - T.w[i][k]) * f;
}

struct Sub { float dx = 0, dy = 0, hxx = 0, hxy = 0, hyy = 0, err = 1e9f, var = 0; bool own = false; /* moves on its own */ };

/**
 * Lucas-Kanade refinement of one tile on the half-res grey (window 24×24). Steps that do not lower the error are shortened.
 * prior > 0 ties the result to the starting point where the tile has nothing to say (along straight edges).
 */
Sub refine(const Plane& R, const Plane& A, int cx, int cy, float sx, float sy, float prior = 0.f) {
    constexpr int W = 24;
    const int x0 = cx - W / 2, y0 = cy - W / 2;
    alignas(32) float ref[W * W], gx[W * W], gy[W * W], tmp[(W + 5) * W], out[W * W];
    const bool inR = x0 >= 3 && y0 >= 3 && x0 + W + 3 <= R.w && y0 + W + 3 <= R.h;
    float pad[(W + 6) * (W + 6)];
    const float* base;
    ptrdiff_t st;
    if (inR) {
        base = R.row(y0) + x0; st = R.w;
    } else {
        for (int y = -3; y < W + 3; ++y) {
            const float* a = R.row(clampi(y0 + y, 0, R.h - 1));
            for (int x = -3; x < W + 3; ++x) pad[(y + 3) * (W + 6) + x + 3] = a[clampi(x0 + x, 0, R.w - 1)];
        }
        base = pad + 3 * (W + 6) + 3; st = W + 6;
    }
    // sixth-order derivative: a plain difference underrates fine texture and tilts the direction of stripes
    constexpr float d1 = 45.f / 60.f, d2 = -9.f / 60.f, d3 = 1.f / 60.f;
    float hxx = 0, hxy = 0, hyy = 0;
    for (int y = 0; y < W; ++y) {
        const float* r = base + y * st;
        float *X = gx + y * W, *Y = gy + y * W;
        for (int x = 0; x < W; ++x) {
            ref[y * W + x] = r[x];
            X[x] = d1 * (r[x + 1] - r[x - 1]) + d2 * (r[x + 2] - r[x - 2]) + d3 * (r[x + 3] - r[x - 3]);
            Y[x] = d1 * (r[x + st] - r[x - st]) + d2 * (r[x + 2 * st] - r[x - 2 * st]) + d3 * (r[x + 3 * st] - r[x - 3 * st]);
        }
        for (int x = 0; x < W; ++x) { hxx += X[x] * X[x]; hxy += X[x] * Y[x]; hyy += Y[x] * Y[x]; }
    }
    const float damp = 0.03f * W * W + prior;
    const float a11 = hxx + damp, a22 = hyy + damp, det = a11 * a22 - hxy * hxy;
    float dx = sx, dy = sy, bestX = sx, bestY = sy, best = 1e30f, fit = 1e30f, ux = 0, uy = 0, len = 1.f;
    for (int it = 0; it < 7; ++it) {
        const int nx = (int) std::floor(dx), ny = (int) std::floor(dy);
        float wx[6], wy[6];
        sinc6(dx - nx, wx); sinc6(dy - ny, wy);
        const int ax = x0 + nx - 2, ay = y0 + ny - 2;
        const bool in = ax >= 0 && ay >= 0 && ax + W + 5 <= A.w && ay + W + 5 <= A.h;
        for (int y = 0; y < W + 5; ++y) {
            const float* p;
            float bp[W + 5];
            if (in) p = A.row(ay + y) + ax;
            else {
                const float* q = A.row(clampi(ay + y, 0, A.h - 1));
                for (int x = 0; x < W + 5; ++x) bp[x] = q[clampi(ax + x, 0, A.w - 1)];
                p = bp;
            }
            float* t = tmp + y * W;
            for (int x = 0; x < W; ++x) t[x] = wx[0] * p[x] + wx[1] * p[x + 1] + wx[2] * p[x + 2] + wx[3] * p[x + 3] + wx[4] * p[x + 4] + wx[5] * p[x + 5];
        }
        float bx = 0, by = 0, err = 0;
        for (int y = 0; y < W; ++y) {
            const float* t = tmp + y * W;
            float* o = out + y * W;
            const float *rr = ref + y * W, *gxr = gx + y * W, *gyr = gy + y * W;
            for (int x = 0; x < W; ++x)
                o[x] = wy[0] * t[x] + wy[1] * t[x + W] + wy[2] * t[x + 2 * W] + wy[3] * t[x + 3 * W] + wy[4] * t[x + 4 * W] + wy[5] * t[x + 5 * W] - rr[x];
            for (int x = 0; x < W; ++x) { bx += gxr[x] * o[x]; by += gyr[x] * o[x]; err += o[x] * o[x]; }
        }
        const float px = dx - sx, py = dy - sy, cost = err + prior * (px * px + py * py);
        bx += prior * px; by += prior * py;
        if (cost < best) {
            best = cost; fit = err; bestX = dx; bestY = dy; len = 1.f;
            ux = clampf(-(a22 * bx - hxy * by) / det, -1.f, 1.f);
            uy = clampf(-(a11 * by - hxy * bx) / det, -1.f, 1.f);
        } else {
            len *= 0.4f;   // overshoot: fine patterns bend the error surface more than the gradients say
            if (len < 0.1f) break;
        }
        if ((std::fabs(ux) + std::fabs(uy)) * len < 0.01f) break;
        dx = clampf(bestX + ux * len, sx - 1.5f, sx + 1.5f);
        dy = clampf(bestY + uy * len, sy - 1.5f, sy + 1.5f);
    }
    // remove the gradient energy that noise alone produces (σ = 1 → ~1 per component)
    const float nb = LRF_KNOB("NB", 1.2f) * W * W;  // expected value plus two standard deviations
    float m1 = 0, m2 = 0;
    for (int i = 0; i < W * W; ++i) { m1 += ref[i]; m2 += ref[i] * ref[i]; }
    Sub s;
    s.var = std::max(0.f, m2 / (W * W) - m1 * m1 / ((float) (W * W) * (W * W)));
    s.dx = bestX; s.dy = bestY; s.err = fit / (W * W);
    s.hxx = std::max(hxx - nb, 0.f); s.hyy = std::max(hyy - nb, 0.f);
    const float lim = std::sqrt(s.hxx * s.hyy);
    s.hxy = clampf(hxy, -lim, lim);
    return s;
}

/** What a tile knows about motion: its structure tensor, with every direction limited so that no tile rules alone. */
struct Info { double xx, xy, yy; };
inline Info informationOf(const Sub& s) {
    const double tr = s.hxx + s.hyy, det = (double) s.hxx * s.hyy - (double) s.hxy * s.hxy;
    const double root = std::sqrt(std::max(0.0, 0.25 * tr * tr - det));
    double l1 = 0.5 * tr + root, l2 = std::max(0.0, 0.5 * tr - root);
    if (l1 < 250) return {0, 0, 0};
    // direction of the strong gradient
    double ux = s.hxy, uy = l1 - s.hxx;
    if (std::fabs(ux) + std::fabs(uy) < 1e-9 * l1) { ux = s.hxx >= s.hyy ? 1 : 0; uy = 1 - ux; }
    const double k = 1.0 / std::hypot(ux, uy);
    ux *= k; uy *= k;
    l2 = std::max(0.0, l2 - 0.03 * l1);   // the staircase of a slanted edge looks like information along it: it is not
    l1 = std::min(l1, 4000.0); l2 = std::min(l2, 4000.0);
    return {l1 * ux * ux + l2 * uy * uy, (l1 - l2) * ux * uy, l1 * uy * uy + l2 * ux * ux};
}

/** Median of one component of the motion, each tile weighted by what it knows about it. */
float informedMedian(const std::vector<Sub>& t, bool horizontal) {
    std::vector<std::pair<float, float>> v;
    double total = 0;
    for (const Sub& s : t) {
        const Info h = informationOf(s);
        const float w = (float) (horizontal ? h.xx : h.yy) / (1.f + 0.2f * s.err);
        if (w > 0) { v.emplace_back(horizontal ? s.dx : s.dy, w); total += w; }
    }
    if (v.empty()) return 0;
    std::sort(v.begin(), v.end());
    double sum = 0;
    for (const auto& q : v) if ((sum += q.second) >= 0.5 * total) return q.first;
    return v.back().first;
}

/**
 * Robust affine fit of the camera shake: d(x,y) = p0 + p1·x + p2·y. Each tile counts with what it knows in each
 * direction. A straight edge only says how far the picture moved across it, but edges that run different ways fix the
 * motion together: a scene of flat walls, or a blown-out one where only a window frame is visible, is still aligned.
 */
bool fitAffine(const std::vector<Sub>& t, int nx, int ny, float mx, float my, double* px, double* py) {
    px[0] = mx; px[1] = px[2] = 0; py[0] = my; py[1] = py[2] = 0;
    std::vector<Info> info(t.size());
    for (size_t i = 0; i < t.size(); ++i) info[i] = informationOf(t[i]);
    double sigma = 2.0;
    for (int it = 0; it < 8; ++it) {
        double A[6][7] = {};
        double sxx = 0, sxy = 0, syy = 0;
        for (int y = 0; y < ny; ++y)
            for (int x = 0; x < nx; ++x) {
                const size_t id = (size_t) y * nx + x;
                const Info& h = info[id];
                const double tr = h.xx + h.yy;
                if (tr <= 0) continue;
                const Sub& s = t[id];
                const double v[3] = {1, (x + 0.5) / nx - 0.5, (y + 0.5) / ny - 0.5};
                const double ex = s.dx - (px[0] + px[1] * v[1] + px[2] * v[2]), ey = s.dy - (py[0] + py[1] * v[1] + py[2] * v[2]);
                const double r2 = (h.xx * ex * ex + 2 * h.xy * ex * ey + h.yy * ey * ey) / (tr * sigma * sigma);
                const double w = 1.0 / ((1 + r2) * (1 + r2)) / (1.0 + 0.2 * s.err);
                const double wx = w * h.xx, wc = w * h.xy, wy = w * h.yy;
                const double bx = wx * s.dx + wc * s.dy, by = wc * s.dx + wy * s.dy;
                for (int i = 0; i < 3; ++i) {
                    for (int j = 0; j < 3; ++j) {
                        const double q = v[i] * v[j];
                        A[i][j] += wx * q; A[i][j + 3] += wc * q; A[i + 3][j] += wc * q; A[i + 3][j + 3] += wy * q;
                    }
                    A[i][6] += v[i] * bx; A[i + 3][6] += v[i] * by;
                }
                sxx += wx; sxy += wc; syy += wy;
            }
        const double tr = sxx + syy, root = std::sqrt(std::max(0.0, 0.25 * tr * tr - (sxx * syy - sxy * sxy)));
        if (0.5 * tr + root < 1500) return false;
        // where nothing can be measured the answer is the usual motion of the frame, without rotation or stretching
        const double still = 100.0, flat = 0.0016 * 0.5 * tr + 50.0;
        A[0][0] += still; A[0][6] += still * mx; A[3][3] += still; A[3][6] += still * my;
        for (int i : {1, 2, 4, 5}) A[i][i] += flat;
        for (int i = 0; i < 6; ++i) {
            int p = i;
            for (int r = i + 1; r < 6; ++r) if (std::fabs(A[r][i]) > std::fabs(A[p][i])) p = r;
            if (std::fabs(A[p][i]) < 1e-12) return false;
            if (p != i) for (int c = 0; c < 7; ++c) std::swap(A[i][c], A[p][c]);
            for (int r = 0; r < 6; ++r) if (r != i) { const double f = A[r][i] / A[i][i]; for (int c = i; c < 7; ++c) A[r][c] -= f * A[i][c]; }
        }
        for (int i = 0; i < 3; ++i) { px[i] = A[i][6] / A[i][i]; py[i] = A[i + 3][6] / A[i + 3][i + 3]; }
        sigma = std::max(0.25, sigma * 0.6);
    }
    return true;
}

}  // namespace

void Flow::at(float x, float y, float* fx, float* fy) const {
    const float u = clampf(x / step - 0.5f, 0.f, (float) (nx - 1)), v = clampf(y / step - 0.5f, 0.f, (float) (ny - 1));
    const int u0 = (int) u, v0 = (int) v, u1 = std::min(u0 + 1, nx - 1), v1 = std::min(v0 + 1, ny - 1);
    const float tu = u - u0, tv = v - v0;
    auto s = [&](const std::vector<float>& d) {
        const float a = d[(size_t) v0 * nx + u0] * (1 - tu) + d[(size_t) v0 * nx + u1] * tu;
        const float b = d[(size_t) v1 * nx + u0] * (1 - tu) + d[(size_t) v1 * nx + u1] * tu;
        return a * (1 - tv) + b * tv;
    };
    *fx = s(dx); *fy = s(dy);
}

int pickReference(const Burst& b, const SensorMeta& s) {
    const int n = b.count(), w = b.w, h = b.h;
    if (n <= 1) return 0;
    std::vector<double> score((size_t) n, -1);
    Pool::get().run(n, [&](int i, int) {
        const auto& f = b.frames[(size_t) i];
        if (!f.m.refCandidate) return;
        // gradient energy of the green channel above what noise explains, on a sparse set of rows
        const int gx0 = s.cfa == 0 || s.cfa == 3 ? 1 : 0;
        const float k = 1.f / (s.white - s.black[1]) / f.m.ev;
        double e = 0;
        long long cnt = 0;
        for (int y = h / 16 & ~1; y < h - h / 16; y += 8) {
            const uint16_t* r = f.px.data() + (size_t) y * w;
            for (int x = (w / 16 & ~1) + gx0; x + 4 < w - w / 16; x += 2) {
                const float a = r[x] * k, c = r[x + 4] * k, m = r[x + 2] * k;
                const float lvl = std::max(m - s.black[1] * k, 0.f);
                const float d = 0.5f * (c - a), var = 0.5f * (f.m.noiseS * lvl + f.m.noiseO);
                e += std::max(0.f, d * d - 2.f * var) / (var + 1e-9f);
                ++cnt;
            }
        }
        score[(size_t) i] = cnt ? e / (double) cnt * (1.0 - 0.012 * i) : 0;  // frames are ordered by distance to the shutter press
    });
    int best = 0;
    for (int i = 1; i < n; ++i) if (score[(size_t) i] > score[(size_t) best]) best = i;
    return best;
}

std::vector<Flow> alignBurst(const Burst& b, const SensorMeta& s, int ref) {
    const int n = b.count();
    const int nx = std::max(1, (b.w + kStep - 1) / kStep), ny = std::max(1, (b.h + kStep - 1) / kStep);
    std::vector<Flow> flows((size_t) n);
    for (auto& f : flows) { f.nx = nx; f.ny = ny; f.step = kStep; f.dx.assign((size_t) nx * ny, 0.f); f.dy.assign((size_t) nx * ny, 0.f); }
    if (n <= 1) return flows;
    float maxEv = 1.f;
    for (const auto& f : b.frames) maxEv = std::max(maxEv, f.m.ev);
    const auto& rf = b.frames[(size_t) ref];
    const GreyModel gm{std::max(rf.m.noiseS, 1e-7f), std::max(rf.m.noiseO, 1e-10f), 0.93f / maxEv};
    std::vector<Plane> R = pyramid(greyOf(b, rf, s, gm));
    // in the dark noise is the enemy: a small low-pass halves the error there, but costs accuracy in good light
    double snr = 0;
    for (float v : R.back().d) snr += v;
    snr /= (double) R.back().d.size();
    const bool dark = snr < LRF_KNOB("DARK", 28.f);
#ifdef LRF_LAB
    if (std::getenv("SAY")) std::fprintf(stderr, "snr %.1f\n", snr);
#endif
    if (dark) R[0] = soften(R[0]);
    for (int i = 0; i < n; ++i) {
        if (i == ref) continue;
        std::vector<Plane> A = pyramid(greyOf(b, b.frames[(size_t) i], s, gm));
        if (dark) A[0] = soften(A[0]);
        const IntGrid ig = searchTiles(R, A, nx, ny);
        std::vector<Sub> sub((size_t) nx * ny);
        Pool::get().run(ny, [&](int ty, int) {
            for (int tx = 0; tx < nx; ++tx) {
                const size_t id = (size_t) ty * nx + tx;
                sub[id] = refine(R[0], A[0], tx * 16 + 8, ty * 16 + 8, (float) ig.dx[id], (float) ig.dy[id]);
            }
        });
        // usual motion of the frame, asked only to the tiles that can tell it (most of a blown-out frame cannot)
        const float medX = informedMedian(sub, true), medY = informedMedian(sub, false);
        double px[3], py[3];
        bool ok = fitAffine(sub, nx, ny, medX, medY, px, py);
        if (ok) {
            // Repeated patterns (windows, fences) and flat areas can lock onto a wrong offset, and straight edges
            // slide along themselves. Refine every tile again from the shake model's prediction: the free result
            // only stays if it explains the picture clearly better (a real moving object, or parallax).
            std::vector<Sub> led((size_t) nx * ny);
            Pool::get().run(ny, [&](int ty, int) {
                for (int tx = 0; tx < nx; ++tx) {
                    const size_t id = (size_t) ty * nx + tx;
                    Sub& q = sub[id];
                    const double X = (tx + 0.5) / nx - 0.5, Y = (ty + 0.5) / ny - 0.5;
                    const float gx = (float) (px[0] + px[1] * X + px[2] * Y), gy = (float) (py[0] + py[1] * X + py[2] * Y);
                    led[id] = refine(R[0], A[0], tx * 16 + 8, ty * 16 + 8, gx, gy, LRF_KNOB("KAPB", 1500.f));
                    // repeated texture also matches one period away: the shake wins unless it leaves real structure unexplained
                    // (a flat tile fits anywhere, and a match that leaves half of the structure unexplained is not a match)
                    const Info know = informationOf(q);
                    q.own = know.xx + know.yy > 0 && q.err < 4.f + 0.5f * q.var && !(led[id].err < q.err * 1.25f + 0.15f + LRF_KNOB("VTOL", 0.30f) * q.var);
                }
            });
            // something that moves covers more than one tile, and they move together: a lone one is a false match
            std::vector<uint8_t> real((size_t) nx * ny, 0);
            for (int ty = 0; ty < ny; ++ty)
                for (int tx = 0; tx < nx; ++tx) {
                    const Sub& q = sub[(size_t) ty * nx + tx];
                    if (!q.own) continue;
                    for (int v = std::max(ty - 1, 0); v <= std::min(ty + 1, ny - 1); ++v)
                        for (int u = std::max(tx - 1, 0); u <= std::min(tx + 1, nx - 1); ++u) {
                            const Sub& o = sub[(size_t) v * nx + u];
                            if ((u != tx || v != ty) && o.own && std::fabs(o.dx - q.dx) + std::fabs(o.dy - q.dy) < 1.5f) real[(size_t) ty * nx + tx] = 1;
                        }
                }
            for (size_t id = 0; id < sub.size(); ++id) if (!real[id]) sub[id] = led[id];
            ok = fitAffine(sub, nx, ny, medX, medY, px, py);
        }
        // no tile is trusted beyond ~0.02 px, however strong its edges: there the error is aliasing, not noise
        const float hmax = LRF_KNOB("HMAX", 20000.f);
        for (Sub& q : sub) { const float k = 1.f / (1.f + (q.hxx + q.hyy) / hmax); q.hxx *= k; q.hxy *= k; q.hyy *= k; }
        // What the affine model cannot express (rolling shutter, lens stabiliser, mild parallax) is smooth: average the
        // tiles' disagreement with the model over their neighbourhood, each weighted by what it knows per direction, so
        // that an edge tile contributes only its perpendicular component.
        std::vector<float> field((size_t) nx * ny * 5, 0.f), tmp(field.size());
        for (int ty = 0; ty < ny; ++ty)
            for (int tx = 0; tx < nx; ++tx) {
                const Sub& q = sub[(size_t) ty * nx + tx];
                if (!ok || q.own) continue;
                const double X = (tx + 0.5) / nx - 0.5, Y = (ty + 0.5) / ny - 0.5;
                const float ex = q.dx - (float) (px[0] + px[1] * X + px[2] * Y), ey = q.dy - (float) (py[0] + py[1] * X + py[2] * Y);
                const float w = 1.f / (1.f + std::max(0.f, q.err - 2.f)) / (1.f + ex * ex + ey * ey);
                float* o = &field[((size_t) ty * nx + tx) * 5];
                o[0] = w * q.hxx; o[1] = w * q.hxy; o[2] = w * q.hyy; o[3] = w * (q.hxx * ex + q.hxy * ey); o[4] = w * (q.hxy * ex + q.hyy * ey);
            }
        constexpr float G[5] = {0.054f, 0.242f, 0.399f, 0.242f, 0.054f};
        for (int pass = 0; pass < 2; ++pass) {
            std::fill(tmp.begin(), tmp.end(), 0.f);
            for (int ty = 0; ty < ny; ++ty)
                for (int tx = 0; tx < nx; ++tx)
                    for (int k = -2; k <= 2; ++k) {
                        const int u = tx + (pass ? 0 : k), v = ty + (pass ? k : 0);
                        if (u < 0 || v < 0 || u >= nx || v >= ny) continue;
                        const float *p = &field[((size_t) v * nx + u) * 5];
                        float* o = &tmp[((size_t) ty * nx + tx) * 5];
                        for (int c = 0; c < 5; ++c) o[c] += G[k + 2] * p[c];
                    }
            field.swap(tmp);
        }
        Flow& F = flows[(size_t) i];
        const float k0 = LRF_KNOB("KAP0", 2500.f), k1 = LRF_KNOB("KAP1", 11000.f);
        for (int ty = 0; ty < ny; ++ty)
            for (int tx = 0; tx < nx; ++tx) {
                const size_t id = (size_t) ty * nx + tx;
                const Sub& q = sub[id];
                const double X = (tx + 0.5) / nx - 0.5, Y = (ty + 0.5) / ny - 0.5;
                float gx = ok ? (float) (px[0] + px[1] * X + px[2] * Y) : medX, gy = ok ? (float) (py[0] + py[1] * X + py[2] * Y) : medY;
                const float* f = &field[id * 5];
                const float s11 = f[0] + k0, s22 = f[2] + k0, sd = s11 * s22 - f[1] * f[1];
                gx += (s22 * f[3] - f[1] * f[4]) / sd; gy += (s11 * f[4] - f[1] * f[3]) / sd;
                // maximum a posteriori: measured motion with precision H, the neighbourhood's prediction with precision κ.
                // κ matters along straight edges, where motion parallel to the edge cannot be measured and the
                // sampling staircase looks like (false) information.
                const float kap = !ok ? 2000.f : q.own ? 12.f : k1;
                const float a11 = q.hxx + kap, a22 = q.hyy + kap, det = a11 * a22 - q.hxy * q.hxy;
                const float ex = q.dx - gx, ey = q.dy - gy;
                const float b1 = q.hxx * ex + q.hxy * ey, b2 = q.hxy * ex + q.hyy * ey;
                F.dx[id] = 2.f * (gx + (a22 * b1 - q.hxy * b2) / det);  // half-res → raw px
                F.dy[id] = 2.f * (gy + (a11 * b2 - q.hxy * b1) / det);
            }
        F.medianX = 2 * medX; F.medianY = 2 * medY;
    }
    return flows;
}

}  // namespace lrf
