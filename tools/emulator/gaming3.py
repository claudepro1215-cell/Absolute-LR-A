#!/usr/bin/env python3
"""LR Gaming 3 on a booted Android 15, over a fake game whose rhythm is known, with real apps behind. It checks that each mode changes what it says, that a
protected app is never touched, that everything goes back (also if the app dies in the middle), and that every screen opens. It says NOTHING about how much a
Xiaomi gains: this machine has no GPU and no HyperOS. Where HyperOS has a setting of its own, the setting is put there first, to see that LR changes it and
puts it back.

usage: gaming3.py GAMING.apk TESTGAME.apk SHIZUKU.apk OUTDIR parts...      parts: modos memoria muerte pantallas detectar comparar
"""
from emu import *
from emu import n
import html
PARTS = sys.argv[5:] or ['modos']
ACT = f'{PKG}/dev.absolutelr.gaming.MainActivity'
SVC = f'{PKG}/dev.absolutelr.gaming.session.SessionService'
D = 210 / 160
EXPERT = '{"color_gamut":2,"color_r":255,"color_g":255,"color_b":255,"color_hue":0,"color_saturation":0,"color_value":0,"contrast_ratio":0,"gamma":220}'
HYPER = {'POWER_PERFORMANCE_MODE_OPEN': '0', 'POWER_SAVE_MODE_OPEN': '0', 'POWER_BALANCED_MODE_OPEN': '1', 'three_gesture_down': 'screen_shot', 'three_gesture_long_press': 'partial_screen_shot', 'screen_optimize_mode': '1', 'expert_data': EXPERT}
def get(k, t='system'): return sh(f'settings get {t} {k}').strip()
def put(k, v, t='system'): sh(f"settings put {t} {k} '{v}'")
def back(p): return sh(f'cmd appops get {p} RUN_ANY_IN_BACKGROUND').strip().split('\n')[-1]
def pids(l): return {p: sh(f'pidof {p}').strip() for p in l}
def dead(t='x'): sh(f'am startservice -n {SVC} -a stop'); time.sleep(9)
def state(): return {t: sh(f'settings list {t}') for t in ('system', 'global', 'secure')}
def answers():
    x = sh(f'cat /data/data/{PKG}/shared_prefs/lr-gaming.xml'); m = re.search(r'<string name="answers">(.*?)</string>', x, re.S)
    return dict((l.split('\t')[0], l.split('\t')[1:]) for l in html.unescape(m.group(1) if m else '').split('\n') if l.count('\t') > 1)
def play(wait=14):
    sh(f'am start -W -a dev.absolutelr.gaming.START -n {ACT} --es pkg {GAME}', timeout=90)
    r = until(on_top, 60); ok(r is not None, 'el juego quedó al frente', 'el juego no se abrió'); time.sleep(wait)

note(adb('install', '-r', '-g', APK, timeout=180).strip().split('\n')[-1]); note(adb('install', '-r', GAME_APK).strip().split('\n')[-1])
SHOP, CHAT, MUSIC = 'org.ejemplo.tienda', 'org.ejemplo.mensajes', 'org.ejemplo.musica' # nobody protected it; protected; doing something for the person
for x in ('tienda', 'mensajes', 'musica'): note(adb('install', '-r', '-g', os.path.join(os.path.dirname(GAME_APK), f'{x}-de-prueba.apk')).strip().split('\n')[-1])
note(sh(f'dumpsys package {PKG} | grep -E "versionName|versionCode"').strip().replace('\n', ' '))
sh('settings put system screen_off_timeout 1800000'); adb('root'); time.sleep(4); adb('wait-for-device'); sh('logcat -b main,system,crash -c')
sh('settings put secure show_ime_with_hard_keyboard 0; settings put global ble_scan_always_enabled 1'); time.sleep(6)
linked = link(); ok(linked, 'el servicio de Shizuku está corriendo', 'no se pudo iniciar Shizuku')
sh('setprop persist.graphics.game_default_frame_rate.enabled true; setprop ro.surface_flinger.game_default_frame_rate_override 60; cmd wifi set-scan-always-available enabled')
note('tope de Android para juegos, simulado: ' + sh('getprop persist.graphics.game_default_frame_rate.enabled; getprop ro.surface_flinger.game_default_frame_rate_override').replace('\n', ' '))
for k, v in HYPER.items(): put(k, v)
sh(f'am start -W -n {ACT}', timeout=90); time.sleep(14); shot('primera_vez'); alive('primer inicio')
W, H = size(); note(f'pantalla {W}×{H}')
if linked: ok('link' in sh(f'ps -A -o NAME | grep {PKG}'), 'el proceso del enlace está corriendo', 'el proceso del enlace no arrancó')

