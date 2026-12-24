#!/usr/bin/env python3
"""The hole of LR Launcher on a booted emulator, the version before and the new one: how many frames reach the display, how even they are, at what size, and
whether it goes on after leaving and coming back.

The times are the ones of SurfaceFlinger, what Android really showed. The emulator has no graphics chip, so its screen is tiny, for both to have time to spare: this proves the rhythm and what each
version decides to draw, not how fast a phone is.

usage: fluido.py OLD.apk NEW.apk OUTDIR
"""
import os, re, subprocess, sys, time

OLD, NEW, OUT = sys.argv[1:4]
PKG = 'dev.absolutelr.launcher'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
notes, bads = [], []


def adb(*a, timeout=60):
    try: r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: note(f'sin respuesta: {a}'); return ''
    return (r.stdout + r.stderr).decode('utf-8', 'replace')
def sh(c, timeout=60): return adb('shell', c, timeout=timeout)
def note(s):
    notes.append(s); print(s, flush=True)
    open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(bads)} problemas\n' + '\n'.join(bads) + '\n')
def ok(cond, what):
    if not cond: bads.append(f'{who}: {what}')
    note(f'  {"bien" if cond else "MAL "} {what}'); return cond
def shot(name): open(os.path.join(OUT, f'{who}_{name}.png'), 'wb').write(subprocess.run([ADB, 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def home(wait=3): sh('am start -a android.intent.action.MAIN -c android.intent.category.HOME'); time.sleep(wait)
def away(wait=1.5): sh('am start -a android.settings.SETTINGS'); time.sleep(wait)


def layer():
    names = re.findall(r'SurfaceView\[[^\]]*' + re.escape(PKG) + r'[^\]]*\][^\s{}]*\(BLAST\)#\d+', sh('dumpsys SurfaceFlinger --list'))
    return names[-1] if names else None


def busy():
    """CPU time of the thread of the hole, in ticks of 10 ms."""
    pid = sh(f'pidof {PKG}').split()
    if not pid: return 0
    for line in sh(f'cat /proc/{pid[0]}/task/*/stat').splitlines():
        if '(lr-hole)' in line:
            f = line.rsplit(')', 1)[1].split(); return int(f[11]) + int(f[12])
    return 0


def rhythm(what, seconds=4):
    l = layer()
    if not ok(l is not None, f'{what}: el agujero está en pantalla'): return None
    sh(f"dumpsys SurfaceFlinger --latency-clear '{l}'"); c = busy(); t = time.time()
    time.sleep(seconds)
    rows = [x.split() for x in sh(f"dumpsys SurfaceFlinger --latency '{l}'").splitlines()]
    c = busy() - c; t = time.time() - t
    beat = int(rows[0][0]) / 1e6 if rows and rows[0] else 16.7
    shown = sorted(int(r[1]) for r in rows[1:] if len(r) == 3 and 0 < int(r[1]) < 1 << 62)
    if not ok(len(shown) > 10, f'{what}: hay cuadros ({len(shown)})'): return None
    g = sorted((b - a) / 1e6 for a, b in zip(shown, shown[1:])); n = len(g)
    fps = 1000 * n / sum(g); usual = g[n // 2]; odd = sum(abs(x - usual) > beat / 2 for x in g)
    note(f'  {what}: {fps:.1f} cuadros por segundo; entre cuadros {usual:.1f} ms, el 99 % en {g[min(n - 1, n * 99 // 100)]:.1f}, el peor {g[-1]:.1f}; {odd} de {n} desparejos; pantalla a {1000 / beat:.0f} Hz; procesador {c * 10 / max(1, fps * t):.2f} ms por cuadro')
    return fps, odd / n


def install(apk):
    adb('uninstall', PKG)
    note('  ' + adb('install', '-r', apk, timeout=120).strip().splitlines()[-1])
    sh(f'cmd role add-role-holder --user 0 android.app.role.HOME {PKG}'); sh(f'cmd package compile -m speed-profile -f {PKG}', 120)


adb('root'); time.sleep(3); adb('wait-for-device')
sh('settings put global window_animation_scale 1; settings put global hide_error_dialogs 1; svc power stayon true')
note(f'pantalla: {sh("wm size").strip()} · {sh("getprop ro.build.version.release").strip()}')
got = {}
for who, apk in (('antes', OLD), ('ahora', NEW)):
    note(f'== {who}'); adb('logcat', '-c')
    sh('dumpsys battery reset; dumpsys battery set level 80; dumpsys battery set ac 1'); install(apk)
    home(9); got[who, 80] = rhythm('batería 80 %, cargando'); shot('80')
    sh('dumpsys battery unplug; dumpsys battery set level 7'); away(); home(8)
    got[who, 7] = rhythm('batería 7 %, sin cargar'); shot('07')
    if who == 'ahora':
        a, b = got[who, 80], got[who, 7]
        ok(b is not None and got['antes', 7] is not None and b[0] > 1.8 * got['antes', 7][0], 'con 7 %, al menos casi el doble de cuadros que antes')
        for _ in range(8): away(0.8); home(0.8)
        time.sleep(2); rhythm('después de salir y volver 8 veces')
        sh('input keyevent 223'); time.sleep(2); sh('input keyevent 224; wm dismiss-keyguard'); home(4)
        c = rhythm('después de bloquear y desbloquear'); ok(c is not None and c[1] < 0.2, 'ritmo parejo')
        w, h = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]); sh(f'input swipe {w // 2} {h * 84 // 100} {w // 2} {h * 22 // 100} 220'); time.sleep(2); shot('caja'); rhythm('con la caja abierta'); home(2)
        shot('final')
    log = adb('logcat', '-d')
    open(os.path.join(OUT, f'{who}.log'), 'w').write(log)
    for l in [l for l in log.splitlines() if 'LrHole' in l][-14:]: note('  ' + l.split('LrHole', 1)[1][:260])
    ok(f'Process: {PKG}' not in log, 'no se cerró'); ok('cannot be drawn' not in log, 'el motor arranca')
note('')
