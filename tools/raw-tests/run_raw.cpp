// Host runner: loads a synthetic burst, runs the LR RAW engine, writes linear-free 8-bit P3 PPM.
#include "../../apps/camera/src/main/cpp/raw/lr_raw.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

int main(int argc, char** argv) {
    if (argc < 6) { std::fprintf(stderr, "usage: dir frames look hdr sharpen out.ppm [exposureGain]\n"); return 2; }
    std::string dir = argv[1];
    int useFrames = std::atoi(argv[2]), look = std::atoi(argv[3]);
    float hdr = std::atof(argv[4]), sharpen = std::atof(argv[5]);
    const char* outPath = argv[6];
    std::ifstream mt(dir + "/meta.txt");
    int W, H, n, lw, lh; float black, white, S, O;
    mt >> W >> H >> n >> black >> white >> S >> O >> lw >> lh;
    lr::RawMeta m;
    for (int i = 0; i < 4; ++i) { m.black[i] = black; mt >> m.wb[i]; }
    m.white = white;
    for (int i = 0; i < 9; ++i) mt >> m.ccm[i];
    m.lscW = lw; m.lscH = lh; m.lsc.resize((size_t) lw * lh * 4);
    for (auto& v : m.lsc) mt >> v;
    m.noiseS = S; m.noiseO = O; m.cfa = 0;
    useFrames = std::min(useFrames, n);
    lr::RawBurst burst(W, H, 0, 0, W, H, useFrames);
    std::vector<uint16_t> buf((size_t) W * H);
    for (int i = 0; i < useFrames; ++i) {
        FILE* f = std::fopen((dir + "/frame" + std::to_string(i) + ".u16").c_str(), "rb");
        if (!f || std::fread(buf.data(), 2, buf.size(), f) != buf.size()) { std::fprintf(stderr, "read fail\n"); return 1; }
        std::fclose(f);
        burst.add(buf.data(), W * 2, buf.size() * 2);
    }
    lr::ProcessParams p;
    p.exposureGain = argc > 7 ? std::atof(argv[7]) : 1.f;
    p.denoise = argc > 8 ? std::atof(argv[8]) : 1.f;
    p.hdrStrength = hdr; p.sharpen = sharpen; p.look.look = look;
    p.rotation = argc > 9 ? std::atoi(argv[9]) : 0;
    p.cropW = argc > 10 ? std::atoi(argv[10]) : 0;
    p.cropH = argc > 11 ? std::atoi(argv[11]) : 0;
    p.keyTarget = argc > 12 ? std::atof(argv[12]) : 0.f;  // AE off by default: fidelity tests
    int ow, oh; burst.outputSize(p, &ow, &oh);
    std::vector<uint8_t> out((size_t) ow * oh * 4);
    lr::Stats st;
    int r = burst.process(m, p, out.data(), ow * 4, &st);
    std::printf("r=%d ae=%.2f key=%.3f frames=%d weight=%.3f noise=%.2f gs=%.2f gl=%.2f clip=%.2f%% ms align=%d merge=%d demosaic=%d finish=%d\n",
                r, st.aeGain, st.sceneKey, st.frames, st.meanMergeWeight, st.noiseSigma, st.shortGain, st.longGain, st.clippedPct, st.msAlign, st.msMerge, st.msDemosaic, st.msFinish);
    FILE* f = std::fopen(outPath, "wb");
    std::fprintf(f, "P6\n%d %d\n255\n", ow, oh);
    for (size_t i = 0; i < (size_t) ow * oh; ++i) std::fwrite(&out[i * 4], 1, 3, f);
    std::fclose(f);
    return r;
}
