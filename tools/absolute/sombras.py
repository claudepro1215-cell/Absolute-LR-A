#!/usr/bin/env python3
"""The player's own shadow in the real game: how often the map behind it is drawn, and what frames cost looking at it
and away from it, for each way of drawing the shadows. The game runs offscreen on the software Vulkan driver, so its
milliseconds compare one way with another here and say nothing about a phone's.
Usage: sombras.py CLIENT RESOURCES PACKS OUT [MODE=ENV,ENV ...]"""
import json, os, shutil, socket, statistics, subprocess, sys, tempfile, time
from pathlib import Path

CLIENT, RESOURCES, PACKS, OUT = (Path(a).resolve() for a in sys.argv[1:5])
MODES = [(m.partition("=")[0], dict(e.split(":", 1) for e in m.partition("=")[2].split(",") if e)) for m in sys.argv[5:]]
SIZE = os.environ.get("SOMBRAS_SIZE", "480x270").split("x")
SECONDS = float(os.environ.get("SOMBRAS_SECONDS", "12"))
CASES = [tuple(c.split(":")) for c in os.environ.get("SOMBRAS_PACKS", "Super-Duper-Vanilla:auto").split(",")]
OUT.mkdir(parents=True, exist_ok=True)


def control(sock, line, timeout=240):
    with socket.socket(socket.AF_UNIX) as s:
        s.settimeout(timeout); s.connect(str(sock)); s.sendall((line + "\n").encode())
        data = b""
        while not data.endswith(b"\n"):
            part = s.recv(1 << 16)
            if not part:
                break
            data += part
    reply = json.loads(data or b"{}")
    if reply.get("error"):
        raise RuntimeError(f"{line}: {reply['error']}")
    return reply.get("result", reply) if isinstance(reply.get("result"), dict) else reply


def until(sock, test, limit, proc):
    end = time.time() + limit
    last = None
    while time.time() < end:
        if proc.poll() is not None:
            raise RuntimeError(f"the game ended: {proc.returncode}")
        try:
            last = control(sock, "status", 30)
            if test(last):
                return last
        except (OSError, ValueError, RuntimeError) as e:
            last = str(e)
        time.sleep(0.5)
    raise RuntimeError(f"not in {limit} s: {str(last)[:600]}")


def share(values, p):
    values = sorted(values)
    return values[min(len(values) - 1, int(len(values) * p))] if values else 0.0


def figures(summary):
    ms = summary.get("frame_ms") or []
    gpu = summary.get("gpu_ms") or []
    gpu = gpu if isinstance(gpu, list) else []
    cpu = summary.get("cpu_ms") if isinstance(summary.get("cpu_ms"), list) else []
    if not ms:
        return {"summary": summary}
    slow = sorted(ms, reverse=True)
    low = lambda s: 1000 / statistics.fmean(slow[:max(1, int(len(slow) * s))])
    # A map drawn every other frame leaves every other frame dear: how far neighbours are apart, of the frame.
    swing = statistics.fmean(abs(a - b) for a, b in zip(ms, ms[1:])) / statistics.fmean(ms) if len(ms) > 1 else 0
    gswing = statistics.fmean(abs(a - b) for a, b in zip(gpu, gpu[1:])) / statistics.fmean(gpu) if len(gpu) > 1 else 0
    return {"frames": len(ms), "fps": len(ms) / (sum(ms) / 1000), "low1": low(0.01), "low01": low(0.001),
            "avg": statistics.fmean(ms), "p50": share(ms, .5), "p90": share(ms, .9), "p99": share(ms, .99), "max": slow[0],
            "cpu": statistics.fmean(cpu) if cpu else None, "gpu": statistics.fmean(gpu) if gpu else None,
            "gpu_p50": share(gpu, .5), "gpu_p90": share(gpu, .9), "swing": swing, "gpu_swing": gswing,
            "passes": {**(summary.get("gpu_passes") or {}), **{p["stage"]: p["p50_ms"] for p in summary.get("shader_passes") or []}}}


