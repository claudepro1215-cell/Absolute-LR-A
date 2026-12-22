#!/usr/bin/env python3
"""Uses LR Camera like a person would, on a booted emulator: every mode, gallery, settings, reports, and a monkey at the end.

It checks that the app works (nothing crashes, files are written and are valid). It says NOTHING about photo quality,
speed or temperature on the phone: the emulator has a synthetic camera and another processor.

usage: smoke.py APK OUTDIR
PART=short: only a photo, night mode and the rescue of an unfinished photo (about 10 minutes instead of an hour).
PART=engines: a photo with each engine, Live with both, and the bar over the camera app of the emulator.
"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
PKG = 'dev.absolutelr.camera'
DIR = '/sdcard/DCIM/LR Camera'
SAMPLES = '/sdcard/Download/LR Camera'
ADB = os.path.join(os.environ.get('ANDROID_HOME', ''), 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
os.makedirs(OUT, exist_ok=True)
notes, problems, shots, blind = [], [], [0], [0]
PART = os.environ.get('PART', '')
FULL = PART not in ('short', 'engines')
slow = [1.0]   # how much slower than usual this machine is: a shared one can take several times longer


def adb(*a, timeout=60, text=True):
    try:
        r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
        return r.stdout.decode('utf-8', 'replace') if text else r.stdout
    except subprocess.TimeoutExpired:
        note(f'adb {" ".join(a)[:80]}: sin respuesta en {timeout} s')
        return '' if text else b''


def sh(cmd, timeout=60): return adb('shell', cmd, timeout=timeout)
def note(s): notes.append(s); print(s, flush=True)
def bad(s):
    problems.append(s); note('PROBLEMA: ' + s)
    # the job may be cut before the end: what is known at this moment is written now
    n = len(problems)
    if n > 8: return
    open(os.path.join(OUT, f'problema_{n}.txt'), 'w').write(s + '\n\n' + why() + '\n\n' + sh('logcat -d -t 2500 -v threadtime', timeout=90))


def why():
    """Why Android says that the app's last processes ended: crash, no answer, memory…"""
    return sh(f'dumpsys activity exit-info {PKG}', timeout=30)[:6000]




def screen(name):
    shots[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG':
        open(os.path.join(OUT, f'{shots[0]:02d}_{name}.png'), 'wb').write(b)


def nodes():
    """What is on screen, by accessibility. uiautomator waits for a still screen, and a camera never is: it may give up."""
    for _ in range(4):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=30)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: seen = [n.attrib for n in ET.fromstring(x[x.index('<?xml') if '<?xml' in x else x.index('<hierarchy'):]).iter('node')]
            except ET.ParseError: seen = None
            if seen is not None:
                # "X isn't responding" of another app of the emulator, over everything: out of the way
                talk = next((n.get('text', '') for n in seen if re.search(r"isn't responding|keeps stopping|has stopped", n.get('text', ''))), '')
                close = next((n for n in seen if n.get('text') in ('Close app', 'Wait', 'OK')), None)
                if not talk or not close: return seen
                note('cartel del emulador: ' + talk)
                p = centre(close); sh(f'input tap {p[0]} {p[1]}'); time.sleep(1.5)
                continue
        time.sleep(0.5)
    blind[0] += 1
    return []


# Where things are on the 1080×2400 screen of the emulator, for when the screen cannot be read.
KNOWN = {'Disparar': (540, 2156), 'Grabar': (540, 2156), 'Galería': (171, 2156), 'Cambiar de cámara': (908, 2156), 'Ajustes': (979, 152), ' MP': (538, 152), '1': (440, 1763), '2': (549, 1763), '5': (649, 1763)}


def centre(n):
    a = list(map(int, re.findall(r'-?\d+', n['bounds'])))
    return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2, a


def find(label, exact=True):
    seen = nodes()
    for n in seen:
        for k in ('content-desc', 'text'):
            v = n.get(k, '')
            if (v == label) if exact else (label.lower() in v.lower()): return centre(n)
    return (*KNOWN[label], None) if not seen and label in KNOWN else None


