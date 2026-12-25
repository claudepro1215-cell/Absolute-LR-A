#!/usr/bin/env python3
"""The "Grabar" button of LR System on a booted emulator, next to a stand-in for the recorder of Xiaomi (tools/fakerecorder) and the real
Shizuku. With an older APK, it is measured first on it, to prove that the test sees the mistake.

It says whether the touch arrives in plain Android 15, and that there is always something on the screen if it does not. What the
control centre of HyperOS does with that same touch is only known on the phone.

usage: record.py LR-SYSTEM.apk OUTDIR FAKERECORDER.apk SHIZUKU.apk [OLDER.apk]
"""
from lr import *

FAKE_APK, SHIZUKU = sys.argv[3:5]
REC, SHI = 'com.miui.screenrecorder', 'moe.shizuku.privileged.api'
BUTTON = f'{REC}/{REC}.service.QuickService'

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
def tap_text(label, wait=1.5):
    for e in nodes():
        if label.lower() in (e.get('text', '') + '|' + e.get('content-desc', '')).lower(): tap(box(e), wait); return True
    return False
def size(): return tuple(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
W, H = size()
def top(): return sh('dumpsys activity activities | grep topResumedActivity')
def recording(): return 'isForeground=true' in sh(f'dumpsys activity services {REC}')
def heard(): return [l.split('FakeRecorder: ')[-1].strip() for l in sh('logcat -d -s FakeRecorder:I').split('\n') if 'FakeRecorder: ' in l]
def stop():
    # not by force: Android stops handing touches over to an app that was stopped that way
    sh('cmd statusbar collapse')
    if recording(): sh(f'am broadcast -a stop -n {REC}/.Stop')
    home()

def tiles(with_it):
    """Through the order of Android: since 15 its panel puts back whatever somebody else writes in the setting."""
    sh('settings put secure user_setup_complete 1'); time.sleep(1)
    sh(f'cmd statusbar {"add" if with_it else "remove"}-tile {BUTTON}'); time.sleep(4)
    now = sh('settings get secure sysui_qs_tiles').strip(); note('  panel de Android: ' + now)
    return (REC in now) == with_it

def shizuku():
    base = os.path.dirname(sh(f'pm path {SHI}').strip().split(':', 1)[-1])
    sh('pkill -f shizuku_server'); time.sleep(1); sh(f'su 2000 {base}/lib/x86_64/libshizuku.so', timeout=40); time.sleep(4)
    return 'shizuku_server' in sh('ps -A -o NAME')

B = {}
def ready(apk):
    adb('uninstall', PKG); note(os.path.basename(apk) + ': ' + adb('install', '-g', apk).strip().split('\n')[-1])
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow; pm grant {PKG} moe.shizuku.manager.permission.API_V23')
    opens(); sh(f'am force-stop {PKG}'); time.sleep(1)
    # few buttons, and the hole quiet: this machine draws it with the processor
    open('panel.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"tiles\">bluetooth,torch,location,record</string><string name=\"life\">STILL</string><int name=\"version\" value=\"3\" /></map>")
    adb('push', 'panel.xml', '/data/local/tmp/panel.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; cp /data/local/tmp/panel.xml /data/data/{PKG}/shared_prefs/panel.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; restorecon -R /data/data/{PKG}/shared_prefs; am force-stop {PKG}'); time.sleep(1)
    ok(shizuku(), 'Shizuku corre como ADB', 'Shizuku no arrancó')
    opens()
    for _ in range(4):  # its permission is asked for from the app
        l = nodes(); e = [x for x in l if 'Falta permitirle' in x.get('text', '')]
        if e:
            y = box(e[-1])[1]; b = [box(x) for x in l if x.get('text') == 'Permitir']
            if b: tap(min(b, key=lambda v: abs(v[1] - y)), 2.5); shot('permiso_shizuku'); tap_text('Allow all the time') or tap_text('Permitir siempre')
            break
        sh(f'input swipe {W // 2} {int(H * .8)} {W // 2} {int(H * .35)} 300'); time.sleep(1)
    sh(f'am start -n {PKG}/.MainActivity --activity-clear-task'); time.sleep(4); tap_text('Ver el panel', 4); shot('panel_en_la_app')
    B.clear(); B.update({e['content-desc']: box(e) for e in nodes() if e.get('content-desc')})
    sh('input keyevent 4'); time.sleep(1.5); home(); give()
    ok(until(healthy, 40) is not None, 'servicio conectado', f'sin servicio: {state()}')
    return ok('Grabar' in B, 'el botón «Grabar» está', 'falta «Grabar»: ' + ', '.join(sorted(B)))

def press(name, sec=14, until_=None):
    """Opens the panel with the finger and touches Grabar. Returns the seconds until [until_], or None."""
    # plain Android keeps the swipe from the top for its own panel, except before the phone is set up; and then its own panel does not open
    sh('settings put secure user_setup_complete 0'); time.sleep(.8)
    sh(f'logcat -c; input swipe {int(W * .8)} 6 {int(W * .8)} {int(H * .55)} 220'); time.sleep(3); sh('settings put secure user_setup_complete 1'); time.sleep(1); shot(name + '_antes')
    tap(B['Grabar'], .1); t = until(until_ or recording, sec, .25); time.sleep(1); shot(name + '_despues')
    open(os.path.join(OUT, name + '.txt'), 'w').write(sh('logcat -d -s LrRecorder FakeRecorder AndroidRuntime ActivityManager'))
    note(f'  {name}: {"en %.1f s" % t if t is not None else "nada en %d s" % sec}; el grabador oyó {heard()}; arriba {top().strip()[-90:]}'); return t

adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; settings put secure user_setup_complete 0; settings put global fake_recorder_deaf 0')
note('grabador falso: ' + adb('install', '-r', '-g', FAKE_APK).strip().split('\n')[-1]); note('Shizuku: ' + adb('install', '-r', SHIZUKU).strip().split('\n')[-1])
sh(f'am start -W -n {REC}/.Home'); time.sleep(2); home()  # an app that was never opened does not count for Android
ok(tiles(True), 'el botón del grabador está en el panel de Android', 'Android no puso el botón del grabador')

# what Android itself does with the order, with nothing of LR in between
def order(name):
    sh('logcat -c'); said = sh(f'cmd statusbar click-tile {BUTTON}; echo salida $?').strip(); time.sleep(4); shot(name); note(f'  {name}: Android contesta «{said}», el grabador oyó {heard()}'); return 'touched' in heard()
time.sleep(45)  # Android keeps a button connected for half a minute after using it
closed = order('android_panel_cerrado')
sh('logcat -c; cmd statusbar expand-settings'); time.sleep(2.5); late = heard(); note(f'  al abrir el panel después, el grabador oyó {late}'); stop()
sh('cmd statusbar expand-settings'); time.sleep(1.5); opened_ = order('android_panel_abierto'); stop()
ok(not closed and opened_, 'Android guarda el toque con su panel cerrado, y lo entrega abierto', f'Android no se comporta como se creía: cerrado {closed}, abierto {opened_}')

if len(sys.argv) > 5:
    if ready(sys.argv[5]):
        t = press('version_anterior', 10)
        ok(t is None and 'touched' not in heard() and REC not in top(), 'la versión anterior muestra el error: se toca Grabar y no pasa nada', 'la prueba no ve el error de la versión anterior')
    stop()

if ready(APK):
    t = press('con_su_boton'); ok(t is not None and heard()[:1] == ['touched'] and REC not in top(), 'Grabar toca el botón original, el grabador arranca y no se abre nada más', 'el grabador no arrancó')
    time.sleep(3); ok(heard().count('touched') == 1, 'lo toca una sola vez', f'lo tocó de más: {heard()}'); shot('panel_del_sistema_cerrado')
    t = press('tocar_otra_vez', until_=lambda: not recording()); ok(t is not None, 'tocar otra vez lo detiene', 'no se detuvo'); stop()

    sh('settings put global fake_recorder_deaf 1'); opened = lambda: f'{REC}/.Home' in top()
    a = press('boton_sordo', until_=opened); ok(a is not None and not recording(), 'si el botón no responde, abre el grabador', 'el botón no responde y no se abrió nada'); stop()
    b = press('boton_sordo_otra_vez', until_=opened); ok(b is not None and b < 3 and not heard(), 'la segunda vez lo abre directo', f'la segunda vez: {b}, {heard()}'); stop()

    sh('settings put global fake_recorder_deaf 0'); tiles(False)
    t = press('sin_su_boton_en_el_panel', until_=opened); ok(t is not None, 'si su botón no está en el panel del sistema, abre el grabador', 'sin el botón en el panel no pasó nada'); stop()
    tiles(True); t = press('de_vuelta_en_el_panel'); ok(t is not None, 'puesto en el panel, vuelve a tocarlo', 'no volvió a probar el botón'); stop()

    sh('pkill -f shizuku_server'); time.sleep(3)
    t = press('sin_shizuku', until_=opened); ok(t is not None, 'sin Shizuku abre el grabador', 'sin Shizuku no se abrió nada'); stop()
    ok(healthy(), 'el panel sigue en su lugar', f'el servicio quedó mal: {state()}')

crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); ok(PKG not in crash, 'ningún error de la app', 'hubo errores: crash.txt')
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 4000'))
