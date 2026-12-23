// Telling noise from texture.
//
// What is left of noise after merging is not salt and pepper: the merge spreads each sample over its neighbours, so it is made of soft
// blots of several sizes, and comparing a pixel with those next to it cannot see them. Here the picture is looked at in blocks of 16×16
// by frequency (overlapped DCT), where a weave, a leaf or a letter gathers in a few strong coefficients and noise spreads over all of them:
//
//   1. how much noise there is in each frequency is measured on this photo: the burst was merged in two halves that share no frame, and
//      what differs between them is noise, whatever the sensor, its gain or its calibration
//   2. a first estimate keeps the coefficients that stand out of that noise
//   3. the second pass goes back to the original and attenuates each coefficient by how much of it the first estimate explains (Wiener).
//      Nothing is added: every coefficient is the one that was measured, or less
//
// The same for the two colour differences, at half resolution. No learned model, no search, a fixed cost per pixel.
#include "colorspace.h"
#include "fusion.h"
#include "pool.h"
#include "shelf.h"

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

constexpr int N = 16, NN = N * N;
constexpr int kAxis = 6;    // from here on a frequency is fine enough to be a stripe of the sensor

struct Dct {
    alignas(32) float c[N][N], win[NN];
    int band[NN];
    Dct() {
        for (int k = 0; k < N; ++k)
            for (int x = 0; x < N; ++x) { c[k][x] = std::sqrt((k ? 2.f : 1.f) / N) * std::cos(3.14159265f * (x + 0.5f) * k / N); }
        for (int y = 0; y < N; ++y)
            for (int x = 0; x < N; ++x) { const float a = std::sin(3.14159265f * (x + 0.5f) / N), b = std::sin(3.14159265f * (y + 0.5f) / N); win[y * N + x] = a * b + 0.02f; }
        for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) band[v * N + u] = std::min(N - 1, (int) std::lround(std::sqrt((float) (u * u + v * v)) * 0.8f));
    }
};
const Dct& dct() { static const Dct d; return d; }

// Each row of the result is a sum of rows of the block, which is what the compiler turns into vectors. The symmetry of the cosines
// (even ones equal from both ends, odd ones opposite) halves the products.
inline void dctRows(const float* a, float* o) {
    alignas(32) float s[N / 2][N], d[N / 2][N];
    for (int k = 0; k < N / 2; ++k) { const float *p = a + k * N, *q = a + (N - 1 - k) * N; for (int x = 0; x < N; ++x) { s[k][x] = p[x] + q[x]; d[k][x] = p[x] - q[x]; } }
    const Dct& m = dct();
    for (int i = 0; i < N; ++i) {
        const float (*z)[N] = i & 1 ? d : s;
        alignas(32) float r[N] = {};
        for (int k = 0; k < N / 2; ++k) { const float q = m.c[i][k]; for (int x = 0; x < N; ++x) r[x] += q * z[k][x]; }
        std::memcpy(o + i * N, r, sizeof r);
    }
}
inline void idctRows(const float* a, float* o) {
    const Dct& m = dct();
    for (int x = 0; x < N / 2; ++x) {
        alignas(32) float e[N] = {}, d[N] = {};
        for (int k = 0; k < N; k += 2) {
            const float p = m.c[k][x], q = m.c[k + 1][x]; const float *u = a + k * N, *v = u + N;
            for (int i = 0; i < N; ++i) { e[i] += p * u[i]; d[i] += q * v[i]; }
        }
        float *f = o + x * N, *g = o + (N - 1 - x) * N;
        for (int i = 0; i < N; ++i) { f[i] = e[i] + d[i]; g[i] = e[i] - d[i]; }
    }
}
inline void turn(const float* a, float* o) { for (int y = 0; y < N; ++y) for (int x = 0; x < N; ++x) o[x * N + y] = a[y * N + x]; }
/** Leaves the block transposed, which is harmless as long as the way back starts from there. */
inline void forward(const float* a, float* o) { alignas(32) float t[NN], u[NN]; dctRows(a, t); turn(t, u); dctRows(u, o); }
inline void backward(const float* a, float* o) { alignas(32) float t[NN], u[NN]; idctRows(a, t); turn(t, u); idctRows(u, o); }

