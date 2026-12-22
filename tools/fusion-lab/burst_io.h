// Loads a synthetic burst written by sim.py (burst.txt + frame*.u16).
#pragma once
#include "../../apps/camera/src/main/cpp/fusion/fusion.h"
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <memory>
#include <string>

struct Lab {
    std::unique_ptr<lrf::Burst> burst;
    lrf::SensorMeta sensor;
    float bright = 1;
    int W = 0, H = 0, n = 0;
};

inline bool loadLab(const std::string& dir, int maxFrames, Lab* l) {
    std::ifstream f(dir + "/burst.txt");
    if (!f) return false;
    int cfa, lw, lh;
    float black, white;
    f >> l->W >> l->H >> l->n >> cfa >> black >> white >> lw >> lh >> l->bright;
    auto& s = l->sensor;
    s.cfa = cfa; s.white = white;
    for (int i = 0; i < 4; ++i) s.black[i] = black;
    for (int i = 0; i < 4; ++i) f >> s.wb[i];
    for (int i = 0; i < 9; ++i) f >> s.ccm[i];
    s.lscW = lw; s.lscH = lh; s.lsc.resize((size_t) lw * lh * 4);
    for (auto& v : s.lsc) f >> v;
    if (maxFrames > 0) l->n = std::min(l->n, maxFrames);
    l->burst = std::make_unique<lrf::Burst>(l->W, l->H, 0, 0, l->W, l->H);
    std::vector<uint16_t> buf((size_t) l->W * l->H);
    for (int i = 0; i < l->n; ++i) {
        lrf::FrameMeta m;
        f >> m.ev >> m.noiseS >> m.noiseO;
        m.refCandidate = m.ev == 1.f;
        FILE* q = std::fopen((dir + "/frame" + std::to_string(i) + ".u16").c_str(), "rb");
        if (!q || std::fread(buf.data(), 2, buf.size(), q) != buf.size()) return false;
        std::fclose(q);
        if (l->burst->add16(buf.data(), l->W * 2, buf.size() * 2, m) < 0) return false;
    }
    return true;
}

inline void writePpm(const char* path, const uint8_t* rgb, int w, int h) {
    FILE* f = std::fopen(path, "wb");
    std::fprintf(f, "P6\n%d %d\n255\n", w, h);
    std::fwrite(rgb, 1, (size_t) w * h * 3, f);
    std::fclose(f);
}
