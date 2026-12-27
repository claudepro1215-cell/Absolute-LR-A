#!/usr/bin/env python3
"""Asks a real Android 15 what it tells ADB and what it lets ADB do, before LR Optimizer builds on it. There is no app here: only orders and what they answer.
What comes out is kept whole: the parsers of core/optimizer are tested against it, and not against what somebody remembers.
usage: sonda_optimizer.py OUTDIR
"""
import os, re, subprocess, sys, time
OUT = sys.argv[1]
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
os.makedirs(OUT, exist_ok=True)
log = open(os.path.join(OUT, 'sonda.txt'), 'w')
def say(s): print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c, t=90):
    try: r = subprocess.run([ADB, 'shell', c], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode('utf-8', 'replace').strip()
    except subprocess.TimeoutExpired: return '(sin respuesta)'
def ask(title, c, lines=10, keep=None):
    t = time.time(); out = sh(c); ms = int((time.time() - t) * 1000)
    if keep: open(os.path.join(OUT, keep), 'w').write(out)
    all = out.split('\n')
    say(f'\n## {title}  ({ms} ms, {len(all)} líneas, {len(out)} letras)\n$ {c}\n' + '\n'.join(l[:220] for l in all[:lines]))
    return out

say(sh('id; cat /proc/self/attr/current; getprop ro.build.fingerprint; cat /proc/version'))
time.sleep(25)
# some apps behind, so that there is something to look at
for a in ('com.android.settings/.Settings', 'com.google.android.contacts/com.android.contacts.activities.PeopleActivity', 'com.google.android.apps.photos/.home.HomeActivity', 'com.google.android.deskclock/com.android.deskclock.DeskClock'): sh(f'am start -W -n {a}', 40); time.sleep(1.5)
for p in ('com.android.chrome', 'com.google.android.apps.maps', 'com.google.android.gm', 'com.google.android.calendar', 'com.google.android.youtube', 'com.google.android.documentsui', 'com.google.android.dialer', 'com.google.android.apps.messaging'):
    sh(f'monkey -p {p} -c android.intent.category.LAUNCHER 1', 40); time.sleep(4)
sh('input keyevent 3'); time.sleep(6)

ask('memoria del núcleo', 'cat /proc/meminfo', 60, 'proc_meminfo.txt')
ask('contadores', 'cat /proc/vmstat', 5, 'proc_vmstat.txt')
ask('procesador', 'cat /proc/stat', 6, 'proc_stat.txt')
ask('presión', 'cat /proc/pressure/memory; cat /proc/pressure/cpu; cat /proc/pressure/io')
ask('zram', 'cat /proc/swaps; ls -laZ /sys/block/zram0/ | head -5; cat /sys/block/zram0/mm_stat; cat /sys/block/zram0/disksize')
ask('reposo de cada núcleo', 'ls -laZ /sys/devices/system/cpu/cpu0/ | head -30; for s in /sys/devices/system/cpu/cpu0/cpuidle/state*; do echo $s $(cat $s/name) $(cat $s/time); done; ls -laZ /sys/devices/system/cpu/cpufreq', 60)
ask('un proceso', 'P=$(pidof com.android.systemui); cat /proc/$P/status; cat /proc/$P/oom_score_adj; cat /proc/$P/stat; cat /proc/$P/smaps_rollup | head -3', 80, 'proc_status.txt')
ask('todos los procesos, a mano', 'for p in /proc/[0-9]*; do echo "$(cat $p/oom_score_adj 2>/dev/null) $(grep -E "^(Uid|RssAnon|VmSwap)" $p/status 2>/dev/null | tr -s "\\t " " " | tr "\\n" " ") $(tr "\\0" " " < $p/cmdline 2>/dev/null | cut -c1-60)"; done | sort -n | tail -40', 40, 'procesos.txt')
ask('ps', 'ps -A -o PID,UID,RSS,SWAP,%CPU,S,NAME | sort -k3 -n -r | head -20', 22)
ask('top', 'top -b -n 1 -m 12 -o PID,USER,%CPU,RES,ARGS', 24)
ask('meminfo compacto', 'dumpsys -t 30 meminfo -c', 50, 'meminfo_c.txt')
ask('meminfo con zram', 'dumpsys -t 30 meminfo -S -c', 5, 'meminfo_Sc.txt')
ask('meminfo', 'dumpsys -t 30 meminfo', 5, 'meminfo.txt')
ask('procesos según Android', 'dumpsys activity processes', 3, 'activity_processes.txt')
ask('orden de uso', 'dumpsys activity lru', 30, 'activity_lru.txt')
ask('importancia', 'dumpsys activity oom', 30, 'activity_oom.txt')
ask('servicios', 'dumpsys activity services', 40, 'activity_services.txt')
ask('ajustes del gestor de actividades', 'dumpsys activity settings', 12, 'activity_settings.txt')
ask('cierres', 'dumpsys activity exit-info', 20, 'exit_info.txt')
ask('zonas térmicas', 'dumpsys thermalservice', 40, 'thermalservice.txt')
ask('grupos de uso', 'am get-standby-bucket', 12, 'standby.txt')
ask('lista blanca', 'cmd deviceidle whitelist', 12, 'whitelist.txt')
ask('compilación', 'dumpsys package dexopt', 25, 'dexopt.txt')
ask('compilación, otra', 'pm art dump', 6, 'art_dump.txt')
ask('batería por app', 'dumpsys batterystats --usage', 40, 'battery_usage.txt')
ask('estadísticas de batería', 'dumpsys batterystats --checkin', 4, 'battery_checkin.txt')
ask('alarmas', 'dumpsys alarm', 4, 'alarm.txt')
ask('tareas', 'dumpsys jobscheduler', 4, 'jobs.txt')
ask('cpuinfo', 'dumpsys cpuinfo', 16, 'cpuinfo.txt')
ask('placa de video', 'dumpsys gpu; cmd gpu vkjson | head -c 1500', 30, 'gpu.txt')
ask('cuadros de una app', 'dumpsys gfxinfo com.google.android.apps.nexuslauncher | head -60', 40, 'gfxinfo.txt')
sh('dumpsys SurfaceFlinger --timestats -enable -clear'); [sh('input swipe 300 900 300 300 200; input swipe 300 300 300 900 200') for _ in range(4)]
ask('cuadros de todo', 'dumpsys SurfaceFlinger --timestats -dump -maxlayers 3', 45, 'timestats.txt'); sh('dumpsys SurfaceFlinger --timestats -disable')
ask('mantenimiento del almacenamiento', 'dumpsys mount', 12, 'mount.txt')
ask('disco', 'dumpsys diskstats', 25, 'diskstats.txt')
for t in ('global', 'secure', 'system'): ask(f'ajustes {t}', f'settings list {t}', 2, f'settings_{t}.txt')
ask('propiedades', 'getprop', 2, 'getprop.txt')
ask('memoria por horas', 'dumpsys procstats --hours 1 | head -80', 12, 'procstats.txt')
ask('energía', 'cmd power help; dumpsys power | head -60', 60, 'power.txt')

say('\n# ---- lo que se puede cambiar')
V = 'com.google.android.youtube'
ask('restringir', f'cmd appops get {V} RUN_ANY_IN_BACKGROUND; cmd appops set {V} RUN_ANY_IN_BACKGROUND ignore; echo "código $?"; cmd appops get {V} RUN_ANY_IN_BACKGROUND; cmd appops query-op RUN_ANY_IN_BACKGROUND ignore; am get-bg-restriction-level {V}')
ask('soltar', f'cmd appops set {V} RUN_ANY_IN_BACKGROUND allow; cmd appops get {V} RUN_ANY_IN_BACKGROUND; am get-bg-restriction-level {V}')
ask('operación de Xiaomi, que acá no existe', f'cmd appops get {V} 10008; echo "código $?"; cmd appops set {V} 10008 ignore; echo "código $?"', 14)
ask('grupo de uso', f'am get-standby-bucket {V}; am set-standby-bucket {V} restricted; am get-standby-bucket {V}; am set-standby-bucket {V} active; am get-standby-bucket {V}')
ask('lista blanca, poner y sacar', f'cmd deviceidle whitelist +{V}; cmd deviceidle whitelist | grep {V}; cmd deviceidle whitelist -{V}; cmd deviceidle whitelist | grep -c {V}')

def procs():
    t = sh('for p in /proc/[0-9]*; do echo "$(cat $p/oom_score_adj 2>/dev/null)|$(grep -E "^(RssAnon|VmSwap)" $p/status 2>/dev/null | tr -dc "0-9\\n" | tr "\\n" "|")$(tr "\\0" " " < $p/cmdline 2>/dev/null | cut -d" " -f1)|${p#/proc/}"; done')
    r = []
    for l in t.split('\n'):
        f = l.split('|')
        if len(f) == 5 and f[0].lstrip('-').isdigit() and f[1].isdigit(): r.append((int(f[0]), int(f[1]), int(f[2] or 0), f[3], int(f[4])))
    return r
def free(): m = dict(re.findall(r'(\w+):\s+(\d+)', sh('cat /proc/meminfo'))); return {k: int(m[k]) // 1024 for k in ('MemFree', 'MemAvailable', 'Cached', 'SwapFree', 'AnonPages')}
P = [p for p in procs() if p[0] >= 700 and '.' in p[3]]; say(f'\n## en caché: {len(P)} procesos, {sum(p[1] for p in P) // 1024} MB propios\n' + '\n'.join(map(str, sorted(P, key=lambda p: -p[1])[:12])))
big = sorted(P, key=lambda p: -p[1])[:4]
a = free(); t = time.time()
for p in big: say(f'compactar {p[3]}: ' + sh(f'am compact full {p[4]}').replace('\n', ' | ')[:200])
time.sleep(4); b = free(); after = {q[4]: q for q in procs()}
say(f'compactar 4 apps: {a} → {b}, en {time.time() - t:.0f} s'); [say(f'   {p[3]}: propios {p[1] // 1024} → {after[p[4]][1] // 1024 if p[4] in after else "cerrada"} MB, en zram {p[2] // 1024} → {after[p[4]][2] // 1024 if p[4] in after else "-"} MB') for p in big]
a = free(); names = sorted({p[3].split(':')[0] for p in big})
for x in names: say(f'cerrar {x}: ' + (sh(f'am kill {x}; echo "código $?"').replace('\n', ' | ')))
time.sleep(3); b = free(); left = {q[3] for q in procs()}
say(f'cerrar: {a} → {b}; siguen vivas: {[x for x in names if x in left]}')
time.sleep(60); left = {q[3] for q in procs()}; say(f'al minuto: {free()}; volvieron solas: {[x for x in names if x in left]}')
ask('cierres después de cerrar', 'dumpsys activity exit-info', 2, 'exit_info_despues.txt')
sh(f'monkey -p {V} -c android.intent.category.LAUNCHER 1'); time.sleep(6)
ask('am kill con la app al frente', f'am kill {V}; pidof {V}'); sh('input keyevent 3')
ask('forzar detención', f'am force-stop {V}; pidof {V}; echo "código $?"; dumpsys package {V} | grep -m1 stopped=')
ask('desactivar y activar', f'pm disable-user --user 0 {V}; pm list packages -d | head -3; pm enable {V}')
ask('un componente suelto', "S=$(dumpsys package com.google.android.deskclock | grep -m1 -oE 'com.google.android.deskclock/[A-Za-z0-9_.]*Service'); echo $S; pm disable $S; pm disable-user --user 0 $S", 8)
ask('compilar una app', f'cmd package compile -m speed-profile -f {V}; cmd package compile -m speed -f {V}; dumpsys package dexopt | grep -A4 "\\[{V}\\]"; cmd package compile --reset {V}; dumpsys package dexopt | grep -A4 "\\[{V}\\]"', 20)
sh(f'am force-stop {V}'); ask('abrir desde cero', f'am start -W -S $(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {V} | tail -1)', 12)
ask('animaciones', 'settings put global window_animation_scale 0.5; settings get global window_animation_scale; dumpsys window | grep -iE "animat.*scale" | head -4; settings put global window_animation_scale 1')
ask('desenfoque', 'settings put global disable_window_blurs 1; settings get global disable_window_blurs; dumpsys window | grep -i blur | head -3; settings delete global disable_window_blurs')
ask('liberar cachés', 'dumpsys diskstats | grep -i "cache size"; pm trim-caches 999G; echo "código $?"; dumpsys diskstats | grep -i "cache size"')
say('\nfin')