inline void load(const float* s, int w, float* b) { for (int y = 0; y < N; ++y) std::memcpy(b + y * N, s + (size_t) y * w, sizeof(float) * N); }

void blur(const float* s, float* d, int w, int h, int r, std::vector<float>& tmp) {
    tmp.resize((size_t) w * h + (size_t) w);
    float *t = tmp.data(), *acc = t + (size_t) w * h;
    const float k = 1.f / (2 * r + 1);
    for (int y = 0; y < h; ++y) {
        const float* p = s + (size_t) y * w; float* o = t + (size_t) y * w; float a = 0;
        for (int x = -r; x <= r; ++x) a += p[clampi(x, 0, w - 1)];
        for (int x = 0; x < w; ++x) { o[x] = a * k; a += p[std::min(x + r + 1, w - 1)] - p[std::max(x - r, 0)]; }
    }
    std::fill(acc, acc + w, 0.f);
    for (int y = -r; y <= r; ++y) { const float* p = t + (size_t) clampi(y, 0, h - 1) * w; for (int x = 0; x < w; ++x) acc[x] += p[x]; }
    for (int y = 0; y < h; ++y) {
        float* o = d + (size_t) y * w; const float *in = t + (size_t) std::min(y + r + 1, h - 1) * w, *out = t + (size_t) std::max(y - r, 0) * w;
        for (int x = 0; x < w; ++x) { o[x] = acc[x] * k; acc[x] += in[x] - out[x]; }
    }
}

// Spectrum of the noise that the merge leaves from a single frame, against the variance that it declares. Measured on grey walls of
// several levels and gains (tools/fusion-lab): the shape is always the same, because it is that of the kernel.
constexpr float kLight[N] = {5.5f, 5.5f, 5.1f, 4.3f, 3.5f, 2.7f, 1.8f, 1.14f, 0.69f, 0.37f, 0.157f, 0.056f, 0.02f, 0.008f, 0.004f, 0.004f};
constexpr float kColour[N] = {10.3f, 10.3f, 9.5f, 8.8f, 7.3f, 6.0f, 4.8f, 3.6f, 2.7f, 1.87f, 1.3f, 0.9f, 0.64f, 0.36f, 0.16f, 0.055f};
void expected(const float* shape, float k, float* psd) { for (int i = 0; i < NN; ++i) psd[i] = k * shape[dct().band[i]]; }

/** Adds to [o], by frequency, the energy of the difference of the halves, divided by the local size of the noise. */
void collect(const float* d, const float* nv, int w, int h, int margin, std::vector<float>* o) {
    alignas(32) float b[NN], c[NN];
    for (int y = margin; y + N <= h - margin; y += N)
        for (int x = margin; x + N <= w - margin; x += N) {
            float z = 0, e = 0;
            for (int j = 0; j < N; ++j) for (int i = 0; i < N; ++i) { const size_t q = (size_t) (y + j) * w + x + i; const float f = d[q] * nv[q]; b[j * N + i] = f; z += f == 0.f; e += f * f; }
            if (z > 0.1f * NN || e <= 0) continue;   // one of the halves is missing here
            forward(b, c);
            for (int k = 1; k < NN; ++k) o[dct().band[k]].push_back(c[k] * c[k]);
        }
}
/** The usual energy of each band. The median does not notice the few blocks where something moved between the halves. */
bool shapeOf(std::vector<float>* s, float* band) {
    if (s[2].size() < 24 * 6) return false;
    for (int k = 0; k < N; ++k) {
        auto& q = s[k];
        if (q.empty()) { band[k] = k ? band[k - 1] : 1.f; continue; }
        std::nth_element(q.begin(), q.begin() + (long) (q.size() / 2), q.end());
        band[k] = std::max(q[q.size() / 2] / 0.4549f, 0.004f);
    }
    return true;
}
void spread(const float* band, float* psd) { for (int k = 0; k < NN; ++k) psd[k] = band[dct().band[k]]; }

