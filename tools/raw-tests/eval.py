"""Compares engine output (8-bit Display P3) with the ground truth; also a naive single-frame
bilinear pipeline as a baseline. Prints PSNR / SSIM (higher is better) on the central 90 %."""
import sys, json, os
import numpy as np
from skimage.metrics import structural_similarity as ssim

S2P3 = np.array([[0.8224621, 0.1775380, 0.0], [0.0331941, 0.9668058, 0.0], [0.0170827, 0.0723974, 0.9105199]])

def enc(v):
    v = np.clip(v, 0, 1)
    return np.where(v <= 0.0031308, 12.92 * v, 1.055 * v ** (1 / 2.4) - 0.055)

def read_ppm(p):
    with open(p, 'rb') as f:
        assert f.readline().strip() == b'P6'
        w, h = map(int, f.readline().split()); f.readline()
        return np.frombuffer(f.read(), np.uint8).reshape(h, w, 3).astype(np.float32) / 255

def truth_p3(d):
    m = json.load(open(os.path.join(d, 'meta.json')))
    t = np.fromfile(os.path.join(d, 'truth.f32'), np.float32).reshape(m['h'], m['w'], 3)
    return enc(t @ S2P3.T), m

def baseline(d, m):
    """single frame, bilinear demosaic, shading + WB + matrix, no denoise"""
    W, H = m['w'], m['h']
    raw = np.fromfile(os.path.join(d, 'frame0.u16'), '<u2').reshape(H, W).astype(np.float32)
    v = (raw - m['black']) / (m['white'] - m['black'])
    lsc = np.array(m['lsc'], np.float32).reshape(m['lscH'], m['lscW'], 4)
    from skimage.transform import resize
    g = [resize(lsc[..., c], (H, W), order=1) for c in range(4)]
    wb = m['wb']
    yy, xx = np.mgrid[0:H, 0:W]
    R = np.zeros((H, W)); G = np.zeros((H, W)); B = np.zeros((H, W))
    mR = (yy % 2 == 0) & (xx % 2 == 0); mB = (yy % 2 == 1) & (xx % 2 == 1)
    mG1 = (yy % 2 == 0) & (xx % 2 == 1); mG2 = (yy % 2 == 1) & (xx % 2 == 0)
    R[mR] = (v * g[0] * wb[0])[mR]; B[mB] = (v * g[3] * wb[3])[mB]
    G[mG1] = (v * g[1] * wb[1])[mG1]; G[mG2] = (v * g[2] * wb[2])[mG2]
    from scipy.ndimage import convolve
    kG = np.array([[0, 1, 0], [1, 4, 1], [0, 1, 0]]) / 4.0
    kRB = np.array([[1, 2, 1], [2, 4, 2], [1, 2, 1]]) / 4.0
    rgb = np.stack([convolve(R, kRB), convolve(G, kG), convolve(B, kRB)], -1)
    ccm = np.array(m['ccm']).reshape(3, 3)
    lin = rgb @ ccm.T / m['exposure']
    return enc(np.clip(lin, 0, None) @ S2P3.T)

def score(a, b):
    h, w = a.shape[:2]; y0, x0 = h // 20, w // 20
    a = a[y0:h - y0, x0:w - x0]; b = b[y0:h - y0, x0:w - x0]
    mse = np.mean((a - b) ** 2)
    return 10 * np.log10(1 / mse), ssim(a, b, channel_axis=2, data_range=1)

if __name__ == '__main__':
    d = sys.argv[1]
    t, m = truth_p3(d)
    if len(sys.argv) > 2 and sys.argv[2] == 'baseline':
        p, s = score(baseline(d, m), t); print(f"baseline(1 frame, bilinear, no NR): PSNR {p:.2f} dB  SSIM {s:.4f}")
    for path in sys.argv[3:] if len(sys.argv) > 2 and sys.argv[2] == 'baseline' else sys.argv[2:]:
        p, s = score(read_ppm(path), t); print(f"{os.path.basename(path)}: PSNR {p:.2f} dB  SSIM {s:.4f}")