def tap(label, exact=True, wait=0.8, needed=True):
    p = find(label, exact)
    if not p:
        if needed: bad(f'no aparece «{label}» en pantalla'); screen('falta_' + re.sub(r'\W+', '_', label))
        return False
    sh(f'input tap {p[0]} {p[1]}'); time.sleep(wait)
    return True


def raw_copy(name):
    """Keeps the RAW burst that the app saves before developing, to reproduce the photo in tools/fusion-lab. Runs on the device."""
    d = f'/data/local/tmp/raf/{name}'
    loop = f'for i in $(seq 1 60); do for j in /data/data/{PKG}/files/vault/*.json; do [ -f "$j" ] && [ ! -f "{d}/$(basename $j)" ] && cp "${{j%.json}}.raw" {d}/ && cp "$j" {d}/; done; sleep 0.25; done'
    sh(f"mkdir -p {d}; echo '{loop}' > {d}.sh; nohup sh {d}.sh > /dev/null 2>&1 &")


def stacks(name, times=5, every=1.5):
    """What the main thread is doing, several times in a row: on SIGQUIT Android writes the stacks of every thread of the app."""
    sh('rm -f /data/anr/*')
    for _ in range(times): sh(f'kill -3 $(pidof {PKG})'); time.sleep(every)
    time.sleep(2)
    out = []
    for f in sorted(sh('ls /data/anr').split()):
        m = re.search(r'"main" prio.*?\n\n', sh(f'cat /data/anr/{f}'), re.S)
        out.append(f + '\n' + (m.group(0) if m else 'sin pila\n'))
    open(os.path.join(OUT, name + '.txt'), 'w').write('\n'.join(out))


def alive(what):
    if not sh(f'pidof {PKG}').strip():
        bad(f'la app se cerró durante: {what}')
        sh(f'am start -W -n {PKG}/.CameraActivity'); time.sleep(5)
        return False
    return True


def files():
    return [l for l in sh(f'ls -1 "{DIR}" 2>/dev/null').split('\n') if l.strip() and not l.startswith('.pending')]


def shoot(name, seconds=120, count=1):
    seconds = int(seconds * slow[0])
    before = set(files())
    p = find('Disparar')
    if not p: bad(f'{name}: no está el disparador'); return []
    if name in ('foto', 'hdr', 'noche', '50mp', 'frontal', 'zoom'): raw_copy(name)
    t = time.time()
    for _ in range(count): sh(f'input tap {p[0]} {p[1]}'); time.sleep(0.25)
    time.sleep(0.4); screen(f'{name}_disparo')
    while time.time() - t < seconds:
        new = [f for f in files() if f not in before]
        if len(new) >= count: break
        time.sleep(1)
    new = [f for f in files() if f not in before]
    if len(new) < count: bad(f'{name}: {len(new)} de {count} fotos guardadas en {seconds} s')
    note(f'{name}: {", ".join(new) or "nada"} ({time.time() - t:.0f} s hasta tener el archivo)')
    if name == 'foto': slow[0] = min(3.0, max(1.0, (time.time() - t) / 50))   # 50 s is the usual here
    alive(name)
    return new


def task(button, name, tries, option=False):
    """One of the long tasks of the diagnostics screen: start it, wait for its report, share it and come back."""
    if not tap(button, exact=False, wait=1.5): return
    if option:
        sw = [n for n in nodes() if n.get('checkable') == 'true']
        if sw: x, y, _b = centre(sw[0]); sh(f'input tap {x} {y}'); time.sleep(1)
        else: bad(f'{name}: no está su opción')
    if not tap('Empezar', wait=2): return
    for _ in range(tries):
        if find('Compartir'): break
        if not sh(f'pidof {PKG}').strip(): break
        time.sleep(3)
    else: bad(f'{name}: no terminó')
    screen(name); tap('Compartir', wait=4)   # sharing also leaves the text in a file that can be read from here
    report = sh(f'cat /data/data/{PKG}/cache/reports/LR_Camera_informe.txt')
    open(os.path.join(OUT, name + '.txt'), 'w').write(report)
    if len(report) < 200: bad(f'{name}: sin informe')
    for _ in range(4):
        sh('input keyevent 4'); time.sleep(1.5)
        if find('Explorar sensor'): break
    alive(name)


