// What does each stage do to a REAL burst, where nobody knows the truth?
//
//   real_check burst_dir [tiles] [key=value for LRF_KNOB through the environment]
//
// The frames (without the reference) are split in two halves that share none. A is developed; B is only merged. Their noise is
// independent, so in every band of spatial frequency:
//   texture kept  = cross(D(A), B) / cross(A, B)          1 = all of it, <1 = washed away, >1 = accentuated
//   noise left    = noise of D(A) / noise of A            what D(A) has and B does not follow
//   error         = |D(A) − B|² − |noise of B|²           against the unseen truth, relative to that of A. Below 1 = better than not touching it
// Everything is measured on brightness (Y) and on the two colour differences, in units of the noise, tile by tile.
#include "burst_io.h"
#include "../../apps/camera/src/main/cpp/fusion/pool.h"
#include <cmath>
#include <complex>
#include <cstring>
#include <map>
#ifdef LRF_NN
#include "../../apps/camera/src/main/cpp/neural/lrnet.h"
#include <sstream>
#endif
using namespace lrf;

constexpr int N = 32, BANDS = 5;

int main(int argc, char** argv) {
    if (argc < 2) return 2;
    Lab l;
    if (!loadLab(argv[1], 0, &l)) { std::fprintf(stderr, "cannot read\n"); return 1; }
    const int want = argc > 2 ? std::atoi(argv[2]) : 24;
    const float sharpen = argc > 3 ? (float) std::atof(argv[3]) : 0.f;
    Burst& b = *l.burst;
    const SensorMeta& s = l.sensor;
    fixDefects(b, s);
    const int ref = pickReference(b, s);
    std::vector<Flow> flows = alignBurst(b, s, ref);
    const NoiseCheck nc = checkNoise(b, s, flows, ref);
    for (auto& f : b.frames) { f.m.noiseS *= nc.shot; f.m.noiseO *= nc.read; }
    matchExposure(b, s, flows, ref);
    Stats st;
    const Guide g = buildGuide(b, s, flows, ref, 1.f, &st);
    Guide half[2] = {g, g};
    for (int h = 0; h < 2; ++h) { int k = 0; for (int i = 0; i < b.count(); ++i) { const bool same = i != ref && std::fabs(b.frames[(size_t) i].m.ev - 1.f) < 0.1f; if (!(same && (k++ & 1) == h)) std::fill(half[h].mask[(size_t) i].d.begin(), half[h].mask[(size_t) i].d.end(), (uint8_t) 0); } }
    const int T = 256, nx = (b.w - 2 * T) / T, ny = (b.h - 2 * T) / T, total = nx * ny, step = std::max(1, total / want);
    struct Acc { double ab = 0, aa = 0, bb = 0, da = 0, dd = 0, db = 0; };
    std::vector<std::array<std::array<Acc, BANDS>, 3>> acc((size_t) total);
    static float cs[N][N], sn[N][N], win[N];
    for (int u = 0; u < N; ++u) { win[u] = 0.5f - 0.5f * std::cos(6.2831853f * (u + 0.5f) / N); for (int x = 0; x < N; ++x) { cs[u][x] = std::cos(6.2831853f * u * x / N); sn[u][x] = -std::sin(6.2831853f * u * x / N); } }
    double ms = 0; std::mutex mu;
    const auto each = [&](int j, int) {
        const int q = j * step;
        Tile t[2];
        for (int h = 0; h < 2; ++h) { t[h].x = T + (q % nx) * T - 32; t[h].y = T + (q / nx) * T - 32; t[h].w = t[h].h = T + 64; t[h].scale = 1; auto m = makeMerger(); mergeTile(*m, b, s, flows, half[h], ref, &t[h]); }
        Tile d; d = t[0];
        std::vector<Plane> sc;
        std::vector<float> tex((size_t) d.r.w * d.r.h);
        if (!g.texture.empty()) for (int y = 0; y < d.r.h; ++y) { std::vector<float> line((size_t) g.rgb.g.w); qualityRow(g.texture, (d.y + y) >> 1, g.rgb.g.w, line.data()); for (int x = 0; x < d.r.w; ++x) tex[(size_t) y * d.r.w + x] = line[(size_t) clampi((d.x + x) >> 1, 0, g.rgb.g.w - 1)]; }
        const long long t0 = nowMs();
#ifdef LRF_NN
        static LrNet net; static std::once_flag once; static std::mutex one;
        std::call_once(once, [] {
            const std::string dir = "/home/claude/absolute-lr-m/apps/camera/src/main/assets/ai/lrnet.";
            std::ifstream p(dir + "param"), w(dir + "bin", std::ios::binary); std::stringstream a, c; a << p.rdbuf(); c << w.rdbuf(); const std::string q = c.str();
            if (!net.load(a.str(), (const unsigned char*) q.data(), q.size(), LrNet::kCpu, 2)) std::printf("no carga\n");
        });
        {   // as the pipeline does: brightness from the network, colour from the classic stage
            const size_t m = (size_t) d.r.w * d.r.h; const float gn = 5.f;
            std::vector<float> in(m * 3), sg(m); for (size_t i = 0; i < m; ++i) { in[3 * i] = d.r.d[i] * gn; in[3 * i + 1] = d.g.d[i] * gn; in[3 * i + 2] = d.b.d[i] * gn; sg[i] = d.sigma.d[i] * gn; }
            { std::lock_guard<std::mutex> lk(one); net.run(in.data(), sg.data(), d.r.w, d.r.h, s.wb[0], s.wb[3]); }
            Tile e = d; denoiseTile(e, 1.f, nullptr, sc);
            for (size_t i = 0; i < m; ++i) { const float dy = (0.229f * in[3 * i] + 0.692f * in[3 * i + 1] + 0.079f * in[3 * i + 2]) / gn - (0.229f * e.r.d[i] + 0.692f * e.g.d[i] + 0.079f * e.b.d[i]); d.r.d[i] = e.r.d[i] + dy; d.g.d[i] = e.g.d[i] + dy; d.b.d[i] = e.b.d[i] + dy; }
        }
#else
        denoiseTile(d, 1.f, g.texture.empty() ? nullptr : tex.data(), sc);
#endif
        if (sharpen > 0) deconvolveTile(d, nullptr, sharpen, sc);
        { std::lock_guard<std::mutex> lk(mu); ms += (double) (nowMs() - t0); }
        const int w = d.r.w;
        auto val = [&](const Tile& z, int c, int x, int y) { const float R = z.r.row(y)[x], G = z.g.row(y)[x], B = z.b.row(y)[x]; const float k = 1.f / t[0].sigma.row(y)[x]; (void) w; return k * (c == 0 ? 0.25f * R + 0.65f * G + 0.10f * B : c == 1 ? R - G : B - G); };
        for (int by = 32; by + N <= 32 + T; by += N) for (int bx = 32; bx + N <= 32 + T; bx += N) {
            bool seen = true;   // places where one half was rejected as movement have nothing to compare
            for (int y = 0; y < N && seen; ++y) for (int x = 0; x < N; ++x) if (t[0].sigma.row(by + y)[bx + x] < 1e-6f || t[1].sigma.row(by + y)[bx + x] < 1e-6f) { seen = false; break; }
            if (seen) for (int c = 0; c < 3; ++c) {
            float re[3][N][N], im[3][N][N];
            for (int k = 0; k < 3; ++k) {
                const Tile& z = k == 0 ? t[0] : k == 1 ? t[1] : d;
                float v[N][N], mean = 0;
                for (int y = 0; y < N; ++y) for (int x = 0; x < N; ++x) mean += v[y][x] = val(z, c, bx + x, by + y);
                mean /= N * N;
                float rr[N][N], ri[N][N];
                for (int y = 0; y < N; ++y) for (int u = 0; u < N; ++u) { float a = 0, e = 0; for (int x = 0; x < N; ++x) { const float f = (v[y][x] - mean) * win[x] * win[y]; a += f * cs[u][x]; e += f * sn[u][x]; } rr[y][u] = a; ri[y][u] = e; }
                for (int f = 0; f < N; ++f) for (int u = 0; u < N; ++u) { float a = 0, e = 0; for (int y = 0; y < N; ++y) { a += rr[y][u] * cs[f][y] - ri[y][u] * sn[f][y]; e += rr[y][u] * sn[f][y] + ri[y][u] * cs[f][y]; } re[k][f][u] = a; im[k][f][u] = e; }
            }
            // a block with a huge edge would decide alone: each one weighs the same
            double lim = 0; for (int f = 0; f < N; ++f) for (int u = 0; u < N; ++u) lim += re[0][f][u] * re[1][f][u] + im[0][f][u] * im[1][f][u];
            const double wt = 1.0 / (1.0 + std::max(lim, 0.0) / (N * N * N * N * 0.14 * 4));
            for (int f = 0; f < N; ++f) for (int u = 0; u < N; ++u) {
                const float fx = (u < N / 2 ? u : u - N) / (float) N, fy = (f < N / 2 ? f : f - N) / (float) N, r = std::sqrt(fx * fx + fy * fy);
                if (r < 0.02f || r > 0.5f) continue;
                Acc& o = acc[(size_t) q][(size_t) c][(size_t) (r < 0.07f ? 0 : r < 0.14f ? 1 : r < 0.23f ? 2 : r < 0.34f ? 3 : 4)];
                auto X = [&](int a, int e) { return wt * (re[a][f][u] * re[e][f][u] + im[a][f][u] * im[e][f][u]); };
                o.ab += X(0, 1); o.aa += X(0, 0); o.bb += X(1, 1); o.da += X(2, 0); o.dd += X(2, 2); o.db += X(2, 1);
            }
        } }
    };
#ifdef LRF_NN
    for (int j = 0; j < (total + step - 1) / step; ++j) each(j, 0);   // the network brings its own threads
#else
    Pool::get().run((total + step - 1) / step, each);
#endif
    std::printf("ref %d, ruido ×%.2f, pasos %.0f ms por MP\n", ref, nc.measured, ms / ((total + step - 1) / step) / (0.32 * 0.32));
    std::printf("%-6s %8s | %-42s | %-42s | %s\n", "", "señal/r", "textura conservada (grueso → fino)", "ruido que queda", "error contra la verdad (1 = sin tocar)");
    static const char* name[3] = {"luz", "R−V", "A−V"};
    double all[3] = {0, 0, 0}, den[3] = {0, 0, 0};
    for (int c = 0; c < 3; ++c) {
        Acc z[BANDS];
        for (auto& a : acc) for (int k = 0; k < BANDS; ++k) { const Acc& q = a[(size_t) c][(size_t) k]; z[k].ab += q.ab; z[k].aa += q.aa; z[k].bb += q.bb; z[k].da += q.da; z[k].dd += q.dd; z[k].db += q.db; }
        char t1[128] = "", t2[128] = "", t3[128] = "", t0[128] = "";
        for (int k = 0; k < BANDS; ++k) {
            const Acc& q = z[k];
            const double sig = q.ab, na = std::max(q.aa - q.ab, 1e-9), nb = std::max(q.bb - q.ab, 1e-9);
            // with hardly any signal in the band the ratio says nothing
            const bool told = sig > 0.03 * na;
            const double keep = told ? q.db / sig : 0, left = std::max(0.0, q.dd - keep * keep * std::max(sig, 0.0)) / na, err = (q.dd - 2 * q.db + q.bb - nb) / na;
            char e[32]; std::snprintf(e, sizeof e, "%6.2f", sig / na); std::strcat(t0, e); std::snprintf(e, sizeof e, told ? "%6.2f " : "     – ", keep); std::strcat(t1, e); std::snprintf(e, sizeof e, "%6.2f ", left); std::strcat(t2, e); std::snprintf(e, sizeof e, "%6.3f ", err); std::strcat(t3, e);
            all[c] += err * na; den[c] += na;
        }
        std::printf("%-4s S/R%s | %s | %s | %s | total %.3f\n", name[c], t0, t1, t2, t3, all[c] / den[c]);
    }
    return 0;
}
