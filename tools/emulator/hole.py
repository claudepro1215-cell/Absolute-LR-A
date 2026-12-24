#!/usr/bin/env python3
"""The panel of LR System on a booted emulator with Android 15: that the hole keeps turning after many openings in the same process,
what it does when the panel closes (recorded), the least brightness, and that the strip comes back after unlocking.
There is no graphics card here: it says nothing about how fluid it is.

usage: hole.py LR-SYSTEM.apk OUTDIR
"""
import io
from lr import *
from PIL import Image, ImageChops, ImageStat

def picture(): return Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p', text=False))).convert('RGB')
def panel(): return bool(re.search(r'Window\{\S+ \S+ LR Panel\}:(?:(?!Window #).)*?mHasSurface=true', sh('dumpsys window windows'), re.S))
def pull(): sh(f'input swipe {int(W * 0.8)} 6 {int(W * 0.8)} {int(H * 0.55)} 220')
def back(): sh('input keyevent 4')
def turning(what):
    pull(); time.sleep(12); shot(what); p = picture(); time.sleep(1.5); q = picture()
    b = (int(W * 0.55), int(H * 0.30), W, int(H * 0.80)); d = ImageStat.Stat(ImageChops.difference(p.crop(b), q.crop(b)).convert('L')).mean[0]
    return ok(panel() and d > 0.2, f'{what}: gira (cambio {d:.2f})', f'{what}: no gira (cambio {d:.2f}, abierto {panel()})')

note('LR System: ' + adb('install', '-r', '-g', APK).strip().split('\n')[-1])
adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure user_setup_complete 0')
sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow; settings put system screen_brightness_mode 0; settings put system screen_brightness 120'); time.sleep(8)
W, H = sorted(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
opens()
for e in range(1):
    t = sh('uiautomator dump /sdcard/w.xml >/dev/null; cat /sdcard/w.xml'); m = re.search(r'text="Ver el panel"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', t)
    if m: x = list(map(int, m.groups())); sh(f'input tap {(x[0] + x[2]) // 2} {(x[1] + x[3]) // 2}'); time.sleep(4)
t = sh('uiautomator dump /sdcard/w.xml >/dev/null; cat /sdcard/w.xml'); m = re.search(r'content-desc="Brillo"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', t); LIFT = list(map(int, m.groups())) if m else None
back(); home(); give(); ok(until(healthy, 40) is not None, 'servicio conectado', f'sin servicio: {state()}'); p0 = pid()

sh('logcat -c'); turning('recien_instalada')
# the way out, on video: opened, and closed while it records
subprocess.Popen([ADB, 'shell', 'screenrecord --bit-rate 12000000 --time-limit 9 /sdcard/cierre.mp4'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL); time.sleep(2.5); back(); time.sleep(9)
adb('pull', '/sdcard/cierre.mp4', os.path.join(OUT, 'cierre.mp4')); ok(not panel(), 'cerrado', 'no se cerró')
t = time.time(); n0 = 0
for i in range(30): pull(); time.sleep(0.9 if i % 3 else 0.1); back(); time.sleep(0.5 if i % 2 else 1.4); n0 += 1
time.sleep(2); note(f'{n0} aperturas en {time.time() - t:.0f} s'); turning('despues_de_30'); back(); time.sleep(2)
# what Android does to an app that it wants to be smaller, and a minute and a half closed: the engine lets go of everything
sh(f'am send-trim-memory {PKG} COMPLETE'); time.sleep(95); turning('despues_de_soltar_memoria'); back(); time.sleep(2)
for _ in range(5): sh('input keyevent 223'); time.sleep(1.5); sh('input keyevent 224; wm dismiss-keyguard'); time.sleep(1.5)
ok(until(strip, 12) is not None, 'después de bloquear y desbloquear cinco veces, la franja está', 'después de desbloquear no volvió la franja'); shot('desbloqueado')
turning('despues_de_bloquear')
if LIFT:
    x = (LIFT[0] + LIFT[2]) // 2; sh(f'input swipe {x} {LIFT[1] + 30} {x} {min(LIFT[3] + 260, H - 5)} 700'); time.sleep(3); v = sh('settings get system screen_brightness').strip(); shot('brillo_minimo')
    ok(v == '1', 'el brillo baja hasta 1', f'el brillo quedó en {v}')
back(); time.sleep(2)
ok(pid() == p0, 'todo en el mismo proceso', f'proceso {p0} → {pid()}')
note('agujero: ' + ' | '.join(l.split('LrHole')[-1].strip() for l in sh('logcat -d -s LrHole').strip().split('\n')[-14:]))
note('pantalla: ' + ' | '.join(l.split('LrPanel :')[-1].strip() for l in sh('logcat -d -s LrPanel').split('\n') if 'screen o' in l)[-1500:])
crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash, 'ningún error de la app', 'hubo errores: crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 4000'))