ORDER = ['NOCHE', 'HDR', 'DETALLE', 'FOTO', 'LIVE', '50 MP', '200 MP', 'PRO', 'VIDEO']
at = [3]   # the app starts in FOTO


def mode(label):
    """The dial centres the chosen mode, so its neighbours are always visible: walk until the label is on screen."""
    goal = ORDER.index(label)
    for _ in range(9):
        vis = {}
        for n in nodes():
            if n.get('text') in ORDER:
                x, y, _b = centre(n)
                if 40 < x < 1040: vis[n['text']] = (x, y)
        if not vis:   # unreadable screen: one step towards it
            if at[0] == goal: return True
            step = 1 if goal > at[0] else -1
            sh(f'input tap {540 + 226 * step} 1914'); at[0] += step; time.sleep(1.2)
            continue
        near = label if label in vis else min(vis, key=lambda v: abs(ORDER.index(v) - goal))
        sh(f'input tap {vis[near][0]} {vis[near][1]}'); at[0] = ORDER.index(near)
        time.sleep(1.6)
        if near == label: return True
    bad(f'no se pudo elegir el modo {label}')
    return False


# ------------------------------------------------------------------------------------------------ install and first start
adb('root'); time.sleep(2); adb('wait-for-device')
sh('logcat -G 16M; logcat -c; settings put global hide_error_dialogs 1; settings put secure show_first_crash_dialog_dev_option 0')
time.sleep(25)   # the emulator is still finishing its own start
print(adb('install', '-g', '-r', APK, timeout=240))
note('Android ' + sh('getprop ro.build.version.release').strip() + ', API ' + sh('getprop ro.build.version.sdk').strip() + ', ' + sh('getprop ro.product.model').strip())
open(os.path.join(OUT, 'camera_service.txt'), 'w').write(sh('dumpsys media.camera', timeout=60))
note(sh(f'am start -W -n {PKG}/.CameraActivity', timeout=60).strip().replace('\n', ' | '))
time.sleep(0.5); screen('inicio_a'); time.sleep(0.4); screen('inicio_b'); time.sleep(6)
alive('inicio'); screen('camara')
labels = sorted({n.get('content-desc') or n.get('text') for n in nodes()} - {''})
note('En pantalla: ' + ', '.join(labels))
raw = 'Procesado por el sistema' not in labels   # not every emulated camera offers it
note('RAW: ' + ('sí' if raw else 'no, la cámara de este emulador no lo ofrece'))

# ------------------------------------------------------------------------------------------------ every mode
shoot('foto'); screen('foto_despues')
if PART == 'short':
    if mode('NOCHE'): shoot('noche', 300)
    mode('FOTO')
    if tap('Ajustes', wait=1.5) and tap('Diagnóstico', wait=3):
        task('Comparar motores', 'duelo', 200)
        for _ in range(4):
            if find('Disparar'): break
            sh('input keyevent 4'); time.sleep(1.5)


def engine(label):
    """Chooses who develops, in the panel of the viewfinder."""
    if not tap(' MP', exact=False, wait=1.5): return False
    ok = tap(label, wait=2)
    if ok: screen('motor_' + label)
    sh('input keyevent 4'); time.sleep(4)
    return ok


def story():
    """What the app wrote about its last photo."""
    t = sh(f'cat /data/data/{PKG}/files/history.json 2>/dev/null || cat $(ls -t /data/data/{PKG}/files/history/* | head -1)')
    return re.findall(r'"(?:modo|foto del teléfono|detalle más allá de un cuadro|estrategia|tamaño)":"[^"]*"', t)[-5:]


