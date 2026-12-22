// The whole development, from RAW frames to the compressed file.
#include "colorspace.h"
#include "fusion.h"
#include "jpeg.h"
#include "pool.h"

#include <cmath>
#include <cstring>
#include <new>

namespace lrf {

namespace {

constexpr int kGainStep = 4;        // the gain map is 1/4 of the picture

struct Geometry {
    int S, W, H;                    // scale and unrotated scaled size
    int rot, ow, oh, ox, oy;        // output size and crop offset
    bool mirror;
    /** output pixel → scaled sensor pixel */
    void map(int X, int Y, int* sx, int* sy) const {
        const int rx = (mirror ? ow - 1 - X : X) + ox, ry = Y + oy;
        switch (rot) {
            case 90: *sx = ry; *sy = H - 1 - rx; break;
            case 180: *sx = W - 1 - rx; *sy = H - 1 - ry; break;
            case 270: *sx = W - 1 - ry; *sy = rx; break;
            default: *sx = rx; *sy = ry; break;
        }
    }
};

Geometry geometryOf(const Burst& b, const Params& p) {
    Geometry g;
    g.S = p.scale == 2 ? 2 : 1;
    g.W = b.w * g.S; g.H = b.h * g.S;
    g.rot = ((p.rotation % 360) + 360) % 360;
    const bool q = g.rot == 90 || g.rot == 270;
    const int RW = q ? g.H : g.W, RH = q ? g.W : g.H;
    g.ow = p.cropW > 0 ? std::min(p.cropW, RW) : RW;
    g.oh = p.cropH > 0 ? std::min(p.cropH, RH) : RH;
    g.ox = (RW - g.ow) / 2; g.oy = (RH - g.oh) / 2;
    g.mirror = p.mirror;
    return g;
}

struct Finish {
    const Burst& b;
    const Guide& g;
    const ToneMap& tone;
    const Regions& reg;
    const Params& p;
    const LookLut& lut;
    float m[9];
    float clarity;
    bool regions;
};

float lookClarity(const Params& p) {
    switch (p.look) {
        case kNatural: return 0.02f;
        case kAuto: return 0.02f + 0.10f * p.lookMix;
        case kPro: case kReal: return 0.f;
        case kDynamic: return 0.24f;
        case kCustom: return std::max(0.f, 0.22f * p.contrast) + 0.04f;
        case kNeutral: return 0.f;
        default: return 0.12f;
    }
}

struct Scratch {
    std::unique_ptr<TileMerger, void (*)(TileMerger*)> merger = makeMerger();
    std::vector<Plane> planes;
    Tile tile;
    std::vector<float> rgb, line, amount, texture;
    std::vector<int> ix;
    std::vector<float> fx;
};

/** Bilinear rows of a 1/8 plane at the columns of a tile. */
void sampleLow(const Plane& s, float v, const int* ix, const float* fx, int n, float* out) {
    v = clampf(v, 0.f, (float) (s.h - 1));
    const int y0 = (int) v, y1 = std::min(y0 + 1, s.h - 1);
    const float t = v - y0;
    const float *a = s.row(y0), *b = s.row(y1);
    for (int i = 0; i < n; ++i) {
        const int j = ix[i];
        const int k = std::min(j + 1, s.w - 1);
        const float p = a[j] + (b[j] - a[j]) * t, q = a[k] + (b[k] - a[k]) * t;
        out[i] = p + (q - p) * fx[i];
    }
}

void columnsOf(const Tile& t, int lowW, Scratch& sc) {
    const int n = t.w * t.scale;
    sc.ix.resize((size_t) n); sc.fx.resize((size_t) n);
    for (int i = 0; i < n; ++i) {
        const float raw = t.x + (i + 0.5f) / t.scale - 0.5f;
        const float u = clampf((raw + 0.5f) / 8.f - 0.5f, 0.f, (float) (lowW - 1));
        sc.ix[(size_t) i] = (int) u; sc.fx[(size_t) i] = u - (int) u;
    }
}

/** Region-aware noise and sharpness in linear camera RGB. */
void detailPass(Tile& t, const Finish& f, Scratch& sc) {
    const int w = t.w * t.scale, h = t.h * t.scale;
    const float* amount = nullptr;
    if (f.regions) {
        columnsOf(t, f.reg.sky.w, sc);
        sc.amount.resize((size_t) w * h); sc.line.resize((size_t) w * 3);
        for (int y = 0; y < h; ++y) {
            const float v = (t.y + (y + 0.5f) / t.scale) / 8.f - 0.5f;
            float *sky = sc.line.data(), *fol = sky + w, *skin = fol + w;
            sampleLow(f.reg.sky, v, sc.ix.data(), sc.fx.data(), w, sky);
            sampleLow(f.reg.foliage, v, sc.ix.data(), sc.fx.data(), w, fol);
            sampleLow(f.reg.skin, v, sc.ix.data(), sc.fx.data(), w, skin);
            float *a = &sc.amount[(size_t) y * w], *s = t.sigma.row(y);
            for (int x = 0; x < w; ++x) {
                a[x] = (1.f - 0.75f * sky[x]) * (1.f - 0.45f * skin[x]);
                s[x] *= 1.f + 0.45f * sky[x] - 0.12f * fol[x] + 0.15f * skin[x];
            }
        }
        amount = sc.amount.data();
    }
    const float* texture = nullptr;
    if (!f.g.texture.empty()) {
        constexpr float cell = 32.f;
        sc.texture.resize((size_t) w * h); sc.ix.resize((size_t) w); sc.fx.resize((size_t) w);
        for (int x = 0; x < w; ++x) {
            const float u = clampf((t.x + (x + 0.5f) / t.scale) / cell - 0.5f, 0.f, (float) (f.g.texture.w - 1));
            sc.ix[(size_t) x] = (int) u; sc.fx[(size_t) x] = u - (int) u;
        }
        for (int y = 0; y < h; ++y) {
            float* o = &sc.texture[(size_t) y * w];
            sampleLow(f.g.texture, (t.y + (y + 0.5f) / t.scale) / cell - 0.5f, sc.ix.data(), sc.fx.data(), w, o);
        }
        texture = sc.texture.data();
    }
    denoiseTile(t, f.p.denoise, texture, sc.planes);
    deconvolveTile(t, amount, f.p.sharpen, sc.planes);
}

/** Colour, exposure, tone and look. Result: display-encoded RGB in sc.rgb and HDR headroom (stops) in the sigma plane. */
void colourPass(Tile& t, const Finish& f, Scratch& sc) {
    const int w = t.w * t.scale, h = t.h * t.scale, S = t.scale;
    sc.rgb.resize((size_t) w * h * 3); sc.line.resize((size_t) w * 13);
    columnsOf(t, f.tone.a.w, sc);
    float* L = sc.line.data();
    float *A = L, *B = L + w, *C = L + 2 * w, *sky = L + 3 * w, *fol = L + 4 * w, *skin = L + 5 * w, *R = L + 6 * w, *G = L + 7 * w, *U = L + 8 * w, *sat = L + 9 * w, *yl = L + 10 * w, *gn = L + 11 * w, *burnt = L + 12 * w;
    const float* m = f.m;
    const float gl = fastLog2(f.tone.gain), stops = f.tone.hdrStops;
    const float skyColour = f.p.look == kVivid || f.p.look == kDynamic ? 0.06f : f.p.look == kAuto ? 0.06f * f.p.lookMix : 0.f;
    for (int y = 0; y < h; ++y) {
        const float rawY = t.y + (y + 0.5f) / S, v = rawY / 8.f - 0.5f;
        sampleLow(f.tone.a, v, sc.ix.data(), sc.fx.data(), w, A);
        sampleLow(f.tone.b, v, sc.ix.data(), sc.fx.data(), w, B);
        sampleLow(f.tone.base, v, sc.ix.data(), sc.fx.data(), w, C);
        if (f.regions) {
            sampleLow(f.reg.sky, v, sc.ix.data(), sc.fx.data(), w, sky);
            sampleLow(f.reg.foliage, v, sc.ix.data(), sc.fx.data(), w, fol);
            sampleLow(f.reg.skin, v, sc.ix.data(), sc.fx.data(), w, skin);
        } else {
            std::fill(sky, sky + w, 0.f); std::fill(fol, fol + w, 0.f); std::fill(skin, skin + w, 0.f);
        }
        const float *r = t.r.row(y), *g = t.g.row(y), *b = t.b.row(y);
        const int qy = clampi((int) rawY >> 1, 0, f.g.rgb.g.h - 1);
        const uint8_t *c0 = f.g.clipped[0].row(qy), *c1 = f.g.clipped[1].row(qy), *c2 = f.g.clipped[2].row(qy);
        for (int x = 0; x < w; ++x) {
            float cr = r[x], cg = g[x], cb = b[x];
            const int qx = clampi((t.x + x / S) >> 1, 0, f.g.rgb.g.w - 1);
            burnt[x] = c0[qx] | c1[qx] | c2[qx] ? recoverColour(c0[qx] * (1.f / 255.f), c1[qx] * (1.f / 255.f), c2[qx] * (1.f / 255.f), &cr, &cg, &cb) : 0.f;
            R[x] = std::max(0.f, m[0] * cr + m[1] * cg + m[2] * cb);
            G[x] = std::max(0.f, m[3] * cr + m[4] * cg + m[5] * cb);
            U[x] = std::max(0.f, m[6] * cr + m[7] * cg + m[8] * cb);
        }
        for (int x = 0; x < w; ++x) yl[x] = fastLog2(toneNorm(R[x], G[x], U[x]) + 1.f / 4096.f);
        for (int x = 0; x < w; ++x) {
            const float d = yl[x] - C[x];
            const float q = std::max(0.f, 1.f - 0.16f * d * d);
            const float cla = f.clarity * (1.f - 0.9f * sky[x]) * (1.f - 0.8f * skin[x]) * d * q * q;
            gn[x] = A[x] * yl[x] + B[x] + cla;
        }
        float* z = t.sigma.row(y);
        for (int x = 0; x < w; ++x) {
            const float k = fastExp2(gn[x]);
            R[x] *= k; G[x] *= k; U[x] *= k;
            burntToWhite(burnt[x], &R[x], &G[x], &U[x]);
            // how much brighter than its SDR rendering this highlight really was
            const float lum = kP3Lum[0] * R[x] + kP3Lum[1] * G[x] + kP3Lum[2] * U[x];
            const float w1 = clampf((lum - 0.22f) * 2.5f, 0.f, 1.f);
            z[x] = clampf(gl - gn[x], 0.f, stops) * w1 * w1 * 0.85f;
        }
        for (int x = 0; x < w; ++x) sat[x] = 1.f + skyColour * sky[x] - 0.05f * fol[x] - 0.03f * skin[x];
        f.lut.apply(R, G, U, f.regions ? sat : nullptr, &sc.rgb[(size_t) y * w * 3], w);
    }
}

using RowSink = std::function<void(const uint16_t* rgb, int y0, int rows)>;

int run(Burst& b, const SensorMeta& declared, const Params& asked, const std::vector<int>& faces, const RowSink& rows, Plane* gainMap,
        const Progress& progress, const std::function<void(const Preview&)>& preview, NeuralDenoiser* neural, Stats* st) {
    const int n = b.count();
    if (n < 1) return -1;
    if (b.w < 128 || b.h < 128) return -2;
    Params p = asked;
    SensorMeta s = declared;
    Stats local;
    if (!st) st = &local;
    Pool& pool = Pool::get();
    pool.setLimit(p.threads);
    const long long t0 = nowMs();
    auto tell = [&](float v) { return !progress || progress(v); };
    const int nf = (int) faces.size() / 4;

    st->defects = fixDefects(b, s);
    const int ref = pickReference(b, s);
    if (!tell(0.03f)) return -100;
    Zeros zero = findZero(b, declared, ref, nullptr);
    st->black = applyZero(zero, declared, &s);
    std::vector<Flow> flows = alignBurst(b, s, ref);
    const NoiseCheck nc = checkNoise(b, s, flows, ref);
    st->noiseCheck = nc.measured;
    if (nc.shot != 1.f || nc.read != 1.f) {
        for (Burst::Frame& f : b.frames) { f.m.noiseS *= nc.shot; f.m.noiseO *= nc.read; }
        if (nc.shot > 3.f || nc.shot < 0.34f) flows = alignBurst(b, s, ref);  // the search itself weighs differences by noise
    }
    float far = 0;
    for (const Flow& f : flows) far = std::max(far, std::hypot(f.medianX, f.medianY));
    if (far > 6) {   // the hand moved: now that it is known by how much, the zero can be told better
        const Zeros again = findZero(b, declared, ref, &flows);
        for (int i = 0; i < 4; ++i) if (again.e[i] < 1.5 * zero.e[i]) { zero.d[i] = again.d[i]; zero.e[i] = again.e[i]; }
        st->black = applyZero(zero, declared, &s);
    }
    st->flicker = matchExposure(b, s, flows, ref);
    const FrameMeta rm = b.frames[(size_t) ref].m;
    long long t1 = nowMs();
    st->msAlign = (int) (t1 - t0);
    st->frames = n; st->reference = ref;
    float mv = 0;
    for (const Flow& f : flows) mv = std::max(mv, std::hypot(f.medianX, f.medianY));
    st->motionPx = mv;
    if (!tell(0.12f)) return -100;
    if (p.scale != 1) neural = nullptr;  // the network was trained on normal-size merges only
    const Guide g = buildGuide(b, s, flows, ref, p.ghost, st, neural ? 0.60f : 0.90f);
    long long t2 = nowMs();
    st->msGuide = (int) (t2 - t1);
    if (!tell(0.24f)) return -100;

    Plane burnt;
    const Rgb low = lowScene(g, s, p, &burnt);
    const Geometry geo = geometryOf(b, p);
    const Regions reg = findRegions(g, low, rm, geo.rot, faces.data(), nf, st);
    if (p.look == kAuto) {
        // landscape and vegetation ask for colour, people for calm, and with little light strong colour is only stronger noise
        const float noisy = 1000.f * std::sqrt(rm.noiseS * 0.18f + rm.noiseO) / std::sqrt(std::max(1.f, st->mergeWeight));
        p.lookMix = (0.35f + 0.55f * smoothstep(6.f, 40.f, st->skyPct + st->foliagePct)) * (1.f - smoothstep(0.4f, 2.5f, st->skinPct)) * (1.f - 0.6f * smoothstep(5.f, 14.f, noisy));
    }
    st->look = p.look == kAuto ? (p.lookMix > 0.5f ? kVivid : kNatural) : p.look;
    const LookLut lut(p);
    ToneMap tone = solveTone(g, low, burnt, rm, p, lut, faces.data(), nf, st);
    if (p.faceLight > 0 && nf > 0) st->faceStops = lightFaces(low, reg, p.faceLight, &tone);
    st->noiseRaw = 1000.f * std::sqrt(rm.noiseS * 0.18f + rm.noiseO);
    st->noiseMerged = st->noiseRaw / std::sqrt(std::max(1.f, st->mergeWeight));
    for (int i = 0; i < n; ++i) st->used += i == ref || st->mergeWeight > 1.02f ? 1 : 0;
    st->outW = geo.ow; st->outH = geo.oh;
    Finish f{b, g, tone, reg, p, lut, {}, lookClarity(p) + p.clarity, p.regions && p.look != kNeutral && p.look != kPro && p.look != kReal};
    renderMatrix(s, p, f.m);
    st->msAnalyse = (int) (nowMs() - t2);

    if (preview) {
        // quick picture from the 1/8 scene, already with the final exposure, tone and look
        Preview pv;
        const bool q = geo.rot == 90 || geo.rot == 270;
        const int lw = low.g.w, lh = low.g.h;
        pv.w = q ? lh : lw; pv.h = q ? lw : lh;
        pv.rgba.resize((size_t) pv.w * pv.h * 4);
        std::vector<float> rgb((size_t) lw * lh * 3), r((size_t) lw), gg((size_t) lw), bb((size_t) lw);
        for (int y = 0; y < lh; ++y) {
            for (int x = 0; x < lw; ++x) {
                const float yy = fastLog2(toneNorm(low.r.row(y)[x], low.g.row(y)[x], low.b.row(y)[x]) + 1.f / 4096.f);
                const float k = fastExp2(tone.a.row(y)[x] * yy + tone.b.row(y)[x]);
                r[(size_t) x] = low.r.row(y)[x] * k; gg[(size_t) x] = low.g.row(y)[x] * k; bb[(size_t) x] = low.b.row(y)[x] * k;
                burntToWhite(burnt.row(y)[x], &r[(size_t) x], &gg[(size_t) x], &bb[(size_t) x]);
            }
            lut.apply(r.data(), gg.data(), bb.data(), nullptr, &rgb[(size_t) y * lw * 3], lw);
        }
        for (int Y = 0; Y < pv.h; ++Y)
            for (int X = 0; X < pv.w; ++X) {
                int sx, sy;
                const int U = geo.mirror ? pv.w - 1 - X : X;
                switch (geo.rot) { case 90: sx = Y; sy = lh - 1 - U; break; case 180: sx = lw - 1 - U; sy = lh - 1 - Y; break; case 270: sx = lw - 1 - Y; sy = U; break; default: sx = U; sy = Y; }
                const float* c = &rgb[((size_t) sy * lw + sx) * 3];
                uint8_t* o = &pv.rgba[((size_t) Y * pv.w + X) * 4];
                for (int i = 0; i < 3; ++i) o[i] = (uint8_t) (clampf(c[i], 0.f, 1.f) * 255.f + 0.5f);
                o[3] = 255;
            }
        preview(pv);
    }
    if (!tell(0.28f)) return -100;

    // ---- tiles, in bands of output rows
    const int S = geo.S, T = clampi(p.tile & ~1, 64, 1024) * S, apron = 32;
    const int tx = (geo.ow + T - 1) / T, ty = (geo.oh + T - 1) / T;
    const int band = std::max(1, std::min(ty, (pool.limit() * 4 + tx - 1) / tx));
    std::vector<uint16_t> strip((size_t) geo.ow * T * band * 3);
    std::vector<std::unique_ptr<Scratch>> sc;
    for (int i = 0; i < pool.size(); ++i) sc.push_back(std::make_unique<Scratch>());
    if (gainMap) *gainMap = Plane((geo.ow + kGainStep - 1) / kGainStep, (geo.oh + kGainStep - 1) / kGainStep);
    st->peakBytes = b.bytes() + (size_t) (g.rgb.g.d.size() * 4 * 7) + (size_t) (n + 3) * g.clipped[0].d.size() + strip.size() * 2 + sc.size() * (size_t) 16 * (T + 2 * apron * S) * (T + 2 * apron * S) * 4;

    auto place = [&](int j, int row0, Tile* t) {
        const int X0 = (j % tx) * T, Y0 = (row0 + j / tx) * T, X1 = std::min(X0 + T, geo.ow), Y1 = std::min(Y0 + T, geo.oh);
        int ax, ay, bx, by;
        geo.map(X0, Y0, &ax, &ay); geo.map(X1 - 1, Y1 - 1, &bx, &by);
        const int rx0 = (std::min(ax, bx) / S) & ~1, ry0 = (std::min(ay, by) / S) & ~1;
        const int rx1 = (std::max(ax, bx) / S + 2) & ~1, ry1 = (std::max(ay, by) / S + 2) & ~1;
        // motion is constant in 16×16 blocks: anchoring them to the sensor makes the result independent of crop and tiling
        t->x = (rx0 - apron) & ~15; t->y = (ry0 - apron) & ~15;
        t->w = ((rx1 + apron + 15) & ~15) - t->x; t->h = ((ry1 + apron + 15) & ~15) - t->y; t->scale = S;
    };
    auto store = [&](int j, int row0, const Tile& t, const Scratch& q) {
        const int X0 = (j % tx) * T, Y0 = (row0 + j / tx) * T, X1 = std::min(X0 + T, geo.ow), Y1 = std::min(Y0 + T, geo.oh);
        const int w = t.w * S;
        for (int Y = Y0; Y < Y1; ++Y) {
            int sx, sy, sx1, sy1;
            geo.map(X0, Y, &sx, &sy); geo.map(X0 + 1, Y, &sx1, &sy1);
            const ptrdiff_t step = ((ptrdiff_t) (sy1 - sy) * w + (sx1 - sx)) * 3;
            const float* c = &q.rgb[((size_t) (sy - t.y * S) * w + (size_t) (sx - t.x * S)) * 3];
            uint16_t* o = &strip[((size_t) (Y - row0 * T) * geo.ow + X0) * 3];
            for (int X = X0; X < X1; ++X, c += step, o += 3)
                for (int i = 0; i < 3; ++i) o[i] = (uint16_t) (clampf(c[i], 0.f, 1.f) * 65535.f + 0.5f);
        }
        if (gainMap) {
            for (int Y = Y0; Y < Y1; Y += kGainStep)
                for (int X = X0; X < X1; X += kGainStep) {
                    float a = 0;
                    int k = 0;
                    for (int v = 0; v < kGainStep; v += 2)
                        for (int u = 0; u < kGainStep; u += 2) {
                            if (X + u >= X1 || Y + v >= Y1) continue;
                            int sx, sy;
                            geo.map(X + u, Y + v, &sx, &sy);
                            a += t.sigma.row(sy - t.y * S)[sx - t.x * S]; ++k;
                        }
                    gainMap->row(Y / kGainStep)[X / kGainStep] = k ? a / k : 0.f;
                }
        }
    };

    std::atomic<int> done{0};
    std::atomic<bool> cancelled{false};
    std::mutex tellMutex;
    const int total = tx * ty;
    auto tick = [&] {
        const int d = ++done;
        std::unique_lock<std::mutex> l(tellMutex, std::try_to_lock);
        if (l.owns_lock() && !tell(0.28f + 0.70f * d / total)) cancelled = true;
    };
    std::vector<Tile> held;
    std::vector<Plane> light;
    std::vector<float> nin, nsig;
    for (int row = 0; row < ty; row += band) {
        const int nr = std::min(band, ty - row), jobs = nr * tx;
        if (!neural) {
            pool.run(jobs, [&](int j, int id) {
                if (cancelled) return;
                Scratch& q = *sc[(size_t) id];
                place(j, row, &q.tile);
                mergeTile(*q.merger, b, s, flows, g, ref, &q.tile);
                detailPass(q.tile, f, q);
                colourPass(q.tile, f, q);
                store(j, row, q.tile, q);
                tick();
            });
        } else {
            held.resize((size_t) jobs); light.resize((size_t) jobs);
            pool.run(jobs, [&](int j, int id) {
                if (cancelled) return;
                place(j, row, &held[(size_t) j]);
                mergeTile(*sc[(size_t) id]->merger, b, s, flows, g, ref, &held[(size_t) j]);
            });
            const long long nt = nowMs();
            for (int j = 0; j < jobs && !cancelled; ++j) {
                Tile& t = held[(size_t) j];
                const int w = t.w * S, h = t.h * S;
                const size_t k = (size_t) w * h;
                nin.resize(k * 3); nsig.resize(k);
                const float gn = tone.gain;
                pool.ranges(h, 32, [&](int y0, int y1) {
                    for (size_t i = (size_t) y0 * w; i < (size_t) y1 * w; ++i) {
                        nin[3 * i] = t.r.d[i] * gn; nin[3 * i + 1] = t.g.d[i] * gn; nin[3 * i + 2] = t.b.d[i] * gn; nsig[i] = t.sigma.d[i] * gn;
                    }
                });
                Plane& y = light[(size_t) j];
                if (neural->run(nin.data(), nsig.data(), w, h, s.wb[0], s.wb[3])) {
                    const float ig = 1.f / gn;
                    y.resize(w, h);
                    pool.ranges(h, 32, [&](int y0, int y1) {
                        for (size_t i = (size_t) y0 * w; i < (size_t) y1 * w; ++i) y.d[i] = (0.229f * nin[3 * i] + 0.692f * nin[3 * i + 1] + 0.079f * nin[3 * i + 2]) * ig;
                    });
                } else {
                    y.resize(0, 0);  // the network failed on this tile: classic processing, never a broken picture
                }
            }
            st->msNeural += (int) (nowMs() - nt);
            st->neural = true;
            pool.run(jobs, [&](int j, int id) {
                if (cancelled) return;
                Scratch& q = *sc[(size_t) id];
                Tile& t = held[(size_t) j];
                // The network decides the light (texture and noise); colour comes from the classic stage, which is more
                // reliable where the signal is almost gone. That way it cannot paint a hue that the sensor did not see.
                detailPass(t, f, q);
                const Plane& y = light[(size_t) j];
                if (!y.empty())
                    for (size_t i = 0; i < (size_t) y.w * y.h; ++i) {
                        const float dy = y.d[i] - (0.229f * t.r.d[i] + 0.692f * t.g.d[i] + 0.079f * t.b.d[i]);
                        t.r.d[i] += dy; t.g.d[i] += dy; t.b.d[i] += dy;
                    }
                colourPass(held[(size_t) j], f, q);
                store(j, row, held[(size_t) j], q);
                tick();
            });
        }
        if (cancelled) return -100;
        const int y0 = row * T;
        rows(strip.data(), y0, std::min(nr * T, geo.oh - y0));
    }
    st->msTiles = (int) (nowMs() - t2) - st->msAnalyse;
    st->msTotal = (int) (nowMs() - t0);
    pool.setLimit(0);
    return 0;
}

}  // namespace

void outputSize(const Burst& b, const Params& p, int* w, int* h) {
    const Geometry g = geometryOf(b, p);
    *w = g.ow; *h = g.oh;
}

int develop(Burst& b, const SensorMeta& s, const Params& p, const std::vector<int>& faces, const FileMeta& file, const Sink& sink,
            const Progress& progress, const std::function<void(const Preview&)>& preview, NeuralDenoiser* neural, Stats* st, const PhonePicture* phone, BlendStats* blend) {
    Stats local;
    if (!st) st = &local;
    const long long t0 = nowMs();
    const Geometry g = geometryOf(b, p);
    JpegWriter jpg(g.ow, g.oh, 3, p.jpegQuality, p.chroma444);
    Plane gain;
    // to be fused with the phone's photo the whole picture is needed at once
    std::vector<uint16_t> whole;
    if (phone) whole.resize((size_t) g.ow * g.oh * 3);
    const int r = run(b, s, p, faces, [&](const uint16_t* rgb, int y0, int rows) {
                          if (phone) std::memcpy(whole.data() + (size_t) y0 * g.ow * 3, rgb, sizeof(uint16_t) * (size_t) rows * g.ow * 3);
                          else jpg.encodeRows(rgb, (size_t) g.ow * 3, y0, rows);
                      },
                      p.ultraHdr ? &gain : nullptr, progress, preview, neural, st);
    if (r != 0) { Pool::get().setLimit(0); return r; }
    if (phone) {
        b.frames.resize(1);   // the raw frames are not needed any more, and their memory is; the first one stays for the "before"
        try {
            const BlendStats q = blendWithPhone(whole.data(), g.ow, g.oh, *phone, {st->noiseMerged, p.exposureGain * st->aeGain});
            if (blend) *blend = q;
        } catch (const std::bad_alloc&) {}   // ours is complete: it goes out as it is
        const int step = jpg.mcuHeight() * 16;
        for (int y = 0; y < g.oh; y += step) jpg.encodeRows(whole.data() + (size_t) y * g.ow * 3, (size_t) g.ow * 3, y, std::min(step, g.oh - y));
        std::vector<uint16_t>().swap(whole);
    }
    // ---- Ultra HDR: only when the scene really had highlights above SDR white
    std::unique_ptr<JpegWriter> gj;
    GainMapMeta gm;
    if (p.ultraHdr && !gain.empty()) {
        float mx = 0;
        for (float v : gain.d) mx = std::max(mx, v);
        if (mx > 0.25f) {
            gm.maxStops = mx;
            std::vector<uint16_t> q(gain.d.size());
            for (size_t i = 0; i < q.size(); ++i) q[i] = (uint16_t) (clampf(gain.d[i] / mx, 0.f, 1.f) * 65535.f);
            gj = std::make_unique<JpegWriter>(gain.w, gain.h, 1, 92, true);
            gj->encodeRows(q.data(), (size_t) gain.w, 0, gain.h);
        }
        st->hdrBoostStops = gj ? mx : 0.f;
    } else {
        st->hdrBoostStops = 0.f;
    }
    JpegMeta meta;
    meta.exif = file.exif;
    meta.xmpExtra = file.xmp;
    const std::vector<uint8_t> out = assembleJpeg(jpg, meta, gj.get(), gm);
    st->msTotal = (int) (nowMs() - t0);
    if (!sink(out.data(), out.size())) return -20;
    if (progress) progress(1.f);
    return 0;
}

int developToRgb(Burst& b, const SensorMeta& s, const Params& p, const std::vector<int>& faces, std::vector<uint8_t>* rgb, Stats* st, NeuralDenoiser* neural) {
    const Geometry g = geometryOf(b, p);
    rgb->resize((size_t) g.ow * g.oh * 3);
    return run(b, s, p, faces, [&](const uint16_t* px, int y0, int rows) {
        uint8_t* o = rgb->data() + (size_t) y0 * g.ow * 3;
        for (size_t i = 0; i < (size_t) rows * g.ow * 3; ++i) o[i] = (uint8_t) ((px[i] + 128) / 257);
    }, nullptr, nullptr, nullptr, neural, st);
}

}  // namespace lrf
