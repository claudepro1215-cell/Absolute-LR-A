"""Writes LRNet (train.py weights) as an ncnn model: lrnet.param (text) + lrnet.bin (fp16 weights)."""
import struct
import sys

import numpy as np

z = np.load(sys.argv[1])
out = sys.argv[2]
layers, blobs = [], 0
data = bytearray()


def add(kind, name, inputs, outputs, params=""):
    layers.append(f"{kind:<16} {name:<10} {len(inputs)} {len(outputs)} {' '.join(inputs + outputs)} {params}".rstrip())


def conv(name, src, dst, stride=1, relu=True):
    w, b = z[name + ".w"], z[name + ".b"]  # H W I O
    k = w.shape[0]
    add("Convolution", name, [src], [dst], f"0={w.shape[3]} 1={k} 3={stride} 4={1 if k == 3 else 0} 5=1 6={w.size}" + (" 9=1" if relu else ""))
    data.extend(struct.pack("<I", 0x01306B47))  # half-precision weights
    q = w.transpose(3, 2, 0, 1).astype("<f2").tobytes()
    data.extend(q + b"\0" * (-len(q) % 4))
    data.extend(b.astype("<f4").tobytes())


add("Input", "in0", [], ["x"])
conv("e1a", "x", "a1")
conv("e1b", "a1", "a2")
add("Split", "s1", ["a2"], ["a2a", "a2b"])
conv("d1", "a2a", "b0", 2)
conv("e2a", "b0", "b1")
conv("e2b", "b1", "b2")
add("Split", "s2", ["b2"], ["b2a", "b2b"])
conv("d2", "b2a", "m0", 2)
conv("m1", "m0", "m1")
conv("m2", "m1", "m2")
conv("m3", "m2", "m3")
conv("u2", "m3", "u2", relu=False)
add("PixelShuffle", "ps2", ["u2"], ["u2s"], "0=2")
add("BinaryOp", "add2", ["b2b", "u2s"], ["c0"], "0=0")
conv("f2a", "c0", "c1")
conv("f2b", "c1", "c2")
conv("u1", "c2", "u1", relu=False)
add("PixelShuffle", "ps1", ["u1"], ["u1s"], "0=2")
add("BinaryOp", "add1", ["a2b", "u1s"], ["d0"], "0=0")
conv("f1a", "d0", "d1x")
conv("f1b", "d1x", "d2x")
conv("out", "d2x", "y", relu=False)
names = set()
for l in layers:
    f = l.split()
    names.update(f[4 : 4 + int(f[2]) + int(f[3])])
with open(out + "/lrnet.param", "w") as f:
    f.write(f"7767517\n{len(layers)} {len(names)}\n" + "\n".join(layers) + "\n")
with open(out + "/lrnet.bin", "wb") as f:
    f.write(data)
print(len(layers), "capas,", len(data), "bytes")
