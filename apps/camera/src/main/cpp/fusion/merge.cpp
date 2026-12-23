// Robust merge.
//
// buildGuide: a fast merge at half resolution (one linear RGB value per CFA quad). It decides, for every
// frame and place, whether the frame shows the same thing as the reference (ghost mask), recovers
// highlights from the shorter exposures, and measures local structure to shape the full-resolution kernels.
//
// mergeTile: kernel regression at full (or double) resolution. Each frame contributes its own samples at
// the sub-pixel position where they really fell; nothing is rounded to whole pixels, so averaging frames
// adds detail instead of blurring it.
#include "fusion.h"
#include "pool.h"
#include "shelf.h"

#include <cmath>
#include <cstring>
#include <type_traits>

namespace lrf {

namespace {

constexpr int kCfaColor[4][4] = {{0, 1, 1, 2}, {1, 0, 2, 1}, {1, 2, 0, 1}, {2, 1, 1, 0}};

/**
 * How saturated a raw level is: 0 below 86 % of the range, 1 from 95 %. A gradual limit, because noise makes the samples of
 * a bright sky fall on both sides of any sharp one, and the picture would show it as salt and pepper.
 */
struct Saturation {
    float from, k;
    explicit Saturation(const SensorMeta& s) { const float r = s.white - s.black[1]; from = s.black[1] + 0.86f * r; k = 1.f / (0.09f * r); }
    float operator()(float v) const { const float t = std::min(std::max((v - from) * k, 0.f), 1.f); return t * t * (3.f - 2.f * t); }
};
/**
 * Weight of a saturated sample. It only says "at least this bright", so it hardly counts against a good one. When every
 * frame is saturated the shortest exposure wins: its limit is the highest, and the closest to the truth.
 */
inline float saturatedWeight(float ev) { const float q = 1.f / (ev * ev); return std::min(0.3f, 1e-4f * q * q); }
constexpr float kOutside = 1e4f;    // added to the saturation of positions beyond the edge of a frame

struct Cfa {
    int rx, ry, bx, by;              // position of R and B inside the quad
    int chan[4];                     // R 0, Ge 1, Go 2, B 3 for each position
    explicit Cfa(int cfa) {
        rx = ry = bx = by = 0;
        for (int p = 0; p < 4; ++p) {
            const int c = kCfaColor[cfa & 3][p];
            if (c == 0) { rx = p & 1; ry = p >> 1; chan[p] = 0; }
            else if (c == 2) { bx = p & 1; by = p >> 1; chan[p] = 3; }
            else chan[p] = (p >> 1) == 0 ? 1 : 2;
        }
    }
};

/** White balance × lens shading of one CFA channel along a sensor row, evaluated as straight segments. */
struct Shading {
    const SensorMeta& s;
    bool on;
    explicit Shading(const SensorMeta& m) : s(m) {
        on = m.lscW >= 2 && m.lscH >= 2 && (int) m.lsc.size() >= m.lscW * m.lscH * 4;
    }
    /** gain[i] for sensor x = x0 + i·stepX, i < n */
    void row(int chan, float sensorY, float sensorX0, float stepX, int n, int srcW, int srcH, float* gain) const {
        const float wb = s.wb[chan];
        if (!on) { for (int i = 0; i < n; ++i) gain[i] = wb; return; }
        const float fy = clampf(sensorY / std::max(1, srcH - 1) * (s.lscH - 1), 0.f, (float) (s.lscH - 1));
        const int y0 = std::min((int) fy, s.lscH - 1), y1 = std::min(y0 + 1, s.lscH - 1);
        const float ty = fy - y0, k = (float) (s.lscW - 1) / std::max(1, srcW - 1);
        auto node = [&](int j) {
            const float a = s.lsc[((size_t) y0 * s.lscW + j) * 4 + chan], b = s.lsc[((size_t) y1 * s.lscW + j) * 4 + chan];
            return (a + (b - a) * ty) * wb;
        };
        int i = 0;
        while (i < n) {
            const float u = clampf((sensorX0 + i * stepX) * k, 0.f, (float) (s.lscW - 1));
            const int j = std::min((int) u, s.lscW - 2);
            const float a = node(j), b = node(j + 1), slope = (b - a) * k * stepX;
            int end = n;
            if (j < s.lscW - 2) end = std::min(n, (int) std::ceil(((j + 1) / k - sensorX0) / stepX));
            end = std::max(end, i + 1);
            const float g0 = a + (b - a) * (u - j);
            for (int q = i; q < end; ++q) gain[q] = g0 + slope * (q - i);
            i = end;
        }
    }
};

/** sat: how saturated the quad is, by its most saturated sample; over: the same for its red, green and blue. */
struct Quads { Plane r, g, b, sat, over[3]; };

/**
 * Half-resolution linear RGB of rows [first, last) of a frame (black removed, exposure-normalised, WB and shading
 * applied). Row `first` lands in row 0 of the planes.
 */
void loadRows(const Burst& b, const Burst::Frame& f, const SensorMeta& s, const Shading& sh, const Cfa& c, int first, int last, std::vector<float>* scratch, Quads* q) {
    const int gw = b.w / 2, w = b.w;
    const float inv[4] = {1.f / (s.white - s.black[0]), 1.f / (s.white - s.black[1]), 1.f / (s.white - s.black[2]), 1.f / (s.white - s.black[3])};
    const Saturation level(s);
    const float iev = 1.f / f.m.ev;
    std::vector<float>& gain = *scratch;
    gain.resize((size_t) gw * 4);
    for (int y = first; y < last; ++y) {
        const uint16_t* row[2] = {f.px.data() + (size_t) (2 * y) * w, f.px.data() + (size_t) (2 * y + 1) * w};
        for (int p = 0; p < 4; ++p)
            sh.row(c.chan[p], (float) (b.cropY + 2 * y + (p >> 1)), (float) (b.cropX + (p & 1)), 2.f, gw, b.srcW, b.srcH, &gain[(size_t) p * gw]);
        float* out[3] = {q->r.row(y - first), q->g.row(y - first), q->b.row(y - first)};
        std::memset(out[1], 0, sizeof(float) * (size_t) gw);
        float *st = q->sat.row(y - first), *ov[3] = {q->over[0].row(y - first), q->over[1].row(y - first), q->over[2].row(y - first)};
        std::memset(ov[1], 0, sizeof(float) * (size_t) gw);
        for (int p = 0; p < 4; ++p) {
            const uint16_t* r = row[p >> 1] + (p & 1);
            float* o = ov[c.chan[p] == 0 ? 0 : c.chan[p] == 3 ? 2 : 1];
            if (c.chan[p] == 0 || c.chan[p] == 3) for (int x = 0; x < gw; ++x) o[x] = level((float) r[2 * x]);
            else for (int x = 0; x < gw; ++x) o[x] = std::max(o[x], level((float) r[2 * x]));
        }
        for (int x = 0; x < gw; ++x) st[x] = std::max(ov[0][x], std::max(ov[1][x], ov[2][x]));
        const float expo = iev * f.gain(2 * y);
        for (int p = 0; p < 4; ++p) {
            const uint16_t* r = row[p >> 1] + (p & 1);
            const float* gn = &gain[(size_t) p * gw];
            const float bl = s.black[p], k = inv[p] * expo;
            const int ch = c.chan[p];
            if (ch == 0 || ch == 3) {
                float* o = ch == 0 ? out[0] : out[2];
                for (int x = 0; x < gw; ++x) o[x] = ((float) r[2 * x] - bl) * k * gn[x];
            } else {
                float* o = out[1];
                for (int x = 0; x < gw; ++x) o[x] += 0.5f * ((float) r[2 * x] - bl) * k * gn[x];
            }
        }
    }
}

/** 3×3 mean of the row b, between a and c. */
void boxRow(const float* a, const float* b, const float* c, int w, float* d) {
    auto col = [&](int x) { return a[x] + b[x] + c[x]; };
    d[0] = (2 * col(0) + col(std::min(1, w - 1))) * (1.f / 9.f);
    for (int x = 1; x < w - 1; ++x) d[x] = (a[x - 1] + b[x - 1] + c[x - 1] + a[x] + b[x] + c[x] + a[x + 1] + b[x + 1] + c[x + 1]) * (1.f / 9.f);
    if (w > 1) d[w - 1] = (2 * col(w - 1) + col(w - 2)) * (1.f / 9.f);
}

}  // namespace

// ======================================================================= half-resolution guide

Guide buildGuide(const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, int ref, float ghost, Stats* st, float flat) {
    const int gw = b.w / 2, gh = b.h / 2, n = b.count();
    const Cfa cfa(s.cfa);
    const FrameMeta& rm = b.frames[(size_t) ref].m;
    Guide g;
    g.mask.resize((size_t) n);
    const Shading sh(s);
    // accumulators start with the reference (its saturated quads only count when nothing better exists)
    Plane ar(gw, gh), ag(gw, gh), ab(gw, gh), aw(gw, gh);
    Plane8 blown[3] = {Plane8(gw, gh), Plane8(gw, gh), Plane8(gw, gh)};  // 255 = no frame saw this colour here without saturating
    const float satRef = saturatedWeight(1.f);
    Quality quality = frameQuality(b, s, flows, ref);
    const std::vector<Plane>& worth = quality.worth;
    if (st) st->soft = quality.soft;
    g.texture = std::move(quality.texture);
    // mean shading×WB gain per channel at block level is needed to express noise in the balanced domain
    const float wbR = s.wb[0], wbG = 0.5f * (s.wb[1] + s.wb[2]), wbB = s.wb[3];
    constexpr int B = 8;  // half-res block with one motion vector (16 raw px)
    // Each worker takes a band of rows through all the frames and all the steps of each one (load, warp, compare, accumulate). Only
    // the band exists in memory, reference included, and it stays in the cache: what the guide needs does not grow with the photo.
    constexpr int kBand = 64;
    struct Work { Quads R, A; Plane mr, mg, mb, vr, vg, vb, sq, wr, wg, wb, ws, wo[3], d2, d2b; std::vector<float> gain, buf, sg; };
    std::vector<Work> work((size_t) Pool::get().size());
    const int bands = (gh + kBand - 1) / kBand;
    std::vector<double> bandKept((size_t) bands, 0.0);
    for (Plane8& m : g.mask) m = Plane8(gw, gh, 255);
    Pool::get().run(bands, [&](int band, int id) {
        Work& k = work[(size_t) id];
        const int y0 = band * kBand, y1 = std::min(y0 + kBand, gh);
        // the 3×3 mean of the differences of 3×3 means reaches two rows further, and the means themselves one more
        const int d0 = std::max(y0 - 1, 0), d1 = std::min(y1 + 1, gh), w0 = std::max(y0 - 2, 0), w1 = std::min(y1 + 2, gh), r0 = std::max(y0 - 3, 0), r1 = std::min(y1 + 3, gh);
        Quads& R = k.R;
        for (Plane* q : {&R.r, &R.g, &R.b, &R.sat, &R.over[0], &R.over[1], &R.over[2], &k.sq}) q->resize(gw, r1 - r0);
        loadRows(b, b.frames[(size_t) ref], s, sh, cfa, r0, r1, &k.gain, &R);
        {
            const Plane* in[3] = {&R.r, &R.g, &R.b};
            Plane *me[3] = {&k.mr, &k.mg, &k.mb}, *out[3] = {&k.vr, &k.vg, &k.vb};
            for (int c = 0; c < 3; ++c) {
                me[c]->resize(gw, w1 - w0); out[c]->resize(gw, d1 - d0);
                auto box = [&](const Plane& from, int y, float* to) { boxRow(from.row(std::max(y - 1, 0) - r0), from.row(y - r0), from.row(std::min(y + 1, gh - 1) - r0), gw, to); };
                for (int y = w0; y < w1; ++y) box(*in[c], y, me[c]->row(y - w0));
                // variance inside each 3×3 window: fine texture cannot be interpolated exactly on this grid, which is not movement
                for (size_t i = 0; i < (size_t) (r1 - r0) * gw; ++i) k.sq.d[i] = in[c]->d[i] * in[c]->d[i];
                for (int y = d0; y < d1; ++y) { float* o = out[c]->row(y - d0); const float* m = me[c]->row(y - w0); box(k.sq, y, o); for (int x = 0; x < gw; ++x) o[x] = std::max(0.f, o[x] - m[x] * m[x]); }
            }
        }
        k.buf.resize((size_t) gw); k.sg.resize((size_t) gw);
        for (int y = y0; y < y1; ++y) {
            float* q = k.buf.data();
            std::fill(q, q + gw, 1.f);
            if (!worth.empty()) { qualityRow(worth[(size_t) ref], y, gw, q); uint8_t* m = g.mask[(size_t) ref].row(y); for (int x = 0; x < gw; ++x) m[x] = (uint8_t) (255.f * q[x] + 0.5f); }
            for (int x = 0; x < gw; ++x) {
                const float over = R.sat.row(y - r0)[x], w = (1.f - (1.f - satRef) * over) * q[x];
                for (int c = 0; c < 3; ++c) blown[c].row(y)[x] = (uint8_t) (255.f * R.over[c].row(y - r0)[x] + 0.5f);
                ar.row(y)[x] = w * R.r.row(y - r0)[x]; ag.row(y)[x] = w * R.g.row(y - r0)[x]; ab.row(y)[x] = w * R.b.row(y - r0)[x]; aw.row(y)[x] = w;
            }
        }
        for (int i = 0; i < n; ++i) {
            if (i == ref) continue;
            const Burst::Frame& frame = b.frames[(size_t) i];
            const FrameMeta& fm = frame.m;
            const Flow& F = flows[(size_t) i];
            const float iev = 1.f / fm.ev;
            const float tol2 = 0.22f * 0.22f, tolV = LRF_KNOB("TOLV", 0.02f);
            const float t1 = 2.2f / ghost, t2 = 5.5f / ghost, satW = saturatedWeight(fm.ev);
            Plane8& M = g.mask[(size_t) i];
            const int nbx = (gw + B - 1) / B, by0 = w0 / B, by1 = (w1 - 1) / B + 1;
            float lo = 1e9f, hi = -1e9f;
            for (int by = by0; by < by1; ++by)
                for (int bx = 0; bx < nbx; ++bx) { float fx, fy; F.at((bx + 0.5f) * 2 * B, (by + 0.5f) * 2 * B, &fx, &fy); lo = std::min(lo, fy); hi = std::max(hi, fy); }
            const int a0 = clampi(w0 + (int) std::floor(lo * 0.5f), 0, gh - 1), a1 = clampi(w1 + (int) std::floor(hi * 0.5f), 0, gh - 1) + 1;
            for (Plane* q : {&k.A.r, &k.A.g, &k.A.b, &k.A.sat, &k.A.over[0], &k.A.over[1], &k.A.over[2]}) q->resize(gw, a1 - a0);
            for (Plane* q : {&k.wr, &k.wg, &k.wb, &k.ws, &k.wo[0], &k.wo[1], &k.wo[2], &k.d2, &k.d2b}) q->resize(gw, w1 - w0);
            loadRows(b, frame, s, sh, cfa, a0, a1, &k.gain, &k.A);
            // warp with bilinear interpolation
            for (int by = by0; by < by1; ++by)
                for (int bx = 0; bx < nbx; ++bx) {
                    float fx, fy;
                    F.at((bx + 0.5f) * 2 * B, (by + 0.5f) * 2 * B, &fx, &fy);
                    fx *= 0.5f; fy *= 0.5f;
                    const int nx = (int) std::floor(fx), ny = (int) std::floor(fy);
                    const float tx = fx - nx, ty = fy - ny;
                    const float w00 = (1 - tx) * (1 - ty), w10 = tx * (1 - ty), w01 = (1 - tx) * ty, w11 = tx * ty;
                    const int x0 = bx * B, x1 = std::min(x0 + B, gw);
                    const Plane* src[7] = {&k.A.r, &k.A.g, &k.A.b, &k.A.sat, &k.A.over[0], &k.A.over[1], &k.A.over[2]};
                    Plane* dst[7] = {&k.wr, &k.wg, &k.wb, &k.ws, &k.wo[0], &k.wo[1], &k.wo[2]};
                    for (int y = std::max(by * B, w0); y < std::min((by + 1) * B, w1); ++y) {
                        const int sy = y + ny;
                        const bool in = sy >= 0 && sy + 1 < gh && x0 + nx >= 0 && x1 + nx < gw;
                        for (int c = 0; c < 7; ++c) {
                            float* o = dst[c]->row(y - w0);
                            if (c == 4) {  // by colour only where something is saturated, which is almost nowhere
                                const float* any = k.ws.row(y - w0);
                                float most = 0;
                                for (int x = x0; x < x1; ++x) most = std::max(most, any[x]);
                                if (most <= 0.f) { for (int j = 4; j < 7; ++j) std::fill(dst[j]->row(y - w0) + x0, dst[j]->row(y - w0) + x1, 0.f); break; }
                            }
                            const float* p = src[c]->row(clampi(sy, 0, gh - 1) - a0);
                            const float* q = src[c]->row(clampi(sy + 1, 0, gh - 1) - a0);
                            if (in) {
                                p += nx; q += nx;
                                for (int x = x0; x < x1; ++x) o[x] = w00 * p[x] + w10 * p[x + 1] + w01 * q[x] + w11 * q[x + 1];
                            } else {
                                const bool outY = sy < -1 || sy > gh;
                                for (int x = x0; x < x1; ++x) {
                                    const int a = clampi(x + nx, 0, gw - 1), a1x = clampi(x + nx + 1, 0, gw - 1);
                                    o[x] = w00 * p[a] + w10 * p[a1x] + w01 * q[a] + w11 * q[a1x];
                                    // outside the frame there is no data, only its border repeated: marked by adding kOutside
                                    if (c == 3 && (outY || x + nx < -1 || x + nx > gw)) o[x] += kOutside;
                                }
                            }
                        }
                    }
                }
            // normalised squared difference of 3×3 means
            for (int y = d0; y < d1; ++y) {
                const int ya = std::max(y - 1, 0), yc = std::min(y + 1, gh - 1);
                const Plane* src[3] = {&k.wr, &k.wg, &k.wb};
                const Plane* mean[3] = {&k.mr, &k.mg, &k.mb};
                const Plane* var[3] = {&k.vr, &k.vg, &k.vb};
                const float* sg = k.sg.data();
                sh.row(1, (float) (b.cropY + 2 * y), (float) b.cropX, 2.f, gw, b.srcW, b.srcH, k.sg.data());
                float* out = k.d2.row(y - w0);
                std::fill(out, out + gw, 0.f);
                for (int c = 0; c < 3; ++c) {
                    const float *p0 = src[c]->row(ya - w0), *p1 = src[c]->row(y - w0), *p2 = src[c]->row(yc - w0);
                    float* bx = k.buf.data();
                    bx[0] = (2 * (p0[0] + p1[0] + p2[0]) + p0[1] + p1[1] + p2[1]) * (1.f / 9.f);
                    for (int x = 1; x < gw - 1; ++x) bx[x] = (p0[x - 1] + p1[x - 1] + p2[x - 1] + p0[x] + p1[x] + p2[x] + p0[x + 1] + p1[x + 1] + p2[x + 1]) * (1.f / 9.f);
                    bx[gw - 1] = (2 * (p0[gw - 1] + p1[gw - 1] + p2[gw - 1]) + p0[gw - 2] + p1[gw - 2] + p2[gw - 2]) * (1.f / 9.f);
                    const float *m0 = mean[c]->row(ya - w0), *m1 = mean[c]->row(y - w0), *m2 = mean[c]->row(yc - w0), *lv = var[c]->row(y - d0);
                    const float samples = c == 1 ? 18.f : 9.f;
                    const float wbc = c == 0 ? wbR : c == 1 ? wbG : wbB, rel = wbc / s.wb[1];
                    for (int x = 0; x < gw; ++x) {
                        const float gn = sg[x] * rel;                       // total gain of this channel here
                        const float lvl = std::max(m1[x], 0.f) / gn;        // back to raw units
                        const float vRef = (rm.noiseS * lvl + rm.noiseO) * gn * gn;
                        const float vAlt = (fm.noiseS * lvl * fm.ev + fm.noiseO) * gn * gn * iev * iev;
                        const float gx = 0.5f * (m1[std::min(x + 1, gw - 1)] - m1[std::max(x - 1, 0)]), gy = 0.5f * (m2[x] - m0[x]);
                        const float tex = std::max(0.f, lv[x] - vRef * (c == 1 ? 0.45f : 0.9f));
                        const float v = (vRef + 0.6f * vAlt) / samples + tol2 * (gx * gx + gy * gy) + tolV * tex + 1e-9f;
                        const float d = bx[x] - m1[x];
                        out[x] += d * d / v * (1.f / 3.f);
                    }
                }
            }
            // what moved, and accumulation with inverse-variance weights
            double keptHere = 0;
            for (int y = y0; y < y1; ++y) {
                float* dd = k.d2b.row(0);
                boxRow(k.d2.row(std::max(y - 1, 0) - w0), k.d2.row(y - w0), k.d2.row(std::min(y + 1, gh - 1) - w0), gw, dd);
                const float *xr = k.wr.row(y - w0), *xg = k.wg.row(y - w0), *xb = k.wb.row(y - w0), *sa = k.ws.row(y - w0);
                const float *sr = R.sat.row(y - r0), *rr = R.r.row(y - r0), *rg = R.g.row(y - r0), *rb = R.b.row(y - r0), *lv = k.mg.row(y - w0);
                const float* ov[3] = {k.wo[0].row(y - w0), k.wo[1].row(y - w0), k.wo[2].row(y - w0)};
                uint8_t *m = M.row(y), *bl[3] = {blown[0].row(y), blown[1].row(y), blown[2].row(y)};
                for (int x = 0; x < gw; ++x) {
                    float w = clampf((t2 - dd[x]) / (t2 - t1), 0.f, 1.f);
                    // where the reference is blown out, accept a shorter exposure if it is at least as bright
                    const float ref3 = rr[x] + rg[x] + rb[x], alt3 = xr[x] + xg[x] + xb[x];
                    const float open = clampf((alt3 / std::max(ref3, 1e-6f) - 0.70f) / 0.15f, 0.f, 1.f);
                    w += (open - w) * sr[x];
                    if (sa[x] >= kOutside) {
                        // a burnt sky up to the edge of the picture: the border of the short frame goes on, with hardly any weight
                        const bool extend = sr[x] > 0.5f && open > 0.5f && fm.ev < 0.6f * rm.ev;
                        m[x] = extend ? 8 : 0;
                        if (extend) for (int c = 0; c < 3; ++c) bl[c][x] = std::min(bl[c][x], (uint8_t) (255.f * clampf(ov[c][x], 0.f, 1.f)));
                        continue;
                    }
                    m[x] = (uint8_t) (w * 255.f + 0.5f);
                    keptHere += w;
                    for (int c = 0; c < 3; ++c) bl[c][x] = std::min(bl[c][x], (uint8_t) (255.f - w * 255.f * std::max(0.f, 1.f - ov[c][x])));
                }
                if (!worth.empty()) {
                    // same thing, but blurred: it counts less where there is texture to lose
                    qualityRow(worth[(size_t) i], y, gw, k.buf.data());
                    for (int x = 0; x < gw; ++x) if (sr[x] < 0.5f) m[x] = (uint8_t) (m[x] * k.buf[(size_t) x] + 0.5f);
                }
                float *or_ = ar.row(y), *og = ag.row(y), *ob = ab.row(y), *ow = aw.row(y);
                for (int x = 0; x < gw; ++x) {
                    const float l = std::max(lv[x], 0.f);
                    const float c = (rm.noiseS * l + rm.noiseO) / ((fm.noiseS * l * fm.ev + fm.noiseO) * iev * iev);
                    const float over = clampf(sa[x] >= kOutside ? sa[x] - kOutside : sa[x], 0.f, 1.f);
                    const float w = m[x] * (1.f / 255.f) * c * (1.f - (1.f - satW) * over);
                    or_[x] += w * xr[x]; og[x] += w * xg[x]; ob[x] += w * xb[x]; ow[x] += w;
                }
            }
            bandKept[(size_t) band] += keptHere;
        }
    });
    double kept = 0;
    for (double v : bandKept) kept += v;
    const double total = (double) (n - 1) * gw * gh;
    std::vector<Work>().swap(work);

    // the limit of what is known, softened: colour fades to white across it instead of flickering
    for (Plane8& c : g.clipped) c = Plane8(gw, gh);
    Pool::get().ranges(gh, 16, [&](int y0, int y1) {
        std::vector<int> col((size_t) gw + 4);
        for (int c = 0; c < 3; ++c) for (int y = y0; y < y1; ++y) {
            const Plane8& from = blown[c];
            for (int x = -2; x < gw + 2; ++x) {
                const int u = clampi(x, 0, gw - 1);
                int t = 0;
                for (int k = -2; k <= 2; ++k) t += from.row(clampi(y + k, 0, gh - 1))[u];
                col[(size_t) x + 2] = t;
            }
            uint8_t* o = g.clipped[c].row(y);
            for (int x = 0; x < gw; ++x) o[x] = (uint8_t) ((col[(size_t) x] + col[(size_t) x + 1] + col[(size_t) x + 2] + col[(size_t) x + 3] + col[(size_t) x + 4] + 12) / 25);
        }
    });
    double wsum = 0;
    std::vector<double> rw((size_t) gh, 0.0);
    std::vector<float> rmax((size_t) gh, 0.f);
    Pool::get().ranges(gh, 16, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            float *r = ar.row(y), *gg = ag.row(y), *bb = ab.row(y), *w = aw.row(y);
            double t = 0;
            float mx = 0;
            for (int x = 0; x < gw; ++x) {
                const float iw = 1.f / w[x];
                r[x] *= iw; gg[x] *= iw; bb[x] *= iw;
                w[x] = std::max(w[x], 1e-3f);
                t += w[x];
                mx = std::max(mx, gg[x]);
            }
            rw[(size_t) y] = t; rmax[(size_t) y] = mx;
        }
    });
    for (double v : rw) wsum += v;
    for (float v : rmax) g.maxLevel = std::max(g.maxLevel, v);
    g.rgb.r = std::move(ar); g.rgb.g = std::move(ag); g.rgb.b = std::move(ab); g.weight = std::move(aw);
    if (st) {
        st->mergeWeight = (float) (wsum / ((double) gw * gh));
        st->ghostPct = total > 0 ? (float) (100.0 * (1.0 - kept / total)) : 0.f;
    }

    // ---- local structure → kernel shape for the full-resolution merge
    const float c0 = rm.noiseO / std::max(rm.noiseS, 1e-9f), sc = 4.f / std::sqrt(std::max(rm.noiseS, 1e-9f));
    const float kFlat = flat, kDetail = LRF_KNOB("KDET", 0.38f), kAlong = LRF_KNOB("KALONG", 0.65f);
    const float dLo = LRF_KNOB("DLO", 0.7f), dHi = LRF_KNOB("DHI", 5.7f);
    for (Plane16* k : {&g.kA, &g.kB, &g.kC}) *k = Plane16(gw, gh);
    Pool::get().run(bands, [&](int band, int) {
        const int y0 = band * kBand, y1 = std::min(y0 + kBand, gh), j0 = std::max(y0 - 1, 0), j1 = std::min(y1 + 1, gh), l0 = std::max(y0 - 2, 0), l1r = std::min(y1 + 2, gh);
        Plane L(gw, l1r - l0), J[3] = {Plane(gw, j1 - j0), Plane(gw, j1 - j0), Plane(gw, j1 - j0)}, S(gw, 3);
        for (int y = l0; y < l1r; ++y)
            for (int x = 0; x < gw; ++x) {
                const float v = (g.rgb.r.row(y)[x] / wbR + 2 * g.rgb.g.row(y)[x] / wbG + g.rgb.b.row(y)[x] / wbB) * 0.25f;
                L.row(y - l0)[x] = sc * std::sqrt(std::max(v, 0.f) + c0);  // σ = 1 for a single frame
            }
        for (int y = j0; y < j1; ++y) {
            const float *u = L.row(std::max(y - 1, 0) - l0), *c = L.row(y - l0), *d = L.row(std::min(y + 1, gh - 1) - l0);
            for (int x = 0; x < gw; ++x) {
                const int xa = std::max(x - 1, 0), xb = std::min(x + 1, gw - 1);
                const float gx = 0.5f * (c[xb] - c[xa]), gy = 0.5f * (d[x] - u[x]);
                J[0].row(y - j0)[x] = gx * gx; J[1].row(y - j0)[x] = gx * gy; J[2].row(y - j0)[x] = gy * gy;
            }
        }
        for (int y = y0; y < y1; ++y) {
            for (int c = 0; c < 3; ++c) boxRow(J[c].row(std::max(y - 1, 0) - j0), J[c].row(y - j0), J[c].row(std::min(y + 1, gh - 1) - j0), gw, S.row(c));
            const float *bxx = S.row(0), *bxy = S.row(1), *byy = S.row(2);
            for (int x = 0; x < gw; ++x) {
                const float nv = 0.5f / g.weight.row(y)[x];  // gradient variance caused by noise after merging
                const float a = std::max(bxx[x] - nv, 0.f), c = std::max(byy[x] - nv, 0.f), bb = bxy[x];
                const float tr = a + c, df = a - c, rt = std::sqrt(df * df + 4 * bb * bb);
                const float l1 = 0.5f * (tr + rt), l2 = std::max(0.5f * (tr - rt), 0.f);
                const float detail = clampf((l1 / nv - dLo) / (dHi - dLo), 0.f, 1.f);
                const float coh = l1 > 0 ? (l1 - l2) / (l1 + l2 + 1e-9f) : 0.f;
                // cos/sin of twice the gradient angle, without trigonometry
                const float c2 = rt > 1e-12f ? df / rt : 1.f, s2 = rt > 1e-12f ? 2 * bb / rt : 0.f;
                const float s1 = kFlat + (kDetail - kFlat) * detail;                // across the edge
                const float s2k = s1 + (kAlong - s1) * coh * coh * detail;          // along the edge
                const float p1 = 1.f / (s1 * s1), p2 = 1.f / (s2k * s2k);
                g.kA.row(y)[x] = Plane16::pack(0.5f * (p1 + p2) + 0.5f * (p1 - p2) * c2);
                g.kC.row(y)[x] = Plane16::pack(0.5f * (p1 + p2) - 0.5f * (p1 - p2) * c2);
                g.kB.row(y)[x] = Plane16::pack(0.5f * (p1 - p2) * s2);
            }
        }
    });
    return g;
}

