"""LR camera simulator v2.

A high-resolution photo is the scene. The sensor sees it through a lens blur and a full-fill pixel
aperture, f times coarser than the photo, so there is real detail above the sensor's Nyquist limit
(as with the binned HP1 behind a sharp lens). Every frame has hand-shake (sub-pixel shift, small
rotation), Bayer sampling, 10-bit quantisation and Poisson-Gaussian noise, and its own exposure.

Writes frame{i}.u16, burst.txt (engine v2), meta.txt/meta.json (engine v1) and truth_x1/x2.npy (linear sRGB).
"""
import argparse, json, os
import numpy as np, cv2

def s2l(v): return np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)

CCM = np.array([[1.62, -0.48, -0.14], [-0.22, 1.51, -0.29], [0.02, -0.58, 1.56]], np.float32)
WB = np.array([2.05, 1.0, 1.0, 1.72], np.float32)
LW, LH = 17, 13

def shading():
    gy, gx = np.mgrid[0:LH, 0:LW].astype(np.float32)
    r2 = ((gx / (LW - 1) - 0.5) ** 2 + (gy / (LH - 1) - 0.5) ** 2) / 0.5
    return np.stack([1 + 0.9 * r2, 1 + 0.7 * r2, 1 + 0.7 * r2, 1 + 0.8 * r2], -1).astype(np.float32)

