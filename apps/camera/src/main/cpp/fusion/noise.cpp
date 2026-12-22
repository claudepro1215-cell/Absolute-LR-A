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
//
// ZERO. What the sensor reads without any light is subtracted from everything. The declared value can miss by a unit when
// the gain is high or the sensor is warm. By day nobody would notice; at night a whole street is a few units above zero,
// and one unit turns its shadows purple or green. Two exposures of the same scene tell the real zero.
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

/** The same piece of the scene in two exposures: readings above the declared zero, and how sure each one is (variance). */
struct Pair { double r, a, vr, va, w; int band; };
struct Zero { double d = 0, e = 1e9; };   // error of the declared zero and its σ, in units of the range of the sensor

/** Weight of each point after seeing how far it falls, compared with the typical one. Returns that typical distance (≥ 1). */
double revote(std::vector<Pair>& v, const std::vector<double>& far) {
    std::vector<double> near = far;
    std::nth_element(near.begin(), near.begin() + (ptrdiff_t) (near.size() / 2), near.end());
    const double unit = std::max(1.0, 1.4826 * near[near.size() / 2]);
    for (size_t j = 0; j < v.size(); ++j) { const double z = far[j] / unit; v[j].w = z < 2 ? 1 : z < 6 ? 2 / z : 0; }
    return unit;
}

/**
 * Pieces that do not show exactly the same thing in both frames (the hand moved) look closer to the average than they are:
 * the line comes out less steep and the zero too high. How much, from the scatter that the noise does not explain.
 * [light]: mean light of the pieces; [spread]: Σ w (r − mean)².
 */
double leaning(double light, double scatter, size_t n, double spread, double k) {
    return std::fabs(light) * std::max(scatter - 1, 0.0) * (double) n / (2 * k * std::max(spread, 1e-9) * (1 - k));
}

/**
 * Light is divided by the ratio of the exposures (k), the error of the zero (d) is not: a = k·r + d·(1 − k). Both readings
 * have noise, so it is the line that passes closest to all the points, each weighted by its precision (York, 1968). Pieces
 * that fall far from it, compared with the typical one, are movement and lose their vote. [ratio] returns k.
 */
Zero oneRatio(std::vector<Pair>& v, double k0, double* ratio, double* unit) {
    std::vector<double> far(v.size());
    double k = k0, c = 0, sigma = 1;
    for (int turn = 0; turn < 5; ++turn) {
        double W = 0, mr = 0, ma = 0;
        for (int it = 0; it < 20; ++it) {
            W = mr = ma = 0;
            for (const Pair& q : v) { const double w = q.w / (q.va + k * k * q.vr); W += w; mr += w * q.r; ma += w * q.a; }
            mr /= W; ma /= W;
            double up = 0, down = 0;
            for (const Pair& q : v) {
                const double w = 1 / (q.va + k * k * q.vr), u = q.r - mr, t = q.a - ma, b = q.w * w * w * (u * q.va + k * t * q.vr);
                up += b * t; down += b * u;
            }
            if (down <= 0) return {};   // nothing to see: every piece is exactly alike
            const double next = up / down;
            if (!(next > k0 * 0.8 && next < k0 * 1.25)) return {};   // no line fits: the two frames do not show the same thing
            const bool still = std::fabs(next - k) < 1e-5 * k0;
            k = next;
            if (still) break;
        }
        c = ma - k * mr;
        double e = 0, srr = 0;
        for (size_t j = 0; j < v.size(); ++j) {
            const Pair& q = v[j];
            const double i = 1 / (q.va + k * k * q.vr), d = q.a - k * q.r - c;
            far[j] = std::fabs(d) * std::sqrt(i);
            e += q.w * i * d * d; srr += q.w * i * (q.r - mr) * (q.r - mr);
        }
        const double scatter = std::max(1.0, e / (double) v.size());
        sigma = std::hypot(std::sqrt((1.0 / W + mr * mr / std::max(srr, 1e-12)) * scatter), leaning(mr - c / (1 - k), scatter, v.size(), srr, k) * (1 - k));
        *unit = revote(v, far);
    }
    *ratio = k;
    return {c / (1 - k), sigma / (1 - k)};
}

/**
 * The same under lamps that flicker: a short frame sees a fraction of their wave, so each band of rows received its own
 * share of light and has its own ratio. The error of the zero is still one for all of them.
 */
