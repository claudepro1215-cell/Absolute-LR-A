#!/usr/bin/env python3
"""Asks a real Android what it lets ADB do, before building on it. No LR Gaming here: only commands and the fake game.
usage: probe.py TESTGAME.apk OUTDIR
"""
import os, re, subprocess, sys, time
APK, OUT = sys.argv[1:3]
GAME = 'dev.absolutelr.testgame'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
log = open(os.path.join(OUT, 'sonda.txt'), 'w')
def say(s): print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a, t=60):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode('utf-8', 'replace').strip()
    except subprocess.TimeoutExpired: return '(sin respuesta)'
def sh(c, t=60): return adb('shell', c, t=t)
def keep(name, text): open(os.path.join(OUT, name), 'w').write(text)
def ask(title, c, lines=12): out = sh(c); say(f'\n## {title}\n$ {c}\n' + '\n'.join(out.split('\n')[:lines])); return out

adb('install', '-r', APK)
if not os.environ.get('LR_SHORT'): sh('wm size 360x800; wm density 160')
sh('settings put system screen_off_timeout 1800000'); time.sleep(20)
ask('quién soy', 'id; getprop ro.build.version.release; getprop ro.build.version.sdk')

def rate(sec=6):
    sh('logcat -c'); time.sleep(sec)
    v = [int(x) for x in re.findall(r'drawn=(\d+)', sh('logcat -d -s TestGame:I'))]
    return v
def play(**kw):
    for k in ('fps', 'load', 'px'): sh(f'setprop debug.lr.{k} "{kw.get(k, "")}"')
def layer():
    l = [x.strip() for x in sh('dumpsys SurfaceFlinger --list').split('\n') if GAME in x and 'SurfaceView' in x and 'BLAST' in x]
    m = [re.match(r'RequestedLayerState\{(.+?) parentId=', x) for x in l]
    return [(k.group(1) if k else x) for k, x in zip(m, l)]
def shown(name):
    rows = [list(map(int, r.split())) for r in sh(f"dumpsys SurfaceFlinger --latency '{name}'").split('\n')[1:] if len(r.split()) == 3]
    return [r for r in rows if 0 < r[1] < 2 ** 62]
def fps(rows): return 0 if len(rows) < 3 else (len(rows) - 1) * 1e9 / (rows[-1][1] - rows[0][1])

play(fps=0, px=160)
say('propiedades: ' + sh('getprop | grep -iE "frame_rate|surface_flinger"').replace(chr(10), ' ')[:1500])
say('compositor: ' + sh('dumpsys SurfaceFlinger | grep -iE "override|refresh-rate|FrameRate" | head -20')[:1500])
sh(f'am start -W -n {GAME}/.GameActivity'); time.sleep(8)
pid0 = sh(f'pidof {GAME}')
say(f'\n## ritmo libre\npid {pid0}, dibujados por segundo: {rate()}')
names = layer(); say(f'capas: {names}')
if names:
    rows = shown(names[0]); keep('latencia_libre.txt', '\n'.join('\t'.join(map(str, r)) for r in rows))
    say('columnas (deseado, mostrado, listo), en ms desde la primera:')
    for r in rows[:6]: say('  ' + '  '.join(f'{(x - rows[0][0]) / 1e6:9.2f}' for x in r))
    say(f'mostrados: {fps(rows):.1f} FPS')

