"""LRNet: small residual U-Net for the merged picture (noise + residual blur). JAX, trained on a CPU.

Two stages: "rgb" learns the whole picture; "light" fine-tunes on brightness, the only thing the engine takes from the
network (colour comes from the classic stage), and punishes fixed patterns of the pixel shuffle.

usage: train.py STAGE STEPS LEARNING_RATE OUT.npz PAIRS_DIR [START.npz]
"""
import os, sys, time, glob, json
os.environ.setdefault('XLA_FLAGS', '--xla_cpu_multi_thread_eigen=true')
import numpy as np, jax, jax.numpy as jnp, optax
from functools import partial
CH = (32, 64, 96)
def conv_init(key, k, i, o, scale=1.0):
    w = jax.random.normal(key, (k, k, i, o)) * np.sqrt(2.0 / (k * k * i)) * scale
    return dict(w=w, b=jnp.zeros((o,)))
LAYERS = [('e1a', 3, 15, CH[0]), ('e1b', 3, CH[0], CH[0]), ('d1', 2, CH[0], CH[1]), ('e2a', 3, CH[1], CH[1]), ('e2b', 3, CH[1], CH[1]), ('d2', 2, CH[1], CH[2]),
          ('m1', 3, CH[2], CH[2]), ('m2', 3, CH[2], CH[2]), ('m3', 3, CH[2], CH[2]), ('u2', 1, CH[2], CH[1] * 4), ('f2a', 3, CH[1], CH[1]), ('f2b', 3, CH[1], CH[1]),
          ('u1', 1, CH[1], CH[0] * 4), ('f1a', 3, CH[0], CH[0]), ('f1b', 3, CH[0], CH[0]), ('out', 3, CH[0], 12)]
def init(key):
    ks = jax.random.split(key, len(LAYERS)); return {n: conv_init(q, k, i, o, 0.1 if n == 'out' else 1.0) for q, (n, k, i, o) in zip(ks, LAYERS)}
