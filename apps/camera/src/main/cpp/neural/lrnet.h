// LRNet: the project's own small network that cleans and sharpens the merged picture.
//
// It is a residual U-Net (498 k weights, trained by tools/fusion-lab/lrnet on CC0 photos and synthetic charts passed
// through this very engine). It receives the merged linear picture and its noise level and returns a correction: it
// removes noise and lens softness that the burst really had. It has no generative part and no knowledge of the subject.
//
// Runs on ncnn (BSD-3): Vulkan on the GPU or NEON on the CPU. Which one is used is decided by measuring both on the
// phone, never by assuming that a driver is fast or correct (see selfTest).
#pragma once

#include "../fusion/fusion.h"

#include <memory>
#include <string>

namespace lrf {

class LrNet : public NeuralDenoiser {
public:
    enum Backend { kCpu = 0, kGpu = 1 };
    LrNet();
    ~LrNet() override;

    /** param: text of lrnet.param; weights: contents of lrnet.bin (copied). Returns false if the backend is unavailable. */
    bool load(const std::string& param, const unsigned char* weights, size_t size, Backend backend, int threads);
    bool run(float* rgb, const float* sigma, int w, int h, float wbR, float wbB) override;

    Backend backend() const;
    /** GPU name, or CPU description. */
    std::string device() const;
    static bool gpuAvailable();

    struct Probe { bool ok = false; float msPerMegapixel = 0; float worstError = 0; };
    /** Times this backend on a synthetic tile and compares it with a reference (0 = no comparison). */
    Probe probe(LrNet* reference);

private:
    struct Impl;
    std::unique_ptr<Impl> d_;
};

}  // namespace lrf
