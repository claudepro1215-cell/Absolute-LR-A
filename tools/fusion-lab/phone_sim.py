"""A stand-in for the photo that a phone gives: few frames, strong noise reduction and sharpening, vivid colour, JPEG, another
position of the hand, and optionally texture that was never there. phone_sim.py ENGINE burst out.ppm [--shift 7 -5] [--rot .4] [--fake]"""
import argparse, subprocess, numpy as np, cv2
a = argparse.ArgumentParser(); a.add_argument('engine'); a.add_argument('burst'); a.add_argument('out'); a.add_argument('--shift', type=float, nargs=2, default=(7.3, -5.6)); a.add_argument('--rot', type=float, default=.4)
a.add_argument('--zoom', type=float, default=1.004); a.add_argument('--fake', action='store_true'); a.add_argument('--frames', type=int, default=5); a.add_argument('--big', type=float, default=1); a = a.parse_args()
subprocess.run([a.engine, a.burst, a.out, f'frames={a.frames}', 'denoise=1.5', 'sharpen=1.5', 'look=1', 'regions=0'], check=True, stdout=subprocess.DEVNULL)
i = cv2.imread(a.out); h, w = i.shape[:2]
f = i.astype(np.float32); f += 1.1 * (f - cv2.GaussianBlur(f, (0, 0), 1.4))   # their sharpening
if a.fake: f[:, :w // 2] += cv2.GaussianBlur(np.random.default_rng(3).normal(0, 60, (h, w // 2, 1)).astype(np.float32), (0, 0), 1.0)[..., None]
M = cv2.getRotationMatrix2D((w / 2, h / 2), a.rot, a.zoom); M[:, 2] += a.shift; M *= 1.0
W, H = int(w * a.big), int(h * a.big); S = np.array([[a.big, 0, (a.big - 1) / 2], [0, a.big, (a.big - 1) / 2]]); M = S @ np.vstack([M, [0, 0, 1]])
f = cv2.warpAffine(np.clip(f, 0, 255).astype(np.uint8), M, (W, H), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_REFLECT)
cv2.imwrite(a.out, cv2.imdecode(cv2.imencode('.jpg', f, [1, 92])[1], 1))
