#!/usr/bin/env python3
"""Uses LR Launcher on a booted emulator, and does the same with the version before to compare.

It checks the search with fast typing (the text and the order, letter by letter), the explanation that has to leave when an app is
added, and how much work each frame gives to the main thread when the box opens and when home comes back.
The emulator has no GPU: the milliseconds only serve to compare one version with the other, not to know how it goes on a phone.

usage: launcher.py NEW.apk OUTDIR [OLD.apk]
"""
import os, re, statistics, subprocess, sys, time
import xml.etree.ElementTree as ET

NEW, OUT, OLD = sys.argv[1], sys.argv[2], (sys.argv[3] if len(sys.argv) > 3 else '')
PKG = 'dev.absolutelr.launcher'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
notes, bads = [], []


def adb(*a, timeout=60):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: note(f'sin respuesta: {a}'); return ''
    return (r.stdout + r.stderr).decode('utf-8', 'replace')


def sh(c, timeout=60): return adb('shell', c, timeout=timeout)
def note(s):
    notes.append(s); print(s, flush=True)
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(bads)} problemas\n' + '\n'.join(bads))
def ok(cond, what):
    if not cond: bads.append(f'{who}: {what}')
    note(f'  {"bien" if cond else "MAL "} {what}'); return cond
def shot(name): open(os.path.join(OUT, f'{who}_{name}.png'), 'wb').write(subprocess.run([ADB, 'exec-out', 'screencap', '-p'], capture_output=True).stdout)


def nodes():
    for _ in range(4):
        x = sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml', 40)
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.5)
    return []


def said(e): return e.get('text', '') + '|' + e.get('content-desc', '')
def middle(e): a, b, c, d = map(int, re.findall(r'-?\d+', e['bounds'])); return (a + c) // 2, (b + d) // 2
def find(label, ns=None): return next((e for e in (nodes() if ns is None else ns) if label.lower() in said(e).lower()), None)
def tap(label, wait=1.2):
    e = find(label)
    if e is None: ok(False, f'no aparece «{label}»'); return False
    sh('input tap %d %d' % middle(e)); time.sleep(wait); return True
def written():
    e = next((e for e in nodes() if e.get('class') == 'android.widget.EditText'), None)
    return None if e is None else e.get('text', '')
def keys(*k): sh('input keyevent ' + ' '.join(k))


W, H = 1080, 2400
def open_box(wait=1.5): sh(f'input swipe {W // 2} {int(H * .84)} {W // 2} {int(H * .22)} 220'); time.sleep(wait)
def home(wait=1.2): sh('am start -a android.intent.action.MAIN -c android.intent.category.HOME'); time.sleep(wait)


def install(apk):
    adb('uninstall', PKG)
    note('  ' + adb('install', '-r', apk, timeout=120).strip().splitlines()[-1])
    sh(f'cmd package set-home-activity {PKG}/.LauncherActivity'); sh(f'cmd package compile -m speed-profile -f {PKG}', 120)
    sh(f'cmd role add-role-holder --user 0 android.app.role.HOME {PKG}')
    home(6)
    if not ok(PKG in sh('dumpsys activity activities | grep -m1 topResumedActivity'), 'es el inicio del teléfono'): raise SystemExit(shot('no_es_el_inicio'))


def open_search():
    home(1); open_box(1.5)
    return tap('Buscar', 1.5)


# ------------------------------------------------------------------ what was asked: long words, deleting, correcting in the middle
WORDS = ['electroencefalografista', 'mercadopagoysupermercado', 'desoxirribonucleico', 'calculadoracientifica', 'otorrinolaringologo']


def typing():
    good = total = 0
    for w in WORDS:
        if not open_search(): return
        steps = []
        sh(f'input text {w}'); steps.append((w, 'escribir rápido'))
        got = written()
        want = w; results = [(got, want, 'escribir rápido')]
        keys(*['KEYCODE_DEL'] * 6); want = want[:-6]; results.append((written(), want, 'borrar seis'))
        keys(*['KEYCODE_DPAD_LEFT'] * 5); keys('KEYCODE_DEL', 'KEYCODE_DEL'); sh('input text xyzw')
        i = len(want) - 5; want = want[:i - 2] + 'xyzw' + want[i:]; i += 2; results.append((written(), want, 'corregir en el medio'))
        sh('input text qwerty'); want = want[:i] + 'qwerty' + want[i:]; results.append((written(), want, 'seguir en el mismo lugar'))
        keys('KEYCODE_MOVE_END'); sh(f'input text {w[:8]}'); want += w[:8]; results.append((written(), want, 'volver a escribir al final'))
        for got, wanted, what in results:
            total += 1; good += got == wanted
            if got != wanted: note(f'  MAL  {what}: quedó «{got}», se escribió «{wanted}»')
    ok(good == total, f'búsqueda: {good} de {total} textos quedaron exactamente como se escribieron')
    if not open_search(): return
    sh('input text settings'); time.sleep(1); shot('busqueda')
    ok(find('Settings') is not None, 'la búsqueda muestra el resultado')
    keys('KEYCODE_ENTER'); time.sleep(3)
    ok('settings' in sh('dumpsys activity activities | grep -m1 topResumedActivity').lower(), 'Ir abre lo que se escribió')


