"""Compares versions of the engine on the same bursts.

  compare.py WORKDIR name=binary name=binary …      the first one is the reference
  options: --real DIR (bursts of the phone, .raw + .json, needs --replay name=binary for each), --quick

What it says is how close each version gets to a KNOWN scene (synthetic). It does not say that a phone takes better photos.
With real bursts there is no truth: only what can be told without one (noise in the smoothest places, sharpness, brightness, time).
"""
import argparse, json, os, re, subprocess, sys
import numpy as np, cv2
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
import chart, score
K = np.array([.229, .692, .079], np.float32)
SCENES = {   # name: options of simulate.py
    'dia': '--frames 8x1 --S 1.5e-4 --O 1e-6 --bright 0.5 --seed 11',
    'interior': '--frames 10x1 --S 8e-4 --O 6e-6 --bright 0.25 --seed 12',
    'noche': '--frames 12x1 --S 2.5e-3 --O 3e-5 --bright 0.12 --seed 13',
    'dia, 3 de 8 movidos': '--frames 8x1 --S 1.5e-4 --O 1e-6 --bright 0.5 --seed 14 --soft 2:4,5:6,6:d1.2',
    'interior, 4 de 10 movidos': '--frames 10x1 --S 8e-4 --O 6e-6 --bright 0.25 --seed 15 --soft 2:4,4:3,5:6,8:d1.2',
    'noche, 6 de 12 movidos': '--frames 12x1 --S 2.5e-3 --O 3e-5 --bright 0.12 --seed 16 --soft 1:3,3:5,4:4,7:7,9:d1.2,10:3',
    'algo que pasa': '--frames 8x1 --S 8e-4 --O 6e-6 --bright 0.25 --seed 17 --mover 9',
    'una sola toma': '--frames 1x1 --S 1.5e-4 --O 1e-6 --bright 0.5 --seed 18',
}
LOWER = {'ruido', 'ruido color', 'dE', 'halo', 'brillo', 'ms', 'MB', 'fantasma'}
STEP = {'psnr': .15, 'MTF50': .008, 'MTF50 bajo': .008, 'textura': .015, 'textura baja': .015, 'fibra': .01, 'dientes': .004, 'texto': .004, 'texto bajo': .008, 'ruido': .06, 'ruido color': .06, 'dE': .1, 'halo': .6, 'brillo': .5, 'ms': 150, 'MB': 15, 'fantasma': .15}

def cut(img, n, pad=0):
    x, y, w, h = chart.REGIONS[n]; return img[y + pad:y + h - pad, x + pad:x + w - pad]

def lin(v): return np.where(v <= .04045, v / 12.92, ((np.maximum(v, 0) + .055) / 1.055) ** 2.4)

def mtf50(p, vertical):
    """Slanted edge (ISO 12233): cycles per pixel at half contrast, and overshoot in % of the step."""
    p = lin(p @ K)
    if not vertical: p = p.T
    p = p[8:-8, 8:-8]; h, w = p.shape
    g = np.abs(np.diff(cv2.GaussianBlur(p, (0, 0), 1.0), axis=1)); g[g < g.max() * .15] = 0
    c = (g * (np.arange(w - 1) + .5)).sum(1) / np.maximum(g.sum(1), 1e-9)
    a, b = np.polyfit(np.arange(h), c, 1)
    d = (np.arange(w)[None] - (a * np.arange(h)[:, None] + b)) * np.cos(np.arctan(a))
    q = np.round(d * 4).astype(int); r = 100
    esf = np.array([p[q == i].mean() if (q == i).any() else np.nan for i in range(-r, r + 1)])
    bad = np.isnan(esf); esf[bad] = np.interp(np.flatnonzero(bad), np.flatnonzero(~bad), esf[~bad])
    lo, hi = np.median(esf[:40]), np.median(esf[-40:])
    halo = 100 * max(esf[r:r + 24].max() - hi, lo - esf[r - 24:r].min()) / (hi - lo)
    l = np.diff(esf) * np.hamming(2 * r); m = np.abs(np.fft.rfft(l, 1024)); m /= m[0]; f = np.fft.rfftfreq(1024, .25)
    i = np.argmax(m < .5); return float(f[i - 1] + (f[i] - f[i - 1]) * (m[i - 1] - .5) / (m[i - 1] - m[i])), float(halo)

def texture(a, t):
    """How much of the true texture is there, by frequency (cross spectrum: invented detail and noise do not count)."""
    a, t = a @ K, t @ K; w = np.outer(np.hanning(a.shape[0]), np.hanning(a.shape[1]))
    A, T = np.fft.fft2((a - a.mean()) * w), np.fft.fft2((t - t.mean()) * w)
    f = np.hypot(np.fft.fftfreq(a.shape[0])[:, None], np.fft.fftfreq(a.shape[1])[None]); v = []
    for lo in np.arange(.08, .42, .04):
        s = (f >= lo) & (f < lo + .04); v.append(np.clip((A[s] * np.conj(T[s])).real.sum() / (np.abs(T[s]) ** 2).sum(), 0, 1.3))
    return float(np.mean(np.minimum(v, 1)))

def ncc(a, t):
    hp = lambda v: v - cv2.GaussianBlur(v, (0, 0), 3)
    a, t = hp(a @ K), hp(t @ K); return float((a * t).sum() / np.sqrt((a * a).sum() * (t * t).sum()))

def lab(p):
    m = np.array([[.4865709, .2656677, .1982173], [.2289746, .6917385, .0792869], [0, .0451134, 1.0439444]])
    x = lin(p) @ m.T / np.array([.95047, 1, 1.08883]); f = np.where(x > .008856, np.cbrt(x), 7.787 * x + 16 / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)

