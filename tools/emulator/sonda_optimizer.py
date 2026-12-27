#!/usr/bin/env python3
"""What each thing of the profile MAX does to the opening of an app from nothing, one by one and in a shuffled order. No LR here: only the settings of Android.
usage: sonda_optimizer.py OUTDIR"""
import itertools, json, math, os, random, re, subprocess, sys, time
OUT = sys.argv[1]; LIMIT = 2000
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb'); os.makedirs(OUT, exist_ok=True); log = open(os.path.join(OUT, 'sonda.txt'), 'w'); T0 = time.time()
def say(s): print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c, t=60):
    try: r = subprocess.run([ADB, 'shell', c], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode('utf-8', 'replace').strip()
    except subprocess.TimeoutExpired: return ''
APPS = {'calendar': 'com.google.android.calendar', 'settings': 'com.android.settings', 'deskclock': 'com.google.android.deskclock'}
KEYS = ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale', 'hold', 'ble_scan_always_enabled', 'mobile_data_always_on')
WAYS = {'base': (1, 1, 1, 400, 1, 1), 'ventanas': (.5, 1, 1, 400, 1, 1), 'transiciones': (1, .5, 1, 400, 1, 1), 'animador': (1, 1, .75, 400, 1, 1), 'antenas': (1, 1, 1, 400, 0, 0), 'max': (.5, .5, .75, 350, 0, 0)}
def put(way):
    v = dict(zip(KEYS, WAYS[way]))
    sh('; '.join(f"settings put {'secure long_press_timeout' if k == 'hold' else 'global ' + k} {x}" for k, x in v.items()) + f"; cmd wifi set-scan-always-available {'enabled' if v['ble_scan_always_enabled'] else 'disabled'}"); time.sleep(3)
part = {a: sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}').splitlines()[-1] for a, p in APPS.items()}; say(str(part))
def once(a):
    sh(f'am force-stop {APPS[a]}; logcat -c'); time.sleep(1.4); s = sh(f"am start -W -n '{part[a]}'"); m = re.search(r'TotalTime: (\d+)', s); time.sleep(1.9)
    raw = sh("logcat -d -v raw -s WindowManager:V ActivityTaskManager:I | grep -E 'Finish Transition|Displayed'")
    ends = [(float(x), float(y)) for x, y in re.findall(r' sent=([\d.]+)ms.*? finished=([\d.]+)ms', raw)]
    sh('input keyevent 3'); time.sleep(1.3)
    if not m or 'LaunchState: COLD' not in s or not ends: return None, s + '\n' + raw
    sent, fin = max(ends, key=lambda e: e[1]); t = int(m.group(1)); return (t, round(fin), round(fin - sent), max(t, round(fin))), raw
sh('svc power stayon true; pm bg-dexopt-job --disable; cmd package bg-dexopt-job --disable'); time.sleep(50)
for a in APPS:
    for _ in range(3): x, raw = once(a)
    say(f'{a}: {x}\n{raw[:900]}')
got = {w: {a: [] for a in APPS} for w in WAYS}; dice = random.Random(7); rounds = 0
while time.time() - T0 < LIMIT:
    for w in dice.sample(list(WAYS), len(WAYS)):
        put(w)
        for a in dice.sample(list(APPS), len(APPS)):
            x, _ = once(a)
            if x: got[w][a].append(x)
    rounds += 1; json.dump(got, open(os.path.join(OUT, 'aperturas.json'), 'w'))
def med(v): v = sorted(v); n = len(v); return (v[n // 2] + v[(n - 1) // 2]) / 2 if v else float('nan')
def p(a, b):
    n, m = len(a), len(b)
    if not n or not m: return 1
    U = sum((x > y) + .5 * (x == y) for x, y in itertools.product(b, a)); return math.erfc(max(0, abs(U - n * m / 2) - .5) / math.sqrt(n * m * (n + m + 1) / 12) / math.sqrt(2))
say(f'\n{rounds} vueltas en {(time.time() - T0) / 60:.0f} min')
for i, name in ((0, 'primer cuadro de la app (TotalTime)'), (2, 'movimiento'), (3, 'todo quieto y con la app a la vista')):
    say(f'\n== {name}, ms: mediana, y p contra base')
    for a in APPS: say(f'{a:10s} ' + ' · '.join(f"{w} {med([x[i] for x in got[w][a]]):.0f} (p={p([x[i] for x in got['base'][a]], [x[i] for x in got[w][a]]):.3f}, n={len(got[w][a])})" for w in WAYS))