/**
 * Cleans the plane [p] (w×h). nv: 1 / size of the noise at each pixel. psd: its share in each frequency. keep: how much of what is
 * taken for noise stays, pixel by pixel (null = nothing). x0, y0: position of the plane on the sensor, so that the blocks do not depend on the tiles.
 */
void clean(float* p, const float* nv, const float* psd, int w, int h, int x0, int y0, int step, float strength, const float* keep) {
    const size_t n = (size_t) w * h;
    const float cut = LRF_KNOB("DCUT", 2.0f) * strength, wien = LRF_KNOB("DWIE", 0.85f) * strength * strength;
    alignas(32) float thr[NN], ns[NN];
    for (int i = 0; i < NN; ++i) { thr[i] = cut * cut * psd[i]; ns[i] = wien * psd[i]; }
    ns[0] = 0;
    alignas(32) float ithr[NN];
    const float NB = LRF_KNOB("DNB", 0.25f);
    for (int i = 0; i < NN; ++i) ithr[i] = 1.f / thr[i];
    Buf px(n), pilot(n), sum(n), wt(n);
    for (size_t i = 0; i < n; ++i) px[i] = p[i] * nv[i];
    const float* win = dct().win;
    auto starts = [&](int len, int at) { std::vector<int> v; for (int q = -(((at % step) + step) % step); q <= len - N + step - 1; q += step) v.push_back(clampi(q, 0, len - N)); return v; };
    const std::vector<int> xs = starts(w, x0), ys = starts(h, y0);
    for (int pass = 0; pass < 2; ++pass) {
        std::fill(sum.v.begin(), sum.v.end(), 0.f); std::fill(wt.v.begin(), wt.v.end(), 0.f);
        for (int y : ys)
            for (int x : xs) {
                alignas(32) float a[NN], c[NN], e[NN];
                const size_t at = (size_t) y * w + x;
                load(&px[at], w, a); forward(a, c);
                float used = 1.f;
                if (pass == 0) {
                    // Texture gathers: a coefficient is believed by itself and by the ones next to it. A lonely one just above the noise is
                    // chance, and it would show as a stripe across the block.
                    alignas(32) float z[(N + 2) * (N + 2)] = {}, hz[(N + 2) * (N + 2)];
                    for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) z[(v + 1) * (N + 2) + u + 1] = c[v * N + u] * c[v * N + u] * ithr[v * N + u];
                    z[N + 3] = 0.5f * (z[N + 4] + z[2 * N + 5]);   // the mean of the block says nothing about texture
                    // Fine stripes, exactly along the rows or the columns: a sensor reads by rows and columns, and its small errors have that
                    // shape in every frame, so comparing halves of the burst does not show them. A straight edge of the scene fills its whole
                    // line of frequencies; a stripe of the sensor is alone in its own, and there it is not believed.
                    {
                        float a = z[N + 2 + kAxis], b = z[(kAxis) * (N + 2) + 1];
                        for (int u = kAxis; u < N; ++u) {
                            float &p = z[N + 2 + u + 1], &q = z[(u + 1) * (N + 2) + 1];
                            const float p0 = p, q0 = q, room = LRF_KNOB("DAX", 1.f);
                            p = std::min(p0, room * (a + z[N + 2 + u + 2])); q = std::min(q0, room * (b + z[(u + 2) * (N + 2) + 1]));
                            a = p0; b = q0;
                        }
                    }
                    for (int v = 0; v < N + 2; ++v) for (int u = 1; u <= N; ++u) { const float* q = z + v * (N + 2) + u; hz[v * (N + 2) + u] = q[-1] + q[0] + q[1]; }
                    float cnt = 0;
                    for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) {
                        const int i = (v + 1) * (N + 2) + u + 1;
                        const float e = 0.5f * z[i] + 0.5f * NB * (hz[i - N - 2] + hz[i] + hz[i + N + 2]), g = clampf(1.6f * (1.f - 1.f / (e + 1e-6f)), 0.f, 1.f);
                        c[v * N + u] *= v + u ? g : 1.f; cnt += g * g;
                    }
                    used = 1.f + cnt;
                } else {
                    load(&pilot[at], w, a); forward(a, e);
                    float g2 = 0;
                    for (int i = 0; i < NN; ++i) { const float s2 = e[i] * e[i], g = s2 / (s2 + ns[i] + 1e-12f); c[i] *= g; g2 += g * g; }
                    used = 1.f + g2;
                }
                backward(c, a);
                const float q = 1.f / used;   // the simpler the block, the surer
                for (int j = 0; j < N; ++j) {
                    float *o = &sum[at + (size_t) j * w], *z = &wt[at + (size_t) j * w];
                    const float *f = a + j * N, *g = win + j * N;
                    for (int i = 0; i < N; ++i) { o[i] += q * g[i] * f[i]; z[i] += q * g[i]; }
                }
            }
        for (size_t i = 0; i < n; ++i) pilot[i] = sum[i] / std::max(wt[i], 1e-9f);
    }
    for (size_t i = 0; i < n; ++i) { const float q = keep ? keep[i] : 0.f; p[i] = (q * px[i] + (1.f - q) * pilot[i]) / nv[i]; }
}

