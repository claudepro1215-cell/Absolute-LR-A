#!/usr/bin/env python3
"""Where the hole of LR System is, on a booted emulator: after opening the panel again and again, turning the phone and changing the size
of the screen. What moves in the panel is the hole, so its place is measured from what changes between pictures. With an older APK,
it is measured first on it, to prove that the test sees the mistake.

usage: place.py LR-SYSTEM.apk OUTDIR [OLDER.apk]
"""
import io
from lr import *
from PIL import Image, ImageChops, ImageStat

def picture(): return Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p', text=False))).convert('RGB')
def size(): return tuple(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
def pull(): W, H = size(); sh(f'input swipe {int(W * .8)} 6 {int(W * .8)} {int(H * .55)} 220')
def shut(): sh('input keyevent 4'); time.sleep(2.5)

def where(what, tag):
    """The share of the movement in each quarter of the screen, below the clock."""
    pull(); time.sleep(11)
    ps = []
    for _ in range(6): ps.append(picture()); time.sleep(.9)
    W, H = ps[0].size; g = Image.new('L', (W, H))
    for a, b in zip(ps, ps[1:]): g = ImageChops.lighter(g, ImageChops.difference(a, b).convert('L').point(lambda v: v if v > 3 else 0))
    g.paste(0, (0, 0, W, int(H * .15)))
    n[0] += 1; ps[-1].save(os.path.join(OUT, f'{n[0]:02d}_{tag}_{what}.png')); g.point(lambda v: min(255, v * 6)).save(os.path.join(OUT, f'{n[0]:02d}_{tag}_{what}_movimiento.png'))
    q = lambda *b: ImageStat.Stat(g.crop(tuple(int(v) for v in b))).sum[0]
    all_ = max(q(0, 0, W, H), 1); right, up = q(W / 2, 0, W, H) / all_, q(0, 0, W, H / 2) / all_
    note(f'  {tag} {what}: pantalla {W}×{H}, movimiento {all_ / W / H:.2f}, a la derecha {right:.0%}, arriba {up:.0%}')
    return all_ / W / H, right, up

def ready(apk):
    adb('uninstall', PKG); note(os.path.basename(apk) + ': ' + adb('install', '-g', apk).strip().split('\n')[-1])
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow'); opens(); home(); give()
    ok(until(healthy, 40) is not None, 'servicio conectado', f'sin servicio: {state()}'); sh('logcat -c')
def said_hole(): return ' | '.join(l.split('LrHole')[-1].strip(' :') for l in sh('logcat -d -s LrHole').strip().split('\n') if 'canvas' in l or 'ready' in l)

adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure user_setup_complete 0; settings put system accelerometer_rotation 0; settings put system user_rotation 0'); time.sleep(6)

if len(sys.argv) > 3:
    ready(sys.argv[3]); a = where('primera', 'antes'); shut(); b = where('segunda', 'antes'); shut()
    ok(b[1] < .25 and a[1] > b[1] + .2, 'la versión anterior muestra el error al reabrir: la prueba lo ve', f'la prueba no ve el error de la versión anterior: {a} → {b}')
    note('  lienzo: ' + said_hole())

ready(APK); first = where('primera', 'ahora'); shut()
ok(first[0] > .05 and first[1] > .5, 'primera apertura: en su lugar, a la derecha', f'primera apertura: fuera de lugar {first}')
def check(what, shape=False):
    # with another shape the hole keeps its place and takes another share of the width: it only has to stay on the right
    p = where(what.replace(' ', '_'), 'ahora'); shut()
    ok(p[0] > .05 and (p[1] > .5 if shape else abs(p[1] - first[1]) < .15) and abs(p[2] - first[2]) < .15, f'{what}: en el mismo lugar', f'{what}: se corrió, {first} → {p}')
for i in range(3): check(f'reabierta {i + 1}')
for _ in range(8): pull(); time.sleep(.8); shut()
check('después de ocho seguidas')
pull(); time.sleep(3); sh('settings put system user_rotation 1'); time.sleep(4); shot('acostado')
sh('settings put system user_rotation 0'); time.sleep(5); home(); check('después de girar y volver')
W, H = size()
sh(f'wm size {W}x{int(W * 1.78)}'); time.sleep(6); home(); check('pantalla más corta', shape=True)
sh('wm size reset; wm density 200'); time.sleep(6); home(); check('otra densidad')
sh('wm density reset'); time.sleep(6); home(); check('de vuelta a la normal')
note('  lienzo: ' + said_hole()[-1500:])
crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash, 'ningún error de la app', 'hubo errores: crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 4000'))
