#!/usr/bin/env python3
"""The black hole of LR Launcher on a real Android 15: behind home, as the wallpaper of the lock screen and of home at the same time, and in between. That it is
in the same place in both, that unlocking does not blink, that it stops with the screen off, that who is called passes by, and that it leaves nothing behind.

It proves what Android does. Whether HyperOS lets an app put its wallpaper on the lock screen is only known on the phone.

usage: fondo.py BETA.apk OUTDIR
"""
import atexit, io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageChops, ImageFilter, ImageStat

APK, OUT = sys.argv[1:3]
PKG = 'dev.absolutelr.launcher.beta'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
notes, bads, n = [], [], [0]

def adb(*a, timeout=90, text=True):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: note(f'sin respuesta: {a}'); return '' if text else b''
    return (r.stdout + r.stderr).decode('utf-8', 'replace') if text else r.stdout
def sh(c, timeout=90): return adb('shell', c, timeout=timeout).strip()
def note(s): notes.append(s); print(s, flush=True)
def ok(cond, what, more=''):
    if not cond: bads.append(f'{what} {more}'.strip()); shot('mal')
    note(f'{"bien: " if cond else "PROBLEMA: "}{what}' + (f' [{more}]' if more else '')); return bool(cond)
def picture():
    b = adb('exec-out', 'screencap', '-p', text=False); return Image.open(io.BytesIO(b)).convert('L') if b[:4] == b'\x89PNG' else None
def shot(name):
    n[0] += 1; b = adb('exec-out', 'screencap', '-p', text=False); open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b); return Image.open(io.BytesIO(b)).convert('L')

@atexit.register
def end():
    log = adb('logcat', '-d', '-b', 'crash', '-v', 'brief')
    if f'Process: {PKG}' in log or f'>>> {PKG}' in log: bads.append('la app se cerró'); open(os.path.join(OUT, 'cierre.txt'), 'w').write(log[-9000:])
    open(os.path.join(OUT, 'logcat.txt'), 'w').write(adb('logcat', '-d', '-b', 'main,system,events,crash', '-v', 'time', timeout=200))
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(bads)} problemas\n' + '\n'.join(bads))

def nodes():
    for _ in range(4):
        x = sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml', 40)
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(.5)
    return []
def said(e): return (e.get('content-desc') or e.get('text') or '').strip()
def press(*words, tries=5, wait=2.5):
    for _ in range(tries):
        for e in nodes():
            if any(re.fullmatch(w, said(e), re.I) for w in words):
                a, b, c, d = map(int, re.findall(r'-?\d+', e['bounds'])); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); time.sleep(wait); return said(e)
        time.sleep(1)
    return None
def pid(): return sh(f'pidof {PKG}')
def home(): sh('input keyevent 3'); time.sleep(2.5)
def off(): sh('input keyevent 223'); time.sleep(1.5)
def on(): sh('input keyevent 224'); time.sleep(2)
def unlock(): sh('wm dismiss-keyguard'); time.sleep(2)
def locked(): return 'showing=true' in sh('dumpsys window policy')
def ticks():
    f = sh(f'cat /proc/{pid()}/stat').rsplit(')', 1)[-1].split(); return int(f[11]) + int(f[12]) if len(f) > 12 else -1
def who_works():
    r = {}
    for l in sh(f'cat /proc/{pid()}/task/*/stat').split('\n'):
        m = re.match(r'\d+ \((.*)\) (.*)', l)
        if m: f = m.group(2).split(); r[m.group(1)] = r.get(m.group(1), 0) + int(f[11]) + int(f[12])
    return r
def threads(): return sh(f'cat /proc/{pid()}/task/*/comm').split('\n').count('lr-hole')
def memory():
    m = sh(f'dumpsys meminfo {PKG}'); t = re.search(r'TOTAL PSS:\s+(\d+)', m) or re.search(r'TOTAL\s+(\d+)', m); g = re.search(r'Graphics:\s+(\d+)', m); return int(t.group(1)) // 1024 if t else 0, int(g.group(1)) // 1024 if g else 0
def window(): 
    w = sh('dumpsys window windows'); i = w.find(f'{PKG}/dev.absolutelr.launcher.LauncherActivity'); return w[i:i + 2500]
