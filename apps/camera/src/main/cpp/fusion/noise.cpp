// Is the noise that the camera declares the noise that the frames have?
//
// Every decision of the engine is taken in units of sensor noise: how much two frames may differ before it counts as
// movement, how much to clean, how much sharpening the picture stands. The camera declares that noise for each frame
// (SENSOR_NOISE_PROFILE), but the figures come from the calibration of a sensor model, and a phone may publish them for
// another gain or another readout mode. The burst has the answer: two frames of the same exposure, once aligned, differ
// only in noise. Small differences with what was declared are within the precision of this measurement and are ignored.
#include "fusion.h"
#include "pool.h"

#include <algorithm>
#include <cmath>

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
            if (i >= 0 && i < b.count() && others.size() < 3 && flows[(size_t) i].usable && std::fabs(b.frames[(size_t) i].m.ev / R.m.ev - 1.f) < 0.03f) others.push_back(i);
    if (others.empty()) return out;
    const int gx = (s.cfa == 0 || s.cfa == 3) ? 1 : 0;  // green of the even rows
    const float bl = s.black[gx], ib = 1.f / (s.white - bl);
    const int W = b.w / 2, H = b.h / 2, M = 8;
    const int nx = (W - 2 * M) / B, ny = (H - 2 * M) / B;
    if (nx < 4 || ny < 4) return out;
    // about 5000 blocks per frame, spread over the picture: enough for the percentiles and nothing for the clock
    const int skip = std::max(1, (int) std::ceil(std::sqrt((float) nx * ny / 5000.f)));
    const float S = std::max(R.m.noiseS, 1e-9f), O = std::max(R.m.noiseO, 1e-12f);
    std::vector<float> bright, dark;
    std::vector<double> share((size_t) ny, 0.0);
    std::vector<std::vector<float>> br((size_t) ny), dk((size_t) ny);
    for (int o : others) {
        const Burst::Frame& A = b.frames[(size_t) o];
        const Flow& fl = flows[(size_t) o];
        Pool::get().ranges((ny + skip - 1) / skip, 2, [&](int q0, int q1) {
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
                    for (int k = 0; k < 6; ++k) { gxn += wx[k] * wx[k]; gyn += wy[k] * wy[k]; }
                    float line[B + 5][B];
                    float top = 0;
                    for (int y = 0; y < B + 5; ++y) {
                        const uint16_t* p = A.px.data() + (size_t) (2 * (J + iy + y - 2)) * b.w + 2 * (I + ix - 2) + gx;
                        for (int x = 0; x < B; ++x) {
                            float a = 0;
                            for (int k = 0; k < 6; ++k) { const float v = (float) p[2 * (x + k)]; a += wx[k] * v; top = std::max(top, v); }
                            line[y][x] = (a - bl) * ib;
                        }
                    }
                    float m = 0, d1 = 0, d2 = 0;
                    for (int y = 0; y < B; ++y) {
                        const uint16_t* p = R.px.data() + (size_t) (2 * (J + y)) * b.w + 2 * I + gx;
                        for (int x = 0; x < B; ++x) {
                            float a = 0;
                            for (int k = 0; k < 6; ++k) a += wy[k] * line[y + k][x];
                            const float v = (float) p[2 * x], r = (v - bl) * ib, d = r - a;
                            top = std::max(top, v); m += r; d1 += d; d2 += d * d;
                        }
                    }
                    constexpr float N = B * B;
                    m /= N;
                    if ((top - bl) * ib > 0.85f || m < 2e-4f) continue;   // saturated, or too close to black (cut at zero)
                    const float e = (d2 - d1 * d1 / N) / (N - 1);          // without the mean: a change of light is not noise
                    const float shot = S * m, v = e / ((shot + O) + (A.m.noiseS * m + A.m.noiseO) * gxn * gyn);
                    if (shot > 2.f * O) br[(size_t) q].push_back(v);
                    else if (shot < O) { dk[(size_t) q].push_back(v); share[(size_t) q] += shot / (shot + O); }
                }
            }
        });
    }
    double part = 0;
    for (int q = 0; q < ny; ++q) {
        bright.insert(bright.end(), br[(size_t) q].begin(), br[(size_t) q].end());
        dark.insert(dark.end(), dk[(size_t) q].begin(), dk[(size_t) q].end());
        part += share[(size_t) q];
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

}  // namespace lrf
