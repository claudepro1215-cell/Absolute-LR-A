// Pixels of the sensor that read too high (hot) or almost nothing (dead).
//
// They matter most at night: every frame has them at the same place of the SENSOR, while the hand moves the scene. After
// alignment they fall on different points, the merge takes them for something that moves, and the one of the reference
// frame survives as a coloured dot. They are recognised by three things that no light coming through a lens has at once:
//
//  - they stand out from the eight nearest pixels of their own colour by far more than noise,
//  - the pixels that touch them (other colours) do not notice: the image of a star or a lamp always spreads,
//  - they are in the same place in every frame.
//
// Those that a single frame already shows are hot. Many more are only warm: below the noise of one frame, but the noise averages out
// and they do not, so the longer the burst the more they weigh (in a real burst of ten frames at night there were 200 per million).
// They are looked for in the sum of the frames, in the coordinates of the sensor.
#include "fusion.h"
#include "pool.h"

#include <cmath>

namespace lrf {

namespace {

struct Test {
    const uint16_t* px;
    int w;
    float black, range, S, O;
    float threshold(float level) const {   // raw units
        const float x = std::max(level - black, 0.f) / range;
        return 6.f * std::sqrt(S * x + O) * range + 0.12f * x * range + 3.f;
    }
    /** +1 hot, −1 dead, 0 normal. */
    int operator()(int x, int y) const {
        const uint16_t* r = px + (size_t) y * w + x;
        const ptrdiff_t v = 2 * (ptrdiff_t) w, W1 = w;
        const int p = r[0];
        const int same[8] = {r[-2], r[2], r[-v], r[v], r[-v - 2], r[-v + 2], r[v - 2], r[v + 2]};
        int hi = same[0], lo = same[0];
        for (int s : same) { hi = std::max(hi, s); lo = std::min(lo, s); }
        // the four pixels that touch it, each against the next one of its own colour going outwards
        const int touch[4] = {r[-1] - r[-3], r[1] - r[3], r[-W1] - r[-3 * W1], r[W1] - r[3 * W1]};
        if ((float) p > (float) hi + threshold((float) hi)) {
            const float e = (float) (p - hi);
            int notice = 0;
            for (int t : touch) notice += (float) t > 0.12f * e;
            return notice < 2 ? 1 : 0;
        }
        if ((float) p < (float) lo - threshold((float) lo) && (float) p - black < 0.5f * ((float) lo - black)) {
            const float e = (float) (lo - p);
            int notice = 0;
            for (int t : touch) notice += (float) -t > 0.12f * e;
            return notice < 2 ? -1 : 0;
        }
        return 0;
    }
};

}  // namespace

int fixDefects(Burst& b, const SensorMeta& s) {
    // the frames that show them best: nominal exposure or longer, spread over the burst
    std::vector<int> use;
    for (int i = 0; i < b.count(); ++i) if (b.frames[(size_t) i].m.ev > 0.5f) use.push_back(i);
    if (use.empty()) return 0;
    while (use.size() > 5) use.erase(use.begin() + (ptrdiff_t) (use.size() / 2));
    std::vector<Test> test;
    for (int i : use) {
        const auto& f = b.frames[(size_t) i];
        test.push_back({f.px.data(), b.w, s.black[1], s.white - s.black[1], f.m.noiseS, f.m.noiseO});
    }
    const Test& t0 = test[0];
    const float base = 6.f * std::sqrt(t0.O) * t0.range + 3.f, slope = 0.12f;   // never above the real threshold: only to discard quickly
    std::vector<std::vector<std::pair<int, int>>> rows((size_t) b.h);
    Pool::get().ranges(b.h - 8, 32, [&](int a, int z) {
        std::vector<uint8_t> hit((size_t) b.w);
        for (int y = a + 4; y < z + 4; ++y) {
            const uint16_t *r = t0.px + (size_t) y * b.w, *u = r - 2 * (ptrdiff_t) b.w, *d = r + 2 * (ptrdiff_t) b.w;
            const float bl = t0.black;
            for (int x = 4; x < b.w - 4; ++x) {
                const float p = r[x], e = r[x - 2], g = r[x + 2], c = u[x], q = d[x];
                const float hi = std::max(std::max(e, g), std::max(c, q)), lo = std::min(std::min(e, g), std::min(c, q));
                hit[(size_t) x] = (p > hi + base + slope * (hi - bl)) | (p < lo - base - slope * (lo - bl));
            }
            for (int x = 4; x < b.w - 4; ++x) {
                if (!hit[(size_t) x]) continue;
                const int kind = t0(x, y);
                if (!kind) continue;
                int votes = 1;
                for (size_t i = 1; i < test.size(); ++i) votes += test[i](x, y) == kind;
                if (votes * 4 >= (int) test.size() * 3) rows[(size_t) y].emplace_back(x, kind);
            }
        }
    });
    // ---- warm ones: in the sum of all the frames of the same exposure, and in each half of them by itself
    std::vector<const Burst::Frame*> all;
    for (const auto& f : b.frames) if (std::fabs(f.m.ev - 1.f) < 0.1f) all.push_back(&f);
    if (all.size() >= 4) {
        const int k = (int) all.size(), first = k / 2, second = k - first, w = b.w;
        const float O = all[0]->m.noiseO, S = all[0]->m.noiseS, range = s.white - s.black[1];
        Pool::get().ranges(b.h - 8, 64, [&](int a, int z) {
            const int top = a, n = z - a + 8;
            std::vector<uint32_t> A((size_t) w * n, 0u), B((size_t) w * n, 0u);
            for (int i = 0; i < k; ++i) { uint32_t* o = i < first ? A.data() : B.data(); const uint16_t* q = all[(size_t) i]->px.data() + (size_t) top * w; for (size_t j = 0; j < A.size(); ++j) o[j] += q[j]; }
            for (int y = a + 4; y < z + 4; ++y) {
                const size_t r0 = (size_t) (y - top) * w;
                auto& known = rows[(size_t) y];
                const size_t before = known.size();
                for (int x = 4; x < w - 4; ++x) {
                    const uint32_t *pa = &A[r0 + x], *pb = &B[r0 + x];
                    const ptrdiff_t v = 2 * (ptrdiff_t) w;
                    auto over = [&](const uint32_t* p, int f) {   // how far it is beyond its neighbours, in raw units of one frame
                        const uint32_t m = std::max(std::max(std::max(p[-2], p[2]), std::max(p[-v], p[v])), std::max(std::max(p[-v - 2], p[-v + 2]), std::max(p[v - 2], p[v + 2])));
                        return p[0] > m ? (float) (p[0] - m) / f : 0.f;
                    };
                    const float ea = over(pa, first);
                    if (ea <= 0.5f) continue;
                    const float eb = over(pb, second);
                    if (eb <= 0.5f) continue;
                    // against the brightest of the eight, not their mean: that already asks for a deviation and a half more
                    const float level = std::max((float) (pa[-2] + pb[-2]) / k - s.black[1], 0.f) / range, e = (ea * first + eb * second) / k;
                    const float sigma = std::sqrt((S * level + O) / k) * range;
                    if (e < 3.f * sigma + 0.02f * level * range + 0.5f) continue;
                    int notice = 0;   // light spreads to the pixels that touch it
                    for (ptrdiff_t d : {(ptrdiff_t) -1, (ptrdiff_t) 1, -(ptrdiff_t) w, (ptrdiff_t) w}) notice += ((float) pa[d] + (float) pb[d] - (float) pa[3 * d] - (float) pb[3 * d]) / k > 0.12f * e + 1.5f * sigma;
                    if (notice >= 1) continue;
                    bool have = false;
                    for (size_t q = 0; q < before && !have; ++q) have = known[q].first == x;
                    if (!have) known.emplace_back(x, 1);
                }
            }
        });
    }
    int n = 0;
    for (const auto& r : rows) n += (int) r.size();
    // more than one in 500 is not a sensor with defects: it is something this code does not understand, and it stays as it is
    if (n == 0 || (long long) n * 500 > (long long) b.w * b.h) return 0;
    Pool::get().run(b.count(), [&](int i, int) {
        std::vector<uint16_t>& px = b.frames[(size_t) i].px;
        const ptrdiff_t v = 2 * (ptrdiff_t) b.w;
        for (int y = 0; y < b.h; ++y)
            for (const auto& q : rows[(size_t) y]) {
                uint16_t* p = &px[(size_t) y * b.w + (size_t) q.first];
                const int dh = std::abs((int) p[-2] - p[2]), dv = std::abs((int) p[-v] - p[v]);
                *p = (uint16_t) (dh * 2 < dv ? (p[-2] + p[2] + 1) / 2 : dv * 2 < dh ? (p[-v] + p[v] + 1) / 2 : (p[-2] + p[2] + p[-v] + p[v] + 2) / 4);
            }
    });
    return n;
}

}  // namespace lrf