W, H = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
hole = lambda i: i.crop((int(W * .36), int(H * .04), int(W * .95), int(H * .27)))   # the ring and the shadow, with nothing written on top
edge = lambda i: i.crop((int(W * .05), int(H * .15), int(W * .36), int(H * .27))).filter(ImageFilter.GaussianBlur(1)).filter(ImageFilter.FIND_EDGES)   # the edge of the shadow, at the left: it does not move, and the clock of the lock screen does not get there
light = lambda i: ImageStat.Stat(i).mean[0]
diff = lambda a, b: ImageStat.Stat(ImageChops.difference(a, b)).mean[0]
def shift(a, b):
    """How many pixels one has to be moved to be the other: 0, 0 = the same place."""
    best = min((diff(a.crop((12, 12, a.width - 12, a.height - 12)), b.crop((12 + x, 12 + y, b.width - 12 + x, b.height - 12 + y))), abs(x) + abs(y), x, y) for x in range(-12, 13, 2) for y in range(-12, 13, 2)); return best[2], best[3]

adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; settings put secure user_setup_complete 1; locksettings set-disabled false')
ok('Success' in adb('install', '-r', '-g', APK, timeout=240), 'instalar')
sh(f'cmd package set-home-activity {PKG}/dev.absolutelr.launcher.LauncherActivity; cmd role add-role-holder android.app.role.HOME {PKG}'); home(); time.sleep(8)

note('== El agujero del Launcher, sin tocar el fondo del teléfono')
a = shot('inicio'); ok(light(hole(a)) > 14, 'el agujero está detrás del inicio', f'luz {light(hole(a)):.0f}'); ok(threads() == 1, 'un solo hilo dibuja', str(threads())); ok('SHOW_WALLPAPER' not in window(), 'el teléfono no dibuja además su propio fondo')
note(f'  memoria, total y gráficos: {memory()} MB')

note('== Visitantes')
sh(f'input swipe {W // 2} {int(H * .2)} {W // 2} {int(H * .2)} 900'); time.sleep(2)
if not press('Personalizar', tries=2): sh(f'input swipe {int(W * .2)} {int(H * .12)} {int(W * .2)} {int(H * .12)} 900'); time.sleep(2); press('Personalizar')
press('Fondo'); time.sleep(2); shot('personalizar_fondo'); x = [said(e) for e in nodes()]
ok('Velocidad de giro' in x, 'la velocidad de giro está primera', ' | '.join(i for i in x if i)[:400])
ok(press('Ver algo pasar ahora') is not None, 'hay un botón para ver algo pasar'); time.sleep(9); shot('alguien_pasa')

note('== El mismo agujero, en el bloqueo y en el inicio')
for _ in range(6):
    if any(re.fullmatch('Usar tambi.n en el bloqueo', said(e)) for e in nodes()): break
    sh(f'input swipe {W // 2} {int(H * .85)} {W // 2} {int(H * .60)} 700'); time.sleep(2)
sh(f'input swipe {W // 2} {int(H * .80)} {W // 2} {int(H * .70)} 700'); time.sleep(2) # away from the edge, where the bar of Android is
ok(press('Usar tambi.n en el bloqueo') is not None, 'está el botón'); time.sleep(4); shot('vista_previa'); note('  adelante: ' + re.sub(r'.* (\S+/\S+) .*', r'\1', sh('dumpsys activity activities | grep -m1 topResumedActivity')))
p = press('set wallpaper', 'set', 'apply'); q = press('home screen and lock screen', 'home and lock screens?', 'set on both.*'); note(f'  botones: {p}, {q}'); time.sleep(5); home(); time.sleep(4)
info = sh('dumpsys wallpaper'); open(os.path.join(OUT, 'wallpaper.txt'), 'w').write(info); ok(f'{PKG}/dev.absolutelr.launcher.HoleWallpaper' in info, 'queda puesto')
b = shot('inicio_con_fondo'); ok(light(hole(b)) > 14, 'se ve detrás del inicio', f'luz {light(hole(b)):.0f}'); ok('SHOW_WALLPAPER' in window(), 'el inicio lo deja pasar en vez de dibujar otro'); ok(threads() <= 2, 'no quedan dibujos de más', f'{threads()} hilos')
ok(shift(hole(a), hole(b)) == (0, 0), 'en el mismo lugar que el del Launcher', f'corrido {shift(hole(a), hole(b))}')
off(); on(); time.sleep(3); ok(locked(), 'bloqueado'); c = shot('bloqueo'); ok(light(hole(c)) > 14, 'se ve en el bloqueo', f'luz {light(hole(c)):.0f}'); time.sleep(2); d = picture()
ok(diff(hole(c), hole(d)) > .25, 'y se mueve', f'cambio {diff(hole(c), hole(d)):.2f}')
s_ = shift(edge(b), edge(d)); ok(abs(s_[0]) + abs(s_[1]) <= 2, 'en el mismo lugar que en el inicio', f'corrido {s_}') # one step of the measure: the furrows of the ring turn

