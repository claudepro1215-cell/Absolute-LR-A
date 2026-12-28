"""What the emulator tests share: talking to Android, taking notes, and the link."""
import atexit, json, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, GAME_APK, SHIZUKU, OUT = sys.argv[1:5]
PKG, GAME, SHI = os.environ.get('LR_PKG', 'dev.absolutelr.gaming'), 'dev.absolutelr.testgame', 'moe.shizuku.privileged.api'
ADB = os.path.join(os.environ.get('ANDROID_HOME', ''), 'platform-tools', 'adb') if os.environ.get('ANDROID_HOME') else 'adb'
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
def bad(s): problems.append(s); note('PROBLEMA: ' + s)
def ok(cond, good, wrong): note('bien: ' + good) if cond else bad(wrong)


def shot(name):
    n[0] += 1
    b = adb('exec-out', 'screencap', '-p', text=False)
    if b[:4] == b'\x89PNG': open(os.path.join(OUT, f'{n[0]:02d}_{name}.png'), 'wb').write(b)


def size():
    m = re.findall(r'(\d+)x(\d+)', sh('wm size'))
    if not m: note('se perdió el emulador'); sys.exit(3)
    a, b = sorted(map(int, m[-1]))
    return b, a  # lying down


def nodes():
    for _ in range(3):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml', timeout=30)
        x = sh('cat /sdcard/w.xml 2>/dev/null')
        if '<hierarchy' in x:
            try: return [e.attrib for e in ET.fromstring(x[x.index('<?xml'):x.rindex('>') + 1]).iter('node')]
            except (ET.ParseError, ValueError): pass
        time.sleep(0.6)
    return []


def tap_text(label, wait=1.2, needed=True):
    for e in nodes():
        if label.lower() in (e.get('text', '') + '|' + e.get('content-desc', '')).lower():
            a = list(map(int, re.findall(r'-?\d+', e['bounds'])))
            sh(f'input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}'); time.sleep(wait)
            return True
    if needed: bad(f'no aparece «{label}»')
    return False


def alive(what):
    if sh(f'pidof {PKG}').strip(): return True
    bad(f'la app se cerró: {what}')
    return False


@atexit.register
def summary(): open(os.path.join(OUT, 'resumen.txt'), 'w').write('\n'.join(notes) + f'\n\n{len(problems)} problemas\n' + '\n'.join(problems))

def threads(): return [l for l in sh(f'ps -T -o NAME,TID -p $(pidof {PKG})').split('\n') + sh(f'cat /proc/$(pidof {PKG})/task/*/comm').split('\n') if 'lr-' in l]
def pss():
    open(os.path.join(OUT, f'memoria_{n[0]:02d}.txt'), 'w').write(sh(f'dumpsys meminfo $(pidof {PKG})'))
    m = re.search(r'TOTAL PSS:\s+(\d+)', sh(f'dumpsys meminfo $(pidof {PKG})')) or re.search(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo $(pidof {PKG})'))
    return int(m.group(1)) / 1024 if m else -1



def prefs(profile, settings='{}', keep=(), game=None, benches=None):
    q = lambda t: t.replace('&', '&amp;').replace('"', '&quot;').replace('<', '&lt;')
    games = json.dumps([{'pkg': GAME, 'profile': profile, **(game or {})}])
    more = '<set name="keep">' + ''.join(f'<string>{k}</string>' for k in keep) + '</set>' + (f'<string name="benches">{q(benches)}</string>' if benches else '')
    open('prefs.xml', 'w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"games\">{q(games)}</string><string name=\"settings\">{q(settings)}</string>{more}</map>")
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml')
    sh(f'mkdir -p /data/data/{PKG}/shared_prefs; chown $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs; cd /data/data/{PKG}/shared_prefs && cp /data/local/tmp/prefs.xml lr-gaming.xml && chown $(stat -c %u:%g /data/data/{PKG}) lr-gaming.xml && chmod 660 lr-gaming.xml && restorecon lr-gaming.xml')

def limit(): m = re.search(r'Fps:(\d+)', sh(f'cmd game list-configs {GAME}')); return int(m.group(1)) if m and 'custom' in sh(f'cmd game list-modes {GAME}').split('available')[0] else 0
def drawn(sec): sh('logcat -b main,system -c'); time.sleep(sec); v = [int(x) for x in re.findall(r'drawn=(\d+)', sh('logcat -d -s TestGame:I'))]; return v
def until(cond, sec, step=3):
    t = time.time()
    while time.time() - t < sec:
        if cond(): return time.time() - t
        time.sleep(step)
    return None


def exits(when):
    """Android remembers why each process of the app ended: a crash, a freeze, lack of memory or an order."""
    t = sh(f'dumpsys activity exit-info {PKG}')
    l = [f"{a.strip()} {b}" for a, b in re.findall(r'process=(\S+).*?reason=([^\n]*?)(?: status=|\n)', t, re.S)][:6]
    note(f'salidas de la app ({when}): ' + ('; '.join(l) or 'ninguna')); open(os.path.join(OUT, f'salidas_{n[0]:02d}.txt'), 'w').write(t)
    return t


def on_top(): return GAME in sh('dumpsys activity activities | grep topResumedActivity')


def link():
    """Permissions, and Shizuku's service as ADB (uid 2000)."""
    for op in ('SYSTEM_ALERT_WINDOW', 'GET_USAGE_STATS'): sh(f'appops set {PKG} {op} allow')
    sh(f'cmd notification allow_dnd {PKG}')
    if not os.path.exists(SHIZUKU): return False
    note('shizuku: ' + adb('install', '-r', SHIZUKU).strip().split('\n')[-1])
    sh(f'pm grant {PKG} moe.shizuku.manager.permission.API_V23')
    sh(f'am start -W -n {SHI}/moe.shizuku.manager.MainActivity'); time.sleep(4)
    return shizuku()


def shizuku():
    """Starts its service, as the person does after each restart."""
    base = os.path.dirname(sh(f'pm path {SHI}').strip().split(':', 1)[-1])
    out = sh(f'su 2000 {base}/lib/x86_64/libshizuku.so', timeout=40)
    note('shizuku: ' + (out.strip().split('\n') or ['?'])[-1][:120]); time.sleep(3)
    return 'shizuku_server' in sh('ps -A -o NAME')


def learned():
    """What LR AI wrote down, with its decisions in the notes."""
    raw = sh(f'cat /data/data/{PKG}/files/ai/{GAME}.game.json'); open(os.path.join(OUT, 'lr-ai.json'), 'w').write(raw)
    m = json.loads(raw)
    for d in m['decisions']: note(f"   {d['second']} s, {d['goal']}: {d['from'].get('cap', 0)} -> {d['to'].get('cap', 0)} FPS, {d['verdict']}. {d['why']} | {d['result']}")
    v = m['visits'][-1]; note(f"   sesión: {v['seconds']} s, estables {v.get('stable')}, máx {v.get('tMax')} °C, límite {v['limit']}; hilo {m.get('thread')}, imagen {m.get('picture')}, RAM {m.get('ram')} MB")
    return m