def bar():
    """The phone's camera app of the emulator with the bar of LR over it. The bar is in a window that uiautomator does not read."""
    cam = 'com.android.camera2'
    if cam not in sh('pm list packages'): note('barra: este emulador no trae otra cámara'); return
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow')
    for p in ('CAMERA', 'RECORD_AUDIO', 'ACCESS_FINE_LOCATION', 'ACCESS_COARSE_LOCATION', 'READ_EXTERNAL_STORAGE', 'READ_MEDIA_IMAGES', 'READ_MEDIA_VIDEO'): sh(f'pm grant {cam} android.permission.{p}')
    sh('input keyevent 3'); time.sleep(2)
    note(sh(f'am start -W -n {PKG}/.phone.EnhanceActivity').strip().replace('\n', ' | ')); time.sleep(10)
    for _ in range(4):   # its own questions on the first start
        q = next((n for n in nodes() if n.get('text', '').upper() in ('NEXT', 'CONFIRM', 'NO THANKS', 'DENY', 'OK', 'WHILE USING THE APP')), None)
        if not q: break
        x, y, _b = centre(q); sh(f'input tap {x} {y}'); time.sleep(2)
    windows = sh('dumpsys window windows | grep -E "Window #|mHasSurface|isOnScreen"')
    front = sh('dumpsys activity activities | grep -E "ResumedActivity"')
    note('barra: al frente ' + (re.findall(r'(\S+/\S+)', front) or ['?'])[0] + ', servicio ' + ('sí' if 'BarService' in sh(f'dumpsys activity services {PKG}') else 'no'))
    if cam not in front: bad('barra: la otra cámara no quedó al frente')
    if not re.search(r'Window\{\S+ \S+ LR\}', windows): bad('barra: no hay ventana de LR sobre la otra cámara')
    screen('barra_cerrada'); d = int(re.findall(r'\d+', sh('wm density'))[-1]) / 160
    head = (int(60 * d), int(172 * d))
    sh(f'input tap {head[0]} {head[1]}'); time.sleep(1.5); screen('barra_abierta')
    sh(f'input tap {head[0]} {int((150 + 44 + 53 * 3.5) * d)}'); time.sleep(2); screen('barra_fusion')
    chosen = sh(f'cat /data/data/{PKG}/shared_prefs/lr_bar.xml'); note('barra: motor ' + (re.findall(r'engine">(\w+)', chosen) or ['ninguno'])[0])
    if 'FUSION' not in chosen: bad('barra: elegir Fusión no quedó')
    theirs = lambda: set(l for l in sh('ls -1 /sdcard/DCIM/Camera 2>/dev/null').split('\n') if l.endswith('.jpg') and not l.startswith('.'))
    had, other = set(files()), theirs()
    s = next((n for n in nodes() if 'shutter' in (n.get('content-desc', '') + n.get('resource-id', '')).lower()), None)
    if not s: bad('barra: no se encontró el disparador de la otra cámara'); return
    x, y, _b = centre(s); sh(f'input tap {x} {y}'); t = time.time()
    sums = None
    for k in range(int(100 * slow[0])):
        if k in (3, 6): screen('barra_disparo')
        new = theirs() - other
        if new and sums is None: sums = sh(f'md5sum "/sdcard/DCIM/Camera/{sorted(new)[0]}"').split(' ')[0]
        if set(files()) - had: break
        time.sleep(1.5)
    ours = sorted(set(files()) - had); new = sorted(theirs() - other)
    note(f'barra: original {new}, de LR {ours} ({time.time() - t:.0f} s)')
    if not new: bad('barra: la otra cámara no guardó su foto')
    if not ours: bad('barra: LR no hizo su versión')
    if new and sums and sums != sh(f'md5sum "/sdcard/DCIM/Camera/{new[0]}"').split(' ')[0]: bad('barra: la foto original cambió')
    time.sleep(2); screen('barra_resultado'); note('barra: ' + ' '.join(story()))
    front = sh('dumpsys activity activities | grep -E "ResumedActivity"')
    if cam not in front: bad('barra: no volvió a la otra cámara: ' + front.strip()[:120])
    adb('pull', '/sdcard/DCIM/Camera', os.path.join(OUT, 'fotos_otra_camara'), timeout=120)
    alive('barra')
    sh('input keyevent 3'); time.sleep(6); screen('barra_sin_camara')
    if re.search(r'Window\{\S+ \S+ LR\}', sh('dumpsys window windows')): bad('barra: sigue en pantalla sin ninguna cámara en uso')
    sh(f'am start -W -n {PKG}/.CameraActivity'); time.sleep(5)


