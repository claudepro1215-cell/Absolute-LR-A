#!/usr/bin/env python3
"""Real RAW (DNG of any phone) → the burst format of this lab, so that the engine is judged on what a real sensor gave.

    dng2burst.py out_dir frame0.dng [frame1.dng …] [--crop x y w h]

Colour comes from the matrices of the DNG (both illuminants, interpolated by the as-shot white, as the specification says).
Noise: the NoiseProfile of the file, or if it has none, measured on the file itself (variance against level, flat places).
"""
import argparse, json, os
import numpy as np, tifffile

T = dict(make=271, model=272, exposure=33434, iso=34855, cfa=33422, black=50714, blackrep=50713, white=50717, cm1=50721, cm2=50722,
         cal1=50723, cal2=50724, neutral=50728, ill1=50778, ill2=50779, fm1=50964, fm2=50965, noise=51041, op3=51022, orient=274, active=50829)
TEMP = {17: 2856, 21: 6504, 20: 5503, 23: 5003, 1: 5500, 3: 2856, 10: 6500, 11: 7500, 18: 4874, 19: 6774, 22: 7504, 24: 3200}
SRGB_D50 = np.array([[3.1338561, -1.6168667, -0.4906146], [-0.9787684, 1.9161415, 0.0334540], [0.0719453, -0.2289914, 1.4052427]])


def f(v):
    a = np.array(v, dtype=float).ravel()
    return a


def rat(v, n=None):
    a = f(v)
    if n and a.size == 2 * n: a = a[0::2] / a[1::2]
    return a


def xy_of(neutral, cms, temps):
    """As-shot white in xy, solved with the colour matrices (they are XYZ → camera and depend on the white itself)."""
    xy = np.array([0.3457, 0.3585])
    for _ in range(30):
        cm = mix(cms, temps, cct(xy))
        X = np.linalg.solve(cm, neutral); new = X[:2] / X.sum()
        if np.abs(new - xy).max() < 1e-6: break
        xy = 0.5 * xy + 0.5 * new
    return xy


def cct(xy):
    n = (xy[0] - 0.3320) / (0.1858 - xy[1])
    return float(np.clip(449 * n ** 3 + 3525 * n ** 2 + 6823.3 * n + 5520.33, 1700, 15000))


def mix(ms, temps, t):
    if ms[1] is None: return ms[0]
    a, b = temps; g = np.clip((1 / t - 1 / b) / (1 / a - 1 / b), 0, 1) if a != b else 0
    return g * ms[0] + (1 - g) * ms[1]


def lens_map(blob, W, H):
    """GainMap opcodes of OpcodeList3/2 → one map of 4 interleaved gains; None if absent."""
    import struct
    if blob is None: return None
    n, = struct.unpack('>I', blob[:4]); p = 4; maps = {}
    for _ in range(n):
        i, _v, _f, size = struct.unpack('>4I', blob[p:p + 16]); d = blob[p + 16:p + 16 + size]; p += 16 + size
        if i != 9: continue
        top, left, _b, _r, plane, planes, rp, cp, mv, mh = struct.unpack('>10I', d[:40]); mp, = struct.unpack('>I', d[72:76])
        g = np.frombuffer(d[76:76 + 4 * mv * mh * mp], '>f4').reshape(mv, mh, mp)[..., 0]
        maps[(top % 2, left % 2)] = g
    return maps or None


