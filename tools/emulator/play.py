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
RELEASE = "release" in os.path.basename(APK) # the shrunk build people install: no automation inside, and its files need root

def own(cmd, **k): return adb("exec-out", f"cd /data/data/{PKG} && {cmd}" if RELEASE else f"run-as {PKG} sh -c '{cmd}'", **k)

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

def play(name, seconds, version, steps=None, wait_for="resourcesLoaded", limit=240, world_wait=0, controls=False, **extras):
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
            for n in range(100): # generating a world without a GPU takes its time
                time.sleep(2)
                if n in (12, 30): tap(W // 2, H - gh + int((gh / g / 4 + 58) * g))() # the loading screen was still on top
                if "worldJoined" in meta(session).get("milestones", {}): break
            print("entrada al mundo:", meta(session).get("milestones", {}).get("worldJoined"))
            time.sleep(12); shot(f"{name}-{i + 2}")
            if "worldJoined" not in meta(session).get("milestones", {}): break
            time.sleep(world_wait)
            tap(W // 2 + 59 * g, H - gh + gh // 2 + 56 * g)(); time.sleep(3); shot(f"{name}-mundo")  # "Continue Playing!"
            sh("input swipe 162 480 162 470 5000"); shot(f"{name}-caminar")                          # stick forward
            sh("input swipe 850 420 1050 380 900"); time.sleep(2); shot(f"{name}-mirar")             # look around
            if controls: controls_in_world(name)
        time.sleep(seconds); shot(f"{name}-fin")
    if controls and meta(session).get("exitCode") is None: # quitting in order writes down what the touches took
        quit_game(); time.sleep(6); print("toques medidos:", meta(session).get("touch"))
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
            pauses = [float(x) for x in re.findall(r"Pause .*?([\d.]+)ms", own(f"cat files/sessions/{session}/gc.log", timeout=30))]
            row["gcMs"], row["gcN"] = round(sum(pauses)), len(pauses)
            print(f"  ronda {r} {v['label']}: {row} memoria {mem} MB salida {meta(session).get('exitCode')}", flush=True)
            if r > 0 and row["resourcesLoaded"]: times[v["label"]].append({**row, "mem": mem}) # round 0 warms the disk and creates the archive
            sh(f"am force-stop {PKG}")
    for label, rows in times.items():
        for k in ("bootstrap", "firstFrame", "resourcesLoaded", "gcN", "gcMs", "mem"):
            x = sorted(a[k] for a in rows if a.get(k))
            if x: print(f"  {label:22} {k:16} mediana {(x[(len(x)-1)//2] + x[len(x)//2]) // 2:7}  todas {x}")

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
if RELEASE: adb("root"); time.sleep(4); adb("wait-for-device")
else: auto("vulkan"); print((wait_log(r"VULKAN .*", 40) or "sin respuesta")[:600])

def size():
    m = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]
    return int(m[0]), int(m[1])

def find(text, exact=True):
    """Centre of a text or of a described icon, read from Android's accessibility tree: what a person could tap."""
    sh("uiautomator dump /sdcard/ui.xml"); xml = sh("cat /sdcard/ui.xml")
    for m in re.finditer(r'<node [^>]*>', xml):
        n = m.group(0); box = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        said = [x for x in re.findall(r' (?:text|content-desc)="([^"]*)"', n) if x]
        if box and any((x == text) if exact else (text in x) for x in said):
            x0, y0, x1, y1 = map(int, box.groups())
            if x1 > x0 and y1 > y0: return (x0 + x1) // 2, (y0 + y1) // 2

def press(text, exact=True, scroll=0, limit=20):
    """Taps a text, scrolling [scroll] pixels at a time until it shows up. False if it never does."""
    end = time.time() + limit
    w, h = size()
    while time.time() < end:
        at = find(text, exact)
        if at: tap(*at)(); print("  toqué:", text, at, flush=True); time.sleep(1.2); return True
        if scroll: sh(f"input swipe {w // 2} {h // 2 + scroll // 2} {w // 2} {h // 2 - scroll // 2} 400")
        time.sleep(0.6)
    print("  NO APARECIÓ:", text, flush=True); shot("falta-" + re.sub(r"\W+", "-", text)); return False

def check(what, ok): print("  ", "BIEN" if ok else "MAL ", what, flush=True); return ok

def book():
    try: return json.loads(own("cat files/launcher/controls.json"))
    except Exception: return {}

def active():
    b = book(); return next((l for l in b.get("layouts", []) if l["id"] == b.get("active")), {})

def interface(version, screen=None, density=None):
    """Every screen with the finger: create, install, arrange the controls, play, quit from the game, restart the phone."""
    print(f"\n### interfaz: {version} tocando la pantalla {screen} {density}", flush=True)
    if screen: sh(f"wm size {screen}; wm density {density}"); time.sleep(3)
    w, h = size()
    sh(f"pm clear {PKG}"); sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(5); shot("ui-01-inicio-vacio")
    print("  memoria del launcher recién abierto:", memory(PKG), "MB")
    if not press("Crear instancia"): return
    time.sleep(6); press("Fabric"); press("Sodium e Iris"); shot("ui-02-nueva")
    if not press(version, scroll=h // 3, limit=90): return
    press("Crear con la " + version)
    start = time.time()
    for n in range(45):
        time.sleep(3)
        if n == 3: shot("ui-03-instalando")
        if find("Jugar la demo"): break
    check("instalada con la interfaz en %d s" % (time.time() - start), bool(find("Jugar la demo")))
    shot("ui-04-inicio")
    press("Biblioteca"); shot("ui-05-biblioteca")
    press("Jugar"); press("Mods"); shot("ui-06-mods"); check("Sodium e Iris en la lista", bool(find("iris", exact=False)) and bool(find("sodium", exact=False)))
    sh("input keyevent 4"); time.sleep(1); press("Shaders"); shot("ui-07-shaders"); sh("input keyevent 4"); time.sleep(1)
    press("Ajustes de la instancia"); shot("ui-08-instancia")

    press("Controles"); shot("ui-09-controles")
    press("Personalizado", scroll=h // 4)
    check("el perfil elegido queda guardado", active().get("id") == "personalizado")
    press("Bedrock clásico", scroll=-h // 4)
    press("Editar y probar", scroll=-h // 4); time.sleep(3); shot("ui-10-editor")
    d = (density or 240) / 160; W2, H2 = max(w, h), min(w, h)
    # Jump, whose centre is 62 and 126 dp from the corner, is dragged 60 dp to the left and 40 up.
    x, y = W2 - 62 * d, H2 - 126 * d
    sh(f"input swipe {int(x)} {int(y)} {int(x - 60 * d)} {int(y - 40 * d)} 900"); time.sleep(1); shot("ui-11-editor-movido")
    press("Probar"); sh(f"input swipe {int(108 * d)} {int(H2 - 108 * d - 56 * d)} {int(108 * d)} {int(H2 - 108 * d - 58 * d)} 2500 & sleep 1.2; screencap -p /sdcard/t.png; wait")
    open(f"{OUT}/ui-12-editor-probando.png", "wb").write(adb("exec-out", "cat", "/sdcard/t.png", binary=True))
    press("Terminar"); press("Guardar"); time.sleep(2); shot("ui-13-controles-guardado")
    l = active(); jump = next((i for i in l.get("items", []) if i["act"] == "JUMP"), {})
    check(f"el editor guardó una copia: {l.get('name')}, Saltar en {jump.get('dx')}, {jump.get('dy')} dp", l.get("name") == "Bedrock clásico mío" and abs(jump.get("dx", 0) - 122) < 8 and abs(jump.get("dy", 0) - 166) < 8)
    check("el perfil original sigue igual", next(i for x in book()["layouts"] if x["id"] == "bedrock" for i in x["items"] if i["act"] == "JUMP")["dx"] == 62)
    sh(f"am force-stop {PKG}"); sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(4)
    press("Controles"); check("sigue después de cerrar la app", bool(find("Bedrock clásico mío", exact=False)))

    # Files chosen by hand, through Android's own picker: a Bedrock configuration and a shader pack.
    import zipfile
    open("/tmp/options.txt", "w").write("mp_username:Steve\nctrl_interactionModel:1\nctrl_sensitivity_touch:0.75\ngfx_moveStickX:0.16\ngfx_moveStickY:0.7\ngfx_moveStickScale:1.1\ngfx_moveStickOpacity:0.8\n" + "".join(f"gfx_touchButton{n}X:{x}\ngfx_touchButton{n}Y:{y}\ngfx_touchButton{n}Scale:1\ngfx_touchButton{n}Opacity:0.7\n" for n, x, y in ((1, .94, .38), (2, .84, .5), (3, .94, .6), (4, .74, .82), (5, .9, .82))))
    with zipfile.ZipFile("/tmp/pack-de-prueba.zip", "w") as z: z.writestr("shaders/shaders.properties", "")
    adb("push", "/tmp/options.txt", "/sdcard/Download/options.txt"); adb("push", "/tmp/pack-de-prueba.zip", "/sdcard/Download/pack-de-prueba.zip")
    press("Elegir archivo", scroll=h // 3); time.sleep(4); shot("ui-20-elegir")
    if not find("options.txt"): press("Show roots"); press("Downloads")
    press("options.txt"); time.sleep(5); shot("ui-21-bedrock-en-el-editor"); press("Guardar"); time.sleep(2)
    l = active(); check(f"importó de Bedrock: {l.get('name')}, {l.get('move')}, {l.get('aim')}, sensibilidad {l.get('sensitivity')}", l.get("name") == "Mi Bedrock" and l.get("aim") == "CROSSHAIR" and abs(l.get("sensitivity", 0) - 1.25) < .01)
    shot("ui-22-bedrock-guardado")
    press("Jugar"); press("Shaders"); press("Agregar un pack"); time.sleep(4)
    if not find("pack-de-prueba.zip"): press("Show roots"); press("Downloads")
    press("pack-de-prueba.zip"); time.sleep(3); press("pack-de-prueba"); time.sleep(1); shot("ui-23-shader-encendido")
    iris = own("cat files/launcher/instances/*/config/iris.properties"); check("el pack queda elegido para Iris", "shaderPack=pack-de-prueba.zip" in iris and "enableShaders=true" in iris)
    press("pack-de-prueba"); time.sleep(1); check("y se apaga", "enableShaders=false" in own("cat files/launcher/instances/*/config/iris.properties"))
    press("Controles"); press("Bedrock clásico mío", scroll=h // 4)

    press("Jugar"); press("Jugar la demo"); time.sleep(4); shot("ui-14-abriendo")
    session = lambda: (own("ls files/sessions").split()[-1:] or [""])[0]
    for _ in range(60):
        time.sleep(3)
        if "resourcesLoaded" in meta(session()).get("milestones", {}): break
    time.sleep(20); shot("ui-15-juego")
    print("  procesos:", sh(f"ps -A -o NAME,RSS | grep {PKG}").split("\n")[:4], "| juego:", memory(PKG + ":game"), "MB", flush=True)
    m = meta(session()); gw, gh = m.get("width", W2), m.get("height", H2); g = max(1, min(gw // 320, gh // 240))
    for wait in (5, 20, 25): # the loading screen can still be on top
        time.sleep(wait); tap(int((gw / 2 + 50 * g) * W2 / gw), int((gh / g / 4 + 117) * g * H2 / gh))(); time.sleep(10)
        if meta(session()).get("exitCode") is not None: break
    m = meta(session()); check(f"el juego se cierra desde su menú, código {m.get('exitCode')}", m.get("exitCode") == 0)
    print("  toques medidos:", m.get("touch"), "con", m.get("controls")); shot("ui-16-vuelta")
    press("Rendimiento"); shot("ui-17-rendimiento"); press("Ajustes"); shot("ui-18-ajustes"); press("Diagnósticos", scroll=h // 4); time.sleep(1); shot("ui-19-diagnosticos")

    print("  reiniciando Android", flush=True); adb("reboot"); time.sleep(25); adb("wait-for-device", timeout=120)
    for _ in range(60):
        if "1" in sh("getprop sys.boot_completed"): break
        time.sleep(2)
    time.sleep(8); adb("root"); time.sleep(4); adb("wait-for-device"); sh("input keyevent 82")
    check("los controles siguen después de reiniciar el teléfono", active().get("name") == "Bedrock clásico mío")
    for name, sz, dn in (("chica-16-9", "720x1280", 320), ("moto-g20", "720x1600", 280), ("tablet", "1536x2048", 320), ("horizontal", "1280x720", 240)):
        sh(f"am force-stop {PKG}; wm size {sz}; wm density {dn}"); time.sleep(3)
        sh("am start -W -n " + PKG + "/.ui.MainActivity"); time.sleep(4); shot(f"pantalla-{name}-inicio"); ok = press("Controles"); shot(f"pantalla-{name}-controles")
        check(f"{name}: abre y navega", ok)

# ---- Several fingers at once ----

class Fingers:
    """Real touches of several fingers, written to the touch panel of the emulator: 'input' only knows about one."""
    def __init__(self):
        adb("root"); time.sleep(4); adb("wait-for-device")
        self.dev = None
        for block in sh("getevent -lp").split("add device")[1:]:
            if 'multi_touch_1"' in block and "ABS_MT_POSITION_X" in block: # there is one for each possible display; the first is the phone's
                self.dev = re.search(r"(/dev/input/event\d+)", block).group(1)
                self.max = [int(re.search(k + r".*?max (\d+)", block).group(1)) for k in ("ABS_MT_POSITION_X", "ABS_MT_POSITION_Y")]
                break
        print("  panel:", self.dev, getattr(self, "max", None))
    def _at(self, slot, x, y): return [(3, 47, slot), (3, 53, int(x / 1280 * self.max[0])), (3, 54, int(y / 720 * self.max[1]))]
    def script(self, steps):
        """[('down', slot, x, y) | ('move', slot, x, y) | ('up', slot) | ('sleep', s)]; consecutive steps without sleep are one report."""
        out, batch = [], []
        def flush():
            nonlocal batch
            if batch: out.extend(f"sendevent {self.dev} {t} {c} {v}" for t, c, v in batch + [(0, 0, 0)]); batch = []
        for st in steps:
            if st[0] == "sleep": flush(); out.append(f"sleep {st[1]}")
            elif st[0] == "down": batch += [(3, 47, st[1]), (3, 57, 100 + st[1])] + self._at(*st[1:])[1:] + [(3, 58, 60), (1, 330, 1)]
            elif st[0] == "move": batch += self._at(*st[1:])
            elif st[0] == "up": batch += [(3, 47, st[1]), (3, 57, 4294967295)]
        flush()
        sh("; ".join(out), timeout=90)

def presses():
    """What the controls sent to the game: how many things were held at once at most, and what was left held."""
    held, most, seq = set(), set(), []
    for line in adb("logcat", "-d", "-s", "LR-input:I").splitlines():
        m = re.search(r"LR-input: ([+-])(\S+)", line)
        if not m: continue
        seq.append(m.group(1) + m.group(2))
        held.add(m.group(2)) if m.group(1) == "+" else held.discard(m.group(2))
        if len(held) > len(most): most = set(held)
    return seq, most, held

def controls_in_world(name):
    """With a world open: walking, looking, jumping and breaking with several fingers, and what happens on leaving."""
    print("  -- controles dentro del mundo", flush=True)
    f = Fingers()
    if not f.dev: check("hay un panel táctil", False); return
    pads = {"bedrock": ((162, 558), (162, 474), (1187, 531), (1061, 468)), "personalizado": ((156, 564), (156, 490), (1193, 609), (1169, 501))}
    for profile, (stick, ahead, jump, attack) in pads.items():
        auto("controls", profile=profile); time.sleep(4); shot(f"{name}-{profile}-antes"); adb("logcat", "-c")
        f.script([("down", 0, *ahead), ("sleep", 0.4), ("down", 1, 760, 300), ("sleep", 0.1)] + [x for i in range(10) for x in (("move", 1, 760 + i * 22, 300 + i * 3), ("sleep", 0.05))]
                 + [("down", 2, *jump), ("sleep", 0.5), ("down", 3, *attack), ("sleep", 0.4)] + [x for i in range(8) for x in (("move", 1, 960 - i * 18, 327), ("sleep", 0.05))]
                 + [("up", 2), ("sleep", 0.2), ("up", 3), ("up", 1), ("sleep", 0.2), ("up", 0), ("sleep", 0.3)])
        seq, most, held = presses()
        check(f"{profile}: adelante, saltar y atacar a la vez mientras se mira: {sorted(most)}", {"17", "57", "mouse0"} <= most)
        check(f"{profile}: al levantar los dedos no queda nada: {sorted(held)}", not held)
        time.sleep(1.5); shot(f"{name}-{profile}-despues")
        # Fingers still down while the app is left.
        adb("logcat", "-c"); f.script([("down", 0, *ahead), ("down", 1, *jump), ("sleep", 0.5)]); sh("input keyevent 3"); time.sleep(2)
        seq, most, held = presses(); check(f"{profile}: al salir con los dedos apoyados se suelta todo: {seq}", {"17", "57"} <= most and not held)
        f.script([("up", 0), ("up", 1)]); sh(f"am start -n {PKG}/.ui.MainActivity"); time.sleep(1); auto("controls", profile=profile); time.sleep(2)

plan = json.load(open(sys.argv[3]))
for v in plan["install"]:
    auto("install", **v)
    print(f"instalar {v}:", wait_log(r"INSTALADO .*", 900), flush=True)
if plan.get("interface"): interface(**plan["interface"])
W, H = 1280, 720
for p in plan["play"]:
    # "Play Demo World" is centred, 58 interface units below a quarter of the height.
    alive()
    steps = ["enter"] if p.pop("enter", False) else None
    play(p.pop("name"), p.pop("seconds", 20), p.pop("version"), steps, limit=p.pop("limit", 240), world_wait=p.pop("world_wait", 0), controls=p.pop("controls", False), **p)

alive()
for b in plan.get("bench", []): bench(**b)