if PART == 'engines':
    for label in ('Realista', 'Fusión', 'Máxima', 'Original'):
        if engine(label): shoot('motor_' + label, 240); note(f'{label}: ' + ' '.join(story()))
    if engine('Fusión') and mode('LIVE'):
        time.sleep(3); shoot('live_fusion', 300); note('Live Fusión: ' + ' '.join(story()))
    mode('FOTO')
    bar()
    engine('A medida')
if FULL:
    sh('input tap 700 900'); time.sleep(1.2); screen('enfoque'); time.sleep(5); screen('enfoque_sigue')
    # light and focus are two gestures: the sun beside the ring changes the light, a vertical drag elsewhere changes nothing
    def light(): return next((n['text'] for n in nodes() if n.get('text', '').startswith('Luz ')), '')
    sh('input tap 700 900; input swipe 842 900 842 790 900'); screen('luz')
    up = light(); note('Luz después de arrastrar el sol: ' + (up or 'sin cambio'))
    if not up.startswith('Luz +'): bad('arrastrar el sol no cambió la luz')
    sh('input swipe 240 1300 240 900 600'); time.sleep(0.5)
    if light() != up: bad(f'un arrastre vertical fuera del sol cambió la luz: {up} → {light() or "0"}')
    if up and tap('Luz ', exact=False, wait=1.0) and light(): bad('tocar la luz no la devolvió a cero')
    shoot('tres_seguidas', 180, 3)
    for m, n in (('NOCHE', 'noche'), ('HDR', 'hdr'), ('DETALLE', 'detalle'), ('LIVE', 'live'), ('50 MP', '50mp')):
        if mode(m): screen(n); shoot(n, 240)
    if mode('200 MP'): screen('200mp')
    if mode('PRO'):
        screen('pro')
        if tap('RAW', wait=1.0, needed=False): tap('JPEG + DNG', wait=3.5, needed=False); screen('pro_raw')
        shoot('pro', 180)
    if mode('VIDEO'):
        time.sleep(3); screen('video')
        note('Video: ' + ' / '.join(sorted({n['text'] for n in nodes() if 'fps' in n.get('text', '')})))
        before = set(files())
        if tap('Grabar', wait=5): screen('video_grabando'); tap('Pausar', wait=1.5, needed=False); tap('Seguir', wait=2, needed=False); tap('Grabar', wait=4)
        note('video: ' + (', '.join(f for f in files() if f not in before) or 'nada'))
        if not [f for f in files() if f not in before]: bad('el video no se guardó')
        alive('video')
    mode('FOTO'); time.sleep(1)
    if tap('Cambiar de cámara', wait=4, needed=False): screen('frontal'); shoot('frontal'); tap('Cambiar de cámara', wait=4)
    for z in ('2', '5'):
        if tap(z, wait=1.2, needed=False): screen(f'zoom_{z}')
    shoot('zoom'); tap('1', wait=1, needed=False)
    if tap(' MP', exact=False, needed=False): screen('panel_rapido'); sh('input keyevent 4'); time.sleep(1); screen('panel_cerrado')
    if not sh('dumpsys activity activities | grep -E "ResumedActivity.*' + PKG + '"').strip(): bad('Atrás con el panel rápido abierto salió de la app'); sh(f'am start -W -n {PKG}/.CameraActivity'); time.sleep(4)

    # ------------------------------------------------------------------------------------------------ gallery
    if tap('Galería', wait=3):
        screen('galeria_foto')
        tap('Información', wait=1.5); screen('galeria_info'); sh('input keyevent 4'); time.sleep(1)
        if tap('Antes y después', wait=2.5, needed=False): screen('galeria_cortina'); sh('input keyevent 4'); time.sleep(1)
        sh('input tap 540 1000; input tap 540 1000'); time.sleep(1.5); screen('galeria_zoom')
        sh('input keyevent 4'); time.sleep(1); screen('galeria')
        sh('input keyevent 4'); time.sleep(2)
    alive('galería')

    # ------------------------------------------------------------------------------------------------ settings and reports
    if tap('Ajustes', wait=1.5):
        screen('ajustes')
        for s in ('Resolución', 'Procesamiento', 'Inteligencia artificial', 'Video'):
            if tap(s, wait=1.2): screen('ajustes_' + s.lower().replace(' ', '_')); sh('input keyevent 4'); time.sleep(0.9)
        if tap('Diagnóstico', wait=3):
            screen('diagnostico')
            task('Explorar sensor', 'explorador', 100)
            task('Medir todo', 'banco', 330, option=True)
            task('Comparar motores', 'duelo', 200)
            # a piece of the RAW burst for studying a photo on a computer
            sw = [n for n in nodes() if n.get('checkable') == 'true']
            if not sw: bad('Diagnóstico: no está el interruptor de las muestras RAW'); screen('falta_muestras')
            else:
                x, y, _b = centre(sw[0]); sh(f'input tap {x} {y}'); time.sleep(1); screen('diagnostico_muestras')
                for _ in range(4):
                    sh('input keyevent 4'); time.sleep(1.5)
                    if find('Disparar'): break
                shoot('muestra', 180)
                for _ in range(30):
                    zips = [l for l in sh(f'ls -1 "{SAMPLES}" 2>/dev/null').split('\n') if l.endswith('.zip')]
                    if zips or not raw: break
                    time.sleep(2)
                screen('muestra_aviso')
                note('Muestras RAW: ' + (', '.join(zips) or 'ninguna'))
                if raw and not zips: bad('la muestra RAW no se guardó')

