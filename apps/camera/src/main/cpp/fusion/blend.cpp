// Two photographs of the same scene, from two engines: ours (linear RAW, measured colour and light) and the phone's own.
//
// They are not mixed by opacity. Ours gives the base: exposure, colour and large shapes. Then, frequency by frequency and place by
// place, each engine is a measurement of the same detail s:
//     ours   L = s + nL            theirs   P = g·s + nP        (g: how much their sharpening and curve raise the contrast)
// What both saw is in the part of P that follows L: it gives g, and all the rest of P (noise, invented texture, halos, something that
// moved, a bad match) is nP. The best estimate that keeps our contrast is wL·L + wP·P with weights 1/nL and g/nP. So detail that only
// one of them claims does not come in, sharpening is divided out instead of added, and where the two disagree ours stays.
#include "fusion.h"
#include "pool.h"

#include <array>
#include <cmath>
#include <cstring>

namespace lrf {

namespace {

constexpr float kY[3] = {0.229f, 0.692f, 0.079f};

Plane half(const Plane& s) {
    Plane o(std::max(1, s.w / 2), std::max(1, s.h / 2));
    Pool::get().ranges(o.h, 32, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float *a = s.row(std::min(2 * y, s.h - 1)), *b = s.row(std::min(2 * y + 1, s.h - 1));
            for (int x = 0; x < o.w; ++x) { const int i = std::min(2 * x, s.w - 1), j = std::min(i + 1, s.w - 1); o.row(y)[x] = 0.25f * (a[i] + a[j] + b[i] + b[j]); }
        }
    });
    return o;
}

/** Separable box mean of radius r, clamped borders, by columns and rows with running sums. */
void box(const Plane& s, Plane* o, int r) {
    const int w = s.w, h = s.h;
    Plane t(w, h);
    const float k = 1.f / (2 * r + 1);
    Pool::get().ranges(h, 32, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* p = s.row(y); float* d = t.row(y); float a = 0;
            for (int x = -r; x <= r; ++x) a += p[clampi(x, 0, w - 1)];
            for (int x = 0; x < w; ++x) { d[x] = a * k; a += p[std::min(x + r + 1, w - 1)] - p[std::max(x - r, 0)]; }
        }
    });
    o->resize(w, h);
    Pool::get().ranges(w, 256, [&](int x0, int x1) {
        std::vector<float> a((size_t) (x1 - x0), 0.f);
        for (int y = -r; y <= r; ++y) { const float* p = t.row(clampi(y, 0, h - 1)); for (int x = x0; x < x1; ++x) a[(size_t) (x - x0)] += p[x]; }
        for (int y = 0; y < h; ++y) {
            float* d = o->row(y); const float *in = t.row(std::min(y + r + 1, h - 1)), *out = t.row(std::max(y - r, 0));
            for (int x = x0; x < x1; ++x) { float& q = a[(size_t) (x - x0)]; d[x] = q * k; q += in[x] - out[x]; }
        }
    });
}

/** Two passes of a box: close to a Gaussian, and cheap at any size. */
void soft(const Plane& s, Plane* o, int r) { Plane t; box(s, &t, r); box(t, o, r); }

float sample(const Plane& s, float x, float y) {
    x = clampf(x, 0.f, (float) (s.w - 1)); y = clampf(y, 0.f, (float) (s.h - 1));
    const int i = std::min((int) x, s.w - 2 < 0 ? 0 : s.w - 2), j = std::min((int) y, s.h - 2 < 0 ? 0 : s.h - 2);
    const float u = x - i, v = y - j, *a = s.row(j), *b = s.row(std::min(j + 1, s.h - 1));
    const int i1 = std::min(i + 1, s.w - 1);
    return (a[i] * (1 - u) + a[i1] * u) * (1 - v) + (b[i] * (1 - u) + b[i1] * u) * v;
}

/** What is left of a picture without its slow part, divided by its local contrast: the same for two engines with different curves. */
Plane normal(const Plane& s, int r) {
    Plane m, v, q(s.w, s.h);
    box(s, &m, r);
    for (size_t i = 0; i < q.d.size(); ++i) q.d[i] = (s.d[i] - m.d[i]) * (s.d[i] - m.d[i]);
    box(q, &v, r);
    for (size_t i = 0; i < q.d.size(); ++i) q.d[i] = (s.d[i] - m.d[i]) / std::sqrt(v.d[i] + 1e-5f);
    return q;
}