def measure(img, d, moving):
    t, _ = score.aligned_truth(d, 1, img); r = {}
    b = score.score(img, t); r['psnr'] = b['psnrY']
    if moving:   # inside the thing that passes and around it
        s = (slice(200, 420), slice(150, 700)); e = np.abs((img - t)[s] @ K); r['fantasma'] = float(100 * (e > .06).mean()); return r
    v, h1 = mtf50(cut(img, 'edge_v'), True); h, h2 = mtf50(cut(img, 'edge_h'), False); r['MTF50'] = (v + h) / 2; r['halo'] = max(h1, h2)
    r['MTF50 bajo'] = mtf50(cut(img, 'edge_low'), True)[0]
    for k, n in (('textura', 'leaves'), ('textura baja', 'leaves_low'), ('fibra', 'fibre')): r[k] = texture(cut(img, n, 6), cut(t, n, 6))
    for k, n in (('texto', 'text'), ('texto bajo', 'text_low'), ('dientes', 'teeth')): r[k] = ncc(cut(img, n, 4), cut(t, n, 4))
    y = [lab(cut(img, n, 12).astype(np.float64)) for n in ('flat_dark', 'flat_mid', 'flat_light')]
    r['ruido'] = float(np.mean([q[..., 0].std() for q in y])); r['ruido color'] = float(np.mean([np.hypot(q[..., 1].std(), q[..., 2].std()) for q in y]))
    A, T = lab(cut(img, 'patches').astype(np.float64)), lab(cut(t, 'patches').astype(np.float64)); w = A.shape[1] // len(chart.PATCHES)
    de = [np.linalg.norm(A[10:-10, i * w + 8:(i + 1) * w - 8].mean((0, 1)) - T[10:-10, i * w + 8:(i + 1) * w - 8].mean((0, 1))) for i in range(len(chart.PATCHES))]
    r['dE'] = float(np.mean(de)); r['brillo'] = float(abs(lab(img.astype(np.float64))[..., 0].mean() - lab(t.astype(np.float64))[..., 0].mean()))
    return r

def run(binary, burst, out, extra=()):
    s = subprocess.run([binary, burst, out, *extra], capture_output=True, text=True).stdout
    g = lambda k: float(m[1]) if (m := re.search(k + r' ([\d.]+)', s)) else float('nan')
    return dict(ms=g('total'), MB=g('memoria'))

def main():
    ap = argparse.ArgumentParser(); ap.add_argument('work'); ap.add_argument('engines', nargs='+'); ap.add_argument('--real'); ap.add_argument('--replay', nargs='*', default=[]); ap.add_argument('--set', default='hdr=0 key=0 regions=0')
    a = ap.parse_args(); os.makedirs(a.work, exist_ok=True); engines = [e.split('=', 1) for e in a.engines]
    png = f'{a.work}/carta.png'
    if not os.path.exists(png): cv2.imwrite(png, chart.make()[..., ::-1])
    total = {n: [] for n, _ in engines}; res = {}
    print('# Comparación de versiones del motor\n\n## 1. Pruebas sintéticas (carta con verdad conocida)\n')
    for name, o in SCENES.items():
        d = f"{a.work}/{re.sub('[^a-z0-9]+', '_', name)}"
        if not os.path.exists(d + '/meta.json'): subprocess.run([sys.executable, f'{HERE}/simulate.py', png, d, '--w', '768', '--h', '576', *o.split()], check=True)
        rows = {}
        for n, b in engines:
            cost = run(b, d, f'{d}/{n}.ppm', a.set.split() + (['ref=0'] if 'mover' in o else [])); rows[n] = {**measure(score.read(f'{d}/{n}.ppm'), d, 'mover' in o), **cost}
        res[name] = rows; keys = list(rows[engines[0][0]])
        print(f'### {name}\n\n| | ' + ' | '.join(n for n, _ in engines) + ' | |\n|---' * 1 + '|---' * len(engines) + '|---|')
        for k in keys:
            v = [rows[n][k] for n, _ in engines]; diff = v[-1] - v[0]; good = -diff if k in LOWER else diff
            word = 'igual' if abs(diff) < STEP[k] else 'mejor' if good > 0 else 'peor'
            print(f'| {k} | ' + ' | '.join(f'{x:.3f}' if abs(x) < 10 else f'{x:.1f}' for x in v) + f' | {word} |')
        print()
    json.dump(res, open(f'{a.work}/resultados.json', 'w'), indent=1)
    if a.real:
        print('## 2. Ráfagas RAW reales (sin verdad)\n\n| ráfaga | versión | ruido en lo más liso | nitidez | brillo |\n|---|---|---|---|---|')
        for f in sorted(x for x in os.listdir(a.real) if x.endswith('.raw')):
            for n, b in (e.split('=', 1) for e in a.replay):
                o = f'{a.work}/{f}.{n}.ppm'; subprocess.run([b, f'{a.real}/{f}', o], capture_output=True)
                y = score.read(o) @ K; q = y[:y.shape[0] // 16 * 16, :y.shape[1] // 16 * 16].reshape(y.shape[0] // 16, 16, -1, 16).std((1, 3))
                print(f'| {f} | {n} | {100 * np.percentile(q, 5):.2f} | {100 * np.std(y - cv2.GaussianBlur(y, (0, 0), 1)):.2f} | {y.mean():.3f} |')
    print('\nMTF50 en ciclos por píxel (0,5 = límite del sensor). textura, fibra, texto y dientes: 1 = idéntico a la escena; el detalle inventado no suma.')

if __name__ == '__main__': main()