Zero manyRatios(std::vector<Pair>& v, double k0, int bands) {
    struct Sum { double w, r, a, xr, xa, x, rr; };
    std::vector<double> k((size_t) bands, k0), far(v.size());
    double d = 0, info = 0, scatter = 1, spread = 0, light = 0;
    for (Pair& q : v) { q.w = 1; q.va += 0.0064 * k0 * k0 * q.r * q.r; }   // inside a band the light is not even either
    const double prior = 4 / (k0 * k0);                                        // a ratio is within ±50 % of the declared one, give or take
    for (int turn = 0; turn < 5; ++turn) {
        for (int it = 0; it < 25; ++it) {
            std::vector<Sum> s((size_t) bands, Sum{});
            for (const Pair& q : v) {
                const double kb = k[(size_t) q.band], w = q.w / (q.va + kb * kb * q.vr), r = q.r - d, a = q.a - d;
                const double x = (r * q.va + kb * a * q.vr) / (q.va + kb * kb * q.vr);   // the light, as told by both readings
                Sum& t = s[(size_t) q.band];
                t.w += w; t.r += w * r; t.a += w * a; t.x += w * x; t.xr += w * x * r; t.xa += w * x * a; t.rr += w * r * r;
            }
            double up = 0, W = 0;
            info = spread = light = 0;
            for (int b = 0; b < bands; ++b) {
                const Sum& t = s[(size_t) b];
                const double z = 1 - k[(size_t) b], n = std::max(t.xr, 0.0) + prior, A = (t.xa + prior * k0) / n, B = t.x / n;
                up += z * (t.a - A * t.r); info += z * z * std::max(t.w - B * t.r, 0.0);
                if (t.w > 0) { spread += t.rr - t.r * t.r / t.w; light += t.r; W += t.w; }
            }
            light /= std::max(W, 1e-9);
            if (!(info > 0)) return {};
            const double step = up / info;
            for (int b = 0; b < bands; ++b) {
                const Sum& t = s[(size_t) b];
                const double n = std::max(t.xr, 0.0) + prior;
                k[(size_t) b] = std::min(std::max((t.xa + prior * k0 - step * (1 - k[(size_t) b]) * t.x) / n, 0.02 * k0), std::min(3 * k0, 0.9));
            }
            d += step;
            if (std::fabs(d) > 0.02) return {};
            if (std::fabs(step) < 1e-7) break;
        }
        double e = 0;
        for (size_t j = 0; j < v.size(); ++j) {
            const Pair& q = v[j];
            const double kb = k[(size_t) q.band], i = 1 / (q.va + kb * kb * q.vr), m = q.a - d - kb * (q.r - d);
            far[j] = std::fabs(m) * std::sqrt(i);
            e += q.w * i * m * m;
        }
        scatter = std::max(1.0, e / (double) v.size());
        revote(v, far);
    }
    // the light of the whole frame is still close to the declared one: if not, the two frames do not show the same thing
    double got = 0, all = 0;
    for (const Pair& q : v) { const double l = std::max(q.r - d, 0.0) * q.w; got += k[(size_t) q.band] * l; all += l; }
    if (!(got > 0.6 * k0 * all && got < 1.6 * k0 * all)) return {};
    return {d, std::hypot(std::sqrt(scatter / info), leaning(light, scatter, v.size(), spread, k0))};
}

Zero zeroOf(std::vector<Pair>& v, double k0, int bands) {
    if (v.size() < 40) return {};
    double k = k0, unit = 1;
    const Zero one = oneRatio(v, k0, &k, &unit);
    if (one.e < 1) {
        // does every band agree with that ratio?
        std::vector<double> up((size_t) bands, 0.0), down((size_t) bands, 0.0);
        for (const Pair& q : v) {
            const double w = q.w / (q.va + k * k * q.vr), r = q.r - one.d, a = q.a - one.d, x = (r * q.va + k * a * q.vr) / (q.va + k * k * q.vr);
            up[(size_t) q.band] += w * x * (a - k * r); down[(size_t) q.band] += w * x * r;
        }
        double chi = 0;
        int n = 0;
        for (int b = 0; b < bands; ++b) if (down[(size_t) b] > 0) { chi += up[(size_t) b] * up[(size_t) b] / down[(size_t) b]; ++n; }
        if (n < 4 || chi < 2.5 * unit * unit * n) return one;
    }
    return manyRatios(v, k0, bands);
}

}  // namespace

