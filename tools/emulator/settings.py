"""LR Settings used as a person would, on an Android 15. Each control is touched in the app and what happened is read from outside, with ADB: what the app says
about itself is not a proof. Arguments: LR-SETTINGS.apk OUTDIR"""
import atexit, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1:3]
PKG = 'dev.absolutelr.settings.prueba'
ACT = f'{PKG}/dev.absolutelr.settings.MainActivity'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
os.makedirs(OUT, exist_ok=True)
notes, problems, n = [], [], [0]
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
def note(s): notes.append(s); print(s, flush=True)
def ok(cond, what, more=''):
    if not cond: problems.append(f'{what} {more}'.strip())
    note(('bien: ' if cond else 'PROBLEMA: ') + what + (f' [{more}]' if more else '')); return bool(cond)


@atexit.register
def summary():
    log = '' if gone else adb('logcat', '-d', '-b', 'crash,main', '-v', 'brief')
    mine = [l for l in log.splitlines() if 'FATAL EXCEPTION' in l or PKG in l and ('ANR' in l or 'Process:' in l)]
    if any('FATAL' in l for l in mine) and PKG in log[log.find('FATAL EXCEPTION'):][:400]: problems.append('la app se cerró'); open(os.path.join(OUT, 'cierre.txt'), 'w').write(log[max(0, log.find('FATAL EXCEPTION') - 200):][:9000])
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))


