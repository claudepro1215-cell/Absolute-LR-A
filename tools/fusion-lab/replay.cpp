// Develops again, on a PC, a burst that LR Camera saved in the phone: the file id.raw with its id.json.
//
//   g++ -std=c++17 -O3 -march=native -ffast-math -pthread tools/fusion-lab/replay.cpp apps/camera/src/main/cpp/fusion/*.cpp -o replay
//   replay burst.raw out.jpg [key=value …]
//
// keys override what the app asked for: scale hdr denoise sharpen look preview frames regions. "frames=1" develops only the
// reference; "info=1" lists the frames and leaves without developing.
#include "../../apps/camera/src/main/cpp/fusion/fusion.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <fstream>
#include <map>
#include <sstream>
#include <unistd.h>

namespace {

/** Value of a key in a flat JSON written by the app: a string or a number, as text. */
std::string field(const std::string& j, const std::string& key) {
    const size_t k = j.find("\"" + key + "\":");
    if (k == std::string::npos) return "";
    size_t a = k + key.size() + 3;
    if (j[a] == '"') { const size_t b = j.find('"', a + 1); return j.substr(a + 1, b - a - 1); }
    if (j[a] == '[') { const size_t b = j.find(']', a); std::string s = j.substr(a + 1, b - a - 1); for (char& c : s) if (c == ',') c = ' '; return s; }
    return j.substr(a, j.find_first_of(",}", a) - a);
}
std::vector<float> numbers(const std::string& s) { std::istringstream i(s); std::vector<float> v; float x; while (i >> x) v.push_back(x); return v; }

}  // namespace