struct Affine { double a = 1, b = 0, c = 0, d = 0, e = 1, f = 0; };   // x' = a·x + b·y + c, y' = d·x + e·y + f

double agreement(const Plane& L, const Plane& P, const Affine& t, int step) {
    double lp = 0, ll = 1e-9, pp = 1e-9;
    for (int y = L.h / 12; y < L.h - L.h / 12; y += step)
        for (int x = L.w / 12; x < L.w - L.w / 12; x += step) {
            const float u = (float) (t.a * x + t.b * y + t.c), v = (float) (t.d * x + t.e * y + t.f);
            if (u < 0 || v < 0 || u > P.w - 1 || v > P.h - 1) continue;
            const double l = L.row(y)[x], p = sample(P, u, v);
            lp += l * p; ll += l * l; pp += p * p;
        }
    return lp / std::sqrt(ll * pp);
}

/** Gauss-Newton on the six numbers of the affine map, in one level of the pyramid. */
void refine(const Plane& L, const Plane& P, Affine* t, int rounds) {
    const double cx = L.w * 0.5, cy = L.h * 0.5, sc = 2.0 / L.w;
    for (int k = 0; k < rounds; ++k) {
        const int jobs = 16;
        std::vector<std::array<double, 28>> acc((size_t) jobs, std::array<double, 28>{});
        Pool::get().run(jobs, [&](int j, int) {
            auto& A = acc[(size_t) j];
            const int step = std::max(1, L.w / 700);
            for (int y = 2 + j * step; y < L.h - 2; y += jobs * step)
                for (int x = 2; x < L.w - 2; x += step) {
                    const float u = (float) (t->a * x + t->b * y + t->c), v = (float) (t->d * x + t->e * y + t->f);
                    if (u < 1 || v < 1 || u > P.w - 2 || v > P.h - 2) continue;
                    const float p = sample(P, u, v), r = L.row(y)[x] - p;
                    const float gx = 0.5f * (sample(P, u + 1, v) - sample(P, u - 1, v)), gy = 0.5f * (sample(P, u, v + 1) - sample(P, u, v - 1));
                    const double X = (x - cx) * sc, Y = (y - cy) * sc, w = 1.0 / (1.0 + r * r);   // what does not match weighs little
                    const double J[6] = {gx * X, gx * Y, gx, gy * X, gy * Y, gy};
                    int q = 0;
                    for (int a = 0; a < 6; ++a) for (int b = a; b < 6; ++b) A[(size_t) q++] += w * J[a] * J[b];
                    for (int a = 0; a < 6; ++a) A[(size_t) (21 + a)] += w * J[a] * r;
                }
        });
        double M[6][7] = {};
        for (auto& A : acc) { int q = 0; for (int a = 0; a < 6; ++a) for (int b = a; b < 6; ++b) { M[a][b] += A[(size_t) q]; if (a != b) M[b][a] += A[(size_t) q]; ++q; } for (int a = 0; a < 6; ++a) M[a][6] += A[(size_t) (21 + a)]; }
        for (int a = 0; a < 6; ++a) M[a][a] *= 1.0001, M[a][a] += 1e-6;
        for (int i = 0; i < 6; ++i) {
            int p = i; for (int r = i + 1; r < 6; ++r) if (std::fabs(M[r][i]) > std::fabs(M[p][i])) p = r;
            if (std::fabs(M[p][i]) < 1e-12) return;
            for (int c = 0; c < 7; ++c) std::swap(M[i][c], M[p][c]);
            for (int r = 0; r < 6; ++r) if (r != i) { const double f = M[r][i] / M[i][i]; for (int c = i; c < 7; ++c) M[r][c] -= f * M[i][c]; }
        }
        double s[6]; for (int i = 0; i < 6; ++i) s[i] = M[i][6] / M[i][i];
        t->a += s[0] * sc; t->b += s[1] * sc; t->c += s[2] - (s[0] * cx + s[1] * cy) * sc;
        t->d += s[3] * sc; t->e += s[4] * sc; t->f += s[5] - (s[3] * cx + s[4] * cy) * sc;
        if (std::fabs(s[2]) + std::fabs(s[5]) + std::fabs(s[0]) + std::fabs(s[4]) < 0.01) break;
    }
}

