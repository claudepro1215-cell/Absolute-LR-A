#!/usr/bin/env python3
"""LR AI from beginning to end on a real Android: the temperature of the battery is made up (only here, in the emulator), and the
rest is real: the app, the link by ADB, the limit of FPS that Android applies, and the frames that the game draws.

The screen is tiny so that a machine with no GPU draws more than 40 frames per second: a limit of 30 can then be seen.
It says NOTHING about how much a phone heats up or gains.

usage: motor.py GAMING.apk TESTGAME.apk SHIZUKU.apk OUTDIR
"""
import json, sys, time

from emu import *

mid = lambda v: sorted(v)[len(v) // 2] if v else 0
note(adb('install', '-r', '-g', APK).strip().split('\n')[-1]); note(adb('install', '-r', GAME_APK).strip().split('\n')[-1])
sh('settings put system screen_off_timeout 1800000')
adb('root'); time.sleep(4); adb('wait-for-device'); time.sleep(15)
sh('setprop debug.lr.fps 0; setprop debug.lr.px 160')

# the game alone, to know what the session costs
sh(f'am start -W -n {GAME}/.GameActivity', timeout=90); time.sleep(12)
alone = drawn(20); note(f'el juego solo dibuja {mid(alone)} por segundo ({min(alone or [0])} a {max(alone or [0])})')
sh(f'am force-stop {GAME}')

linked = link(); ok(linked, 'el servicio de Shizuku está corriendo', 'no se pudo iniciar Shizuku')
# the interface is not opened: its hole brings down this way of drawing, and here only the engine is being tested
sh(f'mkdir -p /data/data/{PKG}/shared_prefs && chown $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs && chmod 771 /data/data/{PKG}/shared_prefs && restorecon /data/data/{PKG}/shared_prefs')
sh(f'am force-stop {PKG}') # Shizuku woke it up to say hello, and it would go on with the settings that it had read
prefs('balanced', json.dumps({'ai': {'mode': 'AUTO', 'target': 40, 'source': 'BATTERY', 'floor': 30, 'levers': ['LIMIT', 'SCREEN']}}))
sh('dumpsys battery unplug; dumpsys battery set level 80; dumpsys battery set temp 350')
note('sesión: ' + sh(f'am start-foreground-service -n {PKG}/dev.absolutelr.gaming.session.SessionService -a start --es pkg {GAME}').strip()[:200]); time.sleep(4)
sh(f'am start -W -n {GAME}/.GameActivity', timeout=90)
ok(until(on_top, 60) is not None, 'el juego quedó al frente', 'el juego no se abrió'); time.sleep(10)
pid = sh(f'pidof {GAME}').strip()
if 'device' not in adb('get-state'): bad('se perdió el emulador'); sys.exit(3)
before = drawn(20); note(f'con la sesión y LR AI mirando dibuja {mid(before)} por segundo ({min(before or [0])} a {max(before or [0])})')

# two and a half degrees a minute, until it does something
temp, t0 = 350, time.time()
while limit() == 0 and temp < 465 and time.time() - t0 < 420: temp += 2; sh(f'dumpsys battery set temp {temp}'); time.sleep(3.6)
cap = limit(); took = time.time() - t0
ok(cap == 30 and temp < 440, f'limitó a {cap} FPS con {temp / 10} °C, a los {took:.0f} s de empezar a subir (objetivo: 40)', f'a los {took:.0f} s y {temp / 10} °C el límite es {cap}')
time.sleep(8); after = drawn(20); note(f'con el límite dibuja {mid(after)} por segundo ({min(after or [0])} a {max(after or [0])})')
ok(0 < mid(after) <= 33, 'Android aplicó el límite con el juego abierto', 'el límite no se notó en los cuadros')
ok(sh(f'pidof {GAME}').strip() == pid, 'el juego sigue siendo el mismo proceso', 'el juego se reinició')
shot('limitado')
# less work, less heat: the temperature stops rising and comes down slowly, as a phone would do
end = time.time() + 170
while time.time() < end: temp = max(temp - 1, 370); sh(f'dumpsys battery set temp {temp}'); time.sleep(5)
while temp > 330: temp -= 2; sh(f'dumpsys battery set temp {temp}'); time.sleep(2)
t = until(lambda: limit() == 0, 420, 5)
ok(t is not None, 'sacó el límite solo' + (f', {t:.0f} s después de enfriarse' if t else ', mientras se enfriaba'), 'no sacó el límite aunque ya no hacía falta')
time.sleep(100)
free = drawn(15); note(f'sin el límite vuelve a dibujar {mid(free)} por segundo')
note(f'memoria: {pss():.0f} MB')
cpu = sh(f'top -b -n 4 -d 4 -o PID,%CPU,ARGS | grep {PKG}')
note('CPU (% de un núcleo): ' + ', '.join(f"{l.split()[1]} {l.split()[2].replace(PKG, 'app')}" for l in cpu.strip().split('\n')[-2:] if len(l.split()) > 2))
sh(f'am startservice -n {PKG}/dev.absolutelr.gaming.session.SessionService -a stop'); time.sleep(8)
ok('standard' in sh(f'cmd game list-modes {GAME}').split('available')[0], 'al terminar, el modo de juego volvió a estándar', 'el modo de juego quedó cambiado')
ok('SessionService' not in sh(f'dumpsys activity services {PKG} | grep ServiceRecord'), 'no queda ningún servicio', 'el servicio sigue vivo')
try:
    m = learned(); cool = [d for d in m['decisions'] if d['goal'] == 'COOL']
    ok(bool(cool) and cool[0]['verdict'] in ('HELPED', 'COST', 'HURT', 'NOTHING'), f"juzgó el cambio con antes y después: {cool[0]['verdict'] if cool else ''}", f"veredicto: {[d['verdict'] for d in cool]}")
    if cool and cool[0].get('after'): a, b = cool[0]['before'], cool[0]['after']; ok(b['avg'] < a['avg'], f"lo que anotó coincide con lo visto: de {a['avg']:.0f} a {b['avg']:.0f} FPS", 'lo anotado no coincide con lo visto')
    ok(any(d['goal'] == 'RAISE' for d in m['decisions']) or (cool and not cool[0]['kept']), 'quedó escrito por qué sacó el límite', 'no hay registro de por qué sacó el límite')
except (ValueError, KeyError, IndexError) as e: bad(f'no se pudo leer lo aprendido: {e}')
exits('al final'); crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash)
ok(f'Process: {PKG}' not in crash, 'ningún cierre', 'hubo cierres')
print(f'\n{len(problems)} problemas')
