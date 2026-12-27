"""LR Optimizer used as a person would, on an Android 15: first with nothing given, then with the permissions that are given once, then with the real Shizuku.
Each thing is touched in the app and what happened is read from outside, with ADB: what the app says about itself is not a proof.
Arguments: LR-OPTIMIZER.apk SHIZUKU.apk OUTDIR [part…]   parts: basico archivos fijo ajustes automatico shizuku medir solo largo reinicio (all of them, if none is named)
and ecosistema, on a phone of its own: the version before (LR_ANTES) and LR Settings when it was an app (LR_SETTINGS)"""
import atexit, os, re, subprocess, sys, tempfile, time
from glob import glob as files
import xml.etree.ElementTree as ET

APK, SHI_APK, OUT = sys.argv[1:4]
PARTS = sys.argv[4:] or ['basico', 'archivos', 'fijo', 'ajustes', 'automatico', 'shizuku', 'medir', 'solo', 'largo', 'reinicio']
PKG = 'dev.absolutelr.optimizer.prueba'
ACT = f'{PKG}/dev.absolutelr.optimizer.MainActivity'
SHI = 'moe.shizuku.privileged.api'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
os.makedirs(OUT, exist_ok=True)
notes, problems, n, began = [], [], [0], time.time()
gone = False


def adb(*a, timeout=60, text=True):
    try:
        r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
        said = (r.stdout + r.stderr).decode('utf-8', 'replace')
        if b'no devices/emulators found' in r.stderr or b"device 'emulator" in r.stderr:
            global gone
            if not gone: gone = True; problems.append('el emulador se cayó: lo que sigue no se probó'); note('PROBLEMA: el emulador se cayó'); sys.exit(3)
        return said if text else r.stdout
    except subprocess.TimeoutExpired:
        note(f'sin respuesta en {timeout} s: adb {" ".join(a)[:80]}'); return '' if text else b''
def sh(c, timeout=60): return adb('shell', c, timeout=timeout).strip()
def note(s): notes.append(s); print(f'[{int(time.time() - began):4d}] {s}', flush=True)
def ok(cond, what, more=''):
    if not cond: problems.append(f'{what} {more}'.strip())
    note(('bien: ' if cond else 'PROBLEMA: ') + what + (f' [{more}]' if more else '')); return bool(cond)
def part(title): note(''); note(f'== {title}')


@atexit.register
def summary():
    log = '' if gone else adb('logcat', '-d', '-b', 'crash,main', '-v', 'brief')
    if not gone: open(os.path.join(OUT, 'registro.txt'), 'w').write(adb('logcat', '-d', '-s', 'AndroidRuntime', 'LrHole', 'ShizukuServer', 'ShizukuUserService', 'ActivityManager:W')[-60000:])
    i = log.find('FATAL EXCEPTION')
    while i >= 0:
        if PKG in log[i:i + 400]: problems.append('la app se cerró'); open(os.path.join(OUT, 'cierre.txt'), 'w').write(log[max(0, i - 200):][:9000]); note(log[i:i + 700]); break
        i = log.find('FATAL EXCEPTION', i + 10)
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))


def shot(name):
    n[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG': open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b)
def until(cond, sec=8, step=0.4):
    t = time.time()
    while time.time() - t < sec:
        try:
            if cond(): return True
        except (KeyError, TypeError, IndexError, ValueError): pass
        time.sleep(step)
    return False


class Node:
    def __init__(s, e):
        a = e.attrib
        s.id, s.text, s.said, s.on, s.enabled = a.get('resource-id', ''), a.get('text', '').replace('\xa0', ' '), a.get('content-desc', '').replace('\xa0', ' '), a.get('checked') == 'true', a.get('enabled') == 'true'
        s.box = [int(x) for x in re.findall(r'-?\d+', a.get('bounds', '[0,0][0,0]'))]
        s.words = [(x.attrib.get('text') or x.attrib.get('content-desc')).replace('\xa0', ' ') for x in e.iter('node') if x.attrib.get('text') or x.attrib.get('content-desc')]
    @property
    def mid(s): return (s.box[0] + s.box[2]) // 2, (s.box[1] + s.box[3]) // 2
def look():
    for _ in range(4):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=40)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [Node(e) for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.5)
    return []
def find(tag=None, text=None, scroll=True, times=12):
    for i in range(times if scroll else 1):
        for k in look():
            if tag is not None and k.id == tag or text is not None and (k.text == text or k.said == text):
                # half under the bar of gestures, or under the horizon, it is there but a finger does not reach it
                if scroll and i < times - 1 and k.box[3] > 1290 and k.box[3] - k.box[1] < 500: break
                return k
        if i < times - 1 and scroll: sh('input swipe 305 1000 305 520 260'); time.sleep(0.8)
    return None
def tap(k, at=None):
    x, y = k.mid
    if at is not None: x = int(k.box[0] + (k.box[2] - k.box[0]) * at)
    sh(f'input tap {x} {y}'); time.sleep(0.9)
def touch(tag=None, text=None, at=None, scroll=True):
    k = find(tag, text, scroll)
    if k is None: ok(False, f'encontrar {tag or text}'); shot('falta'); return None
    tap(k, at); return k
def stop(tag, i, many):
    k = find(tag); inset = 20
    if k is None: ok(False, f'encontrar {tag}'); return
    sh(f'input tap {int(k.box[0] + inset + (k.box[2] - k.box[0] - 2 * inset) * i / (many - 1))} {k.mid[1]}'); time.sleep(1.2)
def words(): return ' | '.join(x for k in look() for x in [k.text or k.said] if x)
def all_words(times=14):
    """What a page says from its beginning to its end."""
    seen = []
    for _ in range(times):
        now = [x for k in look() for x in [k.text or k.said] if x]; new = [x for x in now if x not in seen]
        if not new and seen: break
        seen += new; sh('input swipe 305 1050 305 420 260'); time.sleep(0.7)
    return ' | '.join(seen)

def glob(k): return sh(f'settings get global {k}')
def secure(k): return sh(f'settings get secure {k}')
def system(k): return sh(f'settings get system {k}')
def number(s): m = re.search(r'-?\d+([.,]\d+)?', s or ''); return float(m.group().replace(',', '.')) if m else None
def pid(p=PKG): return (sh(f'pidof {p}').split() or [''])[0]
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return m.group(1) if m else ''
def here(): return front() == PKG
def page(p=None, wait=2.6): sh(f'am start -W -n {ACT} --activity-clear-task' + (f' --es page {p}' if p else ''), timeout=90); time.sleep(wait)
def back(): sh('input keyevent 4'); time.sleep(1.2)
def home(): sh('input keyevent 3'); time.sleep(1.2)
def meminfo(k='MemAvailable'): return int(re.search(rf'{k}:\s+(\d+)', sh('cat /proc/meminfo')).group(1))
def cpu(p):
    if not p: return None
    x = sh(f'cat /proc/{p}/stat').rsplit(')', 1)[-1].split(); return int(x[11]) + int(x[12]) if len(x) > 12 else None
def spent(p, sec):
    """% of one core that a process takes for a while, and the threads that take the most."""
    def threads():
        out = {}
        for l in sh(f'cat /proc/{p}/task/*/stat 2>/dev/null').splitlines():
            m = re.match(r'(\d+) \((.*)\) \S (.*)', l)
            if m: f = m.group(3).split(); out[m.group(1)] = (m.group(2), int(f[10]) + int(f[11]))
        return out
    a = threads(); time.sleep(sec); b = threads(); d = {}
    for t, (name, v) in b.items(): d[name] = d.get(name, 0) + v - a.get(t, (name, 0))[1]
    top = sorted(d.items(), key=lambda x: -x[1])[:5]
    return sum(d.values()) / sec, ', '.join(f'{k} {v / sec:.1f} %' for k, v in top if v > 0)
def pss(p=PKG): m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo {p}')); return int(m.group(1)) // 1024 if m else None
def outcome(sec=60):
    """Waits for the sheet that says how something went, and reads it."""
    k = None
    def there():
        nonlocal k; k = {x.id: x for x in look()}; return 'resultado.titulo' in k
    if not until(there, sec, 0.8): return None
    return (' '.join(k['resultado.titulo'].words) + ' · ' + ' '.join(k['resultado.texto'].words)) if 'resultado.texto' in k else ' '.join(k['resultado.titulo'].words)
def done(): touch('resultado.listo', scroll=False); time.sleep(0.6)
GIVE = ' '.join(f'pm grant {PKG} android.permission.{p};' for p in ('WRITE_SECURE_SETTINGS', 'DUMP', 'PACKAGE_USAGE_STATS')) # the three lines that the page shows
def file(name): return sh(f'cat /data/data/{PKG}/files/{name} 2>/dev/null')
def lr_files(): return sh(f'ls -l /data/data/{PKG}/files')

APPS = {'com.google.android.youtube': None, 'com.google.android.apps.maps': None, 'com.android.chrome': None, 'com.google.android.gm': None, 'com.google.android.apps.photos': None, 'com.google.android.deskclock': None, 'com.google.android.calendar': None}
def fill():
    """Opens some apps, one after another, as somebody who has been using the phone."""
    for p in APPS: sh(f'monkey -p {p} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1'); time.sleep(4)
    home(); time.sleep(4)
def alive(pkgs): l = sh('ps -A -o NAME').split(); return [p for p in pkgs if p in l]

