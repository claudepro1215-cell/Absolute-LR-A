#!/usr/bin/env python3
"""Uses LR System on a booted emulator, next to a stand-in for the battery centre of Xiaomi (tools/fakemiui).

It checks that nothing crashes, that the panel opens and closes for ever without leaving anything behind, that the hole moves and
stops, that the buttons of the battery modes touch the doors that HyperOS has, and that all of it survives a restart.
It says NOTHING about how fluid it is on the phone, nor about what the real HyperOS does behind those doors.

usage: system.py LR-SYSTEM.apk FAKEMIUI.apk SHIZUKU.apk OUTDIR
"""
import atexit, io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageChops, ImageStat

APK, FAKE_APK, SHIZUKU, OUT = sys.argv[1:5]
PKG, FAKE, SHI = 'dev.absolutelr.system', 'com.miui.securitycenter', 'moe.shizuku.privileged.api'
SERVICE = f'{PKG}/{PKG}.panel.PanelService'
SAVE, FAST, EXTREME = 'POWER_SAVE_MODE_OPEN', 'POWER_PERFORMANCE_MODE_OPEN', 'POWER_SUPERSAVE_MODE_OPEN'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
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
def ok(cond, good, wrong): note('bien: ' + good) if cond else bad(wrong); return bool(cond)


@atexit.register
def summary(): open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))


def picture():
    b = adb('exec-out', 'screencap', '-p', text=False)
    return Image.open(io.BytesIO(b)).convert('RGB') if b[:4] == b'\x89PNG' else None


def shot(name):
    n[0] += 1
    p = picture()
    if p: p.save(os.path.join(OUT, f'{n[0]:02d}_{name}.png'))
    return p


def nodes():
    """What is on the screen. Android stops the accessibility services while it looks: never with the panel open."""
    for _ in range(3):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=40)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.6)
    return []


def box(e): return list(map(int, re.findall(r'-?\d+', e['bounds'])))
def said(e): return e.get('text', '') + '|' + e.get('content-desc', '')
def tap(b, wait=1.0): sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}'); time.sleep(wait)
def tap_text(label, wait=1.5, needed=True):
    for e in nodes():
        if label.lower() in said(e).lower(): tap(box(e), wait); return True
    if needed: bad(f'no aparece «{label}»')
    return False


def until(cond, sec, step=0.4):
    t = time.time()
    while time.time() - t < sec:
        if cond(): return time.time() - t
        time.sleep(step)
    return None


def alive(what):
    if sh(f'pidof {PKG}').strip(): return True
    bad(f'la app se cerró: {what}'); return False


def pss():
    t = sh(f'dumpsys meminfo $(pidof {PKG} | cut -d" " -f1)')
    m = re.search(r'TOTAL PSS:\s+(\d+)', t) or re.search(r'TOTAL\s+(\d+)', t)
    g = re.search(r'Graphics:\s+(\d+)', t)
    return (int(m.group(1)) / 1024 if m else -1), (int(g.group(1)) / 1024 if g else -1)


def cpu():
    """Seconds of processor used by the app until now, and by the thread of the hole."""
    pid = sh(f'pidof {PKG}').split()[0]
    def used(s): f = s[s.rindex(')') + 2:].split(); return (int(f[11]) + int(f[12])) / 100
    whole = used(sh(f'cat /proc/{pid}/stat'))
    hole = sum(used(l) for l in sh(f'cat /proc/{pid}/task/*/stat').split('\n') if '(lr-hole)' in l)
    return whole, hole


def key(k): return sh(f'settings get system {k}').strip()
def low(): return sh('settings get global low_power').strip()
def fake(): return sh('logcat -d -s FakeMiui:I')
def top(): return sh('dumpsys activity activities | grep topResumedActivity')


def windows():
    """The windows of the panel, with or without a surface."""
    t = sh('dumpsys window windows'); got = {}
    for part in re.split(r'\n\s*Window #\d+ ', t):
        m = re.match(r'Window\{\S+ \S+ (LR Panel[^}]*)\}', part)
        if m: got[m.group(1)] = 'mHasSurface=true' in part
    return got


