#include "lrnet.h"

#include "../fusion/pool.h"

#include <cmath>
#include <cstring>

#include <ncnn/net.h>
#if NCNN_VULKAN
#include <ncnn/gpu.h>
#endif

namespace lrf {

namespace {

// Domain of the network: a square-root curve in which photon noise is nearly uniform.
constexpr float kC = 0.01f;
const float kNorm = 1.f / std::sqrt(1.f + kC);

inline float forward(float v) { return std::sqrt(std::max(v, -0.9f * kC) + kC) * kNorm; }
inline float inverse(float t) { t = std::max(t, 0.f); return t * t * (1.f + kC) - kC; }

}  // namespace

struct LrNet::Impl {
    ncnn::Net net;
    std::vector<unsigned char> weights;
    Backend backend = kCpu;
    int threads = 4;
    std::string device = "CPU";
    bool ready = false;
};

LrNet::LrNet() : d_(std::make_unique<Impl>()) {}
LrNet::~LrNet() = default;

bool LrNet::gpuAvailable() {
#if NCNN_VULKAN
    // a Vulkan "device" can be the processor itself (emulators): it is not a GPU and takes minutes to say so
    static const bool real = ncnn::get_gpu_count() > 0 && ncnn::get_gpu_info(ncnn::get_default_gpu_index()).type() != 3;
    return real;
#else
    return false;
#endif
}

LrNet::Backend LrNet::backend() const { return d_->backend; }
std::string LrNet::device() const { return d_->device; }

bool LrNet::load(const std::string& param, const unsigned char* weights, size_t size, Backend backend, int threads) {
    Impl& d = *d_;
    if (backend == kGpu && !gpuAvailable()) return false;
    d.backend = backend; d.threads = std::max(1, threads);
    d.net.opt.num_threads = backend == kGpu ? 1 : d.threads;
    d.net.opt.lightmode = true;
#if NCNN_VULKAN
    d.net.opt.use_vulkan_compute = backend == kGpu;
    if (backend == kGpu) {
        d.net.set_vulkan_device(ncnn::get_default_gpu_index());
        d.device = ncnn::get_gpu_info(ncnn::get_default_gpu_index()).device_name();
    }
#endif
    // ncnn reads weights in place: they must stay alive and 4-byte aligned
    d.weights.assign(weights, weights + size);
    if (d.net.load_param_mem(param.c_str()) != 0) return false;
    if (d.net.load_model(d.weights.data()) <= 0) return false;
    d.ready = true;
    return true;
}

bool LrNet::run(float* rgb, const float* sigma, int w, int h, float wbR, float wbB) {
    Impl& d = *d_;
    if (!d.ready || (w & 7) || (h & 7)) return false;
    const int hw = w / 2, hh = h / 2;
    ncnn::Mat in(hw, hh, 15);
    if (in.empty()) return false;
    std::vector<float> t((size_t) w * h * 3);
    Pool::get().ranges(h, 16, [&](int y0, int y1) {
        for (size_t i = (size_t) y0 * w * 3; i < (size_t) y1 * w * 3; ++i) t[i] = forward(rgb[i]);
    });
    Pool::get().ranges(hh, 8, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y) {
            for (int c = 0; c < 3; ++c)
                for (int k = 0; k < 4; ++k) {
                    float* o = in.channel(c * 4 + k).row(y);
                    const float* p = &t[((size_t) (2 * y + (k >> 1)) * w + (k & 1)) * 3 + c];
                    for (int x = 0; x < hw; ++x) o[x] = p[6 * x];
                }
            float *s = in.channel(12).row(y), *sr = in.channel(13).row(y), *sb = in.channel(14).row(y);
            for (int x = 0; x < hw; ++x) {
                float a = 0;
                for (int k = 0; k < 4; ++k) {
                    const size_t i = (size_t) (2 * y + (k >> 1)) * w + 2 * x + (k & 1);
                    a += sigma[i] / (2.f * std::sqrt(std::max(rgb[3 * i + 1], 0.f) + kC));  // σ through the curve, at the green level
                }
                s[x] = a * 0.25f * kNorm * 10.f;
                sr[x] = s[x] * wbR * 0.5f; sb[x] = s[x] * wbB * 0.5f;
            }
        }
    });
    ncnn::Mat out;
    {
        ncnn::Extractor ex = d.net.create_extractor();
        if (ex.input("x", in) != 0 || ex.extract("y", out) != 0) return false;
    }
    if (out.w != hw || out.h != hh || out.c != 12 || out.elempack != 1) return false;
    std::atomic<bool> bad{false};
    Pool::get().ranges(hh, 8, [&](int y0, int y1) {
        for (int y = y0; y < y1; ++y)
            for (int c = 0; c < 3; ++c)
                for (int k = 0; k < 4; ++k) {
                    const float* o = out.channel(c * 4 + k).row(y);
                    const size_t base = ((size_t) (2 * y + (k >> 1)) * w + (k & 1)) * 3 + c;
                    bool sane = true;  // a broken driver shows up as nonsense or NaN
                    for (int x = 0; x < hw; ++x) {
                        const size_t i = base + 6 * (size_t) x;
                        sane = sane && std::fabs(o[x]) < 4.f;
                        rgb[i] = inverse(t[i] + o[x]);
                    }
                    if (!sane) bad = true;
                }
    });
    return !bad;
}

LrNet::Probe LrNet::probe(LrNet* reference) {
    constexpr int N = 320;
    std::vector<float> a((size_t) N * N * 3), s((size_t) N * N, 0.02f), b;
    uint32_t r = 12345;
    for (int y = 0; y < N; ++y)
        for (int x = 0; x < N; ++x) {
            r = r * 1664525u + 1013904223u;
            const float v = 0.35f + 0.25f * std::sin(x * 0.21f) * std::cos(y * 0.13f) + 0.04f * ((float) (r >> 16) / 65535.f - 0.5f);
            float* p = &a[((size_t) y * N + x) * 3];
            p[0] = v * 0.8f; p[1] = v; p[2] = v * 0.6f;
        }
    b = a;
    Probe p;
    std::vector<float> warm = a;
    if (!run(warm.data(), s.data(), N, N, 2.f, 1.6f)) return p;  // first run compiles pipelines
    const auto t0 = std::chrono::steady_clock::now();
    constexpr int kRuns = 3;
    for (int i = 0; i < kRuns; ++i) { a = b; if (!run(a.data(), s.data(), N, N, 2.f, 1.6f)) return p; }
    const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count() / kRuns;
    p.msPerMegapixel = (float) (ms / (256.0 * 256.0) * 1e6);  // useful pixels of a tile, borders excluded
    p.ok = true;
    if (reference) {
        std::vector<float> c = b;
        if (!reference->run(c.data(), s.data(), N, N, 2.f, 1.6f)) return p;
        for (size_t i = 0; i < c.size(); ++i) p.worstError = std::max(p.worstError, std::fabs(c[i] - a[i]));
        p.ok = p.worstError < 0.02f;
    }
    return p;
}

}  // namespace lrf