# how the phone comes out of the box, written down to know at the end that nothing is left behind
KEYS = [('global', k) for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale', 'disable_window_blurs', 'adaptive_battery_management_enabled', 'app_standby_enabled', 'mobile_data_always_on', 'ble_scan_always_enabled', 'low_power')] + [('secure', 'long_press_timeout'), ('system', 'screen_off_timeout'), ('system', 'screen_brightness_mode'), ('system', 'peak_refresh_rate')]
def picture(): return {k: sh(f'settings get {t} {k}') for t, k in KEYS} | {'wifi_scan': sh('cmd wifi status | head -3').count('scanning is always available') and 'si' or 'no'}
# Android takes these two as on when nobody has written them
ON = {'adaptive_battery_management_enabled', 'app_standby_enabled'}
def worth(k, v): return 1.0 if k in ON and v in ('null', '') else number(v)
def apart(a, b): return {k: (a[k], b[k]) for k in a if a[k] != b[k] and not (a[k] in ('null', '') and b[k] in ('null', '')) and worth(k, a[k]) != worth(k, b[k])}

adb('root'); time.sleep(4); adb('wait-for-device') # only to look at its files and to prepare things: the app never has it
if 'ecosistema' in PARTS:
    part('Encima de la versión anterior')
    r = adb('install', '-r', os.environ['LR_ANTES'], timeout=180); ok('Success' in r, 'la anterior', r.strip()[-80:]); sh(f'appops set {PKG} WRITE_SETTINGS allow; settings put system screen_off_timeout 60000'); page('screen', 6); stop('screen.timeout.control', 4, 6); ok(until(lambda: system('screen_off_timeout') == '300000'), 'un cambio hecho con ella'); home(); kept = file('historial')
r = adb('install', '-r', APK, timeout=180); ok('Success' in r, 'instalar', r.strip()[-80:])
sh('settings put system screen_off_timeout 1800000; settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1; settings put global ble_scan_always_enabled 1; settings put global mobile_data_always_on 1; settings put secure long_press_timeout 400; settings put global hide_error_dialogs 1; svc power stayon false; svc power stayon true; cmd wifi set-scan-always-available enabled')
BEFORE = picture(); note(f'de fábrica: {BEFORE}'); sh('logcat -c')

PAGES = ['settings', 'optimize', 'ram', 'processes', 'services', 'cpu', 'gpu', 'flow', 'battery', 'storage', 'auto', 'diagnosis', 'compare', 'advanced', 'history', 'screen', 'sound', 'phone', 'search']
def tour(tag, wait=3.0):
    for p in PAGES:
        page(p, wait)
        if not ok(here() and pid() != '', f'{p}, {tag}'): shot(f'caida_{p}')
        else: shot(f'{tag}_{p}')

# ================================================================ nothing given
if 'basico' in PARTS:
    part('Sin ningún permiso')
    t = sh(f'am start -W -n {ACT}', timeout=90); note('arranque en frío (emulador, sin placa de video): ' + ' '.join(re.findall(r'TotalTime: \d+', t)))
    time.sleep(1.0); shot('encendido'); time.sleep(6); ok(here(), 'abre'); shot('inicio')
    ks = {k.id: k for k in look()}; w = ' | '.join(x for k in ks.values() for x in k.words)
    ram = next((k for k in look() if k.said.startswith('RAM: ')), None); real = meminfo() / 1048576
    m = re.search(r'RAM: ([\d,]+) (GB|MB)', words()); shown = float(m.group(1).replace(',', '.')) / (1 if m.group(2) == 'GB' else 1024) if m else None
    ok(True, 'la RAM del agujero se dice en voz alta', str(shown)) if shown else note('el número del agujero no está en el árbol de accesibilidad (está oculto a propósito): se compara en la página RAM')
    ok('dial.cpu' in ks and 'dial.ram' in ks, 'el tablero está', ', '.join(k for k in ks if k.startswith('dial.')))
    for d in ('ram', 'cpu', 'gpu', 'battery', 'storage'): note(f'  {d}: ' + ' / '.join(ks['dial.' + d].words) if 'dial.' + d in ks else f'  {d}: no a la vista')
    tour('nada')
    page(None, 3); find('rapido.caches'); shot('acciones_rapidas'); touch('rapido.compactar'); ok(find('permiso.ir', scroll=False) is not None, 'sin Shizuku, la acción rápida explica qué falta'); back()
    page(None, 3); touch('rapido.ram'); time.sleep(1.4); ok(find('pagina.ram', scroll=False) is not None, 'hacer lugar lleva a elegir qué cerrar')
    page('ram'); w = words(); a = re.search(r'([\d,]+) (GB|MB) \| disponibles de ([\d,]+) GB', w); real = meminfo() / 1048576
    v = float(a.group(1).replace(',', '.')) / (1 if a.group(2) == 'GB' else 1024) if a else None
    ok(v is not None and abs(v - real) < 0.35, 'la memoria disponible es la que dice el núcleo', f'app {v} GB, /proc {real:.2f} GB')
    ok('necesita el acceso avanzado' in w or 'acceso avanzado' in all_words(4), 'dice qué no puede hacer, y por qué'); 
    page('diagnosis', 1); ok(until(lambda: find('parte.checks', scroll=False) is not None or 'Lo que miré' in words(), 40), 'el diagnóstico funciona sin permisos'); shot('diagnostico_sin_permisos'); note('  ' + all_words(8)[:900])
    page('flow'); before = glob('window_animation_scale'); stop('flow.window.control', 2, 6); time.sleep(1)
    ok(glob('window_animation_scale') == before and find('permiso.ir', scroll=False) is not None, 'sin permiso no cambia nada, y lo explica'); shot('permiso_fijo')
    touch('permiso.ir', scroll=False); time.sleep(1.5); ok(find('pagina.advanced', scroll=False) is not None, 'lleva a cómo se da'); shot('como_se_da')
    page('processes', 3); touch('cuales.1', scroll=False); time.sleep(1.5); w = words(); shot('instaladas'); many = len(sh('pm list packages').splitlines()); own = len(sh('pm list packages -3').splitlines()); m = re.search(r'(\d+) las? instalaste vos y (\d+) vinieron', w)
    ok(m is not None and abs(int(m.group(1)) + int(m.group(2)) - many) <= 1, 'todas las apps instaladas, sin ningún permiso', f'app {m.group() if m else w[:120]}; Android {many}, {own} de la persona')
    page(); time.sleep(3); p = pid(); u, w = spent(p, 30); note(f'inicio a la vista, quieto: {u:.2f} % de un núcleo, dibujando sin placa de video ({w})'); page('history'); p = pid(); u, w = spent(p, 20); note(f'una página quieta: {u:.2f} % ({w})')
    home(); time.sleep(5); p = pid(); a = cpu(p) or 0; time.sleep(20); b = (cpu(p) or a) if pid() == p else a; ok(b - a <= 2, 'fuera de la vista no gasta procesador', f'{(b - a) * 10} ms en 20 s')
    ok('ServiceRecord' not in sh(f'dumpsys activity services {PKG}'), 'y no deja ningún servicio')

def game():
    """An app without a line of code that says that it is a game: its only screen is the empty one of Android."""
    H = os.environ['ANDROID_HOME']; last = lambda l: max(l, key=lambda f: [int(x) for x in re.findall(r'\d+', os.path.relpath(f, H))]); d = tempfile.mkdtemp(); run = lambda *a: subprocess.run(a, capture_output=True, text=True)
    b = last(files(f'{H}/build-tools/*')); jar = last(files(f'{H}/platforms/android-*/android.jar'))
    open(f'{d}/AndroidManifest.xml', 'w').write('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.prueba.juego"><application android:label="Juego de prueba" android:hasCode="false" android:appCategory="game"><activity android:name="android.app.Activity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>')
    said = [run(f'{b}/aapt2', 'link', '-I', jar, '--manifest', f'{d}/AndroidManifest.xml', '--min-sdk-version', '33', '--target-sdk-version', '34', '-o', f'{d}/a.apk'),
            run('keytool', '-genkeypair', '-keystore', f'{d}/k', '-storepass', 'prueba', '-keypass', 'prueba', '-alias', 'a', '-keyalg', 'RSA', '-dname', 'CN=prueba'), run(f'{b}/apksigner', 'sign', '--ks', f'{d}/k', '--ks-pass', 'pass:prueba', f'{d}/a.apk')]
    return adb('install', '-r', f'{d}/a.apk', timeout=120) + ' '.join((r.stdout + r.stderr)[-200:] for r in said if r.returncode)

# ================================================================ what stayed behind
if 'archivos' in PARTS:
    part('Lo que quedó de más (con el acceso a todos los archivos: no necesita Shizuku)')
    D, L = '/sdcard/Download', '/data/media/0/Download'; GONE = 'com.app.que.ya.no.esta'
    sh(f'appops set --uid {PKG} MANAGE_EXTERNAL_STORAGE deny'); page('storage', 4); ok(find('falta.files') is not None, 'sin el permiso, lo dice'); shot('restos_sin_permiso')
    sh(f'mkdir -p {D} /sdcard/Android/media/{GONE}/cosas /sdcard/MIUI/debug_log /sdcard/Documents'); adb('push', APK, f'{D}/LR-Optimizer-viejo.apk', timeout=90); adb('push', SHI_APK, f'{D}/otra-app.apk', timeout=90)
    sh(f'head -c 30000000 /dev/zero > {D}/pelicula.mp4.crdownload; head -c 9000000 /dev/zero > {D}/en-curso.crdownload; head -c 5000000 /dev/zero > /sdcard/Android/media/{GONE}/cosas/a.bin; head -c 7000000 /dev/zero > /sdcard/Android/media/{GONE}/b.bin; head -c 2000000 /dev/zero > /sdcard/MIUI/debug_log/informe.zip; echo x > /sdcard/Documents/tesis.pdf; echo x > {D}/foto.jpg; echo x > {D}/notas.txt; touch -t 202601010000 {L}/pelicula.mp4.crdownload')
    sh('content call --uri content://media --method scan_volume --arg external_primary', timeout=120); time.sleep(3)
    sh(f'appops set --uid {PKG} MANAGE_EXTERNAL_STORAGE allow'); page('storage', 7); find('papelera.mandar'); shot('restos')
    for k in ('installer', 'half', 'orphan', 'report'): x = find(f'resto.{k}'); ok(x is not None, f'encuentra: {k}', ' / '.join(x.words) if x else '')
    page('storage', 6); touch('resto.installer'); time.sleep(0.8); x = find('resto.LR-Optimizer-viejo.apk'); y = find('resto.otra-app.apk'); shot('restos_instaladores')
    ok(x is not None and any('la misma versión' in t for t in x.words), 'dice que ese instalador ya cumplió', ' / '.join(x.words) if x else ''); ok(y is not None and any('no está instalada' in t for t in y.words), 'y que el otro no', ' / '.join(y.words) if y else '')
    page('storage', 6); touch('resto.half'); time.sleep(0.8); w = all_words(8); ok('pelicula.mp4.crdownload' in w and 'en-curso' not in w, 'una descarga de hoy no es un resto'); ok(not any(x in w for x in ('tesis.pdf', 'foto.jpg', 'notas.txt')), 'los documentos y las fotos no aparecen')
    size = sh(f'md5sum {D}/LR-Optimizer-viejo.apk').split()[0]
    page('storage', 6); touch('resto.installer'); time.sleep(0.8); touch('resto.LR-Optimizer-viejo.apk'); touch('resto.orphan'); time.sleep(0.8); touch(f'resto.{GONE}'); touch('papelera.mandar'); time.sleep(0.6); shot('restos_seguro'); touch('seguro.si', scroll=False); o = outcome(60); shot('a_la_papelera'); note(f'  {o}'); done()
    l = sh(f'ls -A {D}; find /sdcard/Android/media/{GONE} -type f'); ok('\nLR-Optimizer-viejo.apk' not in '\n' + l and '.trashed-' in l and 'otra-app.apk' in l, 'va a la papelera de Android, y solo lo elegido', ' '.join(l.split())[:260])
    page('storage', 6); touch('papelera'); time.sleep(0.8); shot('papelera'); touch('recuperar.LR-Optimizer-viejo.apk'); o = outcome(40); note(f'  {o}'); done(); ok(sh(f'md5sum {D}/LR-Optimizer-viejo.apk').split()[0] == size, 'se recupera igual a como estaba')
    page('storage', 6); touch('papelera'); time.sleep(0.8); touch('papelera.vaciar'); time.sleep(0.6); shot('vaciar_seguro'); touch('seguro.si', scroll=False); o = outcome(40); note(f'  {o}'); done()
    l = sh(f'find /sdcard/Android/media/{GONE} -type f; ls -A {D}'); ok('.trashed-' not in l and 'a.bin' not in l and 'LR-Optimizer-viejo.apk' in l and 'otra-app.apk' in l, 'vaciar borra lo que estaba en la papelera y nada más', ' '.join(l.split())[:260])
    ok(sh('cat /sdcard/Documents/tesis.pdf') == 'x' and sh(f'cat {D}/notas.txt') == 'x', 'los documentos siguen ahí')
    page('history'); touch('tipo.2', scroll=False); time.sleep(0.8); ok('papelera' in words(), 'queda en el historial'); shot('historial_archivos')
    page('diagnosis', 14); note('  ' + ' '.join(x for x in all_words(8).split(' | ') if 'archivos' in x.lower())[:300])
    G = 'dev.prueba.juego'; sh(f'pm uninstall {G}; mkdir -p /sdcard/Android/media/{G}; head -c 3000000 /dev/zero > /sdcard/Android/media/{G}/partida.bin'); scan = lambda: (sh('content call --uri content://media --method scan_volume --arg external_primary', timeout=120), time.sleep(3))
    scan(); page('storage', 6); touch('resto.orphan'); time.sleep(0.8); ok(find(f'resto.{G}', times=5) is not None, 'sin la app, su carpeta es un resto'); p = pid(); r = game(); ok('Success' in r, 'y con LR abierto llega la app', r.strip()[-160:] if 'Success' not in r else ''); scan(); page('storage', 6); x = find('resto.orphan', times=5); x and tap(x); time.sleep(0.8); w = all_words(8); shot('app_que_llega'); ok(pid() == p and G not in w, 'su carpeta deja de serlo en el acto, sin reiniciar LR')
    page('processes', 4); page(f'app:{G}', 5); w = words(); ok('Juego de prueba' in w, 'y LR ya sabe cómo se llama', w[:120]); sh(f'pm uninstall {G}; rm -rf /sdcard/Android/media/{G}')
    sh(f'rm -rf {D}/LR-Optimizer-viejo.apk {D}/otra-app.apk {D}/*.crdownload {D}/foto.jpg {D}/notas.txt /sdcard/Documents/tesis.pdf /sdcard/MIUI /sdcard/Android/media/{GONE}; appops set --uid {PKG} MANAGE_EXTERNAL_STORAGE default')

# ================================================================ what is given once
if 'fijo' in PARTS:
    part('Datos de uso, y los permisos que se dan una vez (sin Shizuku)')
    sh(f'appops set {PKG} GET_USAGE_STATS allow; appops set {PKG} WRITE_SETTINGS allow'); fill()
    page('processes', 5); shot('procesos_por_uso'); w = words(); ok('a la vista' in w, 'sin acceso avanzado, los muestra por uso', w[:160])
    page('storage', 4); ok(until(lambda: 'datos' in all_words(3), 40), 'cuánto ocupa cada app'); shot('almacenamiento')
    page('advanced', 4); w = all_words(4); ok(all(f'pm grant {PKG} android.permission.{p}' in w for p in ('WRITE_SECURE_SETTINGS', 'DUMP', 'PACKAGE_USAGE_STATS')), 'la página muestra las tres líneas'); sh(GIVE)
    page('services', 6); w = words(); shot('servicios'); ok('servicios en marcha' in w, 'con DUMP propio lee los servicios, sin Shizuku', re.search(r'\d+ servicios en marcha, de \d+ apps', w).group() if 'servicios en marcha' in w else w[:200])
    page('processes', 6); w = words(); shot('procesos_promedio'); ok('Sin Shizuku en marcha' in w or 'sin Shizuku en marcha' in w, 'y quién está en marcha', w[:200])
    page('battery', 9); shot('bateria_fijos'); ok(find('sensores') is not None, 'los sensores de temperatura, sin Shizuku'); w = all_words(12); ok('solo se lo dice' not in w, 'y el gasto de cada app', (re.findall(r'(?:Gasto|Cuánto gastó|todavía no calculó)[^|]*', w) or [''])[0][:160])
    page('flow'); stop('flow.window.control', 2, 6); ok(until(lambda: number(glob('window_animation_scale')) == 0.5), 'animación de ventanas, con el dedo', glob('window_animation_scale')); shot('fluidez')
    three = lambda: [number(glob(k)) for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale')]
    for i, (name, v) in ((1, ('Equilibrada', [0.75, 0.75, 1.0])), (2, ('Fluida', [1.0, 1.0, 1.0])), (0, ('Rápida', [0.5, 0.5, 1.0]))): touch(f'sensacion.{i}'); ok(until(lambda: three() == v), f'interfaz {name}', str(three()))
    shot('fluidez_rapida')
    stop('flow.hold.control', 1, 6); ok(until(lambda: secure('long_press_timeout') == '300'), 'toque largo', secure('long_press_timeout'))
    touch('flow.blur'); ok(until(lambda: glob('disable_window_blurs') == '1'), 'desenfoque apagado', glob('disable_window_blurs')); touch('flow.blur'); ok(until(lambda: glob('disable_window_blurs') in ('null', '0')), 'y encendido', glob('disable_window_blurs'))
    page('battery'); touch('radio.data'); ok(until(lambda: glob('mobile_data_always_on') == '0'), 'datos móviles siempre listos', glob('mobile_data_always_on'))

    part('Perfiles')
    page('optimize'); shot('perfiles'); touch('perfil.max'); time.sleep(2); shot('perfil_max_antes'); note('  ' + all_words(5)[:900])
    page('optimize'); touch('perfil.max'); time.sleep(1.5); touch('aplicar.max'); o = outcome(); shot('perfil_max_resultado'); note(f'  {o}')
    now = picture(); ok(o is not None and 'MAX' in o, 'el perfil MAX dice qué hizo')
    want = {'window_animation_scale': 0.5, 'transition_animation_scale': 0.5, 'animator_duration_scale': 1.0, 'long_press_timeout': 300, 'ble_scan_always_enabled': 0, 'mobile_data_always_on': 0}
    bad = {k: now[k] for k, v in want.items() if number(now[k]) != v}; ok(not bad, 'y Android tiene cada valor; lo que la persona ya tenía más rápido que MAX, queda', str(bad or {k: now[k] for k in want}))
    w = words(); shot('perfil_max_falta'); ok('Falta' in w, 'lo que no pudo hacer, lo dice', w[:400]); done()
    page('flow'); stop('flow.transition.control', 4, 6); ok(until(lambda: number(glob('transition_animation_scale')) == 1.0), 'la persona mueve una a mano', glob('transition_animation_scale'))
    page('optimize'); touch('perfil.balanced'); time.sleep(1.5); touch('aplicar.balanced'); o = outcome(); done(); now = picture()
    ok(number(now['window_animation_scale']) == 0.75 and number(now['transition_animation_scale']) == 0.75, 'EQUILIBRADO', f"{now['window_animation_scale']} {now['transition_animation_scale']}")
    ok(now['mobile_data_always_on'] == '0' and secure('long_press_timeout') == '300', 'lo que el perfil no pide vuelve a como lo tenía la persona', f"datos {now['mobile_data_always_on']}, toque {secure('long_press_timeout')}, bluetooth {now['ble_scan_always_enabled']}")
    page('optimize'); touch('perfil.saver'); time.sleep(1.5); touch('aplicar.saver'); o = outcome(); shot('ahorro'); note(f'  {o}'); done(); now = picture()
    ok(now['screen_off_timeout'] == '30000' and now['low_power'] == '1' and now['disable_window_blurs'] == '1', 'AHORRO', str({k: now[k] for k in ('screen_off_timeout', 'low_power', 'disable_window_blurs', 'screen_brightness_mode')}))
    sh('settings put system screen_off_timeout 1800000')
    page('optimize'); touch('perfil.gaming'); time.sleep(1.5); touch('aplicar.gaming'); o = outcome(); note(f'  {o}'); done(); ok(glob('low_power') == '0', 'GAMING apaga el ahorro', glob('low_power'))
    page('optimize'); touch('perfil.sacar'); o = outcome(); done(); note(f'  sin perfil: {o}'); now = picture()
    ok(number(now['window_animation_scale']) == 0.5 and secure('long_press_timeout') == '300', 'sacar el perfil devuelve lo que había antes de ponerlo', f"{now['window_animation_scale']} {secure('long_press_timeout')}")
    page('history'); shot('historial'); g = next((k for k in look() if k.id.startswith('abrir.')), None); ok(g is not None, 'el historial junta los cambios de cada perfil')
    page('optimize'); touch('perfil.custom'); time.sleep(1.5); touch('pieza.flow.window'); time.sleep(0.6); touch('opcion.flow.window.1'); time.sleep(0.8); touch('pieza.radio.ble'); time.sleep(0.5); touch('opcion.radio.ble.2'); time.sleep(1); shot('personalizado'); touch('aplicar.custom'); o = outcome(); note(f'  {o}'); done()
    ok(number(glob('window_animation_scale')) == 0.0 and glob('ble_scan_always_enabled') == '0', 'PERSONALIZADO', f"{glob('window_animation_scale')} {glob('ble_scan_always_enabled')}")

    part('Diagnóstico con más permisos, y restaurar')
    page('diagnosis', 1); ok(until(lambda: 'Lo que miré' in all_words(6), 60), 'termina'); page('diagnosis', 14); shot('diagnostico'); note('  ' + all_words(9)[:1500])
    page('advanced'); shot('avanzado'); k = touch('restaurar'); time.sleep(0.6); shot('restaurar_seguro'); touch('seguro.si', scroll=False); o = outcome(90); shot('restaurado'); note(f'  {o}'); done()
    d = apart(BEFORE, picture()); d.pop('screen_off_timeout', None); ok(not d, 'restaurar deja todo como antes de LR', str(d)); sh('settings put system screen_off_timeout 1800000')

# ================================================================ Shizuku
def start_shizuku():
    base = os.path.dirname(sh(f'pm path {SHI}').split(':', 1)[-1]); sh('pkill -f shizuku_server'); time.sleep(1); sh(f'su 2000 {base}/lib/x86_64/libshizuku.so', timeout=40); time.sleep(4)
    return 'shizuku_server' in sh('ps -A -o NAME')
if 'shizuku' in PARTS:
    part('Con Shizuku de verdad')
    note('Shizuku: ' + adb('install', '-r', SHI_APK).strip().split('\n')[-1]); ok(start_shizuku(), 'Shizuku corre como ADB')
    sh(f'pm revoke {PKG} android.permission.WRITE_SECURE_SETTINGS; pm revoke {PKG} android.permission.DUMP; pm revoke {PKG} android.permission.PACKAGE_USAGE_STATS; appops set {PKG} GET_USAGE_STATS allow'); time.sleep(1)
    page('advanced', 4); shot('shizuku_sin_permiso'); touch('shizuku.permiso'); time.sleep(3); shot('shizuku_dialogo')
    k = next((k for t in ('Allow all the time', 'Permitir siempre') for k in [find(text=t, scroll=False)] if k), None); tap(k) if k else ok(False, 'el diálogo de Shizuku'); time.sleep(2)
    page('advanced', 4); ok('Listo' in all_words(5), 'LR tiene permiso de Shizuku'); page('advanced', 3); touch('fijar'); o = outcome(); shot('fijados'); note(f'  {o}'); done()
    g = sh(f'dumpsys package {PKG} | grep -E "WRITE_SECURE_SETTINGS|permission.DUMP"'); ok(g.count('granted=true') >= 2, 'se da a sí misma los permisos que quedan', ' '.join(g.split())[:160])
    fill(); tour('todo', 4.5)

    part('Memoria: cerrar y compactar, medido desde afuera')
    page('ram', 7); shot('ram_con_shizuku'); w = all_words(9); note('  ' + w[:1200])
    real = {}
    for l in sh('for p in /proc/[0-9]*; do n=$(tr "\\0" " " < $p/cmdline 2>/dev/null | cut -d" " -f1); a=$(grep RssAnon $p/status 2>/dev/null | tr -dc 0-9); s=$(grep VmSwap $p/status 2>/dev/null | tr -dc 0-9); [ -n "$a" ] && echo "$n $((a + s))"; done').splitlines():
        a = l.split()
        if len(a) == 2: k = a[0].split(':')[0]; real[k] = real.get(k, 0) + int(a[1])
    m = re.search(r'YouTube \| [^|]*\| ([\d,]+) (MB|GB)', w)
    if m: v = float(m.group(1).replace(',', '.')) * (1024 if m.group(2) == 'GB' else 1); r_ = real.get('com.google.android.youtube', 0) / 1024; ok(abs(v - r_) < max(40, r_ * 0.35), 'la memoria de una app es la que dice /proc', f'YouTube: app {v:.0f} MB, /proc {r_:.0f} MB')
    page('ram', 7); can = [k.id[7:] for k in look() if k.id.startswith('cerrar.')]; find('cerrar'); can = sorted(set(can + [k.id[7:] for k in look() if k.id.startswith('cerrar.')])); note(f'  propone: {can}')
    ok(not set(can) & {'com.google.android.apps.nexuslauncher', 'com.android.systemui', 'com.google.android.gms', PKG, 'com.google.android.inputmethod.latin'}, 'no propone nada de lo que hace andar al teléfono')
    def choose():
        """With room to spare the app proposes and does not choose: a person would."""
        page('ram', 7)
        for _ in range(6):
            ks = [k for k in look() if k.id.startswith('cerrar.')]
            off = [k for k in ks if not k.on and k.box[3] < 1290]
            for k in off: tap(k)
            if find('cerrar', scroll=False) is not None and not off: return
            if not off: sh('input swipe 305 1000 305 700 260'); time.sleep(0.8)
    if can:
        choose(); was = alive(can); k = find('compactar')
        if k is not None and k.enabled:
            a = meminfo(); tap(k); o = outcome(120); b = meminfo(); shot('compactado'); note(f'  compactar: {o}'); done(); time.sleep(1); ok(set(alive(can)) == set(was), 'compactar no cierra ninguna', f'{len(was)} antes, {len(alive(can))} después; desde afuera {a // 1024} → {b // 1024} MB')
        else: w = words(); shot('ya_compactadas'); ok('Android ya lo hizo solo' in w, 'no ofrece compactar lo que Android ya comprimió', (re.findall(r'en estas queda poco[^.]*', w) or [w[-300:]])[0])
        choose(); touch('cerrar'); o = outcome(60); shot('cerrado'); note(f'  cerrar: {o}'); a2 = alive(can); done(); ok(o is not None and len(a2) < len(was), 'cerrar las termina de verdad', f'vivas {len(was)} → {len(a2)} {a2}')
        time.sleep(80); note(f'  un minuto y medio después volvieron solas: {[p for p in alive(can) if p not in a2]}; aprendido: {file("vueltas")!r}')
    page(None, 5); touch('rapido.compactar'); o = outcome(120); shot('compactar_desde_el_inicio'); note(f'  desde el inicio: {o}'); done(); ok(o is not None and ('compactada' in o or 'No hace falta' in o), 'compactar desde el inicio, si hay qué')
    page(None, 4); touch('rapido.caches'); ok(find('seguro.si', scroll=False) is not None, 'liberar cachés pregunta antes'); back()
    page('processes', 6); shot('procesos_todos'); page('cpu', 7); shot('cpu_con_apps'); note('  ' + all_words(6)[:700])

    part('Una app')
    A = 'com.google.android.apps.maps'; sh(f'monkey -p {A} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1'); time.sleep(5); home(); time.sleep(2)
    loose = lambda: int(sh(f'grep RssAnon /proc/{pid(A)}/status | tr -dc 0-9') or 0) // 1024
    page(f'app:{A}', 7); k = find('app.compactar'); p0, l0, f0 = pid(A), loose(), meminfo() // 1024
    if ok(k is not None and k.enabled, 'una app recién dejada se puede compactar', f'{l0} MB sueltos'): tap(k); o = outcome(60); l1, f1 = loose(), meminfo() // 1024; shot('compactada'); done(); ok(pid(A) == p0 and l1 < l0 * 0.6, 'se comprime y sigue abierta', f'sueltos {l0} → {l1} MB; disponible, desde afuera {f0} → {f1} MB · {o}')
    page(f'app:{A}', 7); shot('app'); note('  ' + all_words(12)[:1500])
    page(f'app:{A}', 5); touch(f'app:{A}:back'); ok(until(lambda: 'ignore' in sh(f'cmd appops get {A} RUN_ANY_IN_BACKGROUND')), 'restringir', sh(f'cmd appops get {A} RUN_ANY_IN_BACKGROUND')[:80]); shot('app_restringida'); touch(f'app:{A}:back', scroll=False); ok(until(lambda: 'ignore' not in sh(f'cmd appops get {A} RUN_ANY_IN_BACKGROUND')), 'y permitir')
    touch(f'app:{A}:doze'); ok(until(lambda: A in sh('dumpsys deviceidle whitelist')), 'batería sin restricciones'); touch(f'app:{A}:doze', scroll=False); ok(until(lambda: A not in sh('dumpsys deviceidle whitelist')), 'y con ellas')
    touch(f'app:{A}:live'); time.sleep(0.5); shot('desactivar_seguro'); touch('seguro.si', scroll=False); ok(until(lambda: A in sh('pm list packages -d')), 'desactivar'); sh('input swipe 305 400 305 1200 200'); time.sleep(1.5); w = words(); shot('desactivada'); ok('Desactivada' in w and '| Abrir |' not in w, 'y la página lo dice enseguida')
    touch(f'app:{A}:live'); ok(until(lambda: A not in sh('pm list packages -d')), 'y volver a activarla'); sh('input swipe 305 400 305 1200 200'); ok(until(lambda: 'Abrir' in words()), 'y se la puede abrir otra vez')
    sh(f'cmd package compile --reset {A}', timeout=90)
    def state(): return re.search(rf'\[{re.escape(A)}\]\s+path: \S+\s+\S+: \[status=([\w-]+)\]', sh('dumpsys package dexopt'))
    s0 = state(); page(f'app:{A}', 5); touch('app.preparar'); o = outcome(260); shot('preparada'); s1 = state(); note(f'  {o}'); done(); ok(s1 is not None and s1.group(1) == 'speed', 'preparar una app', f'{s0.group(1) if s0 else None} → {s1.group(1) if s1 else None}')
    touch('app.medir'); time.sleep(0.5); touch('seguro.si', scroll=False); o = outcome(90); shot('apertura'); note(f'  {o}'); ok(o is not None and 'ms' in o and here(), 'medir la apertura, y volver a LR'); done()
    touch('app.detener'); time.sleep(0.5); touch('seguro.si', scroll=False); o = outcome(30); note(f'  {o}'); ok(pid(A) == '', 'detener'); done()
    B = 'com.android.settings'; page(f'app:{B}', 5); touch('app.cuadros'); time.sleep(4); ok(front() == B, 'contar los cuadros abre la app', front())
    for _ in range(5): sh('input swipe 305 1000 305 400 300; input swipe 305 400 305 1000 300')
    page(f'app:{B}', 5); touch('app.cuadros'); o = outcome(40); ok(o is not None and re.search(r'\d+ cuadros', o) is not None, 'y al volver dice cómo fueron', str(o)); done()
    page(f'app:{A}', 5); touch('proteger'); time.sleep(1); ok(f'<string>{A}</string>' in sh(f'cat /data/data/{PKG}/shared_prefs/optimizer.xml'), 'proteger'); touch('proteger', scroll=False)
    page('app:com.android.systemui', 5); shot('app_vital'); w = all_words(6); ok('proteger' not in w and 'segundo plano' not in w.lower() and 'para funcionar' in w, 'a una parte del teléfono no le ofrece nada')
    page('storage', 9); a = sh('df /data | tail -1').split()[3]; touch('caches'); time.sleep(0.5); shot('caches_seguro'); touch('seguro.si', scroll=False); o = outcome(120); note(f'  {o} · desde afuera {int(a) // 1024} → {int(sh("df /data | tail -1").split()[3]) // 1024} MB libres'); ok(o is not None, 'liberar cachés'); done()
    page('battery', 5); touch('radio.wifi'); s = sh('cmd wifi status'); note('  búsqueda con Wi‑Fi apagado: ' + ' '.join(l for l in s.splitlines() if 'scan' in l.lower())[:160]); shot('antenas')
    page('advanced'); touch('restaurar'); time.sleep(0.6); touch('seguro.si', scroll=False); o = outcome(90); note(f'  {o}'); done(); d = apart(BEFORE, picture()); d.pop('screen_off_timeout', None); ok(not d, 'restaurar deja todo como antes', str(d))
    link = lambda: [l for l in sh('ps -A -o NAME').split() if l == f'{PKG}:link']; page('ram', 8); there = link(); home(); time.sleep(45); ok(there and not link(), 'con RAM abierta y la app fuera de la vista, el proceso con permisos de ADB se va solo', f'{there} → {link()}')

# ================================================================ what each thing is worth
def median(v): v = sorted(x for x in v if x); return v[len(v) // 2] if v else None
def cold(p):
    """ms until the first screen of an app that was not there, as Android counts them."""
    c = sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}').splitlines()[-1]; sh(f'am force-stop {p}'); time.sleep(1.5)
    s = sh(f"am start -W -n '{c}'", timeout=60); m = re.search(r'TotalTime: (\d+)', s); time.sleep(2.5); home() # some names have a $
    return int(m.group(1)) if m and 'LaunchState: COLD' in s else None
def moves():
    """ms that each change of screen was in motion, as the window manager counts them."""
    out = []
    for l in adb('logcat', '-d', '-v', 'raw', '-s', 'WindowManager:V').splitlines():
        if 'Finish Transition' in l and (a := re.search(r' sent=([\d.]+)ms', l)) and (b := re.search(r' finished=([\d.]+)ms', l)): out.append(round(float(b.group(1)) - float(a.group(1))))
    return out
def profiles(): page('optimize'); ok(until(lambda: any(k.id == 'perfil.max' for k in look()), 25), 'la página de perfiles está') or shot('sin_perfiles')
def without():
    profiles()
    if find('perfil.sacar', scroll=False): touch('perfil.sacar', scroll=False); outcome(); done()
def using_max(): profiles(); touch('perfil.max'); time.sleep(1.5); k = find('aplicar.max'); k and k.enabled and (tap(k), outcome(), done())
if 'medir' in PARTS:
    part('Antes y después, medido desde afuera (emulador sin placa de video: vale uno contra otro, no como tiempo del teléfono)')
    if 'shizuku_server' not in sh('ps -A -o NAME'): note('Shizuku: ' + adb('install', '-r', SHI_APK).strip().split('\n')[-1]); start_shizuku()
    sh(GIVE + f'pm grant {PKG} moe.shizuku.manager.permission.API_V23; appops set {PKG} GET_USAGE_STATS allow; appops set {PKG} WRITE_SETTINGS allow')
    some = ['com.google.android.deskclock', 'com.google.android.calendar', 'com.android.settings']; got, moved, room = {}, {}, {}
    for turn in range(4):
        for name, go in (('sin perfil', without), ('max', using_max)):
            go(); home(); sh(f'am force-stop {PKG}'); time.sleep(3) # LR itself is not part of what is measured
            s = number(glob('transition_animation_scale')), secure('long_press_timeout'); ok(s == ((0.5, '350') if name == 'max' else (1.0, '400')), f'vuelta {turn + 1}, {name}: Android tiene lo que se va a medir', f'transiciones a {s[0]}x, toque largo {s[1]} ms')
            room.setdefault(name, []).append(meminfo() // 1024)
            for p in some: got.setdefault(name, {}).setdefault(p, []).extend([cold(p), cold(p)])
            sh('am start -W -a android.settings.SETTINGS'); time.sleep(2); sh('logcat -c')
            for a in ('DISPLAY', 'SOUND', 'DISPLAY'): sh(f'am start -W -a android.settings.{a}_SETTINGS'); time.sleep(1.6); sh('input keyevent 4'); time.sleep(1.6)
            moved.setdefault(name, []).extend(moves()); home()
    scale = [number(glob(k)) for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale')]; note(f'  con MAX puesto, las escalas de Android son {scale}')
    for name in moved: note(f'  pasar de una pantalla a otra, {name}: {median(moved[name])} ms de movimiento (mediana de {len(moved[name])}: {sorted(moved[name])})')
    a, b = median(moved.get('sin perfil', [])), median(moved.get('max', [])); ok(a is not None and b is not None and b < a * 0.75, 'con MAX, cada cambio de pantalla se mueve menos tiempo', f'{a} → {b} ms')
    for p in some: note(f"  abrir {p.split('.')[-1]} desde cero, {len(got['max'][p])} veces de cada lado: sin perfil {median(got['sin perfil'][p])} ms, MAX {median(got['max'][p])} ms ({got['sin perfil'][p]} / {got['max'][p]})")
    note(f'  RAM disponible, en MB: {room}')
    for A in ('com.google.android.youtube', 'com.google.android.apps.photos'):
        sh(f'cmd package compile --reset {A}', timeout=120); raw = [cold(A) for _ in range(6)]; page(f'app:{A}', 5); touch('app.preparar'); o = outcome(400); done()
        page(f'app:{A}', 5); touch('app.medir'); time.sleep(0.5); touch('seguro.si', scroll=False); own = outcome(90); ok(own is not None and ' ms' in own, f"LR mide cuánto tarda {A.split('.')[-1]}", str(own)); done(); home(); sh(f'am force-stop {PKG}'); time.sleep(3)
        ready = [cold(A) for _ in range(6)]; note(f"  abrir {A.split('.')[-1]} desde cero: sin preparar {median(raw)} ms {raw}, preparada por LR {median(ready)} ms {ready} · {o}")
    without()

# ================================================================ what LR Settings did, each way back, and what was left to try
def slide(tag, to, frm):
    """The finger, along a slider: from where its knob is to another place, both 0..1. The knob does not reach the ends of the box."""
    k = find(tag); inset = 20
    if k is None: ok(False, f'encontrar {tag}'); return
    x = lambda p: int(k.box[0] + inset + (k.box[2] - k.box[0] - 2 * inset) * p)
    sh(f'input swipe {x(frm)} {k.mid[1]} {x(to)} {k.mid[1]} 500'); time.sleep(1.2)
def volume(stream): m = re.search(r'volume is (\d+)', sh(f'cmd media_session volume --stream {stream} --get')); return int(m.group(1)) if m else None
def ringer(): m = re.search(r'mode \(external\) = (\w+)', sh('dumpsys audio')); return m.group(1) if m else ''
def text_of(tag): k = find(tag); return ' '.join(k.words) if k else ''
def write(q):
    k = find('escribir', scroll=False)
    if k: tap(k)
    sh('input keycombination 113 29; input keyevent 67'); sh(f"input text '{q}'"); time.sleep(1.6)
def tone(tag, key, what):
    """Chooses another sound of the list, the last one in sight, and looks whether Android has it."""
    old = system(key); touch(tag); time.sleep(1.5); seen = [k for k in look() if k.text and 640 < k.box[1] < 1180 and k.text not in ('Ninguno', 'Otro sonido', 'Usar este', what)]
    if not ok(len(seen) > 2, f'lista de {what}'): back(); return old
    tap(seen[-1]); touch('tonos.usar', scroll=False); ok(until(lambda: system(key) != old), what, f'{seen[-1].text}: {old[-24:]} → {system(key)[-40:]}'); return old
if 'ajustes' in PARTS:
    part('Pantalla: lo que hacía LR Settings')
    sh('settings put system screen_brightness 100; settings put system screen_brightness_mode 0; settings put system screen_off_timeout 60000; settings put system font_scale 1.0; settings put system accelerometer_rotation 0; settings put system sound_effects_enabled 1; cmd media_session volume --stream 3 --set 5; cmd media_session volume --stream 4 --set 5')
    page('screen', 4); shot('pantalla_sin_permiso'); ok(find('falta', scroll=False) is not None, 'dice que falta un permiso'); touch('screen.auto'); ok(find('permiso.ir', scroll=False) is not None, 'explica el permiso antes de pedirlo'); ok(system('screen_brightness_mode') == '0', 'sin permiso no cambia nada')
    touch('permiso.ir', scroll=False); time.sleep(1.5); ok(front() == 'com.android.settings', 'lleva a la pantalla de Android', front()); sh(f'appops set {PKG} WRITE_SETTINGS allow'); back(); here() or page('screen', 3); ok(until(lambda: find('falta', scroll=False) is None), 'al volver, ya no falta')
    page('screen', 3); slide('screen.brightness.control', 0.85, 0.62); v = number(system('screen_brightness')); ok(v is not None and v > 120, 'el brillo sube con el dedo', f'100 → {v}'); stop('screen.brightness.control', 1, 5); v = number(system('screen_brightness')); ok(v is not None and 2 < v < 25, 'y con un toque va a donde se tocó', f'{v}')
    sh('settings put system screen_brightness 255'); ok(until(lambda: '100 %' in text_of('screen.brightness'), 12), 'un cambio hecho afuera se ve al instante', f"{text_of('screen.brightness')} · Android dice {system('screen_brightness')}"); touch('screen.auto'); ok(until(lambda: system('screen_brightness_mode') == '1'), 'brillo automático'); touch('screen.auto'); ok(until(lambda: system('screen_brightness_mode') == '0'), 'y de vuelta')
    stop('screen.timeout.control', 4, 6); ok(until(lambda: system('screen_off_timeout') == '300000'), 'apagar la pantalla a los 5 minutos', system('screen_off_timeout')); touch('screen.rotation'); ok(until(lambda: system('accelerometer_rotation') == '1'), 'girar la pantalla'); time.sleep(1.2); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0')
    p = pid(); stop('screen.font.control', 2, 5); ok(until(lambda: number(system('font_scale')) == 1.15), 'letra grande', system('font_scale')); time.sleep(1.5); shot('letra_grande'); ok(pid() == p and here(), 'la app sigue en su lugar al cambiar la letra'); stop('screen.font.control', 1, 5); ok(until(lambda: number(system('font_scale')) == 1.0), 'letra normal', system('font_scale'))

    part('Sonido')
    page('sound', 4); shot('sonido'); slide('sound.media.control', 0.9, 5 / 15); v = volume(3); ok(v is not None and v >= 11, 'volumen multimedia', f'5 → {v}')
    a = volume(4); k = find('sound.alarm.control'); k and sh(f'input tap {k.box[2] - 24} {k.mid[1]}'); time.sleep(1.2); ok(volume(4) != a, 'volumen de alarmas', f'{a} → {volume(4)}')
    a = volume(2); slide('sound.ring.control', 0.15, 0.6); ok(volume(2) != a, 'volumen de llamadas', f'{a} → {volume(2)}'); a = volume(5); stop('sound.notice.control', 3, 8); ok(until(lambda: volume(5) == 3), 'volumen de notificaciones', f'{a} → {volume(5)}'); a = volume(0); slide('sound.call.control', 0.95, 0.5); ok(volume(0) != a, 'volumen en llamada', f'{a} → {volume(0)}')
    k = find('sound.mode.control'); k and tap(k, 0.5); ok(until(lambda: glob('mode_ringer') == '1'), 'modo vibrar', glob('mode_ringer')); k = find('sound.mode.control'); k and tap(k, 0.85); ok(find('permiso.ir', scroll=False) is not None and glob('mode_ringer') == '1', 'Silencio pide su permiso, y mientras tanto no cambia nada')
    back(); sh(f'cmd notification allow_dnd {PKG}'); page('sound', 3); k = find('sound.mode.control'); k and tap(k, 0.85); ok(until(lambda: ringer() == 'SILENT'), 'modo silencio', f"{ringer()}, no molestar {glob('zen_mode')}"); k = find('sound.mode.control'); k and tap(k, 0.15); ok(until(lambda: ringer() == 'NORMAL'), 'modo sonido', ringer())
    sh('cmd notification set_dnd off'); time.sleep(1); touch('sound.quiet'); ok(until(lambda: glob('zen_mode') != '0'), 'No molestar', glob('zen_mode')); touch('sound.quiet'); ok(until(lambda: glob('zen_mode') == '0'), 'y se apaga', glob('zen_mode'))
    alarm = tone('sound.tone.alarm', 'alarm_alert', 'Tono de alarma'); tone('sound.tone.ring', 'ringtone', 'Tono de llamada'); tone('sound.tone.notice', 'notification_sound', 'Tono de notificación'); touch('sound.touch'); ok(until(lambda: system('sound_effects_enabled') == '0'), 'sonidos al tocar')

    part('Cada manera de volver atrás')
    page('history', 4); shot('historial_ajustes'); goes = [k for k in look() if k.id.startswith('volver.')]; ok(len(goes) >= 4, 'el historial tiene los cambios, uno por uno', f'{len(goes)} a la vista')
    if len(goes) >= 4:
        touch(goes[0].id, scroll=False); ok(until(lambda: system('sound_effects_enabled') == '1'), 'deshacer uno desde el historial'); ok('Deshecho' in words(), 'queda marcado como deshecho')
        touch(goes[3].id, scroll=False); ok(until(lambda: system('alarm_alert').split('?')[0] == alarm.split('?')[0]), 'deshacer otro, tres cambios más atrás', system('alarm_alert')[-40:])
    page('screen', 3); old = system('screen_off_timeout'); stop('screen.timeout.control', 1, 6); ok(until(lambda: system('screen_off_timeout') == '30000'), 'otro cambio, para deshacerlo desde el inicio'); page(None, 4); touch('deshacer'); ok(until(lambda: system('screen_off_timeout') == old), 'deshacer desde el inicio', system('screen_off_timeout'))
    sh(GIVE); had = picture(); profiles(); touch('perfil.max'); time.sleep(1.5); touch('aplicar.max'); outcome(); moved_ = apart(had, picture()); touch('resultado.deshacer', scroll=False); time.sleep(1); o = outcome(); done(); d = apart(had, picture()); ok(bool(moved_) and not d, 'deshacer un perfil entero desde su resultado', f'movió {sorted(moved_)}; {o} {d}')
    profiles(); touch('perfil.gaming'); time.sleep(1.5); touch('aplicar.gaming'); outcome(); done(); page('history', 4); g = next((k for k in look() if k.id.startswith('abrir.')), None)
    if ok(g is not None, 'el perfil está junto en el historial'): tap(g); touch('deshacer.' + g.id.split('.', 1)[1]); time.sleep(1); o = outcome(); done(); d = apart(had, picture()); ok(not d, 'deshacerlo entero desde el historial', f'{o} {d}')
    without(); had = picture(); page(None, 4); touch('rapido.max'); o = outcome(); done(); moved_ = apart(had, picture()); page(None, 4); shot('max_desde_el_inicio'); ok(bool(moved_) and 'Perfil MAX' in all_words(2), 'poner MAX desde el inicio', f'movió {sorted(moved_)}; {o}')
    page(None, 4); touch('rapido.max'); o = outcome(); done(); d = apart(had, picture()); page(None, 4); ok(not d and 'Sin perfil' in all_words(2), 'y sacarlo desde el mismo lugar', f'{o} {d}')
    sh(f'am force-stop {PKG}'); page('history', 5); ok('Apagar la pantalla' in all_words(8), 'el historial sigue después de cerrar la app')

    part('Buscar')
    page(None, 4); touch('buscar', scroll=False); time.sleep(1.2); write('brillo'); shot('buscar_brillo'); ids = [k.id for k in look()]; ok('screen.brightness' in ids and 'screen.auto' in ids, 'buscar brillo'); touch('screen.auto', scroll=False); ok(until(lambda: system('screen_brightness_mode') == '1'), 'el control funciona desde el resultado'); touch('screen.auto', scroll=False)
    write('volumen%salarma'); ok('sound.alarm' in [k.id for k in look()], 'con dos palabras'); write('brlilo'); ok('screen.brightness' in [k.id for k in look()], 'con un error'); write('wifi'); touch('network.wifi', scroll=False); time.sleep(1.5); ok(front() == 'com.android.settings', 'una puerta abre los ajustes del teléfono', front()); back(); ok(until(here), 'y se vuelve a LR')
    write('letra'); k = find(text='Tamaño de letra', scroll=False); k and tap(k); time.sleep(1.5); ok(find('pagina.screen', scroll=False) is not None, 'el nombre lleva a su página')

    part('Qué obedece este teléfono, y lo que puede salir mal')
    state = lambda: [system(k) for k in ('screen_brightness', 'screen_brightness_mode', 'screen_off_timeout', 'accelerometer_rotation', 'sound_effects_enabled', 'font_scale')] + [volume(3), volume(4)] + [picture()]
    page('phone', 4); a = state(); touch('probar'); time.sleep(8); b = state(); shot('probado'); ok(a == b, 'probar deja todo como estaba', '' if a == b else f'{a} → {b}'); page('phone', 4); seen = {}
    for _ in range(9):
        for k in look():
            if len(k.words) == 2 and re.match('Funciona|No respondió|Sin probar', k.words[1] or ''): seen[k.words[0]] = k.words[1]
        sh('input swipe 305 980 305 560 260'); time.sleep(0.8)
    bad = [k for k, v in seen.items() if v.startswith('No respondió')]; ok(len(seen) >= 14 and not bad, 'dice qué funciona acá', '; '.join(f'{k}: {v.split(" · ")[0]}' for k, v in seen.items())); page('phone', 4); touch('informe'); time.sleep(1.5); ok(here() and pid() != '', 'copiar el informe')
    page('screen', 3); sh(f'appops set {PKG} WRITE_SETTINGS deny'); touch('screen.auto'); time.sleep(1); ok(system('screen_brightness_mode') == '0' and here(), 'si el permiso se retira con la app abierta, no cambia nada ni se cierra'); sh(f'appops set {PKG} WRITE_SETTINGS allow')
    page(None, 3); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(3); shot('horizontal'); ok(here() and pid() != '', 'en horizontal'); sh('settings put system user_rotation 0'); time.sleep(2); p = pid()
    for _ in range(12): sh('input tap 305 700; input keyevent 4')
    sh('input keyevent 4; input keyevent 4'); sh(f'am start -n {ACT}'); time.sleep(3); sh('dumpsys battery unplug; dumpsys battery set level 37'); ok(here() and pid() == p, 'entrar y salir rápido doce veces'); ok(until(lambda: '37 %' in all_words(3), 30, 1), 'y al volver enseguida, el inicio sigue leyendo el teléfono'); sh('dumpsys battery reset'); page('sound', 3); sh('input swipe 1 700 330 700 350'); time.sleep(1.6); ok(find('pagina.sound', scroll=False) is None, 'volver con el gesto desde el borde')

    part('Lo que faltaba probar')
    using_max(); sh('settings put global low_power 1'); time.sleep(1); page('diagnosis', 4); k = find('mirar', scroll=False) or find('diagnosticar', scroll=False); k and tap(k); time.sleep(12); shot('diagnostico_con_hallazgo')
    if ok(find('hallazgo.conf.saver') is not None, 'el diagnóstico ve que el ahorro va en contra del perfil'): touch('arreglar.conf.saver'); time.sleep(1); o = outcome(60); done(); ok(glob('low_power') == '0' and o is not None and 'Resuelto' in o, 'lo corrige y vuelve a mirar', f'{o}')
    page('diagnosis', 14); w = all_words(9); shot('diagnostico_completo'); page('diagnosis', 3); touch('ciego'); time.sleep(0.8); w += all_words(8); shot('lo_que_no_pudo_mirar'); ok('LR System Diagnostics' in w and 'Ajustes que este teléfono obedece' in w and 'Apps que arrancan solas' in w, 'mira también qué obedece el teléfono y qué arranca solo', ' / '.join(re.findall(r'(?:Apps que arrancan solas|Ajustes que este teléfono obedece) \| [^|]*', w)))
    sh('settings put global low_power 0'); without(); page('app:com.google.android.deskclock', 5); touch('app.cuadros'); time.sleep(1); ok(here() and find('permiso', scroll=False) is not None, 'contar los cuadros pide Shizuku: sin él, Android no los cuenta')
    page('advanced', 4); k = find('restaurar')
    if k is not None and k.enabled: tap(k); touch('seguro.si', scroll=False); o = outcome(90); done(); note(f'  {o}')

# ================================================================ each automation, with what sets it off happening for real
def level(l, plugged): sh('dumpsys battery ' + ('reset' if plugged else 'unplug')); sh(f'dumpsys battery set level {l}'); sh('dumpsys battery set ac 1' if plugged else 'dumpsys battery set ac 0')
def chosen(k): m = re.search(rf'<boolean name="{k}" value="(\w+)"', sh(f'cat /data/data/{PKG}/shared_prefs/optimizer.xml')); return m is not None and m.group(1) == 'true'
def turn(tag, k, on):
    if chosen(k) != on: page('auto', 4); touch(tag); until(lambda: chosen(k) == on, 6)
    return ok(chosen(k) == on, f'{tag}: {"encendido" if on else "apagado"}')
def squeeze(share):
    """Fills the memory, little by little, with what cannot be packed, until only that share is available. Android closes things by itself meanwhile, as it would."""
    sh('mkdir -p /data/local/tmp/r; mount -t tmpfs -o size=3000m tmpfs /data/local/tmp/r')
    for i in range(48):
        if meminfo() < meminfo('MemTotal') * share: break
        sh(f'dd if=/dev/urandom of=/data/local/tmp/r/{i} bs=1048576 count=50', timeout=60); time.sleep(0.8)
    return meminfo() // 1024
def record(): sh(f'cmd jobscheduler run -f {PKG} 21')
def news(): return sh('dumpsys notification --noredact | grep -E "android.(title|text)="')
if 'automatico' in PARTS:
    part('Las automatizaciones, una por una')
    if SHI not in sh('pm list packages'): adb('install', '-r', SHI_APK)
    # Shizuku looks at who it lets in when it starts: the permission goes first
    sh(GIVE + f'pm grant {PKG} moe.shizuku.manager.permission.API_V23; appops set {PKG} GET_USAGE_STATS allow; pm grant {PKG} android.permission.POST_NOTIFICATIONS; settings put global ble_scan_always_enabled 1; settings put global mobile_data_always_on 1'); ok(start_shizuku(), 'Shizuku corre como ADB')
    r = game(); ok('Success' in r, 'instalar un juego de prueba', r.strip()[-300:]); level(80, True); sh(f'am force-stop {PKG}'); page('advanced', 4); ok('Listo' in all_words(5), 'LR tiene permiso de Shizuku')

    note('  Hacer lugar, con la memoria llena de verdad'); page('optimize'); touch('perfil.max'); time.sleep(1.5); touch('aplicar.max'); outcome(); done(); page('auto', 4); turn('auto.vivo', 'live', True); turn('auto.lugar', 'room', True); home(); time.sleep(3)
    procs = lambda: set(l for l in sh('ps -A -o NAME').split() if '.' in l); there = procs(); lines = len(file('sucesos').splitlines()); free = meminfo() // 1024; total = meminfo('MemTotal') // 1024
    now = squeeze(0.125); note(f'  disponible {free} MB de {total}; con la memoria llena quedan {now} MB ({now * 100 // total} %)'); t = time.time()
    said = lambda: [l for l in file('sucesos').splitlines()[lines:] if '\tMEMORY\t' in l or 'Cerré' in l or 'Falta lugar' in l]
    ok(until(lambda: said(), 150, 3), 'se da cuenta de que falta lugar', f'{time.time() - t:.0f} s'); time.sleep(3); got = said(); went = there - procs(); note('  ' + ' / '.join(l[14:] for l in got)[:500]); note(f'  dejaron de estar: {sorted(went)}'); shot('lugar')
    ok(bool(got) and ('Cerré nada' not in got[0]), 'cierra lo que no hace nada, o dice que no conviene cerrar nada'); ok(not went & {'com.android.systemui', 'com.android.phone', PKG, 'com.google.android.gms', 'com.google.android.inputmethod.latin', 'com.google.android.apps.nexuslauncher'}, 'nada de lo que hace andar al teléfono'); sh('umount /data/local/tmp/r'); page('auto', 4); turn('auto.lugar', 'room', False); turn('auto.vivo', 'live', False); page('optimize'); touch('perfil.balanced'); time.sleep(1.5); touch('aplicar.balanced'); outcome(); done()

    note('  LR Adaptativo sin el motor en vivo: mira con cada registro')
    page('auto', 4); turn('auto.adaptar', 'adaptive', True); ok(not chosen('live'), 'sin motor en vivo'); home(); level(12, False); time.sleep(2); record(); t = time.time()
    ok(until(lambda: glob('ble_scan_always_enabled') == '0' and glob('mobile_data_always_on') == '0', 30), 'batería baja: alivia en el registro siguiente', f'{time.time() - t:.0f} s'); level(80, True); time.sleep(2); record(); ok(until(lambda: glob('ble_scan_always_enabled') == '1', 30), 'y con el cable vuelve en el siguiente')

    note('  Gaming al jugar'); page('auto', 4); turn('auto.vivo', 'live', True); turn('auto.juegos', 'games', True); shot('automaticas'); home(); time.sleep(2); a = number(glob('window_animation_scale')); sh('am start -W -n dev.prueba.juego/android.app.Activity'); t = time.time()
    ok(until(lambda: number(glob('window_animation_scale')) == 0.5, 60), 'con un juego a la vista pone Gaming solo', f'ventanas {a} → {glob("window_animation_scale")} en {time.time() - t:.0f} s'); ok('Gaming' in news(), 'y el aviso lo dice'); home(); t = time.time()
    ok(until(lambda: number(glob('window_animation_scale')) == a, 120), 'al salir vuelve el perfil de antes', f'{glob("window_animation_scale")} en {time.time() - t:.0f} s'); page('auto', 4); turn('auto.juegos', 'games', False)

    note('  Diagnóstico diario'); turn('auto.diario', 'daily', True); sh('settings put global always_finish_activities 1'); home(); time.sleep(2); record(); ok(until(lambda: 'No conservar actividades' in news(), 90, 3), 'encuentra algo importante y avisa', next((l.strip()[:160] for l in news().splitlines() if 'conservar' in l), 'sin aviso')); sh('settings put global always_finish_activities 0'); page('auto', 4); turn('auto.diario', 'daily', False); turn('auto.vivo', 'live', False); turn('auto.adaptar', 'adaptive', False)

    # somebody opens LR because the phone is slow, with little charge and the saver on because of that. Weeks later, taking the profile off must not turn the saver on
    level(15, False); sh('settings put global low_power 1'); time.sleep(3); using_max(); a = glob('low_power'); level(90, True); without(); ok(a == '0' and glob('low_power') == '0', 'el ahorro que se encendió por la batería no vuelve al sacar el perfil', f'con MAX {a}, después {glob("low_power")}'); sh('settings put global low_power 0; dumpsys battery reset')

    note('  Y restaurar, con todo encendido'); using_max(); turn('auto.vivo', 'live', True); turn('auto.lugar', 'room', True); turn('auto.juegos', 'games', True)
    page('advanced'); touch('restaurar'); time.sleep(0.6); touch('seguro.si', scroll=False); o = outcome(90); done(); d = apart(BEFORE, picture()); d.pop('screen_off_timeout', None); ok(not d and not any(chosen(k) for k in ('live', 'room', 'games', 'adaptive')) and 'LiveService' not in sh(f'dumpsys activity services {PKG}'), 'restaurar apaga todo y deja el teléfono como estaba', f'{o} {d}'); adb('uninstall', 'dev.prueba.juego'); sh('dumpsys battery reset')

if 'solo' in PARTS:
    part('El motor, solo')
    sh(GIVE + f'appops set {PKG} GET_USAGE_STATS allow; pm grant {PKG} android.permission.POST_NOTIFICATIONS; settings put global ble_scan_always_enabled 1; settings put global mobile_data_always_on 1')
    level(80, True); page('optimize'); touch('perfil.balanced'); time.sleep(1.5); touch('aplicar.balanced'); outcome(); done()
    page('auto', 4); touch('auto.vivo'); time.sleep(3); touch('auto.calor'); time.sleep(1); shot('automatizaciones')
    ok('LiveService' in sh(f'dumpsys activity services {PKG}') and 'isForeground=true' in sh(f'dumpsys activity services {PKG}'), 'el motor en vivo está en marcha, con su aviso'); note('  aviso: ' + ' '.join(re.findall(r'android\.(?:title|text)=\S+ \(([^)]*)\)', sh(f'dumpsys notification --noredact | grep -A60 "pkg={PKG}"')))[:200])
    # what a real phone does meanwhile: its own saver comes on by itself, and the person moves something from the settings of the phone
    sh('settings put global low_power 1; settings put global window_animation_scale 1'); home(); time.sleep(3); level(12, False); t = time.time()
    ok(until(lambda: glob('ble_scan_always_enabled') == '0' and glob('mobile_data_always_on') == '0', 45), 'con la batería baja, deja de buscar redes', f'{time.time() - t:.0f} s')
    ok(glob('low_power') == '1' and number(glob('window_animation_scale')) == 1.0, 'y no discute: el ahorro que encendió el teléfono y lo que la persona movió desde Ajustes quedan', f"ahorro {glob('low_power')}, ventanas {glob('window_animation_scale')}x")
    page('auto', 4); shot('bateria_baja'); home(); level(60, True); t = time.time()
    ok(until(lambda: glob('ble_scan_always_enabled') == '1' and glob('mobile_data_always_on') == '1', 60), 'al enchufarlo, todo vuelve', f'{time.time() - t:.0f} s'); time.sleep(2); ok(glob('low_power') == '1', 'el motor no toca el ahorro: lo apaga quien lo encendió', glob('low_power')); sh('settings put global low_power 0')
    sh('cmd thermalservice override-status 3'); t = time.time(); ok(until(lambda: glob('disable_window_blurs') == '1', 90), 'con calor, alivia a la placa de video', f'{time.time() - t:.0f} s'); told = sh('dumpsys notification --noredact | grep -E "android.(title|text)="'); ok('El teléfono está caliente' in told, 'y avisa', next((l.strip()[:200] for l in told.splitlines() if 'Dejalo descansar' in l), told[:200])); page('optimize', 4); shot('caliente'); home()
    sh('cmd thermalservice override-status 0'); t = time.time(); ok(until(lambda: glob('disable_window_blurs') in ('0', 'null'), 300, 3), 'cuando se enfría, vuelve, sin apuro', f'{time.time() - t:.0f} s'); sh('cmd thermalservice reset')
    # up and down around the limit: it must not follow it
    changes0 = len([l for l in file('historial').splitlines() if l])
    for l in (21, 19, 22, 19, 23, 18, 24): level(l, False); time.sleep(6)
    c1 = len([l for l in file('historial').splitlines() if l]) - changes0; ok(c1 <= 2, 'en el borde del límite no sube y baja', f'{c1} cambios en siete vaivenes'); level(80, True); time.sleep(35)
    note('  sucesos:\n' + '\n'.join('    ' + l[14:] for l in file('sucesos').splitlines()[-12:]))

    part('Los registros')
    a = len(file('muestras').splitlines()); r = sh(f'cmd jobscheduler run -f {PKG} 21'); time.sleep(6); b = file('muestras').splitlines(); ok(len(b) == a + 1, 'cada registro es una línea', f'{r[:60]} · {b[-1] if b else ""}')
    j = sh(f'dumpsys jobscheduler | grep -A12 "JOB #.*{PKG}" | head -14'); ok('PERIODIC' in j.upper(), 'queda programado cada 15 minutos', re.sub(r'\s+', ' ', j)[:200])
    page('auto', 13); w = all_words(8); shot('lo_que_gasta'); note('  ' + w[w.find('Lo que gasta'):][:500])

    part('Lo que cuesta el motor en vivo')
    sh('dumpsys battery reset'); home(); time.sleep(10); p = pid(); m0 = pss(); u, w = spent(p, 180); note(f'pantalla encendida, app cerrada: {u:.3f} % de un núcleo en 3 min · {m0} MB ({w})'); ok(p != '' and u < 1.0, 'mirar cada 30 s cuesta menos del 1 % de un núcleo', f'{u:.3f} %')
    sh('svc power stayon false; input keyevent 223'); time.sleep(12); u, w = spent(p, 120); ok(p != '' and u < 0.05 or 'DefaultDispatch' not in w, 'con la pantalla apagada no hace nada', f'{u * 1200:.0f} ms en 2 min: {w}'); sh('input keyevent 224; input keyevent 82; svc power stayon true'); time.sleep(3)

# ================================================================ for a while
if 'largo' in PARTS:
    part('Un rato largo de uso, con el motor en vivo')
    if 'LiveService' not in sh(f'dumpsys activity services {PKG}'): page('auto', 4); touch('auto.vivo'); time.sleep(2); home()
    p = pid(); m0 = pss(); a = cpu(p); t0 = time.time(); room0 = meminfo(); rounds = 0
    while time.time() - t0 < 900:
        for q in APPS: sh(f'monkey -p {q} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1'); time.sleep(3); sh('input swipe 305 1000 305 400 300')
        home(); sh(f'cmd jobscheduler run -f {PKG} 21'); time.sleep(6); page(['ram', 'cpu', 'battery', 'optimize'][rounds % 4], 5); home(); rounds += 1
    q = pid(); a = a or 0; b = cpu(q) or 0; m1 = pss(); mins = (time.time() - t0) / 60
    ok(q == p, 'el mismo proceso todo el tiempo', f'{p} → {q}'); note(f'{rounds} vueltas en {mins:.0f} min: {((b - a) / (mins * 60)) if q == p else 0:.2f} % de un núcleo, abriendo la app {rounds} veces · memoria {m0} → {m1} MB'); ok(m1 is None or m0 is None or m1 < m0 + 90, 'no pierde memoria', f'{m0} → {m1} MB')
    s = [l.split('\t') for l in file('muestras').splitlines()]; ok(len(s) >= rounds, 'los registros se guardaron', f'{len(s)}'); page('ram', 6); shot('ram_despues_de_un_rato'); page('compare', 4); shot('antes_y_despues'); note('  ' + all_words(6)[:800])
    note('  sucesos:\n' + '\n'.join('    ' + l[14:] for l in file('sucesos').splitlines()[-10:]))

# ================================================================ LR Settings, as a part of LR Optimizer and not as an app
# everything that the app of before had (branch settings-1, Catalogue.kt), except «settings», which is the button at the end
OLD_ONES = {'screen': 'brightness auto timeout font rotation dark rate night saver more size hdr', 'sound': 'media ring notice alarm call mode quiet tone.ring tone.notice tone.alarm touch more output'}
OLD_DOORS = {'network': 'wifi bluetooth data usage nfc plane hotspot vpn cast', 'battery': 'saver apps', 'apps': 'default notices unknown', 'privacy': 'location usage overlay write listener accessibility', 'system': 'update storage files language keyboard date accounts developer'}
ACTIONS = {'network.nfc': 'NFC_SETTINGS', 'network.usage': 'DATA_USAGE_SETTINGS'}
def tags(times=9):
    """The names of everything that a page has, from its beginning to its end."""
    seen = set()
    for _ in range(times):
        now = {k.id for k in look() if k.id}
        if now <= seen: break
        seen |= now; sh('input swipe 305 1050 305 480 260'); time.sleep(0.8)
    return seen
def at(name, sec=10): return until(lambda: find(f'pagina.{name}', scroll=False) is not None, sec)
if 'ecosistema' in PARTS:
    ok(bool(kept) and file('historial').startswith(kept), 'se instaló encima sin desinstalar, y el historial sigue', f'{len(kept.splitlines())} cambios antes'); page(None, 5); shot('inicio'); ok('Apagar la pantalla' in all_words(4), 'el inicio muestra el cambio hecho con la versión anterior')

    part('LR Settings, a la vista y siempre en el mismo lugar')
    sh(f'monkey -p {PKG} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1'); page(None, 5); k = find('fijo.settings', scroll=False); ok(k is not None and 'LR Settings' in ' '.join(k.words + [k.text, k.said]), 'el botón está al abrir, sin bajar nada'); a = k.box if k else None
    for _ in range(3): sh('input swipe 305 1000 305 300 200'); time.sleep(0.6)
    k = find('fijo.settings', scroll=False); ok(k is not None and k.box == a, 'y no se mueve al bajar'); shot('boton_fijo'); touch('fijo.settings', scroll=False); ok(at('settings') and here(), 'abre LR Settings adentro de la app'); time.sleep(1); shot('lr_settings')
    page(None, 4); touch('ir.settings'); ok(at('settings'), 'también desde su tarjeta en el inicio')
    for p in ('screen', 'sound', 'flow', 'battery'): page(None, 3); touch(f'atajo.{p}'); ok(at(p), f'y directo a {p}')
    page('ram', 4); touch('a.settings', scroll=False); ok(at('settings'), 'desde cualquier otra página, el mismo botón arriba'); touch('ir.battery'); ok(at('battery'), 'se pasa a Batería'); touch('a.settings', scroll=False); ok(at('settings'), 'y se vuelve a LR Settings'); back(); ok(at('ram') and here(), 'sin alargar el camino de vuelta')

    part('Los controles, en la misma página')
    sh('settings put system screen_brightness 100; settings put system screen_brightness_mode 0; cmd media_session volume --stream 3 --set 5; cmd audio set-ringer-mode NORMAL')
    page('settings', 4); slide('screen.brightness.control', 0.9, 0.62); v = number(system('screen_brightness')); ok(v is not None and v > 120, 'brillo', f'100 → {v}'); a = volume(3); slide('sound.media.control', 0.9, 5 / 15); ok((volume(3) or 0) > (a or 0), 'volumen multimedia', f'{a} → {volume(3)}')
    k = find('sound.mode.control'); k and tap(k, 0.5); ok(until(lambda: glob('mode_ringer') == '1'), 'vibrar', glob('mode_ringer')); k = find('sound.mode.control'); k and tap(k, 0.15); ok(until(lambda: glob('mode_ringer') == '2'), 'y sonido', glob('mode_ringer')); page('history', 4); ok('Multimedia' in all_words(4), 'quedan en el historial de siempre')
    sh(f'appops set {PKG} WRITE_SETTINGS deny'); page('settings', 4); shot('lr_settings_sin_permiso'); ok(find('falta', scroll=False) is not None, 'sin el permiso, lo dice y lleva a darlo'); sh(f'appops set {PKG} WRITE_SETTINGS allow')

    part('Todo lo que tenía la app LR Settings, encontrado con el dedo desde esta página')
    page('settings', 5); absent = []; page('phone', 4); gone_ = all_words(12)
    for p, names in OLD_ONES.items():
        page('settings', 3); touch(f'ir.{p}'); at(p); t = tags(); lost = [f'{p}.{x}' for x in names.split() if f'{p}.{x}' not in t]; absent += lost; note(f'  {p}: {len(names.split()) - len(lost)} de {len(names.split())}' + (f', no están {lost}' if lost else ''))
    for p, names in OLD_DOORS.items():
        page('settings', 3); touch(f'lugar.{p}'); time.sleep(1); find(p); t = {k.id for k in look()} | set()
        for x in names.split():
            if f'{p}.{x}' not in t and find(f'{p}.{x}', times=1) is None: sh('input swipe 305 500 305 1000 260'); time.sleep(0.8); t |= {k.id for k in look()}
        lost = [f'{p}.{x}' for x in names.split() if f'{p}.{x}' not in t] + ([] if p in t else [p]); absent += lost; p == 'network' and shot('conectividad'); note(f'  {p}: {len(names.split()) + 1 - len(lost)} de {len(names.split()) + 1}' + (f', no están {lost}' if lost else ''))
    line = re.search(r'No están en este teléfono \| ([^|]*)', gone_); said_ = line.group(1) if line else ''; note(f'  «Este teléfono» dice que acá no existen: {said_ or "ninguna"}')
    NAMES = {'network.hotspot': 'Zona Wi', 'network.nfc': 'NFC', 'network.cast': 'Transmitir', 'system.files': 'Archivos grandes', 'system.update': 'Actualización', 'screen.night': 'Luz nocturna', 'screen.rate': 'Frecuencia', 'network.usage': 'Uso de datos', 'screen.saver': 'rotector', 'apps.notices': 'Notificaciones', 'network.data': 'Datos móviles', 'screen.dark': 'Modo oscuro', 'system.storage': 'Almacenamiento', 'network.vpn': 'VPN'}
    lost = [a for a in absent if not (a in NAMES and NAMES[a] in said_)]; ok(not lost, 'está todo lo que este teléfono tiene', f'faltan {lost}' if lost else f'{44 - 1 - len(absent)} de 43; las otras no existen en este Android: {absent}')
    for tag, place, app in (('network.wifi', 'network', 'com.android.settings'), ('apps.default', 'apps', 'com.android.permissioncontroller'), ('privacy.accessibility', 'privacy', 'com.android.settings'), ('system.language', 'system', 'com.android.settings'), ('system.date', 'system', 'com.android.settings')):
        page('settings', 3); touch(f'lugar.{place}'); time.sleep(0.8); touch(tag); ok(until(lambda: front() not in (PKG, '')), f'{tag} abre su pantalla', front()); back(); ok(until(here) and at('settings'), 'y al volver, LR Settings está donde estaba')
    page('settings', 3); touch('originales'); ok(until(lambda: front() == 'com.android.settings'), 'y los ajustes del teléfono, enteros'); back()
    page(None, 3); touch('buscar', scroll=False); time.sleep(1); write('settings'); ok('ir.settings' in [k.id for k in look()], 'buscarla por su nombre la encuentra')

    part('Desde afuera: el ícono, el panel de Android, las otras apps de LR')
    t = sh(f'dumpsys shortcut {PKG}'); t = t[t.find(f'Package: {PKG}'):]; got = re.findall(r'ShortcutInfo \{id=(\w+)', t); ok(set(got) >= {'settings', 'optimize', 'ram', 'diagnosis'}, 'los cuatro atajos del ícono', str(got)); mine = [l.strip() for l in t.split('Package: ')[1].splitlines() if 'intents=' in l]; note('  ' + ' | '.join(mine)[:700]); ok(len(mine) == 4 and all(f'{PKG}/' in l for l in mine), 'apuntan a esta app y no a otra')
    tile = f'{PKG}/dev.absolutelr.optimizer.phone.SettingsTile'; home(); sh(f'cmd statusbar add-tile {tile}'); time.sleep(4); ok(tile in sh('settings get secure sysui_qs_tiles'), 'el botón entra al panel de Android'); sh(f'am force-stop {PKG}'); time.sleep(1)
    sh('cmd statusbar expand-settings'); time.sleep(3); shot('panel_de_android'); ok(pid() == '', 'abrir el panel no despierta a la app'); sh(f'cmd statusbar click-tile {tile}'); ok(until(lambda: here(), 15) and at('settings'), 'tocarlo abre LR Settings', front()); shot('desde_el_panel'); home(); ok(until(lambda: 'SettingsTile' not in sh(f'dumpsys activity services {PKG}'), 60, 3), 'y no deja un servicio andando (Android suelta el botón al rato de usarlo)')
    sh(f'cmd statusbar remove-tile {tile}'); time.sleep(3); page('settings', 4); touch('panel'); time.sleep(3); shot('android_pregunta_por_el_boton'); k = find(text='Add tile', scroll=False) or find(text='Add Tile', scroll=False)
    if ok(k is not None, 'desde LR Settings, Android pregunta si agregarlo', words()[:200]): tap(k); o = outcome(15); ok(o is not None and 'Listo' in o and tile in sh('settings get secure sysui_qs_tiles'), 'y lo agrega', str(o)); done(); touch('panel'); o = outcome(15); ok(o is not None and 'Ya estaba' in o, 'la segunda vez dice que ya está', str(o)); done()
    sh('am start -a dev.absolutelr.optimizer.OPEN -p ' + PKG + ' --es page sound'); ok(at('sound'), 'las otras apps de LR abren una página por su nombre')

    part('La app LR Settings que ya no hace falta')
    page('settings', 3); ok(find('anterior') is None, 'sin ella, no se ofrece nada'); r = adb('install', '-r', os.environ['LR_SETTINGS'], timeout=120); ok('Success' in r, 'instalada la de antes', r.strip()[-80:]); time.sleep(3); page('settings', 5); k = find('anterior'); ok(k is not None, 'con ella, ofrece quitarla'); shot('la_de_antes')
    if k:
        touch('anterior.quitar'); time.sleep(2); shot('android_pregunta_por_la_de_antes'); q = find(text='OK', scroll=False) or find(text='Uninstall', scroll=False); ok(q is not None and 'dev.absolutelr.settings.prueba' in sh('pm list packages'), 'Android pregunta antes'); q and tap(q); ok(until(lambda: 'dev.absolutelr.settings.prueba' not in sh('pm list packages'), 20), 'y la quita'); time.sleep(3); here() or page('settings', 3); ok(find('anterior') is None, 'y deja de ofrecerlo')
    tour('lr')

# ================================================================ turning it off and on
if 'reinicio' in PARTS:
    part('Después de actualizar, y después de reiniciar')
    if SHI not in sh('pm list packages'): adb('install', '-r', SHI_APK); start_shizuku()
    # Android 15 says «the phone came on» to an app that is opened after being closed by force. It did not, and nothing may be put on again behind the person's back
    using_max(); home(); sh(f'am force-stop {PKG}'); time.sleep(2); without(); time.sleep(16); d = apart(BEFORE, picture()); d.pop('screen_off_timeout', None); ok(not d, 'cerrada a la fuerza y vuelta a abrir: al sacar el perfil todo vuelve, y nada lo pone de nuevo', str(d))
    page('optimize'); touch('perfil.max'); time.sleep(1.5); touch('aplicar.max'); outcome(); done(); had = picture(); home(); time.sleep(2)
    kept = {f: len(file(f).splitlines()) for f in ('historial', 'muestras', 'sucesos')}; r = adb('install', '-r', APK, timeout=180); ok('Success' in r, 'se actualiza encima, sin desinstalar', r.strip()[-80:])
    ok(until(lambda: 'LiveService' in sh(f'dumpsys activity services {PKG}'), 60, 3), 'después de actualizar, el motor en vivo vuelve solo'); d = apart(had, picture()); ok(not d, 'los ajustes del teléfono no se mueven', str(d))
    now = {f: len(file(f).splitlines()) for f in kept}; ok(all(now[f] >= kept[f] > 0 for f in kept), 'y no se pierde nada de lo guardado', f'{kept} → {now}'); page('optimize', 5); w = words(); shot('despues_de_actualizar'); ok('Puesto' in w, 'el perfil sigue puesto', w[:160]); home()
    adb('reboot'); time.sleep(20); adb('wait-for-device', timeout=200); ok(until(lambda: sh('getprop sys.boot_completed') == '1', 240, 3), 'el teléfono volvió'); time.sleep(20); adb('root'); time.sleep(4); adb('wait-for-device'); sh('settings put global hide_error_dialogs 1; svc power stayon true; input keyevent 82')
    ok(until(lambda: 'LiveService' in sh(f'dumpsys activity services {PKG}'), 120, 4), 'el motor en vivo volvió solo'); time.sleep(30)
    d = apart(had, picture()); d.pop('screen_off_timeout', None); ok(not d, 'el perfil sigue en su lugar', str(d)); ok('PERIODIC' in sh(f'dumpsys jobscheduler | grep -A12 "JOB #.*{PKG}"').upper(), 'los registros siguen programados')
    page('advanced', 5); shot('despues_de_reiniciar'); w = all_words(6); ok('Detenido' in w, 'dice que Shizuku se detuvo'); page('flow'); stop('flow.window.control', 4, 6); ok(until(lambda: number(glob('window_animation_scale')) == 1.0), 'lo fijo sigue andando sin Shizuku', glob('window_animation_scale'))
    page('advanced'); touch('restaurar'); time.sleep(0.6); touch('seguro.si', scroll=False); o = outcome(90); note(f'  {o}'); done(); d = apart(BEFORE, picture()); d.pop('screen_off_timeout', None); ok(not d, 'y restaurar deja todo como el primer día', str(d))
    ok('LiveService' not in sh(f'dumpsys activity services {PKG}'), 'sin motor en vivo')

    part('Una copia que viene de otro teléfono')
    f = f'/data/data/{PKG}/shared_prefs/optimizer.xml'; home(); sh(f'am force-stop {PKG}'); time.sleep(1); had = len(file('historial').splitlines())
    sh(f'X=$(sed \'s#name="phone">[^<]*<#name="phone">otro<#\' {f}); echo "$X" > {f}'); page('history', 5); w = words(); shot('de_otro_telefono')
    ok(had > 0 and file('historial') == '' and file('origen') == '' and 'otro teléfono' in w, 'lo que LR anotó en otro teléfono no se usa en este, y lo dice', f'{had} líneas antes · {w[:200]}')