// ======================================================================= full-resolution tile merge

class TileMerger {
public:
    std::vector<float> raw, G, K, dh, dv, eh, ev, gain, tmp;
    std::vector<float> cr, cb, cw;              // colour differences on their half-res lattice
    std::vector<float> kA, kB, kC, wq;          // per raw pixel of the tile
    std::vector<float> num[8], den[8], den2[4]; // green, one set per output phase
    std::vector<float> cn[4], cd[4];            // chroma accumulators at raw resolution
    std::vector<float> wh;                      // frame weight at half resolution
    /** Everything but the small lines, to borrow it at the start of a tile and give it back at the end. */
    template <class F> void all(F f) {
        for (auto* v : {&raw, &G, &K, &dh, &dv, &eh, &ev, &tmp, &cr, &cb, &cw, &kA, &kB, &kC, &wq, &wh}) f(*v);
        for (auto& v : num) f(v);
        for (auto& v : den) f(v);
        for (auto& v : den2) f(v);
        for (auto& v : cn) f(v);
        for (auto& v : cd) f(v);
    }
};
std::unique_ptr<TileMerger, void (*)(TileMerger*)> makeMerger() {
    return {new TileMerger(), [](TileMerger* m) { delete m; }};
}

namespace {

/** Room for n values in a buffer of the merger, borrowed the first time. */
void borrow(std::vector<float>& v, size_t n) {
    if (v.capacity() >= n) { v.resize(n); return; }
    Shelf& s = Shelf::mine();
    s.give(std::move(v));
    v = s.take(n);
}

/** Loads a patch of one frame as balanced linear mosaic (reflecting at borders) and marks saturation. */
void loadPatch(const Burst& b, const Burst::Frame& f, const SensorMeta& s, const Cfa& c, const Shading& sh, int px, int py, int pw, int ph,
               TileMerger& m) {
    borrow(m.raw, (size_t) pw * ph); borrow(m.K, (size_t) pw * ph); m.gain.resize((size_t) pw * 2);
    const float iev = 1.f / f.m.ev;
    const Saturation level(s);
    for (int y = 0; y < ph; ++y) {
        const int sy = reflect(py + y, b.h);
        const uint16_t* src = f.px.data() + (size_t) sy * b.w;
        const int ry = sy & 1;
        float* g0 = m.gain.data();
        float* g1 = g0 + pw;
        // gains at patch columns for the two channels of this row
        const int p0 = (ry << 1) | (px & 1), p1 = (ry << 1) | ((px + 1) & 1);
        sh.row(c.chan[p0], (float) (b.cropY + sy), (float) (b.cropX + px), 1.f, pw, b.srcW, b.srcH, g0);
        sh.row(c.chan[p1], (float) (b.cropY + sy), (float) (b.cropX + px), 1.f, pw, b.srcW, b.srcH, g1);
        const float expo = iev * f.gain(sy), k0 = expo / (s.white - s.black[p0]), k1 = expo / (s.white - s.black[p1]);
        const float b0 = s.black[p0], b1 = s.black[p1];
        float* o = &m.raw[(size_t) y * pw];
        float* k = &m.K[(size_t) y * pw];
        const bool in = px >= 0 && px + pw <= b.w;
        if (in) {
            const uint16_t* r = src + px;
            for (int x = 0; x + 1 < pw; x += 2) {
                o[x] = ((float) r[x] - b0) * k0 * g0[x];
                o[x + 1] = ((float) r[x + 1] - b1) * k1 * g1[x + 1];
            }
            if (pw & 1) o[pw - 1] = ((float) r[pw - 1] - b0) * k0 * g0[pw - 1];
            for (int x = 0; x < pw; ++x) k[x] = level((float) r[x]);
        } else {
            for (int x = 0; x < pw; ++x) {
                const float v = (float) src[reflect(px + x, b.w)];
                o[x] = (x & 1) ? (v - b1) * k1 * g1[x] : (v - b0) * k0 * g0[x];
                k[x] = level(v);
            }
        }
    }
}

/**
 * Green at every pixel (directional interpolation with smoothed direction decisions) and colour
 * differences at the red and blue sites. K becomes the confidence of each green sample.
 */
void demosaicPatch(const Cfa& c, int px, int py, int pw, int ph, TileMerger& m) {
    const size_t n = (size_t) pw * ph, line = (size_t) pw;
    borrow(m.G, n); borrow(m.tmp, n);
    // the directions are only compared among three rows: that is all that is kept of them, and it does not leave the cache
    for (auto* v : {&m.dh, &m.dv, &m.eh, &m.ev}) { borrow(*v, 3 * line); std::fill(v->begin(), v->end(), 0.f); }
    const float* R = m.raw.data();
    const auto look = [&](int y) {
        const float* r = R + (size_t) y * pw;
        const float *u = r - pw, *d = r + pw, *u2 = u - pw, *d2 = d + pw;
        const size_t at = (size_t) (y % 3) * line;
        float *dh = &m.dh[at], *dv = &m.dv[at], *eh = &m.eh[at], *ev = &m.ev[at];
        for (int x = 2; x < pw - 2; ++x) {
            const float lh = 2 * r[x] - r[x - 2] - r[x + 2], lv = 2 * r[x] - u2[x] - d2[x];
            eh[x] = 0.5f * (r[x - 1] + r[x + 1]) + 0.25f * lh;
            ev[x] = 0.5f * (u[x] + d[x]) + 0.25f * lv;
            dh[x] = std::fabs(r[x - 1] - r[x + 1]) + std::fabs(lh);
            dv[x] = std::fabs(u[x] - d[x]) + std::fabs(lv);
        }
    };
    look(2); look(3);
    const int gpar = ((c.rx ^ 1) + c.ry) & 1;  // a site is green when (x + y) & 1 == gpar
    const float eps = 1e-4f;
    for (int y = 3; y < ph - 3; ++y) {
        const float* r = R + (size_t) y * pw;
        const float *u = r - pw, *d = r + pw;
        float* g = &m.G[(size_t) y * pw];
        if (y + 1 < ph - 2) look(y + 1);
        const size_t a0 = (size_t) ((y - 1) % 3) * line, a1 = (size_t) (y % 3) * line, a2 = (size_t) ((y + 1) % 3) * line;
        const float *h0 = &m.dh[a0], *h1 = &m.dh[a1], *h2 = &m.dh[a2], *v0 = &m.dv[a0], *v1 = &m.dv[a1], *v2 = &m.dv[a2], *eh = &m.eh[a1], *ev = &m.ev[a1];
        float* t = &m.tmp[(size_t) y * pw];
        for (int x = 3; x < pw - 3; ++x) {
            const float dh = 2 * h1[x] + h0[x - 1] + h0[x] + h0[x + 1] + h1[x - 1] + h1[x + 1] + h2[x - 1] + h2[x] + h2[x + 1] + eps;
            const float dv = 2 * v1[x] + v0[x - 1] + v0[x] + v0[x + 1] + v1[x - 1] + v1[x + 1] + v2[x - 1] + v2[x] + v2[x + 1] + eps;
            const float a = dv * dv, bq = dh * dh;      // weight of each direction ∝ 1/d⁴ of the other
            const float wh = a * a, wv = bq * bq;
            const float v = (wh * eh[x] + wv * ev[x]) / (wh + wv);
            const float lo = std::min(std::min(r[x - 1], r[x + 1]), std::min(u[x], d[x]));
            const float hi = std::max(std::max(r[x - 1], r[x + 1]), std::max(u[x], d[x]));
            const float mg = 0.5f * (hi - lo);
            t[x] = std::min(std::max(v, lo - mg), hi + mg);
        }
        // keep the real green samples
        const int first = (px + py + y + gpar) & 1;  // first patch column that is green in this row
        std::memcpy(g, t, sizeof(float) * (size_t) pw);
        for (int x = first; x < pw; x += 2) g[x] = r[x];
    }
}

}  // namespace

