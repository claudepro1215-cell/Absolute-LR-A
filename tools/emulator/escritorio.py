#!/usr/bin/env python3
"""The free desktop and the floating bar of LR Launcher on a real Android 15, touched on the screen as a person does. The screen measures in dp what the one of the
12T Pro does. First the version of before, to see what it did not do; then this one over it: that nothing changed by itself, that every piece goes where it is
taken, that icons change, and that all of it is still there after closing the launcher and after turning the phone off and on.

It proves what Android does. HyperOS, its gestures and how fluid it feels are only known on the phone.

usage: escritorio.py OUTDIR, and in the folder apk/: antes ahora gaming optimizer (.apk)
"""
import atexit, io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from urllib.parse import quote_plus, unquote_plus
from PIL import Image, ImageChops, ImageDraw, ImageStat

OUT = sys.argv[1]
PKG, GAM, OPT = 'dev.absolutelr.launcher.beta', 'dev.absolutelr.gaming.prueba', 'dev.absolutelr.optimizer.prueba'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
K = 1.5 # px per dp: 240 dpi
os.makedirs(OUT, exist_ok=True)
notes, bads, n = [], [], [0]


def adb(*a, timeout=90, text=True):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: note(f'sin respuesta: {a}'); return '' if text else b''
    return (r.stdout + r.stderr).decode('utf-8', 'replace') if text else r.stdout
def sh(c, timeout=90): return adb('shell', c, timeout=timeout).strip()
def note(s): notes.append(s); print(s, flush=True)
def picture():
    for _ in range(3):
        b = adb('exec-out', 'screencap', '-p', text=False)
        if b[:4] == b'\x89PNG': return Image.open(io.BytesIO(b)).convert('RGB')
        time.sleep(1)
    return Image.new('RGB', (610, 1356))
def shot(name): n[0] += 1; i = picture(); i.save(os.path.join(OUT, f'{n[0]:02d}_{name}.png')); return i
def ok(cond, what, more=''):
    if not cond: bads.append(f'{what} {more}'.strip()); shot('mal')
    note(f'{"bien: " if cond else "PROBLEMA: "}{what}' + (f' [{more}]' if more else '')); return bool(cond)


@atexit.register
def end():
    log = adb('logcat', '-d', '-b', 'crash', '-v', 'brief'); i = log.find(f'Process: {PKG}')
    if i >= 0: bads.append('la app se cerró'); open(os.path.join(OUT, 'cierre.txt'), 'w').write(log[max(0, i - 300):][:9000])
    open(os.path.join(OUT, 'logcat.txt'), 'w').write(adb('logcat', '-d', '-t', '6000', '-v', 'time', timeout=200))
    open(os.path.join(OUT, 'ajustes_final.xml'), 'w').write(sh(f'cat /data/data/{PKG}/shared_prefs/lr_launcher_settings.xml'))
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(bads)} problemas\n' + '\n'.join(bads))


def nodes():
    for _ in range(5):
        x = sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml', 40)
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(.5)
    return []
def said(e): return (e.get('content-desc') or e.get('text') or '').strip()
def rect(e): return tuple(map(int, re.findall(r'-?\d+', e['bounds'])))
def mid(e): a, b, c, d = rect(e); return (a + c) // 2, (b + d) // 2
def find(label, ns=None): return next((e for e in (ns if ns is not None else nodes()) if re.fullmatch(label, said(e), re.I)), None)
def tap(e, wait=1.2): x, y = mid(e); sh(f'input tap {x} {y}'); time.sleep(wait)
def hold(x, y, wait=1.8): sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(wait)
def press(label, wait=1.2, tries=3, must=True):
    for _ in range(tries):
        e = find(label)
        if e: tap(e, wait); return True
        time.sleep(.8)
    return ok(False, f'encontrar «{label}»') if must else False
def scroll_to(label, tries=10, y=(1200, 900)):
    """In a page that scrolls: until it is in sight, and away from the edges."""
    for _ in range(tries):
        e = find(label)
        if e and rect(e)[3] < 1290 and rect(e)[1] > 560: return e
        a, b = y if not e or rect(e)[3] >= 1290 else (900, 1100)
        sh(f'input swipe 560 {a} 560 {b} 500'); time.sleep(1)
    return find(label)
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return m.group(1) if m else ''
def until(f, sec=20):
    t = time.time()
    while time.time() - t < sec:
        if f(): return True
        time.sleep(.6)
    return False
