"""Test chart for the lab: chart.py out.png. 768×576 sensor px at the ×4 of simulate.py. The regions are in REGIONS (sensor px)."""
import sys
import numpy as np, cv2
F, W, H = 4, 768, 576
M = 24  # border that simulate.py uses up
REGIONS = dict(
    edge_v=(40, 40, 96, 96), edge_h=(152, 40, 96, 96), edge_low=(264, 40, 96, 96), leaves=(40, 168, 200, 180), leaves_low=(264, 168, 200, 180),
    text=(400, 40, 330, 96), text_low=(490, 168, 240, 180), flat_dark=(40, 376, 80, 70), flat_mid=(136, 376, 80, 70), flat_light=(232, 376, 80, 70),
    fibre=(330, 376, 180, 70), teeth=(530, 376, 200, 70), patches=(40, 470, 690, 70))
PATCHES = [(116, 81, 67), (199, 147, 129), (91, 122, 156), (90, 108, 64), (224, 124, 47), (68, 91, 170), (198, 82, 97), (159, 189, 63), (230, 162, 39), (56, 149, 72), (232, 199, 31), (120, 120, 121)]

def leaves(w, h, lo, hi, rng):
    """Dead leaves: discs of many sizes that cover each other. Its spectrum is like that of real texture and has no phase to guess."""
    a = np.full((h, w, 3), (lo + hi) / 2, np.float32)
    for _ in range(26000):
        r = 3.0 / (rng.uniform(0.0025, 1) ** 0.5)
        v = rng.uniform(lo, hi) + rng.uniform(-6, 6, 3)
        cv2.circle(a, (int(rng.uniform(0, w) * 8), int(rng.uniform(0, h) * 8)), int(r * 8), v.tolist(), -1, cv2.LINE_AA, 3)
    return a

def make():
    rng = np.random.default_rng(5)
    a = np.full(((H + 2 * M) * F, (W + 2 * M) * F, 3), 118, np.float32)
    def at(n):
        x, y, w, h = REGIONS[n]; return a[(y + M) * F:(y + M + h) * F, (x + M) * F:(x + M + w) * F]
    def edge(n, lo, hi, vertical):
        p = at(n); h, w = p.shape[:2]; yy, xx = np.mgrid[0:h, 0:w]; t = np.tan(np.radians(5))
        d = (xx - w / 2 + (yy - h / 2) * t) if vertical else (yy - h / 2 + (xx - w / 2) * t)
        p[:] = (lo + (hi - lo) * np.clip(d + 0.5, 0, 1))[..., None]
    edge('edge_v', 60, 200, True); edge('edge_h', 60, 200, False); edge('edge_low', 105, 140, True)
    for n, lo, hi in (('leaves', 40, 210), ('leaves_low', 95, 140)):
        p = at(n); p[:] = leaves(p.shape[1], p.shape[0], lo, hi, rng)
    def text(n, paper, ink, sizes):
        p = at(n); p[:] = paper; y = 0
        img = p.astype(np.uint8); s = 'LR 2741 Hamburgo xceao fibra 0869 RSB Ilti mnu'
        for z in sizes:  # height of capitals, sensor px
            k = z * F / 22.0; y += int(z * F * 1.75)
            if y > p.shape[0] - 8: break
            cv2.putText(img, s, (12, y), cv2.FONT_HERSHEY_SIMPLEX, k, ink, max(1, int(round(z * F / 8))), cv2.LINE_AA)
        p[:] = img
    text('text', (225, 225, 222), (35, 35, 38), (5, 7, 9, 12, 16)); text('text_low', (128, 128, 126), (100, 100, 102), (6, 8, 10, 12, 14, 18, 22))
    for n, v in (('flat_dark', 45), ('flat_mid', 118), ('flat_light', 205)): at(n)[:] = v
    p = at('fibre'); p[:] = (92, 100, 118); img = p.copy()
    for _ in range(5200):
        x, y, t, L = rng.uniform(0, p.shape[1]), rng.uniform(0, p.shape[0]), rng.normal(0.6, 0.5), rng.uniform(20, 90); c = rng.normal(0, 15)
        cv2.line(img, (int(x), int(y)), (int(x + L * np.cos(t)), int(y + L * np.sin(t))), (92 + c, 100 + c, 118 + c), int(rng.integers(2, 5)), cv2.LINE_AA)
    p[:] = img
    p = at('teeth'); p[:] = (120, 60, 58); img = p.copy()
    for r in range(3):
        n = 10 + 6 * r; w = p.shape[1] / n
        for i in range(n):
            v = 214 + (i % 3) * 5; c = (int((i + 0.5) * w), int((r + 0.5) * p.shape[0] / 3))
            cv2.ellipse(img, c, (int(w * 0.49), int(p.shape[0] / 3 * 0.42)), 0, 0, 360, (v, v - 6, v - 22), -1, cv2.LINE_AA)
    p[:] = img
    p = at('patches'); w = p.shape[1] // len(PATCHES)
    for i, c in enumerate(PATCHES): p[:, i * w:(i + 1) * w] = c
    return np.clip(a + 0.5, 0, 255).astype(np.uint8)

if __name__ == '__main__': cv2.imwrite(sys.argv[1], make()[..., ::-1])
