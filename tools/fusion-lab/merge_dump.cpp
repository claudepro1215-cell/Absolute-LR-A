// Writes what the merge delivers to the next stage (linear balanced RGB and σ per pixel): the input that LRNet learns from.
//   merge_dump burst_dir frames scale out.f32 [flat]
#include "burst_io.h"
#include "../../apps/camera/src/main/cpp/fusion/pool.h"
using namespace lrf;
int main(int argc, char** argv) {
    if (argc < 5) return 2;
    Lab l; if (!loadLab(argv[1], atoi(argv[2]), &l)) return 1; const int S = atoi(argv[3]);
    Stats st; const int ref = pickReference(*l.burst, l.sensor);
    auto fl = alignBurst(*l.burst, l.sensor, ref); Guide g = buildGuide(*l.burst, l.sensor, fl, ref, 1.f, &st, argc > 5 ? (float) atof(argv[5]) : 0.9f);
    const int W = l.W * S, H = l.H * S; std::vector<float> o((size_t) W * H * 4);
    const int T = 256, nx = (l.W + T - 1) / T, ny = (l.H + T - 1) / T;
    std::vector<std::unique_ptr<TileMerger, void (*)(TileMerger*)>> tm; for (int i = 0; i < Pool::get().size(); ++i) tm.push_back(makeMerger());
    Pool::get().run(nx * ny, [&](int j, int id) {
        Tile t; t.x = (j % nx) * T; t.y = (j / nx) * T; t.w = std::min(T, l.W - t.x); t.h = std::min(T, l.H - t.y); t.scale = S;
        mergeTile(*tm[id], *l.burst, l.sensor, fl, g, ref, &t);
        for (int y = 0; y < t.h * S; ++y) for (int x = 0; x < t.w * S; ++x) {
            float* q = &o[((size_t) (t.y * S + y) * W + t.x * S + x) * 4];
            q[0] = t.r.row(y)[x]; q[1] = t.g.row(y)[x]; q[2] = t.b.row(y)[x]; q[3] = t.sigma.row(y)[x];
        }
    });
    FILE* f = fopen(argv[4], "wb"); int h[3] = {W, H, ref}; fwrite(h, 4, 3, f); fwrite(o.data(), 4, o.size(), f); fclose(f);
}
