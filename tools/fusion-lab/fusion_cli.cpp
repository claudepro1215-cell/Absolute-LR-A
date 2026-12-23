// Host runner of LR Fusion 2.
//   fusion_cli burst_dir out.(ppm|jpg) [key=value …]
// keys: frames scale look hdr denoise sharpen rot cropw croph preview key gain regions quality c444 hdrjpg threads ev
//       fx0 fy0 fx1 fy1: a face (raw px); facelight: how much it may be lifted
//       phone: a PPM of the same scene developed by another engine, to fuse with it (blend.cpp)
//       ref: only this frame can be the reference (something moves in the scene and the truth is that of one frame)
//       noise: multiplies the noise that the burst declares (a phone that publishes a wrong calibration)
//       everr: error of the declared exposure of each frame, e.g. 0.03 = up to ±3 % (gain steps)
//       green: how much more the greens of the odd rows read, e.g. 0.03 (measured: the merge hides it, no correction needed)
//       hot: hot pixels per million of the sensor (same places in every frame)
//       black: error of the declared black level, in raw units (a sensor that warmed up)
//       flick: lamps that flicker, e.g. 0.05 = bands of ±5 % that change place in every frame
//       flickshort: the same only in the shorter frames, which see a fraction of the wave of the lamps: 0.5 = ±50 %
#include "burst_io.h"
#include "../../apps/camera/src/main/cpp/fusion/pool.h"
#include <cmath>
#include <cstring>
#include <map>