constexpr int kCell = 48;

/** Small movements that the affine map cannot follow (parallax, rolling shutter): one shift per cell, only where it is certain. */
void localShifts(const Plane& L, const Plane& P, int nx, int r0, int r1, int top, Plane* dx, Plane* dy) {   // the planes start at row [top]
    Pool::get().run(nx * (r1 - r0), [&](int j, int) {
        const int cx = j % nx, cy = r0 + j / nx, x0 = clampi(cx * kCell - 8, 4, L.w - kCell - 20), y0 = clampi(cy * kCell - 8 - top, 4, std::max(4, L.h - kCell - 20)), n = std::min(kCell + 16, L.h - 4 - y0);
        double best = 0; int bx = 0, by = 0; double score[7][7];
        for (int v = -3; v <= 3; ++v) for (int u = -3; u <= 3; ++u) {
            double lp = 0, ll = 1e-6, pp = 1e-6;
            for (int y = y0; y < y0 + n; y += 2) {
                const float *l = L.row(y), *p = P.row(clampi(y + v, 0, P.h - 1));
                for (int x = x0; x < x0 + n; x += 2) { const float q = p[clampi(x + u, 0, P.w - 1)]; lp += l[x] * q; ll += l[x] * l[x]; pp += q * q; }
            }
            const double s = lp / std::sqrt(ll * pp); score[v + 3][u + 3] = s;
            if (s > best) { best = s; bx = u; by = v; }
        }
        if (best < 0.35 || best < score[3][3] + 0.01) return;
        auto peak = [](double a, double b, double c) { const double d = a - 2 * b + c; return std::fabs(d) < 1e-9 ? 0.0 : clampf((float) (0.5 * (a - c) / d), -0.5f, 0.5f); };
        dx->row(cy)[cx] = (float) (bx + (std::abs(bx) < 3 ? peak(score[by + 3][bx + 2], best, score[by + 3][bx + 4]) : 0));
        dy->row(cy)[cx] = (float) (by + (std::abs(by) < 3 ? peak(score[by + 2][bx + 3], best, score[by + 4][bx + 3]) : 0));
    });
}

/** Neighbours agree: a cell on its own is a mistake. */
void settle(Plane* q) {
    const int nx = q->w, ny = q->h;
    Plane m(nx, ny);
    for (int y = 0; y < ny; ++y) for (int x = 0; x < nx; ++x) { float v[9]; int k = 0; for (int j = -1; j <= 1; ++j) for (int i = -1; i <= 1; ++i) v[k++] = q->row(clampi(y + j, 0, ny - 1))[clampi(x + i, 0, nx - 1)]; std::nth_element(v, v + 4, v + 9); m.row(y)[x] = v[4]; }
    *q = std::move(m);
}

/** Energy of a band by brightness, sampled all over the picture. */
struct Bins {
    std::vector<float> b[16];
    void add(float light, float energy) { b[clampi((int) (light * 16), 0, 15)].push_back(energy); }
};

/** Energy of a band where the picture is flat, by brightness: what the engine leaves of noise. */
struct Floor {
    float v[17] = {};
    Floor() = default;
    Floor(Bins& bin, const BlendNoise* known, float part) {
        float last = -1;
        float c[16];
        for (int i = 0; i < 16; ++i) {
            auto& b = bin.b[i]; c[i] = -1;
            if (b.size() < 60) continue;
            const size_t k = b.size() / 12; std::nth_element(b.begin(), b.begin() + (long) k, b.end()); c[i] = 1.25f * b[k];   // the 8 % that is flattest reads a little low
        }
        for (int i = 0; i < 16; ++i) { if (c[i] < 0) c[i] = last; last = c[i]; }
        for (int i = 15; i >= 0; --i) { if (c[i] < 0) c[i] = last; last = c[i]; }
        for (int i = 0; i <= 16; ++i) v[i] = std::max(1e-9f, 0.5f * (c[clampi(i - 1, 0, 15)] + c[clampi(i, 0, 15)]));
        if (known) for (int i = 0; i <= 16; ++i) {
            // a scene without smooth places would pass its texture for noise: what the sensor can have is the limit
            const float e = std::max(i / 16.f, 0.03f), y = std::pow(e, 2.2f), l = y / known->gain, s = 0.001f * known->sigma * std::sqrt((l + 0.004f) / 0.184f) * known->gain * e / (2.2f * y);
            v[i] = std::min(v[i], std::max(part * s * s, 1e-8f));
        }
    }
    float at(float l) const { const float u = clampf(l, 0.f, 0.9999f) * 16; const int i = (int) u; return v[i] + (v[i + 1] - v[i]) * (u - i); }
};

