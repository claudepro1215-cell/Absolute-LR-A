#!/usr/bin/env python3
"""Our rendering against the one of real cameras, on their own RAW files.

usage: versus.py SCENES out.jpg "settings" ["settings"…]      settings: options of fusion_cli, KNOB=value of the lab build, bin=PATH

SCENES: directories made by raw2burst.py (a RAW of one frame and camera.png, the JPEG that the camera made of it). Every row of the
picture has the camera's on top and one of ours for each group of settings. The numbers are medians over the cameras, in CIELAB on the
picture reduced to 300×200, so they speak of light and colour and not of detail: brightness (ΔL), contrast (ratio of σ of L), blacks and
whites (ΔL of percentiles 2 and 98), colour (ratio of chroma where there is any), hue (degrees) and ΔE; burnt and black are the means of
the share of pixels, in %. A camera's rendering is not the truth: it says what is usual in a photograph, not what is right.
"""
import os, subprocess, sys, tempfile
import cv2, numpy as np


def lab(x):
    return cv2.cvtColor(cv2.GaussianBlur(cv2.resize(x, (300, 200), interpolation=cv2.INTER_AREA), (0, 0), 1.5).astype(np.float32) / 255, cv2.COLOR_BGR2Lab)


def main():
    D, out, cfgs = sys.argv[1], sys.argv[2], sys.argv[3:]
    tmp = tempfile.mkdtemp()
    rows, st = [], {c: [] for c in cfgs}
    small = lambda x: cv2.resize(x, (300, 200), interpolation=cv2.INTER_AREA)
    chroma = lambda z: np.hypot(z[..., 1], z[..., 2])
    ends = lambda x: (100 * (x.min(2) >= 250).mean(), 100 * (x.max(2) <= 6).mean())
    cams = []
    for d in sorted(os.listdir(D)):
        j = cv2.imread(f'{D}/{d}/camera.png')
        if j is None: continue
        J, col = lab(j), [small(j)]
        cams.append(ends(j))
        for c in cfgs:
            exe, env, opt = os.environ.get('FUSION_CLI', '/tmp/fcli'), dict(os.environ), []
            for t in c.split():
                k, _, v = t.partition('=')
                if k == 'bin': exe = v
                elif k.isupper(): env[k] = v
                else: opt.append(t)
            subprocess.run([exe, f'{D}/{d}', f'{tmp}/a.ppm', *opt], env=env, capture_output=True)
            im = cv2.imread(f'{tmp}/a.ppm')
            A = lab(im)
            col.append(small(im))
            m = chroma(J) > 6
            dh = (np.degrees(np.arctan2(A[..., 2], A[..., 1]) - np.arctan2(J[..., 2], J[..., 1])) + 180) % 360 - 180
            L, M = A[..., 0], J[..., 0]
            st[c].append((L.mean() - M.mean(), L.std() / M.std(), np.percentile(L, 2) - np.percentile(M, 2), np.percentile(L, 98) - np.percentile(M, 98),
                          np.median(chroma(A)[m]) / np.median(chroma(J)[m]) if m.sum() > 300 else np.nan, np.median(np.abs(dh[m])) if m.sum() > 300 else np.nan,
                          np.median(np.sqrt(((A - J) ** 2).sum(-1))), *ends(im)))
        v = np.vstack(col)
        cv2.putText(v, d[:26], (4, 14), 0, .42, (0, 255, 255), 1)
        rows.append(v)
    print(f'{"":36s}' + ' '.join(f'{n:>8s}' for n in ('brillo', 'contr.', 'negros', 'blancos', 'croma', 'tono°', 'dE', 'quem.%', 'negro%')))
    print(f'{"(las cámaras)":36s}' + ' ' * 63 + ' '.join(f'{v:8.2f}' for v in np.mean(cams, 0)))
    for c in cfgs:
        a = np.array(st[c])
        print(f'{c[:36]:36s}' + ' '.join(f'{v:8.2f}' for v in (*np.nanmedian(a[:, :7], 0), *a[:, 7:].mean(0))))
    while len(rows) % 7: rows.append(np.zeros_like(rows[0]))
    cv2.imwrite(out, np.vstack([np.hstack(rows[i:i + 7]) for i in range(0, len(rows), 7)]), [1, 86])


main()