# ------------------------------------------------------------------------------------------------ interruptions and random touches
# the app dies while a photo is being developed: the next start has to finish it, once
had, p = set(files()), find('Disparar')
if raw and p:
    sh(f'input tap {p[0]} {p[1]}')
    for _ in range(60):
        if '.json' in sh(f'ls /data/data/{PKG}/files/vault'): break
        time.sleep(0.4)
    else: bad('rescate: la copia de resguardo no apareció')
    sh(f'am force-stop {PKG}'); time.sleep(1)
    if set(files()) - had: note('rescate: la foto terminó antes de cortar la app')
    sh(f'am start -n {PKG}/.CameraActivity'); t = time.time()
    again = False
    while time.time() - t < 240 * slow[0] and not set(files()) - had:
        time.sleep(2)
        # The emulator's GPU is this machine's processor: the first frame after a cold start can take more than the 5 s that Android
        # waits, and with its dialogs hidden Android closes the app instead of asking. The user would press "wait" or open it again.
        if not again and time.time() - t > 15 and not sh(f'pidof {PKG}').strip() and 'reason=6 (ANR)' in why():
            again = True; note('rescate: Android cerró la app al arrancar por esperar a la GPU emulada; se abre de nuevo'); sh(f'am start -n {PKG}/.CameraActivity')
    time.sleep(12)
    new = sorted(set(files()) - had)
    note(f'rescate: {", ".join(new) or "nada"} ({time.time() - t:.0f} s)')
    if len(new) != 1: bad(f'rescate: {len(new)} fotos en lugar de 1')
    alive('rescate'); screen('rescate')
time.sleep(5)
sh(f'am force-stop {PKG}'); time.sleep(1); sh(f'am start -n {PKG}/.CameraActivity'); stacks('pilas_arranque'); time.sleep(4)
for _ in range(4): sh('input keyevent 3'); time.sleep(1); sh(f'am start -n {PKG}/.CameraActivity'); time.sleep(2)
alive('salir y volver'); screen('despues_de_volver')
p = find('Disparar')
if p: sh(f'input tap {p[0]} {p[1]}'); time.sleep(0.6); sh('input keyevent 3'); time.sleep(25)   # leaves while a photo is being developed
note('Archivos: ' + str(len(files())))
sh(f'am start -n {PKG}/.CameraActivity'); time.sleep(3)
if FULL: print(sh(f'monkey -p {PKG} --throttle 120 --pct-syskeys 0 --pct-appswitch 0 --ignore-security-exceptions -s 7 1500', timeout=420)[-600:])
screen('despues_del_monkey')   # it may leave the app by gestures: only a crash in the log counts
# whatever was touched, the camera has to be there again and take a photo
sh('input keyevent 3'); time.sleep(3); sh(f'am start -n {PKG}/.CameraActivity'); time.sleep(8)
for _ in range(6):
    if find('Disparar') or find('Grabar'): break
    sh('input keyevent 4'); time.sleep(1.5); sh(f'am start -n {PKG}/.CameraActivity'); time.sleep(3)