OTHERS = [p for p in ('com.android.chrome', 'com.google.android.youtube', 'com.google.android.apps.maps', 'com.google.android.calendar', 'com.google.android.apps.photos', 'com.google.android.gm', SHOP, CHAT, MUSIC) if p in sh('pm list packages')]
def crowd():
    for p in OTHERS: sh(f'monkey -p {p} -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1'); time.sleep(5)
    sh('input keyevent HOME'); time.sleep(5)
    return pids(OTHERS)

if 'modos' in PARTS:
    for mode, wants in (('balanced', {}), ('steady', {'cap': 60}), ('max', {'cap': 0}), ('extreme', {'cap': 0})):
        note(f'\n## {mode}'); sh(f'am force-stop {PKG}; am force-stop {GAME}')
        for k, v in HYPER.items(): put(k, v)
        mine = CHAT; before = crowd(); note('abiertas: ' + ', '.join(p for p, v in before.items() if v))
        prefs(mode, json.dumps({'command': 'MANUAL', 'vivid': {'on': True, 'level': 60}, 'ai': {'mode': 'OFF'}}), keep=[mine, 'com.android.chrome'])
        nodes()  # the tool that reads the screen lets go of the rotation lock when it leaves: before counting what was there, and not in the middle
        was = state(); held0 = {p: back(p) for p in OTHERS}
        play(16)
        a = answers(); note('respuestas: ' + '; '.join(f'{k}={v[0]} ({v[1][:70]})' for k, v in a.items()))
        now = pids(OTHERS); note('siguen: ' + ', '.join(p for p, v in now.items() if v))
        ok(not before[mine] or now[mine] == before[mine], f'{mode}: la protegida sigue con el mismo proceso', f'{mode}: la protegida cambió de proceso: {before[mine]} → {now[mine]}')
        ok('ignore' not in back(mine), f'{mode}: a la protegida no se le frenó nada', f'{mode}: se frenó a la protegida')
        ok(now[MUSIC] == before[MUSIC] and 'ignore' not in back(MUSIC), f'{mode}: la que está sonando sigue, y sin freno', f'{mode}: se tocó la que está sonando: {before[MUSIC]} → {now[MUSIC]}, {back(MUSIC)}')
        ok(not before['com.android.chrome'] or bool(now['com.android.chrome']), f'{mode}: Chrome, protegida, sigue', f'{mode}: se cerró Chrome, protegida')
        if mode != 'balanced': ok('ignore' in back(SHOP), f'{mode}: la que nadie protegió quedó frenada', f'{mode}: no se frenó nada: {back(SHOP)}')
        lost = [p for p in OTHERS if before[p] and not now[p]]
        if mode in ('max', 'extreme'): ok(bool(lost), f'{mode}: cerró {len(lost)} sin proteger', f'{mode}: no cerró ninguna')
        g = sh(f'cmd game list-modes {GAME}').strip() + ' | ' + sh(f'cmd game list-configs {GAME}').strip().replace('\n', ' '); note('juego: ' + g[:260])
        if mode == 'steady': ok('custom' in g.split('available')[0] and 'Fps:60' in g and '0.9' in g, 'steady: tope de 60 y resolución al 90 %', 'steady: Android no anotó el tope')
        if mode == 'extreme': ok('custom' in g.split('available')[0] and '0.8' in g, 'extreme: resolución al 80 %', 'extreme: Android no anotó la resolución')
        ok(get('three_gesture_down') == 'none' and get('three_gesture_long_press') == 'none', f'{mode}: gestos de tres dedos apagados', f'{mode}: gestos: {get("three_gesture_down")}')
        e = get('expert_data'); ok('"color_saturation":30' in e and get('screen_optimize_mode') == '4', f'{mode}: Vivid movió los deslizadores de HyperOS', f'{mode}: Vivid no quedó puesto: {e} {get("screen_optimize_mode")}')
        fast = get('POWER_PERFORMANCE_MODE_OPEN'); ok(fast == ('1' if mode in ('max', 'extreme') else '0'), f'{mode}: modo rendimiento de HyperOS en {fast}', f'{mode}: modo rendimiento de HyperOS en {fast}')
        ok(get('zen_mode', 'global') != '0', f'{mode}: No molestar puesto', f'{mode}: No molestar no se puso')
        if mode != 'balanced': ok(sh('cmd wifi status | head -3; dumpsys wifi | grep -m1 "wifi_scan_always_enabled"').find('wifi_scan_always_enabled=true') < 0, f'{mode}: sin búsqueda de redes', f'{mode}: la búsqueda de redes sigue')
        w = sh('dumpsys wifi | grep -iE "low latency|lr-gaming|low_latency" | head -8'); note('wifi: ' + w.strip().replace('\n', ' | ')[:500])
        if mode in ('max', 'extreme'): note('sin tope de Android: ' + sh('getprop debug.graphics.game_default_frame_rate.disabled').strip())
        shot(f'{mode}_jugando')
        if mode == 'steady':  # protecting an app in the middle of a game lets it go at once
            sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page exceptions', timeout=90); time.sleep(9)
            if tap_text('Buscar una app'): sh('input text "tienda"'); time.sleep(2); sh('input keyevent BACK'); time.sleep(1); tap_text('Tienda de prueba'); time.sleep(4); ok('ignore' not in back(SHOP), 'protegida en medio de la partida, queda libre en el momento', f'sigue frenada: {back(SHOP)}'); shot('proteger_jugando')
            sh(f'monkey -p {GAME} -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1'); time.sleep(3)
        if mode == 'max':  # the panel, to see where its modes are
            sh(f'am startservice -n {SVC} -a panel'); time.sleep(2.5); shot('panel'); sh(f'input swipe {int(W * 0.85)} {int(H * 0.7)} {int(W * 0.85)} {int(H * 0.2)} 300'); time.sleep(1.2); shot('panel_abajo')
            px = lambda x, y: sh(f'input tap {int(W * x)} {int(H * y)}')
            px(0.688, 0.677); time.sleep(1.2); shot('panel_extreme_avisa'); ok('0.8' not in sh(f'cmd game list-configs {GAME}'), 'Extreme desde el panel primero avisa', 'el panel aplicó Extreme sin avisar')
            px(0.688, 0.677); r = until(lambda: '0.8' in sh(f'cmd game list-configs {GAME}'), 25, 2); ok(r is not None, 'y al tocarlo otra vez cambia el modo en medio de la partida', 'el panel no cambió de modo'); time.sleep(8); shot('panel_extreme')
            ok(sh(f'pidof {CHAT}').strip() == before[CHAT] and 'ignore' not in back(CHAT) and sh(f'pidof {MUSIC}').strip() == before[MUSIC], 'el cambio de modo respetó a la protegida y a la que suena', 'el cambio de modo tocó a una protegida')
            px(0.81, 0.55); time.sleep(0.5)  # another mode, and the session ends right after: nothing may be left on
        if mode != 'max':
            time.sleep(22)
            cpu = sh(f'top -b -n 3 -d 3 -o PID,%CPU,ARGS | grep {PKG}').strip().split('\n')[-2:]; note(f'{mode}: CPU de LR Gaming (% de un núcleo): ' + ', '.join(' '.join(l.split()[1:3]).replace(PKG, 'app') for l in cpu if len(l.split()) > 2) + f'; memoria {pss():.0f} MB')
        dead(); after = state()
        for t in was:
            skip = re.compile(r'^(next_|volume_|.*(time|count|_ms|uptime|boot|token|timestamp|version|zen_duration|etag).*)', re.I)
            x = {l for l in was[t].split('\n') if '=' in l and not skip.match(l)}; y = {l for l in after[t].split('\n') if '=' in l and not skip.match(l)}
            diff = sorted((x ^ y), key=str)[:8]
            ok(not diff, f'{mode}: los ajustes «{t}» volvieron a como estaban', f'{mode}: quedaron distintos en {t}: {diff}')
        held1 = {p: back(p) for p in OTHERS}; ok(all(('ignore' in held1[p]) == ('ignore' in held0[p]) for p in OTHERS), f'{mode}: nadie quedó frenado', f'{mode}: quedaron frenadas: {[p for p in OTHERS if "ignore" in held1[p]]}')
        ok('standard' in sh(f'cmd game list-modes {GAME}').split('available')[0], f'{mode}: el juego volvió a su modo', f'{mode}: el juego quedó en otro modo')
        ok('SessionService' not in sh(f'dumpsys activity services {PKG} | grep ServiceRecord'), f'{mode}: no queda ningún servicio', f'{mode}: el servicio sigue vivo')

