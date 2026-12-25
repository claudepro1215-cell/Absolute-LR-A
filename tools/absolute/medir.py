"""The translator's builds of medir.sh over the same packs, taking turns: the median of seven loads, and whether they made
the same of each pack."""
import os, re, statistics, subprocess, sys

W = sys.argv[1]
packs = sorted(d for d in os.listdir(W) if os.path.isdir(f"{W}/{d}/shaders"))
builds = ["antes", "ahora", "lto", "lto-a78"]
print(f"# Traducción de packs en ARM64 · {os.cpu_count()} núcleos · {os.environ.get('GITHUB_SHA', '')[:10]}\n")
print(subprocess.run("lscpu | grep -E 'Model name|BIOS Model'", shell=True, capture_output=True, text=True).stdout)
print("| Pack | " + " | ".join(f"{b} ms" for b in builds) + " | RAM antes | RAM ahora | mismo resultado |")
print("|---" * (len(builds) + 4) + "|")
total = dict.fromkeys(builds, 0)
for pack in packs:
    ms, mb, made = {b: [] for b in builds}, {b: 0 for b in builds}, {b: set() for b in builds}
    for _ in range(7):
        for b in builds:
            p = subprocess.Popen([f"{W}/{b}", f"{W}/{pack}", "--varyings", "30", "--dims", "0", "--example", "0", "--digest"],
                                 stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
            out = p.stdout.read()
            usage = os.wait4(p.pid, 0)[2]
            ms[b].append(int(re.search(r"unused; (\d+) ms", out)[1]))
            mb[b] = max(mb[b], usage.ru_maxrss / 1024)
            made[b].add(re.search(r"digest (\w+)", out)[1])
    for b in builds:
        total[b] += statistics.median(ms[b])
    same = "sí" if len(set.union(*made.values())) == 1 else "NO"
    print(f"| {pack} | " + " | ".join(f"{statistics.median(ms[b]):.0f}" for b in builds)
          + f" | {mb['antes']:.0f} MB | {mb['ahora']:.0f} MB | {same} |")
print("| **Total** | " + " | ".join(f"{total[b]:.0f}" for b in builds) + " | | | |")
