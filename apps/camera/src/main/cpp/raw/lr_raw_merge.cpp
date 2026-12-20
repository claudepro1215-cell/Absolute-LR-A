// Burst alignment and robust merge in the Bayer domain.
//
// Alignment: hierarchical tile matching on a half-resolution grey image (one value per 2×2 CFA quad),
// coarse to fine over four levels, with candidate offsets inherited from the parent tile and its
// neighbours. Offsets are whole quads, so the Bayer phase is never broken.
//
// Merge: overlapping 32×32 tiles (stride 16) blended with a raised-cosine window. For every quad,
// an alternate frame is weighted by how far its local difference to the reference is from what the
// sensor noise model predicts: static areas average fully, moving areas fall back to the reference
// (no ghosts).
#include "lr_raw.h"
#include "parallel.h"

#include <cmath>
#include <cstring>

namespace lr {

namespace {

struct Off { int dx = 0, dy = 0; };

constexpr int kTile0 = 16;  // finest alignment tile (half-res px) == 32 raw px merge tile
constexpr int kStride0 = 8;

Plane down2(const Plane& s) {
    Plane d(std::max(1, s.w / 2), std::max(1, s.h / 2));
    parallelFor(d.h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            const float* a = s.row(std::min(2 * y, s.h - 1));
            const float* b = s.row(std::min(2 * y + 1, s.h - 1));
            float* o = d.row(y);
            for (int x = 0; x < d.w; ++x) {
                const int x0 = std::min(2 * x, s.w - 1), x1 = std::min(2 * x + 1, s.w - 1);
                o[x] = 0.25f * (a[x0] + a[x1] + b[x0] + b[x1]);
            }
        }
    });
    return d;
}

float tileCost(const Plane& r, const Plane& a, int x0, int y0, int T, int dx, int dy, float limit) {
    float s = 0;
    const bool inside = x0 + dx >= 0 && y0 + dy >= 0 && x0 + dx + T <= a.w && y0 + dy + T <= a.h &&
                        x0 + T <= r.w && y0 + T <= r.h;
    if (inside) {
        for (int y = 0; y < T; ++y) {
            const float* pr = r.row(y0 + y) + x0;
            const float* pa = a.row(y0 + y + dy) + x0 + dx;
            for (int x = 0; x < T; ++x) s += std::fabs(pr[x] - pa[x]);
            if (s > limit) return s;
        }
        return s;
    }
    for (int y = 0; y < T; ++y) {
        const int ry = std::min(y0 + y, r.h - 1), ay = std::min(std::max(y0 + y + dy, 0), a.h - 1);
        for (int x = 0; x < T; ++x) {
            const int rx = std::min(x0 + x, r.w - 1), ax = std::min(std::max(x0 + x + dx, 0), a.w - 1);
            s += std::fabs(r.at(rx, ry) - a.at(ax, ay));
        }
        if (s > limit) return s;
    }
    return s;
}

struct Grid {
    int nx = 0, ny = 0, T = 0, stride = 0;
    std::vector<Off> off;
    int originX(int tx, int w) const { return std::min(tx * stride, std::max(0, w - T)); }
    int originY(int ty, int h) const { return std::min(ty * stride, std::max(0, h - T)); }
};

Grid makeGrid(int w, int h, int T) {
    Grid g;
    g.T = std::min(T, std::min(w, h));
    g.stride = std::max(1, g.T / 2);
    g.nx = std::max(1, (w - g.T + g.stride - 1) / g.stride + 1);
    g.ny = std::max(1, (h - g.T + g.stride - 1) / g.stride + 1);
    g.off.assign((size_t) g.nx * g.ny, Off());
    return g;
}

