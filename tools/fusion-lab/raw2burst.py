#!/usr/bin/env python3
"""RAW of a real camera (ARW, CR2, NEF, ORF, RW2, DNG…) → one-frame burst of this lab + the JPEG that its maker made of the same shot.

    raw2burst.py out_root file…          (needs rawpy)

The maker's JPEG is not the truth: it is how the people who sell cameras think that this scene should look. It is what a rendering
has to be compared with to know whether it is dull, dark or loud, on real sensor data. The picture is halved by taking one quad of
every two, which keeps it a genuine mosaic.
"""
import io, json, os, sys
import cv2, numpy as np, rawpy
from dng2burst import measure_noise
XYZ_RGB = np.array([[.412453, .357580, .180423], [.212671, .715160, .072169], [.019334, .119193, .950227]])


def convert(root, path):
    name = os.path.splitext(os.path.basename(path))[0]; out = f'{root}/{name}'
    with rawpy.imread(path) as r:
        if r.raw_type != rawpy.RawType.Flat or r.num_colors != 3: raise ValueError('not Bayer')
        a = r.raw_image_visible.astype(np.float32); pat = r.raw_pattern
        if pat is None or pat.shape != (2, 2): raise ValueError('pattern')
        bl = r.black_level_per_channel; white = float(r.camera_white_level_per_channel[0]) if r.camera_white_level_per_channel is not None and r.camera_white_level_per_channel[0] else float(r.white_level)
        wb = np.array(r.camera_whitebalance[:3], float)
        if wb.min() <= 0: wb = np.array(r.daylight_whitebalance[:3], float)
        wb /= wb[1]; M = r.rgb_xyz_matrix[:3].astype(float)
        if np.abs(M).sum() < .1: raise ValueError('no matrix')
        c = M @ XYZ_RGB; c /= c.sum(1, keepdims=True); ccm = np.linalg.inv(c)
        flip = r.sizes.flip
        try: t = r.extract_thumb(); j = cv2.imdecode(np.frombuffer(t.data, np.uint8), cv2.IMREAD_COLOR) if t.format == rawpy.ThumbFormat.JPEG else None
        except Exception: j = None
    if j is None or max(j.shape) < 1000: raise ValueError('no camera JPEG')
    codes = [[int(pat[y, x]) % 4 for x in (0, 1)] for y in (0, 1)]; k = [0 if v == 0 else 2 if v == 2 else 1 for v in sum(codes, [])]
    cfa = {(0, 1, 1, 2): 0, (1, 0, 2, 1): 1, (1, 2, 0, 1): 2, (2, 1, 1, 0): 3}[tuple(k)]
    H, W = a.shape; blk = np.array([[bl[int(pat[y, x])] for x in (0, 1)] for y in (0, 1)], np.float32)
    a = a - np.tile(blk, (H // 2 + 1, W // 2 + 1))[:H, :W]; span = white - float(blk.mean())
    h, w = (H // 32) * 32, (W // 32) * 32; a = a[:h, :w]
    q = np.zeros((h // 2, w // 2), np.float32); q[0::2, 0::2] = a[0::4, 0::4]; q[0::2, 1::2] = a[0::4, 1::4]; q[1::2, 0::2] = a[1::4, 0::4]; q[1::2, 1::2] = a[1::4, 1::4]
    px = np.clip(np.round(256 + q * (15000 / span)), 0, 15256).astype('<u2'); h, w = px.shape
    S, O = measure_noise([px], 256, 15256)
    os.makedirs(out, exist_ok=True); px.tofile(f'{out}/frame0.u16')
    with open(f'{out}/burst.txt', 'w') as f:
        f.write(f'{w} {h} 1 {cfa} 256 15256 2 2 1\n{wb[0]} 1 1 {wb[2]}\n' + ' '.join(f'{v:.6f}' for v in ccm.ravel()) + '\n' + ' '.join(['1'] * 16) + f'\n1 {S:.4e} {O:.4e}\n')
    # the JPEG follows the orientation; the RAW does not
    e = max(j.shape[:2]); j = cv2.resize(j, None, fx=1200 / e, fy=1200 / e, interpolation=cv2.INTER_AREA)
    if (j.shape[0] > j.shape[1]) != (h > w): j = cv2.rotate(j, cv2.ROTATE_90_COUNTERCLOCKWISE if flip == 6 else cv2.ROTATE_90_CLOCKWISE)
    cv2.imwrite(f'{out}/camera.png', j)
    json.dump(dict(size=[w, h], wb=wb.tolist(), ccm=ccm.round(3).tolist(), noise=[S, O], flip=flip), open(f'{out}/meta.json', 'w'))
    return f'{name}: {w}x{h} wb {wb.round(2)} ruido {S:.1e} {O:.1e} flip {flip}'


if __name__ == '__main__':
    for p in sys.argv[2:]:
        try: print(convert(sys.argv[1], p))
        except Exception as e: print(os.path.basename(p), 'SALTEADO:', e)
