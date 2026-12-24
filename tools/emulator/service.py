#!/usr/bin/env python3
"""How the accessibility service of LR System lives and dies, on a booted emulator with Android 15.

It goes through what the person does (close the app, take it out of the recent apps, change of app, lock, restart), kills the
process in the ways that can be done here, and compares what the app says of itself with what Android says (dumpsys).
Plain Android is NOT HyperOS: here nobody has the cleaner of Xiaomi. What can be checked is that the two things that its cleaner
looks at to spare a process are there: the type of the service (feedbackType & 7) and an adj of 200 or less.

usage: service.py LR-SYSTEM.apk OUTDIR
"""
from lr import *

# ---------------------------------------------------------------- installed
note('LR System: ' + adb('install', '-r', '-g', APK).strip().split('\n')[-1])
adb('root'); time.sleep(4); adb('wait-for-device')
sh('settings put system screen_off_timeout 1800000; settings put global hide_error_dialogs 1; wm disable-blur 1; locksettings set-disabled false')
sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow'); time.sleep(10)

# ---------------------------------------------------------------- it needs nothing from the app
home(); give()
ok(until(healthy, 40) is not None, 'arranca sin que la app se haya abierto nunca', f'no arrancó solo: {state()}, franja {strip()}')
p = pid()
t = sh('dumpsys accessibility'); m = re.search(r'Service\[label=Panel[^\]]*?feedbackType\[([^\]]*)\]', t) or re.search(r'feedbackType[=\[ ]+([^,\]\n]*)', t)
kind = m.group(1) if m else ''
note('tipo que ve Android: ' + kind)
ok(any(w in kind for w in ('HAPTIC', 'SPOKEN', 'AUDIBLE')), 'el tipo entra en la lista protegida de Xiaomi (feedbackType & 7)', 'el tipo queda fuera de la lista protegida de Xiaomi: ' + kind)
a = adj(); ok(a <= 200, f'prioridad con la app sin abrir: adj {a} (Xiaomi pide 200 o menos)', f'adj {a}: Xiaomi no lo protegería')

# ---------------------------------------------------------------- 1, 3 and 4: close, leave it behind, change of app
opens(); shot('app_conectada'); same(p, 'abrir la app')
sh('input keyevent 4'); time.sleep(3); same(p, '1. cerrar la app con atrás'); a = adj(); ok(a <= 200, f'adj {a} con la app cerrada', f'adj {a} con la app cerrada')
opens(); home(); same(p, '1. salir con inicio')
for i in range(6):
    sh('am start -W -a android.settings.SETTINGS'); time.sleep(0.6); opens(i % 3); sh('am start -W -a android.settings.DISPLAY_SETTINGS'); time.sleep(0.6)
home(); same(p, '4. veinte cambios entre aplicaciones')
time.sleep(90); same(p, '3. un minuto y medio de fondo'); a = adj(); ok(a <= 200, f'adj {a} de fondo', f'adj {a} de fondo')

# ---------------------------------------------------------------- 5: lock and unlock
for _ in range(4): sh('input keyevent 223'); time.sleep(2.5); sh('input keyevent 224'); time.sleep(1); sh('wm dismiss-keyguard'); time.sleep(2)
same(p, '5. bloquear y desbloquear cuatro veces')
sh('input keyevent 223'); time.sleep(25); a = adj(); note(f'adj con la pantalla apagada: {a}'); ok(pid() == p and state()[1], 'con la pantalla apagada sigue conectado', f'con la pantalla apagada: {state()}')
sh('input keyevent 224; wm dismiss-keyguard'); time.sleep(3); same(p, '5. volver después de apagada')

