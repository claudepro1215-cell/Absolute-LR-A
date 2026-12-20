#pragma once

#include <algorithm>
#include <chrono>
#include <thread>
#include <vector>

namespace lr {

/** Splits [0, n) into contiguous chunks over the big and mid cores. f(begin, end). */
template <class F>
void parallelFor(int n, F&& f, int minChunk = 32) {
    unsigned hw = std::thread::hardware_concurrency();
    int threads = (int) std::min<unsigned>(hw == 0 ? 4 : hw, 8);
    if (n < minChunk * 2 || threads <= 1) {
        f(0, n);
        return;
    }
    threads = std::min(threads, (n + minChunk - 1) / minChunk);
    const int chunk = (n + threads - 1) / threads;
    std::vector<std::thread> pool;
    pool.reserve((size_t) threads - 1);
    for (int t = 1; t < threads; ++t) {
        const int a = t * chunk, b = std::min(n, a + chunk);
        if (a < b) pool.emplace_back([&f, a, b] { f(a, b); });
    }
    f(0, std::min(n, chunk));
    for (auto& th : pool) th.join();
}

inline long long nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
inline float smoothstep(float a, float b, float x) {
    float t = clampf((x - a) / (b - a), 0.f, 1.f);
    return t * t * (3 - 2 * t);
}

}  // namespace lr