if 'muerte' in PARTS:
    note('\n## la app muere en medio de una partida'); sh(f'am force-stop {PKG}; am force-stop {GAME}')
    for k, v in HYPER.items(): put(k, v)
    crowd(); prefs('extreme', json.dumps({'command': 'MANUAL', 'vivid': {'on': True, 'level': 60}, 'ai': {'mode': 'OFF'}})); was = state(); play(14)
    ok(get('three_gesture_down') == 'none', 'estaba todo puesto', 'la sesión no aplicó los cambios')
    held = [p for p in OTHERS if 'ignore' in back(p)]; note(f'frenadas: {held}')
    sh(f'kill -9 $(pidof {PKG})'); time.sleep(5); note(f'muerta: gestos {get("three_gesture_down")}, colores {get("screen_optimize_mode")}')
    sh(f'am start -W -n {ACT}', timeout=90); time.sleep(14)
    left = {k: get(k) for k in HYPER if get(k) != HYPER[k]}; ok(not left, 'al volver a abrirla, repuso todo', f'quedó sin reponer: {left}')
    held = [p for p in OTHERS if 'ignore' in back(p)]; ok(not held, 'y soltó a las que tenía frenadas', f'siguen frenadas: {held}')
    note('\n## Shizuku se corta en medio de una partida, y vuelve con LR Gaming abierta'); crowd(); play(14); ok(get('three_gesture_down') == 'none' and 'ignore' in back(SHOP), 'estaba todo puesto', f'la sesión no aplicó los cambios: {get("three_gesture_down")} {back(SHOP)}')
    sh('kill -9 $(pidof shizuku_server)'); time.sleep(3); dead(); note(f'sin Shizuku no se puede reponer: gestos {get("three_gesture_down")}, Tienda {back(SHOP)}')
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page settings', timeout=90); time.sleep(8); shot('aviso_sin_reponer'); t = ' | '.join(e.get('text', '') for e in nodes()); ok('sin reponer' in t, 'la app lo dice', 'la app no avisa que quedó algo sin reponer')
    shizuku(); time.sleep(16); left = {k: get(k) for k in HYPER if get(k) != HYPER[k]}; ok(not left and 'ignore' not in back(SHOP), 'cuando Shizuku vuelve, repone sola', f'quedó sin reponer: {left}, Tienda {back(SHOP)}')

