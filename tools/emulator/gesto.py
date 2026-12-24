"""Who takes the finger away from the strip? Asks the input dispatcher of Android for its reasons. usage: as system.py"""
import re, subprocess, sys, time, os
APK, FAKE, SHI, OUT = sys.argv[1:5]; os.makedirs(OUT, exist_ok=True)
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb'); PKG = 'dev.absolutelr.system'; notes = []
def adb(*a, t=90):
    try: return subprocess.run([ADB, *a], capture_output=True, timeout=t).stdout.decode('utf-8', 'replace')
    except subprocess.TimeoutExpired: return ''
def sh(c): return adb('shell', c)
def note(s): notes.append(s); print(s, flush=True); open(OUT + '/resumen.txt', 'w').write('\n'.join(notes))
note(adb('install', '-r', '-g', APK)); adb('root'); time.sleep(4); adb('wait-for-device')
sh('setprop log.tag.InputDispatcher VERBOSE; setprop log.tag.InputDispatcherOutboundEvent DEBUG; setprop log.tag.InputDispatcherInboundEvent DEBUG; setprop persist.log.tag.InputDispatcher VERBOSE; stop; start'); time.sleep(50)
for _ in range(60):
    if '1' in sh('getprop sys.boot_completed'): break
    time.sleep(2)
time.sleep(20); sh('input keyevent 82; wm dismiss-keyguard; wm disable-blur 1; settings put global hide_error_dialogs 1')
sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow; appops set {PKG} WRITE_SETTINGS allow')
sh(f'settings put secure enabled_accessibility_services {PKG}/{PKG}.panel.PanelService; settings put secure accessibility_enabled 1'); time.sleep(6)
W, H = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
def go(what, cmd):
    sh('logcat -c'); sh(cmd); time.sleep(3)
    full = adb('logcat', '-d'); l = [x for x in full.split('\n') if 'LrPanel' in x or ('InputDispatcher' in x and re.search(r'cancel|steal|remov|reason|drop|pilfer', x, re.I))]
    open(f'{OUT}/log_{len(notes):02d}.txt', 'w').write(full)
    note(f'== {what}\n' + '\n'.join(x[19:330] for x in l[:24])); sh('input keyevent 4'); time.sleep(1.5)
swipe = f'input swipe {int(W * .8)} 6 {int(W * .8)} {int(H * .55)} '
sh('input keyevent 3'); time.sleep(2)
go('normal', swipe + '300')
go('normal, lento', swipe + '1200')
sh('setprop log.tag.LrNoTouch DEBUG'); go('sin toque hasta soltar', swipe + '300'); go('sin toque hasta soltar, lento', swipe + '1200'); sh('setprop log.tag.LrNoTouch INFO')
sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW ignore; am force-stop {PKG}'); time.sleep(2)
sh(f'settings put secure enabled_accessibility_services {PKG}/{PKG}.panel.PanelService; settings put secure accessibility_enabled 1'); time.sleep(6)
go('sin el punto de aviso', swipe + '600')
sh('cmd statusbar send-disable-flag statusbar-expansion'); go('sin cortina', swipe + '600')
