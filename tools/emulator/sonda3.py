#!/usr/bin/env python3
"""Asks a real Android 15 what it lets ADB (what Shizuku lends) do for LR Gaming 3. Nothing is assumed: each question is asked, its answer kept,
and what was changed is put back. usage: sonda3.py TESTGAME.apk OUTDIR"""
import os, subprocess, sys, time
GAME_APK, OUT = sys.argv[1:3]; GAME = 'dev.absolutelr.testgame'; os.makedirs(OUT, exist_ok=True)
log = open(os.path.join(OUT, 'respuestas.txt'), 'w')
def adb(*a, t=60):
    try: r = subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t); return r.stdout + r.stderr
    except subprocess.TimeoutExpired: return '(sin respuesta)'
def sh(c, t=60): return adb('shell', c, t=t).strip()
def say(x): print(x, flush=True); log.write(x + '\n'); log.flush()
def ask(title, c, lines=40, t=60): r = sh(c, t); say(f'\n## {title}\n$ {c}\n' + '\n'.join(l[:400] for l in r.split('\n')[:lines])); return r
adb('install', '-r', GAME_APK); time.sleep(10)
ask('quién pregunta', 'id; getprop ro.build.version.release; getprop ro.build.type')
ask('permisos del shell', 'dumpsys package com.android.shell | grep -iE "HARDWARE_TEST|SURFACE_FLINGER|FORCE_STOP|KILL_BACK|WRITE_SECURE|CONTROL_DISPLAY|DEVICE_POWER|MANAGE_GAME|OVERRIDE_WIFI|WIFI|COLOR"', 60)
say('\n# ---- color')
def tr(): return sh('dumpsys SurfaceFlinger | grep -iE "colorTransform|saturat|color mode|DisplayColorSetting" | head -8')
say('antes: ' + tr()); ask('saturación 1.6', 'service call SurfaceFlinger 1022 f 1.6'); time.sleep(2); say('después: ' + tr())
adb('exec-out', 'true'); open(f'{OUT}/sat16.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
ask('saturación 1.0', 'service call SurfaceFlinger 1022 f 1.0'); time.sleep(2); say('de vuelta: ' + tr())
open(f'{OUT}/sat10.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
ask('modo de color', 'settings get system display_color_mode; cmd color_display help', 30)
ask('modos que admite', 'dumpsys color_display | head -40', 40)
say('\n# ---- apps en segundo plano')
apps = [p for p in ('com.android.chrome', 'com.google.android.youtube', 'com.google.android.apps.maps', 'com.android.settings', 'com.google.android.apps.messaging', 'com.google.android.calendar') if p in sh('pm list packages')]
say(f'apps: {apps}')
for p in apps: sh(f'monkey -p {p} -c android.intent.category.LAUNCHER 1'); time.sleep(5)
sh('input keyevent HOME'); time.sleep(4)
def mem(): return sh('grep -E "MemAvailable|SwapFree" /proc/meminfo | tr "\\n" " "')
def alive(): return {p: sh(f'pidof {p}') for p in apps}
say(f'abiertas: {alive()} · {mem()}')
ask('procesos vistos por el shell', 'for p in $(pidof ' + (apps[0] if apps else 'system_server') + '); do cat /proc/$p/oom_score_adj /proc/$p/statm; done', 6)
if apps:
    ask('am kill de una', f'am kill --user 0 {apps[0]}'); time.sleep(3); say(f'{alive()} · {mem()}')
    ask('freno en segundo plano', f'cmd appops get {apps[-1]} RUN_ANY_IN_BACKGROUND; cmd appops set --user 0 {apps[-1]} RUN_ANY_IN_BACKGROUND ignore; cmd appops get {apps[-1]} RUN_ANY_IN_BACKGROUND; cmd appops set --user 0 {apps[-1]} RUN_ANY_IN_BACKGROUND allow; cmd appops get {apps[-1]} RUN_ANY_IN_BACKGROUND; cmd appops set --user 0 {apps[-1]} RUN_ANY_IN_BACKGROUND default; cmd appops get {apps[-1]} RUN_ANY_IN_BACKGROUND')
    ask('forzar detención', f'am force-stop --user 0 {apps[1]}; dumpsys package {apps[1]} | grep -E "stopped="'); 
    ask('¿se puede sacar el estado de detenida?', f'pm unstop --user 0 {apps[1]}; cmd package unstop --user 0 {apps[1]}; dumpsys package {apps[1]} | grep -E "stopped="')
    say(mem())
ask('pm: detener y volver', 'pm help | grep -iE -A3 "stop|suspend"', 40)
ask('am: ayuda', 'am help | grep -iE -A4 "kill|freeze|compact|standby|stop|idle"', 120)
say('\n# ---- energía, wifi, térmico')
ask('energía', 'cmd power help', 50); ask('rendimiento fijo', 'cmd power set-fixed-performance-mode-enabled true; dumpsys power | grep -iE "fixed|sustained|mode" | head; cmd power set-fixed-performance-mode-enabled false')
ask('wifi', 'cmd wifi help | grep -iE -A3 "latency|scan-always|hi-perf"', 30); ask('latencia baja', 'cmd wifi force-low-latency-mode enabled; dumpsys wifi | grep -iE "latency" | head -20; cmd wifi force-low-latency-mode disabled', 30)
ask('búsqueda siempre', 'settings get global wifi_scan_always_enabled; cmd wifi set-scan-always-available disabled; settings get global wifi_scan_always_enabled; dumpsys wifi | grep -iE "scan.*always|alwaysAvail" | head -4; cmd wifi set-scan-always-available enabled; settings get global ble_scan_always_enabled')
say('\n# ---- preparar un juego')
t = time.time(); ask('compilar entero', f'cmd package compile -m speed -f {GAME}', t=300); say(f'{time.time() - t:.1f} s'); ask('estado', f'dumpsys package dexopt | grep -A4 {GAME}', 8)
ask('volver atrás', f'cmd package compile --reset {GAME}; dumpsys package dexopt | grep -A4 {GAME}', 10, t=300)
ask('ángulo', 'getprop ro.gfx.angle.supported; pm list packages | grep -i angle; settings get global angle_gl_driver_selection_pkgs; settings get global angle_gl_driver_selection_values; dumpsys gpu | grep -iE "angle|driver|renderer" | head', 20)
ask('modo de juego', f'cmd game help', 60)
say('\n# ---- quién hace algo')
ask('sesiones de música', 'dumpsys media_session | head -60', 60); ask('cmd media_session', 'cmd media_session help; cmd media_session list-sessions', 20)
ask('accesibilidad y teclado', 'settings get secure enabled_accessibility_services; settings get secure default_input_method; settings get secure enabled_notification_listeners')
ask('gestor de actividad: ajustes', 'dumpsys activity settings | grep -iE "freezer|compaction|max_cached|CUR_MAX"')
ask('pantalla', 'cmd display help | head -60; dumpsys display | grep -iE "mActiveModeId|refreshRate" | head -5', 70)
ask('toques', 'settings list system | grep -iE "gesture|touch|pointer"; settings list secure | grep -iE "gesture|touch"', 30)
ask('procesos', 'dumpsys activity lru | head -30', 30)
say('\nfin')
