#!/usr/bin/env python3
"""Where the tone curve and the amount of colour of the engine come from (Film in colorspace.h, color.cpp).

usage: learn_look.py SCENES [skip,skip…]      SCENES: directories of raw2burst.py (RAW of one frame + camera.png, the JPEG that the camera made of it)
skip: beginnings of the names to leave out. Some JPEG do not show the same as their RAW (a distorted lens straightened, another framing).

1. One curve from the light of the scene to the screen, the same for every camera, and one exposure for each photo: alternated until they
   settle. Then c·y^n / (y^n + s), the shape of film, is fitted to it.
2. With the brightness made equal, the chroma of the camera against that of the scene, by lightness, next to what the curve would give if
   it acted on each colour by itself. That the two agree is what color.cpp is built on.
"""
import os, sys
import cv2, numpy as np
from scipy.optimize import least_squares

D, SKIP = sys.argv[1], tuple(sys.argv[2].split(',')) if len(sys.argv) > 2 else ()
dec = lambda v: np.where(v <= .04045, v / 12.92, ((v + .055) / 1.055) ** 2.4)
enc = lambda v: np.where(np.clip(v, 0, 1) <= .0031308, np.clip(v, 0, 1) * 12.92, 1.055 * np.clip(v, 0, 1) ** (1 / 2.4) - .055)
A = np.array([[.4122214708, .5363325363, .0514459929], [.2119034982, .6806995451, .1073969566], [.0883024619, .2817188376, .6299787005]])
B = np.array([[.2104542553, .7936177850, -.0040720468], [1.9779984951, -2.4285922050, .4505937099], [.0259040371, .7827717662, -.8086757660]])
oklab = lambda x: np.cbrt(np.maximum(x @ A.T, 0)) @ B.T
Y = np.array([.2126, .7152, .0722])

scenes = {}
for d in sorted(os.listdir(D)):
    j = cv2.imread(f'{D}/{d}/camera.png')
    if j is None or (SKIP and d.startswith(SKIP)): continue
    L = open(f'{D}/{d}/burst.txt').read().split('\n')
    w, h, _, cfa, black, white = [float(v) for v in L[0].split()[:6]]
    w, h = int(w), int(h)
    wb, C = [float(v) for v in L[1].split()], np.array([float(v) for v in L[2].split()]).reshape(3, 3)
    a = (np.fromfile(f'{D}/{d}/frame0.u16', '<u2').reshape(h, w).astype(np.float32) - black) / (white - black)
    rx, ry = {0: (0, 0), 1: (1, 0), 2: (0, 1), 3: (1, 1)}[int(cfa)]
    rgb = np.stack([a[ry::2, rx::2] * wb[0], .5 * (a[ry::2, 1 - rx::2] + a[1 - ry::2, rx::2]), a[1 - ry::2, 1 - rx::2] * wb[3]], -1)
    size = (300, int(300 * h / w))
    s = cv2.resize(np.minimum(rgb, 1.), size, interpolation=cv2.INTER_AREA) @ C.T
    scenes[d] = (np.maximum(s, 0), dec(cv2.resize(j[..., ::-1].astype(np.float32) / 255, size, interpolation=cv2.INTER_AREA)))

q, x0 = np.linspace(.01, .99, 60), np.linspace(-10, 3, 53)
X = [np.log2(np.quantile(s @ Y, q) + 1e-4) for s, _ in scenes.values()]
Z = [enc(np.quantile(j @ Y, q)) for _, j in scenes.values()]
T, G = enc(2 ** x0), np.zeros(len(X))
for _ in range(60):
    steps = np.linspace(-1, 5, 241)
    for i in range(len(X)): G[i] = steps[int(np.argmin([np.abs(np.interp(X[i] + g, x0, T) - Z[i]).mean() for g in steps]))]
    xx, yy, seen = np.concatenate([x + g for x, g in zip(X, G)]), np.concatenate(Z), np.concatenate([x < -.05 for x in X])
    n = np.array([(lambda w: (w * yy).sum() / w.sum() if w.sum() > 1 else np.nan)(np.exp(-.5 * ((xx - x) / .18) ** 2) * seen) for x in x0])
    bad = np.isnan(n)
    n[bad] = np.interp(x0[bad], x0[~bad], n[~bad])
    T = np.maximum.accumulate(n)
    shift = np.interp(.5, T + np.arange(len(T)) * 1e-7, x0) - np.log2(.18)   # 0.18 of light in the middle of the screen: the scale is arbitrary
    T, G = np.interp(x0 + shift, x0, T), G - shift
for i, d in enumerate(scenes): print(f'{d[:26]:26s} exposición {G[i]:+.2f} EV, error {np.abs(np.interp(X[i] + G[i], x0, T) - Z[i]).mean():.3f}')
k = (x0 > -8) & (x0 < .5)
film = lambda p, y: p[2] * y ** p[0] / (y ** p[0] + p[1])
P = least_squares(lambda p: enc(film(p, 2 ** x0[k])) - T[k], (1.3, .3, 1.05)).x
print('curva: n %.4f  s %.5f  c %.4f' % tuple(P))

rows = []
for (d, (s, j)), g in zip(scenes.items(), G):
    y = (s @ Y) + 1e-6
    a, each, b = [cv2.GaussianBlur(oklab(v), (0, 0), 2) for v in (s * (np.clip(film(P, y * 2 ** g), 0, 1) / y)[..., None], np.clip(film(P, np.maximum(s * 2 ** g, 1e-9)), 0, 1), j)]
    C = lambda v: np.hypot(v[..., 1], v[..., 2])
    m = (C(a) > .02) & (np.abs(a[..., 0] - b[..., 0]) < .06) & (b[..., 0] < .95)
    if m.sum() > 200: rows.append(np.stack([C(a)[m], C(b)[m], C(each)[m], a[..., 0][m]], 1)[np.random.default_rng(0).choice(m.sum(), min(m.sum(), 3000), False)])
R = np.concatenate(rows)
print('luminosidad   color de las cámaras   color que da la curva canal por canal   (1 = el de la escena)')
for lo in np.arange(.15, .95, .08):
    m = (R[:, 3] >= lo) & (R[:, 3] < lo + .08)
    if m.sum() > 100: print(f'{lo:.2f}–{lo + .08:.2f}     {np.median(R[m, 1] / R[m, 0]):6.2f} {np.median(R[m, 2] / R[m, 0]):25.2f}')
