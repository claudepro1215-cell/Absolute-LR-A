#!/usr/bin/env python3
"""LR System 1.0 on a booted Android 15: the first gesture opens the panel, also right after unlocking and after an app that hides the bar; the
panel over the lock screen, what it hides there and what it asks the lock for; and the animated wallpaper. With an older APK, the gestures are measured
first on it, to prove that the test sees the mistake.

It proves what Android does. Which of these HyperOS lets an app do is only known on the phone.

usage: bloqueo.py LR-SYSTEM.apk OUTDIR FAKEISLAND.apk [OLDER.apk]
"""
from lr import *
from PIL import Image, ImageChops, ImageStat
import io

FAKE_APK = sys.argv[3]
FAKE = 'dev.absolutelr.fakeisland'
W, H = tuple(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
LEFT, RIGHT = int(W * .12), int(W * .88)

def log(tag='LrPanel'): return [l.split(f'{tag}')[-1].lstrip(' :').strip() for l in sh(f'logcat -d -s {tag}').split('\n') if f' {tag}' in l]
def clean(): sh('logcat -c')
def came(): return 'comes' in log()
def panel(): return bool(re.search(r'Window\{\S+ \S+ LR Panel\}:(?:(?!Window #).)*?mHasSurface=true', sh('dumpsys window windows'), re.S))
def locked(): return 'mDreamingLockscreen=true' in sh('dumpsys window policy; dumpsys window') or 'showing=true' in sh('dumpsys window policy')
def shut():
    if panel(): sh('input keyevent 4'); until(lambda: not panel(), 6)
    time.sleep(.5)
def pull(x, far=.45, ms=220): return f'input swipe {x} 6 {x} {int(H * far)} {ms}'
def picture():
    b = adb('exec-out', 'screencap', '-p', text=False); return Image.open(io.BytesIO(b)).convert('RGB') if b[:4] == b'\x89PNG' else None
def off(): sh('input keyevent 223'); time.sleep(1.2)
def on(): sh('input keyevent 224'); time.sleep(1.6)

def ready(apk):
    adb('uninstall', PKG); note(os.path.basename(apk) + ': ' + adb('install', '-g', apk).strip().split('\n')[-1])
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow'); opens(); sh(f'am force-stop {PKG}'); time.sleep(1)
    # the hole of the panel quiet: this machine draws it with the processor
    open('panel.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"life\">STILL</string><string name=\"zone\">FULL</string><int name=\"version\" value=\"4\" /></map>")
    adb('push', 'panel.xml', '/data/local/tmp/panel.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/panel.xml /data/data/{PKG}/shared_prefs/panel.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}/shared_prefs'); time.sleep(1)
    sh(f'cmd notification allow_listener {PKG}/{PKG}.phone.NoticeAccess'); opens(); home(); clean(); give()
    ok(until(strip, 40) is not None, 'servicio conectado, con la franja puesta', f'sin franja: {state()}'); time.sleep(3)
    clean(); sh(pull(RIGHT)); until(came, 8); time.sleep(2); shut()

def first(tag, name, n, before, gesture):
    """How many times out of [n] the first gesture is enough."""
    good, bad = 0, []
    for i in range(n):
        before(); clean(); sh(gesture()); until(came, 3); time.sleep(1.6)
        if came() and panel(): good += 1
        else: bad.append(' | '.join(log()[-5:])[:260])
        shut()
    note(f'  {tag}, {name}: {good} de {n} a la primera' + (f'. Sin abrir: {bad[0]}' if bad else '')); return good

def full(wait):
    """An app with the bars hidden, a touch on top as in a game, and out of it."""
    def f():
        sh(f'am start -W -n {FAKE}/.Full'); time.sleep(1.4); sh(f'input tap {RIGHT} 10'); time.sleep(.3)
        sh('input keyevent 4'); time.sleep(wait) # back: before the phone is set up, Android does not listen to the home button
    return f

def gestures(tag):
    r = {}
    r['corto'] = first(tag, 'un gesto corto y lento', 5, lambda: time.sleep(.3), lambda: f'input swipe {RIGHT} 6 {RIGHT} {int(H * .07) + 8} 600')
    r['completa'] = first(tag, 'apenas se sale de una app en pantalla completa', 8, full(.5), lambda: pull(RIGHT))
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW deny'); off(); on(); sh('wm dismiss-keyguard'); time.sleep(1.5)
    r['sin_permiso'] = first(tag, 'lo mismo, sin el permiso de mostrar sobre otras apps', 6, full(.8), lambda: pull(RIGHT))
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow')
    def relock(): off(); on()
    r['desbloqueo'] = first(tag, 'en el mismo instante de desbloquear', 6, relock, lambda: 'wm dismiss-keyguard; ' + pull(RIGHT, ms=260))
    return r

adb('root'); time.sleep(4); adb('wait-for-device')
# plain Android keeps the swipe from the top for its own panel, except before the phone is set up
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure user_setup_complete 0; locksettings set-disabled false')
note('app de ayuda: ' + adb('install', '-r', '-g', FAKE_APK).strip().split('\n')[-1]); sh(f'am start -W -n {FAKE}/.Home'); time.sleep(2); home()

older = None
if len(sys.argv) > 4: ready(sys.argv[4]); older = gestures('antes')
ready(APK); g = gestures('ahora')
if older: ok(sum(older.values()) < 25, f'la versión anterior muestra el error: {older}', f'la prueba no ve el error en la versión anterior: {older}')
ok(g == {'corto': 5, 'completa': 8, 'sin_permiso': 6, 'desbloqueo': 6}, 'todos los gestos abren a la primera', f'algún gesto no abrió a la primera: {g}')

# ---- the page of the notifications, the first time after the process was closed
for o in ('chat', 'download'): sh(f'am broadcast -n {FAKE}/.Say -a {o}')
p = pid(); sh(f'kill -9 {p}'); ok(until(lambda: pid() not in ('', p) and strip(), 60) is not None, 'cerrado de golpe, Android lo vuelve a iniciar', 'no volvió después de cerrarse')
time.sleep(6); clean(); sh(pull(LEFT)); t = until(lambda: any(l.startswith('notices:') and 'in sight' in l for l in log()), 12); time.sleep(1.5); shot('notificaciones_tras_cierre'); note('  LR: ' + ' | '.join(l for l in log() if 'notice' in l))
ok(panel() and t is not None, 'las notificaciones cargan en la primera apertura', 'la página abrió sin notificaciones'); shut()

# ---- over the lock screen, with a PIN
sh('locksettings set-pin 1234; settings put secure lock_screen_show_notifications 1; settings put secure lock_screen_allow_private_notifications 0'); time.sleep(1)
off(); on(); shot('bloqueo'); ok(strip(), 'bloqueado, la franja está puesta', 'bloqueado, no hay franja')
def sight():
    l = [x for x in log() if x.startswith('notices:') and 'in sight' in x]; m = re.search(r'(\d+) in sight, (\d+) of the system, (\d+) hidden', l[-1] if l else ''); return tuple(map(int, m.groups())) if m else None
clean(); sh(pull(LEFT)); until(sight, 8); time.sleep(2); shot('bloqueo_notificaciones_ocultas'); s = sight(); note(f'  a la vista, del sistema, ocultas: {s}')
ok(panel() and s and s[2] > 0, 'el panel abre sobre el bloqueo y el contenido privado queda oculto', f'el panel sobre el bloqueo no quedó bien: {panel()}, {s}')
# touching one asks for the PIN, and nothing opens before it
sh(f'input tap {W // 2} {int(H * .30)}'); ok(until(lambda: 'lock: asked' in log(), 10) is not None, 'tocar una pide el desbloqueo', f'tocar una no pide nada: {log()[-4:]}'); time.sleep(3); shot('bloqueo_pide_pin')
ok(not panel() and locked(), 'y no abre nada antes', f'al tocar una: panel {panel()}, bloqueado {locked()}')
def front(): return sh('dumpsys activity activities | grep -i ResumedActivity')
def pin(): sh('input text 1234'); time.sleep(.5); sh('input keyevent 66'); return until(lambda: not locked(), 8) is not None
ok(pin() or pin(), 'con el PIN se desbloquea', 'no se desbloqueó'); time.sleep(2); shot('desbloqueado')
# what was touched is done after the PIN, and only then
off(); on(); clean(); sh(pull(RIGHT)); until(panel, 8); time.sleep(3); sh(f'input tap {int(W * .19)} {int(H * .813)}'); until(lambda: 'lock: asked' in log(), 10); time.sleep(3); shot('personalizar_pide_pin'); a = '.MainActivity' in front() and not locked()
pin() or pin(); t = until(lambda: f'{PKG}/.MainActivity' in front(), 10); time.sleep(2); shot('personalizar_abierto'); note('  LR: ' + ' | '.join(log()[-9:]))
ok(not a and t is not None, 'lo que se tocó se abre solo después del PIN', f'lo que se tocó: antes {a}, después {front().strip()[-120:]}'); sh('input keyevent 4'); time.sleep(1); sh(f'am force-stop {FAKE}')
for o in ('chat', 'download'): sh(f'am broadcast -n {FAKE}/.Say -a {o}')
time.sleep(1)
clean(); sh(pull(LEFT)); until(sight, 8); time.sleep(1.8); s = sight(); shot('notificaciones_desbloqueado'); ok(s and s[2] == 0 and s[0] > 0, 'desbloqueado se ve todo el contenido', f'desbloqueado: {s}'); shut()
off(); on(); clean(); sh(pull(RIGHT)); time.sleep(3); shot('bloqueo_controles'); ok(panel(), 'los controles también abren sobre el bloqueo', 'los controles no abren sobre el bloqueo')
off(); time.sleep(.5); on(); ok(not panel(), 'al apagar la pantalla el panel se cierra', 'el panel quedó abierto al apagar la pantalla')
sh('settings put secure lock_screen_allow_private_notifications 1'); off(); on(); clean(); sh(pull(LEFT)); until(sight, 8); s = sight(); ok(s and s[2] == 0 and s[0] > 0, 'si Android permite mostrar el contenido en el bloqueo, LR también', f'con permiso para mostrarlo: {s}'); shut()
sh('wm dismiss-keyguard'); time.sleep(1); sh('input text 1234; input keyevent 66'); time.sleep(2); sh('locksettings clear --old 1234'); home()

# ---- the wallpaper, set as a person would
def nodes():
    sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=40); x = sh('cat /sdcard/w.xml 2>/dev/null')
    try: return [(e.attrib.get('text') or e.attrib.get('content-desc') or '', list(map(int, re.findall(r'\d+', e.attrib['bounds'])))) for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
    except (ET.ParseError, ValueError): return []
def press(*words):
    for _ in range(4):
        for t, b in nodes():
            if any(re.fullmatch(w, t.strip(), re.I) for w in words): sh(f'input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}'); time.sleep(2.5); return t
        time.sleep(1)
    return None
take(); clean()
note('  ' + sh(f'am start -W -a android.service.wallpaper.CHANGE_LIVE_WALLPAPER --ecn android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT {PKG}/dev.absolutelr.wall.HoleWallpaper').strip().replace('\n', ' ')[:200]); time.sleep(6); shot('fondo_vista_previa')
a = press('set wallpaper', 'set', 'apply', 'establecer fondo.*'); b = press('home screen and lock screen', 'home and lock screens?', 'lock screen', 'set'); note(f'  botones: {a}, {b}'); time.sleep(4); home()
info = sh('dumpsys wallpaper'); ok('HoleWallpaper' in info, 'el fondo animado queda puesto', 'el fondo no quedó puesto'); open(os.path.join(OUT, 'wallpaper.txt'), 'w').write(info)
clean(); off(); on(); time.sleep(5); x = picture(); shot('fondo_en_bloqueo'); time.sleep(2.5); y = picture(); shot('fondo_en_bloqueo_despues')
box = (0, int(H * .38), W, int(H * .66)); d = ImageStat.Stat(ImageChops.difference(x.crop(box), y.crop(box))).mean if x and y else [0]; lum = max(ImageStat.Stat(x.crop(box)).mean) if x else 0
ok(locked() and max(d) > .4 and lum > 12, f'en la pantalla de bloqueo se ve y se mueve (cambio {max(d):.1f}, luz {lum:.0f})', f'en el bloqueo no se ve o no se mueve: bloqueado {locked()}, cambio {d}, luz {lum}')
off(); until(lambda: any('seen for' in i for i in log('LrWall')), 12); l = log('LrWall'); note('  fondo: ' + ' | '.join(l[-4:])); ok(any('seen for' in i for i in l), 'con la pantalla apagada deja de dibujar', 'no se detuvo al apagar la pantalla')
on(); sh('wm dismiss-keyguard'); time.sleep(2)

crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash, 'ningún error de la app', 'hubo errores: crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 5000'))