Zeros findZero(const Burst& b, const SensorMeta& s, int ref, const std::vector<Flow>* flows) {
    Zeros out;
    // Large pieces: a few pixels of hand shake change them little, so the frames need not be aligned. It has to be this way,
    // because in the dark a wrong zero also misleads the alignment.
    const int C = std::min(64, std::max(32, b.h / 48 & ~1)), nx = b.w / C, ny = b.h / C;
    if (nx * ny < 40) return out;
    const Burst::Frame& R = b.frames[(size_t) ref];
    for (int p = 0; p < 4; ++p) {
        const float bl = s.black[p], ib = 1.f / (s.white - bl);
        // mean of every piece above the declared zero, with the frame moved by (dx, dy); 1e9 = saturated or outside
        auto means = [&](const Burst::Frame& f, int dx, int dy) {
            std::vector<float> m((size_t) nx * ny, 1e9f);
            Pool::get().ranges(ny, 4, [&](int c0, int c1) {
                for (int cy = c0; cy < c1; ++cy)
                    for (int cx = 0; cx < nx; ++cx) {
                        const int X = cx * C + dx, Y = cy * C + dy;
                        if (X < 0 || Y < 0 || X + C > b.w || Y + C > b.h) continue;
                        uint64_t sum = 0;
                        int top = 0;
                        for (int y = Y + (p >> 1); y < Y + C; y += 2) {
                            const uint16_t* q = f.px.data() + (size_t) y * b.w + X + (p & 1);
                            for (int x = 0; x < C; x += 2) { sum += q[x]; top = std::max(top, (int) q[x]); }
                        }
                        if (((float) top - bl) * ib < 0.85f) m[(size_t) cy * nx + cx] = ((float) sum / (float) (C * C / 4) - bl) * ib;
                    }
            });
            return m;
        };
        std::vector<float> r;
        double sum = 0, sure = 0;
        for (int i = 0; i < b.count(); ++i) {
            const Burst::Frame& A = b.frames[(size_t) i];
            // clearly shorter, and at the same gain: another gain has another zero
            if (i == ref || A.m.ev > 0.6f * R.m.ev || A.m.ev < 0.01f * R.m.ev || std::fabs(A.m.noiseS / R.m.noiseS - 1.f) > 0.15f) continue;
            const Flow* fl = flows && (*flows)[(size_t) i].usable ? &(*flows)[(size_t) i] : nullptr;
            if (r.empty()) r = means(R, 0, 0);
            const std::vector<float> a = means(A, fl ? 2 * (int) std::lround(fl->medianX / 2) : 0, fl ? 2 * (int) std::lround(fl->medianY / 2) : 0);
            const double k = A.m.ev / R.m.ev;
            std::vector<Pair> v;
            for (size_t j = 0; j < r.size(); ++j) {
                if (r[j] > 1e8f || a[j] > 1e8f) continue;
                const double l = std::max(r[j], 0.f);
                v.push_back({r[j], a[j], (R.m.noiseS * l + R.m.noiseO) / (C * C / 4), (A.m.noiseS * l * k + A.m.noiseO) / (C * C / 4) + 4e-4 * l * l * k * k, 1.0, (int) j / nx});
            }
            const Zero z = zeroOf(v, k, ny);
            if (z.e < 1) { sum += z.d / (z.e * z.e); sure += 1 / (z.e * z.e); }
        }
        if (sure > 0) { const double range = s.white - bl; out.d[p] = sum / sure * range; out.e[p] = range / std::sqrt(sure); }
    }
    return out;
}

float applyZero(const Zeros& z, const SensorMeta& declared, SensorMeta* s) {
    float most = 0;
    for (int p = 0; p < 4; ++p) {
        const double unit = (declared.white - declared.black[p]) / 959.0, d = z.d[p], e = z.e[p];
        // too noisy to tell, or something else is going on: the declared one. What is within the doubt stays as declared too
        const float fix = e > 0.5 * unit || std::fabs(d) > 5 * unit ? 0.f : (float) (d * d * d / (d * d + 2.25 * e * e));
        s->black[p] = declared.black[p] + fix;
        if (std::fabs(fix) > std::fabs(most)) most = fix;
    }
    return most;
}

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