constexpr float kr = 0.229f, kb = 0.079f;   // brightness as it is seen (P3), not an average where a very amplified blue would weigh too much

/** What both the measure and the cleaning need of a tile: the noise expected at each pixel and, if there are halves, their difference. */
struct Ground {
    int w = 0, h = 0, cw = 0, ch = 0;
    std::vector<float> model, half;     // variance by the noise model, for brightness and at the resolution of colour
    std::vector<float> d[3];            // difference of the halves: brightness, red − green, blue − green
    std::vector<float> tmp;
};
void prepare(const Tile& t, Ground* o) {
    const int S = t.scale, q = 2 * S, w = t.r.w, h = t.r.h, cw = w / q, ch = h / q;
    const size_t n = (size_t) w * h, cn = (size_t) cw * ch;
    o->w = w; o->h = h; o->cw = cw; o->ch = ch;
    std::vector<float>& z = o->d[0];
    z.resize(n); o->model.resize(n); o->half.resize(cn);
    for (size_t i = 0; i < n; ++i) z[i] = t.sigma.d[i] * t.sigma.d[i];
    blur(z.data(), o->model.data(), w, h, 2, o->tmp);                              // without its own noise
    for (size_t i = 0; i < n; ++i) o->model[i] = std::max(o->model[i], 1e-10f);   // the running sum can leave a trace below zero
    const float ia = 1.f / (float) (q * q);
    for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) {
        float m = 0;
        for (int j = 0; j < q; ++j) for (int i = 0; i < q; ++i) m += o->model[(size_t) (y * q + j) * w + x * q + i];
        o->half[(size_t) y * cw + x] = m * ia;
    }
    if (!t.halves) return;
    for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) { const size_t i = (size_t) y * w + x, p = (size_t) (y / S) * t.d0.w + x / S; z[i] = t.dg.d[i] == 0.f ? 0.f : t.dg.d[i] + kr * t.d0.d[p] + kb * t.d1.d[p]; }
    for (int c = 0; c < 2; ++c) {
        const Plane& D = c ? t.d1 : t.d0;
        o->d[c + 1].resize(cn);
        for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) o->d[c + 1][(size_t) y * cw + x] = 0.25f * (D.row(2 * y)[2 * x] + D.row(2 * y)[2 * x + 1] + D.row(2 * y + 1)[2 * x] + D.row(2 * y + 1)[2 * x + 1]);
    }
}