def screen_keyboard():
    """Touches on the keyboard of the phone: the other way in, the one of a finger."""
    if not open_search(): return
    d = sh('dumpsys window InputMethod')
    m = re.search(r'touchable region=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)', d)
    if not m: note('  el teclado en pantalla no está: no se prueba con toques'); return
    top = int(m.group(2)); dp = int(re.search(r'(\d+)\s*$', sh('wm density').strip()).group(1)) / 160
    y = top + int(dp * 75)
    word = 'tipotetipoterritorioyerropropiopoeta'.replace('a', '').replace('s', '').replace('d', '')
    word = ''.join(c for c in word if c in 'qwertyuiop')[:24]
    t = time.time()
    sh('; '.join('input tap %d %d' % ((('qwertyuiop'.index(c) + .5) * W / 10), y) for c in word), 90)
    each = (time.time() - t) / len(word)
    got = written(); shot('teclado')
    ok(got == word, f'con toques en el teclado, {each * 1000:.0f} ms por letra: «{got}»')


def hold_delete():
    """The finger stays on the delete key of the keyboard on the screen: everything has to go, not one letter."""
    if not open_search(): return
    d = sh('dumpsys window InputMethod')
    m = re.search(r'touchable region=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)', d)
    if not m: note('  el teclado en pantalla no está: no se prueba el borrado mantenido'); return
    top = int(m.group(2)); dp = int(re.search(r'(\d+)\s*$', sh('wm density').strip()).group(1)) / 160
    word = 'tipotetipoterritorio'
    def type_it(): sh('; '.join('input tap %d %d' % (('qwertyuiop'.index(c) + .5) * W / 10, top + int(dp * 75)) for c in word), 90)
    type_it(); full = written()
    x, y = int(W * .92), top + int(dp * 183) # third row, at the end
    sh(f'input tap {x} {y}'); one = written(); shot('borrar_una')
    if not ok(one == full[:-1], f'un toque en borrar quita una letra: «{full}» → «{one}»'): return
    sh(f'input swipe {x} {y} {x} {y} 4000', 30); time.sleep(.5); left = written(); shot('borrar_todo')
    ok(left in ('', 'Buscar apps'), f'manteniendo borrar cuatro segundos se va todo: quedó «{left}»')
    # and once more with presses that do not say where they come from, as some keyboards send them
    type_it(); full = written(); keys(*['KEYCODE_DEL'] * 5); got = written()
    ok(got == full[:-5], f'cinco borrados sueltos en medio de una palabra: «{full}» → «{got}»')


# ------------------------------------------------------------------ the explanation
HINT = 'Mantené presionada una app'


def openings():
    def seen(): ns = nodes(); return find('Aplicaciones', ns) is not None, ns
    n = 0
    for i in range(6):
        sh(f'am force-stop {PKG}'); home(2.5); open_box(1.2); o, ns = seen(); n += o
        if not o: shot(f'no_abrio_{i}'); note('  no abrió: ' + ' / '.join(said(e) for e in ns if said(e) != '|')[:200])
    ok(n == 6, f'recién iniciado, el primer deslizamiento abre la caja: {n} de 6')
    n = 0
    for i in range(6): home(1); open_box(1.0); n += seen()[0]
    ok(n == 6, f'después, abre siempre: {n} de 6')
    n = 0
    for i in range(6): # a short way, slowly, and the finger stops before letting go: a third is enough
        home(1); sh(f'input motionevent DOWN {W // 2} {int(H * .80)}; ' + '; '.join(f'input motionevent MOVE {W // 2} {int(H * (.80 - .03 * k))}' for k in range(1, 11)) + f'; sleep 0.3; input motionevent UP {W // 2} {int(H * .50)}'); time.sleep(1); n += seen()[0]
    note(f'  con un recorrido corto y sin impulso: {n} de 6')


def quiet():
    log = sh('logcat -d -b crash,main,system | grep -E "ANR in dev.absolutelr|Process: dev.absolutelr|at dev.absolutelr" | head -20')
    ok('dev.absolutelr' not in log, 'sin cierres ni bloqueos' + ('' if not log.strip() else '\n' + log))


added = []


