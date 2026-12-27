#!/usr/bin/env python3
"""LR Optimizer in the place of LR Center, on a real Android 15. First the Launcher of before, with LR Center pinned as a person would have it; then this one
installed over it, with LR Gaming and LR Optimizer. Everything is touched on the screen, and what opened is asked to Android.

usage: integracion.py BEFORE.apk NOW.apk CENTER.apk GAMING.apk OPTIMIZER-TRIAL.apk OPTIMIZER-FINAL.apk OUTDIR
"""
import atexit, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from urllib.parse import quote_plus

BEFORE, NOW, CENTER, GAMING, TRIAL, FINAL, OUT = sys.argv[1:8]
PKG = 'dev.absolutelr.launcher.prueba'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
notes, bads, n = [], [], [0]


def adb(*a, timeout=90):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: note(f'sin respuesta: {a}'); return ''
    return (r.stdout + r.stderr).decode('utf-8', 'replace')
def sh(c, timeout=90): return adb('shell', c, timeout=timeout).strip()
def note(s): notes.append(s); print(s, flush=True)
def ok(cond, what, more=''):
    if not cond: bads.append(f'{what} {more}'.strip()); shot('mal')
    note(f'{"bien: " if cond else "PROBLEMA: "}{what}' + (f' [{more}]' if more else '')); return bool(cond)
def shot(name): n[0] += 1; open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(subprocess.run([ADB, 'exec-out', 'screencap', '-p'], capture_output=True).stdout)


@atexit.register
def end():
    log = adb('logcat', '-d', '-b', 'crash', '-v', 'brief')
    for p in (PKG, 'dev.absolutelr.optimizer'):
        i = log.find(f'Process: {p}')
        if i >= 0: bads.append(f'{p} se cerró'); open(os.path.join(OUT, 'cierre.txt'), 'w').write(log[max(0, i - 300):][:8000])
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(bads)} problemas\n' + '\n'.join(bads))


def nodes():
    for _ in range(4):
        x = sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml', 40)
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.5)
    return []
def said(e): return e.get('content-desc', '') or e.get('text', '')
def all_said(): return [said(e) for e in nodes() if said(e)]
def find(label, exact=True): return next((e for e in nodes() if (said(e) == label if exact else label in said(e))), None)
def tap(e, wait=2.5): a, b, c, d = map(int, re.findall(r'-?\d+', e['bounds'])); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); time.sleep(wait)
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return m.group(1) if m else ''
def home():
    sh('input keyevent 3'); time.sleep(2.5)
    # when a package changes, this Android sometimes forgets which one is the home and asks again. A person answers it once
    if front() == 'android':
        note('  Android volvió a preguntar cuál es el Inicio')
        for label in ('LR Launcher prueba', 'Always'):
            e = find(label); e and tap(e, 1.5)
        time.sleep(1.5)
def until(f, sec=20):
    t = time.time()
    while time.time() - t < sec:
        if f(): return True
        time.sleep(0.6)
    return False
def install(apk, what): r = adb('install', '-r', '-g', apk, timeout=240); return ok('Success' in r, f'instalar {what}', '' if 'Success' in r else r.strip()[-160:])
def layout(): m = re.search(r'name="layout_v2">([^<]*)<', sh(f'cat /data/data/{PKG}/shared_prefs/lr_launcher.xml')); return m.group(1).replace('&#10;', '\n').strip() if m else ''
def be_home():
    sh(f'cmd role add-role-holder --user 0 android.app.role.HOME {PKG}; cmd package set-home-activity {PKG}/dev.absolutelr.launcher.MainActivity'); time.sleep(2); home()


adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; svc power stayon true; input keyevent 82')

note('== Como estaba: el Launcher de antes, con LR Center fijada')
install(BEFORE, 'el Launcher anterior'); install(CENTER, 'LR Center'); install(GAMING, 'LR Gaming')
be_home(); time.sleep(8); home(); ok(front() == PKG, 'es el inicio', front()); shot('antes')
key = lambda p: sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}').splitlines()[-1] + '#0'
center, clock = key('dev.absolutelr.center'), key('com.google.android.deskclock')
uid = sh(f'stat -c %u /data/data/{PKG}'); xml = f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"layout_v2\">" + '&#10;'.join('A|' + quote_plus(k) for k in (clock, center)) + '</string>\n</map>\n'
open(os.path.join(OUT, 'lr_launcher.xml'), 'w').write(xml); sh(f'am force-stop {PKG}'); adb('push', os.path.join(OUT, 'lr_launcher.xml'), '/data/local/tmp/l.xml')
P = f'/data/data/{PKG}/shared_prefs/lr_launcher.xml'; sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/l.xml {P}; chown -R {uid}:{uid} /data/data/{PKG}/shared_prefs; chmod 660 {P}; restorecon -R /data/data/{PKG}/shared_prefs')
home(); time.sleep(6); w = all_said(); shot('antes_con_center_fijada'); ok(sum('LR Center' in x for x in w) >= 2, 'LR Center está en su tarjeta y fijada en favoritos', ' | '.join(w)[:300]); note(f'  guardado: {layout()!r}')