if mode('FOTO'):
    for _ in range(20):   # a photo that the random touches left half way, or a mode that is still opening
        if any(n.get('content-desc') == 'Disparar' and n.get('enabled') != 'false' for n in nodes()): break
        time.sleep(3)
    shoot('final', 240)
note('Memoria: ' + ' | '.join(l.strip() for l in sh(f'dumpsys meminfo {PKG}').split('\n') if 'TOTAL PSS' in l or 'Native Heap' in l))

# ------------------------------------------------------------------------------------------------ results
note('Finales de la app según Android:\n' + why())
log = sh('logcat -d -v threadtime', timeout=120)
open(os.path.join(OUT, 'logcat.txt'), 'w').write(log)
# only this app: the emulator's own Bluetooth, for example, crashes by itself. Java crashes name the process on the next line,
# native ones at the end of theirs, cut to its last 15 letters.
lines = log.split('\n')
fatal = [l + ' ' + ' '.join(lines[i + 1:i + 3])[-160:] for i, l in enumerate(lines) if 'FATAL EXCEPTION' in l and PKG in ' '.join(lines[i:i + 3])]
twice = [f for f in files() if ' (1)' in f]
if twice: bad('fotos guardadas dos veces: ' + ', '.join(twice))
fatal += [l for l in lines if 'Fatal signal' in l and f'({PKG[-15:]})' in l]
# An ANR counts unless the main thread was only waiting for the drawing: the emulator's GPU is this machine's processor, and
# the first frames can take it several seconds. The system leaves the stacks of each one.
anrs = [l for l in lines if f'ANR in {PKG}' in l]
mains = []
for f in sh('ls /data/anr').split():
    if not f.startswith('anr_'): continue
    m = re.search(r'Cmd line: ' + re.escape(PKG) + r'\b.*?("main" prio.*?)\n\n', sh(f'cat /data/anr/{f}'), re.S)
    if m: mains.append(m.group(1))
open(os.path.join(OUT, 'anr_principal.txt'), 'w').write('\n\n'.join(mains))
if anrs and len(mains) >= len(anrs) and all('HardwareRenderer.n' in m and 'at dev.absolutelr' not in m for m in mains): note(f'{len(anrs)} aviso(s) de «no responde» esperando a la GPU emulada: no cuentan')
else: fatal += anrs
for l in fatal[:10]: bad(l.strip()[:220])
mine = [l for l in log.split('\n') if re.search(r' [WE] (Lr\w+|LrFusion)\s*:', l)]
open(os.path.join(OUT, 'avisos_app.txt'), 'w').write('\n'.join(mine))
note(f'Avisos de la app en el registro: {len(mine)}. Pantallas que no se pudieron leer: {blind[0]}')
note('Archivos guardados:\n' + sh(f'ls -l "{DIR}"'))
adb('pull', DIR, os.path.join(OUT, 'fotos'), timeout=300)
adb('pull', SAMPLES, os.path.join(OUT, 'muestras'), timeout=120)
adb('pull', '/data/anr', os.path.join(OUT, 'anr'), timeout=120)
adb('pull', f'/data/data/{PKG}/files', os.path.join(OUT, 'interno'), timeout=120)
adb('pull', '/data/local/tmp/raf', os.path.join(OUT, 'rafagas'), timeout=300)
open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\nPROBLEMAS: {len(problems)}\n' + '\n'.join(problems) + '\n')
print('PROBLEMAS:', len(problems))
sys.exit(1 if problems else 0)
