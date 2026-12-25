#!/usr/bin/env python3
"""Installs the app, downloads real versions of Minecraft with it and opens them. Every claim printed comes from the
device: the app's own measurements, the game's log and screenshots. Waits always have a limit."""
import json, os, re, subprocess, sys, time

APK, OUT = sys.argv[1], sys.argv[2]
ADB = os.path.join(os.environ["ANDROID_HOME"], "platform-tools/adb")
PKG = "dev.absolutelr.mc"
os.makedirs(OUT, exist_ok=True)

def adb(*a, timeout=60, binary=False):
    try:
        r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    return r.stdout if binary else (r.stdout + r.stderr).decode(errors="replace")

def sh(cmd, **k): return adb("shell", cmd, **k)
def own(cmd, **k): return adb("exec-out", f"run-as {PKG} sh -c '{cmd}'", **k)

def auto(do, **extras):
    adb("logcat", "-c")
    args = " ".join(f"--es {k} '{v}'" for k, v in extras.items())
    sh(f"am start -W -n {PKG}/.AutomationActivity --es do {do} {args}")

def wait_log(pattern, limit):
    end = time.time() + limit
    while time.time() < end:
        log = adb("logcat", "-d", "-s", "LR-auto:I")
        m = re.search(pattern, log) or re.search(r"ERROR .*", log)
        if m: return m.group(0)
        time.sleep(3)
    return None

def shot(name):
    png = adb("exec-out", "screencap", "-p", binary=True)
    if len(png) > 1000:
        open(f"{OUT}/{name}.png", "wb").write(png)

def meta(session):
    try: return json.loads(own(f"cat files/sessions/{session}/meta.json"))
    except Exception: return {}

def memory(process):
    m = re.search(r"TOTAL PSS:\s+(\d+)", sh(f"dumpsys meminfo {process}")) or re.search(r"TOTAL\s+(\d+)", sh(f"dumpsys meminfo {process}"))
    return int(m.group(1)) // 1024 if m else None