def measure_noise(raws, black, white):
    """var = S·x + O from differences of consecutive frames (or neighbours in one frame) in the flattest blocks."""
    x, v = [], []
    a = (raws[0].astype(np.float32) - black) / (white - black)
    for c in ((0, 0), (0, 1), (1, 0), (1, 1)):
        p = a[c[0]::2, c[1]::2]; h, w = (p.shape[0] // 16) * 16, (p.shape[1] // 16) * 16; p = p[:h, :w]
        # third-order difference: insensitive to gradients
        d = (p[:, 3:] - 3 * p[:, 2:-1] + 3 * p[:, 1:-2] - p[:, :-3]) / np.sqrt(20); d = d[:, :w - 16]; q = p[:, :w - 16]
        B = lambda z: z.reshape(h // 16, 16, -1, 16).swapaxes(1, 2).reshape(-1, 256)
        x.append(B(q).mean(1)); v.append(B(d).var(1))
    x, v = np.concatenate(x), np.concatenate(v); ok = (x > 0) & (x < .6); x, v = x[ok], v[ok]
    e = np.quantile(x, np.linspace(0, 1, 25)); X, Y = [], []
    for lo, hi in zip(e[:-1], e[1:]):
        m = (x >= lo) & (x <= hi)
        if m.sum() > 40: X.append(x[m].mean()); Y.append(np.quantile(v[m], .10) * 1.13)
    A = np.stack([X, np.ones(len(X))], 1); w_ = 1 / np.maximum(Y, 1e-9)
    s, o = np.linalg.lstsq(A * w_[:, None], np.array(Y) * w_, rcond=None)[0]
    return max(s, 1e-6), max(o, 1e-9)


def read(path):
    with tifffile.TiffFile(path) as t:
        pages = [t.pages[0]] + list(t.pages[0].pages or [])
        raw = max((p for p in pages if p.photometric in (32803, 34892)), key=lambda p: p.imagewidth * p.imagelength)
        tag = {}
        for p in (t.pages[0], raw):
            for k, c in T.items():
                if c in p.tags: tag[k] = p.tags[c].value
        ex = t.pages[0].tags.get(34665)
        if ex is not None and isinstance(ex.value, dict):
            tag.setdefault('exposure', ex.value.get('ExposureTime')); tag.setdefault('iso', ex.value.get('ISOSpeedRatings') or ex.value.get('PhotographicSensitivity'))
        return raw.asarray(), tag


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('out'); ap.add_argument('dng', nargs='+'); ap.add_argument('--crop', type=int, nargs=4); ap.add_argument('--no-lsc', action='store_true')
    a = ap.parse_args(); os.makedirs(a.out, exist_ok=True)
    raws, tags = zip(*[read(p) for p in a.dng]); g = tags[0]
    H, W = raws[0].shape
    cfa = {(0, 1, 1, 2): 0, (1, 0, 2, 1): 1, (1, 2, 0, 1): 2, (2, 1, 1, 0): 3}[tuple(int(v) for v in np.frombuffer(g['cfa'], np.uint8)) if isinstance(g['cfa'], bytes) else tuple(g['cfa'])]
    bl = rat(g.get('black', 0)); n = int(np.prod(g.get('blackrep', (1, 1)))); bl = bl[0::2] / bl[1::2] if bl.size == 2 * n and n > 1 or bl.size == 2 and n == 1 else bl
    black = np.resize(bl, 4); white = float(f(g['white'])[0])
    neutral = rat(g['neutral'], 3); wb = 1 / neutral; wb /= wb[1]
    m = lambda k: None if k not in g else rat(g[k], 9).reshape(3, 3)
    temps = [TEMP.get(int(g.get('ill1', 21)), 6504), TEMP.get(int(g.get('ill2', 21)), 6504)]
    cal = [m('cal1'), m('cal2')]; cal = [np.eye(3) if c is None else c for c in cal]
    cms = [cal[0] @ m('cm1'), None if m('cm2') is None else cal[1] @ m('cm2')]
    xy = xy_of(neutral, cms, temps); t = cct(xy)
    if m('fm1') is not None:   # forward matrices take balanced colour to D50
        fm = mix([m('fm1'), m('fm2')], temps, t); fm = fm / (fm.sum(1) / np.array([.9642, 1, .8251]))[:, None]
        ccm = SRGB_D50 @ fm
    else:
        cm = mix(cms, temps, t); inv = np.linalg.inv(cm)       # camera → XYZ of the scene white, then Bradford to D65
        Xw = inv @ neutral; Xw /= Xw[1]; B = np.array([[.8951, .2664, -.1614], [-.7502, 1.7135, .0367], [.0389, -.0685, 1.0296]])
        D = np.linalg.inv(B) @ np.diag((B @ np.array([.95047, 1, 1.08883])) / (B @ Xw)) @ B
        ccm = np.array([[3.2404542, -1.5371385, -.4985314], [-.9692660, 1.8760108, .0415560], [.0556434, -.2040259, 1.0572252]]) @ D @ inv @ np.diag(neutral)
        ccm /= ccm.sum(1, keepdims=True)
    x, y, w, h = a.crop or (0, 0, W & ~15, H & ~15)
    lsc = None if a.no_lsc else lens_map(g.get('op3'), W, H)
    exps = [float(np.divide(*e['exposure'])) if isinstance(e['exposure'], tuple) else float(e['exposure']) for e in tags]
    isos = [float(np.ravel(e['iso'])[0]) if e.get('iso') is not None else 100. for e in tags]
    e0 = exps[0] * isos[0]
    S, O = measure_noise(raws, black[0], white)
    np_ = g.get('noise'); declared = None if np_ is None else [float(v) for v in f(np_)[:2]]
    if lsc:
        gm = np.stack([lsc[(k // 2, k % 2)] for k in range(4)], -1); ph = [(0, 1, 2, 3), (1, 0, 3, 2), (2, 3, 0, 1), (3, 2, 1, 0)][cfa]; gm = gm[..., list(ph)]
    else: gm = np.ones((2, 2, 4))
    with open(f'{a.out}/burst.txt', 'w') as q:
        q.write(f'{w} {h} {len(raws)} {cfa} {black[0]} {white} {gm.shape[1]} {gm.shape[0]} 1\n{wb[0]} {wb[1]} {wb[1]} {wb[2]}\n' + ' '.join(f'{v:.6f}' for v in ccm.ravel()) + '\n')
        q.write(' '.join(f'{v:.5f}' for v in gm.ravel()) + '\n')
        for e, i in zip(exps, isos): q.write(f'{e * i / e0:.5f} {S * i / isos[0]:.4e} {O * (i / isos[0]) ** 2:.4e}\n')
    for i, r in enumerate(raws): r[y:y + h, x:x + w].astype('<u2').tofile(f'{a.out}/frame{i}.u16')
    info = dict(camera=f"{g.get('make')} {g.get('model')}", size=[w, h], full=[W, H], exposure=exps, iso=isos, wb=wb.tolist(), cct=t, ccm=ccm.round(3).tolist(), noise_measured=[S, O], noise_declared=declared, lens_map=bool(lsc), orientation=int(g.get('orient', 1)))
    json.dump(info, open(f'{a.out}/meta.json', 'w'), indent=1); print(json.dumps(info))


if __name__ == '__main__': main()
