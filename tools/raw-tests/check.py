"""Regression checks for the LR RAW engine. Exit code 1 on any failure."""
import sys, numpy as np
sys.path.insert(0, __import__('os').path.dirname(__file__))
from eval import read_ppm, truth_p3, baseline, score

T = sys.argv[1]  # work dir with bursts and outputs
fails = []
def check(name, ok, detail):
    print(("OK   " if ok else "FAIL ") + f"{name}: {detail}")
    if not ok: fails.append(name)

t, m = truth_p3(f'{T}/b_clean')
p, s = score(read_ppm(f'{T}/clean1.ppm'), t)
check('fidelidad sin ruido (demosaico + color)', p >= 38.5, f'{p:.2f} dB (mín 38.5)')

t, m = truth_p3(f'{T}/b_day')
p1, _ = score(read_ppm(f'{T}/day1.ppm'), t); p8, s8 = score(read_ppm(f'{T}/day8.ppm'), t)
check('fusión de 8 cuadros mejora al de 1', p8 >= p1 + 2.0 and p8 >= 36.5, f'1 cuadro {p1:.2f} dB → 8 cuadros {p8:.2f} dB')
pb, _ = score(baseline(f'{T}/b_day', m), t)
check('supera al revelado básico', p8 >= pb + 3.0, f'básico {pb:.2f} dB, LR {p8:.2f} dB')

t, m = truth_p3(f'{T}/b_night')
_, sb = score(baseline(f'{T}/b_night', m), t); _, sn = score(read_ppm(f'{T}/night12.ppm'), t)
check('noche: 12 cuadros', sn >= 0.6 and sn >= sb + 0.4, f'SSIM básico {sb:.3f} → LR {sn:.3f}')

t, m = truth_p3(f'{T}/b_motion')
o = read_ppm(f'{T}/motion8.ppm')
H, W = m['h'], m['w']
reg = (slice(H // 3 - 10, H // 3 + 90), slice(W // 3, W // 3 + 200))
mse = np.mean((o[reg] - t[reg]) ** 2); pr = 10 * np.log10(1 / mse)
check('sin fantasmas con objeto en movimiento', pr >= 30, f'{pr:.2f} dB en la zona del objeto (mín 30)')

a, b = read_ppm(f'{T}/rot0.ppm'), read_ppm(f'{T}/rot90.ppm')
diff = np.abs(np.rot90(a, k=-1) - b).max() if np.rot90(a, k=-1).shape == b.shape else 1
check('rotación 90° horaria', diff <= 1.5 / 255, f'diferencia máx {diff * 255:.1f} niveles (tramado)')
c = read_ppm(f'{T}/crop.ppm')
check('recorte 9:16 centrado', abs(c.shape[0] / c.shape[1] - 16 / 9) < 0.01, f'{c.shape[1]}×{c.shape[0]}')

# skin tone: hue must not drift in Vivid, chroma boost capped
dec = lambda v: np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)
P3X = np.array([[0.4865709, 0.2656677, 0.1982173], [0.2289746, 0.6917385, 0.0792869], [0, 0.0451134, 1.0439444]])
M1 = np.array([[0.8189330101, 0.3618667424, -0.1288597137], [0.0329845436, 0.9293118715, 0.0361456387], [0.0482003018, 0.2643662691, 0.6338517070]])
M2 = np.array([[0.2104542553, 0.7936177850, -0.0040720468], [1.9779984951, -2.4285922050, 0.4505937099], [0.0259040371, 0.7827717662, -0.8086757660]])
def hc(img):
    L = np.cbrt(np.clip(dec(img[200:300, 420:520]).reshape(-1, 3) @ P3X.T @ M1.T, 0, None)) @ M2.T
    return np.degrees(np.arctan2(L[:, 2].mean(), L[:, 1].mean())), np.hypot(L[:, 1], L[:, 2]).mean()
t, _ = truth_p3(f'{T}/b_day')
h0, c0 = hc(t); h1, c1 = hc(read_ppm(f'{T}/vivid.ppm'))
check('piel estable en Vivid', abs(h1 - h0) <= 3 and c1 <= c0 * 1.25, f'tono {h0:.1f}° → {h1:.1f}°, croma ×{c1 / c0:.2f}')
_, cn = hc(read_ppm(f'{T}/day8.ppm'))
v = read_ppm(f'{T}/vivid.ppm'); n = read_ppm(f'{T}/day8.ppm')
sat = lambda x: (x.max(-1) - x.min(-1)).mean()
check('Vivid más saturado que neutro', sat(v) > sat(n) * 1.08, f'saturación media {sat(n):.3f} → {sat(v):.3f}')

t, _ = truth_p3(f'{T}/b_day')
mu, mo, mt = read_ppm(f'{T}/ae_under.ppm').mean(), read_ppm(f'{T}/ae_ok.ppm').mean(), t.mean()
check('exposición automática recupera ráfaga 4× subexpuesta', abs(mu - mt) <= 0.06, f'original {mt:.3f}, recuperada {mu:.3f}')
check('exposición correcta no queda oscura', mo >= mt - 0.01 and mo <= mt + 0.10, f'original {mt:.3f}, LR {mo:.3f}')

print(f"\n{len(fails)} fallas" if fails else "\nTodas las pruebas del motor pasaron")
sys.exit(1 if fails else 0)
