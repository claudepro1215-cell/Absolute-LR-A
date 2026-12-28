#!/usr/bin/env python3
"""LR Launcher on a real Android 15, as it is on the phone of whoever tries it: first the trial of before, that no build can update, then the beta beside it, its
next version over it, LR Optimizer with its LR Settings, a copy in a file, and at last the final app over the final one of before. Everything is touched on the
screen, and what opened is asked to Android.

usage: integracion.py OUTDIR, and in the folder apk/: huerfana conflicto beta-antes beta final-antes final center gaming-prueba gaming optimizer-prueba optimizer-final (.apk)
"""
import atexit, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from urllib.parse import quote_plus

OUT = sys.argv[1]
APK = lambda name: f'apk/{name}.apk'
OLD, BETA, FINAL, OPT = 'dev.absolutelr.launcher.prueba', 'dev.absolutelr.launcher.beta', 'dev.absolutelr.launcher', 'dev.absolutelr.optimizer.prueba'
PKG = BETA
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
    if not cond:
        bads.append(f'{what} {more}'.strip()); shot('mal'); open(os.path.join(OUT, f'{n[0]:02d}_mal.txt'), 'w').write(adb('logcat', '-d', '-t', '1500', '-v', 'time'))
    note(f'{"bien: " if cond else "PROBLEMA: "}{what}' + (f' [{more}]' if more else '')); return bool(cond)
def shot(name): n[0] += 1; open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(subprocess.run([ADB, 'exec-out', 'screencap', '-p'], capture_output=True).stdout)


@atexit.register
def end():
    log = adb('logcat', '-d', '-b', 'crash', '-v', 'brief')
    for p in (OLD, BETA, FINAL, 'dev.absolutelr.optimizer'):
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
def ids(): return {e.get('resource-id') for e in nodes() if e.get('resource-id')}
def find(label, exact=True): return next((e for e in nodes() if (said(e) == label if exact else label in said(e))), None)
def mid(e): a, b, c, d = map(int, re.findall(r'-?\d+', e['bounds'])); return (a + c) // 2, (b + d) // 2
def tap(e, wait=2.5): x, y = mid(e); sh(f'input tap {x} {y}'); time.sleep(wait)
def hold(e, wait=2.0): x, y = mid(e); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(wait)
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return m.group(1) if m else ''
def home():
    sh('input keyevent 3'); time.sleep(2.5)
    # when a package changes, this Android sometimes forgets which one is the home and asks again. A person answers it once
    if front() == 'android':
        note('  Android volvió a preguntar cuál es el Inicio')
        for label in ('LR Launcher beta' if PKG == BETA else 'LR Launcher', 'Always'):
            e = find(label); e and tap(e, 1.5)
        time.sleep(1.5)
def until(f, sec=20):
    t = time.time()
    while time.time() - t < sec:
        if f(): return True
        time.sleep(0.6)
    return False
def put(name): return adb('install', '-r', '-g', APK(name), timeout=240)
def install(name, what): r = put(name); return ok('Success' in r, f'instalar {what}', '' if 'Success' in r else r.strip()[-160:])
def has(pkg): return f'package:{pkg}' in sh('pm list packages').split()
def version(pkg): m = re.search(r'versionCode=(\d+)', sh(f'dumpsys package {pkg}')); return int(m.group(1)) if m else 0
def layout(): m = re.search(r'name="layout_v2">([^<]*)<', sh(f'cat /data/data/{PKG}/shared_prefs/lr_launcher.xml')); return m.group(1).replace('&#10;', '\n').strip() if m else ''
def be_home():
    sh(f'cmd role add-role-holder --user 0 android.app.role.HOME {PKG}; cmd package set-home-activity {PKG}/dev.absolutelr.launcher.LauncherActivity'); time.sleep(2); home()