def restarted():
    """The whole phone off and on again."""
    if not added: note('  sin app agregada: no se prueba el reinicio'); return
    quiet() # turning it off takes the record with it
    adb('reboot'); end = time.time() + 240
    time.sleep(15)
    while time.time() < end and sh('getprop sys.boot_completed', 10).strip() != '1': time.sleep(4)
    if not ok(sh('getprop sys.boot_completed', 10).strip() == '1', 'el teléfono volvió a encender'): return
    time.sleep(25); sh('input keyevent 82'); home(5); shot('reiniciado')
    ok(find(added[-1]) is not None, 'después de reiniciar, la app sigue en la columna')
    ok(find(HINT) is None, 'y el mensaje de ayuda no vuelve')


def hint():
    ok(find(HINT) is not None, 'sin ninguna app agregada, explica cómo agregarlas')
    shot('inicio_sin_apps')
    for i in range(3): # right after installing, Android itself may still be busy; how often it opens is measured in openings()
        home(3); open_box(2)
        ns = nodes()
        if find('Aplicaciones', ns) is not None: break
        note(f'  la caja no se abrió en el intento {i + 1}')
    app = next((a for a in ('Calendar', 'Camera', 'Chrome', 'Clock', 'Contacts') if find(a, ns)), None); shot('caja')
    if app is None: ok(False, 'la caja no muestra las apps'); return
    e = find(app, ns)
    x, y = middle(e); sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1.5)
    if find('columna flotante') is None: sh(f'input swipe {W // 2} {int(H * .85)} {W // 2} {int(H * .45)} 400'); time.sleep(1)
    shot('menu')
    if not tap('columna flotante', 1.5): return
    home(2); shot('inicio_con_columna')
    ok(find(HINT) is None, 'con una app en la columna flotante, el mensaje se fue')
    sh(f'am force-stop {PKG}'); home(0)
    seen = 0
    for i in range(4): seen += find(HINT) is not None
    ok(seen == 0, 'cerrado y vuelto a abrir, el mensaje no aparece en ningún momento')
    ok(find(app) is not None, 'y la app sigue en la columna')
    added.append(app)


# ------------------------------------------------------------------ work of the main thread, frame by frame
def frames(do):
    sh(f'dumpsys gfxinfo {PKG} reset'); do()
    out = sh(f'dumpsys gfxinfo {PKG} framestats'); ui = []; cols = None
    for l in out.splitlines():
        p = l.strip().strip(',').split(',')
        if p[0] == 'Flags': cols = p
        elif cols and len(p) >= len(cols) - 1 and p[0].isdigit():
            r = dict(zip(cols, map(int, p)))
            if r['Flags'] == 0 or r['Flags'] == 1: ui.append((r['SyncQueued'] - r['HandleInputStart']) / 1e6)
    return [u for u in ui if 0 < u < 5000]


def say(what, u):
    if not u: note(f'  {what}: sin cuadros'); return
    s = sorted(u); note(f'  {what}: {len(u)} cuadros · hilo principal: mediana {statistics.median(u):.1f} ms, 95 % {s[int(len(s) * .95)]:.1f} ms, peor {s[-1]:.1f} ms · {sum(x > 8.3 for x in u)} pasan de 8,3 ms')


def motion():
    home(4)
    say('primera apertura', frames(lambda: open_box(0.8)))
    home(1.5)
    a = []; b = []
    for _ in range(10): a += frames(lambda: open_box(0.8)); b += frames(lambda: home(0.8))
    say('abrir la caja, diez veces', a); say('volver al inicio, diez veces', b)
    c = []
    for _ in range(4): sh('am start -a android.settings.SETTINGS'); time.sleep(1.6); c += frames(lambda: home(1.0))
    say('volver desde una app', c)
    m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo {PKG}'))
    if m: note(f'  memoria: {int(m.group(1)) // 1024} MB')


sh('settings put global hide_error_dialogs 1; am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS; settings put secure show_ime_with_hard_keyboard 1; settings put system accelerometer_rotation 0')
time.sleep(40) # the first minute of Android is not a good moment to measure anything
m = re.search(r'(\d+)x(\d+)', sh('wm size')); W, H = int(m.group(1)), int(m.group(2))
for who, apk in (('anterior', OLD), ('nueva', NEW)):
    if not apk: continue
    note(f'== {who}: {os.path.basename(apk)}'); sh('logcat -c')
    install(apk)
    for step in (openings, hint, typing, screen_keyboard, hold_delete, motion) + ((restarted,) if who == 'nueva' else ()):
        try: step()
        except Exception as e: ok(False, f'{step.__name__}: {type(e).__name__} {e}')
    quiet()
    if who == 'anterior': bads.clear()
note('listo')
