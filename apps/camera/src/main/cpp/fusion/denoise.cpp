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

#include <cmath>
#include <cstring>

namespace lrf {

namespace {

constexpr int N = 16, NN = N * N;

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

struct Work {
    std::vector<float> v, x, pilot, sum, wt, nd, m1, m2, tmp;
};

/** Noise of each frequency in the difference of the halves, already divided by the local size of the noise. */
bool measure(const float* d, const float* nv, int w, int h, float* psd) {
    std::vector<float> s[N];
    alignas(32) float b[NN], c[NN];
    int blocks = 0;
    for (int y = 0; y + N <= h; y += N)
        for (int x = 0; x + N <= w; x += N) {
            float z = 0, e = 0;
            for (int j = 0; j < N; ++j) for (int i = 0; i < N; ++i) { const size_t q = (size_t) (y + j) * w + x + i; const float f = d[q] * nv[q]; b[j * N + i] = f; z += f == 0.f; e += f * f; }
            if (z > 0.1f * NN || e <= 0) continue;   // one of the halves is missing here
            forward(b, c); ++blocks;
            for (int k = 0; k < NN; ++k) s[dct().band[k]].push_back(c[k] * c[k]);
        }
    if (blocks < 24) return false;
    float r[N];
    for (int k = 0; k < N; ++k) {   // the median does not notice the few blocks where something moved between the halves
        auto& q = s[k];
        std::nth_element(q.begin(), q.begin() + (long) (q.size() / 2), q.end());
        r[k] = q[q.size() / 2] / 0.4549f;
    }
    for (int k = 0; k < NN; ++k) psd[k] = std::max(r[dct().band[k]], 0.004f);
    return true;
}

/**
 * Cleans the plane [p] (w×h). nv: 1 / size of the noise at each pixel. psd: its share in each frequency. keep: how much of what is
 * taken for noise stays, pixel by pixel (null = nothing). x0, y0: position of the plane on the sensor, so that the blocks do not depend on the tiles.
 */
void clean(float* p, const float* nv, const float* psd, int w, int h, int x0, int y0, int step, float strength, const float* keep, Work& k) {
    const size_t n = (size_t) w * h;
    const float cut = LRF_KNOB("DCUT", 2.0f) * strength, wien = LRF_KNOB("DWIE", 1.0f) * strength * strength;
    alignas(32) float thr[NN], ns[NN];
    for (int i = 0; i < NN; ++i) { thr[i] = cut * cut * psd[i]; ns[i] = wien * psd[i]; }
    ns[0] = 0;
    alignas(32) float ithr[NN];
    const float NB = LRF_KNOB("DNB", 0.25f);
    for (int i = 0; i < NN; ++i) ithr[i] = 1.f / thr[i];
    k.x.resize(n); k.pilot.resize(n);
    for (size_t i = 0; i < n; ++i) k.x[i] = p[i] * nv[i];
    const float* win = dct().win;
    auto starts = [&](int len, int at) { std::vector<int> v; for (int q = -(((at % step) + step) % step); q <= len - N + step - 1; q += step) v.push_back(clampi(q, 0, len - N)); return v; };
    const std::vector<int> xs = starts(w, x0), ys = starts(h, y0);
    for (int pass = 0; pass < 2; ++pass) {
        k.sum.assign(n, 0.f); k.wt.assign(n, 0.f);
        for (int y : ys)
            for (int x : xs) {
                alignas(32) float a[NN], c[NN], e[NN];
                const size_t at = (size_t) y * w + x;
                load(&k.x[at], w, a); forward(a, c);
                float used = 1.f;
                if (pass == 0) {
                    // Texture gathers: a coefficient is believed by itself and by the ones next to it. A lonely one just above the noise is
                    // chance, and it would show as a stripe across the block.
                    alignas(32) float z[(N + 2) * (N + 2)] = {}, hz[(N + 2) * (N + 2)];
                    for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) z[(v + 1) * (N + 2) + u + 1] = c[v * N + u] * c[v * N + u] * ithr[v * N + u];
                    z[N + 3] = 0.5f * (z[N + 4] + z[2 * N + 5]);   // the mean of the block says nothing about texture
                    for (int v = 0; v < N + 2; ++v) for (int u = 1; u <= N; ++u) { const float* q = z + v * (N + 2) + u; hz[v * (N + 2) + u] = q[-1] + q[0] + q[1]; }
                    float cnt = 0;
                    for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) {
                        const int i = (v + 1) * (N + 2) + u + 1;
                        const float e = 0.5f * z[i] + 0.5f * NB * (hz[i - N - 2] + hz[i] + hz[i + N + 2]), g = clampf(1.6f * (1.f - 1.f / (e + 1e-6f)), 0.f, 1.f);
                        c[v * N + u] *= v + u ? g : 1.f; cnt += g * g;
                    }
                    used = 1.f + cnt;
                } else {
                    load(&k.pilot[at], w, a); forward(a, e);
                    float g2 = 0;
                    for (int i = 0; i < NN; ++i) { const float s2 = e[i] * e[i], g = s2 / (s2 + ns[i] + 1e-12f); c[i] *= g; g2 += g * g; }
                    used = 1.f + g2;
                }
                backward(c, a);
                const float q = 1.f / used;   // the simpler the block, the surer
                for (int j = 0; j < N; ++j) {
                    float *o = &k.sum[at + (size_t) j * w], *z = &k.wt[at + (size_t) j * w];
                    const float *f = a + j * N, *g = win + j * N;
                    for (int i = 0; i < N; ++i) { o[i] += q * g[i] * f[i]; z[i] += q * g[i]; }
                }
            }
        for (size_t i = 0; i < n; ++i) k.pilot[i] = k.sum[i] / std::max(k.wt[i], 1e-9f);
    }
    for (size_t i = 0; i < n; ++i) { const float q = keep ? keep[i] : 0.f; p[i] = (q * k.x[i] + (1.f - q) * k.pilot[i]) / nv[i]; }
}

}  // namespace

