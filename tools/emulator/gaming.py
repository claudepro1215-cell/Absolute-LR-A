#!/usr/bin/env python3
"""Uses LR Gaming on a booted emulator, over a fake game whose rhythm is known (30 fps, and 12 for five seconds of every thirty).

It checks that the app works on a real Android: that nothing crashes, that what it measures is what the game draws, that a
profile really changes the system and that everything goes back. It says NOTHING about speed or heat on the phone.

usage: gaming.py GAMING.apk TESTGAME.apk SHIZUKU.apk OUTDIR
"""
import gzip, json, os, re, struct, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, GAME_APK, SHIZUKU, OUT = sys.argv[1:5]
PKG, GAME, SHI = 'dev.absolutelr.gaming', 'dev.absolutelr.testgame', 'moe.shizuku.privileged.api'
ADB = os.path.join(os.environ.get('ANDROID_HOME', ''), 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
os.makedirs(OUT, exist_ok=True)
notes, problems, n = [], [], [0]


def adb(*a, timeout=60, text=True):
    try:
        r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
        return (r.stdout + r.stderr).decode('utf-8', 'replace') if text else r.stdout
    except subprocess.TimeoutExpired:
        note(f'sin respuesta en {timeout} s: adb {" ".join(a)[:80]}')
        return '' if text else b''


def sh(c, timeout=60): return adb('shell', c, timeout=timeout)
def note(s): notes.append(s); print(s, flush=True)
def bad(s): problems.append(s); note('PROBLEMA: ' + s)
def ok(cond, good, wrong): note('bien: ' + good) if cond else bad(wrong)


def shot(name):
    n[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG': open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b)


def size():
    m = re.findall(r'(\d+)x(\d+)', sh('wm size'))
    if not m: note('se perdió el emulador'); sys.exit(3)
    a, b = sorted(map(int, m[-1]))
    return b, a  # lying down


def nodes():
    for _ in range(3):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=30)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.6)
    return []


def tap_text(label, wait=1.2, needed=True):
    for e in nodes():
        if label.lower() in (e.get('text', '') + '|' + e.get('content-desc', '')).lower():
            a = list(map(int, re.findall(r'-?\d+', e['bounds'])))
            sh(f'input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}'); time.sleep(wait)
            return True
    if needed: bad(f'no aparece «{label}»')
    return False


def alive(what):
    if sh(f'pidof {PKG}').strip(): return True
    bad(f'la app se cerró: {what}')
    return False


PLACES = ['nucleo', 'lr_ai', 'biblioteca', 'perfiles', 'hud', 'sesiones', 'laboratorio', 'sistema']
RAIL = [0]
def place(i, name):
    if not RAIL[0]:  # the rail starts after the camera of the screen: it is found by its text once
        for e in nodes():
            if e.get('text') == 'Biblioteca': a = list(map(int, re.findall(r'-?\d+', e['bounds']))); RAIL[0] = (a[0] + a[2]) // 2
    top, bottom = 10 * D, H - 10 * D
    sh(f'input tap {RAIL[0] or int(90 * D)} {int(top + (i + 0.5) * (bottom - top) / len(PLACES))}'); time.sleep(2.2)
    shot(name); alive(name)


def threads(): return [l for l in sh(f'ps -T -o NAME,TID -p $(pidof {PKG})').split('\n') + sh(f'cat /proc/$(pidof {PKG})/task/*/comm').split('\n') if 'lr-' in l]
def pss():
    open(os.path.join(OUT, f'memoria_{n[0]:02d}.txt'), 'w').write(sh(f'dumpsys meminfo $(pidof {PKG})'))
    m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo $(pidof {PKG})')) or re.search(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo $(pidof {PKG})'))
    return int(m.group(1)) / 1024 if m else -1


import atexit
@atexit.register
def summary(): open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))

note(adb('install', '-r', '-g', APK).strip().split('\n')[-1])
note(adb('install', '-r', GAME_APK).strip().split('\n')[-1])
sh('settings put system screen_off_timeout 1800000; settings put global window_animation_scale 1')
adb('root'); time.sleep(4); adb('wait-for-device')  # only to prepare the test; the link runs as ADB (uid 2000)
sh('logcat -c')
# the same size in dp with a quarter of the pixels: this machine draws with the CPU
if '540x1200' not in sh('wm size'): sh('wm size 540x1200; wm density 210')
sh('settings put secure show_ime_with_hard_keyboard 0'); time.sleep(8)
D = 210 / 160