say('\n## límite de FPS con el juego abierto')
base = (lambda v: sorted(v)[len(v) // 2] if v else 1)(rate(8))
caps = [c for c in (40, 30, 20, 15, 10, 6, 4, 3, 2, 1) if c <= base * 0.75][:4]  # only a limit under what this machine draws can be seen
say(f'sin límite dibuja {base}; se prueban {caps}')
for cap in caps + [0] + caps[:1] + [0]:
    sh(f'cmd game set --downscale disable --fps {cap} {GAME}; cmd game mode custom {GAME}'); time.sleep(5)
    r = rate(); rows = shown(layer()[0]) if layer() else []
    if cap: say('   ' + sh('dumpsys SurfaceFlinger | grep -iE "override|GameMode" | head -6').replace(chr(10), ' | ')[:400])
    say(f'fps={cap}: dibujados {r}, mostrados {fps(rows[-60:]):.1f}; pid {sh(f"pidof {GAME}")}; {sh(f"cmd game list-configs {GAME}")[:160]}')
sh(f'cmd game reset {GAME}; cmd game mode standard {GAME}')
if os.environ.get('LR_SHORT'): say('fin'); sys.exit(0)
ask('ayuda de cmd game', 'cmd game help', 60)
ask('modos', f'cmd game list-modes {GAME}')

say('\n## hilos del juego, vistos por ADB')
play(fps=0, px=160, load=45); time.sleep(3)
p = sh(f'pidof {GAME}')
def ticks(): return {l.split(' ')[0]: l for l in sh(f'cat /proc/{p}/task/*/stat').split('\n') if ') ' in l}
a = ticks(); t0 = time.time(); time.sleep(3); b = ticks(); dt = time.time() - t0
def used(l): f = l.rsplit(') ', 1)[1].split(' '); return int(f[11]) + int(f[12])
busy = sorted(((used(b[k]) - used(a[k])) / dt, b[k][b[k].index('('):b[k].rindex(')') + 1]) for k in b if k in a)[::-1][:5]
say(f'{len(b)} hilos legibles; más ocupados (% de un núcleo): {busy}; dibujados {rate(4)}')
if names:
    rows = shown(layer()[0]); keep('latencia_cpu.txt', '\n'.join('\t'.join(map(str, r)) for r in rows))
    say('listo - deseado (ms): ' + ' '.join(f'{(r[2] - r[0]) / 1e6:.1f}' for r in rows[-12:]))
ask('contexto', 'cat /proc/self/attr/current; cat /proc/pressure/memory; cat /proc/pressure/cpu')
ask('zonas térmicas', 'ls /sys/class/thermal; for i in 0 1 2 3; do cat /sys/class/thermal/thermal_zone$i/type /sys/class/thermal/thermal_zone$i/temp; done', 30)

keep('thermalservice.txt', sh('dumpsys thermalservice')); ask('thermalservice', 'dumpsys thermalservice', 60)
ask('ayuda de thermalservice', 'cmd thermalservice help', 30)
ask('margen', 'cmd thermalservice headroom 10', 5)
for v in (36.5, 42.0, 46.0):  # only in the emulator: a fake reading, to see what each thing answers to it
    sh(f'cmd thermalservice inject-temperature SKIN LIGHT "test temperature sensor" {v}'); time.sleep(2)
    say(f'inyectado {v}: ' + sh('cmd thermalservice headroom 0; dumpsys thermalservice | grep -A2 -E "Thermal Status|Cached temp|Current temperatures"').replace(chr(10), ' | ')[:500])
sh('cmd thermalservice reset')
say('\n## temperatura simulada de la batería'); sh('dumpsys battery set temp 431'); ask('batería', 'dumpsys battery', 24); sh('dumpsys battery reset')

d = sh('dumpsys SurfaceFlinger'); keep('surfaceflinger.txt', d)
say(f'\n## tamaño del volcado de SurfaceFlinger: {len(d)} caracteres. Líneas con el juego y un tamaño:')
for l in d.split('\n'):
    if GAME in l and re.search(r'\d{2,4}\s*x\s*\d{2,4}|\[\s*\d+,\s*\d+\]', l): say('  ' + l.strip()[:260])
keep('ventana.txt', sh(f'dumpsys window displays | head -60')); keep('gfx.txt', sh('dumpsys gpu'))
ask('gestor de energía', 'cmd power help', 60)
ask('salud', 'dumpsys android.hardware.health.IHealth/default | head -5; dumpsys batterystats --help | head -5')
say('\nfin')