def home(wait=2.5): sh('input keyevent 3'); time.sleep(wait)
def install(name, what): r = adb('install', '-r', '-g', f'apk/{name}.apk', timeout=240); return ok('Success' in r, f'instalar {what}', '' if 'Success' in r else r.strip()[-160:])
def be_home(): sh(f'cmd role add-role-holder --user 0 android.app.role.HOME {PKG}; cmd package set-home-activity {PKG}/dev.absolutelr.launcher.LauncherActivity'); time.sleep(2); home()
key = lambda p: sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}').splitlines()[-1] + '#0'
def pref(file, name): m = re.search(rf'name="{name}">([^<]*)<', sh(f'cat /data/data/{PKG}/shared_prefs/{file}.xml')); return m.group(1).replace('&#10;', '\n').replace('&amp;', '&').strip() if m else ''
def saved(k): return next((l[len(k) + 1:] for l in pref('lr_launcher_settings', 'settings_v2').splitlines() if l.startswith(k + '=')), '')
def column(): return [l[2:] for l in pref('lr_launcher', 'layout_v2').splitlines() if l.startswith('L|')]
def put(layout, settings):
    """What a person already had, in the files of the app."""
    uid = sh(f'stat -c %u /data/data/{PKG}'); D = f'/data/data/{PKG}/shared_prefs'; sh(f'am force-stop {PKG}; mkdir -p {D}')
    for f, name, text in (('lr_launcher', 'layout_v2', layout), ('lr_launcher_settings', 'settings_v2', settings)):
        open(os.path.join(OUT, f + '.xml'), 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"%s\">%s</string>\n</map>\n" % (name, text.replace('\n', '&#10;')))
        adb('push', os.path.join(OUT, f + '.xml'), f'/data/local/tmp/{f}.xml'); sh(f'cp /data/local/tmp/{f}.xml {D}/{f}.xml')
    # Android starts the launcher again as soon as it is closed, maybe before this was written: closed once more, it can only start with this
    sh(f'cp /data/local/tmp/lr_launcher.xml /data/local/tmp/lr_launcher_settings.xml {D}/; chown -R {uid}:{uid} {D}; am force-stop {PKG}; cp /data/local/tmp/lr_launcher.xml /data/local/tmp/lr_launcher_settings.xml {D}/')
    sh(f'chown -R {uid}:{uid} {D}; chmod 660 {D}/*; restorecon -R {D}'); home(6); ok(saved('desk') == next((l[5:] for l in settings.splitlines() if l.startswith('desk=')), ''), 'arranca con la configuración puesta')
def spots():
    """Where everything was saved, in px of this screen: id → left, top, width, height."""
    p = saved('desk').split(';'); W = float(p[1]); r = {}
    for l in p[4:]:
        f = l.split(','); x, y, w, h = float(f[2]), float(f[3]), float(f[9]), float(f[10]); left = {'LEFT': x, 'CENTER': W / 2 + x - w / 2, 'RIGHT': W - x - w}[f[1]]; r[unquote_plus(f[0])] = tuple(round(v * K) for v in (left, y, left + w, y + h))
    return r
def chosen(e): return e is not None and 'true' in (e.get('selected'), e.get('checked'))
def clock_at(t='1010'): sh(f'settings put global auto_time 0; date 1228{t}2026.05 >/dev/null; am broadcast -a android.intent.action.TIME_SET >/dev/null'); time.sleep(1); sh('am start -a android.settings.SETTINGS'); time.sleep(2); home() # home reads the time again when it comes back
def differs(a, b, box=(0, 60, 610, 1310)):
    d = ImageChops.difference(a.crop(box), b.crop(box)).convert('L'); return sum(d.histogram()[13:])


# ------------------------------------------------------------------ the editor, as it is seen
def pieces(ns=None): return {said(e)[6:]: rect(e) for e in (ns or nodes()) if said(e).startswith('Mover ') and e.get('content-desc') and rect(e)[2] > rect(e)[0] and said(e)[6:7].isupper()}
def panel(ns):
    r = [rect(e) for e in ns if said(e) in ('Cancelar', 'Guardar', 'Todo', 'Panel')]
    return (min(a[1] for a in r) - 18, max(a[3] for a in r) + 14) if r else (0, 0)
def editor():
    """From home, with a finger on where there is nothing."""
    home()
    for x, y in ((300, 200), (420, 260), (300, 420), (300, 1300)):
        hold(x, y)
        if press('Editar escritorio', 2.5, 1, False): return find('Guardar') is not None
        sh('input keyevent 4'); time.sleep(1)
    return ok(False, 'abrir el editor desde el menú del inicio')
