#!/usr/bin/env python3
"""The RAW and every stage of the development, side by side at 100 %.

usage: stages.py BURST out.jpg x,y,w,h [x,y,w,h …] [-- options of fusion_cli]

BURST: a directory of the lab (simulate.py, dng2burst.py, raw2burst.py). Columns: one frame as it left the sensor; all of them merged;
without noise; sharpened; finished. Exposure, tone and colour are the same in all, so that only the stage changes. With a burst of the
phone (the sample that the app leaves in Downloads) the same pictures come already inside the zip, made on the phone itself.
"""
import os, subprocess, sys, tempfile
import cv2, numpy as np

STAGES = [('un cuadro', 'frames=1 denoise=0 sharpen=0 regions=0'), ('fusion', 'denoise=0 sharpen=0 regions=0'), ('sin ruido', 'sharpen=0 regions=0'), ('nitidez', 'regions=0'), ('final', '')]
args, opt = sys.argv[1:], []
if '--' in args: opt = args[args.index('--') + 1:]; args = args[:args.index('--')]
burst, out, boxes = args[0], args[1], [tuple(map(int, b.split(','))) for b in args[2:]]
exe, tmp, cols = os.environ.get('FUSION_CLI', '/tmp/fcli'), tempfile.mkdtemp(), []
for name, o in STAGES:
    r = subprocess.run([exe, burst, f'{tmp}/s.ppm', 'look=0', *opt, *o.split()], capture_output=True, text=True)
    im = cv2.imread(f'{tmp}/s.ppm')
    if im is None: sys.exit(r.stderr or r.stdout)
    c = np.vstack([im[y:y + h, x:x + w] for x, y, w, h in boxes]).copy()
    cv2.putText(c, name, (8, 24), 0, .7, (0, 0, 0), 4, cv2.LINE_AA); cv2.putText(c, name, (8, 24), 0, .7, (255, 255, 255), 1, cv2.LINE_AA)
    cols += [c, np.zeros((c.shape[0], 4, 3), np.uint8)]
cv2.imwrite(out, np.hstack(cols[:-1]), [1, 93])