void denoiseTile(Tile& t, float strength, const float* texture, std::vector<Plane>&) {
    if (strength <= 0.01f) return;
    thread_local Work k;
    const int S = t.scale, w = t.r.w, h = t.r.h, cw = w / (2 * S), ch = h / (2 * S);
    const size_t n = (size_t) w * h, cn = (size_t) cw * ch;
    float *R = t.r.d.data(), *G = t.g.d.data(), *B = t.b.d.data();
    const float* Z = t.sigma.d.data();
    constexpr float kr = 0.229f, kb = 0.079f;   // brightness as it is seen (P3), not an average where a very amplified blue would weigh too much
    std::vector<float> Y(n), nv(n), dif(n), c0(cn), c1(cn), y2(cn);
    for (size_t i = 0; i < n; ++i) { Y[i] = G[i] + kr * (R[i] - G[i]) + kb * (B[i] - G[i]); dif[i] = Z[i] * Z[i]; }
    k.m1.resize(n); k.m2.resize(n);
    blur(dif.data(), k.m1.data(), w, h, 2, k.tmp);                    // variance that the noise model expects, without its own noise
    for (size_t i = 0; i < n; ++i) k.m1[i] = std::max(k.m1[i], 1e-10f);   // the running sum can leave a trace below zero
    // Nothing is asked for where the merge already left it clean: noise that nobody sees is not worth a grain of texture
    std::vector<float> keep(n);
    float most = 0;
    const float grain = LRF_KNOB("DKEEP", 0.10f);
    for (size_t i = 0; i < n; ++i) { const float a = std::min(1.f, strength) * smoothstep(LRF_KNOB("AMA", 0.003f), LRF_KNOB("AMB", 0.010f), std::sqrt(k.m1[i]) / (std::max(Y[i], 0.f) + 0.02f)); most = std::max(most, a); keep[i] = 1.f - a * (1.f - grain); }
    if (most < 0.02f) return;
    float psd[NN];
    auto local = [&](std::vector<float>& d, const float* model, int W, int H, int r, float* inv) {
        // the size that the noise really has around each point, against the one expected
        const size_t m = (size_t) W * H;
        std::vector<float> a(m), b(m);
        for (size_t i = 0; i < m; ++i) { const bool on = d[i] != 0.f; a[i] = d[i] * d[i]; b[i] = on ? model[i] : 0.f; }
        std::vector<float> A(m), Bm(m);
        blur(a.data(), A.data(), W, H, r, k.tmp); blur(b.data(), Bm.data(), W, H, r, k.tmp);
        double sa = 0, sb = 0; for (size_t i = 0; i < m; ++i) { sa += a[i]; sb += b[i]; }
        const float all = sb > 0 ? (float) (sa / sb) : 1.f;
        for (size_t i = 0; i < m; ++i) { const float q = Bm[i] > 0.3f * model[i] ? std::max(A[i], 0.f) / Bm[i] : all; inv[i] = 1.f / std::sqrt(model[i] * clampf(q, 0.5f * all, 2.5f * all) + 1e-14f); }
        return all;
    };
    (void) texture;
    if (t.halves) {
        for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) { const size_t i = (size_t) y * w + x, q = (size_t) (y / S) * t.d0.w + x / S; dif[i] = t.dg.d[i] == 0.f ? 0.f : t.dg.d[i] + kr * t.d0.d[q] + kb * t.d1.d[q]; }
        local(dif, k.m1.data(), w, h, 12, nv.data());
        if (!measure(dif.data(), nv.data(), w, h, psd)) expected(kLight, 1.f, psd);
    } else { for (size_t i = 0; i < n; ++i) nv[i] = 1.f / std::sqrt(k.m1[i] + 1e-14f); expected(kLight, 1.f, psd); }
    if (LRF_KNOB("DSHOW", 0.f) > 0) { static std::mutex mu; std::lock_guard<std::mutex> l(mu); std::printf("psd luz"); for (int i = 0; i < N; ++i) std::printf(" %.2f", psd[i]); std::printf("\n"); }
    clean(Y.data(), nv.data(), psd, w, h, t.x * S, t.y * S, (int) LRF_KNOB("DSTEP", 5.f), strength, keep.data(), k);

    // ---- colour, at half the resolution of the sensor
    const int q = 2 * S;
    std::vector<float> mo(cn), dc(cn), nc(cn);
    const float ia = 1.f / (q * q);
    for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) {
        float a = 0, b = 0, m = 0;
        for (int j = 0; j < q; ++j) for (int i = 0; i < q; ++i) { const size_t o = (size_t) (y * q + j) * w + x * q + i; a += R[o] - G[o]; b += B[o] - G[o]; m += k.m1[o]; }
        const size_t o = (size_t) y * cw + x;
        c0[o] = a * ia; c1[o] = b * ia; mo[o] = m * ia;
    }
    const std::vector<float> r0 = c0, r1 = c1;
    for (int c = 0; c < 2; ++c) {
        std::vector<float>& C = c ? c1 : c0;
        const float ratio = 0.16f * (c ? t.noiseB : t.noiseR) + 0.68f;
        expected(kColour, ratio, psd);
        if (t.halves) {
            const Plane& D = c ? t.d1 : t.d0;
            for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) dc[(size_t) y * cw + x] = 0.25f * (D.row(2 * y)[2 * x] + D.row(2 * y)[2 * x + 1] + D.row(2 * y + 1)[2 * x] + D.row(2 * y + 1)[2 * x + 1]);
            local(dc, mo.data(), cw, ch, 8, nc.data());
            if (!measure(dc.data(), nc.data(), cw, ch, psd)) expected(kColour, ratio, psd);
        } else for (size_t i = 0; i < cn; ++i) nc[i] = 1.f / std::sqrt(mo[i] + 1e-14f);
        if (LRF_KNOB("DSHOW", 0.f) > 0) { static std::mutex mu; std::lock_guard<std::mutex> l(mu); std::printf("psd c%d", c); for (int i = 0; i < N; ++i) std::printf(" %.2f", psd[i]); std::printf("\n"); }
        clean(C.data(), nc.data(), psd, cw, ch, t.x >> 1, t.y >> 1, (int) LRF_KNOB("DSTEPC", 6.f), strength * LRF_KNOB("DCHR", 1.08f), nullptr, k);
    }
    // back to every pixel: the clean colour, plus what each pixel had beyond it as far as it exceeds what the halves differ in the same
    std::vector<float> &up = k.m2, fine(n), e(n), z(n);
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
    std::vector<float> out[2];
    for (int c = 0; c < 2; ++c) {
        const float* P = c ? B : R;
        // noise of that detail
        if (t.halves) {
            const Plane& D = c ? t.d1 : t.d0;
            for (int y = 0; y < ch; ++y) for (int x = 0; x < cw; ++x) dc[(size_t) y * cw + x] = 0.25f * (D.row(2 * y)[2 * x] + D.row(2 * y)[2 * x + 1] + D.row(2 * y + 1)[2 * x] + D.row(2 * y + 1)[2 * x + 1]);
            enlarge(dc);
            for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) { const size_t i = (size_t) y * w + x; const float d = D.row(y / S)[x / S], f = d == 0.f ? 0.f : d - up[i]; z[i] = f * f; }
            blur(z.data(), e.data(), w, h, 8 * S, k.tmp);
            for (size_t i = 0; i < n; ++i) e[i] = std::max(e[i], 0.15f * k.m1[i]);
        } else for (size_t i = 0; i < n; ++i) e[i] = 0.35f * (0.5f + 0.5f * (c ? t.noiseB : t.noiseR)) * k.m1[i];
        enlarge(c ? r1 : r0);   // against the colour as it came, not the clean one: the blots would come back
        for (size_t i = 0; i < n; ++i) { fine[i] = P[i] - G[i] - up[i]; z[i] = fine[i] * fine[i]; }
        enlarge(c ? c1 : c0);
        std::vector<float>& o = out[c];
        o.resize(n);
        blur(z.data(), o.data(), w, h, 2 * S, k.tmp);
        const float lam = LRF_KNOB("DCF", 1.4f) * strength * strength;
        for (size_t i = 0; i < n; ++i) o[i] = up[i] + fine[i] * std::max(0.f, 1.f - lam * e[i] / (std::max(o[i], 0.f) + 1e-14f));
    }
    for (size_t i = 0; i < n; ++i) {
        // where the signal sinks into the noise its colour cannot be known: it fades out instead of showing as blots
        const float l = std::max(Y[i], 0.f), f = l * l / (l * l + LRF_KNOB("DFADE", 2.5f) * k.m1[i] + 1e-14f);
        const float q = (keep[i] - grain) / (1.f - grain), a0 = R[i] - G[i], b0 = B[i] - G[i];
        const float a = out[0][i] * f + q * (a0 - out[0][i] * f), b = out[1][i] * f + q * (b0 - out[1][i] * f), g = Y[i] - kr * a - kb * b;
        G[i] = g; R[i] = g + a; B[i] = g + b;
    }
}

}  // namespace lrf