def load_scene(path, W, H, f, cx, cy, hdr):
    img = cv2.imread(path, cv2.IMREAD_COLOR)[..., ::-1]
    m = 24 * f
    need = (H * f + 2 * m, W * f + 2 * m)
    if img.shape[0] < need[0] or img.shape[1] < need[1]:
        k = max(need[0] / img.shape[0], need[1] / img.shape[1])
        img = cv2.resize(img, None, fx=k * 1.001, fy=k * 1.001, interpolation=cv2.INTER_CUBIC)
    y0 = int((img.shape[0] - need[0]) * cy); x0 = int((img.shape[1] - need[1]) * cx)
    img = img[y0:y0 + need[0], x0:x0 + need[1]].astype(np.float32) / 255
    lin = s2l(img).astype(np.float32)
    if hdr > 0:  # give the photo's highlights real radiance above white
        Y = lin @ np.array([0.2126, 0.7152, 0.0722], np.float32)
        lin = lin * (1 + hdr * np.clip((Y - 0.35) / 0.65, 0, 1) ** 2)[..., None]
    return lin, m

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('scene'); ap.add_argument('out')
    ap.add_argument('--w', type=int, default=1024); ap.add_argument('--h', type=int, default=768)
    ap.add_argument('--f', type=int, default=4)
    ap.add_argument('--frames', default='8x1')       # NxEXPOSURE[@Sscale], comma separated
    ap.add_argument('--S', type=float, default=1.5e-4); ap.add_argument('--O', type=float, default=1e-6)
    ap.add_argument('--bright', type=float, default=0.5)  # sensor exposure of white
    ap.add_argument('--shake', type=float, default=2.0)   # px rms per frame step
    ap.add_argument('--rot', type=float, default=0.03)    # degrees rms
    ap.add_argument('--lens', type=float, default=0.40)
    ap.add_argument('--mover', type=float, default=0.0)   # moving patch speed, sensor px / frame
    ap.add_argument('--blur', type=float, default=0.0)    # per-frame motion blur, sensor px (random dir)
    ap.add_argument('--hdr', type=float, default=0.0)
    ap.add_argument('--soft', default='')                 # frames spoilt one by one: INDEX:LENGTH (hand, sensor px) or INDEX:dSIGMA (focus)
    ap.add_argument('--cx', type=float, default=0.5); ap.add_argument('--cy', type=float, default=0.5)
    ap.add_argument('--seed', type=int, default=1)
    a = ap.parse_args()
    rng = np.random.default_rng(a.seed)
    W, H, f = a.w, a.h, a.f
    scene, m = load_scene(a.scene, W, H, f, a.cx, a.cy, a.hdr)
    os.makedirs(a.out, exist_ok=True)
    np.save(os.path.join(a.out, 'truth_x1.npy'), cv2.resize(scene[m:-m, m:-m], (W, H), interpolation=cv2.INTER_AREA))
    if f % 2 == 0:
        np.save(os.path.join(a.out, 'truth_x2.npy'), cv2.resize(scene[m:-m, m:-m], (2 * W, 2 * H), interpolation=cv2.INTER_AREA))
    specs = []
    for part in a.frames.split(','):
        n, e = part.split('x'); sc = 1.0
        if '@' in e: e, sc = e.split('@')
        specs += [(float(e), float(sc))] * int(n)
    lsc = shading(); inv = np.linalg.inv(CCM).astype(np.float32)
    yy, xx = np.mgrid[0:H, 0:W]
    lmap = np.stack([cv2.remap(lsc[..., c], (xx / (W - 1) * (LW - 1)).astype(np.float32), (yy / (H - 1) * (LH - 1)).astype(np.float32), cv2.INTER_LINEAR) for c in range(4)], -1)
    ph = ((yy & 1) << 1) | (xx & 1)
    pos = np.zeros(2); ang = 0.0; motion = []
    patch = None
    if a.mover > 0:
        ps = 110 * f
        patch = scene[scene.shape[0] // 5:scene.shape[0] // 5 + ps, scene.shape[1] // 5:scene.shape[1] // 5 + ps][::-1, ::-1].copy()
    black, white = 64.0, 1023.0
    for i, (e, sc) in enumerate(specs):
        if i > 0:
            pos = pos * 0.85 + rng.normal(0, a.shake, 2); ang = ang * 0.85 + rng.normal(0, a.rot)
        motion.append([float(pos[0]), float(pos[1]), float(ang)])
        s = scene
        if patch is not None:
            s = scene.copy(); py = scene.shape[0] // 2; px = int(scene.shape[1] * 0.35 + i * a.mover * f)
            s[py:py + patch.shape[0], px:px + patch.shape[1]] = patch
            if i == 0:
                np.save(os.path.join(a.out, 'truth_x1.npy'), cv2.resize(s[m:-m, m:-m], (W, H), interpolation=cv2.INTER_AREA))
                if f % 2 == 0: np.save(os.path.join(a.out, 'truth_x2.npy'), cv2.resize(s[m:-m, m:-m], (2 * W, 2 * H), interpolation=cv2.INTER_AREA))
        c = (scene.shape[1] / 2, scene.shape[0] / 2)
        M = cv2.getRotationMatrix2D(c, ang, 1.0); M[:, 2] += pos * f
        # the scene appears moved by +pos (sensor px) in this frame
        w = s if i == 0 else cv2.warpAffine(s, M, (s.shape[1], s.shape[0]), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_REFLECT)
        if a.blur > 0:
            L = max(1, int(a.blur * f)); th = rng.uniform(0, np.pi); k = np.zeros((2 * L + 1, 2 * L + 1), np.float32)
            cv2.line(k, (int(L - L / 2 * np.cos(th)), int(L - L / 2 * np.sin(th))), (int(L + L / 2 * np.cos(th)), int(L + L / 2 * np.sin(th))), 1)
            w = cv2.filter2D(w, -1, k / k.sum())
        for part in filter(None, a.soft.split(',')):
            k, v = part.split(':')
            if int(k) != i: continue
            if v[0] == 'd': w = cv2.GaussianBlur(w, (0, 0), float(v[1:]) * f); continue
            L = max(1, int(float(v) * f)); th = 0.6 + i; k = np.zeros((2 * L + 1, 2 * L + 1), np.float32)
            cv2.line(k, (int(L - L / 2 * np.cos(th)), int(L - L / 2 * np.sin(th))), (int(L + L / 2 * np.cos(th)), int(L + L / 2 * np.sin(th))), 1)
            w = cv2.filter2D(w, -1, k / k.sum())
        w = cv2.GaussianBlur(w, (0, 0), a.lens * f)[m:-m, m:-m]
        sen = cv2.resize(w, (W, H), interpolation=cv2.INTER_AREA)
        cam = np.maximum(sen.reshape(-1, 3) @ inv.T, 0).reshape(H, W, 3) * a.bright * e
        ch = np.stack([cam[..., 0] / WB[0], cam[..., 1] / WB[1], cam[..., 1] / WB[2], cam[..., 2] / WB[3]], -1) / lmap
        bay = np.take_along_axis(ch, ph[..., None], -1)[..., 0]
        S, O = a.S * sc, a.O * sc * sc
        noisy = bay + rng.normal(0, 1, bay.shape) * np.sqrt(S * bay + O)
        np.clip(np.round(black + np.clip(noisy, -0.06, 1) * (white - black)), 0, white).astype('<u2').tofile(os.path.join(a.out, f'frame{i}.u16'))
    n = len(specs)
    with open(os.path.join(a.out, 'burst.txt'), 'w') as fo:
        fo.write(f'{W} {H} {n} 0 {black} {white} {LW} {LH} {a.bright}\n')
        fo.write(' '.join(map(str, WB.tolist())) + '\n' + ' '.join(map(str, CCM.flatten().tolist())) + '\n' + ' '.join(map(str, lsc.flatten().tolist())) + '\n')
        for e, sc in specs: fo.write(f'{e} {a.S * sc} {a.O * sc * sc}\n')
    with open(os.path.join(a.out, 'meta.txt'), 'w') as fo:
        fo.write(f'{W} {H} {n} {black} {white} {a.S} {a.O} {LW} {LH}\n')
        fo.write(' '.join(map(str, WB.tolist())) + '\n' + ' '.join(map(str, CCM.flatten().tolist())) + '\n' + ' '.join(map(str, lsc.flatten().tolist())) + '\n')
    json.dump(dict(w=W, h=H, bright=a.bright, motion=motion, specs=specs, S=a.S, O=a.O, args=vars(a)), open(os.path.join(a.out, 'meta.json'), 'w'))

main()
