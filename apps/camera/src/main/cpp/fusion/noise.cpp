// What the camera declares about its frames, checked against the frames.
//
// NOISE. Every decision of the engine is taken in units of sensor noise: how much two frames may differ before it counts
// as movement, how much to clean, how much sharpening the picture stands. The camera declares that noise for each frame
// (SENSOR_NOISE_PROFILE), but the figures come from the calibration of a sensor model, and a phone may publish them for
// another gain or another readout mode. The burst has the answer: two frames of the same exposure, once aligned, differ
// only in noise. Small differences with what was declared are within the precision of this measurement and are ignored.
//
// EXPOSURE. Frames are compared and averaged after dividing by their declared exposure. The real one is a little
// different, and under many lamps it also changes from row to row, because they flicker 100 times per second.
#include "fusion.h"
#include "pool.h"

#include <algorithm>
#include <cmath>
#include <utility>

namespace lrf {

namespace {

constexpr int B = 8;               // block side, in greens of the same row parity (16 raw px)
constexpr float kP2 = 0.67f, kP20 = 0.85f;  // 2nd and 20th percentile of a block's variance when it only has noise (true = 1)

/** Six-tap windowed sinc at a fractional position. */
void taps(float t, float* w) {
    float s = 0;
    for (int i = 0; i < 6; ++i) {
        const float x = t - (float) (i - 2), a = 3.14159265f * x;
        w[i] = std::fabs(x) < 1e-4f ? 1.f : std::fabs(x) >= 3.f ? 0.f : std::sin(a) / a * std::sin(a / 3) / (a / 3);
        s += w[i];
    }
    for (int i = 0; i < 6; ++i) w[i] /= s;
}

/** What one block says about two aligned frames. Raw units, 0..1, of each frame. */
struct Block {
    int x, y;          // raw position
    float ref, alt;    // means
    float var;         // variance of the difference (alt at the exposure of ref), without its mean
    float expect;      // what the declared noise explains of it
};

/** Compares about [target] blocks spread over the picture. Skips saturated ones and those too close to black. */
std::vector<Block> compare(const Burst& b, const SensorMeta& s, const Flow& fl, const Burst::Frame& R, const Burst::Frame& A, int target) {
    std::vector<Block> all;
    const int gx = (s.cfa == 0 || s.cfa == 3) ? 1 : 0;  // green of the even rows
    const float bl = s.black[gx], ib = 1.f / (s.white - bl), k = R.m.ev / A.m.ev;
    const int W = b.w / 2, H = b.h / 2, M = 8;
    const int nx = (W - 2 * M) / B, ny = (H - 2 * M) / B;
    if (nx < 4 || ny < 4) return all;
    const int skip = std::max(1, (int) std::ceil(std::sqrt((float) nx * ny / (float) target)));
    const int lines = (ny + skip - 1) / skip;
    std::vector<std::vector<Block>> part((size_t) lines);
    Pool::get().ranges(lines, 2, [&](int q0, int q1) {
        for (int q = q0; q < q1; ++q) {
            const int J = M + q * skip * B;
            for (int bx = (q % 2) * (skip / 2); bx < nx; bx += skip) {
                const int I = M + bx * B;
                float dx, dy;
                fl.at((float) (2 * I + B), (float) (2 * J + B), &dx, &dy);
                dx *= 0.5f; dy *= 0.5f;
                const int ix = (int) std::floor(dx), iy = (int) std::floor(dy);
                if (I + ix < 2 || J + iy < 2 || I + ix + B + 3 >= W || J + iy + B + 3 >= H) continue;
                float wx[6], wy[6], gxn = 0, gyn = 0;
                taps(dx - (float) ix, wx); taps(dy - (float) iy, wy);
                for (int i = 0; i < 6; ++i) { gxn += wx[i] * wx[i]; gyn += wy[i] * wy[i]; }
                float line[B + 5][B], top = 0;
                for (int y = 0; y < B + 5; ++y) {
                    const uint16_t* p = A.px.data() + (size_t) (2 * (J + iy + y - 2)) * b.w + 2 * (I + ix - 2) + gx;
                    for (int x = 0; x < B; ++x) {
                        float a = 0;
                        for (int i = 0; i < 6; ++i) { const float v = (float) p[2 * (x + i)]; a += wx[i] * v; top = std::max(top, v); }
                        line[y][x] = (a - bl) * ib;
                    }
                }
                float mr = 0, ma = 0, d1 = 0, d2 = 0;
                for (int y = 0; y < B; ++y) {
                    const uint16_t* p = R.px.data() + (size_t) (2 * (J + y)) * b.w + 2 * I + gx;
                    for (int x = 0; x < B; ++x) {
                        float a = 0;
                        for (int i = 0; i < 6; ++i) a += wy[i] * line[y + i][x];
                        const float v = (float) p[2 * x], r = (v - bl) * ib, d = r - a * k;
                        top = std::max(top, v); mr += r; ma += a; d1 += d; d2 += d * d;
                    }
                }
                constexpr float N = B * B;
                mr /= N; ma /= N;
                if ((top - bl) * ib > 0.85f || mr < 2e-4f || ma < 1e-4f) continue;   // saturated, or cut at zero
                part[(size_t) q].push_back({2 * I + B, 2 * J + B, mr, ma, (d2 - d1 * d1 / N) / (N - 1),
                                            (R.m.noiseS * mr + R.m.noiseO) + (A.m.noiseS * ma + A.m.noiseO) * gxn * gyn * k * k});
            }
        }
    });
    for (const auto& p : part) all.insert(all.end(), p.begin(), p.end());
    return all;
}

/**
 * Level of the noise from many blocks, 0 if they are too few. The flattest blocks have only noise; texture and aliasing
 * raise the others. If the flattest 2 % and the flattest 20 % tell the same level it is the noise; the more they differ,
 * the more texture there is even in the flattest ones, and the estimate goes below them in proportion.
 */
float level(std::vector<float>& v) {
    if (v.size() < 200) return 0;
    auto at = [&](float q) { const size_t k = (size_t) (q * (float) (v.size() - 1)); std::nth_element(v.begin(), v.begin() + (ptrdiff_t) k, v.end()); return v[k]; };
    const float lo = at(0.02f) / kP2, hi = at(0.20f) / kP20;
    return lo * std::min(1.f, lo / std::max(hi, 1e-6f));
}

float settle(float k) { return k > 0.6f && k < 1.6f ? 1.f : clampf(k, 0.2f, 6.f); }

}  // namespace

NoiseCheck checkNoise(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref) {
    NoiseCheck out;
    const Burst::Frame& R = b.frames[(size_t) ref];
    std::vector<int> others;
    for (int d = 1; d < b.count() && others.size() < 3; ++d)
        for (int i : {ref - d, ref + d})
            if (i >= 0 && i < b.count() && others.size() < 3 && flows[(size_t) i].usable && std::fabs(b.frames[(size_t) i].m.ev / R.m.ev - 1.f) < 0.1f) others.push_back(i);
    const float S = std::max(R.m.noiseS, 1e-9f), O = std::max(R.m.noiseO, 1e-12f);
    std::vector<float> bright, dark;
    double part = 0;
    // about 5000 blocks per frame: enough for the percentiles and nothing for the clock
    for (int o : others)
        for (const Block& q : compare(b, s, flows[(size_t) o], R, b.frames[(size_t) o], 5000)) {
            const float shot = S * q.ref;
            if (shot > 2.f * O) bright.push_back(q.var / q.expect);
            else if (shot < O) { dark.push_back(q.var / q.expect); part += shot / (shot + O); }
        }
    out.blocks = (int) (bright.size() + dark.size());
    const float kB = level(bright), kD = level(dark);
    if (kB > 0) out.shot = settle(kB);
    if (kD > 0) {
        const float a = (float) (part / (double) dark.size());  // the shot noise inside the dark blocks is already known
        out.read = settle(kB > 0 ? std::max(0.2f, (kD - a * out.shot) / (1.f - a)) : kD);
        if (kB <= 0) out.shot = out.read;
    } else {
        out.read = out.shot;
    }
    out.measured = kB > 0 ? kB : kD > 0 ? kD : 1.f;
    return out;
}

namespace {

/** Brightness ratio (alt ÷ ref) told by many blocks: median weighted by how precise each one is. */
struct Votes {
    std::vector<std::pair<float, float>> v;   // relative difference, weight
    double total = 0;
    void add(float d, float w) { v.emplace_back(d, w); total += w; }
    /** Precision of the answer (one σ, relative). */
    float error() const { return total > 0 ? 1.25f / (float) std::sqrt(total) : 1.f; }
    float ratio() {
        if (v.empty()) return 1.f;
        std::sort(v.begin(), v.end());
        double sum = 0;
        float d = v.back().first;
        for (const auto& q : v) if ((sum += q.second) >= 0.5 * total) { d = q.first; break; }
        return (2.f + d) / (2.f - d);
    }
};

}  // namespace

float matchExposure(Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref) {
    const int n = b.count();
    for (Burst::Frame& f : b.frames) f.rows.clear();
    if (n < 2) return 0;
    // 24 bands per picture: flicker makes one or two waves while a frame is read
    const float step = std::max(32.f, (float) b.h / 24.f);
    const int bands = std::max(1, (int) std::lround((float) b.h / step));
    const Burst::Frame& R = b.frames[(size_t) ref];
    std::vector<std::vector<float>> ratio((size_t) n);      // brightness of each band of each frame, relative to the reference
    std::vector<float> whole((size_t) n, 1.f);
    float flicker = 0;
    for (int i = 0; i < n; ++i) {
        if (i == ref || !flows[(size_t) i].usable) continue;
        const Burst::Frame& A = b.frames[(size_t) i];
        const float k = R.m.ev / A.m.ev;
        std::vector<Votes> cell((size_t) bands * 3);
        Votes every;
        for (const Block& q : compare(b, s, flows[(size_t) i], R, A, 5000)) {
            const float vr = (R.m.noiseS * q.ref + R.m.noiseO) / (q.ref * q.ref), va = (A.m.noiseS * q.alt + A.m.noiseO) / (q.alt * q.alt);
            const float e2 = (vr + va) / (B * B) + 0.004f * 0.004f;       // texture adds its own uncertainty
            if (e2 > 0.12f * 0.12f || q.var > 10.f * q.expect) continue;  // too noisy, or something that moved
            const float d = 2.f * (q.alt * k - q.ref) / (q.alt * k + q.ref);  // symmetric: noise does not push it to one side
            if (std::fabs(d) > 0.5f) continue;
            every.add(d, 1.f / e2);
            cell[(size_t) (std::min((int) ((float) q.y / step), bands - 1) * 3 + std::min(q.x * 3 / b.w, 2))].add(d, 1.f / e2);
        }
        if (every.v.size() < 60 || every.error() > 0.01f) continue;
        const float all = every.ratio();
        whole[(size_t) i] = all;
        std::vector<float>& v = ratio[(size_t) i];
        v.assign((size_t) bands, 0.f);
        // Flicker darkens a whole row. If left, centre and right disagree, something else is happening there.
        int good = 0;
        float doubt = 0;
        for (int y = 0; y < bands; ++y) {
            float lo = 1e9f, hi = 0, sum = 0, e = 0;
            int m = 0;
            for (int t = 0; t < 3; ++t) {
                Votes& c = cell[(size_t) (y * 3 + t)];
                if (c.v.size() < 8 || c.error() > 0.02f) continue;
                const float q = c.ratio();
                lo = std::min(lo, q); hi = std::max(hi, q); sum += q; e = std::max(e, c.error()); ++m;
            }
            if (m >= 2 && hi / lo < 1.012f + 3.f * e) { v[(size_t) y] = clampf(sum / (float) m / all, 0.75f, 1.33f); doubt += e / std::sqrt((float) m); ++good; }
        }
        if (good * 3 < bands * 2) { std::fill(v.begin(), v.end(), 1.f); continue; }
        for (int y = 0, last = -1; y <= bands; ++y) {          // bands without an answer: between their neighbours
            if (y < bands && v[(size_t) y] == 0.f) continue;
            for (int q = last + 1; q < y; ++q) {
                const float a = last >= 0 ? v[(size_t) last] : v[(size_t) y], c = y < bands ? v[(size_t) y] : a;
                v[(size_t) q] = last < 0 ? c : a + (c - a) * (float) (q - last) / (float) (y - last);
            }
            last = y;
        }
        double m1 = 0, m2 = 0;
        for (float x : v) { m1 += x; m2 += x * x; }
        m1 /= bands;
        const float wave = (float) std::sqrt(std::max(0.0, m2 / bands - m1 * m1));
        if (wave > std::max(0.012f, 3.f * doubt / (float) good)) flicker = std::max(flicker, wave);
    }
    // Rows are only touched when the bands are beyond doubt; otherwise every frame gets one single factor.
    std::vector<float> mean((size_t) bands, 1.f);
    if (flicker > 0) {
        int same = 1;
        for (int i = 0; i < n; ++i) {
            if (i == ref || ratio[(size_t) i].empty() || std::fabs(b.frames[(size_t) i].m.ev / R.m.ev - 1.f) > 0.1f) continue;
            for (int y = 0; y < bands; ++y) mean[(size_t) y] += ratio[(size_t) i][(size_t) y];
            ++same;
        }
        double avg = 0;
        for (float& m : mean) { m /= (float) same; avg += m; }
        for (float& m : mean) m /= (float) (avg / bands);
        if (same < 4) std::fill(mean.begin(), mean.end(), 1.f);  // too few frames to know how the light is without flicker
        b.frames[(size_t) ref].rows = mean;
        b.frames[(size_t) ref].rowStep = step;
    }
    for (int i = 0; i < n; ++i) {
        if (i == ref || ratio[(size_t) i].empty()) continue;
        Burst::Frame& f = b.frames[(size_t) i];
        f.rowStep = step;
        f.rows.assign((size_t) bands, 1.f / whole[(size_t) i]);
        if (flicker > 0) for (int y = 0; y < bands; ++y) f.rows[(size_t) y] = mean[(size_t) y] / (whole[(size_t) i] * ratio[(size_t) i][(size_t) y]);
    }
    return flicker;
}

}  // namespace lrf