def shot(name):
    n[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG': open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b)
def until(cond, sec=8, step=0.3):
    t = time.time()
    while time.time() - t < sec:
        try:
            if cond(): return True
        except (KeyError, TypeError, IndexError): pass
        time.sleep(step)
    return False


class Node:
    def __init__(s, e):
        a = e.attrib
        s.id, s.text, s.said, s.on, s.enabled = a.get('resource-id', ''), a.get('text', ''), a.get('content-desc', ''), a.get('checked') == 'true', a.get('enabled') == 'true'
        s.box = [int(x) for x in re.findall(r'-?\d+', a.get('bounds', '[0,0][0,0]'))]
        s.words = [x.attrib.get('text') or x.attrib.get('content-desc') for x in e.iter('node') if x.attrib.get('text') or x.attrib.get('content-desc')]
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
def find(tag=None, text=None, scroll=True):
    for i in range(7 if scroll else 1):
        for k in look():
            if tag is not None and k.id == tag or text is not None and (k.text == text or k.said == text):
                # half under the bar of gestures, or under the horizon, it is there but a finger does not reach it
                if scroll and i < 6 and k.box[3] > 1270 and k.box[3] - k.box[1] < 500: break
                return k
        if i < 6 and scroll: sh('input swipe 305 980 305 560 260'); time.sleep(0.9)
    return None
def tap(k, at=None):
    x, y = k.mid
    if at is not None: x = int(k.box[0] + (k.box[2] - k.box[0]) * at)
    sh(f'input tap {x} {y}'); time.sleep(0.9)
def touch(tag=None, text=None, at=None, scroll=True):
    k = find(tag, text, scroll)
    if k is None: ok(False, f'encontrar {tag or text}'); shot('falta'); return None
    tap(k, at); return k
def slide(tag, to, frm):
    """The finger, along a slider: from where its knob is to another place, both 0..1. The knob does not reach the ends of the box."""
    k = find(tag); inset = 20
    if k is None: ok(False, f'encontrar {tag}'); return
    x = lambda p: int(k.box[0] + inset + (k.box[2] - k.box[0] - 2 * inset) * p)
    sh(f'input swipe {x(frm)} {k.mid[1]} {x(to)} {k.mid[1]} 500'); time.sleep(1.2)
def stop(tag, i, many):
    k = find(tag); inset = 20
    if k is None: ok(False, f'encontrar {tag}'); return
    sh(f'input tap {int(k.box[0] + inset + (k.box[2] - k.box[0] - 2 * inset) * i / (many - 1))} {k.mid[1]}'); time.sleep(1.2)
def words(): return ' | '.join(x for k in look() for x in [k.text or k.said] if x)

def system(k): return sh(f'settings get system {k}')
def glob(k): return sh(f'settings get global {k}')
def number(s):
    m = re.search(r'-?\d+(\.\d+)?', s or ''); return float(m.group()) if m else None
def volume(stream):
    m = re.search(r'volume is (\d+)', sh(f'cmd media_session volume --stream {stream} --get')); return int(m.group(1)) if m else None
def pid(): return sh(f'pidof {PKG}')
def front(): m = re.search(r'topResumedActivity=.*? ([\w.]+)/([\w.$]+)', sh('dumpsys activity activities')); return (m.group(1), m.group(2)) if m else ('', '')
def opens(page=None): sh(f'am start -W -n {ACT}' + (f' --es page {page}' if page else ''), timeout=90); time.sleep(2.2)
def back(): sh('input keyevent 4'); time.sleep(1.4)
def here(): return front()[0] == PKG
def frames(): m = re.search(r'Total frames rendered: (\d+)', sh(f'dumpsys gfxinfo {PKG}')); return int(m.group(1)) if m else -1


# ------------------------------------------------------------ the first time, with no permission
r = adb('install', '-r', APK, timeout=180)
ok('Success' in r, 'instalar', r.strip()[-80:])
sh('settings put system screen_brightness 100; settings put system screen_brightness_mode 0; settings put system screen_off_timeout 60000; settings put system font_scale 1.0; settings put system accelerometer_rotation 0; settings put system sound_effects_enabled 1')
sh('cmd media_session volume --stream 3 --set 5; cmd media_session volume --stream 4 --set 5')
sh('logcat -c')
t = sh(f'am start -W -n {ACT}', timeout=90)
note('arranque en frío (emulador, sin placa de video): ' + ' '.join(re.findall(r'TotalTime: \d+', t)))
time.sleep(1.0); shot('encendido'); time.sleep(3)
ok(here(), 'abre'); shot('inicio')
w = words()
ok('Pantalla' in w and 'Sonido' in w, 'el inicio muestra Pantalla y Sonido')
ok('Ajustes de Android' in w or find(text='En Ajustes de Android') is not None, 'nombra los ajustes de este teléfono')
opens()
a = frames(); time.sleep(6); b = frames()
ok(b - a <= 2, 'quieto, no dibuja nada', f'{b - a} cuadros en 6 s')

touch('ir.screen'); shot('pantalla_sin_permiso')
ok(find('falta', scroll=False) is not None, 'dice que falta un permiso')
before = system('screen_brightness_mode')
touch('screen.auto'); shot('permiso')
ok(find('permiso.ir', scroll=False) is not None, 'explica el permiso antes de pedirlo')
ok(system('screen_brightness_mode') == before, 'sin permiso no cambia nada')
touch('permiso.ir', scroll=False); time.sleep(1.5); shot('permiso_android')
ok(front()[0] == 'com.android.settings', 'lleva a la pantalla de Android', '/'.join(front()))
sh(f'appops set {PKG} WRITE_SETTINGS allow'); back()
if not here(): opens()
ok(until(lambda: find('falta', scroll=False) is None), 'al volver, ya no falta')

# ------------------------------------------------------------ Pantalla
def text_of(tag): k = find(tag); return ' '.join(k.words) if k else ''
opens('screen')
slide('screen.brightness.control', 0.85, 0.62)
v = number(system('screen_brightness')); ok(v is not None and v > 120, 'el brillo sube con el dedo', f'100 → {v}'); shot('brillo')
stop('screen.brightness.control', 1, 5)
v = number(system('screen_brightness')); ok(v is not None and 2 < v < 25, 'y con un toque va a donde se tocó', f'{v}')
sh('settings put system screen_brightness 255')
ok(until(lambda: '100 %' in text_of('screen.brightness')), 'un cambio hecho afuera se ve al instante')
touch('screen.auto'); ok(until(lambda: system('screen_brightness_mode') == '1'), 'brillo automático')
touch('screen.auto'); ok(until(lambda: system('screen_brightness_mode') == '0'), 'y de vuelta')
stop('screen.timeout.control', 4, 6); ok(until(lambda: system('screen_off_timeout') == '300000'), 'apagar la pantalla a los 5 minutos', system('screen_off_timeout'))
touch('screen.rotation'); ok(until(lambda: system('accelerometer_rotation') == '1'), 'girar la pantalla')
time.sleep(1.2); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0')
p = pid(); stop('screen.font.control', 2, 5)
ok(until(lambda: number(system('font_scale')) == 1.15), 'letra grande', system('font_scale')); time.sleep(1.5); shot('letra_grande')
ok(pid() == p and here(), 'la app sigue en el mismo lugar al cambiar la letra')
stop('screen.font.control', 1, 5); ok(until(lambda: number(system('font_scale')) == 1.0), 'letra normal', system('font_scale'))
opens('screen'); shot('pantalla')

# ------------------------------------------------------------ Sonido
back(); opens('sound'); time.sleep(0.5); shot('sonido')
slide('sound.media.control', 0.9, 5 / 15); v = volume(3); ok(v is not None and v >= 11, 'volumen multimedia', f'5 → {v}')
k = find('sound.alarm.control'); a = volume(4)
if k: sh(f'input tap {k.box[2] - 24} {k.mid[1]}'); time.sleep(1.2)
ok(volume(4) != a, 'volumen de alarmas', f'{a} → {volume(4)}')
a = volume(2); slide('sound.ring.control', 0.15, 0.6); ok(volume(2) != a, 'volumen de llamadas', f'{a} → {volume(2)}')
a = volume(5); stop('sound.notice.control', 3, 8); ok(until(lambda: volume(5) == 3), 'volumen de notificaciones', f'{a} → {volume(5)}')
a = volume(0); slide('sound.call.control', 0.95, 0.5); ok(volume(0) != a, 'volumen en llamada', f'{a} → {volume(0)}')
k = find('sound.mode.control'); tap(k, 0.5) if k else None
ok(until(lambda: glob('mode_ringer') == '1'), 'modo vibrar', glob('mode_ringer'))
k = find('sound.mode.control'); tap(k, 0.85) if k else None
ok(find('permiso.ir', scroll=False) is not None and glob('mode_ringer') == '1', 'Silencio pide su permiso y mientras tanto no cambia nada'); shot('permiso_silencio')
back(); sh(f'cmd notification allow_dnd {PKG}'); opens('sound')
k = find('sound.mode.control'); tap(k, 0.85) if k else None
def ringer(): m = re.search(r'mode \(external\) = (\w+)', sh('dumpsys audio')); return m.group(1) if m else ''
ok(until(lambda: ringer() == 'SILENT' and glob('zen_mode') != '0'), 'modo silencio, que en Android prende No molestar', f"{ringer()}, no molestar {glob('zen_mode')}"); shot('silencio')
k = find('sound.mode.control'); tap(k, 0.15) if k else None
ok(until(lambda: ringer() == 'NORMAL'), 'modo sonido', f"{ringer()}, no molestar {glob('zen_mode')}")
sh('cmd notification set_dnd off'); time.sleep(1)
touch('sound.quiet'); ok(until(lambda: glob('zen_mode') != '0'), 'No molestar', glob('zen_mode'))
touch('sound.quiet'); ok(until(lambda: glob('zen_mode') == '0'), 'y se apaga', glob('zen_mode'))
tone = system('alarm_alert'); touch('sound.tone.alarm'); time.sleep(1.5); shot('tonos')
k = next((k for k in look() if 420 < k.box[1] < 1150 and k.text and k.text not in ('Ninguno', 'Tono de alarma')), None)
if ok(k is not None, 'lista los tonos del teléfono'):
    all = [k for k in look() if k.text and 640 < k.box[1] < 1180 and k.text not in ('Ninguno', 'Otro sonido', 'Usar este', 'Tono de alarma')]
    tap(all[-1]); note('elige ' + all[-1].text); touch('tonos.usar', scroll=False)
    ok(until(lambda: system('alarm_alert') != tone), 'tono de alarma', f'{tone[-30:]} → {system("alarm_alert")[-40:]}')
def other(tag, key, what):
    """Chooses another sound of the list, the last one in sight, and looks whether Android has it."""
    old = system(key); touch(tag); time.sleep(1.5)
    seen = [k for k in look() if k.text and 640 < k.box[1] < 1180 and k.text not in ('Ninguno', 'Otro sonido', 'Usar este', what)]
    if not ok(len(seen) > 2, f'lista de {what}'): back(); return
    tap(seen[-1]); touch('tonos.usar', scroll=False)
    ok(until(lambda: seen[-1].text in system(key).replace('%20', ' ') and system(key) != old), what, f'{seen[-1].text}: {system(key)[-44:]}')
other('sound.tone.ring', 'ringtone', 'Tono de llamada'); other('sound.tone.notice', 'notification_sound', 'Tono de notificación')
touch('sound.touch'); ok(until(lambda: system('sound_effects_enabled') == '0'), 'sonidos al tocar'); shot('sonido_abajo')

# ------------------------------------------------------------ the history, and going back
opens('history'); shot('historial')
ks = look(); goes = [k for k in ks if k.id.startswith('volver.')]
ok(len(goes) >= 4, 'el historial tiene los cambios', f'{len(goes)} a la vista')
ok(until(lambda: find('volver.' + goes[0].id.split('.')[1], scroll=False) is not None), 'el último está arriba')
touch(goes[0].id, scroll=False); ok(until(lambda: system('sound_effects_enabled') == '1'), 'deshacer desde el historial: sonidos al tocar'); shot('historial_deshecho')
ok('Deshecho' in words(), 'queda marcado como deshecho')
touch(goes[3].id, scroll=False); ok(until(lambda: system('alarm_alert').split('?')[0] == tone.split('?')[0]), 'deshacer el tono de alarma, tres cambios más atrás', system('alarm_alert')[-40:])
opens(); 
while find('volver', scroll=False): back()
opens('screen'); old = system('screen_off_timeout'); stop('screen.timeout.control', 1, 6); ok(until(lambda: system('screen_off_timeout') == '30000'), 'otro cambio, para deshacerlo desde el inicio')
while find('volver', scroll=False): back()
time.sleep(1); shot('ultimo_cambio')
touch('deshacer'); ok(until(lambda: system('screen_off_timeout') == old), 'deshacer desde el inicio', system('screen_off_timeout'))
sh(f'am force-stop {PKG}'); opens('history')
ok('Apagar la pantalla' in words(), 'el historial sigue después de cerrar la app')

# ------------------------------------------------------------ the search
back(); touch('buscar', scroll=False); time.sleep(1.2); shot('buscar')
def write(q):
    k = find('escribir', scroll=False)
    if k: tap(k)
    sh('input keycombination 113 29; input keyevent 67'); sh(f"input text '{q}'"); time.sleep(1.6)
write('brillo'); shot('buscar_brillo'); ids = [k.id for k in look()]
ok('screen.brightness' in ids and 'screen.auto' in ids, 'buscar brillo')
touch('screen.auto', scroll=False); ok(until(lambda: system('screen_brightness_mode') == '1'), 'el control funciona desde el resultado'); touch('screen.auto', scroll=False)
write('volumen%salarma'); ok('sound.alarm' in [k.id for k in look()], 'buscar con dos palabras')
write('brlilo'); ok('screen.brightness' in [k.id for k in look()], 'buscar con un error')
write('wifi'); shot('buscar_wifi'); touch('network.wifi', scroll=False); time.sleep(1.5)
ok(front()[0] == 'com.android.settings', 'una puerta abre los ajustes del teléfono', '/'.join(front())); shot('wifi_android')
back(); ok(until(here), 'y se vuelve a LR')
write('letra'); k = find(text='Tamaño de letra', scroll=False); tap(k) if k else None; time.sleep(1.5); shot('buscar_ir')
ok(find('pagina.screen', scroll=False) is not None, 'el nombre lleva a su página')

# ------------------------------------------------------------ what this phone allows
while find('volver', scroll=False): back()
opens('phone'); shot('telefono')
def picture(): return [system(k) for k in ('screen_brightness', 'screen_brightness_mode', 'screen_off_timeout', 'accelerometer_rotation', 'sound_effects_enabled', 'font_scale')] + [volume(3), volume(4)]
a = picture(); touch('probar'); time.sleep(6); b = picture(); shot('probado')
ok(a == b, 'probar deja todo como estaba', f'{a} → {b}' if a != b else '')
opens(); 
while find('volver', scroll=False): back()
opens('phone'); seen = {}
for _ in range(6):
    for k in look():
        if len(k.words) == 2 and re.match('Funciona|No respondió|Sin probar', k.words[1] or ''): seen[k.words[0]] = k.words[1]
    sh('input swipe 305 980 305 560 260'); time.sleep(0.8)
bad = [k for k, v in seen.items() if v.startswith('No respondió')]
ok(len(seen) >= 16 and not bad and not any(v.startswith('Sin probar') for v in seen.values()), 'dice qué funciona acá', '; '.join(f'{k}: {v.split(" · ")[0]}' for k, v in seen.items())); shot('telefono_abajo')

# ------------------------------------------------------------ what can go wrong
while find('volver', scroll=False): back()
opens('screen'); sh(f'appops set {PKG} WRITE_SETTINGS deny'); before = system('screen_brightness_mode')
touch('screen.auto'); time.sleep(1)
ok(system('screen_brightness_mode') == before and here(), 'si el permiso se retira con la app abierta, no cambia nada ni se cierra'); shot('permiso_retirado')
sh(f'appops set {PKG} WRITE_SETTINGS allow'); back(); opens()
sh('settings put system user_rotation 1'); time.sleep(3); shot('horizontal'); ok(here() and pid() != '', 'en horizontal'); sh('settings put system user_rotation 0'); time.sleep(2)
for _ in range(12): sh('input tap 305 700; input keyevent 4')
time.sleep(1.5); opens(); ok(here(), 'entrar y salir rápido doce veces')
sh('input keyevent 3'); time.sleep(3)
s = sh(f'dumpsys activity services {PKG}'); ok('ServiceRecord' not in s, 'fuera de la vista no deja ningún servicio')
ok(PKG not in sh('dumpsys alarm | grep -E "^ +(RTC|ELAPSED)"') and PKG not in sh(f'dumpsys jobscheduler | grep "JOB #.*{PKG}"'), 'ni alarmas ni tareas')
def cpu():
    x = sh(f'cat /proc/{pid().split()[0]}/stat').rsplit(')', 1)[-1].split(); return int(x[11]) + int(x[12])
if pid(): a = cpu(); time.sleep(8); b = cpu(); ok(b - a <= 5, 'ni gasta procesador', f'{(b - a) * 10} ms en 8 s')
m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo {PKG}')); note(f'memoria: {int(m.group(1)) // 1024} MB' if m else 'memoria: sin dato')

# ------------------------------------------------------------ the movements, as this machine can draw them
while find('volver', scroll=False): back()
opens(); touch('ir.sound', scroll=False); sh('input swipe 1 700 330 700 350'); time.sleep(1.6)
ok(find('inicio', scroll=False) is not None and find('pagina.sound', scroll=False) is None and here(), 'volver con el gesto desde el borde')
def rhythm(pkg):
    """How long the half of the frames took while a list goes up and down. This machine has no graphics card: it only says one thing against another."""
    sh(f'dumpsys gfxinfo {pkg} reset')
    for _ in range(3): sh('input swipe 305 1000 305 400 500'); sh('input swipe 305 400 305 1000 500')
    t = sh(f'dumpsys gfxinfo {pkg} framestats')
    m = re.search(r'(Flags,.*?)\n(.*?)\n---PROFILEDATA---', t, re.S)
    if not m: return 'sin dato'
    h = m.group(1).strip(',').split(','); rows = [dict(zip(h, map(int, l.strip(',').split(',')))) for l in m.group(2).splitlines() if l[:2] == '0,']
    def half(a, b): v = sorted(r[b] - r[a] for r in rows if r.get(a) and r.get(b, 0) > r[a]); return round(v[len(v) // 2] / 1e6, 1) if v else None
    return f"{len(rows)} cuadros, app {half('HandleInputStart', 'SyncQueued')} ms, dibujo {half('SyncStart', 'FrameCompleted')} ms"
sh(f'cmd package compile -m speed -f {PKG}', timeout=180); sh(f'am force-stop {PKG}'); opens(); time.sleep(2) # as the phone leaves it after a night
a = rhythm(PKG); touch('ir.screen', scroll=False); b = rhythm(PKG); back()
sh('am start -W -a android.settings.SETTINGS'); time.sleep(3); c = rhythm('com.android.settings'); sh('input keyevent 3'); time.sleep(1)
note(f'ritmo sin placa de video, la mitad de los cuadros. Inicio con el agujero: {a}. Pantalla: {b}. Ajustes de Android en la misma máquina: {c}')
opens(); k = find('ir.screen', scroll=False); X, Y = k.mid if k else (305, 590)
def film(name, *steps):
    q = subprocess.Popen([ADB, 'shell', 'screenrecord --time-limit 12 --bit-rate 6000000 /sdcard/v.mp4'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(1.2)
    for s in steps: sh(s) if isinstance(s, str) else time.sleep(s)
    time.sleep(0.8); sh('pkill -INT screenrecord'); time.sleep(1.5); q.wait(timeout=20); adb('pull', '/sdcard/v.mp4', os.path.join(OUT, name + '.mp4'))
film('movimiento', 'input swipe 305 1000 305 500 700', 1.2, 'input swipe 305 500 305 1000 700', 1.2, f'input tap {X} {Y}', 2.2, 'input swipe 305 1000 305 500 600', 1.0, 'input keyevent 4', 1.8)
