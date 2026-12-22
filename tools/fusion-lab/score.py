"""PSNR / SSIM / gradient-similarity of engine output (8-bit Display P3 PPM) against the scene truth."""
import sys, os, json
import numpy as np, cv2
from skimage.metrics import structural_similarity as ssim
S2P3 = np.array([[0.8224621, 0.1775380, 0.0], [0.0331941, 0.9668058, 0.0], [0.0170827, 0.0723974, 0.9105199]])
def enc(v):
    v = np.clip(v, 0, 1); return np.where(v <= 0.0031308, 12.92 * v, 1.055 * v ** (1 / 2.4) - 0.055)
def read(p):
    return cv2.imread(p, cv2.IMREAD_COLOR)[..., ::-1].astype(np.float32) / 255
def truth(d, s=1): return enc(np.load(os.path.join(d, f'truth_x{s}.npy')) @ S2P3.T).astype(np.float32)
def gms(a, b):
    k = np.array([[1, 0, -1]] * 3, np.float32) / 3
    g = lambda x: np.sqrt(cv2.filter2D(x, -1, k) ** 2 + cv2.filter2D(x, -1, k.T) ** 2)
    ga, gb = g(a), g(b); T = 0.0026
    return float(np.std((2 * ga * gb + T) / (ga ** 2 + gb ** 2 + T)))
def hf(a):  # energy above ~0.25 cycles/px, luma
    return float(np.std(a - cv2.GaussianBlur(a, (0, 0), 1.0)))
def score(img, t, crop=0.05):
    h, w = t.shape[:2]; y, x = int(h * crop), int(w * crop)
    a, b = img[y:h - y, x:w - x], t[y:h - y, x:w - x]
    ya, yb = a @ np.array([.229, .692, .079], np.float32), b @ np.array([.229, .692, .079], np.float32)
    return dict(psnr=float(10 * np.log10(1 / np.mean((a - b) ** 2))), psnrY=float(10 * np.log10(1 / np.mean((ya - yb) ** 2))),
                ssim=float(ssim(ya, yb, data_range=1)), gmsd=gms(ya.astype(np.float32), yb.astype(np.float32)), detail=hf(ya) / hf(yb))
def aligned_truth(d, s, img):
    """The engine may choose another reference frame: register first, then resample the 2x truth to that pose."""
    t2 = truth(d, 2); t1 = cv2.resize(t2, None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA)
    im1 = img if s == 1 else cv2.resize(img, (t1.shape[1], t1.shape[0]), interpolation=cv2.INTER_AREA)
    k = np.array([.229, .692, .079], np.float32)
    M = np.eye(2, 3, dtype=np.float32)
    a, b = im1 @ k, t1 @ k
    # coarse shift by phase correlation, then ECC
    (dx, dy), _ = cv2.phaseCorrelate((a - a.mean()).astype(np.float64), (b - b.mean()).astype(np.float64), cv2.createHanningWindow((a.shape[1], a.shape[0]), cv2.CV_64F))
    M[0, 2], M[1, 2] = dx, dy
    try:
        _, M = cv2.findTransformECC(a.astype(np.float32), b.astype(np.float32), M, cv2.MOTION_EUCLIDEAN, (3, 120, 1e-7), None, 5)
    except cv2.error: pass
    # x1 pixel centres -> x2 pixel centres: p2 = 2 p1 + 0.5
    A = np.vstack([M, [0, 0, 1]]).astype(np.float64); S = np.array([[2, 0, .5], [0, 2, .5], [0, 0, 1]])
    M2 = (S @ A @ np.linalg.inv(S))[:2]
    w = cv2.warpAffine(t2, M2, (t2.shape[1], t2.shape[0]), flags=cv2.INTER_CUBIC | cv2.WARP_INVERSE_MAP, borderMode=cv2.BORDER_REFLECT)
    return np.clip(w if s == 2 else cv2.resize(w, None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA), 0, 1), M
if __name__ == '__main__':
    d = sys.argv[1]; s = 1
    args = sys.argv[2:]
    if args[0] in ('1', '2'): s = int(args[0]); args = args[1:]
    t = truth(d, s)
    for p in args:
        im = read(p)
        if im.shape != t.shape: im = cv2.resize(im, (t.shape[1], t.shape[0]), interpolation=cv2.INTER_CUBIC)
        ta, M = aligned_truth(d, s, im)
        r = score(im, ta); print(f"{os.path.basename(p):26s} PSNR {r['psnr']:.2f}  luma {r['psnrY']:.2f}  SSIM {r['ssim']:.4f}  GMSD {r['gmsd']:.4f}  detalle {r['detail']*100:.0f}%")