if 'detectar' in PARTS:
    note('\n## detectar un juego abierto desde otro lado'); sh(f'am force-stop {PKG}; am force-stop {GAME}')
    prefs('balanced', json.dumps({'command': 'AUTO', 'detect': True})); sh(f'am start -W -n {ACT}', timeout=90); time.sleep(12); sh('input keyevent HOME'); time.sleep(4)
    note('esperando: ' + sh(f'dumpsys activity services {PKG} | grep -E "ServiceRecord|isForeground"').strip().replace('\n', ' ')[:200])
    sh(f'monkey -p {GAME} -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1'); time.sleep(16); shot('detectado')
    t = sh(f'dumpsys notification --noredact | grep -A90 "pkg={PKG} " | grep -m6 -E "android.title|android.text"'); note('notificación: ' + t.strip().replace('\n', ' ')[:200])
    ok('Juego de prueba' in t, 'la sesión empezó sola', 'no detectó el juego'); dead()
    ok('SessionService' in sh(f'dumpsys activity services {PKG} | grep ServiceRecord'), 'al terminar sigue esperando', 'dejó de esperar')
    c = sh(f'top -b -n 4 -d 3 -o PID,%CPU,ARGS | grep {PKG}').strip().split('\n')[-1]; note('CPU esperando: ' + c[:80]); sh(f'am startservice -n {SVC} -a unwatch'); time.sleep(3)