/** 1 / the size that the noise really has around each point. usual: how the noise of the whole photo compares with its model. */
void localNoise(const std::vector<float>& d, const float* model, int W, int H, int r, float usual, float* inv, std::vector<float>& tmp) {
    const size_t m = (size_t) W * H;
    std::vector<float> a(m), b(m), A(m), B(m);
    for (size_t i = 0; i < m; ++i) { a[i] = d[i] * d[i]; b[i] = d[i] != 0.f ? model[i] : 0.f; }
    blur(a.data(), A.data(), W, H, r, tmp); blur(b.data(), B.data(), W, H, r, tmp);
    for (size_t i = 0; i < m; ++i) { const float q = B[i] > 0.3f * model[i] ? std::max(A[i], 0.f) / B[i] : usual; inv[i] = 1.f / std::sqrt(model[i] * clampf(q, 0.5f * usual, LRF_KNOB("LNU", 2.5f) * usual) + 1e-14f); }
}

}  // namespace

/**
 * Blots of colour wider than a block of the fine stage (32 px of the sensor), which are the ones that show when a dark photo is lifted.
 * Solved on the whole picture at a quarter of its size, where a block covers 64 px and there are no tiles to join. The size of the
 * noise is read from the finest detail of this small colour plane itself: at this size it is almost only noise.
 */
WideColour wideColour(const Guide& g, const FrameMeta& m, float strength) {
    WideColour o;
    const int w = g.rgb.g.w / 2, h = g.rgb.g.h / 2;
    if (w < 4 * N || h < 4 * N || strength <= 0.01f) return o;
    std::vector<float> C[2], nv((size_t) w * h), model((size_t) w * h), tmp;
    for (auto& c : C) c.resize((size_t) w * h);
    for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) {
        float r = 0, gg = 0, b = 0, k = 0;
        for (int j = 0; j < 2; ++j) for (int i = 0; i < 2; ++i) { const int X = 2 * x + i, Y = 2 * y + j; const float G = g.rgb.g.row(Y)[X]; gg += G; r += g.rgb.r.row(Y)[X] - G; b += g.rgb.b.row(Y)[X] - G; k += g.weight.row(Y)[X]; }
        const size_t i = (size_t) y * w + x;
        C[0][i] = 0.25f * r; C[1][i] = 0.25f * b;
        model[i] = (m.noiseS * std::max(0.25f * gg, 0.f) + m.noiseO) / std::max(0.25f * k, 0.5f);
    }
    blur(model.data(), nv.data(), w, h, 3, tmp);
    for (float& v : nv) v = 1.f / std::sqrt(std::max(v, 1e-12f));
    Pool::get().run(2, [&](int c, int) {
        Shelf here;   // planes of another size: they go with this function
        const ShelfOf mine(here);
        std::vector<float> tmp;
        std::vector<float> bands[N];
        collect(C[c].data(), nv.data(), w, h, 0, bands);
        std::vector<float> top;
        for (int k = 9; k < N; ++k) top.insert(top.end(), bands[k].begin(), bands[k].end());
        if (top.size() < 500) return;
        std::nth_element(top.begin(), top.begin() + (long) (top.size() / 2), top.end());
        const float level = top[top.size() / 2] / 0.4549f;
        float psd[NN];
        std::fill(psd, psd + NN, level * LRF_KNOB("WLEV", 1.f));
        std::vector<float> was = C[c];
        clean(C[c].data(), nv.data(), psd, w, h, 0, 0, 5, strength * LRF_KNOB("WSTR", 1.15f), nullptr);
        Plane& p = c ? o.d1 : o.d0;
        p.resize(w, h);
        for (size_t i = 0; i < was.size(); ++i) was[i] = C[c][i] - was[i];
        blur(was.data(), p.d.data(), w, h, 1, tmp);
    });
    if (o.d0.empty() || o.d1.empty()) return WideColour();
    return o;
}

