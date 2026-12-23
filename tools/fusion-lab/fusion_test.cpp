// Self-contained regression tests of LR Fusion 2 (no input files). Run by CI with ASan + UBSan.
//
// The scene is an analytic function, so the truth is known at any position and scale: every check
// compares the developed picture with what the sensor was really looking at.
#include "../../apps/camera/src/main/cpp/fusion/fusion.h"
#include "../../apps/camera/src/main/cpp/fusion/colorspace.h"
#include "../../apps/camera/src/main/cpp/fusion/pool.h"

#include <array>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <random>
#include <unistd.h>

using namespace lrf;

namespace {

int gFails = 0, gCount = 0;
void check(bool ok, const char* name, const char* fmt, double a, double b = 0, double c = 0) {
    char msg[200];
    std::snprintf(msg, sizeof msg, fmt, a, b, c);
    std::printf("%s %-34s %s\n", ok ? "OK  " : "FAIL", name, msg);
    std::fflush(stdout);
    ++gCount; gFails += ok ? 0 : 1;
}

// ------------------------------------------------------------------ scene

float hash(int x, int y, int k) {
    uint32_t h = (uint32_t) x * 374761393u + (uint32_t) y * 668265263u + (uint32_t) k * 2246822519u;
    h = (h ^ (h >> 13)) * 1274126177u;
    return (float) ((h ^ (h >> 16)) & 0xffffff) / 16777215.f;
}
float vnoise(float x, float y, int k) {
    const int ix = (int) std::floor(x), iy = (int) std::floor(y);
    float fx = x - ix, fy = y - iy;
    fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
    const float a = hash(ix, iy, k), b = hash(ix + 1, iy, k), c = hash(ix, iy + 1, k), d = hash(ix + 1, iy + 1, k);
    return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
}

struct Scene {
    float level = 0.45f, highlight = 0.f;   // highlight: radiance of a bright window (0 = none)
    float ballX = -1, ballY = -1;           // moving object
    bool stars = false;                     // points of light on a dark sky
    int blown = 0;                          // a house in full sun under a sky no exposure can hold (2: walls with one burnt colour)
    /** Linear white-balanced RGB at a raw-pixel position. */
    void at(float x, float y, float* rgb) const {
        if (stars) {
            rgb[0] = rgb[1] = rgb[2] = 0.01f;
            const int cx = (int) std::floor(x / 24.f), cy = (int) std::floor(y / 24.f);
            const float dx = x - 24.f * ((float) cx + 0.2f + 0.6f * hash(cx, cy, 21)), dy = y - 24.f * ((float) cy + 0.2f + 0.6f * hash(cx, cy, 22));
            const float r2 = dx * dx + dy * dy, a = 1.5f * hash(cx, cy, 23);
            if (r2 < 1.f) for (int k = 0; k < 3; ++k) rgb[k] += a * (k == 0 ? 0.8f : 1.f);
            return;
        }
        if (blown) {
            auto in = [&](float x0, float y0, float x1, float y1) { return x >= x0 && x < x1 && y >= y0 && y < y1; };
            const float* c;
            static const float sky[3] = {17.f, 10.f, 15.f}, roof[3] = {3.8f, 1.6f, 1.9f}, wall[3] = {2.4f, 2.5f, 2.6f}, door[3] = {2.6f, 1.2f, 3.4f},
                               window[3] = {.05f, .03f, .03f}, post[3] = {.55f, .5f, .7f};
            c = in(150, 200, 230, 290) || in(400, 200, 480, 290) ? window : in(280, 210, 340, 340) ? door : in(430, 60, 480, 130) ? post
                : in(120, 170, 640, 340) ? wall : in(90, 110, 640, 170) ? roof : in(90, 340, 640, 448) ? door : sky;
            static const float roof2[3] = {1.8f, .64f, .64f}, wall2[3] = {1.f, 2.2f, 2.9f}, door2[3] = {3.8f, .37f, 2.6f}, lawn2[3] = {1.f, 1.4f, .7f};
            if (blown == 2) c = c == roof ? roof2 : c == wall ? wall2 : c == door ? (y >= 340 ? lawn2 : door2) : c;
            rgb[0] = c[0]; rgb[1] = c[1]; rgb[2] = c[2];
            return;
        }
        // foliage-like texture, fine cloth, slanted board, smooth wall
        const float t = 0.5f * vnoise(x / 9, y / 9, 1) + 0.3f * vnoise(x / 3.4f, y / 3.4f, 2) + 0.2f * vnoise(x / 1.7f, y / 1.7f, 3);
        float r = 0.35f + 0.5f * t, g = 0.45f + 0.55f * t, b = 0.25f + 0.35f * t;
        if (y > 260) {  // smooth wall with a slow gradient
            r = 0.55f + 0.1f * x / 640; g = 0.52f; b = 0.5f - 0.08f * x / 640;
        }
        const float u = x * 0.985f + y * 0.174f;
        if (x > 300 && x < 470 && y > 60 && y < 220) {  // printed board: bars from coarse to fine
            const float period = x < 380 ? 11.f : 5.2f;
            const float s = 0.5f + 0.5f * std::sin(2 * 3.14159265f * u / period);
            r = g = b = 0.12f + 0.78f * smoothstep(0.35f, 0.65f, s);
        }
        const float dx = x - 545, dy = y - 140;
        if (dx * dx + dy * dy < 55 * 55) { r = 0.85f; g = 0.12f + 0.1f * t; b = 0.08f; }
        const float ex = x - 545, ey = y - 330;
        if (ex * ex + ey * ey < 45 * 45) { r = 0.1f; g = 0.22f; b = 0.75f; }
        r *= level; g *= level; b *= level;
        if (highlight > 0 && x > 60 && x < 180 && y > 280 && y < 400) {
            const float s = 0.8f + 0.2f * std::sin(u / 4.f);
            r = highlight * s; g = highlight * s * 0.95f; b = highlight * s * 0.85f;
        }
        if (ballX >= 0) {
            const float bx = x - ballX, by = y - ballY;
            if (bx * bx + by * by < 24 * 24) { r = 0.9f * level; g = 0.8f * level; b = 0.1f * level; }
        }
        rgb[0] = r; rgb[1] = g; rgb[2] = b;
    }
};

struct Shot {
    float dx = 0, dy = 0, rot = 0, ev = 1, wob = 0;   // wob: rolling-shutter bend, px (rows are read while the hand moves)
    /** frame position → scene position */
    void scene(float x, float y, float* u, float* v) const {
        const float X = x - 320.f, Y = y - 224.f, b = std::sin(y / 95.f + dx) - std::sin(dx + 2.4f);
        *u = X * std::cos(rot) - Y * std::sin(rot) + 320.f + dx + wob * b;
        *v = X * std::sin(rot) + Y * std::cos(rot) + 224.f + dy + 0.5f * wob * b;
    }
};
constexpr int W = 640, H = 448;
constexpr float kWb[3] = {2.0f, 1.0f, 1.6f};
constexpr float kNs = 3e-4f, kNo = 2e-6f;
constexpr float kPsf[5] = {0.0670f, 0.2415f, 0.3830f, 0.2415f, 0.0670f};

/** Raw pixel = area average of the scene through one colour filter, shot + read noise, quantised to 10 bits. */
std::vector<uint16_t> expose(const Scene& sc, const Shot& s, int cfa, int seed, bool noise = true, float fuzz = 0) {
    static const int color[4][4] = {{0, 1, 1, 2}, {1, 0, 2, 1}, {1, 2, 0, 1}, {2, 1, 1, 0}};
    std::vector<uint16_t> px((size_t) W * H);
    Pool::get().ranges(H, 16, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            std::mt19937 rng((unsigned) (seed * 7919 + y));
            std::normal_distribution<float> nd(0.f, 1.f);
            for (int x = 0; x < W; ++x) {
                const int c = color[cfa][(y & 1) * 2 + (x & 1)];
                float a = 0;
                for (int j = 0; j < 5; ++j)   // pixel aperture and lens blur together: σ ≈ 0.58 px
                    for (int i = 0; i < 5; ++i) {
                        float rgb[3], u, v;
                        s.scene(x + (i - 2) * 0.55f, y + (j - 2) * 0.55f, &u, &v);
                        sc.at(u, v, rgb);
                        a += kPsf[i] * kPsf[j] * rgb[c];
                    }
                a = a / kWb[c] * s.ev;
                if (noise) a += std::sqrt(kNs * a + kNo) * nd(rng);
                if (fuzz > 0 && a >= 1) a = 0.965f + fuzz * nd(rng);  // sensors whose saturated level is not one exact number
                px[(size_t) y * W + x] = (uint16_t) clampf(std::lround(64 + a * 959.f), 0.f, 1023.f);
            }
        }
    });
    return px;
}