def compare(sock, pack):
    """The same views drawn each way: how far the new way's picture is from the whole map's, beside how far two of the
    whole map's are from each other (leaves, water and clouds move)."""
    from PIL import Image, ImageChops
    control(sock, "command tick freeze")
    rows = {}
    for view, yaw, pitch in (("sombra", 90, 55), ("suelo", -90, 55), ("horizonte oeste", 90, 8), ("horizonte este", -90, 8), ("abajo", 45, 80)):
        control(sock, f"look {yaw} {pitch}")
        shots = []
        for k, way in enumerate(("every", "apart", "every")):
            control(sock, f"shadow-lab {way}"); time.sleep(5)
            path = OUT / f"{pack}-{view.replace(' ', '-')}-{k}-{way}.png"
            control(sock, f"screenshot {path}"); shots.append(Image.open(path).convert("RGB"))
        def far(a, b):
            worst = [max(p) for p in ImageChops.difference(a, b).getdata()]
            return 100 * sum(w > 24 for w in worst) / len(worst)
        rows[view] = (far(shots[0], shots[1]), far(shots[0], shots[2]))
    control(sock, "command tick unfreeze"); control(sock, "shadow-lab auto")
    return rows


def run(pack, profile, mode, env):
    home = Path(tempfile.mkdtemp(prefix="sombras-")); (home / "shaderpacks").mkdir()
    shutil.copytree(PACKS / pack, home / "shaderpacks" / pack, ignore=shutil.ignore_patterns(".git"))
    (home / "options.txt").write_text("renderDistance:6\nsimulationDistance:5\nmaxFps:260\nenableVsync:false\ntutorialStep:none\n")
    sock = home / "c.sock"; name = f"{pack}-{profile}-{mode}"; log = (OUT / f"{name}.log").open("w")
    full = {**os.environ, "SUNRISE_SHADER_PACK": pack, "SUNRISE_SHADER_PROFILE": profile, "RUST_LOG": "info", **env}
    proc = subprocess.Popen([str(CLIENT), "--resources", str(RESOURCES), "--control-socket", str(sock), "--no-pause", "--offscreen",
                             "--weather", "clear", "--time", "2200", "--width", SIZE[0], "--height", SIZE[1]],
                            cwd=home, env=full, stdout=log, stderr=subprocess.STDOUT)
    rows = {}
    try:
        until(sock, lambda s: s.get("screen") == "title" and s.get("renderer"), 300, proc)
        control(sock, "open sombras 20260 creative")
        until(sock, lambda s: s.get("screen") == "playing", 300, proc)
        for line in ("command gamerule minecraft:advance_time false", "command gamerule minecraft:spawn_mobs false",
                     "command time set 2200", "command weather clear"):
            try:
                control(sock, line)
            except RuntimeError as e:
                print(name, e)
        status = control(sock, "status"); (OUT / f"{name}-status.json").write_text(json.dumps(status, indent=1))
        time.sleep(5)
        # The same place in every run: the ground at a fixed column.
        for line in ("command spreadplayers 100 100 0 1 false @s", "command tp @s 100.5 ~ 100.5"):
            try:
                control(sock, line)
            except RuntimeError as e:
                print(name, e)
            time.sleep(2)
        # A clearing of plain ground to see one's shadow on, whatever the seed put there.
        for line in ("command fill ~-14 ~ ~-14 ~14 ~20 ~14 minecraft:air", "command fill ~-14 ~-1 ~-14 ~14 ~-1 ~14 minecraft:smooth_stone"):
            try:
                control(sock, line)
            except RuntimeError as e:
                print(name, e)
        time.sleep(float(os.environ.get("SOMBRAS_SETTLE", "40")))
        try:
            control(sock, "gpu-passes on")
        except RuntimeError as e:
            print(name, "gpu-passes", e)
        # The sun is in the east in the morning: the shadow falls to the west (yaw 90).
        for scene, yaw, pitch in (("sombra", 90, 55), ("suelo", -90, 55), ("horizonte", -90, 5)):
            control(sock, f"look {yaw} {pitch}"); time.sleep(4)
            control(sock, "stats reset"); time.sleep(SECONDS)
            rows[scene] = figures(control(sock, "stats raw"))
            rows[scene]["shadows"] = control(sock, "shadow-lab status").get("shadows")
            control(sock, f"screenshot {OUT / (name + '-' + scene + '.png')}")
        control(sock, "look 90 55"); time.sleep(2); control(sock, "stats reset")
        end = time.time() + SECONDS
        while time.time() < end:
            control(sock, "turn 4 0"); time.sleep(0.05)
        rows["giro"] = figures(control(sock, "stats raw"))
        control(sock, "look 90 55"); control(sock, "key w down"); control(sock, "stats reset"); time.sleep(SECONDS / 2)
        rows["caminar"] = figures(control(sock, "stats raw")); control(sock, "key w up")
        rss = [l.split()[1] for l in open(f"/proc/{proc.pid}/status") if l.startswith("VmRSS")]
        memory[name] = int(rss[0]) // 1024
        if mode == MODES[-1][0]:  # the phone's own shadow test, as the Diagnostics page runs it
            control(sock, "gpu-passes off")
            pictures[pack] = compare(sock, pack)
            control(sock, "shadow-lab")
            for _ in range(80):
                time.sleep(5)
                lab = control(sock, "shadow-lab status")
                if not lab.get("running"):
                    break
            print("\n".join([f"\nPrueba de un toque, {pack}:"] + lab.get("lines", [])), file=sys.stderr)
            labs[pack] = lab.get("lines", [])
            found = subprocess.run(["find", str(home), str(Path.home()), "-name", "shadow-lab.json", "-mmin", "-5"], capture_output=True, text=True).stdout.split()
            for f in found[:1]:
                shutil.copy(f, OUT / f"{pack}-shadow-lab.json")
    except Exception as e:  # what was measured until then still counts
        rows["error"] = str(e)[:800]
    finally:
        try:
            control(sock, "quit", 30)
        except (OSError, ValueError, RuntimeError):
            pass
        try:
            proc.wait(60)
        except subprocess.TimeoutExpired:
            proc.kill()
        log.close()
    return rows