if 'comparar' in PARTS:
    note('\n## una comparación de verdad, de un minuto por pasada'); sh('setprop debug.lr.fps 0; setprop debug.lr.px 160')
    prefs(None, json.dumps({'command': 'MANUAL'}), benches=json.dumps([{'pkg': GAME, 'min': 1, 'runs': []}]))
    for turn in ('none', 'steady'):
        sh(f'am force-stop {PKG}'); pid = sh(f'pidof {GAME}').strip() # the game stays open, as with a person
        if turn == 'steady':  # skips Balanced: a minute more that shows nothing new
            x = sh(f'cat /data/data/{PKG}/shared_prefs/lr-gaming.xml'); b = json.loads(re.search(r'<string name="benches">(.*?)</string>', x, re.S).group(1).replace('&quot;', '"'))
            note('pasadas: ' + json.dumps(b)[:300]); ok(len(b[0]['runs']) == 1 and b[0]['runs'][0]['mode'] == 'none', 'quedó anotada la pasada sin LR Gaming', 'la pasada no quedó anotada')
            b[0]['runs'].append({**b[0]['runs'][0], 'mode': 'balanced'}); prefs(None, json.dumps({'command': 'MANUAL'}), benches=json.dumps(b))
        sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page compare', timeout=90); time.sleep(13); shot(f'comparar_{turn}')
        if not tap_text('Empezar'): break
        r = until(on_top, 60); ok(r is not None, f'{turn}: el juego se abrió', f'{turn}: el juego no se abrió'); time.sleep(20); a = answers(); note(f'{turn}: ' + '; '.join(f'{k}={v[0]}' for k, v in a.items()))
        if turn == 'steady': ok(bool(pid) and sh(f'pidof {GAME}').strip() != pid and a.get('SCALE', ['?'])[0] == 'DONE', 'la pasada cierra el juego y lo abre con su resolución', f'el juego era {pid} y es {sh(f"pidof {GAME}").strip()}; resolución {a.get("SCALE")}')
        time.sleep(85); shot(f'comparar_{turn}_fin'); sh('input keyevent HOME'); time.sleep(4)
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page compare', timeout=90); time.sleep(8); shot('comparar_resultado')
    t = ' | '.join(e.get('text', '') for e in nodes() if e.get('text')); note('pantalla: ' + t[:700]); ok('Stable FPS' in t and 'Referencia' in t, 'muestra las pasadas con su veredicto', 'no muestra los resultados'); sh('setprop debug.lr.fps ""; setprop debug.lr.px ""')

