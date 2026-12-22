"""Training pairs for LRNet: what the engine's merge really produces → the clean scene.

Scenes are CC0 photos plus procedural charts (dead leaves, text, lines). Each one is seen by a simulated sensor
(lens blur, hand shake, Bayer, 10 bits, Poisson-Gaussian noise, 1 to 12 frames, sometimes short exposures) and merged by
LR Fusion 2 itself (merge_dump), so the network learns to fix exactly the residue of this engine.

usage: make_pairs.py PHOTOS_DIR OUT_DIR COUNT MERGE_DUMP_BINARY
"""
import sys, os, glob, subprocess, numpy as np, cv2
from multiprocessing import Process
W, H = 640, 480
C = 0.01
def s2l(v): return np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)
def vst(x): return np.sqrt(np.maximum(x, -0.9 * C) + C) / np.sqrt(1 + C)
BASE = np.array([[1.62, -0.48, -0.14], [-0.22, 1.51, -0.29], [0.02, -0.58, 1.56]], np.float32)
def procedural(rng, w, h, palette):
    im = np.zeros((h, w, 3), np.uint8); im[:] = palette[rng.integers(len(palette))]
    kind = rng.integers(4)
    if kind <= 1:  # dead leaves with texture
        for _ in range(2600):
            r = int(min(6 * rng.pareto(1.6) + 5, 420)); x, y = rng.integers(w), rng.integers(h); c = palette[rng.integers(len(palette))].tolist()
            if rng.random() < 0.5: cv2.ellipse(im, (int(x), int(y)), (r, max(2, int(r * rng.uniform(.2, 1)))), float(rng.uniform(0, 180)), 0, 360, c, -1, cv2.LINE_AA)
            else:
                a = np.sort(rng.uniform(0, 2 * np.pi, rng.integers(3, 7))); p = np.stack([x + r * np.cos(a), y + r * np.sin(a)], -1).astype(np.int32); cv2.fillPoly(im, [p], c, cv2.LINE_AA)
    elif kind == 2:  # text and signs
        for _ in range(420):
            s = ''.join(chr(rng.integers(33, 122)) for _ in range(rng.integers(3, 14))); x, y = int(rng.integers(-60, w)), int(rng.integers(0, h)); k = float(rng.uniform(.5, 4.5))
            c = palette[rng.integers(len(palette))].tolist()
            if rng.random() < 0.25: cv2.rectangle(im, (x, y), (x + int(rng.integers(100, 700)), y + int(rng.integers(40, 260))), palette[rng.integers(len(palette))].tolist(), -1)
            cv2.putText(im, s, (x, y), int(rng.integers(0, 8)), k, c, int(max(1, k * rng.uniform(.8, 2.5))), cv2.LINE_AA)
    else:  # lines, grids, facades
        for _ in range(70):
            x, y = int(rng.integers(w)), int(rng.integers(h)); ww, hh = int(rng.integers(150, 900)), int(rng.integers(150, 900)); c1, c2 = palette[rng.integers(len(palette))], palette[rng.integers(len(palette))]
            st = int(rng.integers(5, 40)); g = np.zeros((hh, ww, 3), np.uint8); g[:] = c1
            if rng.random() < .5: g[:, ::1][:, (np.arange(ww) // st) % 2 == 0] = c2
            else: g[(np.arange(hh) // st) % 2 == 0] = c2
            if rng.random() < .4: g[(np.arange(hh) % (st * 3)) < 3] = c1
            M = cv2.getRotationMatrix2D((ww / 2, hh / 2), float(rng.uniform(-40, 40)), 1); M[:, 2] += (x - ww / 2, y - hh / 2)
            m = cv2.warpAffine(np.full((hh, ww), 255, np.uint8), M, (w, h)); q = cv2.warpAffine(g, M, (w, h), flags=cv2.INTER_LINEAR); a = m[..., None] / 255.0; im = (im * (1 - a) + q * a).astype(np.uint8)
    g = cv2.resize(rng.normal(0, 1, (h // 3, w // 3)).astype(np.float32), (w, h), interpolation=cv2.INTER_CUBIC) * rng.uniform(0, 9)
    return np.clip(cv2.GaussianBlur(im, (0, 0), 0.6).astype(np.float32) + g[..., None], 0, 255).astype(np.uint8)
def one(k, files, out, tmp, dump):
    rng = np.random.default_rng(90000 + k)
    f = int(rng.choice([3, 4])); m = 16 * f; nw, nh = W * f + 2 * m, H * f + 2 * m
    path = files[k % len(files)]
    src = cv2.imread(path)[..., ::-1]
    if k % 4 == 3:
        src = procedural(rng, nw, nh, src.reshape(-1, 3)[rng.integers(0, src.shape[0] * src.shape[1], 64)])
    if src.shape[0] < nh or src.shape[1] < nw:
        q = max(nh / src.shape[0], nw / src.shape[1]) * 1.001; src = cv2.resize(src, None, fx=q, fy=q, interpolation=cv2.INTER_CUBIC)
    y, x = int(rng.integers(0, src.shape[0] - nh + 1)), int(rng.integers(0, src.shape[1] - nw + 1))
    lin = s2l(src[y:y + nh, x:x + nw].astype(np.float32) / 255).astype(np.float32)
    lin *= rng.uniform(0.6, 1.1)
    if rng.random() < 0.35:
        Y = lin @ np.array([.2126, .7152, .0722], np.float32); lin = lin * (1 + rng.uniform(1, 5) * np.clip((Y - .35) / .65, 0, 1) ** 2)[..., None]
    night = k % 2 == 1; S = float(np.exp(rng.uniform(np.log(1.2e-3), np.log(1.6e-2)))) if night else float(np.exp(rng.uniform(np.log(6e-5), np.log(2.5e-3)))); O = 1e-6 * (S / 1.5e-4) ** rng.uniform(1.1, 1.6)
    bright = float(np.exp(rng.uniform(np.log(0.03), np.log(0.5)))) if night else float(rng.uniform(.25, .85))
    n = int(rng.choice([1, 2, 3, 4, 6, 8, 10, 12], p=[.06, .06, .08, .12, .18, .25, .15, .10])); shake = float(rng.uniform(.3, 2.5)); lens = float(rng.uniform(.28, .52))
    ev = [1.0] * n
    if n >= 4 and rng.random() < 0.3:
        for j in range(n - int(rng.integers(1, 4)), n): ev[j] = 0.25
    ccm = BASE + rng.normal(0, .06, (3, 3)).astype(np.float32); ccm /= ccm.sum(1, keepdims=True); inv = np.linalg.inv(ccm).astype(np.float32)
    wb = np.array([rng.uniform(1.4, 2.6), 1, 1, rng.uniform(1.3, 2.5)], np.float32)
    cam_hi = np.maximum(lin.reshape(-1, 3) @ inv.T, 0).reshape(lin.shape).astype(np.float32)
    yy, xx = np.mgrid[0:H, 0:W]; ph = ((yy & 1) << 1) | (xx & 1)
    pos = np.zeros(2); ang = 0.0; Ms = []
    mover = rng.random() < 0.15 and n > 2
    for i in range(n):
        if i: pos = pos * .85 + rng.normal(0, shake, 2); ang = ang * .85 + rng.normal(0, .03)
        M = cv2.getRotationMatrix2D((nw / 2, nh / 2), ang, 1.0); M[:, 2] += pos * f; Ms.append(M)
        s = cam_hi
        if mover:
            s = cam_hi.copy(); p = 90 * f; px = int(nw * .3 + i * 6 * f); s[nh // 2:nh // 2 + p, px:px + p] = cam_hi[50:50 + p, 50:50 + p]
            if i == 0: pass
        w = s if i == 0 else cv2.warpAffine(s, M, (nw, nh), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
        w = cv2.GaussianBlur(w, (0, 0), lens * f)[m:-m, m:-m]
        sen = cv2.resize(w, (W, H), interpolation=cv2.INTER_AREA) * (bright * ev[i])
        ch = np.stack([sen[..., 0] / wb[0], sen[..., 1], sen[..., 1], sen[..., 2] / wb[3]], -1); bay = np.take_along_axis(ch, ph[..., None], -1)[..., 0]
        z = bay + rng.normal(0, 1, bay.shape) * np.sqrt(S * bay + O)
        np.clip(np.round(64 + np.clip(z, -.06, 1) * 959), 0, 1023).astype('<u2').tofile(f'{tmp}/frame{i}.u16')
    with open(f'{tmp}/burst.txt', 'w') as fo:
        fo.write(f'{W} {H} {n} 0 64 1023 0 0 {bright}\n' + ' '.join(map(str, wb.tolist())) + '\n' + ' '.join(map(str, ccm.flatten().tolist())) + '\n\n')
        for e in ev: fo.write(f'{e} {S} {O}\n')
    subprocess.check_call([dump, tmp, '0', '1', f'{tmp}/o.f32', '0.6'], env=dict(os.environ), stdout=subprocess.DEVNULL)
    hd = np.fromfile(f'{tmp}/o.f32', np.int32, 3); q = np.fromfile(f'{tmp}/o.f32', np.float32, offset=12).reshape(H, W, 4); ref = int(hd[2])
    s = cam_hi
    if mover:
        s = cam_hi.copy(); p = 90 * f; px = int(nw * .3 + ref * 6 * f); s[nh // 2:nh // 2 + p, px:px + p] = cam_hi[50:50 + p, 50:50 + p]
    t = s if ref == 0 else cv2.warpAffine(s, Ms[ref], (nw, nh), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
    t = cv2.resize(t[m:-m, m:-m], (W, H), interpolation=cv2.INTER_AREA)
    g = 1 / bright; t = np.minimum(t, 1.0 / wb.max() * 0 + 1.6 / (0.55 * bright) if min(ev) == 1.0 else 1e9)
    clip = (q[..., 1] * 1.0 > 0.9) if min(ev) == 1.0 else (q[..., 1] > 3.4)   # nothing to learn where the sensor saturated
    x_ = vst(q[..., :3] * g); sg = q[..., 3] * g / (2 * np.sqrt(np.maximum(q[..., 1] * g, 0) + C)) / np.sqrt(1 + C); y_ = vst(t)
    bad = cv2.dilate((clip | (np.abs(x_ - y_).max(-1) > 0.5)).astype(np.uint8), np.ones((5, 5), np.uint8))
    np.savez(f'{out}/p{k:04d}.npz', x=np.concatenate([x_, sg[..., None]], -1).astype(np.float16), y=y_.astype(np.float16), bad=bad, meta=np.array([S, bright, n, lens, f, wb[0], wb[3]]))
def worker(i, n, total, files, out, dump):
    cv2.setNumThreads(1); tmp = f'/dev/shm/tq{i}'; os.makedirs(tmp, exist_ok=True)
    for k in range(i, total, n):
        if os.path.exists(f'{out}/p{k:04d}.npz'): continue
        try: one(k, files, out, tmp, dump)
        except Exception as e: print(k, repr(e)[:200], flush=True)
if __name__ == '__main__':
    photos, out, total, dump = sys.argv[1], sys.argv[2], int(sys.argv[3]), os.path.abspath(sys.argv[4])
    os.makedirs(out, exist_ok=True)
    files = sorted(glob.glob(os.path.join(photos, '*.jpg')))
    jobs = os.cpu_count() or 2
    ps = [Process(target=worker, args=(i, jobs, total, files, out, dump)) for i in range(jobs)]
    [p.start() for p in ps]; [p.join() for p in ps]
    print(len(files), 'scenes,', len(os.listdir(out)), 'pairs')
