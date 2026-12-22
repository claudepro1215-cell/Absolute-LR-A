// Persistent worker pool with dynamic scheduling: big and little cores each take the next job when
// they are free, so slow cores never hold back a frame.
#pragma once

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdlib>
#include <exception>
#include <functional>
#include <mutex>
#include <thread>
#include <vector>

namespace lrf {

class Pool {
public:
    static Pool& get() { static Pool p; return p; }

    int size() const { return (int) threads_.size() + 1; }
    /** Upper bound of workers for the next jobs (0 = all). Used to keep the viewfinder smooth or the phone cool. */
    void setLimit(int n) { limit_.store(n <= 0 ? size() : std::min(n, size())); }
    int limit() const { return limit_.load(); }

    /** Runs f(job, worker) for job in [0, n). Blocks until all are done. worker < size(). */
    void run(int n, const std::function<void(int, int)>& f) {
        if (n <= 0) return;
        std::unique_lock<std::mutex> only(runMutex_);
        const int lim = std::max(1, limit());
        if (n == 1 || lim == 1 || threads_.empty()) {
            for (int i = 0; i < n; ++i) f(i, 0);
            return;
        }
        {
            std::lock_guard<std::mutex> l(m_);
            fn_ = &f; total_ = n; error_ = nullptr; next_.store(0); active_ = std::min(lim, size()) - 1; pending_ = active_; ++gen_;
        }
        cv_.notify_all();
        work(0);
        std::unique_lock<std::mutex> l(m_);
        done_.wait(l, [&] { return pending_ == 0; });
        fn_ = nullptr;
        if (error_) { const std::exception_ptr e = error_; error_ = nullptr; std::rethrow_exception(e); }  // e.g. out of memory
    }

    /** Splits [0, n) into chunks and runs f(begin, end). */
    void ranges(int n, int grain, const std::function<void(int, int)>& f) {
        const int chunk = std::max(grain, (n + limit() * 4 - 1) / std::max(1, limit() * 4));
        const int jobs = (n + chunk - 1) / std::max(1, chunk);
        run(jobs, [&](int j, int) { f(j * chunk, std::min(n, (j + 1) * chunk)); });
    }

private:
    Pool() {
        const int hw = (int) std::thread::hardware_concurrency();
        const int n = std::min(std::max(hw, 1), 8);
        limit_.store(n);
        for (int i = 1; i < n; ++i) threads_.emplace_back([this, i] { loop(i); });
    }
    ~Pool() {
        { std::lock_guard<std::mutex> l(m_); stop_ = true; ++gen_; }
        cv_.notify_all();
        for (auto& t : threads_) t.join();
    }
    void work(int id) {
        for (;;) {
            const int i = next_.fetch_add(1);
            if (i >= total_) return;
            try {
                (*fn_)(i, id);
            } catch (...) {
                std::lock_guard<std::mutex> l(m_);
                if (!error_) error_ = std::current_exception();
                next_.store(total_);  // nobody starts another job
            }
        }
    }
    void loop(int id) {
        uint64_t seen = 0;
        for (;;) {
            {
                std::unique_lock<std::mutex> l(m_);
                cv_.wait(l, [&] { return stop_ || gen_ != seen; });
                if (stop_) return;
                seen = gen_;
                if (id > active_ || fn_ == nullptr) continue;
            }
            work(id);
            {
                std::lock_guard<std::mutex> l(m_);
                if (--pending_ == 0) done_.notify_all();
            }
        }
    }

    std::vector<std::thread> threads_;
    std::mutex m_, runMutex_;
    std::condition_variable cv_, done_;
    const std::function<void(int, int)>* fn_ = nullptr;
    std::exception_ptr error_;
    std::atomic<int> next_{0}, limit_{1};
    int total_ = 0, active_ = 0, pending_ = 0;
    uint64_t gen_ = 0;
    bool stop_ = false;
};

inline long long nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}
inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
inline int clampi(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
inline float smoothstep(float a, float b, float x) {
    const float t = clampf((x - a) / (b - a), 0.f, 1.f);
    return t * t * (3 - 2 * t);
}
/** Tuning constant. On the phone it is the constant; in the lab (tools/fusion-lab) it can be overridden to measure it. */
#ifdef LRF_LAB
inline float knob(const char* name, float def) { const char* v = std::getenv(name); return v ? (float) std::atof(v) : def; }
#define LRF_KNOB(name, def) ([]() -> float { static const float v = ::lrf::knob(name, def); return v; }())
#else
#define LRF_KNOB(name, def) (def)
#endif
/** Reflection that keeps CFA parity (…2 1 0 1 2…). */
inline int reflect(int v, int n) {
    if (v < 0) v = -v;
    if (v >= n) v = 2 * (n - 1) - v;
    return clampi(v, 0, n - 1);
}

}  // namespace lrf
