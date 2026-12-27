#!/usr/bin/env python3
"""LR Optimizer and LR Settings in the panel of LR System, on a booted emulator. First the version before, with its buttons in an order of the person; then this
one over it, with the real LR Optimizer beside it. The panel is opened with the finger, its buttons are touched, and what opened is asked to Android.

usage: ecosistema.py LR-SYSTEM.apk OUTDIR OLDER.apk LR-OPTIMIZER.apk
"""
from lr import *

OLDER, OPTIMIZER = sys.argv[3:5]
OPT = 'dev.absolutelr.optimizer.prueba'

def nodes():
    for _ in range(3):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=40)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(.6)
    return []
def box(e): return list(map(int, re.findall(r'-?\d+', e['bounds'])))
def tap(b, wait=1.0): sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}'); time.sleep(wait)
W, H = tuple(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return m.group(1) if m else ''
def install(apk, what): r = adb('install', '-r', '-g', apk, timeout=240); return ok('Success' in r, f'instalar {what}', f'no se instaló {what}: {r.strip()[-160:]}')
def drawn():
    """The panel as the app shows it, that uiautomator can read: the name and the place of each button."""
    sh(f'am start -W -n {PKG}/.MainActivity --activity-clear-task'); time.sleep(4)
    for e in nodes():
        if 'Ver el panel' in e.get('text', '') + e.get('content-desc', ''): tap(box(e), 4); break
    d = {e['content-desc']: box(e) for e in nodes() if e.get('content-desc')}
    sh('input keyevent 4'); time.sleep(1.5); return d
def tiles(d): return [k for k in sorted(d, key=lambda k: (d[k][1], d[k][0])) if k in ('Bluetooth', 'Linterna', 'NFC', 'LR Gaming', 'LR Center', 'LR Optimizer', 'LR Settings', 'Bloquear')]
def saved(): return (re.search(r'name="tiles">([^<]*)<', sh(f'cat /data/data/{PKG}/shared_prefs/panel.xml')) or ['', ''])[1]
def press(name, where):
    """With the finger, from the top, over the start of the phone. Plain Android keeps that swipe for its own panel, except before the phone is set up."""
    home(); sh('settings put secure user_setup_complete 0'); time.sleep(.8)
    sh(f'logcat -c; input swipe {int(W * .8)} 6 {int(W * .8)} {int(H * .55)} 220'); time.sleep(3); sh('settings put secure user_setup_complete 1'); time.sleep(1); shot('panel_' + name)
    tap(where, .2); return until(lambda: front() == OPT, 20) is not None

adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure immersive_mode_confirmations confirmed; svc power stayon true')
adb('uninstall', PKG); install(OLDER, 'la versión anterior'); sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow'); opens(); sh(f'am force-stop {PKG}'); time.sleep(1)
open('panel.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"tiles\">nfc,torch,center,bluetooth,lock</string><string name=\"life\">STILL</string><int name=\"version\" value=\"3\" /></map>")
adb('push', 'panel.xml', '/data/local/tmp/panel.xml')
sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/panel.xml /data/data/{PKG}/shared_prefs/panel.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}/shared_prefs')
was = tiles(drawn()); note(f'  antes: {was}')
install(APK, 'esta encima, sin desinstalar'); now = tiles(drawn()); ok(now == was and 'LR Optimizer' not in now, f'sin LR Optimizer instalada no hay botón que no haga nada, y lo demás quedó en su orden ({now})', f'botones: {now}, antes {was}')
install(OPTIMIZER, 'LR Optimizer'); time.sleep(2); d = drawn(); now = tiles(d); note(f'  ahora: {now}')
ok([k for k in now if not k.startswith('LR ')] == was and now.count('LR Optimizer') == 1 and now.count('LR Settings') == 1, 'los dos botones aparecen solos, y los demás siguen en su orden', f'botones: {now}')
ok(now.index('LR Settings') == now.index('LR Optimizer') + 1 < now.index('Bluetooth') if 'LR Settings' in now and 'LR Optimizer' in now else False, 'están donde estaba LR Center', f'en otro lugar: {now}')
give(); ok(until(healthy, 40) is not None, 'el panel está conectado', f'sin servicio: {state()}')
if 'LR Optimizer' in d and 'LR Settings' in d:
    ok(press('lr_optimizer', d['LR Optimizer']), 'LR Optimizer se abre desde el panel', f'no se abrió: {front()}'); time.sleep(4); shot('abre_lr_optimizer'); ids = [e.get('resource-id') for e in nodes()]; ok('inicio' in ids and 'pagina.settings' not in ids, 'en su inicio', str([i for i in ids if i][:8]))
    ok(press('lr_settings', d['LR Settings']), 'LR Settings se abre desde el panel', f'no se abrió: {front()}'); time.sleep(4); shot('abre_lr_settings'); ids = [e.get('resource-id') for e in nodes()]; ok('pagina.settings' in ids, 'directo en su página, adentro de LR Optimizer', str([i for i in ids if i][:8]))
take(); time.sleep(2); adb('uninstall', OPT); time.sleep(2); now = tiles(drawn()); ok(now == was, 'si LR Optimizer se desinstala, sus botones se van y vuelven con ella', f'botones: {now}')
crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash and OPT not in crash, 'ningún error', 'hubo errores: crash.txt')