def panel(): return windows().get('LR Panel') is True
def pull(x=0.8, ms=220, far=0.55): sh(f'input swipe {int(W * x)} 6 {int(W * x)} {int(H * far)} {ms}')
def back(): sh('input keyevent 4')
def shade(on):
    """Plain Android hands a swipe from the top over to its own status bar, whoever has it. The HyperOS of the phone does not: 0.1 proved it. It does not either before the phone is set up."""
    sh('cmd statusbar collapse; settings put secure user_setup_complete ' + str(int(on))); time.sleep(0.8)
def said_panel(k=6): return ' | '.join(l.split('LrPanel : ')[-1] for l in sh('logcat -d -s LrPanel').strip().split('\n')[-k:])
def colour(p, b):
    """The colour inside a button, away from its icon."""
    w, h = b[2] - b[0], b[3] - b[1]
    return ImageStat.Stat(p.crop((b[0] + w // 8, b[1] + h // 6, b[0] + w // 4, b[1] + h // 3))).mean
def lit(name):
    c = colour(picture(), B[name]); return c[2] > 120 and c[2] > c[0] * 1.5


# ---------------------------------------------------------------- the phone of the test
note('LR System: ' + adb('install', '-r', '-g', APK).strip().split('\n')[-1])
note('centro de batería falso: ' + adb('install', '-r', '-g', '--bypass-low-target-sdk-block', FAKE_APK).strip().split('\n')[-1])
adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put secure show_ime_with_hard_keyboard 0; dumpsys battery unplug; dumpsys battery set level 80')
sh(f'pm grant {FAKE} android.permission.WRITE_SECURE_SETTINGS; appops set {FAKE} WRITE_SETTINGS allow')
note('avisos del falso: ' + (sh(f'pm grant {FAKE} android.permission.POST_NOTIFICATIONS; cmd appops set {FAKE} POST_NOTIFICATION allow').strip()[:200] or 'permitidos'))
for k in (SAVE, FAST, EXTREME): sh(f'settings put system {k} 0')
sh(f'am start -W -n {FAKE}/com.miui.powercenter.PowerMainActivity', timeout=90); time.sleep(3); sh('input keyevent 3')
sh('settings put global hide_error_dialogs 1; wm disable-blur 1')  # here the blur is done by the processor
time.sleep(15)
a, b = sorted(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])); W, H = a, b
note(f'pantalla {W}×{H}')

# what 0.1 would have left saved: the update must keep it and add the performance button
sh(f'am start -W -n {PKG}/.MainActivity', timeout=90); time.sleep(6)
sh(f'am force-stop {PKG}')
def saved(life):
    """What 0.1 would have left saved, with the hole as this part of the test needs it: this machine draws it with the processor."""
    sh(f'am force-stop {PKG}'); time.sleep(1)
    old = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"zone\">RIGHT</string><string name=\"accent\">ULTRAMARINE</string><float name=\"hole\" value=\"0.72\" /><string name=\"tiles\">bluetooth,torch,saver,rotation,location,quiet,sound,plane,nfc,shot,gaming,center</string><string name=\"life\">" + life + "</string></map>"
    open('panel.xml', 'w').write(old); adb('push', 'panel.xml', '/data/local/tmp/panel.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/panel.xml /data/data/{PKG}/shared_prefs/panel.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}/shared_prefs')
    sh(f'am force-stop {PKG}'); time.sleep(1)  # Shizuku wakes the app up at once: it may have read the old ones
saved('STILL')

def service():
    sh(f'settings put secure enabled_accessibility_services {SERVICE}; settings put secure accessibility_enabled 1'); time.sleep(5)

def frozen():
    """Android writes down where every thread was when an app stopped answering."""
    l = sh('ls /data/anr').split()
    for f in l[-3:]: open(os.path.join(OUT, 'anr_' + f), 'w').write(sh(f'cat /data/anr/{f}', timeout=90)[:600000])
    return [f for f in l if PKG in sh(f'head -c 3000 /data/anr/{f}')]

# ---------------------------------------------------------------- Shizuku, as ADB
sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow; cmd notification allow_dnd {PKG}')
def shizuku(uid):
    base = os.path.dirname(sh(f'pm path {SHI}').strip().split(':', 1)[-1])
    sh('pkill -f shizuku_server'); time.sleep(1)
    out = sh(f'su {uid} {base}/lib/x86_64/libshizuku.so', timeout=40)
    time.sleep(4)
    return 'shizuku_server' in sh('ps -A -o NAME')
linked = False
if os.path.exists(SHIZUKU):
    note('Shizuku: ' + adb('install', '-r', SHIZUKU).strip().split('\n')[-1])
    sh(f'pm grant {PKG} moe.shizuku.manager.permission.API_V23'); sh(f'am start -W -n {SHI}/moe.shizuku.manager.MainActivity'); time.sleep(4)
    linked = shizuku(2000)
ok(linked, 'el servicio de Shizuku corre como ADB', 'Shizuku no arrancó')
sh('logcat -b main,system -c')
sh(f'am start -W -n {PKG}/.MainActivity', timeout=90); time.sleep(6)
shot('app_activar'); alive('primer inicio')
for _ in range(3):  # its permission is asked for from the app
    e = [x for x in nodes() if x.get('text') == 'Shizuku' or 'Falta permitirle' in x.get('text', '')]
    if any('Falta permitirle' in x.get('text', '') for x in e):
        y = [box(x)[1] for x in e][-1]
        b = [box(x) for x in nodes() if x.get('text') == 'Permitir']
        if b: tap(min(b, key=lambda v: abs(v[1] - y)), 2); shot('permiso_shizuku'); tap_text('Allow all the time', needed=False) or tap_text('Permitir siempre', needed=False)
        break
    sh(f'input swipe {W // 2} {int(H * 0.8)} {W // 2} {int(H * 0.35)} 300'); time.sleep(1)

# ---------------------------------------------------------------- the panel inside the app: where each button is
sh(f'am start -n {PKG}/.MainActivity --activity-clear-task'); time.sleep(3)
SEE = [box(e) for e in nodes() if e.get('text') == 'Ver el panel']
tap_text('Ver el panel', 3.5)
shot('panel_en_la_app')
B = {e['content-desc']: box(e) for e in nodes() if e.get('content-desc')}
if SEE: B['Ver el panel'] = SEE[0]
for t in ('Ahorro', 'Rendimiento'): ok(t in B, f'el botón «{t}» está', f'falta el botón «{t}»')
note('botones: ' + ', '.join(sorted(B)))
back(); time.sleep(1.5)

# ---------------------------------------------------------------- the panel over everything
service()
sh('input keyevent 3'); time.sleep(1.5)
note('ventanas: ' + str(windows()))
shade(False)
ok('LR Panel borde' in windows(), 'el servicio puso la franja', 'no está la franja del borde')
m0 = pss(); note(f'memoria con el panel cerrado, sin haberlo abierto: {m0[0]:.0f} MB (gráficos {m0[1]:.0f})')
pull(); time.sleep(0.12); shot('abriendo'); time.sleep(4)
if not ok(panel(), 'se abre con el dedo desde arriba a la derecha', 'no se abre con el dedo'): shot('no_abre'); note('panel: ' + said_panel())
alive('al abrir'); shot('abierto')
m1 = pss(); note(f'memoria con el panel abierto y el agujero quieto: {m1[0]:.0f} MB (gráficos {m1[1]:.0f})')

back(); time.sleep(2.2)
ok(not panel(), 'se cierra con atrás y suelta su superficie', 'el panel no se cerró'); shot('cerrado')
c0 = cpu(); time.sleep(10); c1 = cpu()
note(f'procesador con el panel cerrado, 10 s: app {(c1[0] - c0[0]) * 10:.1f} %, hilo del agujero {(c1[1] - c0[1]) * 10:.1f} %')
ok(c1[1] - c0[1] < 0.03 and c1[0] - c0[0] < 0.25, 'cerrado no trabaja nada', 'cerrado sigue trabajando')

# caught on the way, half open, closed with the finger, touched outside
pull(far=0.08, ms=400); time.sleep(1.6); ok(not panel(), 'un tirón corto vuelve atrás', 'un tirón corto lo dejó abierto')
pull(); time.sleep(0.05); back(); time.sleep(0.1); pull()
saw = until(panel, 6); time.sleep(2); ok(saw is not None and panel(), 'abrir, atrás y abrir otra vez sin esperar', 'no se recuperó al cambiar de idea'); note('panel: ' + said_panel(9)); shot('cambiar_de_idea')
sh(f'input swipe {W // 2} {int(H * 0.9)} {W // 2} {int(H * 0.35)} 140'); time.sleep(2); ok(not panel(), 'se cierra empujando hacia arriba', 'no se cierra con el dedo'); back() if panel() else None
time.sleep(1.5)

# ---------------------------------------------------------------- forty times
t = time.time(); fails = 0
for i in range(40):
    # each one checked, with the patience that a machine without a graphics card needs: what counts is that it never stays half way
    pull(ms=120); fails += until(panel, 6, 0.1) is None
    if i % 3 == 0: time.sleep(0.8)
    back(); fails += until(lambda: not panel(), 8, 0.1) is None
time.sleep(2)
ok(fails == 0 and not panel(), f'40 aperturas y cierres seguidos ({time.time() - t:.0f} s)', f'{fails} fallas en 40 ciclos'); alive('40 ciclos')
time.sleep(6); m2 = pss(); note(f'memoria después de los 40: {m2[0]:.0f} MB (gráficos {m2[1]:.0f})')

# ---------------------------------------------------------------- the battery modes
def press(name, wait): pull(); time.sleep(1.6); tap(B[name], 0.18); p = shot(f'esperando_{name}'); time.sleep(wait)
if linked and 'Ahorro' in B:
    sh('logcat -c')
    press('Ahorro', 5); shot('ahorro_prendido')
    ok(key(SAVE) == '1' and low() == '1', 'ahorro: se prendió el de Xiaomi y el de Android lo siguió', f'ahorro: clave de Xiaomi {key(SAVE)}, low_power {low()}')
    ok(lit('Ahorro'), 'el botón de ahorro quedó encendido', 'el botón de ahorro no se encendió')
    ok(key(EXTREME) == '0', 'el ahorro extremo no se tocó', 'se tocó el ahorro extremo')
    sh(f'settings put system {SAVE} 0'); time.sleep(4); shot('ahorro_apagado_desde_afuera')
    ok(not lit('Ahorro'), 'apagado desde afuera, el botón se entera', 'el botón no se enteró del cambio de afuera')
    sh(f'settings put system {FAST} 1'); time.sleep(2.5); shot('rendimiento_prendido_desde_afuera')
    ok(lit('Rendimiento'), 'rendimiento prendido desde afuera, el botón se entera', 'el botón de rendimiento no se enteró')
    tap(B['Rendimiento'], 4); ok(key(FAST) == '0' and not lit('Rendimiento'), 'rendimiento: se apaga', f'rendimiento no se apagó: {key(FAST)}')
    tap(B['Ahorro'], 5); tap(B['Rendimiento'], 7); shot('de_ahorro_a_rendimiento')
    ok(key(FAST) == '1' and key(SAVE) == '0' and low() == '0', 'de ahorro a rendimiento: uno excluye al otro', f'mezcla de modos: rendimiento {key(FAST)}, ahorro {key(SAVE)}, low_power {low()}')
    ok('original button' not in fake(), 'sin el botón original en el panel de HyperOS, se usa su estado', 'tocó un botón que no está')
    # with the original button in the panel of the system
    sh(f"settings put secure sysui_qs_tiles 'internet,bt,flashlight,custom({FAKE}/com.miui.powercenter.powersaver.PerformanceModeTileService)'"); time.sleep(3)
    sh('logcat -c'); tap(B['Rendimiento'], 6); shot('por_el_boton_original')
    note('por el botón original: ' + ('sí' if 'original button' in fake() else 'no') + f', rendimiento {key(FAST)}')
    ok(key(FAST) == '0', 'rendimiento se apaga con el botón original puesto', 'rendimiento no cambió con el botón original puesto')
    # the extreme saver
    sh(f'settings put system {EXTREME} 1'); time.sleep(2.5); shot('ahorro_extremo')
    tap(B['Ahorro'], 3); shot('pantalla_de_xiaomi')
    ok('PowerMainActivity' in top() and key(EXTREME) == '1', 'con el extremo activo abre la pantalla de Xiaomi y no lo cambia', f'extremo: {key(EXTREME)}, arriba {top().strip()[:120]}')
    sh(f'settings put system {EXTREME} 0; input keyevent 3'); time.sleep(1.5)
    # started by root: the inner door of Xiaomi
    if shizuku(0):
        sh('logcat -c'); press('Rendimiento', 5); tap(B['Ahorro'], 6)
        l = [x.split('provider: ')[-1] for x in fake().split('\n') if 'provider:' in x]; note('con Shizuku como root: ' + ' | '.join(l))
        ok(any('changePerformanceMode' in x and 'true' in x for x in l) and any('changePowerMode' in x and 'true' in x for x in l), 'con root usa la puerta interna de Xiaomi', 'con root no llegó a la puerta interna')
        shot('modos_por_root'); back(); time.sleep(1.5)
    # without Shizuku: opens the screen, and pretends nothing
    sh('pkill -f shizuku_server'); time.sleep(3)
    for k in (SAVE, FAST): sh(f'settings put system {k} 0')
    time.sleep(1); press('Rendimiento', 3); shot('sin_shizuku')
    ok('PowerMainActivity' in top() and key(FAST) == '0', 'sin Shizuku abre la pantalla de Xiaomi', f'sin Shizuku: arriba {top().strip()[:120]}, rendimiento {key(FAST)}')
    sh('input keyevent 3'); time.sleep(1.5); shizuku(2000)

note('panel: ' + said_panel())
# ---------------------------------------------------------------- the notifications
shade(True); pull(0.2); time.sleep(2); shot('izquierda_sin_permiso'); ok(not panel(), 'sin permiso, la izquierda sigue siendo del sistema', 'la izquierda abrió el panel LR sin permiso'); shade(False); time.sleep(1.5)
sh(f'cmd notification allow_listener {PKG}/{PKG}.phone.NoticeAccess'); time.sleep(2)
sh(f'am start -n {PKG}/.MainActivity'); time.sleep(3); sh('input keyevent 3'); time.sleep(1.5)
sh(f'am broadcast -n {FAKE}/com.miui.powercenter.Post'); time.sleep(2)
pull(0.2); time.sleep(0.15); shot('notificaciones_abriendo'); time.sleep(3); p = shot('notificaciones')
ok(panel(), 'con permiso, la izquierda abre las notificaciones LR', 'la izquierda no abrió las notificaciones LR')
sh(f'input swipe {int(W * 0.8)} {int(H * 0.75)} {int(W * 0.15)} {int(H * 0.75)} 200'); time.sleep(1.6); shot('de_notificaciones_a_controles')
sh(f'input swipe {int(W * 0.15)} {int(H * 0.86)} {int(W * 0.8)} {int(H * 0.86)} 200'); time.sleep(1.6); shot('de_controles_a_notificaciones')
def there(): return f'pkg={FAKE}' in sh('dumpsys notification --noredact | grep NotificationRecord')
ok(there(), 'la notificación de prueba existe', 'no se envió la notificación de prueba')
sh('logcat -c')
tap([int(W * 0.90), int(H * 0.215), int(W * 0.96), int(H * 0.225)], 2.5); shot('desplegada')
tap([int(W * 0.10), int(H * 0.305), int(W * 0.40), int(H * 0.315)], 4); shot('responder')
if ok('ReplyActivity' in top(), 'responder abre su ventana, debajo del panel', 'responder no abrió su ventana: ' + top().strip()[:120]):
    sh('input text hola'); time.sleep(1.5); shot('respuesta_escrita'); tap_text('Enviar', 2)
    ok('answered: hola' in fake(), 'la respuesta llegó a la app', 'la respuesta no llegó')
service(); shade(False); sh(f'am broadcast -n {FAKE}/com.miui.powercenter.Post'); time.sleep(2)
pull(0.2); time.sleep(4)
sh(f'input swipe {int(W * 0.2)} {int(H * 0.25)} {int(W * 0.95)} {int(H * 0.25)} 160'); time.sleep(4); shot('una_descartada')
ok(not there(), 'deslizar una la descarta también en el sistema', 'deslizar no la descartó')
back(); time.sleep(2); alive('notificaciones')

# ---------------------------------------------------------------- the hole, alive
sh('logcat -c')
saved('ALIVE')
service(); shade(False); sh('input keyevent 3'); time.sleep(1.5)
pull(); time.sleep(9); shot('agujero_vivo'); ok(panel(), 'se abre con el agujero vivo', 'no se abre con el agujero vivo')
m1 = pss(); note(f'memoria con el agujero vivo: {m1[0]:.0f} MB (gráficos {m1[1]:.0f})')
time.sleep(2); p = picture(); time.sleep(1.2); q = picture()
right = (int(W * 0.55), int(H * 0.30), W, int(H * 0.80))
d = ImageStat.Stat(ImageChops.difference(p.crop(right), q.crop(right)).convert('L')); left = ImageStat.Stat(ImageChops.difference(p.crop((0, int(H * 0.9), W // 3, H)), q.crop((0, int(H * 0.9), W // 3, H))).convert('L'))
note(f'cambio de la imagen en 1,2 s: {d.mean[0]:.2f} junto al agujero (máximo {d.extrema[0][1]}), {left.mean[0]:.2f} lejos')
ok(d.mean[0] > 0.25 and d.extrema[0][1] > 12, 'el agujero negro se mueve', 'el agujero negro no se mueve')
note('agujero: ' + ' | '.join(l.split('LrHole')[-1].strip() for l in sh('logcat -d -s LrHole').strip().split('\n')[-4:]))
c0 = cpu(); time.sleep(5); c1 = cpu(); note(f'procesador con el panel abierto, sin GPU: app {(c1[0] - c0[0]) / 5 * 100:.0f} %, hilo del agujero {(c1[1] - c0[1]) / 5 * 100:.0f} % de un núcleo')
shot('abierto_quieto')
back(); time.sleep(3)
c0 = cpu(); time.sleep(10); c1 = cpu()
note(f'con el agujero vivo y el panel cerrado, 10 s: app {(c1[0] - c0[0]) * 10:.1f} %, hilo del agujero {(c1[1] - c0[1]) * 10:.1f} %')
ok(c1[1] - c0[1] < 0.03, 'cerrado, el agujero no trabaja', 'cerrado, el agujero sigue trabajando')
for i in range(8): pull(ms=150); time.sleep(1.4); back(); time.sleep(1.2)
time.sleep(1); ok(not panel(), 'ocho veces más con el agujero vivo', 'quedó abierto'); alive('agujero vivo')
time.sleep(95); m3 = pss(); note(f'memoria un minuto y medio después de cerrar: {m3[0]:.0f} MB (gráficos {m3[1]:.0f})')

# ---------------------------------------------------------------- the blur that grows with each frame
sh('wm disable-blur 0; input keyevent 3'); time.sleep(2)
if '1' in sh('getprop ro.surface_flinger.supports_background_blur') and not sh('settings get global disable_window_blurs').strip().startswith('1'):
    a = picture(); pull(); time.sleep(9); b = shot('desenfoque')
    def edges(p): g = p.convert('L').crop((0, int(H * 0.90), W, H)); return ImageStat.Stat(ImageChops.difference(g, ImageChops.offset(g, 1, 0))).mean[0] / max(1.0, ImageStat.Stat(g).stddev[0])
    note(f'detalle de lo que hay detrás, abajo de todo: {edges(a):.3f} sin panel, {edges(b):.3f} con panel'); back(); time.sleep(4)
else: note('este emulador no sabe desenfocar')
sh('wm disable-blur 1; input keyevent 3'); time.sleep(1.5)

# ---------------------------------------------------------------- the test of fluidity that the person can do
sh('logcat -c'); sh(f'am start -n {PKG}/.MainActivity --ei page 2'); time.sleep(5); tap([int(W * 0.15), int(H * 0.560), int(W * 0.29), int(H * 0.575)], 1); shot('midiendo')
def turns(): return sh('logcat -d -s LrPanel').count('LrPanel : gone')
until(lambda: turns() >= 20, 240, 4); time.sleep(3); note(f'prueba de fluidez: {turns()} vueltas')
ok(turns() == 20 and not panel(), 'la prueba de fluidez hace sus 20 vueltas y termina', 'la prueba de fluidez no terminó bien')

# ---------------------------------------------------------------- what the app says of itself
sh(f'am start -n {PKG}/.MainActivity --ei page 2'); time.sleep(4); shot('app_telefono')
texts = []
for _ in range(7):
    texts += [e['text'] for e in nodes() if e.get('text') and e['text'] not in texts]
    sh(f'input swipe {W // 2} {int(H * 0.8)} {W // 2} {int(H * 0.25)} 350'); time.sleep(0.9)
open(os.path.join(OUT, 'informe.txt'), 'w').write('\n'.join(texts))
for x in texts:
    if re.search(r'cuadros|ms por cuadro|Último intento|Primer cuadro|Shizuku|Origen|centro de batería', x): note('   informe: ' + x)
ok(any('cuadros en' in x for x in texts), 'el informe trae la medición de fluidez', 'el informe no trae la medición')
sh(f'am start -n {PKG}/.MainActivity --ei page 1'); time.sleep(3); shot('app_panel')

f = frozen(); ok(not f, 'antes de reiniciar, nunca dejó de responder', 'dejó de responder: ' + ', '.join(f)); sh('rm -f /data/anr/*')
open(os.path.join(OUT, 'logcat_antes.txt'), 'w').write(sh('logcat -d -t 6000'))

# ---------------------------------------------------------------- after a restart
sh('sync'); adb('reboot'); time.sleep(10); adb('wait-for-device', timeout=180)
ok(until(lambda: '1' in sh('getprop sys.boot_completed', timeout=20), 240, 3), 'reinició', 'no terminó de reiniciar'); time.sleep(25)
sh('input keyevent 82; wm dismiss-keyguard'); time.sleep(4)
ok('PanelService' in sh('settings get secure enabled_accessibility_services') and until(lambda: 'LR Panel borde' in windows(), 60, 2) is not None, 'después de reiniciar el panel vuelve solo', 'después de reiniciar no volvió')
ok('NoticeAccess' in sh('settings get secure enabled_notification_listeners') and 'allow' in sh(f'appops get {PKG} WRITE_SETTINGS') and 'allow' in sh(f'appops get {PKG} SYSTEM_ALERT_WINDOW'), 'los permisos siguen dados', 'se perdió un permiso')
shade(False); pull(); time.sleep(5); shot('despues_de_reiniciar'); ok(panel(), 'y se abre', 'no se abre después de reiniciar'); back(); time.sleep(2)

f = frozen(); ok(not f, 'nunca dejó de responder', 'dejó de responder: ' + ', '.join(f))
crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash)
ok(PKG not in crash, 'ningún cierre de la app', 'hubo cierres: mirar crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 3000'))