def grab_point(name):
    """Where a finger can take this piece: on it, and not under the tools."""
    for _ in range(3):
        ns = nodes(); p = pieces(ns).get(name)
        if not p: return None, None
        a, b = panel(ns); x = (p[0] + p[2]) // 2
        free = [y for y in range(max(p[1] + 8, 4), p[3] - 6, 4) if not a <= y <= b]
        if free: y = min(free, key=lambda v: abs(v - (p[1] + p[3]) // 2)); return (x, y), p
        press('Panel', 1.2)
    return None, None
def drag(name, dx, dy, ms=900):
    """Takes a piece with a finger and leaves it that far away (in dp). What really happened, in dp."""
    at, was = grab_point(name)
    if not at: ok(False, f'agarrar {name}'); return None
    sh(f'input swipe {at[0]} {at[1]} {round(at[0] + dx * K)} {round(at[1] + dy * K)} {ms}'); time.sleep(1.2)
    now = pieces().get(name); return ((now[0] - was[0]) / K, (now[1] - was[1]) / K) if now else None
def overlapped(ps, slack=2):
    l = list(ps.items()); return [f'{a}/{b}' for i, (a, p) in enumerate(l) for b, q in l[:i] if p[0] < q[2] - slack and q[0] < p[2] - slack and p[1] < q[3] - slack and q[1] < p[3] - slack]
def same(a, b, slack=2): return [k for k in a if k not in b or max(abs(x - y) for x, y in zip(a[k], b[k])) > slack] + [k for k in b if k not in a]
def where():
    """Where things are on home, once it is no longer being arranged: what can be touched, by its name."""
    r = {}
    for e in nodes():
        s = said(e)
        if s and rect(e)[1] > 45 and not re.fullmatch(r'\d+ ?%|\d+:\d+|Abecedario', s): r[s] = rect(e)
    return r


adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; svc power stayon true; input keyevent 82; settings put system time_12_24 24; settings put global heads_up_notifications_enabled 0')
sh('locksettings set-disabled true')
CLOCK, CHROME, CAL, CONT, FILES = (key(p) for p in ('com.google.android.deskclock', 'com.android.chrome', 'com.google.android.calendar', 'com.google.android.contacts', 'com.google.android.documentsui'))
note('apps: ' + ' '.join((CLOCK, CHROME, CAL, CONT, FILES)))
LAYOUT = '\n'.join([f'A|{quote_plus(k)}' for k in (CLOCK, CHROME, CONT)] + [f'D|{quote_plus(k)}' for k in (FILES,)] + [f'L|{quote_plus(k)}' for k in (CLOCK, CHROME, CAL)])
STILL = 'v=5\nholePower=STILL\nfloating=true\nmotion=NORMAL'

note('== La versión anterior (3.0.0 b31): qué se podía cambiar de la barra flotante')
install('gaming', 'LR Gaming 3'); install('optimizer', 'LR Optimizer 1.1'); install('antes', 'la 3.0.0 b31'); be_home(); time.sleep(8)
put(LAYOUT, STILL + '\nbackdrop=BLACK'); clock_at(); home(4); old = shot('antes_inicio'); hold(300, 200); press('Personalizar', 3)
e = scroll_to('Mostrar la columna flotante.*|Mostrar la columna flotante'); sh('input swipe 560 1200 560 700 500'); time.sleep(1.5); shot('antes_personalizar')
w = [said(x) for x in nodes() if said(x)]; note('  lo que ofrece: ' + ' | '.join(w)[:600])
ok(not any(re.search('cono de|Cambiar|Ordenar|Agregar app', x) for x in w), 'confirmado: en Personalizar no había ningún control para el ícono, el orden ni los accesos de la barra')
home()

note('== Esta versión, encima: sin tocar nada, todo igual')
install('ahora', 'esta, encima de la anterior'); be_home(); time.sleep(6); clock_at(); home(4); new = shot('ahora_inicio')
d = differs(old, new); ok(d < 60, 'el inicio de fábrica es el mismo', f'{d} píxeles distintos de {610 * 1250}'); ok(saved('desk') == '', 'y sigue siendo el que se acomoda solo')
ok(len(column()) == 3, 'los accesos de la barra siguen', str(column()))

note('== 1. Cada elemento, movido con el dedo')
editor(); ps = pieces(); shot('editor'); note('  elementos: ' + ', '.join(ps))
ok({'Reloj', 'Batería y alarma', 'LR Gaming', 'LR Optimizer', 'Barra flotante', 'Barra inferior', 'Abecedario'} <= set(ps) and len(ps) >= 10, 'están todos', str(len(ps)))
start = dict(ps); press('Cancelar'); time.sleep(1); clock_at(); d = differs(new, shot('cancelado')); ok(d < 60 and saved('desk') == '', 'abrir y cancelar no cambia nada', f'{d} píxeles')
editor(); clock_name, chrome_name, cont_name = [x for x in ps if x not in ('Reloj', 'Batería y alarma', 'LR Gaming', 'LR Optimizer', 'Barra flotante', 'Barra inferior', 'Abecedario')][:3]
# each one to a free place of its own; in this order, nothing is in the way of the next one
ways = [('Reloj', 0, 70), ('Batería y alarma', 200, 46), ('LR Gaming', 0, 200), ('LR Optimizer', 0, 200), (clock_name, -30, 290), (chrome_name, 0, 350), (cont_name, 0, 410), ('Barra flotante', 230, 300), ('Barra inferior', 0, 778), ('Abecedario', -300, 480)]
for name, dx, y in ways:
    p = pieces().get(name)
    if not p: ok(False, f'está {name}'); continue
    want = (dx, y - p[1] / K); got = drag(name, *want)
    # it may line up with something near (6 dp), or be moved aside so as not to cover another one
    ok(got is not None and abs(got[0] - want[0]) <= 9 and abs(got[1] - want[1]) <= 9, f'se mueve: {name}', f'pedido {want[0]:.0f},{want[1]:.0f} dp · hizo {got[0]:.0f},{got[1]:.0f}' if got else '')
arranged = pieces(); shot('todo_movido'); ok(not overlapped(arranged), 'ninguno quedó encima de otro', ', '.join(overlapped(arranged)))

note('== 2. Todo junto hacia arriba, y uno solo a otra altura')
def clear():
    """The pieces that the tools do not cover: Android gives the others cut by them."""
    ns = nodes(); a, b = panel(ns); return {k: p for k, p in pieces(ns).items() if p[3] < a or p[1] > b}
press('Todo'); was = clear(); got = drag(cont_name, 0, -400); now = clear()
moves = {k: (now[k][1] - was[k][1]) / K for k in was if k in now}; ok(max(moves.values()) - min(moves.values()) < 1.5 and max(moves.values()) < -5, '«Todo» sube junto, sin comprimirse, hasta el borde', f'{len(moves)} a la vista, todos {min(moves.values()):.0f} dp'); shot('todo_arriba')
ok(min(p[1] for p in now.values()) >= 36, 'y no se mete debajo de la barra de estado', str(min(p[1] for p in now.values())))
sh('input tap 330 900'); time.sleep(1); was = pieces(); got = drag('LR Optimizer', 0, 420); now = pieces(); ok(got and abs(got[0]) < 7 and abs(got[1] - 420) < 9 and same(was, now) == ['LR Optimizer'], 'LR Optimizer, sola, a otra altura; los demás no se mueven', f'{got} · {same(was, now)}')
p0 = pieces()['Reloj']; grab_point('Reloj'); x, y = mid({'bounds': '[%d,%d][%d,%d]' % p0}); sh(f'input tap {x} {y}'); time.sleep(1)
if find('Bajar') is None: ok(False, 'tocar un elemento lo elige')
press('Bajar', .8); press('Bajar', .8); p1 = pieces()['Reloj']; ok(round((p1[1] - p0[1]) / K) in (0, 4, 8), 'los botones lo corren de a poco', f'{(p1[1] - p0[1]) / K:.0f} dp')

note('== Tamaño, bloqueo, deshacer, y soltar uno encima de otro')
p = pieces()[chrome_name]; at, _ = grab_point(chrome_name); sh(f'input tap {at[0]} {at[1]}'); time.sleep(1); shot('elegido'); q = pieces()[chrome_name]
sh(f'input swipe {q[2]} {q[3]} {q[2] + 60} {q[3] + 24} 800'); time.sleep(1.5); r = pieces()[chrome_name]; ok((r[2] - r[0]) > (q[2] - q[0]) * 1.12, 'se agranda desde la esquina', f'{(q[2] - q[0]) / K:.0f} → {(r[2] - r[0]) / K:.0f} dp de ancho'); shot('agrandado')
press('Deshacer', 1.5); ok(not same({'x': q}, {'x': pieces()[chrome_name]}, 3), 'deshacer vuelve atrás'); press('Rehacer', 1.5); ok(not same({'x': r}, {'x': pieces()[chrome_name]}, 3), 'y rehacer lo repite')
def frames(do):
    """How long the main thread works for each frame while something is done, in ms. Drawing is not in it: this machine has no graphics card."""
    sh(f'dumpsys gfxinfo {PKG} reset >/dev/null'); do(); ui, cols = [], None
    for l in sh(f'dumpsys gfxinfo {PKG} framestats').splitlines():
        q = l.strip().strip(',').split(',')
        if q[0] == 'Flags': cols = q
        elif cols and len(q) >= len(cols) - 1 and q[0].isdigit():
            f = dict(zip(cols, map(int, q)))
            if f['Flags'] in (0, 1): ui.append((f['SyncQueued'] - f['HandleInputStart']) / 1e6)
    return sorted(u for u in ui if 0 < u < 5000)
at, q = grab_point('LR Optimizer'); u = frames(lambda: sh(f'input swipe {at[0]} {at[1]} {at[0] - 40} {at[1] - 90} 2500')); press('Deshacer', 1)
if u: note(f'  arrastrar: {len(u)} cuadros · hilo principal: mediana {u[len(u) // 2]:.1f} ms, 95 % {u[int(len(u) * .95)]:.1f} ms · {sum(v > 8.3 for v in u)} pasan de 8,3 ms')
at, _ = grab_point('Reloj'); sh(f'input tap {at[0]} {at[1]}'); time.sleep(1); press('Bloquear', 1); a = pieces()['Reloj']; got = drag('Reloj', 60, 200); ok(got is not None and abs(got[0]) < 1 and abs(got[1]) < 1, 'bloqueado, no se mueve', str(got)); shot('bloqueado')
ps = pieces(); a, b = ps['LR Gaming'], ps[cont_name]; got = drag(cont_name, (a[0] - b[0]) / K + 10, (a[1] - b[1]) / K + 6); ps = pieces(); ok(not overlapped(ps), 'soltado encima de LR Gaming, se corre al lado', f'{got} · {find("Lo corr.*") is not None}'); shot('soltado_encima')
note('== Elegir varios, guías, cuadrícula y márgenes')
empty = lambda: (sh('input tap 230 960'), time.sleep(1))
empty(); hold(*grab_point(clock_name)[0]); ok(chosen(find('Mover ' + clock_name)), 'mantener pulsado elige'); hold(*grab_point(chrome_name)[0]); ok(find('2 elementos') is not None, 'y mantener pulsado otro lo suma'); shot('dos_elegidos')
n0 = find(r'Separaci.n -?\d+'); press('Más separación', 1); n1 = find(r'Separaci.n -?\d+'); note(f'  {find("Choca con.*") is not None and said(find("Choca con.*"))}'); ok(n0 is not None and (n1 is not None and said(n0) != said(n1) or find('Choca con.*') is not None), 'la separación entre ellos se ajusta, sin tapar a otro', f'{n0 and said(n0)} → {n1 and said(n1)}')
empty(); at, q = grab_point('LR Optimizer'); a = pieces()['Barra flotante']; x, y = at; tx, ty = x + a[2] - q[2] + 6, y - 50
sh(f'input motionevent DOWN {x} {y}; ' + '; '.join(f'input motionevent MOVE {x + (tx - x) * i // 8} {y + (ty - y) * i // 8}' for i in range(1, 9))); time.sleep(1); shot('guias'); sh(f'input motionevent UP {tx} {ty}'); time.sleep(1); b = pieces()['LR Optimizer']; raw = q[2] + tx - x
lines = [v for k, p in pieces().items() if k != 'LR Optimizer' for v in (p[0], p[2], (p[0] + p[2]) / 2)]; near = min(min(abs(b[0] - v), abs(b[2] - v), abs((b[0] + b[2]) / 2 - v)) for v in lines)
ok(b[2] != raw and abs(b[2] - raw) <= 9 and near <= 1.5, 'cerca de otro elemento, se alinea solo con él', f'soltado a {raw}, quedó a {b[2]} px, a {near} px de una línea de otro'); press('Deshacer', 1)
press('Cuadrícula', 1); got = drag('LR Optimizer', 0, -33); b = pieces()['LR Optimizer']; shot('cuadricula'); press('Deshacer', 1); ok(got is not None and got != (0, 0), 'con la cuadrícula, cae en sus pasos', f'{got} · izquierda {b[0] / K:.0f} dp'); press('Cuadrícula', 1)
before = clear(); press('Márgenes', 1.5); e = find('Margen a los lados'); sl = [x for x in nodes() if x.get('class', '').endswith('SeekBar')]; note('  deslizadores: ' + ' '.join(x['bounds'] for x in sl)[:200])
if ok(e is not None and len(sl) >= 3, 'los márgenes están a mano'): a, b, c, d = rect(sl[2]); sh(f'input tap {a + (c - a) * 2 // 3} {(b + d) // 2}'); time.sleep(1.5); shot('margenes')
for _ in range(5):
    if find('Volver a la distribuci.n original'): break
    ns = nodes(); a, b = panel(ns); sh(f'input swipe 80 {b - 260} 80 {b - 480} 500'); time.sleep(1)
w = ' '.join(said(x) for x in nodes()); ok('Llegar hasta los bordes' in w and 'Permitir superponer' in w and find('Volver a la distribuci.n original') is not None, 'también superponer, llegar hasta los bordes y volver a lo original'); shot('margenes_abajo'); press('Márgenes', 1.5)
v = clear(); ok(all(p[0] >= 38 * K and p[2] <= 610 - 38 * K for k, p in v.items() if k != 'Reloj') and 'Barra inferior' in v and not overlapped(v), 'con más margen a los lados, todo queda adentro y sin taparse', str({k: (round(p[0] / K), round(p[2] / K)) for k, p in v.items()})[:300]); shot('con_margen'); press('Deshacer', 1.5); v = clear(); ok(not same({k: p for k, p in v.items() if k in before}, {k: p for k, p in before.items() if k in v}), 'y deshacer lo devuelve')

note('== Guardar, y con la app cerrada y vuelta a abrir')
shot('final_en_el_editor'); press('Guardar', 2.5); MINE = saved('desk'); ok(find('Guardar') is None and saved('desk').startswith('1;'), 'se guardó', saved('desk')[:160]); clock_at(); home(3); mine = shot('mi_escritorio'); w0 = where()
final = spots(); card, opti = w0.get('Abrir LR Gaming'), w0.get('Abrir LR Optimizer'); ok(card is not None and opti is not None and max(abs(x - y) for x, y in zip(card + opti, final['lr:GAMING'] + final['lr:OPTIMIZER'])) <= 2, 'en el inicio, cada uno donde se guardó', f"{card} {opti} y guardado {final['lr:GAMING']} {final['lr:OPTIMIZER']}")
sh(f'am force-stop {PKG}'); home(6); clock_at(); home(3); again = shot('reiniciado_el_launcher'); w1 = where(); ok(not same(w0, w1) and differs(mine, again) < 60, '4. con el launcher reiniciado, todo igual', f'{differs(mine, again)} píxeles · {same(w0, w1)}')
editor(); got = drag('Reloj', 0, 150); ok(got is not None and abs(got[1]) < 1, 'y el reloj sigue bloqueado'); drag(cont_name, 0, 60); sh('input keyevent 4'); time.sleep(1.5); shot('pregunta'); ok(find('.Guardar los cambios del escritorio.') is not None, 'al salir con cambios, pregunta'); press('Descartar', 2); clock_at(); home(); ok(not same(w0, where()), 'descartar deja todo como estaba')

note('== 3. La barra flotante desde Personalizar')
def bar_icons():
    """Each icon of the bar as it is on home, cut out."""
    home(3); i = picture(); ns = nodes(); r = [rect(e) for e in ns if e.get('content-desc') in labels and rect(e)[2] - rect(e)[0] < 130 and rect(e)[0] > 300]
    return [i.crop((a, b, c, d)) for a, b, c, d in sorted(r, key=lambda q: q[1])], [next(said(e) for e in ns if rect(e) == q) for q in sorted(r, key=lambda q: q[1])]
labels = set(); L = {}
for e in nodes():
    if e.get('content-desc') and rect(e)[0] > 300 and rect(e)[2] - rect(e)[0] < 130: labels.add(e['content-desc'])
def customize(): home(); editor_menu(); press('Personalizar', 3)
def editor_menu():
    for x, y in ((560, 1290), (300, 1000), (420, 1100), (300, 1180), (300, 760)):
        hold(x, y)
        if find('Personalizar'): return
        sh('input keyevent 4'); time.sleep(1)
icons0, names0 = bar_icons(); note(f'  en la barra: {names0}'); ok(len(icons0) == 3, 'la barra tiene sus tres accesos')
far = lambda a, b: ImageStat.Stat(ImageChops.difference(a, b.resize(a.size)).convert('L')).mean[0]
customize(); scroll_to('Barra flotante'); scroll_to(f'Cambiar el .cono de {names0[0]}'); shot('personalizar_barra')
press(f'Cambiar el .cono de {names0[0]}', 2); press('De otra app', 1.5); shot('de_otra_app'); press(f'.cono de {names0[1]}', 2); shot('cambiado_en_personalizar'); icons1, _ = bar_icons(); shot('icono_de_otra_app')
ok(far(icons0[0], icons1[0]) > 4 and far(icons1[0], icons1[1]) < 1.5, f'{names0[0]} tiene el ícono de {names0[1]}, y se aplicó enseguida', f'cambió {far(icons0[0], icons1[0]):.1f}, diferencia con el otro {far(icons1[0], icons1[1]):.1f}')
customize(); scroll_to(f'Cambiar el .cono de {names0[1]}'); press(f'Cambiar el .cono de {names0[1]}', 2); press('Colecci.n LR', 1); press('Dibujo Agujero negro', 2); icons2, _ = bar_icons(); ok(far(icons1[1], icons2[1]) > 4, f'{names0[1]} tiene un dibujo de la colección LR', f'{far(icons1[1], icons2[1]):.1f}'); shot('icono_dibujado')
i = Image.new('RGB', (900, 700), (255, 0, 200)); ImageDraw.Draw(i).ellipse((300, 200, 600, 500), fill=(0, 255, 60)); i.save(os.path.join(OUT, 'mi_foto.png')); adb('push', os.path.join(OUT, 'mi_foto.png'), '/sdcard/Pictures/mi_foto.png'); sh('content call --method scan_volume --uri content://media --arg external_primary'); time.sleep(3)
customize(); scroll_to(f'Cambiar el .cono de {names0[2]}'); press(f'Cambiar el .cono de {names0[2]}', 2); press('Una imagen', 5); shot('elegir_imagen'); note('  adelante: ' + front())
e = next((x for x in nodes() if re.search(r'(Photo|Media|Foto) taken|Photo taken|mi_foto', said(x), re.I)), None)
if ok(e is not None, 'Android ofrece las fotos', ' | '.join(said(x) for x in nodes() if said(x))[:300]):
    tap(e, 4); press('Done|Add.*', 3, 1, False); shot('vuelve_de_la_foto'); icons3, _ = bar_icons(); r, g, b = icons3[2].resize((40, 40)).getpixel((9, 20)); ok(r > 180 and b > 120 and g < 90, f'{names0[2]} tiene la foto elegida', str((r, g, b))); shot('icono_con_foto')
sh('rm -f /sdcard/Pictures/mi_foto.png') # the launcher has its own copy
before = column(); customize(); scroll_to(f'Ordenar {names0[2]}'); a = find(f'Ordenar {names0[2]}'); b = find(f'Ordenar {names0[0]}')
if a and b: sh(f'input swipe {mid(a)[0]} {mid(a)[1]} {mid(b)[0]} {mid(b)[1] - 10} 1500'); time.sleep(2)
shot('reordenada'); ok(column() == [before[2], before[0], before[1]], 'arrastrar cambia el orden', f'{before} → {column()}')
press(f'Quitar {names0[1]}', 1.5); ok(len(column()) == 2, 'se puede quitar un acceso', str(column())); scroll_to('Agregar app'); press('Agregar app', 2.5); shot('agregar'); ns = nodes(); t = find('Agregar a la barra flotante', ns)
# the ones of the list, and not the ones of the page that is behind it
e = next((x for w in ('Camera', 'Contacts', 'Drive', 'Gmail', 'Maps') for x in ns if said(x) == w and t is not None and rect(x)[1] > rect(t)[3] and rect(x)[3] < 1290), None); name = e is not None and said(e); e is not None and tap(e, 2)
ok(len(column()) == 3, f'y agregar otro: {name}', str(column())); home(3); changed = shot('barra_cambiada'); labels |= {name}
icons_sv, col_sv = saved('icons'), column(); note('  íconos guardados: ' + icons_sv[:300])

note('== 4 y 5. Reiniciar el launcher, y el teléfono entero')
clock_at(); home(3); ref = shot('antes_de_reiniciar'); wr = where()
sh(f'am force-stop {PKG}'); home(7); clock_at(); home(3); x = shot('launcher_reiniciado'); ok(differs(ref, x) < 60 and column() == col_sv, 'con el launcher reiniciado: posiciones, orden e íconos iguales', f'{differs(ref, x)} píxeles')
ok(f'Process: {PKG}' not in adb('logcat', '-d', '-b', 'crash'), 'sin cierres hasta acá')
adb('reboot'); time.sleep(20); t = time.time()
while time.time() - t < 260 and sh('getprop sys.boot_completed', 10) != '1': time.sleep(4)
adb('root'); time.sleep(4); adb('wait-for-device'); time.sleep(25); sh('svc power stayon true; input keyevent 82; settings put global hide_error_dialogs 1'); home(8); ok(front() == PKG, 'el teléfono volvió a encender y el inicio es LR Launcher', front())
clock_at(); home(4); x = shot('telefono_reiniciado'); w2 = where(); ok(saved('desk') != '' and column() == col_sv and saved('icons') == icons_sv, 'lo guardado sigue ahí')
ok(not same(wr, w2) and differs(ref, x) < 60, 'con el teléfono reiniciado, el escritorio es el mismo, píxel por píxel', f'{differs(ref, x)} píxeles · {same(wr, w2)}')

note('== 6. LR Gaming, LR Optimizer y LR Settings')
for label, pkg in (('Abrir LR Gaming', GAM), ('Abrir LR Optimizer', OPT)):
    home(); e = find(label)
    if ok(e is not None, f'está: {label}'): tap(e, 1); ok(until(lambda: front() == pkg), f'{label}: abre', front()); time.sleep(3); shot('abre_' + pkg.split('.')[2])
home(); editor_menu(); press('LR Settings', 2); ok(until(lambda: front() == OPT and any(e.get('resource-id') == 'pagina.settings' for e in nodes()), 25), 'LR Settings abre desde el menú', front()); shot('abre_settings')
home(); e = find('Abrir LR Gaming'); e and hold(*mid(e)); ok(find('Mover en el escritorio') is not None and find('Monitor') is not None, 'mantener la tarjeta sigue mostrando sus atajos, y ahora también «Mover en el escritorio»'); shot('menu_de_la_tarjeta')
press('Mover en el escritorio', 2.5); ok(find('Guardar') is not None, 'que lo lleva al editor'); e = pieces().get('LR Gaming'); at, _ = grab_point('LR Gaming'); at and sh(f'input tap {at[0]} {at[1]}'); time.sleep(2); ok(front() == PKG, 'editando, tocar una tarjeta no la abre'); press('Cancelar', 2)

note('== El abecedario, donde se lo puso')
home(); e = find('Abecedario'); ok(e is not None and max(abs(x - y) for x, y in zip(rect(e), final['rail'])) < 5, 'está en su lugar', f"{e and rect(e)} y en el editor {final['rail']}")
if e: a, b, c, d = rect(e); sh(f'input tap {(a + c) // 2} {b + (d - b) * 2 // 5}'); time.sleep(2); shot('letra_tocada'); f = find('Abecedario'); ok(find('Todas') is not None and f is not None and rect(f)[0] > 500, 'tocar una letra abre la caja, y ahí el abecedario va a su borde', str(f and rect(f))); home(); f = find('Abecedario'); ok(f is not None and abs(rect(f)[1] - b) < 4 and abs(rect(f)[0] - a) < 4, 'al volver, regresa a su lugar', str(f and rect(f)))

note('== Un widget: agregar, mover y cambiar de tamaño')
note('  el selector de Android para esto: ' + (sh('cmd package query-activities --brief -a android.appwidget.action.APPWIDGET_PICK').replace('\n', ' ') or 'no existe'))
editor(); had = set(pieces()); press('Agregar', 2); press('Un widget', 4); shot('elegir_widget'); offers = [said(x) for x in nodes() if said(x).startswith('Widget ')]; note('  ofrece: ' + ' | '.join(offers)[:400])
if ok(offers, 'el selector de widgets muestra los del teléfono'):
    press(re.escape(next((o for o in offers if o.endswith('de Clock')), offers[0])), 3); shot('android_pregunta_por_el_widget'); press('Create|Crear|Allow', 5, 2, False)
    if front() != PKG: shot('el_widget_pregunta'); note('  el widget pregunta antes: ' + front()); press('Scallop|Done|Save', 4, 2, False); front() != PKG and press('Done|Save|Add widget', 3, 1, False)
    note('  adelante: ' + front())
    ps = pieces(); wid = next((k for k in ps if k not in had), None); shot('widget')
    if ok(wid is not None, 'el widget llega a un lugar libre', ', '.join(ps)): ok(not overlapped(ps), 'sin tapar nada', ', '.join(overlapped(ps))); got = drag(wid, 0, 30); ok(got is not None and (got[0], got[1]) != (0, 0), 'se mueve', str(got)); at, q = grab_point(wid); sh(f'input tap {at[0]} {at[1]}'); time.sleep(1); q = pieces()[wid]; sh(f'input swipe {q[2]} {q[3]} {q[2] - 90} {q[3] - 30} 800'); time.sleep(1.5); r = pieces()[wid]; ok(r[2] - r[0] < q[2] - q[0] - 40, 'y cambia de ancho y de alto', f'{(q[2]-q[0])/K:.0f}×{(q[3]-q[1])/K:.0f} → {(r[2]-r[0])/K:.0f}×{(r[3]-r[1])/K:.0f} dp'); shot('widget_cambiado')
press('Cancelar', 2, 2, False); home(); w3 = where(); ok(not same({k: v for k, v in w2.items()}, w3), 'cancelar también saca el widget agregado', str(same(w2, w3)))

note('== Otra resolución, y la pantalla acostada')
def as_pieces():
    editor(); p = pieces(); shot('otra_pantalla'); press('Cancelar', 2, 2, False); return p
sh('wm size 540x1200'); time.sleep(6); home(3); shot('540x1200'); p = as_pieces(); ok(len(p) >= 9 and not overlapped(p) and all(0 <= v[0] and v[2] <= 541 and v[3] <= 1201 for v in p.values()), 'a 540 × 1200 están todos, adentro y sin taparse', f'{len(p)} · {overlapped(p)}')
sh('wm size 1356x610'); time.sleep(6); home(3); shot('acostada'); e = [said(x) for x in nodes()]; ok('Abrir LR Gaming' in e and 'Abrir LR Optimizer' in e, 'acostada, siguen las tarjetas')
r = [rect(x) for x in nodes() if said(x) in ('Abrir LR Gaming', 'Abrir LR Optimizer') or x.get('content-desc') in labels]; ok(all(0 <= a[0] and a[2] <= 1357 and a[3] <= 611 for a in r), 'y nada queda afuera', str(r)[:200])
sh('wm size reset'); time.sleep(6); clock_at(); home(4); x = shot('de_vuelta'); ok(not same(w2, where()), 'al volver, cada uno a su lugar', str(same(w2, where())))

note('== Volver a lo original')
customize(); e = scroll_to('Restaurar'); e and tap(e, 2); ok(column() == [quote_plus(k) for k in (CLOCK, CHROME, CAL)], 'la barra vuelve a tener sus accesos, en su orden', str(column())); ok('L' not in [x[:1] for x in saved('icons').split(';')], 'y sus íconos', saved('icons')[:200]); icons4, _ = bar_icons(); ok(len(icons4) == 3 and all(far(a, b) < 1.5 for a, b in zip(icons0, icons4)), 'se ve como al principio', str([round(far(a, b), 1) for a, b in zip(icons0, icons4)])); shot('barra_restaurada')
customize(); press('Volver a la distribuci.n original', 2); clock_at(); home(4); x = shot('distribucion_original'); ok(saved('desk') == '' and differs(new, x) < 60, 'y el escritorio vuelve a ser el de fábrica', f'{differs(new, x)} píxeles')

note('== Lo que cuesta, con el agujero en movimiento')
def ticks():
    p = sh(f'pidof {PKG}'); f = sh(f'cat /proc/{p}/stat').rsplit(')', 1)[-1].split(); return int(f[11]) + int(f[12]) if len(f) > 12 else -1
def hole():
    """What the hole says of itself in Personalizar, and the work of home at rest."""
    home(6); a = ticks(); time.sleep(12); b = ticks(); m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo {PKG}')); mb = int(m.group(1)) // 1024 if m else 0
    sh(f'dumpsys gfxinfo {PKG} reset >/dev/null'); time.sleep(8); g = sh(f'dumpsys gfxinfo {PKG}'); f = re.search(r'Total frames rendered: (\d+)', g); return (b - a) * 10 / 12, mb, int(f.group(1)) if f else -1
note('== Con el agujero, a la resolución de siempre')
put(LAYOUT, STILL + '\nbackdrop=HOLE\ndesk=' + MINE); clock_at(); home(4); shot('agujero_mi_escritorio'); editor(); shot('agujero_editor'); press('Cancelar', 2)
# a small screen with the same dp: this machine has no graphics card, and at the size of before it draws one frame per second whatever is on top
sh('wm size 244x542; wm density 96'); time.sleep(6)
MOVE = 'v=5\nholePower=BALANCED\nfloating=true\nbackdrop=HOLE\nholeVisits=NEVER\nmaxRefresh=false'
def rhythm(): return next((l.split('LrHole')[-1].split(':', 1)[-1].strip() for l in reversed(sh('logcat -d -s LrHole').split('\n')) if '/s at' in l), '?')
def measured(what, settings):
    sh('logcat -c'); put(LAYOUT, settings); time.sleep(12); a = hole(); f = rhythm(); note(f'  {what}: {a[0]:.0f} ms de procesador por segundo, {a[1]} MB, {a[2]} cuadros de la interfaz en 8 s · agujero: {f}'); return a
a = measured('sin organizar', MOVE); shot('sin_organizar_con_el_agujero'); b = measured('organizado', MOVE + '\ndesk=' + MINE); shot('organizado_con_el_agujero')
a2 = measured('sin organizar, agujero quieto', MOVE.replace('BALANCED', 'STILL')); b2 = measured('organizado, agujero quieto', MOVE.replace('BALANCED', 'STILL') + '\ndesk=' + MINE)
ok(b2[0] <= a2[0] + 8 and b2[2] <= a2[2] + 4, 'organizado, el inicio en reposo no trabaja de más', f'{a2} → {b2}'); ok(b[0] < a[0] * 1.15 + 15, 'ni con el agujero en movimiento', f'{a} → {b}')
