#!/usr/bin/env python3
"""Photographic scenes with a known truth: how close each version gets to it.

usage: scenes.py DIR scene,scene,… "settings" ["settings"…]     settings: options of fusion_cli, KNOB=value of the lab build, bin=PATH

DIR: bursts made by simulate.py from high-resolution photos. Neutral rendering, first frame as the reference, borders left out.
luz and color: PSNR of Y and of CbCr. SSIM of Y. textura: how much of the fine detail of the truth is there (1 = all; noise does not add).
"""
import os, subprocess, sys, tempfile
import cv2, numpy as np
from skimage.metrics import structural_similarity as ssim
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import score

D, S, cfgs = sys.argv[1], sys.argv[2].split(','), sys.argv[3:]
M, tmp = 24, tempfile.mkdtemp()
fine = lambda a: a - cv2.GaussianBlur(a, (0, 0), 2)
ycc = lambda a: cv2.cvtColor(a.astype(np.float32) / 255, cv2.COLOR_BGR2YCrCb)
truth = {s: ycc((np.clip(score.truth(f'{D}/{s}'), 0, 1) * 255)[..., ::-1].astype(np.float32)[M:-M, M:-M]) for s in S}
print(' ' * 30 + ' '.join(s[:11].rjust(11) for s in S) + '   media')
for c in cfgs:
    exe, env, opt = os.environ.get('FUSION_CLI', '/tmp/fcli'), dict(os.environ), ['hdr=0', 'key=0', 'regions=0', 'ref=0']
    for t in c.split():
        k, _, v = t.partition('=')
        if k == 'bin': exe = v
        elif k.isupper(): env[k] = v
        else: opt.append(t)
    r = []
    for s in S:
        subprocess.run([exe, f'{D}/{s}', f'{tmp}/a.ppm', *opt], env=env, capture_output=True)
        a, t = ycc(cv2.imread(f'{tmp}/a.ppm').astype(np.float32)[M:-M, M:-M]), truth[s]
        d, H, T = a - t, fine(a[..., 0]), fine(t[..., 0])
        r.append((-10 * np.log10((d[..., 0] ** 2).mean()), -10 * np.log10((d[..., 1:] ** 2).mean()), ssim(a[..., 0], t[..., 0], data_range=1.), (H * T).mean() / (T * T).mean()))
    r = np.array(r)
    for k, n in enumerate(('luz dB', 'color dB', 'SSIM', 'textura')):
        print(f'{(c if k == 0 else "")[:22]:22s}{n:8s}' + ' '.join(f'{v:11.3f}' for v in r[:, k]) + f' {r[:, k].mean():8.3f}')
