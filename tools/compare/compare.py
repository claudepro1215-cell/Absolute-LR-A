"""Compares two photos of the same scene (e.g. LR Camera vs Xiaomi Camera) with the same metrics as
the in-app comparator, and writes side-by-side 100 % crops for visual inspection.

usage: python3 compare.py lr.jpg xiaomi.jpg out_dir
"""
import os, sys
import numpy as np
from PIL import Image, ImageCms

def load(p):
    im = Image.open(p)
    icc = im.info.get('icc_profile')
    name = 'sRGB (sin perfil)'
    if icc:
        try:
            src = ImageCms.ImageCmsProfile(__import__('io').BytesIO(icc))
            name = ImageCms.getProfileDescription(src).strip()
            # convert to sRGB so both are measured in the same space
            im = ImageCms.profileToProfile(im, src, ImageCms.createProfile('sRGB'), outputMode='RGB')
        except Exception:
            pass
    return np.asarray(im.convert('RGB')), name

def oklab(rgb):
    v = rgb / 255.0
    lin = np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)
    M1 = np.array([[0.4122214708, 0.5363325363, 0.0514459929], [0.2119034982, 0.6806995451, 0.1073969566], [0.0883024619, 0.2817188376, 0.6299787005]])
    M2 = np.array([[0.2104542553, 0.7936177850, -0.0040720468], [1.9779984951, -2.4285922050, 0.4505937099], [0.0259040371, 0.7827717662, -0.8086757660]])
    return np.cbrt(lin @ M1.T) @ M2.T

def metrics(rgb):
    y = rgb @ np.array([0.2126, 0.7152, 0.0722])
    h, w = y.shape
    from scipy.ndimage import sobel, convolve
    g = np.hypot(sobel(y, 1), sobel(y, 0)) / 8
    lap = np.abs(convolve(y, np.array([[1, -2, 1], [-2, 4, -2], [1, -2, 1]], float))) * np.sqrt(np.pi / 2) / 6
    B = 16; bh, bw = h // B, w // B
    gb = g[:bh * B, :bw * B].reshape(bh, B, bw, B).mean((1, 3)).ravel()
    nb = lap[:bh * B, :bw * B].reshape(bh, B, bw, B).mean((1, 3)).ravel()
    o = np.argsort(gb)
    lab = oklab(rgb.reshape(-1, 3).astype(float))
    rg = rgb[..., 0].astype(float) - rgb[..., 1]; yb = 0.5 * (rgb[..., 0].astype(float) + rgb[..., 1]) - rgb[..., 2]
    return dict(
        detalle=gb[o[-len(o) * 3 // 10:]].mean() / 255 * 1000,
        ruido=nb[o[:max(1, len(o) // 10)]].mean(),
        croma=np.hypot(lab[:, 1], lab[:, 2]).mean() * 100,
        colorido=np.hypot(rg.std(), yb.std()) + 0.3 * np.hypot(rg.mean(), yb.mean()),
        luminosidad=lab[:, 0].mean() * 100,
        quemadas=(rgb.max(-1) >= 250).mean() * 100,
        empastadas=(y <= 5).mean() * 100,
        rango=f"{np.percentile(y, 1):.0f}–{np.percentile(y, 99):.0f}",
    )

def main(a, b, out):
    os.makedirs(out, exist_ok=True)
    A, na = load(a); B_, nb = load(b)
    ha, wa = A.shape[:2]; hb, wb = B_.shape[:2]
    print(f"A {os.path.basename(a)}: {wa}×{ha} ({wa * ha / 1e6:.1f} MP), {na}")
    print(f"B {os.path.basename(b)}: {wb}×{hb} ({wb * hb / 1e6:.1f} MP), {nb}")
    # same aspect, same size
    asp = min(wa / ha, wb / hb)
    def crop(x):
        h, w = x.shape[:2]; cw = min(w, round(h * asp)); ch = min(h, round(cw / asp))
        return x[(h - ch) // 2:(h + ch) // 2, (w - cw) // 2:(w + cw) // 2]
    A, B_ = crop(A), crop(B_)
    W, H = min(A.shape[1], B_.shape[1]), min(A.shape[0], B_.shape[0])
    rs = lambda x: np.asarray(Image.fromarray(x).resize((W, H), Image.LANCZOS)) if x.shape[1] != W else x
    A, B_ = rs(A), rs(B_)
    ma, mb = metrics(A), metrics(B_)
    print(f"\nmedido a {W}×{H}\n{'':16s}{'A':>12s}{'B':>12s}")
    for k in ma:
        va, vb = ma[k], mb[k]
        print(f"{k:16s}{va:>12}{vb:>12}" if isinstance(va, str) else f"{k:16s}{va:12.2f}{vb:12.2f}")
    # 100 % crops: centre and four other regions
    s = min(400, H // 2, W // 2)
    for i, (fy, fx) in enumerate([(0.5, 0.5), (0.25, 0.25), (0.25, 0.75), (0.75, 0.25), (0.75, 0.75)]):
        y0 = min(max(int(fy * H - s / 2), 0), H - s); x0 = min(max(int(fx * W - s / 2), 0), W - s)
        tile = np.concatenate([A[y0:y0 + s, x0:x0 + s], np.full((s, 8, 3), 255, np.uint8), B_[y0:y0 + s, x0:x0 + s]], 1)
        Image.fromarray(tile).save(os.path.join(out, f"recorte_{i}.png"))
    print(f"\nrecortes al 100 % en {out}")

if __name__ == '__main__':
    main(*sys.argv[1:4])