# ---------------------------------------------------------------- 6: Android lets go of it, with the permission given
opens()
subprocess.Popen([ADB, 'shell', 'timeout 24 uiautomator events > /dev/null'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
lost = until(lambda: not strip(), 15); time.sleep(9)
shot('sin_conexion_aviso'); note(f'suelto por Android: {"en %.0f s" % lost if lost is not None else "no"}; estado {state()}')
ok(lost is not None and pid() == p, 'al desconectarlo, la app sigue viva y retira la franja', 'no se pudo desconectar, o la app se cerró')
back = until(healthy, 40); ok(back is not None and pid() == p, '6. al volver a conectarlo se recupera solo, sin cerrar la app', f'6. no se recuperó: {state()}, franja {strip()}'); time.sleep(1.5); shot('recuperado')

# ---------------------------------------------------------------- 6 again: the process is killed, as the cleaner of HyperOS does
home(); q = pid(); sh(f'kill -9 {q}'); time.sleep(1.2); note(f'recién matado: (dado, conectado, «no funciona») = {state()}')
back = until(lambda: healthy() and pid() != q, 60); ok(back is not None, f'6. matado el proceso, Android lo vuelve a conectar' + (f' en {back:.0f} s' if back is not None else ''), f'6. no volvió después de matarlo: {state()}, franja {strip()}')

# ---------------------------------------------------------------- 2: out of the recent apps
opens(); home(); q, k = pid(), task()
if ok(k is not None, 'la primera vez queda su tarjeta en recientes, como siempre', 'no hay tarjeta en recientes'):
    sh(f'am stack remove {k}'); time.sleep(4); same(q, '2. sacarla de recientes')
    sh('input keyevent 223'); time.sleep(12); sh('input keyevent 224; wm dismiss-keyguard'); time.sleep(6)
    note('después de sacarla y bloquear: ' + ('el mismo proceso' if pid() == q else 'Android lo cerró al bloquear (así trata a toda app sacada de recientes) y es otro'))
    ok(until(healthy, 60) is not None, '2. sacada de recientes y bloqueado el teléfono, el servicio está', f'2. no volvió: {state()}')
    if pid() != q:
        opens(); shot('despues_de_recientes'); home(); time.sleep(1.5)
        ok(task() is None and healthy(), '2. aprendió: al salir ya no deja una tarjeta que lo cierre', f'2. sigue dejando la tarjeta {task()}, {state()}')
        q = pid(); sh('input keyevent 223'); time.sleep(12); sh('input keyevent 224; wm dismiss-keyguard'); time.sleep(4); same(q, '2. y bloquear ya no lo cierra')
        # sent to the settings to give a permission, the way back has to be there
        sh(f'am start -W -n {PKG}/.MainActivity --ei page 0'); time.sleep(3)

# ---------------------------------------------------------------- the person turns it off
home(); take(); ok(until(lambda: not strip(), 20) is not None, 'apagado por la persona, retira la franja', 'apagado, la franja sigue')
time.sleep(12); opens(); time.sleep(6); ok(not state()[0] and not state()[1], 'y no se vuelve a prender solo, ni abriendo la app', f'se prendió solo: {state()}'); shot('apagado_por_la_persona')
give(); ok(until(healthy, 40) is not None, 'prendido otra vez, vuelve', f'no volvió: {state()}'); home()

# ---------------------------------------------------------------- a force stop: Android takes the permission away
sh(f'am force-stop {PKG}'); time.sleep(4); s = state(); opens(); time.sleep(6); shot('detencion_forzada'); note(f'después de forzar la detención: {s}')
give(); until(healthy, 40)

# ---------------------------------------------------------------- what the app says of itself
opens(2); time.sleep(1); shot('informe')
words = []
for _ in range(9):
    words += [x for x in said() if x not in words]; sh('input swipe 200 780 200 330 350'); time.sleep(0.9)
open(os.path.join(OUT, 'informe.txt'), 'w').write('\n'.join(words))
def has(*w): return all(any(x in y for y in words) for x in w)
ok(has('Servicio del panel', 'Tipo que ve Android') or has('Servicio del panel', 'Sin conexión') or has('Servicio del panel', 'Conexión'), 'el informe tiene la sección del servicio', 'falta la sección del servicio en el informe')
ok(has('Último cierre'), 'el informe cuenta los cierres que registró Android', 'el informe no cuenta los cierres')
for x in words:
    if re.search(r'cerró|falló|detención|código|onecta|recientes', x): note('   informe: ' + x[:200])
open(os.path.join(OUT, 'exit-info.txt'), 'w').write(ends())
ok(until(healthy, 40) is not None, 'después de mirar la pantalla nueve veces, vuelve a estar conectado', f'quedó sin conexión: {state()}')

# ---------------------------------------------------------------- 7: restart
sh('sync'); adb('reboot'); time.sleep(10); adb('wait-for-device', timeout=180)
ok(until(lambda: '1' in sh('getprop sys.boot_completed', timeout=20), 240, 3), 'reinició', 'no terminó de reiniciar'); time.sleep(20)
sh('input keyevent 82; wm dismiss-keyguard'); b = until(healthy, 90, 2); ok(b is not None, '7. después de reiniciar vuelve sin abrir la app', f'7. no volvió: {state()}, franja {strip()}')
opens(); shot('despues_de_reiniciar'); home()

crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash)
ok(PKG not in crash, 'ningún error de la app', 'hubo errores de la app: crash.txt')
l = [f for f in sh('ls /data/anr').split() if PKG in sh(f'head -c 3000 /data/anr/{f}')]
ok(not l, 'nunca dejó de responder', 'dejó de responder: ' + ', '.join(l))
open(os.path.join(OUT, 'dumpsys.txt'), 'w').write(sh('dumpsys accessibility'))
open(os.path.join(OUT, 'logcat.txt'), 'w').write(sh('logcat -d -t 5000'))