/** Hierarchical alignment of alt to ref. Returns the finest grid (half-res units). */
Grid align(const std::vector<Plane>& refPyr, const std::vector<Plane>& altPyr, const int* factor) {
    const int levels = (int) refPyr.size();
    static const int radius[4] = {1, 2, 4, 4};
    Grid parent;
    for (int k = levels - 1; k >= 0; --k) {
        const Plane& R = refPyr[k];
        const Plane& A = altPyr[k];
        Grid g = makeGrid(R.w, R.h, k == 0 ? kTile0 : 8);
        const int f = k + 1 < levels ? factor[k + 1] / factor[k] : 1;
        parallelFor(g.ny, [&](int ty0, int ty1) {
            for (int ty = ty0; ty < ty1; ++ty) {
                for (int tx = 0; tx < g.nx; ++tx) {
                    const int x0 = g.originX(tx, R.w), y0 = g.originY(ty, R.h);
                    Off cand[5];
                    int nc = 0;
                    if (k == levels - 1) {
                        cand[nc++] = Off();
                    } else {
                        const float cx = (x0 + g.T * 0.5f) / f, cy = (y0 + g.T * 0.5f) / f;
                        const int px = std::min(std::max((int) std::lround((cx - parent.T * 0.5f) / parent.stride), 0), parent.nx - 1);
                        const int py = std::min(std::max((int) std::lround((cy - parent.T * 0.5f) / parent.stride), 0), parent.ny - 1);
                        const int sx = (cx - parent.T * 0.5f) / parent.stride > px ? 1 : -1;
                        const int sy = (cy - parent.T * 0.5f) / parent.stride > py ? 1 : -1;
                        const int qx = std::min(std::max(px + sx, 0), parent.nx - 1);
                        const int qy = std::min(std::max(py + sy, 0), parent.ny - 1);
                        const Off o0 = parent.off[(size_t) py * parent.nx + px];
                        const Off o1 = parent.off[(size_t) py * parent.nx + qx];
                        const Off o2 = parent.off[(size_t) qy * parent.nx + px];
                        cand[nc++] = {o0.dx * f, o0.dy * f};
                        cand[nc++] = {o1.dx * f, o1.dy * f};
                        cand[nc++] = {o2.dx * f, o2.dy * f};
                    }
                    Off best = cand[0];
                    float bestCost = 1e30f;
                    for (int c = 0; c < nc; ++c) {
                        const float cost = tileCost(R, A, x0, y0, g.T, cand[c].dx, cand[c].dy, bestCost);
                        if (cost < bestCost) { bestCost = cost; best = cand[c]; }
                    }
                    const int r = radius[std::min(k, 3)];
                    const Off center = best;
                    for (int dy = -r; dy <= r; ++dy) {
                        for (int dx = -r; dx <= r; ++dx) {
                            if (dx == 0 && dy == 0) continue;
                            const float cost = tileCost(R, A, x0, y0, g.T, center.dx + dx, center.dy + dy, bestCost);
                            if (cost < bestCost) { bestCost = cost; best = {center.dx + dx, center.dy + dy}; }
                        }
                    }
                    g.off[(size_t) ty * g.nx + tx] = best;
                }
            }
        }, 1);
        parent = std::move(g);
    }
    return parent;
}

float sharpness(const Plane& p) {
    double s = 0;
    for (int y = 1; y < p.h; ++y) {
        const float* a = p.row(y);
        const float* b = p.row(y - 1);
        for (int x = 1; x < p.w; ++x) s += std::fabs(a[x] - a[x - 1]) + std::fabs(a[x] - b[x]);
    }
    return (float) s;
}

}  // namespace

RawBurst::RawBurst(int srcW, int srcH, int cropX, int cropY, int w, int h, int maxFrames)
    : srcW_(srcW), srcH_(srcH), cropX_(cropX & ~1), cropY_(cropY & ~1), w_(w & ~1), h_(h & ~1), maxFrames_(maxFrames) {
    frames_.reserve((size_t) maxFrames);
}

int RawBurst::add(const uint16_t* data, int rowStrideBytes, size_t capacityBytes) {
    if ((int) frames_.size() >= maxFrames_) return -1;
    if (!data || rowStrideBytes < srcW_ * 2) return -2;
    const size_t need = (size_t) (cropY_ + h_ - 1) * rowStrideBytes + (size_t) (cropX_ + w_) * 2;
    if (need > capacityBytes || cropX_ + w_ > srcW_ || cropY_ + h_ > srcH_) return -3;
    std::vector<uint16_t> f((size_t) w_ * h_);
    const uint8_t* base = reinterpret_cast<const uint8_t*>(data);
    for (int y = 0; y < h_; ++y) {
        std::memcpy(f.data() + (size_t) y * w_, base + (size_t) (cropY_ + y) * rowStrideBytes + (size_t) cropX_ * 2, (size_t) w_ * 2);
    }
    frames_.push_back(std::move(f));
    return (int) frames_.size();
}