void mergeTile(TileMerger& m, const Burst& b, const SensorMeta& s, const std::vector<Flow>& flows, const Guide& gd, int ref, Tile* t) {
    const Cfa c(s.cfa);
    const Shading sh(s);
    const int tw = t->w, th = t->h, x0 = t->x, y0 = t->y;     // raw-pixel tile; x0, y0 even; tw, th even
    const int hw = tw / 2, hh = th / 2, gw = gd.rgb.g.w, gh = gd.rgb.g.h;
    const size_t n = (size_t) tw * th, hn = (size_t) hw * hh;
    const int phases = t->scale == 2 ? 4 : 1;
    struct Return { TileMerger& m; ~Return() { Shelf& s = Shelf::mine(); m.all([&](std::vector<float>& v) { s.give(std::move(v)); v = {}; }); } } back{m};
    for (auto* v : {&m.kA, &m.kB, &m.kC, &m.wq}) borrow(*v, n);
    borrow(m.wh, hn);
    const auto zeros = [&](std::vector<float>& v) { borrow(v, n); std::fill(v.begin(), v.end(), 0.f); };
    // Frames go alternately to two halves that share none. The picture is their sum; their difference is pure noise, with the size
    // and the grain that this very photo has (denoise.cpp).
    for (int p = 0; p < phases; ++p) { for (int e = 0; e < 2; ++e) { zeros(m.num[p + 4 * e]); zeros(m.den[p + 4 * e]); } zeros(m.den2[p]); }
    for (int q = 0; q < 4; ++q) { zeros(m.cn[q]); zeros(m.cd[q]); }
    int turn = 0;

    // kernel shape per raw pixel (replicated from quads); super-resolution needs tighter kernels
    const float kscale = t->scale == 2 ? LRF_KNOB("KS2", 2.2f) : 1.f;
    for (int y = 0; y < th; ++y) {
        const int qy = clampi((y0 + y) >> 1, 0, gh - 1);
        const int16_t *A = gd.kA.row(qy), *B = gd.kB.row(qy), *C = gd.kC.row(qy);
        const float unit = kscale * Plane16::kUnit;
        float *a = &m.kA[(size_t) y * tw], *bb = &m.kB[(size_t) y * tw], *cc = &m.kC[(size_t) y * tw];
        for (int x = 0; x < hw; ++x) {
            const int qx = clampi((x0 >> 1) + x, 0, gw - 1);
            a[2 * x] = a[2 * x + 1] = (float) A[qx] * unit * 0.125f;  // the kernel is (1 − d²P/8)⁴ ≈ exp(−d²P/2)
            bb[2 * x] = bb[2 * x + 1] = (float) B[qx] * unit * 0.25f;
            cc[2 * x] = cc[2 * x + 1] = (float) C[qx] * unit * 0.125f;
        }
    }

    const FrameMeta& rm = b.frames[(size_t) ref].m;
    constexpr int BL = 16;
    const float kChroma = LRF_KNOB("KCHR", 0.48f);
    for (int i = 0; i < b.count(); ++i) {
        const Burst::Frame& f = b.frames[(size_t) i];
        const bool isRef = i == ref;
        // frame weight at half resolution: ghost mask × inverse variance
        const float iev = 1.f / f.m.ev;
        float wmax = 0;
        for (int y = 0; y < hh; ++y) {
            const int qy = clampi((y0 >> 1) + y, 0, gh - 1);
            const uint8_t* mk = gd.mask[(size_t) i].row(qy);
            const float* lv = gd.rgb.g.row(qy);
            float* w = &m.wh[(size_t) y * hw];
            for (int x = 0; x < hw; ++x) {
                const int qx = clampi((x0 >> 1) + x, 0, gw - 1);
                float v = mk[qx] * (1.f / 255.f);
                if (!isRef && (f.m.ev != 1.f || f.m.noiseS != rm.noiseS)) {
                    const float l = std::max(lv[qx], 0.f);
                    v *= (rm.noiseS * l + rm.noiseO) / ((f.m.noiseS * l * f.m.ev + f.m.noiseO) * iev * iev);
                }
                w[x] = v;
                wmax = std::max(wmax, v);
            }
        }
        if (!isRef && wmax < 1e-3f) continue;
        const int part = turn++ & 1;
        for (int y = 0; y < th; ++y) {
            const float* w = &m.wh[(size_t) (y >> 1) * hw];
            float* q = &m.wq[(size_t) y * tw];
            for (int x = 0; x < hw; ++x) q[2 * x] = q[2 * x + 1] = w[x];
        }
        // motion of every block of the tile and the patch it needs
        const int nbx = (tw + BL - 1) / BL, nby = (th + BL - 1) / BL;
        std::vector<float> fx((size_t) nbx * nby, 0.f), fy((size_t) nbx * nby, 0.f);
        float mnx = 0, mxx = 0, mny = 0, mxy = 0;
        if (!isRef) {
            const Flow& F = flows[(size_t) i];
            mnx = mny = 1e9f; mxx = mxy = -1e9f;
            for (int by = 0; by < nby; ++by)
                for (int bx = 0; bx < nbx; ++bx) {
                    float u, v;
                    F.at((float) (x0 + bx * BL + BL / 2), (float) (y0 + by * BL + BL / 2), &u, &v);
                    u = clampf(u, F.medianX - 96, F.medianX + 96); v = clampf(v, F.medianY - 96, F.medianY + 96);
                    fx[(size_t) by * nbx + bx] = u; fy[(size_t) by * nbx + bx] = v;
                    mnx = std::min(mnx, u); mxx = std::max(mxx, u); mny = std::min(mny, v); mxy = std::max(mxy, v);
                }
        }
        const int px = (x0 + (int) std::floor(mnx) - 8) & ~1, py = (y0 + (int) std::floor(mny) - 8) & ~1;
        const int pw = ((x0 + tw + (int) std::ceil(mxx) + 9) - px + 1) & ~1, ph = ((y0 + th + (int) std::ceil(mxy) + 9) - py + 1) & ~1;
        loadPatch(b, f, s, c, sh, px, py, pw, ph, m);
        demosaicPatch(c, px, py, pw, ph, m);

        // sample confidence: interpolated greens count less, saturated neighbourhoods almost nothing
        std::memcpy(m.tmp.data(), m.K.data(), sizeof(float) * (size_t) pw * ph);
        const int gpar = ((c.rx ^ 1) + c.ry) & 1;
        const float satW = saturatedWeight(f.m.ev);
        for (int y = 1; y < ph - 1; ++y) {
            const float* k = &m.tmp[(size_t) y * pw];
            float* o = &m.K[(size_t) y * pw];
            const int first = (px + py + y + gpar) & 1;
            const float ce = LRF_KNOB("CEST", 0.55f), c0 = first == 0 ? 1.f : ce, c1 = first == 0 ? ce : 1.f;
            for (int x = 1; x < pw - 1; ++x) {
                const float sat = std::min(1.f, k[x] + k[x - 1] + k[x + 1] + k[x - pw] + k[x + pw]);
                o[x] = (1.f - (1.f - satW) * sat) * ((x & 1) ? c1 : c0);
            }
        }
        // colour differences
        const int cwN = pw / 2, chN = ph / 2;
        borrow(m.cr, (size_t) cwN * chN); borrow(m.cb, (size_t) cwN * chN); borrow(m.cw, (size_t) cwN * chN * 2);
        for (int y = 2; y < chN - 2; ++y) {
            const float *r1 = &m.raw[(size_t) (2 * y + c.ry) * pw + c.rx], *g1 = &m.G[(size_t) (2 * y + c.ry) * pw + c.rx], *k1 = &m.K[(size_t) (2 * y + c.ry) * pw + c.rx];
            const float *r2 = &m.raw[(size_t) (2 * y + c.by) * pw + c.bx], *g2 = &m.G[(size_t) (2 * y + c.by) * pw + c.bx], *k2 = &m.K[(size_t) (2 * y + c.by) * pw + c.bx];
            float *o1 = &m.cr[(size_t) y * cwN], *o2 = &m.cb[(size_t) y * cwN], *w1 = &m.cw[(size_t) y * cwN], *w2 = &m.cw[(size_t) (chN + y) * cwN];
            for (int x = 0; x < cwN; ++x) {
                o1[x] = r1[2 * x] - g1[2 * x]; o2[x] = r2[2 * x] - g2[2 * x];
                w1[x] = k1[2 * x]; w2[x] = k2[2 * x];
            }
        }

        for (int by = 0; by < nby; ++by)
            for (int bx = 0; bx < nbx; ++bx) {
                const float u = fx[(size_t) by * nbx + bx], v = fy[(size_t) by * nbx + bx];
                const int X0 = bx * BL, X1 = std::min(X0 + BL, tw), Y0 = by * BL, Y1 = std::min(Y0 + BL, th);
                const int len = X1 - X0;
                const bool whole = len == BL;   // almost always: then every loop has a length that the compiler knows
                // ---- green
                for (int p = 0; p < phases; ++p) {
                    const float ox = phases == 1 ? 0.f : (p & 1 ? 0.25f : -0.25f), oy = phases == 1 ? 0.f : (p & 2 ? 0.25f : -0.25f);
                    const float tx = u + ox, ty = v + oy;
                    const int nx = (int) std::lround(tx), ny = (int) std::lround(ty);
                    const float ex = nx - tx, ey = ny - ty;
                    for (int y = Y0; y < Y1; ++y) {
                        const float *A = &m.kA[(size_t) y * tw + X0], *B = &m.kB[(size_t) y * tw + X0], *C = &m.kC[(size_t) y * tw + X0];
                        const float* W = &m.wq[(size_t) y * tw + X0];
                        float *N = &m.num[p + 4 * part][(size_t) y * tw + X0], *D = &m.den[p + 4 * part][(size_t) y * tw + X0], *D2 = &m.den2[p][(size_t) y * tw + X0];
                        const size_t base = (size_t) (y0 + y + ny - py) * pw + (size_t) (x0 + X0 + nx - px);
                        // sums of the row in local memory: nothing can overlap them, so they stay in registers through the nine samples
                        alignas(32) float n0[BL], d0[BL], d2[BL];
                        for (int x = 0; x < len; ++x) { n0[x] = N[x]; d0[x] = D[x]; d2[x] = D2[x]; }
                        const auto taps = [&](const auto count) {
                            for (int ky = -1; ky <= 1; ++ky) {
                                const float dy = ey + ky, dyy = dy * dy;
                                for (int kx = -1; kx <= 1; ++kx) {
                                    const float dx = ex + kx, dxx = dx * dx, dxy = dx * dy;
                                    const float* sp = &m.G[base + (ptrdiff_t) ky * pw + kx];
                                    const float* kp = &m.K[base + (ptrdiff_t) ky * pw + kx];
                                    for (int x = 0; x < (int) count; ++x) {
                                        float w = std::max(0.f, 1.f - (A[x] * dxx + B[x] * dxy + C[x] * dyy));
                                        w *= w; w *= w;
                                        w *= W[x] * kp[x];
                                        n0[x] += w * sp[x]; d0[x] += w; d2[x] += w * w;
                                    }
                                }
                            }
                        };
                        if (whole) taps(std::integral_constant<int, BL>()); else taps(len);
                        for (int x = 0; x < len; ++x) { N[x] = n0[x]; D[x] = d0[x]; D2[x] = d2[x]; }
                    }
                }
                // ---- colour differences, on their own lattice (spacing 2 raw px), at raw-pixel output positions
                for (int q = 0; q < 2; ++q) {
                    const int sx = q == 0 ? c.rx : c.bx, sy = q == 0 ? c.ry : c.by;
                    const std::vector<float>& S = q == 0 ? m.cr : m.cb;
                    const size_t wo = q == 0 ? 0 : (size_t) chN * cwN;
                    for (int fyp = 0; fyp < 2; ++fyp)
                        for (int fxp = 0; fxp < 2; ++fxp) {
                            // output pixel (2X + fxp) in units of the lattice whose samples sit at 2k + sx
                            const float lx = 0.5f * (fxp + u - sx), ly = 0.5f * (fyp + v - sy);
                            const int nx = (int) std::lround(lx), ny = (int) std::lround(ly);
                            const float ex = nx - lx, ey = ny - ly;
                            float kw[9];
                            for (int ky = -1; ky <= 1; ++ky)
                                for (int kx = -1; kx <= 1; ++kx) {
                                    const float d2 = (ex + kx) * (ex + kx) + (ey + ky) * (ey + ky);
                                    float w = std::max(0.f, 1.f - d2 / (8.f * kChroma * kChroma));
                                    w *= w; w *= w;
                                    kw[(ky + 1) * 3 + kx + 1] = w;
                                }
                            const int hx0 = X0 / 2, hx1 = X1 / 2;
                            float acc[BL], wac[BL];
                            for (int Y = Y0 / 2; Y < Y1 / 2; ++Y) {
                                const float* W = &m.wh[(size_t) Y * hw];
                                std::fill(acc, acc + BL, 0.f); std::fill(wac, wac + BL, 0.f);
                                const size_t base = (size_t) (((y0 - py) >> 1) + Y + ny) * cwN + (size_t) (((x0 - px) >> 1) + nx);
                                for (int k = 0; k < 9; ++k) {
                                    const float kk = kw[k];
                                    if (kk <= 0) continue;
                                    const float* sp = &S[base + (ptrdiff_t) (k / 3 - 1) * cwN + (k % 3 - 1)];
                                    const float* wp = &m.cw[wo + base + (ptrdiff_t) (k / 3 - 1) * cwN + (k % 3 - 1)];
                                    const float *s0 = sp + hx0, *w0 = wp + hx0;
                                    if (whole) for (int x = 0; x < BL / 2; ++x) { const float w = kk * w0[x]; acc[x] += w * s0[x]; wac[x] += w; }
                                    else for (int x = 0; x < hx1 - hx0; ++x) { const float w = kk * w0[x]; acc[x] += w * s0[x]; wac[x] += w; }
                                }
                                float *N = &m.cn[q + 2 * part][(size_t) (2 * Y + fyp) * tw + fxp], *D = &m.cd[q + 2 * part][(size_t) (2 * Y + fyp) * tw + fxp];
                                for (int x = hx0; x < hx1; ++x) { N[2 * x] += W[x] * acc[x - hx0]; D[2 * x] += W[x] * wac[x - hx0]; }
                            }
                        }
                }
            }
    }

    // ---- the two halves: what is not in both, scaled to the noise that their sum has
    const int S = t->scale, ow = tw * S, oh = th * S;
    t->halves = turn > 1;
    {   // what a red or a blue sample adds of noise once balanced, against a green one, at the usual level of this tile
        double l = 0; int k = 0;
        for (int y = 0; y < hh; y += 8) for (int x = 0; x < hw; x += 8, ++k) l += std::max(0.f, gd.rgb.g.row(clampi((y0 >> 1) + y, 0, gh - 1))[clampi((x0 >> 1) + x, 0, gw - 1)]);
        const float v = rm.noiseS * (float) (l / std::max(k, 1));
        auto of = [&](float g) { return clampf((v * g + rm.noiseO * g * g) / (v + rm.noiseO), 0.5f, 12.f); };
        t->noiseR = of(s.wb[0]); t->noiseB = of(s.wb[3]);
    }
    auto join = [&](std::vector<float>& na, std::vector<float>& da, const std::vector<float>& nb, const std::vector<float>& db, float* diff, int step, int stride) {
        for (int y = 0; y < th; ++y) {
            float* o = diff ? diff + (size_t) y * stride : nullptr;
            for (int x = 0; x < tw; ++x) {
                const size_t i = (size_t) y * tw + x;
                const float a = da[i], b2 = db[i], all = a + b2;
                if (o) o[x * step] = a > 0.12f * all && b2 > 0.12f * all ? (na[i] / a - nb[i] / b2) * std::sqrt(a * b2) / all : 0.f;
                na[i] += nb[i]; da[i] = all;
            }
        }
    };
    if (t->halves) { t->dg.resize(ow, oh); t->d0.resize(tw, th); t->d1.resize(tw, th); }
    for (int p = 0; p < phases; ++p) join(m.num[p], m.den[p], m.num[p + 4], m.den[p + 4], t->halves ? t->dg.row(p >> 1) + (p & 1) : nullptr, S, ow * S);
    for (int q = 0; q < 2; ++q) join(m.cn[q], m.cd[q], m.cn[q + 2], m.cd[q + 2], t->halves ? (q ? t->d1 : t->d0).d.data() : nullptr, 1, tw);

    // ---- normalise
    t->r.resize(ow, oh); t->g.resize(ow, oh); t->b.resize(ow, oh); t->sigma.resize(ow, oh);
    std::vector<float>& c0 = m.cn[0];
    std::vector<float>& c1 = m.cn[1];
    for (size_t i = 0; i < n; ++i) { c0[i] /= std::max(m.cd[0][i], 1e-9f); c1[i] /= std::max(m.cd[1][i], 1e-9f); }
    std::vector<float>& sgn = m.gain;
    sgn.resize((size_t) tw);
    for (int y = 0; y < th; ++y) {
        const int qy = clampi((y0 + y) >> 1, 0, gh - 1);
        sh.row(1, (float) (b.cropY + y0 + y), (float) (b.cropX + x0), 1.f, tw, b.srcW, b.srcH, sgn.data());
        for (int p = 0; p < phases; ++p) {
            const int ph0 = p & 1, ph1 = p >> 1;
            float *G = t->g.row(y * S + ph1), *Z = t->sigma.row(y * S + ph1);
            const float *N = &m.num[p][(size_t) y * tw], *D = &m.den[p][(size_t) y * tw], *D2 = &m.den2[p][(size_t) y * tw];
            (void) qy;
            for (int x = 0; x < tw; ++x) {
                const float id = 1.f / std::max(D[x], 1e-9f);
                const float v = N[x] * id;
                const float gn = sgn[(size_t) x], raw = std::max(v, 0.f) / gn;
                const float var = (rm.noiseS * raw + rm.noiseO) * gn * gn * std::min(1.f, D2[x] * id * id * 1.35f);
                G[S * x + ph0] = v;
                Z[S * x + ph0] = std::sqrt(var);
            }
        }
    }
    if (S == 1) {
        for (size_t i = 0; i < n; ++i) { t->r.d[i] = t->g.d[i] + c0[i]; t->b.d[i] = t->g.d[i] + c1[i]; }
    } else {
        // chroma at the four sub-positions (±¼ px) by linear interpolation of the merged differences
        for (int Y = 0; Y < oh; ++Y) {
            const int y = Y >> 1, yn = clampi(Y & 1 ? y + 1 : y - 1, 0, th - 1);
            const float *a = &c0[(size_t) y * tw], *an = &c0[(size_t) yn * tw], *e = &c1[(size_t) y * tw], *en = &c1[(size_t) yn * tw];
            const float* G = t->g.row(Y);
            float *R = t->r.row(Y), *Bq = t->b.row(Y);
            for (int X = 0; X < ow; ++X) {
                const int x = X >> 1, xn = clampi(X & 1 ? x + 1 : x - 1, 0, tw - 1);
                R[X] = G[X] + 0.5625f * a[x] + 0.1875f * (a[xn] + an[x]) + 0.0625f * an[xn];
                Bq[X] = G[X] + 0.5625f * e[x] + 0.1875f * (e[xn] + en[x]) + 0.0625f * en[xn];
            }
        }
    }
}

}  // namespace lrf