int main(int argc, char** argv) {
    if (argc < 3) { std::fprintf(stderr, "replay burst.raw out.(jpg|ppm) [key=value]\n"); return 2; }
    std::map<std::string, float> o;
    for (int i = 3; i < argc; ++i) if (const char* e = std::strchr(argv[i], '=')) o[std::string(argv[i], (size_t) (e - argv[i]))] = (float) std::atof(e + 1);
    auto opt = [&](const char* k, float d) { return o.count(k) ? o[k] : d; };
    std::string raw = argv[1], json = raw;
    if (json.size() > 4) json.replace(json.size() - 4, 4, ".json");
    const int fd = open(raw.c_str(), O_RDONLY);
    if (fd < 0) { std::fprintf(stderr, "no se puede abrir %s\n", raw.c_str()); return 1; }
    auto b = lrf::Burst::load(fd);
    close(fd);
    std::ifstream jf(json);
    std::stringstream ss;
    ss << jf.rdbuf();
    const std::string j = ss.str();
    if (!b || j.empty()) { std::fprintf(stderr, "ráfaga dañada o sin su .json\n"); return 1; }
    const std::vector<float> s = numbers(field(j, "sensor")), p = numbers(field(j, "params"));
    if (s.size() < 18 || p.size() < 24) { std::fprintf(stderr, "el .json no es de esta versión\n"); return 1; }

    lrf::SensorMeta m;
    m.cfa = std::atoi(field(j, "cfa").c_str());
    for (int i = 0; i < 4; ++i) { m.black[i] = s[(size_t) i]; m.wb[i] = s[(size_t) i + 5]; }
    m.white = s[4];
    for (int i = 0; i < 9; ++i) m.ccm[i] = s[(size_t) i + 9];
    m.lscW = std::atoi(field(j, "lscW").c_str()); m.lscH = std::atoi(field(j, "lscH").c_str());
    m.lsc = numbers(field(j, "lsc"));
    if (m.lsc.size() != (size_t) m.lscW * m.lscH * 4) { m.lscW = m.lscH = 0; m.lsc.clear(); }

    if (opt("hal", 0) > 0) { const std::vector<float> c = numbers(field(j, "ccm2")); if (c.size() == 9) for (int i = 0; i < 9; ++i) m.ccm[i] = c[(size_t) i]; }   // colour of the phone's processor

    lrf::Params q;
    q.scale = (int) opt("scale", p[0]); q.rotation = (int) p[1];
    const float k = (float) q.scale / p[0];
    q.cropW = (int) (p[2] * k); q.cropH = (int) (p[3] * k); q.mirror = p[4] > 0.5f; q.exposureGain = p[5];
    const bool now = std::atoi(field(j, "v").c_str()) >= 3;   // samples of earlier versions said other things in these places
    if (now) { q.light = p[6]; q.wide = p[14] > 0.5f; q.bias = p[8]; q.trust = p[18]; }
    q.previewKey = opt("preview", p[7]); q.hdr = opt("hdr", p[9]); q.denoise = opt("denoise", p[10]); q.sharpen = opt("sharpen", p[11]);
    q.clarity = p[12]; q.ghost = p[13]; q.saturation = p[15]; q.contrast = p[16]; q.temperature = p[17];
    q.regions = opt("regions", p[19]) > 0.5f; q.jpegQuality = (int) p[20]; q.chroma444 = p[21] > 0.5f; q.ultraHdr = p[22] > 0.5f; if (p.size() > 24) q.faceLight = p[24];
    std::vector<int> faces;
    for (float f : numbers(field(j, "faces"))) faces.push_back((int) f);

    std::printf("%s: %d cuadros de %dx%d (sensor %dx%d), negro %.0f, blanco %.0f, blancos %.2f/%.2f, %s\n", field(j, "title").c_str(), b->count(), b->w, b->h, b->srcW, b->srcH,
                m.black[0], m.white, m.wb[0], m.wb[3], field(j, "strategy").c_str());
    for (int i = 0; i < b->count(); ++i) {
        const auto& f = b->frames[(size_t) i];
        size_t sat = 0;
        double mean = 0;
        for (uint16_t v : f.px) { sat += v >= m.white * 0.95f; mean += v; }
        std::printf("  cuadro %d: exposición ×%.3f, ruido S %.2e O %.2e, media %.0f, saturado %.1f %%%s\n", i, f.m.ev, f.m.noiseS, f.m.noiseO, mean / (double) f.px.size(),
                    100.0 * (double) sat / (double) f.px.size(), f.m.refCandidate ? ", puede ser la referencia" : "");
    }
    if (opt("info", 0) > 0) return 0;
    if (opt("frames", 0) > 0 && b->count() > (int) opt("frames", 0)) b->frames.resize((size_t) opt("frames", 0));

    lrf::Stats st;
    const std::string out = argv[2];
    FILE* f = std::fopen(out.c_str(), "wb");
    if (!f) return 1;
    int r;
    if (out.size() > 4 && out.substr(out.size() - 4) == ".ppm") {
        std::vector<uint8_t> rgb;
        r = lrf::developToRgb(*b, m, q, faces, &rgb, &st);
        std::fprintf(f, "P6\n%d %d\n255\n", st.outW, st.outH);
        std::fwrite(rgb.data(), 1, rgb.size(), f);
    } else {
        r = lrf::develop(*b, m, q, faces, {}, [&](const uint8_t* d, size_t n) { return std::fwrite(d, 1, n, f) == n; }, nullptr, nullptr, &st);
    }
    std::fclose(f);
    std::printf("r=%d %dx%d referencia %d, peso %.2f, fantasmas %.1f %%, movimiento %.1f px, quemado %.1f %%, ganancia %.2f, clave %.3f → %.3f (visor %.3f), luces +%.1f pasos, ruido medido/declarado %.2f, parpadeo %.1f %%, %d ms\n",
                r, st.outW, st.outH, st.reference, st.mergeWeight, st.ghostPct, st.motionPx, st.clippedPct, st.aeGain, st.sceneKey, st.finalKey, q.previewKey, st.highlightStops, st.noiseCheck, 100 * st.flicker, st.msTotal);
    return r;
}