/** How the noise of this photo is, by frequency and against its model, pooled from some tiles spread over it. */
NoiseShape measureNoise(const std::vector<Tile>& tiles) {
    NoiseShape o;
    std::vector<float> bands[3][N];
    double got[3] = {0, 0, 0}, said[3] = {0, 0, 0};
    std::mutex mu;
    const auto one = [&](int j, int) {
        const Tile& t = tiles[(size_t) j];
        if (!t.halves) return;
        Ground q;
        prepare(t, &q);
        std::vector<float> mine[3][N];
        double a[3] = {0, 0, 0}, b[3] = {0, 0, 0};
        for (int c = 0; c < 3; ++c) {
            const std::vector<float>&d = q.d[c], &m = c ? q.half : q.model;
            const int w = c ? q.cw : q.w, h = c ? q.ch : q.h;
            for (size_t i = 0; i < d.size(); ++i) if (d[i] != 0.f) { a[c] += d[i] * d[i]; b[c] += m[i]; }
            if (b[c] <= 0) continue;
            std::vector<float> inv(d.size());
            localNoise(d, m.data(), w, h, c ? 8 : 12, (float) (a[c] / b[c]), inv.data(), q.tmp);
            collect(d.data(), inv.data(), w, h, 0, mine[c]);
        }
        std::lock_guard<std::mutex> l(mu);
        for (int c = 0; c < 3; ++c) { got[c] += a[c]; said[c] += b[c]; for (int k = 0; k < N; ++k) bands[c][k].insert(bands[c][k].end(), mine[c][k].begin(), mine[c][k].end()); }
    };
    if (tiles.size() == 1) one(0, 0);   // may be called from a job of the pool, which cannot wait for itself
    else Pool::get().run((int) tiles.size(), one);
    o.known = true;
    for (int c = 0; c < 3; ++c) { o.known = o.known && said[c] > 0 && shapeOf(bands[c], o.band[c]); o.size[c] = said[c] > 0 ? (float) (got[c] / said[c]) : 1.f; }
    return o;
}

