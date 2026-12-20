"""Builds a synthetic RAW burst from a real photo with a known ground truth.

The photo (sRGB) is the scene. It is converted to linear light, pushed through the inverse of a
plausible camera (colour matrix, white balance, vignetting), mosaiced to RGGB, quantised to 10 bit
with a black level and given Poisson-Gaussian sensor noise. Each frame is resampled with a
sub-pixel hand-shake offset; optionally an object moves between frames (ghosting test).
Writes frames as uint16 little endian + meta.txt + truth (linear sRGB float32).
"""
import os, sys, json
import numpy as np
from skimage import data, transform

def srgb_to_linear(v):
    return np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)

def shift(img, dx, dy):
    # bilinear sub-pixel shift of an HxWx3 image
    h, w = img.shape[:2]
    ys, xs = np.mgrid[0:h, 0:w].astype(np.float32)
    xs = np.clip(xs + dx, 0, w - 1); ys = np.clip(ys + dy, 0, h - 1)
    x0 = np.floor(xs).astype(int); y0 = np.floor(ys).astype(int)
    x1 = np.minimum(x0 + 1, w - 1); y1 = np.minimum(y0 + 1, h - 1)
    tx = (xs - x0)[..., None]; ty = (ys - y0)[..., None]
    a = img[y0, x0] * (1 - tx) + img[y0, x1] * tx
    b = img[y1, x0] * (1 - tx) + img[y1, x1] * tx
    return a * (1 - ty) + b * ty

def main(name, out, frames, S, O, motion, seed, exposure):
    rng = np.random.default_rng(seed)
    img = getattr(data, name)()
    if img.ndim == 2:
        img = np.stack([img] * 3, -1)
    img = img[..., :3].astype(np.float32) / 255.0
    # upscale 2x so tiles/pyramids have realistic sizes; keep it smooth (no fake detail is measured:
    # the truth is the upscaled image itself)
    img = transform.rescale(img, 2, channel_axis=2, order=3, anti_aliasing=False).astype(np.float32)
    img = np.clip(img, 0, 1)
    pad = 12
    H = ((img.shape[0] - 2 * pad) // 32) * 32; W = ((img.shape[1] - 2 * pad) // 32) * 32
    scene = srgb_to_linear(img)  # linear sRGB, the truth
    ccm = np.array([[1.62, -0.48, -0.14], [-0.22, 1.51, -0.29], [0.02, -0.58, 1.56]], np.float32)
    wb = np.array([2.05, 1.0, 1.0, 1.72], np.float32)
    inv = np.linalg.inv(ccm)
    black, white = 64.0, 1023.0
    # vignetting / colour shading over a 17x13 map
    lw, lh = 17, 13
    gy, gx = np.mgrid[0:lh, 0:lw].astype(np.float32)
    r2 = ((gx / (lw - 1) - 0.5) ** 2 + (gy / (lh - 1) - 0.5) ** 2) / 0.5
    lsc = np.stack([1 + 0.9 * r2, 1 + 0.7 * r2, 1 + 0.7 * r2, 1 + 0.8 * r2], -1).astype(np.float32)
    os.makedirs(out, exist_ok=True)
    truth = scene[pad:pad + H, pad:pad + W]
    truth.astype(np.float32).tofile(os.path.join(out, "truth.f32"))
    offsets = []
    for i in range(frames):
        dx, dy = (0.0, 0.0) if i == 0 else (rng.uniform(-5, 5), rng.uniform(-5, 5))
        offsets.append((dx, dy))
        s = shift(scene, dx, dy)[pad:pad + H, pad:pad + W].copy()
        if motion and i > 0:
            # an object (copy of a textured patch) sliding to the right in alternate frames
            y0, x0 = H // 3, W // 3 + i * 14
            s[y0:y0 + 80, x0:x0 + 80] = scene[40:120, 40:120][::-1]
        cam = (s.reshape(-1, 3) @ inv.T).reshape(s.shape) * exposure
        # Bayer RGGB with per-channel WB and shading removed (what the sensor sees)
        yy, xx = np.mgrid[0:H, 0:W]
        u = np.clip(xx / (W - 1) * (lw - 1), 0, lw - 1); v = np.clip(yy / (H - 1) * (lh - 1), 0, lh - 1)
        x0i = np.floor(u).astype(int); y0i = np.floor(v).astype(int)
        x1i = np.minimum(x0i + 1, lw - 1); y1i = np.minimum(y0i + 1, lh - 1)
        tx = u - x0i; ty = v - y0i
        def lscg(c):
            a = lsc[y0i, x0i, c] * (1 - tx) + lsc[y0i, x1i, c] * tx
            b = lsc[y1i, x0i, c] * (1 - tx) + lsc[y1i, x1i, c] * tx
            return a * (1 - ty) + b * ty
        bay = np.zeros((H, W), np.float32)
        m = (yy % 2 == 0) & (xx % 2 == 0); bay[m] = (cam[..., 0] / wb[0] / lscg(0))[m]
        m = (yy % 2 == 0) & (xx % 2 == 1); bay[m] = (cam[..., 1] / wb[1] / lscg(1))[m]
        m = (yy % 2 == 1) & (xx % 2 == 0); bay[m] = (cam[..., 1] / wb[2] / lscg(2))[m]
        m = (yy % 2 == 1) & (xx % 2 == 1); bay[m] = (cam[..., 2] / wb[3] / lscg(3))[m]
        bay = np.clip(bay, 0, None)
        noisy = bay + rng.normal(0, 1, bay.shape) * np.sqrt(S * bay + O)
        raw = np.clip(np.round(black + np.clip(noisy, -0.05, 1) * (white - black)), 0, white).astype('<u2')
        raw.tofile(os.path.join(out, f"frame{i}.u16"))
    meta = dict(w=W, h=H, frames=frames, black=black, white=white, wb=wb.tolist(), ccm=ccm.flatten().tolist(),
                S=S, O=O, lscW=lw, lscH=lh, lsc=lsc.flatten().tolist(), exposure=exposure, offsets=offsets, motion=motion)
    with open(os.path.join(out, "meta.json"), "w") as f:
        json.dump(meta, f)
    with open(os.path.join(out, "meta.txt"), "w") as f:
        f.write(f"{W} {H} {frames} {black} {white} {S} {O} {lw} {lh}\n")
        f.write(" ".join(map(str, wb.tolist())) + "\n")
        f.write(" ".join(map(str, ccm.flatten().tolist())) + "\n")
        f.write(" ".join(map(str, lsc.flatten().tolist())) + "\n")

if __name__ == "__main__":
    a = sys.argv
    main(a[1], a[2], int(a[3]), float(a[4]), float(a[5]), a[6] == "1", int(a[7]), float(a[8]))