key = lambda p: sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}').splitlines()[-1] + '#0'
def pin(keys):
    """The favourites of a person, in the file of the app."""
    uid = sh(f'stat -c %u /data/data/{PKG}'); xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"layout_v2\">" + '&#10;'.join('A|' + quote_plus(k) for k in keys) + '</string>\n</map>\n'
    open(os.path.join(OUT, 'lr_launcher.xml'), 'w').write(xml); sh(f'am force-stop {PKG}'); adb('push', os.path.join(OUT, 'lr_launcher.xml'), '/data/local/tmp/l.xml')
    # and the hole drawn once: moving, without a graphics card, it takes the whole processor of this machine, and the question of Android before uninstalling did not get to answer
    open(os.path.join(OUT, 'ajustes.xml'), 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"settings_v2\">v=3&#10;holePower=STILL</string>\n</map>\n"); adb('push', os.path.join(OUT, 'ajustes.xml'), '/data/local/tmp/s.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/s.xml /data/data/{PKG}/shared_prefs/lr_launcher_settings.xml')
    P = f'/data/data/{PKG}/shared_prefs/lr_launcher.xml'; sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/l.xml {P}; chown -R {uid}:{uid} /data/data/{PKG}/shared_prefs; chmod 660 /data/data/{PKG}/shared_prefs/*; restorecon -R /data/data/{PKG}/shared_prefs'); home(); time.sleep(6)
def menu():
    """The one of the start: holding down where there is nothing."""
    home()
    for x, y in ((300, 200), (300, 100), (300, 1180), (300, 1240), (200, 1100)):
        sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1.8)
        if find('Personalizar'): return True
        sh('input keyevent 4'); time.sleep(1)
    return ok(False, 'abrir el menú del Inicio')
def opens(label, pkg, what, exact=True):
    home(); e = find(label, exact)
    if not ok(e is not None, f'está: {label}'): return
    tap(e, 1); ok(until(lambda: front() == pkg), what, front()); time.sleep(5); shot('abre_' + pkg.split('.')[-1])


adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; svc power stayon true; input keyevent 82')
clock = key('com.google.android.deskclock')

note('== El conflicto de la captura')
install('huerfana', 'la 2.2.0 de prueba, firmada con una clave que no se guardó'); r = put('conflicto'); m = re.search(r'INSTALL_\w+', r)
ok('Success' not in r and m is not None and m.group() == 'INSTALL_FAILED_UPDATE_INCOMPATIBLE', 'la 2.3.0 b14 no se instala: mismo nombre y otra firma', r.strip()[-200:])

note('== La beta, al lado; y su próxima versión, encima')
install('beta-antes', 'la beta, sin desinstalar nada'); ok(has(OLD) and has(BETA), 'conviven'); be_home(); time.sleep(8); home(); ok(front() == PKG, 'es el inicio', front()); shot('beta'); pin([clock, key('com.android.chrome')]); had = layout(); v = version(PKG)
install('beta', 'la beta siguiente encima, sin desinstalar'); ok(version(PKG) > v, 'Android la toma como una actualización', f'{v} → {version(PKG)}'); be_home(); time.sleep(8); home(); ok(layout() == had and front() == PKG, 'y los favoritos siguen', repr(layout())); shot('beta_actualizada')
if menu():
    shot('menu'); w = all_said(); ok('LR Settings' not in w, 'sin LR Optimizer, no hay un LR Settings que no abra nada'); e = find('Quitar LR Launcher prueba')
    if ok(e is not None, 'ofrece quitar la versión anterior', ' | '.join(w)[:300]):
        tap(e, 2.5); shot('android_pregunta'); e = find('OK') or find('Uninstall'); ok(has(OLD) and e is not None, 'Android pregunta antes'); e and tap(e, 1); ok(until(lambda: not has(OLD), 30), 'y la quita'); time.sleep(3)
    if menu(): ok(not any('Quitar LR' in x for x in all_said()), 'quitada, ya no lo ofrece'); sh('input keyevent 4'); time.sleep(1)

note('== LR Optimizer y LR Settings desde el Inicio')
home(); w = all_said(); ok('LR Optimizer, no instalada' in w, 'la tarjeta dice que falta', ' | '.join(w)[:300]); e = find('LR Optimizer, no instalada'); e and tap(e, 1.5); ok(front() == PKG, 'tocarla explica, y no rompe nada', front()); sh('input keyevent 4'); time.sleep(1)
install('gaming-prueba', 'LR Gaming, la de prueba'); install('optimizer-prueba', 'LR Optimizer'); time.sleep(5); home(); w = all_said(); shot('con_optimizer'); ok(w.count('Abrir LR Optimizer') == 1 and 'Abrir LR Gaming' in w, 'las dos tarjetas, una vez cada una', ' | '.join(w)[:300])
opens('Abrir LR Optimizer', OPT, 'la tarjeta abre LR Optimizer'); ok('inicio' in ids(), 'en su inicio')
GAM = 'dev.absolutelr.gaming.prueba'
opens('Abrir LR Gaming', GAM, 'sin la definitiva, la tarjeta de LR Gaming abre la de prueba')
for name, title in (('Exceptions', 'Memory Exceptions'), ('Monitor', 'Monitor')):
    home(); e = find('Abrir LR Gaming'); e and hold(e); name == 'Exceptions' and shot('mantener_la_tarjeta_de_gaming'); e = find(name)
    if ok(e is not None, f'mantener la tarjeta de LR Gaming muestra «{name}»'): tap(e, 1); ok(until(lambda: front() == GAM and title in ' | '.join(all_said()), 25), f'y abre {name}', front()); shot('gaming_' + name.lower())
for name, page in (('LR Settings', 'settings'), ('RAM', 'ram'), ('Diagnóstico', 'diagnosis'), ('Optimización', 'optimize')):
    home(); e = find('Abrir LR Optimizer'); e and hold(e); page == 'settings' and shot('mantener_la_tarjeta'); e = find(name)
    if ok(e is not None, f'mantener la tarjeta muestra «{name}»'): tap(e, 1); ok(until(lambda: front() == OPT and f'pagina.{page}' in ids(), 25), f'y abre {name}', front()); page == 'settings' and shot('lr_settings_desde_la_tarjeta')
if menu():
    shot('menu_con_lr_settings'); e = find('LR Settings')
    if ok(e is not None, 'LR Settings está en el menú del Inicio'): tap(e, 1); ok(until(lambda: front() == OPT and 'pagina.settings' in ids(), 25), 'y abre la página, adentro de LR Optimizer', front())
    home(); ok(front() == PKG, 'el botón de Inicio vuelve')

note('== Una copia en un archivo, para otra instalación')
def copies():
    if not menu(): return False
    tap(find('Personalizar'), 3)
    for _ in range(9):
        e = find('Copias')
        if e: tap(e, 1.5); return True
        y = mid(find('Inicio') or find('Movimiento') or find('Gestos') or find('Reloj'))[1]; sh(f'input swipe 520 {y} 120 {y} 300'); time.sleep(1)
    return ok(False, 'encontrar Copias')
had = layout(); sh('rm -f /sdcard/Download/LR-Launcher-copia*')
def press(label, wait=3):
    for _ in range(3):
        e = find(label)
        if e: tap(e, wait); return True
        sh('input swipe 300 1200 300 800 300'); time.sleep(1)
    return ok(False, f'encontrar «{label}»')
if copies():
    shot('copias'); press('Guardar todo en un archivo'); shot('donde_guardar'); e = find('SAVE') or find('Save'); ok(e is not None, 'Android pregunta dónde'); e and tap(e, 3); f = sh('cat /sdcard/Download/LR-Launcher-copia.txt'); ok(f.startswith('LR Launcher · copia 1'), 'el archivo está en Descargas', f[:120]); home()
    sh(f'pm clear {PKG}'); time.sleep(2); be_home(); time.sleep(8); home(); ok(layout() == '', 'como una instalación nueva, vacía', repr(layout()))
    if copies():
        press('Traer todo de un archivo', 4); e = find('LR-Launcher-copia.txt', False)
        if e is None: # it opens on what was used last
            e = find('Show roots'); e and tap(e, 2); e = next((x for x in nodes() if said(x) == 'Downloads'), None); e and tap(e, 3); e = find('LR-Launcher-copia.txt', False)
        shot('cual_traer')
        e = next((x for x in nodes() if x.get('text') == 'LR-Launcher-copia.txt'), None) # and not the button to look at it, that also has its name
        if ok(e is not None, 'se elige el archivo'): tap(e, 4); ok(until(lambda: layout() == had, 10), 'vuelve todo como estaba', f'{had!r} → {layout()!r}'); shot('traida'); press('Volver a como estaba antes de traerlo'); ok(until(lambda: layout() == '', 10), 'y se puede deshacer', repr(layout()))
    home(); shot('despues_de_la_copia')

note('== La definitiva: de la 2.2.0, con LR Center fijada, a esta')
PKG = FINAL; adb('uninstall', OPT)
install('final-antes', 'la 2.2.0 definitiva'); install('center', 'LR Center'); be_home(); time.sleep(8); pin([clock, key('dev.absolutelr.center')]); w = all_said(); shot('definitiva_antes'); ok(sum('LR Center' in x for x in w) >= 2, 'LR Center en su tarjeta y fijada', ' | '.join(w)[:300])
install('final', 'esta, encima'); be_home(); time.sleep(8); home(); w = all_said(); ok('LR Center' in ' '.join(w) and 'LR Optimizer, no instalada' in w, 'la fijada espera hasta que haya con qué reemplazarla', ' | '.join(w)[:300])
pins = lambda l, what: sum(what in x for x in l.splitlines())
install('optimizer-prueba', 'LR Optimizer de prueba'); time.sleep(5); home(); l = layout(); ok(pins(l, 'absolutelr.optimizer.prueba') == 1 and 'center' not in l and 'deskclock' in l, 'el lugar fijado pasó a LR Optimizer, una vez', repr(l))
install('optimizer-final', 'LR Optimizer definitiva'); time.sleep(5); home(); w = all_said(); shot('con_las_dos'); ok(w.count('Abrir LR Optimizer') == 1, 'con las dos instaladas, una sola tarjeta'); l = layout(); ok(pins(l, 'absolutelr.optimizer%2F') == 1 and 'prueba' not in l and 'deskclock' in l, 'el lugar fijado pasó a la definitiva', repr(l)); opens('Abrir LR Optimizer', 'dev.absolutelr.optimizer', 'y abre la definitiva')
adb('uninstall', 'dev.absolutelr.optimizer'); adb('uninstall', OPT); time.sleep(4); home(); w = all_said(); ok('LR Optimizer, no instalada' in w and front() == PKG, 'sin LR Optimizer el Inicio sigue en pie')
install('gaming', 'LR Gaming definitiva'); time.sleep(5); home(); w = all_said(); ok(w.count('Abrir LR Gaming') == 1, 'con las dos LR Gaming, una sola tarjeta', ' | '.join(w)[:300]); opens('Abrir LR Gaming', 'dev.absolutelr.gaming', 'y abre la definitiva'); adb('uninstall', GAM); time.sleep(3)
sh('pm disable-user --user 0 dev.absolutelr.gaming'); time.sleep(3); home(); ok('LR Gaming, desactivada' in all_said(), 'LR Gaming desactivada se dice'); sh('pm enable dev.absolutelr.gaming'); time.sleep(3); opens('Abrir LR Gaming', 'dev.absolutelr.gaming', 'y al volver, abre')