# ---------------------------------------------------------------- first time: nothing allowed
time.sleep(20)  # a phone that has just started is busy with its own things
sh(f'am start -W -n {PKG}/.MainActivity', timeout=90); time.sleep(12)
W, H = size()
note(f'pantalla {W}×{H}, densidad {D}')
shot('primera_vez')
if 'device' not in adb('get-state'):
    note('el emulador murió al dibujar el agujero'); sys.exit(3)
alive('primer inicio')
for i, p in enumerate(PLACES): place(i, 'sin_permisos_' + p)
note('hilos con la app a la vista: ' + ', '.join(x.split()[0] for x in threads()))
note(f'memoria con el agujero dibujándose: {pss():.0f} MB')
sh('input keyevent HOME'); time.sleep(9)
ok(not any('lr-hole' in t for t in threads()), 'fuera de la app no queda ningún hilo dibujando', 'el agujero sigue dibujando en segundo plano')
note(f'memoria en segundo plano: {pss():.0f} MB')

# ---------------------------------------------------------------- permissions and link
for op in ('SYSTEM_ALERT_WINDOW', 'GET_USAGE_STATS'): sh(f'appops set {PKG} {op} allow')
sh(f'cmd notification allow_dnd {PKG}')
linked = False
if os.path.exists(SHIZUKU):
    note('shizuku: ' + adb('install', '-r', SHIZUKU).strip().split('\n')[-1])
    sh(f'pm grant {PKG} moe.shizuku.manager.permission.API_V23')
    base = os.path.dirname(sh(f'pm path {SHI}').strip().split(':', 1)[-1])
    sh(f'am start -W -n {SHI}/moe.shizuku.manager.MainActivity'); time.sleep(4)
    out = sh(f'su 2000 {base}/lib/x86_64/libshizuku.so', timeout=40)
    note('shizuku: ' + (out.strip().split('\n') or ['?'])[-1][:120]); time.sleep(3)
    linked = 'shizuku_server' in sh('ps -A -o NAME')
ok(linked, 'el servicio de Shizuku está corriendo', 'no se pudo iniciar Shizuku: el enlace queda sin probar')
sh(f'am start -W -n {PKG}/.MainActivity'); time.sleep(5)
if linked and not re.search(r'link', sh(f'ps -A -o NAME | grep {PKG}')):
    shot('permiso_shizuku'); place(7, 'sistema_enlace')
    if tap_text('Autorizar', needed=False): time.sleep(2); shot('dialogo_shizuku'); tap_text('Allow all the time', needed=False) or tap_text('Allow', needed=False)
    time.sleep(3)
ok(not linked or 'link' in sh(f'ps -A -o NAME | grep {PKG}'), 'el proceso del enlace está corriendo', 'el proceso del enlace no arrancó')
place(0, 'nucleo_con_todo')
note('identidad del enlace: ' + sh(f"ps -A -o USER,NAME | grep {PKG}:link").strip())

# ---------------------------------------------------------------- a session with "Máxima estabilidad"
place(2, 'biblioteca_con_todo')
sh(f'am force-stop {PKG}')


