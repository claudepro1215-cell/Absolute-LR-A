// Is there real detail beyond the resolution of one frame?
//
// The burst is split in two halves that share no frame, and each one makes its own picture at twice the resolution. Detail that is in
// the scene appears in both; what comes from noise or from the arithmetic of enlarging is different in each. The likeness of the two in
// the frequencies that a single frame cannot hold says whether a file with four times the pixels would carry information or only size.
#include "fusion.h"
#include "pool.h"

#include <cmath>

namespace lrf {

float superEvidence(const Burst& b, const SensorMeta& s) {
    std::vector<int> same;
    for (int i = 0; i < b.count(); ++i) if (std::fabs(b.frames[(size_t) i].m.ev - 1.f) < 0.1f) same.push_back(i);
    if (same.size() < 6) return 0;
    constexpr int W = 384, T = 256, N = 32;
    if (b.w < W || b.h < W) return 0;
    static const struct Dft { float c[N][N], s[N][N], win[N]; Dft() { for (int u = 0; u < N; ++u) { win[u] = 0.5f - 0.5f * std::cos(6.2831853f * (u + 0.5f) / N); for (int x = 0; x < N; ++x) { c[u][x] = std::cos(6.2831853f * u * x / N); s[u][x] = -std::sin(6.2831853f * u * x / N); } } } } D;
    struct Block { double ab = 0, aa = 0, bb = 0, low = 0; };
    std::vector<Block> blocks;
    const int at[5][2] = {{1, 1}, {0, 0}, {2, 0}, {0, 2}, {2, 2}};
    for (const auto& q : at) {
        auto win = b.window((((b.w - W) * (1 + q[0]) / 4) & ~15), (((b.h - W) * (1 + q[1]) / 4) & ~15), W, W);
        if (!win) continue;
        const int ref = pickReference(*win, s);
        const std::vector<Flow> flows = alignBurst(*win, s, ref);
        const Guide g = buildGuide(*win, s, flows, ref, 1.f, nullptr);
        Tile t[2];
        for (int h = 0; h < 2; ++h) {
            Guide k = g;
            int n = 0;
            for (int i = 0; i < win->count(); ++i) {
                const bool nominal = std::fabs(win->frames[(size_t) i].m.ev - 1.f) < 0.1f;
                const bool mine = nominal && i != ref && (n++ & 1) == h;
                if (!mine) std::fill(k.mask[(size_t) i].d.begin(), k.mask[(size_t) i].d.end(), (uint8_t) 0);
            }
            auto m = makeMerger();
            t[h].x = t[h].y = (W - T) / 2; t[h].w = t[h].h = T; t[h].scale = 2;
            mergeTile(*m, *win, s, flows, k, ref, &t[h]);
        }
        const int B = (2 * T) / N;
        std::vector<Block> part((size_t) B * B);
        Pool::get().run(B * B, [&](int j, int) {
            const int x0 = (j % B) * N, y0 = (j / B) * N;
            float re[2][N][N], im[2][N][N];
            for (int h = 0; h < 2; ++h) {
                float mean = 0;
                for (int y = 0; y < N; ++y) for (int x = 0; x < N; ++x) mean += t[h].g.row(y0 + y)[x0 + x];
                mean /= N * N;
                float rr[N][N], ri[N][N];
                for (int y = 0; y < N; ++y) for (int u = 0; u < N; ++u) { float a = 0, c = 0; for (int x = 0; x < N; ++x) { const float v = (t[h].g.row(y0 + y)[x0 + x] - mean) * D.win[x] * D.win[y]; a += v * D.c[u][x]; c += v * D.s[u][x]; } rr[y][u] = a; ri[y][u] = c; }
                for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) { float a = 0, c = 0; for (int y = 0; y < N; ++y) { a += rr[y][u] * D.c[v][y] - ri[y][u] * D.s[v][y]; c += rr[y][u] * D.s[v][y] + ri[y][u] * D.c[v][y]; } re[h][v][u] = a; im[h][v][u] = c; }
            }
            Block& o = part[(size_t) j];
            for (int v = 0; v < N; ++v) for (int u = 0; u < N; ++u) {
                const float fx = (u < N / 2 ? u : u - N) / (float) N, fy = (v < N / 2 ? v : v - N) / (float) N, f = std::sqrt(fx * fx + fy * fy);
                if (f > 0.28f && f < 0.42f) {   // half a cycle per pixel of the sensor is 0.25 here
                    o.ab += re[0][v][u] * re[1][v][u] + im[0][v][u] * im[1][v][u];
                    o.aa += re[0][v][u] * re[0][v][u] + im[0][v][u] * im[0][v][u]; o.bb += re[1][v][u] * re[1][v][u] + im[1][v][u] * im[1][v][u];
                } else if (f > 0.08f && f < 0.22f) o.low += re[0][v][u] * re[1][v][u] + im[0][v][u] * im[1][v][u];
            }
        });
        blocks.insert(blocks.end(), part.begin(), part.end());
    }
    if (blocks.empty()) return 0;
    // only where there is something to resolve
    std::sort(blocks.begin(), blocks.end(), [](const Block& a, const Block& c) { return a.low > c.low; });
    double ab = 0, aa = 1e-20, bb = 1e-20;
    for (size_t i = 0; i < blocks.size() / 4; ++i) { const double k = 1.0 / (blocks[i].aa + blocks[i].bb + 1e-20); ab += k * blocks[i].ab; aa += k * blocks[i].aa; bb += k * blocks[i].bb; }
    return (float) (ab / std::sqrt(aa * bb));
}

}  // namespace lrf