note('== El Launcher nuevo, encima. LR Optimizer todavía no está')
install(NOW, 'el Launcher nuevo'); be_home(); time.sleep(8); home(); w = all_said(); shot('nuevo_sin_optimizer')
ok(any('LR Optimizer, no instalada' == x for x in w), 'la tarjeta es de LR Optimizer, y dice que falta', ' | '.join(w)[:300]); ok(any(x == 'Abrir LR Gaming' for x in w), 'la de LR Gaming sigue')
ok('LR Center' in ' '.join(w), 'la fijada sigue siendo LR Center hasta que haya con qué reemplazarla'); e = find('LR Optimizer, no instalada'); e and tap(e, 1.5); shot('explica_que_falta'); ok(front() == PKG, 'tocarla explica, y no rompe nada', front()); sh('input keyevent 4'); time.sleep(1)

note('== LR Optimizer de prueba')
install(TRIAL, 'LR Optimizer de prueba'); time.sleep(5); home(); w = all_said(); shot('con_optimizer')
ok(sum(x == 'Abrir LR Optimizer' for x in w) == 1, 'una sola tarjeta de LR Optimizer', ' | '.join(w)[:300]); ok(not any('LR Center' in x for x in w), 'LR Center ya no está en el Inicio')
l = layout(); pins = lambda l, what: sum(what in x for x in l.splitlines()); ok(pins(l, 'absolutelr.optimizer.prueba') == 1 and 'center' not in l and 'deskclock' in l, 'el lugar fijado pasó a LR Optimizer, una vez, y lo demás quedó', repr(l)); ok(l.index('deskclock') < l.index('optimizer') if 'optimizer' in l and 'deskclock' in l else False, 'en el mismo orden')
def opens(label, pkg, what, exact=True):
    home(); e = find(label, exact)
    if not ok(e is not None, f'está: {label}'): return
    tap(e, 1); ok(until(lambda: front() == pkg), what, front()); time.sleep(5); shot('abre_' + pkg.split('.')[-1])
opens('Abrir LR Optimizer', 'dev.absolutelr.optimizer.prueba', 'la tarjeta abre LR Optimizer'); w = all_said(); ok(any('RAM' in x for x in w), 'y es la app de verdad', ' | '.join(w)[:200])
opens('Abrir LR Gaming', 'dev.absolutelr.gaming', 'la tarjeta de LR Gaming abre LR Gaming')
home(); e = next((e for e in nodes() if said(e) == 'LR Optimizer prueba'), None)
if ok(e is not None, 'el favorito dice LR Optimizer'): tap(e, 1); ok(until(lambda: front() == 'dev.absolutelr.optimizer.prueba'), 'y también la abre', front())
home(); ok(front() == PKG, 'y se vuelve al Inicio')

note('== La definitiva al lado de la de prueba')
install(FINAL, 'LR Optimizer definitiva'); time.sleep(5); home(); w = all_said(); shot('con_las_dos'); ok(sum(x == 'Abrir LR Optimizer' for x in w) == 1, 'sigue habiendo una sola tarjeta'); l = layout(); ok(pins(l, 'absolutelr.optimizer%2F') == 1 and 'prueba' not in l and 'deskclock' in l, 'el lugar fijado pasó de la de prueba a la definitiva', repr(l)); opens('Abrir LR Optimizer', 'dev.absolutelr.optimizer', 'y abre la definitiva')
note('== Quitar y volver')
adb('uninstall', 'dev.absolutelr.optimizer'); adb('uninstall', 'dev.absolutelr.optimizer.prueba'); time.sleep(4); home(); w = all_said(); shot('sin_ninguna'); ok(any('LR Optimizer, no instalada' == x for x in w) and front() == PKG, 'sin LR Optimizer el Inicio sigue en pie')
sh('pm disable-user --user 0 dev.absolutelr.gaming'); time.sleep(3); home(); ok(any('LR Gaming, desactivada' == x for x in all_said()), 'LR Gaming desactivada se dice'); sh('pm enable dev.absolutelr.gaming'); time.sleep(3); opens('Abrir LR Gaming', 'dev.absolutelr.gaming', 'y al volver, abre')