def prefs(profile, settings='{}'):
    q = lambda t: t.replace('&', '&amp;').replace('"', '&quot;').replace('<', '&lt;')
    games = json.dumps([{'pkg': GAME, 'profile': profile}])
    open('prefs.xml', 'w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"games\">{q(games)}</string><string name=\"settings\">{q(settings)}</string></map>")
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml')
    sh(f'cd /data/data/{PKG}/shared_prefs && cp /data/local/tmp/prefs.xml lr-gaming.xml && chown $(stat -c %u:%g /data/data/{PKG}) lr-gaming.xml && chmod 660 lr-gaming.xml && restorecon lr-gaming.xml')

prefs('steady', json.dumps({'ai': {'mode': 'OFF'}}))
sh(f'am start -W -n {PKG}/.MainActivity', timeout=90); time.sleep(12)
place(0, 'nucleo_listo')
sh('logcat -c')
sh(f'input tap {int(W * 0.535)} {int(H * 0.36)}')  # the core of the hole
time.sleep(0.45); shot('cayendo'); time.sleep(0.5); shot('negro')
time.sleep(9); shot('en_juego')
ok(GAME in sh('dumpsys activity activities | grep topResumedActivity'), 'el juego quedó al frente', 'el juego no se abrió')
modes = sh(f'cmd game list-modes {GAME}').strip(); note('modo de juego: ' + modes)
note('ajustes del modo: ' + sh(f'cmd game list-configs {GAME}').strip().replace('\n', ' ')[:200])
if linked: ok('custom' in modes.split('available')[0], 'Android aceptó el modo personalizado', 'el modo de juego no cambió')
note('no molestar: ' + sh('settings get global zen_mode').strip())
ok(sh('settings get global zen_mode').strip() != '0', 'No molestar quedó activado', 'No molestar no se activó')
note('peak_refresh_rate: ' + sh('settings get system peak_refresh_rate').strip())
time.sleep(40); shot('en_juego_50s')
note(f'memoria durante el juego: {pss():.0f} MB; hilos: ' + ', '.join(sorted({x.split()[0] for x in threads()})))
cpu = sh(f'top -b -n 3 -d 2 -o PID,%CPU,ARGS | grep {PKG}')
note('CPU de LR Gaming durante el juego (% de un núcleo): ' + ', '.join(f"{l.split()[1]} {l.split()[2].replace(PKG, 'app')}" for l in cpu.strip().split('\n')[-2:] if len(l.split()) > 2))
# the panel, from the edge
sh(f'input swipe 8 {int((H - 76 * D) * 0.3 + 38 * D)} {int(W * 0.12)} {int((H - 76 * D) * 0.3 + 38 * D)} 160'); time.sleep(1.8); shot('panel')
ok(GAME in sh('dumpsys activity activities | grep topResumedActivity'), 'el panel no le saca el frente al juego', 'el panel sacó el juego del frente')
if tap_text('Bordes', needed=False): shot('panel_bordes')
tap_text('Bloqueo', needed=False); time.sleep(0.6); shot('toques_bloqueados')
sh(f'input swipe {W // 2} {int(H - 58 * D)} {W // 2} {int(H - 58 * D)} 1300'); time.sleep(1); shot('desbloqueado')
time.sleep(25)
sh(f'input swipe 8 {int((H - 76 * D) * 0.3 + 38 * D)} {int(W * 0.12)} {int((H - 76 * D) * 0.3 + 38 * D)} 160'); time.sleep(1.8)
shot('panel_otra_vez')
if not tap_text('Terminar sesión', needed=False): note('uiautomator no ve el panel: se termina con la misma orden que el botón')
sh(f'am startservice -n {PKG}/.session.SessionService -a stop'); time.sleep(8); shot('terminada')
truth = [int(x) for x in re.findall(r'drawn=(\d+)', sh('logcat -d -s TestGame:I'))]

# ---------------------------------------------------------------- everything back
modes = sh(f'cmd game list-modes {GAME}').strip()
if linked: ok('standard' in modes.split('available')[0], 'el modo de juego volvió a estándar', 'el modo de juego quedó cambiado: ' + modes)
ok(sh('settings get global zen_mode').strip() == '0', 'No molestar volvió a como estaba', 'No molestar quedó activado')
note('peak_refresh_rate: ' + sh('settings get system peak_refresh_rate').strip())
note('ajustes del modo: ' + sh(f'cmd game list-configs {GAME}').strip().replace('\n', ' ')[:200])
ok('SessionService' not in sh(f'dumpsys activity services {PKG} | grep ServiceRecord'), 'no queda ningún servicio', 'el servicio de la sesión sigue vivo')

# ---------------------------------------------------------------- what was measured, against what was drawn
d = f'/data/data/{PKG}/files/sessions'
for f in sh(f'ls {d}').split():
    if not f.endswith('.lrs'): continue
    raw = adb('exec-out', 'cat', f'{d}/{f}', text=False)
    open(os.path.join(OUT, f), 'wb').write(raw)
    body = gzip.decompress(raw[raw.index(b'\x1f\x8b\x08'):])
    size_, cols = struct.unpack('>ii', body[:8]); p = 8; got = {}
    for _ in range(cols):
        k = struct.unpack('>H', body[p:p + 2])[0]; name = body[p + 2:p + 2 + k].decode(); p += 2 + k
        got[name] = struct.unpack(f'>{size_}h', body[p:p + 2 * size_]); p += 2 * size_
    note(f'sesión de {size_} s con: ' + ', '.join(got))
    fps = [v / 10 for v in got.get('FPS', []) if v != -32768]
    if fps:
        note('medido:  ' + ' '.join(f'{v:.0f}' for v in fps[:80])); note('dibujado: ' + ' '.join(map(str, truth[:80])))
        a, b = sorted(fps)[len(fps) // 2], sorted(truth)[len(truth) // 2] if truth else 0
        ok(abs(a - b) <= 1.5, f'la mediana medida ({a:.1f}) coincide con la real ({b})', f'mediana medida {a:.1f}, real {b}')
        ok(min(v for v in fps if v > 1) < 18 or min(truth or [30]) > 18, 'se ve la caída del juego falso', 'no se detectó la caída del juego falso')
    elif linked: bad('no se midió ningún FPS')

# ---------------------------------------------------------------- LR AI: the heat is made up, the decisions are real
def limit(): m = re.search(r'Fps:(\d+)', sh(f'cmd game list-configs {GAME}')); return int(m.group(1)) if m and 'custom' in sh(f'cmd game list-modes {GAME}').split('available')[0] else 0
def drawn(sec): sh('logcat -c'); time.sleep(sec); v = [int(x) for x in re.findall(r'drawn=(\d+)', sh('logcat -d -s TestGame:I'))]; return v
def until(cond, sec, step=3):
    t = time.time()
    while time.time() - t < sec:
        if cond(): return time.time() - t
        time.sleep(step)
    return None

if linked:
    sh(f'am force-stop {PKG}; am force-stop {GAME}; setprop debug.lr.fps 0; setprop debug.lr.px 160')
    prefs('balanced', json.dumps({'ai': {'mode': 'AUTO', 'target': 40, 'source': 'BATTERY', 'floor': 30, 'levers': ['LIMIT', 'SCREEN']}}))
    sh('dumpsys battery unplug; dumpsys battery set level 80; dumpsys battery set temp 350')
    sh(f'am start -W -a {PKG}.START -n {PKG}/.MainActivity --es pkg {GAME}', timeout=90); time.sleep(15)
    ok(GAME in sh('dumpsys activity activities | grep topResumedActivity'), 'LR AI: el juego quedó al frente', 'LR AI: el juego no se abrió')
    before = drawn(8); pid = sh(f'pidof {GAME}').strip(); note(f'LR AI: el juego dibuja {before} por segundo, sin límite')
    temp, t0 = 350, time.time()
    while limit() == 0 and temp < 470 and time.time() - t0 < 420:  # two and a half degrees a minute
        temp += 4; sh(f'dumpsys battery set temp {temp}'); time.sleep(8.5)
    cap = limit()
    if (sorted(before)[len(before) // 2] if before else 0) >= 36: ok(cap > 0, f'LR AI limitó a {cap} FPS con {temp / 10} °C (objetivo 40), a los {time.time() - t0:.0f} s', f'LR AI no hizo nada con {temp / 10} °C')
    else: note(f'LR AI: el juego dibuja muy lento en esta máquina para que un límite sirva; con {temp / 10} °C el límite quedó en {cap}')
    if cap:
        time.sleep(10); after = drawn(8); note(f'LR AI: con el límite de {cap}, el juego dibuja {after}')
        ok(sh(f'pidof {GAME}').strip() == pid, 'el juego no se reinició al cambiar el límite', 'el juego se reinició al cambiar el límite')
        shot('ai_limitado')
        while temp > 330: temp -= 6; sh(f'dumpsys battery set temp {temp}'); time.sleep(4)
        note(f'LR AI: ya frío ({temp / 10} °C), el límite es {limit()}')
        t = until(lambda: limit() == 0, 560, 6)
        ok(t is not None, f'LR AI devolvió el rendimiento {t or 0:.0f} s después de enfriarse', 'LR AI no sacó el límite aunque ya no hacía falta')
    sh('cmd thermalservice override-status 3')
    t = until(lambda: limit() == 30, 25, 1)
    ok(t is not None, f'estado térmico severo: límite de 30 FPS en {t or 0:.0f} s', 'LR AI no reaccionó al estado severo'); shot('ai_protegiendo')
    sh('cmd thermalservice reset')
    # somebody else moves the same thing: it has to give way
    sh(f'cmd game set --downscale disable --fps 45 {GAME}; cmd game mode custom {GAME}'); time.sleep(135)
    ok(limit() == 45, 'LR AI no peleó con quien cambió el límite', f'LR AI volvió a poner {limit()} FPS')
    note(f'memoria con LR AI: {pss():.0f} MB')
    cpu = sh(f'top -b -n 3 -d 3 -o PID,%CPU,ARGS | grep {PKG}')
    note('CPU con LR AI (% de un núcleo): ' + ', '.join(f"{l.split()[1]} {l.split()[2].replace(PKG, 'app')}" for l in cpu.strip().split('\n')[-2:] if len(l.split()) > 2))
    sh(f'am startservice -n {PKG}/.session.SessionService -a stop'); time.sleep(8)
    ok('standard' in sh(f'cmd game list-modes {GAME}').split('available')[0], 'LR AI: al terminar, el modo de juego volvió a estándar', 'LR AI dejó el modo de juego cambiado')
    raw = sh(f'cat /data/data/{PKG}/files/ai/{GAME}.game.json'); open(os.path.join(OUT, 'lr-ai.json'), 'w').write(raw)
    try:
        m = json.loads(raw)
        for d in m['decisions']: note(f"   {d['second']} s, {d['goal']}: {d['from'].get('cap', 0)} -> {d['to'].get('cap', 0)} FPS, {d['verdict']}. {d['why']} | {d['result']}")
        v = m['visits'][-1]; note(f"   sesión: {v['seconds']} s, estables {v.get('stable')}, máx {v.get('tMax')} °C, límite {v['limit']}; hilo {m.get('thread')}, imagen {m.get('picture')}, RAM {m.get('ram')} MB")
        ok(m.get('thread') == 'GameRender', 'encontró el hilo que dibuja', f"hilo encontrado: {m.get('thread')}")
        ok(str(m.get('picture', '')).startswith('160 × 72'), 'leyó el tamaño real de la imagen', f"tamaño leído: {m.get('picture')}")
        ok(any('Otra app' in d['result'] for d in m['decisions']) or not m['decisions'], 'quedó escrito que otro cambió el límite', 'no quedó escrito por qué se apartó')
    except (ValueError, KeyError) as e: bad(f'no se pudo leer lo aprendido: {e}: {raw[:200]}')
    sh('dumpsys battery reset; setprop debug.lr.fps ""; setprop debug.lr.px ""')

sh(f'am start -W -n {PKG}/.MainActivity'); time.sleep(5); place(1, 'lr_ai')
for t in ('Este juego', 'Decisiones', 'Sensores', 'Control'):
    if tap_text(t, needed=False): time.sleep(2 if t != 'Sensores' else 6); shot('lr_ai_' + t.lower().replace(' ', '_'))
if tap_text('Crear informe', needed=False): time.sleep(8); shot('informe'); sh('input keyevent BACK'); time.sleep(1)
r = sh('cat "/sdcard/Download/LR Gaming/"*.json 2>/dev/null')
if r.startswith('{'): open(os.path.join(OUT, 'informe.json'), 'w').write(r); note('informe exportado: ' + ', '.join(f"{x['nombre']}: {x['valor']}" for x in json.loads(r)['mediciones_posibles'])[:700])
else: note('no se probó el informe: el botón no se encontró con la interfaz animada')
sh(f'am start -W -n {PKG}/.MainActivity'); time.sleep(4); place(5, 'sesiones'); sh(f'input swipe {W * 2 // 3} {int(H * 0.8)} {W * 2 // 3} {int(H * 0.2)} 300'); time.sleep(1); shot('sesiones_abajo')
place(6, 'laboratorio'); tap_text('1 min', needed=False); tap_text('Empezar'); time.sleep(35); shot('laboratorio_midiendo'); time.sleep(32); shot('laboratorio_resultado'); alive('laboratorio')
place(3, 'perfiles'); tap_text('Crear a partir'); shot('editor')
place(4, 'hud'); place(7, 'sistema'); place(0, 'nucleo_final')
note('fotogramas de la interfaz: ' + ' | '.join(l.strip() for l in sh(f'dumpsys gfxinfo {PKG}').split('\n') if re.search(r'Total frames|Janky frames:|50th|90th|99th', l))[:300])
note('calidad del agujero: ' + ', '.join(re.findall(r'quality: (\w+)', sh('logcat -d -s LrHole:I'))) or 'sin cambios')
sh(f'monkey -p {PKG} --throttle 60 --pct-syskeys 0 --pct-appswitch 0 -s 7 1500 > /dev/null 2>&1', timeout=240); time.sleep(2); shot('despues_del_mono')
crash = sh('logcat -d -b crash')
open(os.path.join(OUT, 'crash.txt'), 'w').write(crash)
open(os.path.join(OUT, 'log.txt'), 'w').write(sh('logcat -d -s LrHole LrSession LrCapture AndroidRuntime Shizuku ShizukuServer ShizukuUserService GameManagerService'))
ok(PKG not in crash, 'ningún cierre', 'hubo cierres:\n' + '\n'.join(crash.split('\n')[:40]))
print(f'\n{len(problems)} problemas')