SensorMeta sensor(int cfa) {
    SensorMeta m;
    m.cfa = cfa; m.white = 1023;
    m.wb[0] = kWb[0]; m.wb[1] = m.wb[2] = 1; m.wb[3] = kWb[2];
    return m;
}

const Shot kHand[8] = {{0, 0, 0, 1}, {0.62f, -0.31f, 0.0004f, 1}, {-1.27f, 0.84f, -0.0006f, 1}, {2.41f, 1.33f, 0.0009f, 1},
                       {-3.18f, -2.22f, -0.0011f, 1}, {4.75f, 3.09f, 0.0013f, 1}, {-5.36f, 4.51f, 0.0007f, 1}, {6.12f, -5.87f, -0.0015f, 1}};

std::unique_ptr<Burst> burstOf(const Scene& sc, const Shot* shots, int n, int cfa = 0, bool raw10 = false, float fuzz = 0) {
    auto b = std::make_unique<Burst>(W, H, 0, 0, W, H);
    for (int i = 0; i < n; ++i) {
        Scene s = sc;
        if (sc.ballX >= 0) s.ballX += 13.f * i;  // the object crosses the picture while the background stays
        const std::vector<uint16_t> px = expose(s, shots[i], cfa, i + 1, true, fuzz);
        FrameMeta m;
        m.ev = shots[i].ev; m.noiseS = kNs; m.noiseO = kNo; m.refCandidate = i == 0;
        if (raw10) {
            const int stride = W * 5 / 4 + 16;
            std::vector<uint8_t> p((size_t) stride * H);
            for (int y = 0; y < H; ++y)
                for (int x = 0; x < W; x += 4) {
                    const uint16_t* q = &px[(size_t) y * W + x];
                    uint8_t* o = &p[(size_t) y * stride + x * 5 / 4];
                    for (int k = 0; k < 4; ++k) o[k] = (uint8_t) (q[k] >> 2);
                    o[4] = (uint8_t) ((q[0] & 3) | ((q[1] & 3) << 2) | ((q[2] & 3) << 4) | ((q[3] & 3) << 6));
                }
            if (b->add10(p.data(), stride, p.size(), m) != i + 1) std::printf("FAIL add10\n");
        } else if (b->add16(px.data(), W * 2, px.size() * 2, m) != i + 1) {
            std::printf("FAIL add16\n");
        }
    }
    return b;
}

Params neutral() {
    Params p;
    p.look = kNeutral; p.wide = true; p.hdr = 0; p.keyTarget = 0; p.exposureGain = 1; p.regions = false; p.ultraHdr = false;
    return p;
}

struct Img { int w = 0, h = 0; std::vector<uint8_t> px; Stats st; int r = 0; };
Img dev(Burst& b, const SensorMeta& s, const Params& p, NeuralDenoiser* nn = nullptr) {
    Img o;
    o.r = developToRgb(b, s, p, {}, &o.px, &o.st, nn);
    o.w = o.st.outW; o.h = o.st.outH;
    return o;
}

/** What a perfect camera would have written: the scene through the engine's own neutral rendering. */
Img truth(const Scene& sc, int scale, const Params& p) {
    Img o;
    o.w = W * scale; o.h = H * scale; o.px.resize((size_t) o.w * o.h * 3);
    SensorMeta s = sensor(0);
    float m[9];
    renderMatrix(s, p, m);
    const LookLut lut(p);
    Pool::get().ranges(o.h, 16, [&](int y0, int y1) {
        std::vector<float> r((size_t) o.w), g((size_t) o.w), b((size_t) o.w), q((size_t) o.w * 3);
        for (int y = y0; y < y1; ++y) {
            for (int x = 0; x < o.w; ++x) {
                float a[3] = {0, 0, 0};
                for (int j = 0; j < 3; ++j)
                    for (int i = 0; i < 3; ++i) {
                        float c[3];
                        sc.at((x + 0.5f + (i - 1) / 3.f) / scale - 0.5f, (y + 0.5f + (j - 1) / 3.f) / scale - 0.5f, c);
                        for (int k = 0; k < 3; ++k) a[k] += c[k] / 9.f;
                    }
                r[(size_t) x] = m[0] * a[0] + m[1] * a[1] + m[2] * a[2];
                g[(size_t) x] = m[3] * a[0] + m[4] * a[1] + m[5] * a[2];
                b[(size_t) x] = m[6] * a[0] + m[7] * a[1] + m[8] * a[2];
            }
            lut.apply(r.data(), g.data(), b.data(), nullptr, q.data(), o.w);
            for (int i = 0; i < o.w * 3; ++i) o.px[(size_t) y * o.w * 3 + i] = (uint8_t) (clampf(q[(size_t) i], 0, 1) * 255.f + 0.5f);
        }
    });
    return o;
}

double psnr(const Img& a, const Img& b, int x0, int y0, int x1, int y1) {
    if (a.w != b.w || a.h != b.h || a.px.size() != b.px.size()) return 0;
    double e = 0;
    for (int y = y0; y < y1; ++y)
        for (int x = x0 * 3; x < x1 * 3; ++x) {
            const double d = (double) a.px[(size_t) y * a.w * 3 + x] - b.px[(size_t) y * a.w * 3 + x];
            e += d * d;
        }
    return 10 * std::log10(65025.0 * (y1 - y0) * (x1 - x0) * 3 / std::max(e, 1e-9));
}
double psnr(const Img& a, const Img& b, int m = 16) { return psnr(a, b, m, m, a.w - m, a.h - m); }

/** Largest and mean difference between two pictures of the same size. */
void diff(const Img& a, const Img& b, double* mx, double* over) {
    *mx = 255; *over = 100;
    if (a.px.size() != b.px.size() || a.px.empty()) return;
    int m = 0;
    size_t n = 0;
    for (size_t i = 0; i < a.px.size(); ++i) {
        const int d = std::abs((int) a.px[i] - b.px[i]);
        m = std::max(m, d); n += d > 1;
    }
    *mx = m; *over = 100.0 * (double) n / (double) a.px.size();
}