void denoiseTile(Tile& t, float strength, const NoiseShape* shared, const WideColour* wide) {
    if (strength <= 0.01f) return;
    const int S = t.scale, w = t.r.w, h = t.r.h, cw = w / (2 * S), ch = h / (2 * S);
    const size_t n = (size_t) w * h, cn = (size_t) cw * ch;
    float *R = t.r.d.data(), *G = t.g.d.data(), *B = t.b.d.data();
    Ground gr;
    for (auto* v : {&gr.model, &gr.d[0], &gr.tmp}) *v = Shelf::mine().take(n + (size_t) w);
    for (auto* v : {&gr.half, &gr.d[1], &gr.d[2]}) *v = Shelf::mine().take(cn);
    struct Return { Ground& g; ~Return() { for (auto* v : {&g.model, &g.half, &g.d[0], &g.d[1], &g.d[2], &g.tmp}) Shelf::mine().give(std::move(*v)); } } back{gr};
    prepare(t, &gr);
    const std::vector<float>& m1 = gr.model;
    Buf Y(n), nv(n), tmp(n + (size_t) w);
    std::vector<float> c0(cn), c1(cn);
    for (size_t i = 0; i < n; ++i) Y[i] = G[i] + kr * (R[i] - G[i]) + kb * (B[i] - G[i]);
    // Nothing is asked for where the merge already left it clean: noise that nobody sees is not worth a grain of texture
    Buf keep(n);
    float most = 0;
    const float grain = LRF_KNOB("DKEEP", 0.10f);
    for (size_t i = 0; i < n; ++i) { const float a = std::min(1.f, strength) * smoothstep(LRF_KNOB("AMA", 0.003f), LRF_KNOB("AMB", 0.010f), std::sqrt(m1[i]) / (std::max(Y[i], 0.f) + 0.02f)); most = std::max(most, a); keep[i] = 1.f - a * (1.f - grain); }
    if (most < 0.02f) return;
    float psd[NN];
    NoiseShape own;
    if (!shared && t.halves) { std::vector<Tile> one(1); one[0] = t; own = measureNoise(one); shared = &own; }   // on its own (tests, small pictures)
    const bool told = t.halves && shared && shared->known;
    if (told) { localNoise(gr.d[0], m1.data(), w, h, 12, shared->size[0], nv.data(), tmp); spread(shared->band[0], psd); }
    else { for (size_t i = 0; i < n; ++i) nv[i] = 1.f / std::sqrt(m1[i] + 1e-14f); expected(kLight, 1.f, psd); }
    clean(Y.data(), nv.data(), psd, w, h, t.x * S, t.y * S, (int) LRF_KNOB("DSTEP", 5.f), strength, keep.data());

    // ---- colour, at half the resolution of the sensor
    const int q = 2 * S;
    std::vector<float> nc(cn);
    const float ia = 1.f / (q * q);
    for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) {
        float a = 0, b = 0;
        for (int j = 0; j < q; ++j) for (int i = 0; i < q; ++i) { const size_t o = (size_t) (y * q + j) * w + x * q + i; a += R[o] - G[o]; b += B[o] - G[o]; }
        const size_t o = (size_t) y * cw + x;
        c0[o] = a * ia; c1[o] = b * ia;
    }
    const std::vector<float> r0 = c0, r1 = c1;
    const bool wider = wide && !wide->d0.empty();
    if (wider)   // the blots that are wider than these blocks, already found in the whole picture
        for (int c = 0; c < 2; ++c) {
            const Plane& D = c ? wide->d1 : wide->d0;
            std::vector<float>& C = c ? c1 : c0;
            for (int y = 0; y < ch; ++y) {
                const float v = clampf((t.y + 2 * y + 1.f) / 4.f - 0.5f, 0.f, (float) (D.h - 1)); const int yi = (int) v, yj = std::min(yi + 1, D.h - 1); const float fy = v - yi, *a = D.row(yi), *b = D.row(yj);
                for (int x = 0; x < cw; ++x) { const float u = clampf((t.x + 2 * x + 1.f) / 4.f - 0.5f, 0.f, (float) (D.w - 1)); const int xi = (int) u, xj = std::min(xi + 1, D.w - 1); const float fx = u - xi; C[(size_t) y * cw + x] += (a[xi] * (1 - fx) + a[xj] * fx) * (1 - fy) + (b[xi] * (1 - fx) + b[xj] * fx) * fy; }
            }
        }
    for (int c = 0; c < 2; ++c) {
        std::vector<float>& C = c ? c1 : c0;
        if (told) { localNoise(gr.d[c + 1], gr.half.data(), cw, ch, 8, shared->size[c + 1], nc.data(), tmp); spread(shared->band[c + 1], psd); }
        else { for (size_t i = 0; i < cn; ++i) nc[i] = 1.f / std::sqrt(gr.half[i] + 1e-14f); expected(kColour, 0.16f * (c ? t.noiseB : t.noiseR) + 0.68f, psd); }
        if (wider) for (int i = 0; i < NN; ++i) { const int b = dct().band[i]; psd[i] *= b <= 2 ? LRF_KNOB("WLOW", 0.35f) : b == 3 ? 0.6f : 1.f; }   // what is left of them
        clean(C.data(), nc.data(), psd, cw, ch, t.x >> 1, t.y >> 1, (int) LRF_KNOB("DSTEPC", 6.f), strength * LRF_KNOB("DCHR", 1.08f), nullptr);
    }
    // back to every pixel: the clean colour, plus what each pixel had beyond it as far as it exceeds what the halves differ in the same
    Buf up(n), fine(n), e(n), z(n), follow(n), one(n), two(n);
    auto enlarge = [&](const std::vector<float>& C) {
        for (int y = 0; y < h; ++y) {
            const float v = clampf((y + 0.5f) / q - 0.5f, 0.f, (float) (ch - 1)); const int yi = (int) v, yj = std::min(yi + 1, ch - 1); const float fy = v - yi;
            const float *a = &C[(size_t) yi * cw], *b = &C[(size_t) yj * cw];
            float* o = &up[(size_t) y * w];
            for (int x = 0; x < w; ++x) {
                const float u = clampf((x + 0.5f) / q - 0.5f, 0.f, (float) (cw - 1)); const int xi = (int) u, xj = std::min(xi + 1, cw - 1); const float fx = u - xi;
                o[x] = (a[xi] * (1 - fx) + a[xj] * fx) * (1 - fy) + (b[xi] * (1 - fx) + b[xj] * fx) * fy;
            }
        }
    };
    // Inside a small place what changes from pixel to pixel is mostly the light that falls on it, and light multiplies the three colours by
    // the same: the colour difference follows the brightness. Added as a constant it would bleach the lit grains and stain the dark ones.
    std::fill(follow.v.begin(), follow.v.end(), 1.f);
    if (const float much = LRF_KNOB("DRAT", 1.f); much > 0.f) {
        std::vector<float> mean(cn);
        for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) { float a = 0; for (int j = 0; j < q; ++j) for (int i = 0; i < q; ++i) a += Y[(size_t) (y * q + j) * w + x * q + i]; mean[(size_t) y * cw + x] = a * ia; }
        enlarge(mean);
        for (size_t i = 0; i < n; ++i) { const float e = LRF_KNOB("DRE", 3.f) * std::sqrt(m1[i]); follow[i] = 1.f + much * (clampf((std::max(Y[i], 0.f) + e) / (std::max(up[i], 0.f) + e), 0.5f, 1.6f) - 1.f); }
    }
    Buf* const out[2] = {&one, &two};
    for (int c = 0; c < 2; ++c) {
        const float* P = c ? B : R;
        // noise of that detail
        if (t.halves) {
            const Plane& D = c ? t.d1 : t.d0;
            enlarge(gr.d[c + 1]);
            for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) { const size_t i = (size_t) y * w + x; const float d = D.row(y / S)[x / S], f = d == 0.f ? 0.f : d - up[i]; z[i] = f * f; }
            blur(z.data(), e.data(), w, h, 8 * S, tmp);
            for (size_t i = 0; i < n; ++i) e[i] = std::max(e[i], 0.15f * m1[i]);
        } else for (size_t i = 0; i < n; ++i) e[i] = 0.35f * (0.5f + 0.5f * (c ? t.noiseB : t.noiseR)) * m1[i];
        enlarge(c ? r1 : r0);   // against the colour as it came, not the clean one: the blots would come back
        for (size_t i = 0; i < n; ++i) { fine[i] = P[i] - G[i] - up[i] * follow[i]; z[i] = fine[i] * fine[i]; }
        enlarge(c ? c1 : c0);
        Buf& o = *out[c];
        blur(z.data(), o.data(), w, h, 2 * S, tmp);
        const float lam = LRF_KNOB("DCF", 3.2f) * strength * strength;
        for (size_t i = 0; i < n; ++i) o[i] = up[i] * follow[i] + fine[i] * std::max(0.f, 1.f - lam * e[i] / (std::max(o[i], 0.f) + 1e-14f));
    }
    for (size_t i = 0; i < n; ++i) {
        // where the signal sinks into the noise its colour cannot be known: it fades out instead of showing as blots
        const float l = std::max(Y[i], 0.f), f = l * l / (l * l + LRF_KNOB("DFADE", 2.5f) * m1[i] + 1e-14f);
        const float q = (keep[i] - grain) / (1.f - grain), a0 = R[i] - G[i], b0 = B[i] - G[i];
        const float a = one[i] * f + q * (a0 - one[i] * f), b = two[i] * f + q * (b0 - two[i] * f), g = Y[i] - kr * a - kb * b;
        G[i] = g; R[i] = g + a; B[i] = g + b;
    }
}

}  // namespace lrf