note('== Al desbloquear')
def one(k):
    """One unlocking, filmed: for how long the hole was not there, in ms of this slow machine."""
    off(); on(); time.sleep(3); sh('rm -f /sdcard/u.mp4'); r = subprocess.Popen([ADB, 'shell', 'screenrecord --time-limit 6 /sdcard/u.mp4']); time.sleep(2); sh('wm dismiss-keyguard'); r.wait(timeout=60); time.sleep(1)
    v = os.path.join(OUT, f'desbloqueo{k}.mp4'); adb('pull', '/sdcard/u.mp4', v); d = os.path.join(OUT, 'q'); os.makedirs(d, exist_ok=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', v, '-vf', 'fps=20', os.path.join(d, '%04d.png')])
    fr = sorted(os.listdir(d)); l = [light(hole(Image.open(os.path.join(d, f)).convert('L').resize((W, H)))) for f in fr]
    for f in fr: os.remove(os.path.join(d, f))
    return sum(i < .6 * sorted(l)[len(l) // 2] for i in l) * 50 if len(l) > 20 and not locked() else -1
gone = [one(k) for k in range(8)]; note(f'  sin agujero, en ms, en cada uno de 8 desbloqueos: {gone}'); ok(sum(g == 0 for g in gone) >= 6 and min(gone) >= 0, 'el agujero no parpadea ni se apaga al desbloquear', f'{sum(g == 0 for g in gone)} de 8'); shot('desbloqueado')

note('== Lo que cuesta')
sh('logcat -c'); off(); time.sleep(6); t = ticks(); k0 = who_works(); time.sleep(10); u = ticks(); k1 = who_works(); note('  por hilo: ' + ', '.join(f'{a} {(k1[a] - k0.get(a, 0)) * 10} ms' for a in k1 if k1[a] > k0.get(a, 0))); note('  LrHole: ' + ' | '.join(i.split('LrHole')[-1].lstrip(' :') for i in sh('logcat -d -s LrHole').split('\n')[-4:])); ok(0 <= u - t <= 12, 'con la pantalla apagada no trabaja', f'{(u - t) * 10} ms de procesador en 10 s'); on(); unlock()
sh('am start -W -a android.settings.SETTINGS'); time.sleep(5); t = ticks(); time.sleep(10); u = ticks(); ok(0 <= u - t <= 25, 'con una app adelante, tampoco', f'{(u - t) * 10} ms en 10 s'); home()
m = memory(); who = pid(); changed = []
sh('logcat -G 8M')
for i in range(30):
    off(); on(); unlock(); sh('input keyevent 3'); time.sleep(.8)
    if pid() != who and not changed: changed.append(i + 1); note(f'  el proceso cambió en la vuelta {i + 1}: {who} → {pid()}')
x = sh(f'dumpsys activity exit-info {PKG}'); open(os.path.join(OUT, 'salidas.txt'), 'w').write(x)
note('  salidas, según Android: ' + (' || '.join(re.sub(r'\s+', ' ', i)[:330] for i in re.split(r'ApplicationExitInfo #\d+:', x)[1:4]) or 'ninguna'))
time.sleep(6); k = memory(); ok(pid() == who and threads() <= 2, 'después de 30 bloqueos sigue el mismo proceso, sin hilos de más', f'{threads()} hilos'); ok(k[0] < m[0] * 1.25 + 15, 'y la memoria no crece', f'de {m} a {k} MB'); shot('despues_de_30')
note('  LrHole: ' + ' | '.join(i.split('LrHole')[-1].lstrip(' :') for i in sh('logcat -d -s LrHole').split('\n')[-6:]))