void RawBurst::outputSize(const ProcessParams& p, int* ow, int* oh) const {
    const bool rot = p.rotation == 90 || p.rotation == 270;
    int W = rot ? h_ : w_, H = rot ? w_ : h_;
    if (p.cropW > 0 && p.cropH > 0) { W = std::min(W, p.cropW); H = std::min(H, p.cropH); }
    *ow = W;
    *oh = H;
}

Plane RawBurst::merge(const RawMeta& meta, float strength, Plane* weightSum, Stats* stats) {
    const int n = (int) frames_.size();
    const int w = w_, h = h_, gw = w / 2, gh = h / 2;
    float inv[4], blk[4];
    for (int i = 0; i < 4; ++i) {
        blk[i] = meta.black[i];
        inv[i] = 1.0f / std::max(1.0f, meta.white - meta.black[i]);
    }
    auto norm = [&](const std::vector<uint16_t>& f, int x, int y) {
        const int pos = ((y & 1) << 1) | (x & 1);
        return ((float) f[(size_t) y * w + x] - blk[pos]) * inv[pos];
    };

    // Half-res grey per frame (CFA quad average).
    std::vector<Plane> grey((size_t) n);
    for (int i = 0; i < n; ++i) {
        Plane g(gw, gh);
        const auto& f = frames_[(size_t) i];
        parallelFor(gh, [&](int y0, int y1) {
            for (int y = y0; y < y1; ++y) {
                float* o = g.row(y);
                const uint16_t* r0 = f.data() + (size_t) (2 * y) * w;
                const uint16_t* r1 = r0 + w;
                for (int x = 0; x < gw; ++x) {
                    o[x] = 0.25f * (((float) r0[2 * x] - blk[0]) * inv[0] + ((float) r0[2 * x + 1] - blk[1]) * inv[1] +
                                    ((float) r1[2 * x] - blk[2]) * inv[2] + ((float) r1[2 * x + 1] - blk[3]) * inv[3]);
                }
            }
        });
        grey[(size_t) i] = std::move(g);
    }

    // Reference: sharpest of the first three (least motion blur / shake).
    int ref = 0;
    if (n > 1) {
        float best = -1;
        for (int i = 0; i < std::min(n, 3); ++i) {
            const float s = sharpness(down2(grey[(size_t) i]));
            if (s > best) { best = s; ref = i; }
        }
    }
    if (ref != 0) {
        std::swap(frames_[0], frames_[(size_t) ref]);
        std::swap(grey[0], grey[(size_t) ref]);
    }
    if (stats) {
        stats->frames = n;
        stats->noiseSigma = std::sqrt(std::max(0.f, meta.noiseS * 0.18f + meta.noiseO)) * 1000.f;
    }

    Plane out(w, h);
    *weightSum = Plane(gw, gh);
    if (n == 1) {
        const auto& f = frames_[0];
        parallelFor(h, [&](int y0, int y1) {
            for (int y = y0; y < y1; ++y)
                for (int x = 0; x < w; ++x) out.d[(size_t) y * w + x] = norm(f, x, y);
        });
        std::fill(weightSum->d.begin(), weightSum->d.end(), 1.f);
        frames_.clear();
        frames_.shrink_to_fit();
        if (stats) stats->meanMergeWeight = 0;
        return out;
    }

    // ---- alignment
    long long t0 = nowMs();
    static const int factor[4] = {1, 2, 4, 16};
    auto pyramid = [](const Plane& g0) {
        std::vector<Plane> p;
        p.push_back(g0);
        p.push_back(down2(p[0]));
        p.push_back(down2(p[1]));
        p.push_back(down2(down2(p[2])));
        return p;
    };
    const std::vector<Plane> refPyr = pyramid(grey[0]);
    std::vector<Grid> grids((size_t) n);
    for (int i = 1; i < n; ++i) grids[(size_t) i] = align(refPyr, pyramid(grey[(size_t) i]), factor);
    if (stats) stats->msAlign = (int) (nowMs() - t0);
    t0 = nowMs();

    // ---- merge
    const Grid& G = grids[1];  // all grids share the same layout
    const int T = 2 * G.T;  // raw tile (stride T/2)
    std::vector<float> win((size_t) T);
    for (int i = 0; i < T; ++i) win[(size_t) i] = 0.5f - 0.5f * std::cos(2.f * (float) M_PI * (i + 0.5f) / T);

    Plane wacc(w, h);
    Plane wsAcc(gw, gh), wsWin(gw, gh);
    const float k = 4.f * strength * strength;
    double weightTotal = 0;
    long long weightCount = 0;
    std::vector<double> rowWeight((size_t) G.ny, 0.0);
    std::vector<long long> rowCount((size_t) G.ny, 0);

    for (int parity = 0; parity < 2; ++parity) {
        // Tile rows of equal parity never overlap: safe to accumulate in parallel.
        const int rows = (G.ny - parity + 1) / 2;
        parallelFor(rows, [&](int r0, int r1) {
            const int HT = T / 2;  // half-res tile size
            std::vector<float> num((size_t) T * T), den((size_t) HT * HT), diff((size_t) (HT + 2) * (HT + 2)), tmp((size_t) (HT + 2) * (HT + 2));
            for (int rr = r0; rr < r1; ++rr) {
                const int ty = rr * 2 + parity;
                for (int tx = 0; tx < G.nx; ++tx) {
                    const int gx0 = G.originX(tx, gw), gy0 = G.originY(ty, gh);
                    const int X0 = gx0 * 2, Y0 = gy0 * 2;
                    const Plane& R = grey[0];
                    const auto& fr = frames_[0];
                    for (int y = 0; y < T; ++y)
                        for (int x = 0; x < T; ++x) num[(size_t) y * T + x] = norm(fr, std::min(X0 + x, w - 1), std::min(Y0 + y, h - 1));
                    std::fill(den.begin(), den.end(), 1.f);
                    double tileW = 0;
                    for (int i = 1; i < n; ++i) {
                        const Off o = grids[(size_t) i].off[(size_t) ty * G.nx + tx];
                        const Plane& A = grey[(size_t) i];
                        // local difference over the tile + 1 px border, then 3×3 box
                        for (int y = -1; y <= HT; ++y) {
                            const int ry = std::min(std::max(gy0 + y, 0), gh - 1);
                            const int ay = std::min(std::max(gy0 + y + o.dy, 0), gh - 1);
                            for (int x = -1; x <= HT; ++x) {
                                const int rx = std::min(std::max(gx0 + x, 0), gw - 1);
                                const int ax = std::min(std::max(gx0 + x + o.dx, 0), gw - 1);
                                diff[(size_t) (y + 1) * (HT + 2) + x + 1] = R.at(rx, ry) - A.at(ax, ay);
                            }
                        }
                        for (int y = 0; y < HT + 2; ++y)
                            for (int x = 1; x <= HT; ++x) {
                                const float* d = &diff[(size_t) y * (HT + 2) + x];
                                tmp[(size_t) y * (HT + 2) + x] = d[-1] + d[0] + d[1];
                            }
                        const auto& fa = frames_[(size_t) i];
                        for (int y = 0; y < HT; ++y) {
                            for (int x = 0; x < HT; ++x) {
                                const float* t = &tmp[(size_t) (y + 1) * (HT + 2) + x + 1];
                                const float D = (t[-(HT + 2)] + t[0] + t[HT + 2]) * (1.f / 9.f);
                                const float lvl = std::max(R.at(std::min(gx0 + x, gw - 1), std::min(gy0 + y, gh - 1)), 0.f);
                                const float var = std::max(meta.noiseS * lvl + meta.noiseO, 1e-9f);
                                const float varD = var * (2.f / 36.f);
                                float wgt = 1.f / (1.f + D * D / (k * varD));
                                // quads outside the alternate frame contribute nothing
                                const int ax = 2 * (gx0 + x + o.dx), ay = 2 * (gy0 + y + o.dy);
                                if (ax < 0 || ay < 0 || ax + 1 >= w || ay + 1 >= h) wgt = 0;
                                if (wgt < 1e-3f) continue;
                                den[(size_t) y * HT + x] += wgt;
                                tileW += wgt;
                                for (int py = 0; py < 2; ++py)
                                    for (int px = 0; px < 2; ++px)
                                        num[(size_t) (2 * y + py) * T + 2 * x + px] += wgt * norm(fa, ax + px, ay + py);
                            }
                        }
                    }
                    rowWeight[(size_t) ty] += tileW;
                    rowCount[(size_t) ty] += (long long) HT * HT * (n - 1);
                    for (int y = 0; y < T; ++y) {
                        const int Y = Y0 + y;
                        if (Y >= h) break;
                        float* o = out.row(Y);
                        float* wa = wacc.row(Y);
                        for (int x = 0; x < T; ++x) {
                            const int X = X0 + x;
                            if (X >= w) break;
                            const float ww = win[(size_t) y] * win[(size_t) x];
                            o[X] += ww * num[(size_t) y * T + x] / den[(size_t) (y >> 1) * HT + (x >> 1)];
                            wa[X] += ww;
                        }
                    }
                    for (int y = 0; y < HT && gy0 + y < gh; ++y)
                        for (int x = 0; x < HT && gx0 + x < gw; ++x) {
                            const float ww = win[(size_t) (2 * y)] * win[(size_t) (2 * x)];
                            wsAcc.row(gy0 + y)[gx0 + x] += ww * den[(size_t) y * HT + x];
                            wsWin.row(gy0 + y)[gx0 + x] += ww;
                        }
                }
            }
        }, 1);
    }
    for (int y = 0; y < G.ny; ++y) { weightTotal += rowWeight[(size_t) y]; weightCount += rowCount[(size_t) y]; }

    parallelFor(h, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            float* o = out.row(y);
            const float* wa = wacc.row(y);
            for (int x = 0; x < w; ++x) o[x] = wa[x] > 1e-6f ? o[x] / wa[x] : 0.f;
        }
    });
    for (size_t i = 0; i < weightSum->d.size(); ++i)
        weightSum->d[i] = wsWin.d[i] > 1e-6f ? wsAcc.d[i] / wsWin.d[i] : 1.f;

    if (stats) {
        stats->meanMergeWeight = weightCount ? (float) (weightTotal / (double) weightCount) : 0.f;
        stats->msMerge = (int) (nowMs() - t0);
    }
    frames_.clear();
    frames_.shrink_to_fit();
    return out;
}