def play(name, seconds, version, steps=None, wait_for="resourcesLoaded", limit=240, world_wait=0, **extras):
    print(f"\n### {name}: {version} {extras}", flush=True)
    before = memory(PKG)
    auto("play", version=version, **extras)
    s = wait_log(r"SESION \S+", 30)
    if not s or "ERROR" in s: print("no arrancó:", s); return None
    session = s.split()[1]
    end = time.time() + limit
    m = {}
    while time.time() < end:
        m = meta(session)
        if adb("get-state").strip() != "device": print("el emulador se cayó durante el arranque"); break
        if wait_for in m.get("milestones", {}) or m.get("exitCode") is not None: break
        time.sleep(3)
    if m.get("exitCode") is None and m.get("milestones") and wait_for not in m["milestones"]: stacks(name)
    print("hitos (ms desde el inicio del proceso):", m.get("milestones"), "| salida:", m.get("exitCode"), "| gráficos:", m.get("graphics"), "| shaders:", m.get("shaderProblem"), flush=True)
    print(f"memoria del launcher antes de jugar: {before} MB, durante: {memory(PKG)} MB; juego: {memory(PKG + ':game')} MB")
    if m.get("exitCode") is None and m.get("milestones"):
        time.sleep(6); shot(f"{name}-1"); open(f"{OUT}/{name}-window.txt", "w").write(sh("dumpsys window windows | grep -A60 GameActivity | head -150")); print("   ", re.findall(r"mFrame=\S+|frame=\[[^ ]*", sh("dumpsys window windows | grep -A25 GameActivity"))[:3])
        for i, step in enumerate(steps or []):
            # The game caps the interface scale so that at least 320x240 units fit.
            gw, gh = m["width"], m["height"]
            g = max(1, min(3, gw // 320, gh // 240))
            tap(W // 2, H - gh + int((gh / g / 4 + 58) * g))()
            for _ in range(60): # generating a world without a GPU takes its time
                time.sleep(2)
                if "worldJoined" in meta(session).get("milestones", {}): break
            print("entrada al mundo:", meta(session).get("milestones", {}).get("worldJoined"))
            time.sleep(12); shot(f"{name}-{i + 2}")
            if "worldJoined" not in meta(session).get("milestones", {}): break
            time.sleep(world_wait)
            tap(W // 2 + 59 * g, H - gh + gh // 2 + 56 * g)(); time.sleep(3); shot(f"{name}-mundo")  # "Continue Playing!"
            sh("input swipe 220 600 220 470 5000"); shot(f"{name}-caminar")                          # stick forward
            sh("input swipe 850 420 1050 380 900"); time.sleep(2); shot(f"{name}-mirar")             # look around
        time.sleep(seconds); shot(f"{name}-fin")
    log = own(f"cat files/sessions/{session}/log.txt", timeout=90)
    open(f"{OUT}/{name}.log", "w").write(log[:60000] + ("\n[…]\n" + log[-60000:] if len(log) > 120000 else log[60000:]))
    open(f"{OUT}/{name}-samples.jsonl", "w").write(own(f"cat files/sessions/{session}/samples.jsonl")[-20000:])
    end_meta = meta(session)
    print("al final:", {k: end_meta.get("milestones", {}).get(k) for k in ("resourcesLoaded", "worldJoined")}, "| shaders:", end_meta.get("packs", [])[:1], end_meta.get("shaderProblem") or "sin aviso de Iris")
    print("cuadros registrados:", own(f"stat -c %s files/sessions/{session}/frames.bin").strip(), "bytes")
    for line in log.splitlines():
        if re.search(r"Backend library|OpenGL|Vulkan|Setting user|Sound engine|ERROR|FATAL|abort|Exception|GPU|Reloading|[Ss]haderpack|[Ss]hader ?pack|ShaderCompile", line): print("  ", line[:220])
    if m.get("exitCode") is not None: print("   …últimas líneas:\n      " + "\n      ".join(l[:240] for l in log.splitlines()[-30:]))
    crash = adb("logcat", "-d", "-b", "crash")
    if crash.strip(): open(f"{OUT}/{name}-crash.txt", "w").write(crash[-20000:])
    open(f"{OUT}/{name}-logcat.txt", "w").write(adb("logcat", "-d")[-60000:])
    sh(f"am force-stop {PKG}")
    time.sleep(2)
    return m

def stacks(name):
    """The game is alive but does not advance: what each thread is doing, twice, to tell a slow start from a loop."""
    adb("root"); time.sleep(4); adb("wait-for-device")
    pid = sh(f"pidof {PKG}:game").strip()
    text = sh(f"top -H -b -n 1 -m 6 -p {pid}")
    tid = next((l.split()[0] for l in text.splitlines() if re.match(r"\s*\d+ u0_", l)), pid)
    for _ in range(8): # where in the kernel the busiest thread is: time spent there is not the game's code
        text += sh(f"cat /proc/{pid}/task/{tid}/syscall; cat /proc/{pid}/task/{tid}/stack; grep -E 'State|ctxt' /proc/{pid}/task/{tid}/status") + "--\n"; time.sleep(1)
    text += sh(f"cat /proc/{pid}/maps | sort -k6 | awk '{{print $6}}' | uniq -c | sort -rn | head -15") + sh(f"dmesg | tail -40") + sh(f"debuggerd -b {pid}", timeout=90)
    open(f"{OUT}/{name}-stacks.txt", "w").write(text)

def quit_game():
    """Asks Java to end the way it does when the player quits: with its shutdown hooks and its archive."""
    own("kill -15 $(pidof %s:game)" % PKG)

def bench(name, version, variants, rounds, limit=240):
    """Start times of several configurations, alternated so that a slow moment of the machine hits all of them alike."""
    print(f"\n### {name}: inicio de {version}, {rounds} rondas alternadas", flush=True)
    times = {v["label"]: [] for v in variants}
    for r in range(rounds + 1):
        for v in variants[r % len(variants):] + variants[:r % len(variants)]:
            alive()
            extras = {k: x for k, x in v.items() if k != "label"}
            auto("play", version=version, **extras)
            s = wait_log(r"SESION \S+", 30)
            if not s or "ERROR" in s: print("no arrancó", v, s); continue
            session, end, m = s.split()[1], time.time() + limit, {}
            while time.time() < end and "resourcesLoaded" not in m.get("milestones", {}) and m.get("exitCode") is None: time.sleep(2); m = meta(session)
            time.sleep(3); mem = memory(PKG + ":game"); quit_game()
            for _ in range(40):
                if meta(session).get("exitCode") is not None: break
                time.sleep(1)
            time.sleep(4)
            ms = m.get("milestones", {})
            row = {k: ms.get(k) for k in ("jvmStart", "bootstrap", "window", "firstFrame", "resourcesLoaded")}
            print(f"  ronda {r} {v['label']}: {row} memoria {mem} MB salida {meta(session).get('exitCode')}", flush=True)
            if r > 0 and row["resourcesLoaded"]: times[v["label"]].append({**row, "mem": mem}) # round 0 warms the disk and creates the archive
            if r == 0:
                log = own(f"cat files/sessions/{session}/log.txt", timeout=90)
                for line in log.splitlines():
                    if re.search(r"\[cds\]|\[warning\]|Shared|archive", line): print("     ", line[:260])
            sh(f"am force-stop {PKG}")
    for label, rows in times.items():
        for k in ("bootstrap", "firstFrame", "resourcesLoaded", "mem"):
            x = sorted(a[k] for a in rows if a.get(k))
            if x: print(f"  {label:22} {k:16} mediana {x[len(x)//2]:7}  todas {x}")

def alive():
    """Drawing without a GPU sometimes takes the emulator down; it is started again and the next version gets its turn."""
    if adb("get-state").strip() == "device" and "1" in sh("getprop sys.boot_completed"): return
    print("el emulador se cayó; se enciende de nuevo", flush=True)
    subprocess.run(["pkill", "-9", "-f", "qemu-system"], check=False); time.sleep(3)
    print(subprocess.run(["tools/emulator/boot.sh", os.environ.get("API", "34")], capture_output=True, text=True, timeout=600).stdout[-300:])

def tap(x, y): return lambda: sh(f"input tap {x} {y}")

print(adb("install", "-r", APK, timeout=300).strip())
print("Android", sh("getprop ro.build.version.release").strip(), "| GLES", sh("getprop ro.opengles.version").strip(), "| vulkan", sh("getprop ro.hardware.vulkan").strip(), "|", sh("wm size").strip())
print(re.findall(r"DisplayCutout\{insets=[^}]*", sh("dumpsys window displays"))[:1])
sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(6); shot("interfaz")
print("memoria del launcher:", memory(PKG), "MB")
auto("vulkan"); print((wait_log(r"VULKAN .*", 40) or "sin respuesta")[:600])

plan = json.load(open(sys.argv[3]))
for v in plan["install"]:
    auto("install", **v)
    print(f"instalar {v}:", wait_log(r"INSTALADO .*", 900), flush=True)
W, H = 1280, 720
for p in plan["play"]:
    # "Play Demo World" is centred, 58 interface units below a quarter of the height.
    alive()
    steps = ["enter"] if p.pop("enter", False) else None
    play(p.pop("name"), p.pop("seconds", 20), p.pop("version"), steps, limit=p.pop("limit", 240), world_wait=p.pop("world_wait", 0), **p)

alive()
for v in plan.get("dump", []):
    auto("dump", **v)
    print(f"archivo base {v}:", (wait_log(r"DUMP [\s\S]*", 200) or "sin respuesta")[:1800], flush=True)
    log = adb("logcat", "-d", timeout=60)
    open(f"{OUT}/dump-logcat.txt", "w").write(log[-150000:])
    print("\n".join("   " + l[:240] for l in log.splitlines() if re.search(r"LR-tool|LR-engine|F DEBUG|F libc|ANR in", l))[-2500:])
for b in plan.get("bench", []): bench(**b)
