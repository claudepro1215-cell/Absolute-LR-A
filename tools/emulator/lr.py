"""What the tests of LR System on the emulator share. Arguments of whoever uses it: LR-SYSTEM.apk OUTDIR"""
import atexit, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1:3]
PKG = 'dev.absolutelr.system'
SERVICE = f'{PKG}/{PKG}.panel.PanelService'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
os.makedirs(OUT, exist_ok=True)
notes, problems, n = [], [], [0]


def adb(*a, timeout=60, text=True):
    try:
        r = subprocess.run([ADB, *a], capture_output=True, timeout=timeout)
        return (r.stdout + r.stderr).decode('utf-8', 'replace') if text else r.stdout
    except subprocess.TimeoutExpired:
        note(f'sin respuesta en {timeout} s: adb {" ".join(a)[:80]}')
        return '' if text else b''
def sh(c, timeout=60): return adb('shell', c, timeout=timeout)
def note(s): notes.append(s); print(s, flush=True)
def ok(cond, good, wrong):
    if not cond: problems.append(wrong)
    note(('bien: ' + good) if cond else ('PROBLEMA: ' + wrong)); return bool(cond)


@atexit.register
def summary(): open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))


def shot(name):
    n[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG': open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b)
def until(cond, sec, step=0.4):
    t = time.time()
    while time.time() - t < sec:
        if cond(): return time.time() - t
        time.sleep(step)
    return None


def pid(): return sh(f'pidof {PKG}').strip()
def part(name, t):
    m = re.search(name + r' services:\{(.*?)\}\s*\n', t, re.S); return m.group(1) if m else ''
def state():
    """What Android has: (given, connected, marked as "not working")."""
    t = sh('dumpsys accessibility')
    bound = part('Bound', t)
    return 'PanelService' in part('Enabled', t), 'Panel de ABSOLUTE LR' in bound or 'PanelService' in bound, 'PanelService' in part('Crashed', t)
def strip(): return bool(re.search(r'Window #\d+ Window\{\S+ \S+ LR Panel borde\}', sh('dumpsys window windows')))
def healthy(): return state() == (True, True, False) and strip()
def adj(): return int(sh(f'cat /proc/{pid().split()[0]}/oom_score_adj').strip() or 999)
def task():
    m = re.search(r'\* Recent #\d+: Task\{\S+ #(\d+)[^\n]*A=\d+:' + re.escape(PKG), sh('dumpsys activity recents')); return m.group(1) if m else None
def opens(page=0): sh(f'am start -W -n {PKG}/.MainActivity --ei page {page}', timeout=90); time.sleep(3)
def home(): sh('input keyevent 3'); time.sleep(2)
def give(): sh(f'settings put secure enabled_accessibility_services {SERVICE}; settings put secure accessibility_enabled 1')
def take(): sh('settings delete secure enabled_accessibility_services')
def said():
    """The words on the screen. Looking makes Android let go of every accessibility service for a moment: it is a disconnection too."""
    for _ in range(3):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=40)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [e.attrib.get('text') for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node') if e.attrib.get('text')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.6)
    return []
def ends(): return sh(f'dumpsys activity exit-info {PKG}')
def same(p, what): return ok(pid() == p and healthy(), f'{what}: mismo proceso, conectado y con la franja', f'{what}: proceso {p} → {pid()}, (dado, conectado, «no funciona») = {state()}, franja {strip()}')