int main(int argc, char** argv) {
    if (argc < 3) { std::fprintf(stderr, "fusion_cli burst out [key=value]\n"); return 2; }
    std::map<std::string, float> o;
    for (int i = 3; i < argc; ++i) { const char* e = std::strchr(argv[i], '='); if (e) o[std::string(argv[i], (size_t) (e - argv[i]))] = (float) std::atof(e + 1); }
    auto opt = [&](const char* k, float d) { return o.count(k) ? o[k] : d; };
    Lab l;
    if (!loadLab(argv[1], (int) opt("frames", 0), &l)) { std::fprintf(stderr, "cannot read burst\n"); return 1; }
    for (auto& f : l.burst->frames) { f.m.noiseS *= opt("noise", 1); f.m.noiseO *= opt("noise", 1); }
    for (int i = 1; i < l.burst->count(); ++i) l.burst->frames[(size_t) i].m.ev *= 1.f + opt("everr", 0) * (i % 3 - 1) * (0.6f + 0.4f * (i % 2));
    if (opt("green", 0) != 0)
        for (auto& f : l.burst->frames)
            for (int y = 1; y < l.H; y += 2)
                for (int x = (l.sensor.cfa == 0 || l.sensor.cfa == 3) ? 0 : 1; x < l.W; x += 2) {
                    uint16_t& v = f.px[(size_t) y * l.W + x];
                    if ((float) v < l.sensor.white) v = (uint16_t) std::lround(std::min(l.sensor.white, std::max(0.f, l.sensor.black[0] + ((float) v - l.sensor.black[0]) * (1.f + opt("green", 0)))));
                }
    if (o.count("ref")) for (int i = 0; i < l.burst->count(); ++i) l.burst->frames[(size_t) i].m.refCandidate = i == (int) o["ref"];
    for (int i = 0; i < 4; ++i) l.sensor.black[i] += opt("black", 0);
    if (opt("hot", 0) > 0) {
        unsigned r = 12345;
        auto next = [&] { r = r * 1664525u + 1013904223u; return r >> 8; };
        for (int k = (int) (opt("hot", 0) * 1e-6f * (float) (l.W * l.H)); k > 0; --k) {
            const size_t at = (size_t) (next() % (unsigned) (l.W * l.H));
            const float a = 0.03f + 0.5f * (float) (next() % 1000) / 1000.f;
            for (auto& f : l.burst->frames) f.px[at] = (uint16_t) std::min(l.sensor.white, (float) f.px[at] + a * std::min(1.f, f.m.ev) * (l.sensor.white - l.sensor.black[0]));
        }
    }
    if (opt("flick", 0) > 0 || opt("flickshort", 0) > 0)
        for (int i = 0; i < l.burst->count(); ++i) {
            auto& f = l.burst->frames[(size_t) i];
            const float depth = f.m.ev < 0.6f && opt("flickshort", 0) > 0 ? opt("flickshort", 0) : opt("flick", 0);
            for (int y = 0; y < l.H; ++y) {
                const float k = 1.f + depth * std::sin(6.2831853f * ((float) y / (0.7f * (float) l.H) + 0.35f * (float) i));
                for (int x = 0; x < l.W; ++x) { uint16_t& v = f.px[(size_t) y * l.W + x]; if (v < l.sensor.white) v = (uint16_t) std::lround(std::min(l.sensor.white, std::max(0.f, l.sensor.black[0] + ((float) v - l.sensor.black[0]) * k))); }
            }
        }
    if (opt("evidence", 0) > 0) { const auto t0 = lrf::nowMs(); const float e = lrf::superEvidence(*l.burst, l.sensor); std::printf("evidencia %.3f ms %d\n", e, (int) (lrf::nowMs() - t0)); return 0; }
    lrf::Params p;
    p.scale = (int) opt("scale", 1); p.look = (int) opt("look", lrf::kNeutral); p.wide = opt("wide", p.look == lrf::kNeutral) != 0; p.light = opt("light", 99);
    p.saturation = opt("sat", 0); p.contrast = opt("contrast", 0); p.hdr = opt("hdr", 0.6f);
    p.denoise = opt("denoise", 1); p.sharpen = opt("sharpen", 1); p.rotation = (int) opt("rot", 0);
    p.cropW = (int) opt("cropw", 0); p.cropH = (int) opt("croph", 0); p.previewKey = opt("preview", 0); p.keyTarget = opt("key", p.look == lrf::kNeutral ? 0.f : 0.18f);
    p.exposureGain = opt("gain", 1.f / l.bright); p.regions = opt("regions", 1) != 0; p.jpegQuality = (int) opt("quality", 96);
    p.chroma444 = opt("c444", 1) != 0; p.ultraHdr = opt("hdrjpg", 1) != 0; p.threads = (int) opt("threads", 0); p.evComp = opt("ev", 0);
    p.faceLight = opt("facelight", 0); p.clarity = opt("clarity", 0);
    std::vector<int> faces;   // fx0= fy0= fx1= fy1=
    if (opt("fx1", 0) > 0) faces = {(int) opt("fx0", 0), (int) opt("fy0", 0), (int) opt("fx1", 0), (int) opt("fy1", 0)};
    lrf::Stats st;
    int r;
    const std::string out = argv[2];
    if (out.size() > 4 && out.substr(out.size() - 4) == ".jpg") {
        FILE* f = std::fopen(argv[2], "wb");
        lrf::FileMeta fm;
        r = lrf::develop(*l.burst, l.sensor, p, faces, fm, [&](const uint8_t* d, size_t n) { return std::fwrite(d, 1, n, f) == n; }, nullptr, nullptr, nullptr, &st);
        std::fclose(f);
    } else {
        std::vector<uint8_t> rgb;
        r = lrf::developToRgb(*l.burst, l.sensor, p, faces, &rgb, &st);
        const char* other = nullptr;
        for (int i = 3; i < argc; ++i) if (!std::strncmp(argv[i], "phone=", 6)) other = argv[i] + 6;
        if (r == 0 && other) {
            FILE* f = std::fopen(other, "rb"); int w = 0, h = 0;
            if (!f || std::fscanf(f, "P6 %d %d 255", &w, &h) != 2) { std::fprintf(stderr, "no phone picture\n"); return 1; }
            std::fgetc(f);
            std::vector<uint8_t> a((size_t) w * h * 3), b((size_t) w * h * 4, 255);
            if (std::fread(a.data(), 1, a.size(), f) != a.size()) return 1;
            std::fclose(f);
            for (size_t i = 0; i < (size_t) w * h; ++i) for (int c = 0; c < 3; ++c) b[4 * i + c] = a[3 * i + c];
            std::vector<uint16_t> px(rgb.size());
            for (size_t i = 0; i < px.size(); ++i) px[i] = (uint16_t) (rgb[i] * 257);
            const auto t0 = lrf::nowMs();
            const lrf::BlendStats q = lrf::blendWithPhone(px.data(), st.outW, st.outH, {b.data(), w, h, (size_t) w * 4}, {st.noiseMerged, p.exposureGain * st.aeGain});
            std::printf("fusion %s parecido %.2f del telefono %.0f%% corrida %.1f px contraste %.2f %.2f %.2f ms %d\n", q.used ? "si" : "NO", q.match, 100 * q.share, q.shiftPx, q.gain[0], q.gain[1], q.gain[2], (int) (lrf::nowMs() - t0));
            for (size_t i = 0; i < px.size(); ++i) rgb[i] = (uint8_t) ((px[i] + 128) / 257);
        }
        if (r == 0) writePpm(argv[2], rgb.data(), st.outW, st.outH);
    }
    std::printf("r=%d %dx%d cuadros %d peso %.2f fantasmas %.1f%% ae %.2f key %.3f->%.3f hdr %.2f cielo %.0f%% follaje %.0f%% piel %.0f%% | ms alinear %d guia %d analisis %d bloques %d total %d | memoria %.0f MB | ruido medido/declarado %.2f | parpadeo %.2f%% | defectos %d | negro %+.2f | movidos %.1f | cara +%.2f\n",
                r, st.outW, st.outH, st.frames, st.mergeWeight, st.ghostPct, st.aeGain, st.sceneKey, st.finalKey, st.hdrBoostStops, st.skyPct, st.foliagePct, st.skinPct,
                st.msAlign, st.msGuide, st.msAnalyse, st.msTiles, st.msTotal, st.peakBytes / 1048576.0, st.noiseCheck, 100 * st.flicker, st.defects, st.black, st.soft, st.faceStops);
    return r;
}