int RawBurst::process(const RawMeta& meta, const ProcessParams& p, uint8_t* out, int outStrideBytes, Stats* stats) {
    if (frames_.empty()) return -1;
    Stats local;
    Stats* st = stats ? stats : &local;
    Plane ws;
    Plane bayer = merge(meta, p.mergeStrength, &ws, st);
    const float tShift = p.look.look == kCustom ? p.look.temperature : 0.f;
    const float gShift = p.look.look == kCustom ? p.look.tint : 0.f;
    Plane highlights = applyShadingAndWb(bayer, meta, cropX_, cropY_, srcW_, srcH_, tShift, gShift);
    long long t0 = nowMs();
    Rgb img = demosaic(bayer, meta.cfa);
    bayer = Plane();
    st->msDemosaic = (int) (nowMs() - t0);
    t0 = nowMs();
    denoise(img, ws, meta, p.denoise);
    toLinearP3(img, meta, highlights);
    highlights = Plane();
    toneMap(img, p.exposureGain, p.hdrStrength, p.keyTarget, p.evComp, st);
    // residual luma noise after merge, at mid grey, in display units: drives sharpening coring
    float meanWs = 0;
    for (float v : ws.d) meanWs += v;
    meanWs = ws.d.empty() ? 1.f : meanWs / (float) ws.d.size();
    const float noiseHint = std::sqrt(std::max(0.f, meta.noiseS * 0.18f + meta.noiseO) / std::max(1.f, meanWs)) * p.exposureGain * st->aeGain;
    applyLook(img, p.look, p.sharpen, noiseHint);
    int ow, oh;
    outputSize(p, &ow, &oh);
    writeOutput(img, p.rotation, ow, oh, out, outStrideBytes);
    st->msFinish = (int) (nowMs() - t0);
    return 0;
}

}  // namespace lr