constexpr int kStrip = 288, kMargin = 48;   // rows worked at a time, and what the widest filter sees beyond them
constexpr int kR[3] = {1, 2, 5}, kW[3] = {3, 6, 12};

/** One band of both pictures in one strip: the detail of each, their energies and what they have in common. */
struct Band { Plane a, b, ll, pp, lp; };
/** Takes the band [k] out of [a] and [b], which are left without it. */
Band split(Plane* a, Plane* b, int k) {
    Band o; const int w = a->w, h = a->h;
    Plane a1, b1;
    soft(*a, &a1, kR[k]); soft(*b, &b1, kR[k]);
    for (Plane* p : {&o.a, &o.b, &o.ll, &o.pp, &o.lp}) p->resize(w, h);
    Pool::get().ranges(h, 32, [&](int y0, int y1) { for (size_t i = (size_t) y0 * w; i < (size_t) y1 * w; ++i) { const float x = a->d[i] - a1.d[i], y = b->d[i] - b1.d[i]; o.a.d[i] = x; o.b.d[i] = y; o.ll.d[i] = x * x; o.pp.d[i] = y * y; o.lp.d[i] = x * y; } });
    for (Plane* p : {&o.ll, &o.pp, &o.lp}) { Plane t; soft(*p, &t, kW[k]); *p = std::move(t); }
    *a = std::move(a1); *b = std::move(b1);
    return o;
}

}  // namespace

