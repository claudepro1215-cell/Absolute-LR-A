#!/usr/bin/env python3
"""Who gets the touches in the place of the island of HyperOS, on a booted emulator: LR System next to a stand-in for the island
(tools/fakeisland), whose window is below the one of LR as on the phone. With an older APK, it is measured first on it, to prove that
the test sees the mistake.

It proves what Android 15 does with the touches. That the real island takes them from there is only known on the phone.

usage: island.py LR-SYSTEM.apk OUTDIR FAKEISLAND.apk [OLDER.apk]
"""
from lr import *

FAKE_APK = sys.argv[3]
FAKE = 'dev.absolutelr.fakeisland'
W, H = tuple(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
MID, LEFT, RIGHT = W // 2, int(W * .12), int(W * .88)

def say(*orders):
    for o in orders: sh(f'am broadcast -n {FAKE}/.Say -a {o}')
    time.sleep(1.2)
def heard(): return [l.split('FakeIsland: ')[-1].strip() for l in sh('logcat -d -s FakeIsland:I').split('\n') if 'FakeIsland: ' in l and 'order' not in l and 'connected' not in l]
def lr(): return [l.split('LrPanel : ')[-1].strip() for l in sh('logcat -d -s LrPanel').split('\n') if 'LrPanel : ' in l]
def clean(): sh('logcat -c')
def panel(): return bool(re.search(r'Window\{\S+ \S+ LR Panel\}:(?:(?!Window #).)*?mHasSurface=true', sh('dumpsys window windows'), re.S))
def region():
    """What Android itself has as the touchable part of the strip."""
    m = re.search(r"name=[^\n]*LR Panel borde.*?touchableRegion=([^\s]+)", sh('dumpsys input'), re.S); return m.group(1).strip(',') if m else None
def shut():
    if panel(): sh('input keyevent 4'); until(lambda: not panel(), 6)
    time.sleep(.6)
def tap(x): sh(f'input tap {x} 12'); time.sleep(.9)
def hold(x): sh(f'input swipe {x} 12 {x} 12 900'); time.sleep(.9)
def came(): return 'comes' in lr()  # LR itself says that its panel answered to the finger; when it is drawn depends on this machine
def pull(x): sh(f'input swipe {x} 8 {x} {int(H * .5)} 220'); until(lambda: came() or heard(), 8); time.sleep(2.2)
def order():
    t = sh('dumpsys window windows'); a, b = t.find('LR Panel borde}'), t.find('Isla falsa}'); return a, b

def ready(apk, look=''):
    adb('uninstall', PKG); note(os.path.basename(apk) + ': ' + adb('install', '-g', apk).strip().split('\n')[-1])
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow')
    opens(); sh(f'am force-stop {PKG}'); time.sleep(1)
    # the hole quiet: this machine draws it with the processor
    open('panel.xml', 'w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"life\">STILL</string>{look}<int name=\"version\" value=\"3\" /></map>")
    adb('push', 'panel.xml', '/data/local/tmp/panel.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/panel.xml /data/data/{PKG}/shared_prefs/panel.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}/shared_prefs'); time.sleep(1)
    sh(f'cmd notification allow_listener {PKG}/{PKG}.phone.NoticeAccess'); opens(); home()
    # the island first, so that the strip of LR ends above it, as on the phone
    sh(f'settings put secure enabled_accessibility_services {FAKE}/.Pill; settings put secure accessibility_enabled 1'); time.sleep(4)
    clean(); sh(f'settings put secure enabled_accessibility_services {FAKE}/.Pill:{SERVICE}')
    ok(until(strip, 40) is not None, 'servicio conectado, con la franja puesta', f'sin franja: {state()}'); time.sleep(2)
    say('show'); a, b = order(); ok(0 <= a < b, 'la franja de LR está por encima de la isla, como en el teléfono', f'el orden de las ventanas no es el del teléfono: {a}, {b}')

def touch(what, tag):
    """A touch, a long one and a pull in the middle: what reaches the island, and whether the panel of LR opens instead."""
    got = {}
    for name, f in (('toque', tap), ('mantener', hold), ('bajar', pull)):
        clean(); f(MID); got[name] = (heard(), came()); shot(f'{tag}_{what}_{name}'); shut()
    note(f'  {tag}, {what}: {got}'); return got
def mine(g): return g['toque'] == (['touched'], False) and g['mantener'] == (['held'], False) and g['bajar'] == (['pulled'], False)
def sides(what):
    clean(); pull(LEFT); a = came() and panel(); shot(f'izquierda_{what}'); shut(); clean(); pull(RIGHT); b = came() and panel(); shot(f'derecha_{what}'); shut()
    ok(a and b, f'{what}: los dos costados siguen abriendo el panel de LR', f'{what}: izquierda {a}, derecha {b}')

adb('root'); time.sleep(4); adb('wait-for-device')
# plain Android keeps the swipe from the top for its own panel, except before the phone is set up
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure user_setup_complete 0')
note('isla falsa: ' + adb('install', '-r', '-g', FAKE_APK).strip().split('\n')[-1]); sh(f'am start -W -n {FAKE}/.Home'); time.sleep(2); home()

if len(sys.argv) > 4:
    ready(sys.argv[4]); say('play'); g = touch('con_musica', 'antes'); note(f'  zona táctil de la franja: {region()}')
    ok(not any(h for h, _ in g.values()) and g['bajar'][1], 'la versión anterior muestra el error: la isla no recibe nada y se abre el panel de LR', f'la prueba no ve el error de la versión anterior: {g}')
    say('stop')

ready(APK)
if until(lambda: any('island: gone' in l or 'strip whole' in l for l in lr()), 15) is None: note('  LR: ' + ' | '.join(lr()[-6:]))
note(f'  zona táctil sin isla: {region()}')
clean(); pull(MID); ok(panel(), 'sin nada que muestre una isla, el centro abre el panel de LR', 'sin isla, el centro no abre nada'); shot('sin_isla_centro'); shut(); sides('sin_isla')

say('play'); time.sleep(1); note(f'  zona táctil con música: {region()}'); note('  LR: ' + ' | '.join(lr()[-3:]))
ok(mine(touch('con_musica', 'ahora')), 'con música, el toque, el toque largo y el gesto hacia abajo llegan a la isla, y no se abre ningún panel', 'con música, algo no llega a la isla')
for x, name in ((MID - int(W * .13), 'punta izquierda'), (MID + int(W * .13), 'punta derecha')):
    clean(); tap(x); ok(heard() == ['touched'], f'la {name} de la isla responde', f'la {name} de la isla no responde: {heard()}')
sides('con_musica')
say('pause'); clean(); tap(MID); ok(heard() == ['touched'], 'en pausa la isla sigue respondiendo', f'en pausa no responde: {heard()}')

say('stop'); time.sleep(1); clean(); pull(MID); ok(panel() and not heard(), 'sin música el centro vuelve a ser de LR', f'sin música el centro no volvió: {heard()}, {panel()}'); shut()
say('focus'); time.sleep(1); clean(); tap(MID); ok(heard() == ['touched'], 'una notificación hecha para la isla también le deja el lugar', f'con la notificación de la isla no responde: {heard()}')
say('unfocus'); time.sleep(1)
clean(); tap(MID); a = heard(); tap(MID); b = heard()
ok(not a and b == ['touched'], 'una isla que nadie anunció: el primer toque se pierde y el segundo ya es de ella', f'una isla sin anunciar: {a}, {b}')
clean(); pull(LEFT); ok(panel(), 'y los costados siguen abriendo LR', 'los costados no abren'); shut()

# the page of the notifications
say('hide', 'chat', 'download', 'work'); clean(); pull(LEFT); time.sleep(2); shot('notificaciones'); l = [x for x in lr() if x.startswith('notices:')]; note('  ' + ' | '.join(l))
m = re.search(r'(\d+) in sight, (\d+) of the system', l[-1] if l else ''); ok(m and int(m.group(1)) >= 2 and int(m.group(2)) >= 2, 'el mensaje y la descarga quedan a la vista; lo que solo dice que funciona, aparte', f'la página no separa los avisos: {l}')
shut()

# the way in, on film and slower, to look at it
ready(APK, '<float name="speed" value="0.6" />'); say('hide')
rec = subprocess.Popen([ADB, 'shell', 'screenrecord --time-limit 7 --bit-rate 12000000 /sdcard/a.mp4']); time.sleep(2); sh(f'input swipe {RIGHT} 8 {RIGHT} {int(H * .3)} 160'); time.sleep(3); sh('input keyevent 4'); rec.wait(20); time.sleep(1)
adb('pull', '/sdcard/a.mp4', os.path.join(OUT, 'apertura.mp4')); shut()

ok(strip(), 'la franja sigue en su lugar', f'el servicio quedó mal: {state()}')
crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash, 'ningún error de la app', 'hubo errores: crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 4000'))
