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

def play(name, seconds, version, steps=None, wait_for="resourcesLoaded", limit=240, **extras):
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
    print("hitos (ms desde el inicio del proceso):", m.get("milestones"), "| salida:", m.get("exitCode"), flush=True)
    print(f"memoria del launcher antes de jugar: {before} MB, durante: {memory(PKG)} MB; juego: {memory(PKG + ':game')} MB")
    if m.get("exitCode") is None and m.get("milestones"):
        time.sleep(6); shot(f"{name}-1"); print("   ", re.findall(r"mFrame=\S+|frame=\[[^ ]*", sh("dumpsys window windows | grep -A25 GameActivity"))[:3])
        for i, step in enumerate(steps or []): step(); time.sleep(4); shot(f"{name}-{i + 2}")
        time.sleep(seconds); shot(f"{name}-fin")
    log = own(f"cat files/sessions/{session}/log.txt", timeout=90)
    open(f"{OUT}/{name}.log", "w").write(log[:60000] + ("\n[…]\n" + log[-60000:] if len(log) > 120000 else log[60000:]))
    open(f"{OUT}/{name}-samples.jsonl", "w").write(own(f"cat files/sessions/{session}/samples.jsonl")[-20000:])
    print("cuadros registrados:", own(f"stat -c %s files/sessions/{session}/frames.bin").strip(), "bytes")
    for line in log.splitlines():
        if re.search(r"Backend library|OpenGL|Vulkan|Setting user|Sound engine|ERROR|FATAL|abort|Exception|GPU|Reloading", line): print("  ", line[:220])
    if m.get("exitCode") is not None: print("   …últimas líneas:\n      " + "\n      ".join(l[:240] for l in log.splitlines()[-30:]))
    crash = adb("logcat", "-d", "-b", "crash")
    if crash.strip(): open(f"{OUT}/{name}-crash.txt", "w").write(crash[-20000:])
    open(f"{OUT}/{name}-logcat.txt", "w").write(adb("logcat", "-d")[-60000:])
    sh(f"am force-stop {PKG}")
    time.sleep(2)
    return m

def alive():
    """Drawing without a GPU sometimes takes the emulator down; it is started again and the next version gets its turn."""
    if adb("get-state").strip() == "device" and "1" in sh("getprop sys.boot_completed"): return
    print("el emulador se cayó; se enciende de nuevo", flush=True)
    subprocess.run(["pkill", "-9", "-f", "qemu-system"], check=False); time.sleep(3)
    print(subprocess.run(["tools/emulator/boot.sh", "34"], capture_output=True, text=True, timeout=600).stdout[-300:])

def tap(x, y): return lambda: sh(f"input tap {x} {y}")

print(adb("install", "-r", APK, timeout=300).strip())
print("Android", sh("getprop ro.build.version.release").strip(), "| GLES", sh("getprop ro.opengles.version").strip(), "| vulkan", sh("getprop ro.hardware.vulkan").strip(), "|", sh("wm size").strip())
print(re.findall(r"DisplayCutout\{insets=[^}]*", sh("dumpsys window displays"))[:1])
sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(6); shot("interfaz")
print("memoria del launcher:", memory(PKG), "MB")
auto("vulkan"); print((wait_log(r"VULKAN .*", 40) or "sin respuesta")[:600])

plan = json.load(open("tools/emulator/plan.json"))
for v in plan["install"]:
    auto("install", **v)
    print(f"instalar {v}:", wait_log(r"INSTALADO .*", 900), flush=True)
W, H = 1280, 720
for p in plan["play"]:
    # "Play Demo World" is centred, 58 interface units below a quarter of the height.
    alive()
    g = p.pop("gui", 3)
    steps = [tap(W // 2, int((H / g / 4 + 58) * g))] if p.pop("enter", False) else None
    play(p.pop("name"), p.pop("seconds", 20), p.pop("version"), steps, limit=p.pop("limit", 240), **p)