results, memory, labs, pictures = {}, {}, {}, {}
for pack, profile in CASES:
    for mode, env in MODES:
        results[f"{pack} {profile} {mode}"] = run(pack, profile, mode, env)
        (OUT / "sombras.json").write_text(json.dumps(results, indent=1))
f = lambda v, d=1: "—" if v is None else f"{v:.{d}f}"
print(f"# Sombras en el juego · corrida {os.environ.get('GITHUB_RUN_NUMBER', 'local')} · {'x'.join(SIZE)} · GPU por software")
print("\n| Pack y modo | Escena | Cuadros | Medio ms | p50 | p90 | p99 | Máx | 1 % bajo FPS | CPU ms | GPU ms | GPU p50/p90 | Salto entre cuadros |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|")
for key, rows in results.items():
    for scene, r in rows.items():
        if scene == "error":
            print(f"| {key} | ERROR | {r} |"); continue
        if "avg" not in r:
            print(f"| {key} | {scene} | sin cuadros |"); continue
        print(f"| {key} | {scene} | {r['frames']} | {f(r['avg'])} | {f(r['p50'])} | {f(r['p90'])} | {f(r['p99'])} | {f(r['max'])} | {f(r['low1'])} | {f(r['cpu'])} | {f(r['gpu'])} | {f(r['gpu_p50'])}/{f(r['gpu_p90'])} | {f(100 * r['swing'], 0)} % |")
print("\nMemoria del proceso (MiB): " + ", ".join(f"{k} {v}" for k, v in memory.items()))
for pack, rows in pictures.items():
    print(f"\nPíxeles distintos en {pack} (más de 24/255), forma nueva contra mapa entero / mapa entero contra sí mismo: " + ", ".join(f"{v} {a:.2f} % / {b:.2f} %" for v, (a, b) in rows.items()))
for key, rows in results.items():
    print(f"\nListas de sombra de {key}: " + ", ".join(f"{s} {r['shadows']['sections']} secciones, {r['shadows']['solid_quads']} caras" for s, r in rows.items() if isinstance(r, dict) and r.get("shadows")))
for pack, lines in labs.items():
    print(f"\nPrueba de un toque en {pack}:\n\n" + "\n".join(f"- {l}" for l in lines))
for key, rows in results.items():
    for scene, r in rows.items():
        if isinstance(r, dict) and r.get("passes"):
            top = sorted(((k, v) for k, v in r["passes"].items() if isinstance(v, (int, float))), key=lambda kv: -kv[1])[:16]
            print(f"\n{key} · {scene}: " + ", ".join(f"{k} {v:.2f}" for k, v in top))