def conv(p, x, s=1):
    k = p['w'].shape[0]; pad = [(k // 2, k // 2)] * 2 if k == 3 else [(0, 0)] * 2
    return jax.lax.conv_general_dilated(x, p['w'], (s, s), pad, dimension_numbers=('NHWC', 'HWIO', 'NHWC')) + p['b']
def unshuffle(x):
    b, h, w, c = x.shape; return x.reshape(b, h // 2, 2, w // 2, 2, c).transpose(0, 1, 3, 5, 2, 4).reshape(b, h // 2, w // 2, c * 4)
def shuffle(x):
    b, h, w, c = x.shape; return x.reshape(b, h, w, c // 4, 2, 2).transpose(0, 1, 4, 2, 5, 3).reshape(b, h * 2, w * 2, c // 4)
r = jax.nn.relu
def net(p, x):  # x: B,H,W,6 (t_r,t_g,t_b,sigma_t,wb_r,wb_b)
    u = unshuffle(x[..., :3]); s = unshuffle(x[..., 3:4]).mean(-1, keepdims=True) * 10; w = x[:, ::2, ::2, 4:] * 0.5
    a = r(conv(p['e1b'], r(conv(p['e1a'], jnp.concatenate([u, s, s * w], -1)))))
    b = r(conv(p['e2b'], r(conv(p['e2a'], r(conv(p['d1'], a, 2))))))
    m = r(conv(p['d2'], b, 2)); m = r(conv(p['m3'], r(conv(p['m2'], r(conv(p['m1'], m))))))
    b = b + shuffle(conv(p['u2'], m)); b = r(conv(p['f2b'], r(conv(p['f2a'], b))))
    a = a + shuffle(conv(p['u1'], b)); a = r(conv(p['f1b'], r(conv(p['f1a'], a))))
    return x[..., :3] + shuffle(conv(p['out'], a))
def loss(p, x, y, ok):
    d = (net(p, x) - y) * ok
    e = jnp.sqrt(d * d + 1e-6)
    gx = jnp.abs(d[:, :, 1:] - d[:, :, :-1]).mean() + jnp.abs(d[:, 1:] - d[:, :-1]).mean()
    def pool(v, k): b, h, w, c = v.shape; return v[:, :h // k * k, :w // k * k].reshape(b, h // k, k, w // k, k, c).mean((2, 4))
    c = jnp.stack([d[..., 0] - d[..., 1], d[..., 2] - d[..., 1]], -1)   # colour error: blotches are worse than grain
    return e.mean() + 0.25 * gx + 0.35 * jnp.abs(pool(c, 4)).mean() + 0.35 * jnp.abs(pool(c, 16)).mean()
C0 = 0.01; N0 = 1 / (1 + C0) ** 0.5
def light(t):  # brightness of a picture given in the network's domain, back in that domain: the only thing the engine takes from it
    l = jnp.maximum(t, 0) ** 2 * (1 + C0) - C0
    return jnp.sqrt(jnp.maximum(l @ jnp.array([.229, .692, .079]), -0.9 * C0) + C0) * N0
def phase(d, P, R):  # fixed pattern of period P: average of each phase over a neighbourhood, against the average of all
    b, h, w = d.shape; n, m = h // (P * R), w // (P * R)
    x = d[:, :n * P * R, :m * P * R].reshape(b, n, R, P, m, R, P).mean((2, 5)); return jnp.abs(x - x.mean((2, 4), keepdims=True)).mean()
def loss_light(p, x, y, ok):
    o = net(p, x); d = (light(o) - light(y)) * ok[..., 0]
    e = jnp.sqrt(d * d + 1e-6).mean(); g = jnp.abs(d[:, :, 1:] - d[:, :, :-1]).mean() + jnp.abs(d[:, 1:] - d[:, :-1]).mean()
    def pool(v, k): b, h, w = v.shape; return v[:, :h // k * k, :w // k * k].reshape(b, h // k, k, w // k, k).mean((2, 4))
    return e + 0.25 * g + 0.5 * jnp.abs(pool(d, 8)).mean() + 1.5 * (phase(d, 2, 8) + phase(d, 4, 4)) + 0.1 * loss(p, x, y, ok)
class Data:
    def __init__(s, files): s.x, s.y, s.b = [], [], []; [s.add(f) for f in files]
    def add(s, f):
        z = np.load(f); x = z['x']; m = z['meta']; x = np.concatenate([x, np.broadcast_to(np.asarray(m[5:7], np.float16), x.shape[:2] + (2,))], -1); s.x.append(x); s.y.append(z['y']); s.b.append(z['bad'])
    def batch(s, rng, n, P):
        X, Y, K = [], [], []
        while len(X) < n:
            i = rng.integers(len(s.x)); h, w = s.b[i].shape; y, x = int(rng.integers(0, (h - P) // 2 + 1)) * 2, int(rng.integers(0, (w - P) // 2 + 1)) * 2
            a, b, k = s.x[i][y:y + P, x:x + P], s.y[i][y:y + P, x:x + P], s.b[i][y:y + P, x:x + P]
            if k.mean() > 0.3: continue
            if a[::4, ::4, 1].std() < 0.012 and rng.random() < 0.6: continue   # few empty patches
            t = rng.integers(8)
            if t & 1: a, b, k = a[::-1], b[::-1], k[::-1]
            if t & 2: a, b, k = a[:, ::-1], b[:, ::-1], k[:, ::-1]
            if t & 4: a, b, k = a.swapaxes(0, 1), b.swapaxes(0, 1), k.swapaxes(0, 1)
            X.append(a); Y.append(b); K.append(1 - k)
        return np.stack(X).astype(np.float32), np.stack(Y).astype(np.float32), np.stack(K)[..., None].astype(np.float32)
def save(p, path): np.savez(path, **{f'{n}.{q}': np.asarray(v[q]) for n, v in p.items() for q in v})
def restore(path):
    z = np.load(path); p = {n: dict(w=jnp.asarray(z[n + '.w']), b=jnp.asarray(z[n + '.b'])) for n, *_ in LAYERS}
    if p['e1a']['w'].shape[2] == 13: p['e1a']['w'] = jnp.concatenate([p['e1a']['w'], jnp.zeros((3, 3, 2, CH[0]))], 2)
    return p
if __name__ == '__main__':
    stage, steps, lr0, out, pairs = sys.argv[1], int(sys.argv[2]), float(sys.argv[3]), sys.argv[4], sys.argv[5]; res = sys.argv[6] if len(sys.argv) > 6 else None
    objective = loss_light if stage == 'light' else loss
    B, P = 8, 112
    files = sorted(glob.glob(os.path.join(pairs, '*.npz'))); D = Data(files); print(len(files), 'pares', flush=True)
    p = restore(res) if res else init(jax.random.PRNGKey(0)); print('parámetros', sum(v.size for v in jax.tree_util.tree_leaves(p)), flush=True)
    sch = optax.warmup_cosine_decay_schedule(lr0 * .1, lr0, 200, steps, lr0 * .02); opt = optax.chain(optax.clip_by_global_norm(1.0), optax.adam(sch)); st = opt.init(p)
    @jax.jit
    def step(p, st, x, y, k):
        l, g = jax.value_and_grad(objective)(p, x, y, k); u, st = opt.update(g, st, p); return optax.apply_updates(p, u), st, l
    rng = np.random.default_rng(int(time.time())); t0 = time.time(); ema = None; avg = None
    for i in range(steps):
        x, y, k = D.batch(rng, B, P); p, st, l = step(p, st, x, y, k)
        l = float(l); ema = l if ema is None else ema * .99 + l * .01
        if i > steps * 0.5: avg = p if avg is None else jax.tree_util.tree_map(lambda a, b: a * .998 + b * .002, avg, p)
        if i % 200 == 199: print(i + 1, f'loss {ema:.5f}  {(time.time() - t0) / (i + 1):.3f} s/paso', flush=True)
        if i % 1000 == 999: save(avg if avg is not None else p, out)
    save(avg if avg is not None else p, out); print('fin', (time.time() - t0) / 60, 'min')