if 'pantallas' in PARTS:
    note('\n## todas las pantallas'); sh(f'am force-stop {PKG}'); crowd(); prefs(None, json.dumps({'command': 'AUTO'}), keep=['com.android.chrome'])
    for page in ('', 'games', 'performance', 'ai', 'compare', 'exceptions', 'display', 'monitor', 'sessions', 'settings'):
        sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page "{page or "x"}"', timeout=90); time.sleep(14 if not page else 6); shot('p_' + (page or 'dashboard')); alive(page or 'dashboard')
        t = [e.get('text') for e in nodes() if e.get('text')]; note(f'{page or "dashboard"}: ' + ' | '.join(t)[:420])
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page exceptions'); time.sleep(4)
    if tap_text('Buscar una app'): sh('input text "you"'); time.sleep(2); shot('p_exceptions_busca'); sh('input keyevent BACK'); time.sleep(1); tap_text('YouTube'); time.sleep(1); shot('p_exceptions_protege')
    x = sh(f'cat /data/data/{PKG}/shared_prefs/lr-gaming.xml'); ok('com.google.android.youtube' in x.split('name="keep"')[-1][:600], 'proteger una app desde la lista queda guardado', 'no quedó guardada la excepción')
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page x'); time.sleep(5)
    if tap_text('Extreme'): time.sleep(1); shot('extreme_pregunta'); ok(any('Usar Extreme' in e.get('text', '') for e in nodes()), 'Extreme avisa antes', 'Extreme no avisó'); tap_text('Usar Extreme'); time.sleep(1.5); shot('extreme_elegido')
    if tap_text('Manejo todo yo'): time.sleep(2); shot('a_mano')
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page display'); time.sleep(6)
    if tap_text('Probar 6 segundos'): time.sleep(1); note(f'probando: esquema {get("screen_optimize_mode")}'); ok(get('screen_optimize_mode') == '4', 'la prueba de Vivid cambia el esquema', 'la prueba de Vivid no hizo nada'); time.sleep(9); ok(get('screen_optimize_mode') == '1' and get('expert_data') == EXPERT, 'y vuelve sola', f'no volvió: {get("screen_optimize_mode")}')
    sh(f'am start -W -a dev.absolutelr.gaming.OPEN -n {ACT} --es page games'); time.sleep(5)
    if tap_text('Configurar este juego'): time.sleep(2); shot('p_editor'); sh(f'input swipe {W * 3 // 4} {int(H * 0.8)} {W * 3 // 4} {int(H * 0.2)} 300'); time.sleep(1); shot('p_editor_abajo')
    note('fotogramas: ' + ' | '.join(l.strip() for l in sh(f'dumpsys gfxinfo {PKG}').split('\n') if re.search(r'Total frames|Janky frames:|50th|90th|99th', l))[:300]); note(f'memoria con el agujero dibujándose: {pss():.0f} MB')
    sh('input keyevent HOME'); time.sleep(8); ok(not any('lr-hole' in t for t in threads()), 'fuera de la app el agujero no dibuja', 'el agujero sigue dibujando atrás')
    sh(f'am start -W -n {ACT}'); time.sleep(4); sh(f'monkey -p {PKG} --throttle 70 --pct-syskeys 0 --pct-appswitch 0 -s 11 1200 > /dev/null 2>&1', timeout=240); time.sleep(3); shot('despues_del_mono')

exits('al final'); crash = sh('logcat -d -b crash'); open(os.path.join(OUT, 'crash.txt'), 'w').write(crash); open(os.path.join(OUT, 'log.txt'), 'w').write(sh('logcat -d -s LrHole LrSession LrCapture AndroidRuntime ShizukuServer ShizukuUserService'))
own = '\n'.join(b for b in re.split(r'(?=^.*FATAL EXCEPTION)', crash, flags=re.M) if f'Process: {PKG}' in b and 'DeadSystem' not in b)
ok(not own, 'ningún cierre', 'hubo cierres:\n' + '\n'.join(own.split('\n')[:40]))
print(f'\n{len(problems)} problemas')
sys.exit(0)