BlendStats blendWithPhone(uint16_t* rgb, int w, int h, const PhonePicture& phone, const BlendNoise& noise) {
    BlendStats st;
    if (!phone.px || phone.w < 64 || phone.h < 64 || w < 256 || h < 256) return st;
    Pool& pool = Pool::get();
    constexpr float in = 1.f / 65535.f, i8 = 1.f / 255.f;
    std::vector<Plane> l, q;
    {
    // luminance of both
    Plane L(w, h), Q(phone.w, phone.h);
    pool.ranges(h, 32, [&](int y0, int y1) { for (int y = y0; y < y1; ++y) { const uint16_t* p = rgb + (size_t) y * w * 3; float* o = L.row(y); for (int x = 0; x < w; ++x) o[x] = in * (kY[0] * p[3 * x] + kY[1] * p[3 * x + 1] + kY[2] * p[3 * x + 2]); } });
    pool.ranges(phone.h, 32, [&](int y0, int y1) { for (int y = y0; y < y1; ++y) { const uint8_t* p = phone.px + (size_t) y * phone.stride; float* o = Q.row(y); for (int x = 0; x < phone.w; ++x) o[x] = i8 * (kY[0] * p[4 * x] + kY[1] * p[4 * x + 1] + kY[2] * p[4 * x + 2]); } });

    // ---- where is each of our pixels in their picture
    l.push_back(std::move(L)); q.push_back(std::move(Q));
    }
    while (std::min(l.back().w, l.back().h) > 140) l.push_back(half(l.back()));
    while ((int) q.size() < (int) l.size() || q.back().w > 1.5f * l.back().w) q.push_back(half(q.back()));
    const int top = (int) l.size() - 1, qt = (int) q.size() - 1;
    Affine t;
    t.a = (double) q[(size_t) qt].w / l[(size_t) top].w; t.e = (double) q[(size_t) qt].h / l[(size_t) top].h;
    {   // the hand may have moved between the two photos: every shift up to a sixth of the picture
        const Plane a = normal(l[(size_t) top], 6), b = normal(q[(size_t) qt], 6);
        double best = -1; Affine bt = t;
        const int R = a.w / 6;
        std::vector<double> sc((size_t) ((2 * R + 1) * (2 * R + 1)));
        pool.run((int) sc.size(), [&](int j, int) { Affine k = t; k.c = (j % (2 * R + 1) - R) * t.a; k.f = (j / (2 * R + 1) - R) * t.e; sc[(size_t) j] = agreement(a, b, k, 2); });
        for (size_t j = 0; j < sc.size(); ++j) if (sc[j] > best) { best = sc[j]; bt.c = ((int) j % (2 * R + 1) - R) * t.a; bt.f = ((int) j / (2 * R + 1) - R) * t.e; }
        t = bt;
        refine(a, b, &t, 12);
        // Down both pyramids. A pixel of a level is a 2×2 block of the next: X = 2x + ½. Theirs only goes down when it falls short.
        auto finer = [&] { t.a *= 2; t.b *= 2; t.c = 2 * t.c + 0.5; t.d *= 2; t.e *= 2; t.f = 2 * t.f + 0.5; };
        int qi = qt;
        for (int li = top - 1; li >= 0; --li) {
            t.c -= 0.25 * (t.a + t.b); t.f -= 0.25 * (t.d + t.e);
            t.a /= 2; t.b /= 2; t.d /= 2; t.e /= 2;
            if (qi > 0 && t.a < 0.75) { --qi; finer(); }
            if (l[(size_t) li].w > 2300 && li < top - 1) continue;   // half the size already gives a tenth of a pixel, with a quarter of the memory
            const Plane u = normal(l[(size_t) li], 6), v = normal(q[(size_t) qi], 6);
            refine(u, v, &t, li == 0 ? 3 : 6);
        }
        for (; qi > 0; --qi) finer();
    }
    l.clear(); q.clear();
    const double shrink = std::sqrt(std::fabs(t.a * t.e - t.b * t.d));   // their pixels per pixel of ours
    st.shiftPx = (float) (std::hypot(t.a * w / 2 + t.b * h / 2 + t.c - phone.w / 2.0, t.d * w / 2 + t.e * h / 2 + t.f - phone.h / 2.0) / shrink);
    // their picture on our grid, rows [y0, y0 + n); with more pixels than ours, each one is the mean of those it covers
    const int over = std::max(1, (int) std::lround(shrink));
    Plane ddx, ddy;
    const int nx = std::max(1, w / kCell), ny = std::max(1, h / kCell);
    auto warp = [&](int top, int n, bool local, Plane T[3], int planes) {
        for (int c = 0; c < planes; ++c) T[c].resize(w, n);
        pool.ranges(n, 16, [&](int y0, int y1) {
            for (int q = y0; q < y1; ++q) {
                const int y = top + q;
                for (int x = 0; x < w; ++x) {
                    float ox = 0, oy = 0;
                    if (local) { const float u = (x + 0.5f) / kCell - 0.5f, v = (y + 0.5f) / kCell - 0.5f; ox = sample(ddx, u, v); oy = sample(ddy, u, v); }
                    float a[3] = {0, 0, 0};
                    for (int j = 0; j < over; ++j) for (int i = 0; i < over; ++i) {
                        const double X = x + ox + (i + 0.5) / over - 0.5, Y = y + oy + (j + 0.5) / over - 0.5;
                        float u = clampf((float) (t.a * X + t.b * Y + t.c), 0.f, phone.w - 1.001f), v = clampf((float) (t.d * X + t.e * Y + t.f), 0.f, phone.h - 1.001f);
                        const int ix = (int) u, iy = (int) v; u -= ix; v -= iy;
                        const uint8_t *p = phone.px + (size_t) iy * phone.stride + 4 * (size_t) ix, *r = p + phone.stride;
                        // Catmull-Rom would ring on their sharpening: bilinear, and the loss of contrast ends up in g
                        for (int c = 0; c < 3; ++c) a[c] += (p[c] * (1 - u) + p[4 + c] * u) * (1 - v) + (r[c] * (1 - u) + r[4 + c] * u) * v;
                    }
                    const float k = i8 / (over * over), R = a[0] * k, G = a[1] * k, B = a[2] * k, Yy = kY[0] * R + kY[1] * G + kY[2] * B;
                    T[0].row(q)[x] = Yy;
                    if (planes > 1) { T[1].row(q)[x] = R - Yy; T[2].row(q)[x] = B - Yy; }
                }
            }
        });
    };
    // ours, same rows
    auto ours = [&](int top, int n, Plane C[3], int planes) {
        for (int c = 0; c < planes; ++c) C[c].resize(w, n);
        pool.ranges(n, 32, [&](int y0, int y1) { for (int q = y0; q < y1; ++q) {
            const uint16_t* p = rgb + (size_t) (top + q) * w * 3;
            for (int x = 0; x < w; ++x) { const float r = in * p[3 * x], g = in * p[3 * x + 1], b = in * p[3 * x + 2], Y = kY[0] * r + kY[1] * g + kY[2] * b; C[0].row(q)[x] = Y; if (planes > 1) { C[1].row(q)[x] = r - Y; C[2].row(q)[x] = b - Y; } }
        } });
    };
    struct Rows { int top, n, y0, y1; };   // the strip with its margins, and which of its rows are its own
    std::vector<Rows> strips;
    for (int y = 0; y < h; y += kStrip) { const int e = std::min(h, y + kStrip), a = std::max(0, y - kMargin), z = std::min(h, e + kMargin); strips.push_back({a, z - a, y - a, e - a}); }

    ddx = Plane(nx, ny); ddy = Plane(nx, ny);
    for (int r0 = 0; r0 < ny; r0 += 6) {   // small movements, six rows of cells at a time
        const int r1 = std::min(ny, r0 + 6), a = std::max(0, r0 * kCell - 40), n = std::min(h, r1 * kCell + 40) - a;
        Plane C[1], T[1];
        ours(a, n, C, 1); warp(a, n, false, T, 1);
        const Plane nl = normal(C[0], 8), np = normal(T[0], 8);
        localShifts(nl, np, nx, r0, r1, a, &ddx, &ddy);
    }
    settle(&ddx); settle(&ddy);
    {
        double lp = 0, ll = 1e-9, pp = 1e-9;
        for (size_t s = 0; s < strips.size(); s += strips.size() > 4 ? 2 : 1) {
            const Rows& q = strips[s];
            Plane C[1], T[1];
            ours(q.top, q.n, C, 1); warp(q.top, q.n, true, T, 1);
            const Plane nl = normal(C[0], 8), np = normal(T[0], 8);
            for (int y = q.y0; y < q.y1; y += 3) for (int x = 0; x < w; x += 3) { const double a = nl.row(y)[x], b = np.row(y)[x]; lp += a * b; ll += a * a; pp += b * b; }
        }
        st.match = (float) (lp / std::sqrt(ll * pp));
    }
    if (st.match < 0.30f) return st;   // not the same picture: ours stays, untouched

    // ---- what each engine leaves of noise, and their usual contrast against ours, by band. On part of the strips: they are averages
    Floor fl[3][3], fp[3][3];
    float g0[3][3];
    {
        struct Pt { float light, ll, lp; };
        std::vector<Bins> bl(9), bp(9);
        std::vector<std::vector<Pt>> pts(9);
        for (size_t s = 0; s < strips.size(); s += strips.size() > 6 ? 3 : 1) {
            const Rows& q = strips[s];
            Plane C[3], T[3], light;
            ours(q.top, q.n, C, 3); warp(q.top, q.n, true, T, 3);
            soft(C[0], &light, 6);
            for (int c = 0; c < 3; ++c) for (int k = 0; k < 3; ++k) {
                const Band b = split(&C[c], &T[c], k);
                for (int y = q.y0 + 2; y < q.y1; y += 5) for (int x = 2; x < w; x += 5) { const float e = light.row(y)[x]; bl[(size_t) (3 * c + k)].add(e, b.ll.row(y)[x]); bp[(size_t) (3 * c + k)].add(e, b.pp.row(y)[x]); pts[(size_t) (3 * c + k)].push_back({e, b.ll.row(y)[x], b.lp.row(y)[x]}); }
            }
        }
        // share of the noise in each band; colour has more than light, and what the noise reduction left of it is coarser
        static const float part[2][3] = {{0.45f, 0.30f, 0.15f}, {0.5f, 0.6f, 0.6f}};
        for (int c = 0; c < 3; ++c) for (int k = 0; k < 3; ++k) {
            fl[c][k] = Floor(bl[(size_t) (3 * c + k)], &noise, part[c > 0][k]); fp[c][k] = Floor(bp[(size_t) (3 * c + k)], nullptr, 1.f);
            double g1 = 0, g2 = 1e-12;
            for (const Pt& p : pts[(size_t) (3 * c + k)]) { const float n = fl[c][k].at(p.light), s = p.ll - n; if (s > 6 * n && p.lp > 0) { g1 += p.lp / n; g2 += s / n; } }   // where there is no doubt that there is something
            g0[c][k] = clampf((float) (g1 / g2), 0.4f, 2.5f);
            if (c == 0) st.gain[k] = g0[c][k];
        }
    }

    // ---- the best of both, by frequency
    const float clean = LRF_KNOB("BCLN", 0.8f) * i8 * LRF_KNOB("BCLN", 0.8f) * i8;   // noise that nobody sees
    double used = 0;
    std::vector<uint16_t> held;   // the strip before: it is written once the next one has read its margin
    int heldTop = 0;
    auto flush = [&] { if (!held.empty()) std::memcpy(rgb + (size_t) heldTop * w * 3, held.data(), held.size() * sizeof(uint16_t)); held.clear(); };
    for (const Rows& q : strips) {
        Plane C[3], T[3], light;
        ours(q.top, q.n, C, 3); warp(q.top, q.n, true, T, 3);
        flush();
        soft(C[0], &light, 6);
        for (int c = 0; c < 3; ++c) {
            Plane out(w, q.n);
            for (int k = 0; k < 3; ++k) {
                const Band b = split(&C[c], &T[c], k);
                const Floor &nl = fl[c][k], &np = fp[c][k];
                const float usual = g0[c][k];
                std::vector<double> took((size_t) q.n, 0.0);
                pool.ranges(q.y1 - q.y0, 16, [&](int r0, int r1) {
                    for (int y = q.y0 + r0; y < q.y0 + r1; ++y) {
                        const float *A = b.a.row(y), *B = b.b.row(y), *vl = b.ll.row(y), *vp = b.pp.row(y), *cv = b.lp.row(y), *li = light.row(y);
                        float* o = out.row(y);
                        for (int x = 0; x < w; ++x) {
                            const float nL = nl.at(li[x]), S = std::max(vl[x] - nL, 0.f), tau = 0.6f * nL;
                            const float g = clampf((std::max(cv[x], 0.f) + tau * usual) / (S + tau), 0.25f * usual, 2.5f * usual);
                            // all of theirs that does not follow ours; and never better than a tenth of the detail itself
                            const float nP = std::max(vp[x] - 2 * g * std::max(cv[x], 0.f) + g * g * S, np.at(li[x]) * 0.7f) + LRF_KNOB("BKAP", 0.10f) * g * g * S + 1e-10f;
                            const float D = 1.f / nL + g * g / nP;
                            // where ours is already clean there is nothing to gain, and any difference between two engines is a risk
                            const float wp = g / nP / D * (nL / (nL + clean));
                            o[x] += (1.f - g * wp) * A[x] + wp * B[x];
                            took[(size_t) y] += g * wp;
                        }
                    }
                });
                if (c == 0) { double s = 0; for (double v : took) s += v; used += s / ((double) w * h) / 3; }
            }
            for (int y = q.y0; y < q.y1; ++y) for (int x = 0; x < w; ++x) out.row(y)[x] += C[c].row(y)[x];   // the slow part, exposure and colour, is ours
            C[c] = std::move(out);
        }
        held.resize((size_t) (q.y1 - q.y0) * w * 3); heldTop = q.top + q.y0;
        pool.ranges(q.y1 - q.y0, 32, [&](int r0, int r1) {
            for (int r = r0; r < r1; ++r) {
                const int y = q.y0 + r;
                uint16_t* p = held.data() + (size_t) r * w * 3;
                for (int x = 0; x < w; ++x) {
                    const float Y = C[0].row(y)[x], R = Y + C[1].row(y)[x], B = Y + C[2].row(y)[x], G = (Y - kY[0] * R - kY[2] * B) / kY[1];
                    p[3 * x] = (uint16_t) (clampf(R, 0.f, 1.f) * 65535.f + 0.5f); p[3 * x + 1] = (uint16_t) (clampf(G, 0.f, 1.f) * 65535.f + 0.5f); p[3 * x + 2] = (uint16_t) (clampf(B, 0.f, 1.f) * 65535.f + 0.5f);
                }
            }
        });
    }
    flush();
    st.used = true;
    st.share = (float) used;
    return st;
}

}  // namespace lrf
