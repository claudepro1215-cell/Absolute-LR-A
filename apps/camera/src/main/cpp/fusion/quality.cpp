// How much each frame is worth, place by place.
//
// A burst taken by hand is not made of equal frames: one catches a shake, another is taken while the lens still moves. They
// show the same scene, so the ghost mask accepts them, and averaging them washes out the texture that the good ones caught.
//
// Here the fine contrast of every frame (energy of short differences, minus what noise explains) is compared with the best
// one, in cells of 32 px. A frame that has only the fraction k of the contrast brings an error of (1 − k)² of the texture,
// and that error is the same in all the blurred frames, so it does not average out as noise does. The weight that balances
// both is 1 / (1 + N·texture/noise·(1 − k)²): on a wall, or where noise hides everything, a blurred frame counts as much as
// the others and cleans; on letters and fibres it hardly counts.
#include "fusion.h"
#include "pool.h"

#include <cmath>

namespace lrf {

namespace {
constexpr int kCell = 32;
}

Quality frameQuality(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref) {
    const int n = b.count(), nx = b.w / kCell, ny = b.h / kCell;
    Quality out;
    if (nx < 3 || ny < 3) return out;
    const int gx0 = s.cfa == 0 || s.cfa == 3 ? 1 : 0;   // first green of an even row
    const size_t cells = (size_t) nx * ny;
    std::vector<Plane> E((size_t) n, Plane(nx, ny)), V((size_t) n, Plane(nx, ny));
    Pool::get().run(n * ny, [&](int job, int) {
        const int i = job / ny, cy = job % ny;
        const Burst::Frame& f = b.frames[(size_t) i];
        const float k = 1.f / (s.white - s.black[1]) / f.m.ev, bl = s.black[1], top = s.black[1] + 0.9f * (s.white - s.black[1]);
        for (int cx = 0; cx < nx; ++cx) {
            float u = 0, v = 0;
            if (i != ref) flows[(size_t) i].at((cx + 0.5f) * kCell, (cy + 0.5f) * kCell, &u, &v);
            const int x0 = clampi((cx * kCell + (int) std::lround(u)) & ~1, 0, b.w - kCell - 4) + gx0, y0 = clampi((cy * kCell + (int) std::lround(v)) & ~1, 0, b.h - kCell - 4);
            float e = 0, l = 0, burnt = 0;
            for (int y = y0; y < y0 + kCell; y += 2) {
                const uint16_t *p = f.px.data() + (size_t) y * b.w, *q = p + 2 * (size_t) b.w;
                for (int x = x0; x < x0 + kCell; x += 2) {
                    const float c = p[x], h = (float) p[x + 2] - c, d = (float) q[x] - c;
                    e += h * h + d * d; l += c; burnt += c > top;
                }
            }
            constexpr float N = (kCell / 2) * (kCell / 2);
            const float gain = f.gain(y0 + kCell / 2), kk = k * gain;
            const float lvl = std::max(l / N - bl, 0.f) * kk, noise = (f.m.noiseS * lvl * f.m.ev + f.m.noiseO) / (f.m.ev * f.m.ev) * gain * gain;
            E[(size_t) i].row(cy)[cx] = e / N * kk * kk - 4.f * noise;   // two differences, each with twice the noise
            V[(size_t) i].row(cy)[cx] = burnt > 0.02f * N ? -1.f : noise;
        }
    });
    // neighbouring cells help each other, and what cannot be told in a cell is taken from the whole frame
    std::vector<Plane> S((size_t) n);
    for (int i = 0; i < n; ++i) {
        S[(size_t) i] = Plane(nx, ny);
        for (int y = 0; y < ny; ++y)
            for (int x = 0; x < nx; ++x) {
                float a = 0, w = 0;
                for (int dy = -1; dy <= 1; ++dy)
                    for (int dx = -1; dx <= 1; ++dx) { const float q = dx || dy ? 0.35f : 1.f; a += q * E[(size_t) i].row(clampi(y + dy, 0, ny - 1))[clampi(x + dx, 0, nx - 1)]; w += q; }
                S[(size_t) i].row(y)[x] = a / w;
            }
    }
    out.texture = Plane(nx, ny);
    std::vector<double> whole((size_t) n, 0.0);
    for (size_t c = 0; c < cells; ++c) {
        bool ok = true;
        for (int i = 0; i < n; ++i) ok = ok && V[(size_t) i].d[c] >= 0;
        if (!ok) continue;
        const double nv = V[(size_t) ref].d[c] + 1e-9;
        for (int i = 0; i < n; ++i) whole[(size_t) i] += E[(size_t) i].d[c] / nv;
    }
    double best = std::max(whole[(size_t) ref], 1e-6);
    if (n > 1) {
        std::vector<double> o = whole;
        std::sort(o.begin(), o.end(), std::greater<double>());
        best = std::max(best, o[1]);
    }
    std::vector<Plane> Q((size_t) n, Plane(nx, ny));
    const float strict = LRF_KNOB("QUAL", 2.f), doubt = LRF_KNOB("QDOUBT", 1.f), slack = LRF_KNOB("QSLACK", 0.05f);
    std::vector<double> mean((size_t) n, 0.0);
    for (size_t c = 0; c < cells; ++c) {
        float a1 = 0, a2 = 0, inv = 0;   // best and second best contrast here, and how many reference frames the burst is worth
        const float nr = std::fabs(V[(size_t) ref].d[c]) + 1e-10f;
        for (int i = 0; i < n; ++i) {
            const float t = S[(size_t) i].d[c];
            if (t > a1) { a2 = a1; a1 = t; } else if (t > a2) a2 = t;
            inv += nr / (std::fabs(V[(size_t) i].d[c]) + 1e-10f);
        }
        const float top = std::max(std::max(S[(size_t) ref].d[c], a2), 0.f), snr = std::max(0.f, top / nr - LRF_KNOB("QMIN", 0.25f));   // below that it is chance, not texture
        float te = 0, tw = 0;
        for (int i = 0; i < n; ++i) {
            const float ni = std::fabs(V[(size_t) i].d[c]) + 1e-10f, tau = doubt * std::max(ni, nr);
            const float all = clampf((float) (whole[(size_t) i] / best), 0.f, 1.f);
            const float k = std::sqrt(clampf((S[(size_t) i].d[c] + tau * all) / (top + tau), 0.f, 1.f)), lost = std::max(0.f, 1.f - k - slack);
            float w = 1.f / (1.f + strict * inv * snr * lost * lost);
            if (i == ref) w = std::max(w, 0.2f);       // it is the anchor: never out completely
            if (V[(size_t) i].d[c] < 0) w = 1.f;       // burnt out: the highlights have their own rule
            Q[(size_t) i].d[c] = w;
            mean[(size_t) i] += w;
            te += w / ni * S[(size_t) i].d[c]; tw += w / ni;
        }
        // mean contrast of the good frames, against the noise that is left once they are averaged
        const float seen = std::max(0.f, te / tw) * tw;
        out.texture.d[c] = smoothstep(LRF_KNOB("TXA", 1.5f), LRF_KNOB("TXB", 6.f), seen);
#ifdef LRF_LAB
        if (std::getenv("LRF_TX")) std::fprintf(stderr, "%s%.1f", c % (size_t) nx ? " " : "\n", seen);
#endif
    }
    for (int i = 0; i < n; ++i) out.soft += (float) (1.0 - mean[(size_t) i] / (double) cells);
#ifdef LRF_LAB
    if (std::getenv("LRF_Q")) for (int i = 0; i < n; ++i) std::fprintf(stderr, "frame %d%s  contrast %.2f  weight %.2f\n", i, i == ref ? "*" : "", std::sqrt(std::max(0.0, whole[(size_t) i] / best)), mean[(size_t) i] / (double) cells);
#endif
    if (n > 1) out.worth = std::move(Q);
    return out;
}

/** Quality of a row of quads (2×2 raw px), interpolated between cells. */
void qualityRow(const Plane& q, int y, int gw, float* out) {
    const float fy = clampf((2 * y + 1.f) / kCell - 0.5f, 0.f, (float) (q.h - 1));
    const int y0 = (int) fy, y1 = std::min(y0 + 1, q.h - 1);
    const float ty = fy - y0, *a = q.row(y0), *b = q.row(y1);
    for (int x = 0; x < gw; ++x) {
        const float fx = clampf((2 * x + 1.f) / kCell - 0.5f, 0.f, (float) (q.w - 1));
        const int x0 = (int) fx, x1 = std::min(x0 + 1, q.w - 1);
        const float tx = fx - x0;
        out[x] = (a[x0] + (a[x1] - a[x0]) * tx) * (1.f - ty) + (b[x0] + (b[x1] - b[x0]) * tx) * ty;
    }
}

}  // namespace lrf