Img rotated(const Img& a, int deg) {
    Img o;
    const bool q = deg == 90 || deg == 270;
    o.w = q ? a.h : a.w; o.h = q ? a.w : a.h; o.px.resize(a.px.size());
    for (int y = 0; y < o.h; ++y)
        for (int x = 0; x < o.w; ++x) {
            int sx, sy;
            switch (deg) { case 90: sx = y; sy = a.h - 1 - x; break; case 180: sx = a.w - 1 - x; sy = a.h - 1 - y; break; case 270: sx = a.w - 1 - y; sy = x; break; default: sx = x; sy = y; }
            std::memcpy(&o.px[((size_t) y * o.w + x) * 3], &a.px[((size_t) sy * a.w + sx) * 3], 3);
        }
    return o;
}

}  // namespace

int main() {
    const Scene sc;
    const SensorMeta s0 = sensor(0);
    const Img ref = truth(sc, 1, neutral());

    for (const float wob : {0.f, 1.f}) {   // ---- alignment against the motion that was really applied
        Shot h[8];
        std::memcpy(h, kHand, sizeof h);
        for (int i = 1; i < 8; ++i) h[i].wob = wob;
        auto b = burstOf(sc, h, 8);
        const std::vector<Flow> f = alignBurst(*b, s0, 0);
        std::vector<float> err;
        for (int i = 1; i < 8; ++i)
            for (int y = 40; y < 244; y += 12)   // the wall below has nothing to follow, so any motion there is right
                for (int x = 40; x < W - 40; x += 12) {
                    float dx, dy, u, v;
                    f[(size_t) i].at((float) x, (float) y, &dx, &dy);
                    h[i].scene(x + dx, y + dy, &u, &v);   // where frame i really looks at the position the engine will read
                    float ex = u - x, ey = v - y;
                    if (x > 276 && x < 494 && y > 36 && y < 244) {  // bars: movement along them is invisible (and harmless)
                        const float p = ex * 0.985f + ey * 0.174f;
                        ex = p; ey = 0;
                    }
                    err.push_back(std::hypot(ex, ey));
                }
        std::sort(err.begin(), err.end());
        const float med = err[err.size() / 2], p95 = err[err.size() * 95 / 100], p99 = err[err.size() * 99 / 100];
        check(med < 0.12f && p95 < 0.35f && p99 < 0.8f, wob > 0 ? "alineación con obturador rodante" : "alineación subpíxel", "error mediano %.3f px, p95 %.3f, p99 %.3f", med, p95, p99);
    }

    Img one, eight;
    {   // ---- merging must add quality, never blur
        auto b1 = burstOf(sc, kHand, 1), b8 = burstOf(sc, kHand, 8);
        one = dev(*b1, s0, neutral()); eight = dev(*b8, s0, neutral());
        const double p1 = psnr(one, ref), p8 = psnr(eight, ref);
        check(p8 > p1 - 0.5, "ráfaga contra una toma", "1 cuadro %.2f dB, 8 cuadros %.2f dB", p1, p8);
        const double t1 = psnr(one, ref, 16, 16, 290, 240), t8 = psnr(eight, ref, 16, 16, 290, 240);
        check(t8 > t1 + 3, "textura fina", "1 cuadro %.2f dB, 8 cuadros %.2f dB", t1, t8);
        const double c8 = psnr(eight, ref, 305, 65, 465, 215);
        check(c8 > 28.5, "barras finas sin color falso", "%.2f dB", c8);
    }

    {   // ---- the picture must not depend on how it is cut
        Params p = neutral();
        p.tile = 100;
        auto b = burstOf(sc, kHand, 8);
        const Img small = dev(*b, s0, p);
        double mx, over;
        diff(small, eight, &mx, &over);
        check(mx <= 2 && over < 0.05, "sin juntas entre bloques", "diferencia máxima %.0f/255, %.4f%% mayor que 1", mx, over);
        for (const int deg : {90, 180, 270}) {
            p = neutral(); p.rotation = deg;
            const Img r = dev(*b, s0, p);
            diff(r, rotated(eight, deg), &mx, &over);
            check(mx <= 2 && over < 0.05, "rotación", "%.0f°: diferencia máxima %.0f/255, %.4f%%", deg, mx, over);
        }
        p = neutral(); p.rotation = 90; p.cropW = 251; p.cropH = 443;  // odd sizes on purpose
        const Img c = dev(*b, s0, p), full = rotated(eight, 90);
        Img sub;
        sub.w = 251; sub.h = 443; sub.px.resize((size_t) 251 * 443 * 3);
        for (int y = 0; y < 443; ++y) std::memcpy(&sub.px[(size_t) y * 251 * 3], &full.px[((size_t) (y + (full.h - 443) / 2) * full.w + (full.w - 251) / 2) * 3], 251 * 3);
        diff(c, sub, &mx, &over);
        check(c.w == 251 && c.h == 443 && mx <= 2 && over < 0.05, "recorte impar con rotación", "%.0fx%.0f, diferencia máxima %.0f/255", c.w, c.h, mx);
    }

    {   // ---- ingest
        auto b = burstOf(sc, kHand, 3, 0, true), q = burstOf(sc, kHand, 3);
        bool same = b->count() == 3;
        for (int i = 0; i < 3 && same; ++i) same = b->frames[(size_t) i].px == q->frames[(size_t) i].px;
        check(same, "RAW10 igual a RAW16", "%.0f cuadros", b->count());
        std::vector<uint16_t> tiny(100);
        check(q->add16(tiny.data(), W * 2, 200, {}) < 0 && q->add10((const uint8_t*) tiny.data(), W * 5 / 4, 200, {}) < 0, "búfer corto rechazado", "%.0f cuadros intactos", q->count());
        Burst crop(W, H, 101, 51, 321, 241);
        const std::vector<uint16_t> px = expose(sc, kHand[0], 0, 1);
        const int rc = crop.add16(px.data(), W * 2, px.size() * 2, {});
        check(rc == 1 && crop.w == 320 && crop.h == 240 && crop.frames[0].px[0] == px[(size_t) 50 * W + 100], "recorte del sensor respeta el Bayer", "%.0fx%.0f", crop.w, crop.h);
    }

    {   // ---- the copy kept on disk gives back exactly the same burst, and survives being cut short
        auto b = burstOf(sc, kHand, 3);
        b->frames[2].m.ev = 0.25f; b->frames[2].m.refCandidate = false;
        char path[] = "/tmp/lr_vault_XXXXXX";
        const int fd = mkstemp(path);
        const bool ok = b->save(fd);
        const off_t size = lseek(fd, 0, SEEK_END);
        lseek(fd, 0, SEEK_SET);
        auto q = Burst::load(fd);
        bool same = ok && q && q->count() == 3 && q->frames[2].m.ev == 0.25f && !q->frames[2].m.refCandidate;
        for (int i = 0; i < 3 && same; ++i) same = q->frames[(size_t) i].px == b->frames[(size_t) i].px;
        check(same, "copia de resguardo exacta", "%.1f MB para 3 cuadros", (double) size / 1048576.0);
        {   // a piece of the burst for studying it elsewhere: same pixels, and it knows where on the sensor it was
            auto c = b->window(68, 132, 256, 192);
            bool eq = c && c->count() == 3 && c->w == 256 && c->h == 192 && c->cropX == b->cropX + 68 && c->cropY == b->cropY + 132 && c->srcW == b->srcW && c->frames[2].m.ev == 0.25f;
            for (int y = 0; eq && y < 192; ++y) eq = std::memcmp(&c->frames[1].px[(size_t) y * 256], &b->frames[1].px[(size_t) (y + 132) * b->w + 68], 512) == 0;
            check(eq && !b->window(b->w - 100, 0, 256, 192) && !b->window(0, 0, 64, 64), "muestra de la ráfaga", "%.0f cuadros", c ? c->count() : 0);
        }
        check(ftruncate(fd, size * 5 / 6) == 0 && lseek(fd, 0, SEEK_SET) == 0, "corte simulado", "%.0f bytes", (double) size * 5 / 6);
        auto cut = Burst::load(fd);
        check(cut && cut->count() == 2 && cut->frames[1].px == b->frames[1].px, "copia cortada: se recupera lo sano", "%.0f cuadros", cut ? cut->count() : 0);
        close(fd);
        unlink(path);
    }

    {   // ---- selfie: exact left-right flip of the normal picture
        auto b = burstOf(sc, kHand, 8);
        Params p = neutral();
        p.rotation = 270; p.mirror = true;
        const Img m = dev(*b, s0, p), r = rotated(eight, 270);
        Img f = r;
        for (int y = 0; y < r.h; ++y) for (int x = 0; x < r.w; ++x) std::memcpy(&f.px[((size_t) y * r.w + x) * 3], &r.px[((size_t) y * r.w + r.w - 1 - x) * 3], 3);
        double mx, over;
        diff(m, f, &mx, &over);
        check(mx <= 2 && over < 0.05, "espejo", "diferencia máxima %.0f/255", mx);
    }

    for (int cfa = 1; cfa < 4; ++cfa) {
        auto b = burstOf(sc, kHand, 4, cfa), a = burstOf(sc, kHand, 4, 0);
        const double p = psnr(dev(*b, sensor(cfa), neutral()), ref), q = psnr(dev(*a, s0, neutral()), ref);
        check(std::fabs(p - q) < 0.6, "orden Bayer", "patrón %.0f: %.2f dB (RGGB %.2f)", cfa, p, q);
    }

    {   // ---- a moving object is taken from one frame, not smeared
        Scene m = sc;
        m.ballX = 200; m.ballY = 330;
        auto b = burstOf(m, kHand, 8);
        const Img o = dev(*b, s0, neutral()), t = truth(m, 1, neutral());
        const double area = psnr(o, t, 150, 290, 380, 370);
        check(area > 30, "objeto en movimiento sin fantasmas", "%.2f dB en su recorrido, %.1f%% rechazado", area, o.st.ghostPct);
    }

    {   // ---- a sky that burns in every frame stays clean, and what only the short frames see keeps its shape
        for (const int kind : {1, 2}) {
        Scene h;
        h.blown = kind;
        Shot mix[7], still[7];
        for (int i = 0; i < 7; ++i) { mix[i] = kHand[i]; mix[i].ev = still[i].ev = i < 5 ? 1.f : 0.134f; if (kind == 2) { mix[i].dx *= 4; mix[i].dy *= 4; } }
        SensorMeta q = s0;
        q.white = 994;
        for (const float hdr : {0.f, 1.f}) {
            Params p = neutral();
            p.hdr = hdr; p.exposureGain = 1.f / 3.4f;
            auto a = burstOf(h, mix, 7, 0, false, 0.017f), b = burstOf(h, still, 7, 0, false, 0.017f);
            const Img o = dev(*a, q, p), t = dev(*b, q, p);
            double m = 0, v = 0; int n = 0, lo = 255;
            for (int y = 12; y < 90; ++y)
                for (int x = 12; x < 380; ++x) { const int g = o.px[((size_t) y * o.w + x) * 3 + 1]; m += g; v += g * g; lo = std::min(lo, g); ++n; }
            m /= n; v = std::sqrt(std::max(0.0, v / n - m * m));
            check(m > 235 && v < 2.5 && lo > m - 14, "cielo quemado sin grano", "media %.0f, desvío %.2f, mínimo %.0f", m, v, lo);
            const double g = psnr(o, t, 80, 100, 600, 420);
            check(g > (hdr > 0 ? 29 : 33), kind == 1 ? "formas en lo quemado" : "formas con un solo color quemado", "%.2f dB entre pulso y trípode", g);
        }
        }
    }

    {   // ---- one burnt colour is not three: the roof stays red, the wall blue and the door purple, and only the sky goes white
        Scene h;
        h.blown = 2;
        auto b = burstOf(h, kHand, 6);
        Params p = neutral();
        p.exposureGain = 0.5f;
        const Img o = dev(*b, s0, p);
        auto mean = [&](int x0, int y0, int x1, int y1, int c) {
            double m = 0;
            for (int y = y0; y < y1; ++y) for (int x = x0; x < x1; ++x) m += o.px[((size_t) y * o.w + x) * 3 + (size_t) c];
            return m / ((y1 - y0) * (x1 - x0));
        };
        const double red = mean(200, 125, 420, 155, 0) - mean(200, 125, 420, 155, 1), blue = mean(500, 200, 620, 320, 2) - mean(500, 200, 620, 320, 0);
        const double purple = std::min(mean(292, 225, 328, 325, 0), mean(292, 225, 328, 325, 2)) - mean(292, 225, 328, 325, 1);
        const double sky = std::fabs(mean(20, 20, 300, 90, 0) - mean(20, 20, 300, 90, 1)) + std::fabs(mean(20, 20, 300, 90, 2) - mean(20, 20, 300, 90, 1));
        check(red > 40 && blue > 20 && purple > 60, "un color quemado sigue siendo color", "techo %.0f, pared %.0f, puerta %.0f niveles", red, blue, purple);
        check(sky < 2 && mean(20, 20, 300, 90, 1) > 250, "lo quemado del todo es blanco", "diferencia entre canales %.1f", sky);
    }

    {   // ---- burnt in every frame, with a viewfinder that shows it white: it stays white, not grey
        Scene h;
        h.blown = 2;
        auto b = burstOf(h, kHand, 5, 0, false, 0.017f);
        SensorMeta q = s0;
        q.white = 994;
        Params p;
        p.previewKey = 0.8f;
        const Img o = dev(*b, q, p);
        int lo = 255;
        for (int y = 12; y < 90; ++y) for (int x = 12; x < 380; ++x) for (int c = 0; c < 3; ++c) lo = std::min(lo, (int) o.px[((size_t) y * o.w + x) * 3 + (size_t) c]);
        check(lo > 245, "lo quemado en todos es blanco", "mínimo %.0f, ganancia %.2f", lo, o.st.aeGain);
    }

    {   // ---- the phone declares four times more or less noise than there is: the engine measures it and nothing changes
        Scene q = sc;
        q.level = 0.12f;
        auto right = burstOf(q, kHand, 8);
        const Img a = dev(*right, s0, neutral()), t = truth(q, 1, neutral());
        const double p0 = psnr(a, t);
        check(a.st.noiseCheck > 0.7f && a.st.noiseCheck < 1.4f, "ruido declarado correcto: se respeta", "medido %.2f veces el declarado", a.st.noiseCheck);
        for (const float k : {0.25f, 4.f}) {
            auto b = burstOf(q, kHand, 8);
            for (auto& f : b->frames) { f.m.noiseS *= k; f.m.noiseO *= k; }
            const Img o = dev(*b, s0, neutral());
            const double p1 = psnr(o, t);
            check(std::fabs(p1 - p0) < 0.4 && std::fabs(o.st.noiseCheck * k - 1) < 0.35, "ruido mal declarado: se corrige", "declarado ×%.2f, medido ×%.2f; diferencia %.2f dB", k, o.st.noiseCheck, p1 - p0);
        }
    }

    {   // ---- the zero of the sensor is not the declared one: at night it colours the shadows, and one shorter frame tells
        Scene q = sc;
        q.level = 0.025f;
        Shot mix[8];
        std::memcpy(mix, kHand, sizeof mix);
        mix[7].ev = 0.25f;
        Params p = neutral();
        p.exposureGain = 14.f;
        auto shift = [](const Img& a, const Img& b) {   // largest difference of the mean colour of the dark half, in levels
            double m[3] = {}; int n = 0;
            for (int y = 270; y < 430; ++y) for (int x = 20; x < 620; ++x, ++n) for (int c = 0; c < 3; ++c) m[c] += (double) a.px[((size_t) y * a.w + x) * 3 + (size_t) c] - b.px[((size_t) y * b.w + x) * 3 + (size_t) c];
            return std::max(std::fabs(m[0]), std::max(std::fabs(m[1]), std::fabs(m[2]))) / n;
        };
        auto good = burstOf(q, mix, 8);
        const Img exact = dev(*good, s0, p);
        check(std::fabs(exact.st.black) < 0.2, "negro bien declarado: no se toca", "corrección %.2f unidades", exact.st.black);
        const float wrong[3][4] = {{1.5f, 1.5f, 1.5f, 1.5f}, {-1.5f, -1.5f, -1.5f, -1.5f}, {1.f, -0.5f, -0.5f, 2.f}};
        for (const auto& w : wrong) {
            SensorMeta bad = s0;
            for (int i = 0; i < 4; ++i) bad.black[i] += w[i];
            auto with = burstOf(q, mix, 8), without = burstOf(q, kHand, 8);
            const Img o = dev(*with, bad, p), u = dev(*without, bad, p);
            SensorMeta m = bad;
            auto raw = burstOf(q, mix, 8);
            const int r = pickReference(*raw, m);
            applyZero(findZero(*raw, bad, r, nullptr), bad, &m);
            float left = 0;
            for (int i = 0; i < 4; ++i) left = std::max(left, std::fabs(m.black[i] - s0.black[i]));
            check(left < 0.25f && shift(o, exact) < 2 && shift(u, exact) > 4 * shift(o, exact), "negro mal declarado: se mide", "queda un error de %.2f unidades; color corrido %.1f niveles, sin medirlo %.1f", left, shift(o, exact), shift(u, exact));
        }
        // the short frame far from the others, and under a lamp whose wave it sees in part
        SensorMeta off = s0;
        for (float& v : off.black) v -= 1.5f;
        Shot far[8];
        std::memcpy(far, mix, sizeof far);
        far[7].dx += 26; far[7].dy -= 17;
        auto moved = burstOf(q, far, 8), lamp = burstOf(q, mix, 8);
        for (int y = 0; y < H; ++y) {
            const float k = 1.f + 0.5f * std::sin(6.2831853f * (float) y / 300.f);
            for (int x = 0; x < W; ++x) { uint16_t& v = lamp->frames[7].px[(size_t) y * W + x]; v = (uint16_t) std::lround(64 + ((float) v - 64) * k); }
        }
        const Img a = dev(*moved, off, p), l = dev(*lamp, off, p);
        check(std::fabs(a.st.black - 1.5) < 0.35, "negro, con la mano muy movida", "corrige %.2f de 1.50", a.st.black);
        check(std::fabs(l.st.black - 1.5) < 0.6, "negro, bajo una lámpara que parpadea", "corrige %.2f de 1.50", l.st.black);
        // a picture without anything in it, not even noise (a test pattern)
        auto flat = burstOf(q, mix, 8);
        for (auto& f : flat->frames) std::fill(f.px.begin(), f.px.end(), (uint16_t) std::lround(64 + 200 * f.m.ev));
        const Img e = dev(*flat, s0, neutral());
        int lo = 255, hi = 0;
        for (uint8_t v : e.px) { lo = std::min(lo, (int) v); hi = std::max(hi, (int) v); }
        check(std::fabs(e.st.black) < 0.01 && lo > 40 && hi < 250, "una imagen lisa no lo confunde", "corrección %.2f, niveles %.0f a %.0f", e.st.black, lo, hi);
        auto other = burstOf(q, mix, 8);
        other->frames[7].m.noiseS *= 4;   // the shorter frame was taken at another gain, which has another zero
        SensorMeta m = s0;
        for (float& v : m.black) v += 1.5f;
        const SensorMeta told = m;
        const int r = pickReference(*other, m);
        const float fix = applyZero(findZero(*other, told, r, nullptr), told, &m);
        check(fix == 0.f && m.black[0] == s0.black[0] + 1.5f, "otra ganancia no sirve para medirlo", "corrección %.2f", fix);
    }

    {   // ---- lamps that flicker while the rows are read, and exposures that are not exactly the declared ones
        Shot mix[8];
        std::memcpy(mix, kHand, sizeof mix);
        mix[7].ev = 0.25f;
        auto clean = burstOf(sc, mix, 8), lamp = burstOf(sc, mix, 8), step = burstOf(sc, mix, 8);
        for (int i = 0; i < 8; ++i) {
            for (int y = 0; y < H; ++y) {
                const float k = 1.f + 0.06f * std::sin(6.2831853f * ((float) y / 330.f + 0.35f * (float) i));
                for (int x = 0; x < W; ++x) {
                    uint16_t& v = lamp->frames[(size_t) i].px[(size_t) y * W + x];
                    if (v < 1023) v = (uint16_t) clampf(std::lround(64 + ((float) v - 64) * k), 0.f, 1023.f);
                }
            }
            if (i) step->frames[(size_t) i].m.ev *= 1.f + 0.05f * (float) (i % 3 - 1);
        }
        const Img a = dev(*clean, s0, neutral()), f = dev(*lamp, s0, neutral()), g = dev(*step, s0, neutral());
        // brightness of each strip of 16 rows against the same strip without flicker
        auto bandsOf = [&](const Img& i) {
            double m = 0, q = 0; int n = 0;
            for (int y = 16; y + 16 <= H - 16; y += 16) {
                double u = 0, w = 0;
                for (int r = y; r < y + 16; ++r) for (int x = 16; x < W - 16; ++x) { u += decodeSrgb(i.px[((size_t) r * W + x) * 3 + 1] / 255.f); w += decodeSrgb(a.px[((size_t) r * W + x) * 3 + 1] / 255.f); }
                const double k = u / w; m += k; q += k * k; ++n;
            }
            m /= n; return 100 * std::sqrt(std::max(0.0, q / n - m * m)) / m;
        };
        check(a.st.flicker == 0.f, "sin parpadeo no se toca nada", "medido %.2f %%", 100 * a.st.flicker);
        check(f.st.flicker > 0.03f && bandsOf(f) < 0.9, "bandas de lámparas", "±6 %% en cada cuadro, queda %.2f %% (medido %.1f %%), fantasmas %.1f %%", bandsOf(f), 100 * f.st.flicker, f.st.ghostPct);
        check(f.st.ghostPct < a.st.ghostPct + 4, "las bandas no cuentan como movimiento", "%.1f %% sin parpadeo, %.1f %% con", a.st.ghostPct, f.st.ghostPct);
        check(g.st.ghostPct < a.st.ghostPct + 1 && g.st.mergeWeight > a.st.mergeWeight * 0.97, "exposición mal declarada", "peso %.2f contra %.2f, fantasmas %.1f %%", g.st.mergeWeight, a.st.mergeWeight, g.st.ghostPct);
    }

    {   // ---- hot and dead pixels are repaired; stars, even on a tripod, are not
        auto clean = burstOf(sc, kHand, 8), bad = burstOf(sc, kHand, 8);
        std::mt19937 rng(5);
        const int count = 90;
        for (int k = 0; k < count; ++k) {
            const size_t at = (size_t) (8 + rng() % (H - 16)) * W + 8 + rng() % (W - 16);
            const bool dead = k % 6 == 0;
            const float add = 0.12f + 0.5f * (float) (rng() % 1000) / 1000.f;
            for (auto& f : bad->frames) f.px[at] = dead ? 66 : (uint16_t) std::min(1023.f, (float) f.px[at] + add * 959.f);
        }
        const Img a = dev(*clean, s0, neutral()), o = dev(*bad, s0, neutral());
        const double p0 = psnr(a, ref), p1 = psnr(o, ref);
        check(a.st.defects == 0, "sin defectos no se toca nada", "%.0f", a.st.defects);
        check(o.st.defects > count * 0.7 && o.st.defects <= count && p1 > p0 - 0.35, "píxeles defectuosos", "%.0f de %.0f, pérdida %.2f dB", o.st.defects, count, p0 - p1);
        Scene night;
        night.stars = true;
        Shot still[8];
        auto sky = burstOf(night, still, 8);
        const Img t = dev(*sky, s0, neutral());
        check(t.st.defects == 0, "las estrellas no son defectos", "%.0f confundidas de %.0f", t.st.defects, (W / 24) * (H / 24));
    }

    {   // ---- short exposures bring back a window that the nominal exposure burns
        Scene h = sc;
        h.level = 0.25f; h.highlight = 3.2f;
        Shot mix[8];
        std::memcpy(mix, kHand, sizeof mix);
        mix[6].ev = 0.25f; mix[7].ev = 0.125f;
        auto a = burstOf(h, kHand, 8), b = burstOf(h, mix, 8);
        Params p = neutral();
        p.exposureGain = 1.f / 3.6f;   // render with room above, to look at the window itself
        const Img burnt = dev(*a, s0, p), fused = dev(*b, s0, p), t = truth(h, 1, p);
        // the truth uses unit gain: compare structure (contrast of the slats), not absolute level
        auto contrast = [](const Img& i) {
            double s = 0, q = 0; int n = 0;
            for (int y = 300; y < 380; ++y) for (int x = 80; x < 160; ++x) { const double v = i.px[((size_t) y * i.w + x) * 3 + 1]; s += v; q += v * v; ++n; }
            s /= n; return std::sqrt(std::max(0.0, q / n - s * s));
        };
        (void) t;
        check(contrast(fused) > 4 * contrast(burnt) + 5, "recupera luces quemadas", "contraste de la ventana: %.1f sin tomas cortas, %.1f con", contrast(burnt), contrast(fused));
        // the whole product: vivid + Ultra HDR
        Params v;
        v.jpegQuality = 92; v.rotation = 90;
        std::vector<uint8_t> file;
        float last = -1;
        bool mono = true;
        int previews = 0;
        FileMeta fm;
        fm.xmp = "xmlns:lr=\"https://absolute-lr.dev/ns/camera/1.0/\" lr:Frames=\"8\"";
        auto c = burstOf(h, mix, 8);
        Stats st;
        const int r = develop(*c, s0, v, {200, 100, 260, 170}, fm, [&](const uint8_t* d, size_t n) { file.assign(d, d + n); return true; },
                              [&](float f) { mono = mono && f >= last; last = f; return true; }, [&](const Preview& q) { previews += q.w == H / 8 && q.h == W / 8; }, nullptr, &st);
        const std::string txt(file.begin(), file.end());
        check(r == 0 && file.size() > 10000 && file[0] == 0xFF && file[1] == 0xD8, "JPEG", "%.0f KB en %.0f ms", file.size() / 1024.0, st.msTotal);
        check(st.hdrBoostStops > 0.3 && txt.find("hdrgm:GainMapMax") != std::string::npos && txt.find("MPF") != std::string::npos, "mapa de ganancia Ultra HDR", "%.2f pasos sobre el blanco", st.hdrBoostStops);
        check(txt.find("lr:Frames") != std::string::npos, "historial en el archivo", "%.0f", 1);
        check(mono && last == 1.f && previews == 1, "progreso real y vista previa", "final %.2f, vistas previas %.0f", last, previews);
        check(c->count() == 8, "la ráfaga queda intacta para reintentar", "%.0f cuadros", c->count());
    }

    {   // ---- cancelling leaves nothing half written
        auto b = burstOf(sc, kHand, 4);
        int sunk = 0;
        const int r = develop(*b, s0, {}, {}, {}, [&](const uint8_t*, size_t) { ++sunk; return true; }, [](float f) { return f < 0.4f; }, nullptr, nullptr, nullptr);
        check(r == -100 && sunk == 0, "cancelar", "código %.0f, archivos %.0f", r, sunk);
        Pool::get().setLimit(0);
        check(Pool::get().limit() == Pool::get().size(), "límite de hilos restaurado", "%.0f", Pool::get().limit());
    }

    for (const uint16_t level : {(uint16_t) 0, (uint16_t) 64, (uint16_t) 1023}) {   // ---- degenerate scenes
        Burst b(W, H, 0, 0, W, H);
        const std::vector<uint16_t> px((size_t) W * H, level);
        for (int i = 0; i < 4; ++i) b.add16(px.data(), W * 2, px.size() * 2, {});
        Params p;
        const Img o = dev(b, s0, p);
        int lo = 255, hi = 0;
        for (const uint8_t v : o.px) { lo = std::min<int>(lo, v); hi = std::max<int>(hi, v); }
        check(o.r == 0 && hi - lo <= 6 && (level == 1023 ? lo > 200 : hi < 40), "escena plana", "nivel %.0f → %.0f..%.0f", level, lo, hi);
    }

    {   // ---- double resolution comes from the movement between frames
        const Img t2 = truth(sc, 2, neutral());
        auto up = [](const Img& a) {   // bicubic enlargement of the normal picture
            Img o;
            o.w = a.w * 2; o.h = a.h * 2; o.px.resize((size_t) o.w * o.h * 3);
            auto k = [](float x) { x = std::fabs(x); return x < 1 ? 1.5f * x * x * x - 2.5f * x * x + 1 : x < 2 ? -0.5f * x * x * x + 2.5f * x * x - 4 * x + 2 : 0.f; };
            for (int y = 0; y < o.h; ++y)
                for (int x = 0; x < o.w; ++x) {
                    const float u = (x + 0.5f) / 2 - 0.5f, v = (y + 0.5f) / 2 - 0.5f;
                    const int iu = (int) std::floor(u), iv = (int) std::floor(v);
                    for (int c = 0; c < 3; ++c) {
                        float s = 0;
                        for (int j = -1; j < 3; ++j) for (int i = -1; i < 3; ++i)
                            s += a.px[((size_t) clampi(iv + j, 0, a.h - 1) * a.w + clampi(iu + i, 0, a.w - 1)) * 3 + c] * k(u - iu - i) * k(v - iv - j);
                        o.px[((size_t) y * o.w + x) * 3 + c] = (uint8_t) clampf(s + 0.5f, 0, 255);
                    }
                }
            return o;
        };
        Params p = neutral();
        p.scale = 2;
        auto b = burstOf(sc, kHand, 8);
        const Img sr = dev(*b, s0, p);
        const double a = psnr(up(eight), t2, 32), q = psnr(sr, t2, 32);
        check(sr.w == 2 * W && sr.h == 2 * H && q > a + 0.4, "doble resolución multicuadro", "agrandada %.2f dB, multicuadro %.2f dB", a, q);
    }

    {   // ---- a failing network never breaks the picture; a working one is used
        struct Nn : NeuralDenoiser {
            bool ok; int calls = 0;
            explicit Nn(bool o) : ok(o) {}
            bool run(float* rgb, const float* sigma, int w, int h, float, float) override {
                ++calls;
                for (int i = 0; i < w * h; ++i) if (!(sigma[i] >= 0) || !std::isfinite(rgb[3 * i])) return false;
                return ok;
            }
        } bad(false), good(true);
        auto b = burstOf(sc, kHand, 4);
        const Img c = dev(*b, s0, neutral()), x = dev(*b, s0, neutral(), &bad), y = dev(*b, s0, neutral(), &good);
        double mx, over;
        diff(c, x, &mx, &over);
        check(bad.calls > 0 && mx <= 8, "la red falla: proceso clásico", "diferencia máxima %.0f/255 en %.0f bloques", mx, bad.calls);
        check(good.calls > 0 && y.r == 0, "la red se usa por bloques", "%.0f bloques", good.calls);
    }

    {   // ---- frames spoilt by a shake: they must not take the detail of the good ones, nor be thrown away on a wall
        auto good = burstOf(sc, kHand, 8), some = burstOf(sc, kHand, 8), three = burstOf(sc, kHand, 5);
        for (const int i : {2, 5, 6}) {   // the average of seven places along 6 px, noise as in any other frame
            std::vector<float> a((size_t) W * H, 0.f);
            for (int k = 0; k < 7; ++k) {
                Shot h = kHand[i];
                h.dx += (float) k - 3.f; h.dy += 0.5f * ((float) k - 3.f);
                const std::vector<uint16_t> q = expose(sc, h, 0, 1, false);
                for (size_t j = 0; j < a.size(); ++j) a[j] += ((float) q[j] - 64.f) / (959.f * 7.f);
            }
            std::mt19937 rng((unsigned) (900 + i));
            std::normal_distribution<float> nd(0.f, 1.f);
            for (size_t j = 0; j < a.size(); ++j) some->frames[(size_t) i].px[j] = (uint16_t) clampf(std::lround(64 + 959.f * (a[j] + std::sqrt(kNs * std::max(a[j], 0.f) + kNo) * nd(rng))), 0.f, 1023.f);
        }
        const Img a = dev(*good, s0, neutral()), c = dev(*some, s0, neutral());
        const double pa = psnr(a, ref, 16, 16, W - 16, 250), pc = psnr(c, ref, 16, 16, W - 16, 250);
        check(pc > pa - 1.0, "3 de 8 cuadros movidos", "textura: %.2f dB con los 8 buenos, %.2f dB con 3 movidos", pa, pc);
        check(c.st.soft > 0.8f && a.st.soft < 0.8f, "se reconocen los cuadros movidos", "%.1f cuadros de menos; con todos buenos, %.1f", c.st.soft, a.st.soft);
        const auto flows = alignBurst(*some, s0, 0);
        const Quality q = frameQuality(*some, s0, flows, 0);
        double wall = 0, cloth = 0; int nw = 0, nc = 0;
        for (int y = 1; y < q.texture.h - 1; ++y)
            for (int x = 1; x < q.texture.w - 1; ++x) {
                if (y > 9 && x < 13) { wall += q.worth[2].row(y)[x]; ++nw; }
                if (y < 7 && x < 8) { cloth += q.worth[2].row(y)[x]; ++nc; }
            }
        check(wall / nw > 0.75 && cloth / nc < 0.4, "el cuadro movido limpia la pared y no la textura", "vale %.2f en la pared y %.2f en la textura", wall / nw, cloth / nc);
    }

    {   // ---- the photograph: colour grows with contrast, greys stay grey, hues do not turn
        Params q = neutral(), p = neutral();
        p.look = kPhoto; p.wide = true;
        const LookLut a(q), b(p);
        double grow = 0, turn = 0, grey = 0; int n = 0;
        for (int h = 0; h < 360; h += 15)
            for (const float c : {0.04f, 0.08f, 0.12f}) {
                const float lab[3] = {0.55f, c * std::cos(h * 0.01745329f), c * std::sin(h * 0.01745329f)};
                float rgb[3], o[3], l2[3];
                oklab().to(lab, rgb);
                b.apply(&rgb[0], &rgb[1], &rgb[2], nullptr, o, 1);
                for (float& v : o) v = decodeSrgb(v);
                oklab().from(o, l2);
                const double c2 = std::hypot(l2[1], l2[2]);
                grow += c2 / c; ++n;
                turn = std::max(turn, std::fabs(std::remainder(std::atan2(l2[2], l2[1]) - h * 0.0174532925, 6.283185307)) * 57.3);
            }
        for (int i = 1; i < 32; ++i) { const float v = i / 32.f; float o[3]; b.apply(&v, &v, &v, nullptr, o, 1); grey = std::max(grey, (double) std::max({std::fabs(o[0] - o[1]), std::fabs(o[2] - o[1])})); }
        check(grow / n > 1.08 && grow / n < 1.40, "el color acompaña al contraste", "×%.2f en tonos medios", grow / n);
        check(turn < 2.5, "el tono no vira", "%.1f° como mucho", turn);
        check(grey < 0.004, "un gris sigue siendo gris", "%.4f de diferencia entre canales", grey);
        double worst = 0;
        for (float y = 0.002f; y < 3.f; y *= 1.3f) { const float t = Film::at(y); if (t < 0.99f) worst = std::max(worst, (double) std::fabs(Film::back(t) / y - 1)); }
        check(worst < 0.01, "la curva y su inversa", "%.4f", worst);
    }

    {   // ---- exposure of its own: a scene that the camera left dark comes out as a photo, and a night stays a night
        auto shown = [&](float level, float light) {
            Scene d = sc; d.level = level;
            auto b = burstOf(d, kHand, 6);
            Params p; p.light = light;
            const Img o = dev(*b, s0, p);
            double l = 0; for (uint8_t v : o.px) l += v; return l / (double) o.px.size() / 255.0;
        };
        const double day = shown(0.25f, 12), dark = shown(0.25f, -2), sunk = shown(0.06f, 12);
        check(day > 0.38 && day < 0.58, "de día, brillo de fotografía", "%.2f de la pantalla", day);
        check(dark < day - 0.05 && dark > 0.24, "la noche se ve, y sigue siendo noche", "%.2f de la pantalla", dark);
        check(sunk > 0.30, "lo que la cámara dejó oscuro se levanta", "%.2f de la pantalla", sunk);
    }

    {   // ---- brightness follows the viewfinder
        Scene dim = sc;
        dim.level = 0.1f;
        for (const float key : {0.05f, 0.08f, 0.16f, 0.24f}) {
            auto b = burstOf(dim, kHand, 6);
            Params p;
            p.previewKey = key; p.hdr = 0.6f; p.wide = true;
            p.keyTarget = 0;   // only the viewfinder
            const Img o = dev(*b, s0, p);
            double l = 0, ws = 0;
            for (int y = 0; y < o.h; ++y)
                for (int x = 0; x < o.w; ++x) {
                    const uint8_t* c = &o.px[((size_t) y * o.w + x) * 3];
                    const double dx = (x - 0.5 * o.w) / (0.5 * o.w), dy = (y - 0.5 * o.h) / (0.5 * o.h), w = 1 + 1.5 * std::exp(-2 * (dx * dx + dy * dy));
                    const double y1 = 0.2290 * decodeSrgb(c[0] / 255.f) + 0.6917 * decodeSrgb(c[1] / 255.f) + 0.0793 * decodeSrgb(c[2] / 255.f);
                    l += w * std::log(std::max(y1, 1e-4)); ws += w;
                }
            const double got = std::exp(l / ws);
            check(std::fabs(got / o.st.finalKey - 1) < 0.08, "clave medida en chico = foto", "%.3f en la escena reducida, %.3f en la foto", o.st.finalKey, got);
            check(std::fabs(got / key - 1) < 0.07, "la foto iguala el brillo del visor", "visor %.3f, foto %.3f", key, got);
        }
    }

    {   // ---- two engines, one photo: the phone's picture is only evidence
        struct Field { int w, h; std::vector<float> v; float& at(int x, int y) { return v[(size_t) y * w + x]; } };
        uint32_t seed = 7;
        auto rnd = [&] { seed ^= seed << 13; seed ^= seed >> 17; seed ^= seed << 5; return (seed & 0xffffff) / 16777216.f; };
        auto gauss = [&] { return std::sqrt(-2 * std::log(rnd() + 1e-7f)) * std::cos(6.2831853f * rnd()); };
        // shapes and texture in the whole picture, but for a wall without anything (x 40..200, y 40..200)
        std::vector<std::array<float, 6>> waves;
        for (int i = 0; i < 60; ++i) { const float f = 0.02f * std::pow(20.f, rnd()), a = 6.2831853f * rnd(); waves.push_back({f * std::cos(a), f * std::sin(a), 6.2831853f * rnd(), 0.028f, 640 * rnd(), 480 * rnd()}); }
        auto scene = [&](float x, float y) {
            float v = 0.42f + 0.1f * std::sin(x * 0.011f) * std::cos(y * 0.013f);
            const float ex = std::max(std::max(40 - x, x - 200), 0.f), ey = std::max(std::max(40 - y, y - 200), 0.f), wall = std::min(1.f, std::max(ex, ey) / 12.f);
            for (auto& q : waves) v += wall * q[3] * std::sin(q[0] * x + q[1] * y + q[2]) * std::exp(-((x - q[4]) * (x - q[4]) + (y - q[5]) * (y - q[5])) / 90000.f);
            return v;
        };
        const int w = 640, h = 480;
        auto phone = [&](float dx, float dy, float zoom, float gain, float noise, bool invented, bool visitor, int kind) {
            std::vector<uint8_t> px((size_t) w * h * 4, 255);
            for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) {
                const float X = (x - w / 2) / zoom + w / 2 + dx, Y = (y - h / 2) / zoom + h / 2 + dy;
                const float slow = 0.42f + 0.1f * std::sin(X * 0.011f) * std::cos(Y * 0.013f);
                float v = kind ? 0.5f + 0.2f * std::sin(X * 0.09f) * std::sin(Y * 0.05f + 1) : slow + gain * (scene(X, Y) - slow);
                if (invented && X > 40 && X < 200 && Y > 40 && Y < 200) v += 0.05f * std::sin(X * 1.1f) * std::sin(Y * 0.9f);
                if (visitor && X > 420 && X < 520 && Y > 260 && Y < 380) v = 0.15f + 0.1f * (((int) X / 6 + (int) Y / 6) & 1);
                v += noise * gauss();
                for (int c = 0; c < 3; ++c) px[((size_t) y * w + x) * 4 + c] = (uint8_t) clampf(v * 255 + 0.5f, 0, 255);
            }
            return px;
        };
        auto mine = [&](float noise) { std::vector<uint16_t> o((size_t) w * h * 3); for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) { const float v = scene((float) x, (float) y); for (int c = 0; c < 3; ++c) o[((size_t) y * w + x) * 3 + c] = (uint16_t) clampf((v + noise * gauss()) * 65535, 0, 65535); } return o; };
        auto error = [&](const std::vector<uint16_t>& o, int x0, int y0, int x1, int y1) { double e = 0; for (int y = y0; y < y1; ++y) for (int x = x0; x < x1; ++x) { const double d = o[((size_t) y * w + x) * 3 + 1] / 65535.0 - scene((float) x, (float) y); e += d * d; } return -10 * std::log10(e / ((x1 - x0) * (y1 - y0)) + 1e-12); };
        const BlendNoise dark{60.f, 1.f}, bright{4.f, 1.f};
        {
            auto a = mine(0.03f), b = a; const auto p = phone(9.3f, -6.6f, 1.01f, 1.4f, 0.02f, false, false, 0);
            const BlendStats q = blendWithPhone(b.data(), w, h, {p.data(), w, h, (size_t) w * 4}, dark);
            const double e0 = error(a, 220, 40, 600, 440), e1 = error(b, 220, 40, 600, 440);
            check(q.used && e1 > e0 + 1.0, "fusión con poca luz: menos ruido", "solo %.2f dB, con el teléfono %.2f dB, parecido %.2f", e0, e1, q.match);
            check(std::fabs(q.shiftPx - 11.4f) < 1.5f, "fusión: encuentra el corrimiento", "%.1f de 11.4 px", q.shiftPx);
        }
        {
            auto a = mine(0.0015f), b = a; const auto p = phone(5, 3, 1, 1.6f, 0.02f, true, true, 0);
            const BlendStats q = blendWithPhone(b.data(), w, h, {p.data(), w, h, (size_t) w * 4}, bright);
            const double e0 = error(a, 20, 20, 620, 460), e1 = error(b, 20, 20, 620, 460);
            check(e1 > e0 - 0.3, "fusión con buena luz: no empeora", "solo %.2f dB, con el teléfono %.2f dB (usado %.0f)", e0, e1, q.used);
        }
        {
            auto a = mine(0.02f), b = a; const auto p = phone(4, -3, 1, 1.4f, 0.004f, true, true, 0);
            blendWithPhone(b.data(), w, h, {p.data(), w, h, (size_t) w * 4}, dark);
            double fake = 0, n = 0; for (int y = 60; y < 180; ++y) for (int x = 60; x < 180; ++x) { const double r = std::sin((x + 4) * 1.1) * std::sin((y - 3) * 0.9); fake += r * b[((size_t) y * w + x) * 3 + 1] / 65535.0; n += r * r; }
            check(std::fabs(fake / n) < 0.05 * 0.35, "fusión: la textura inventada no entra", "queda %.0f %% de la que había", 100 * std::fabs(fake / n) / 0.05);
            const double e0 = error(a, 430, 275, 505, 370), e1 = error(b, 430, 275, 505, 370);
            check(e1 > e0 - 0.4, "fusión: lo que se movió no deja fantasma", "solo %.2f dB, con el teléfono %.2f dB", e0, e1);
        }
        {
            auto a = mine(0.02f), b = a; const auto p = phone(0, 0, 1, 1, 0.01f, false, false, 1);
            const BlendStats q = blendWithPhone(b.data(), w, h, {p.data(), w, h, (size_t) w * 4}, dark);
            check(!q.used && a == b, "fusión: otra escena se descarta", "parecido %.2f", q.match);
        }
    }

    std::printf("pruebas %d, fallas %d\n", gCount, gFails);
    return gFails ? 1 : 0;
}
