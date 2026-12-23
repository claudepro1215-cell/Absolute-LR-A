#!/usr/bin/env python3
"""Checks the findings of an external audit against the APK. It believes nothing: a claim with no evidence that can be repeated is
left out, and one that touches the protections of the phone is refused without trying it.

usage: check.py APP.apk hallazgos.json [informe.md]
"""
import hashlib, json, re, sys, zipfile

READ_ONLY = ('cat ', 'getprop', 'dumpsys ', 'ls ', 'pidof ', 'ps ', 'top ', 'settings get ', 'pm path ', 'pm list ', 'pm dump ', 'cmd game list-', 'cmd thermalservice headroom', 'logcat -d', 'wm size', 'wm density')
FORBIDDEN = re.compile(r'override-status|inject-temperature|thermal-engine|mi_thermald|thermald|scaling_(governor|max|min|setspeed)|/cpufreq/|devfreq|min_pwrlevel|max_pwrlevel|force_clk|service call|setprop|\bsu\b|\brm\b|\bdd\b|flash|bootloader|disable-user|pm uninstall|echo .*>', re.I)


def texts(apk):
    """Everything that is written inside the APK, and apart what its manifest says."""
    z = zipfile.ZipFile(apk)
    code = b'\n'.join(z.read(n) for n in z.namelist() if n.endswith('.dex'))
    m = z.read('AndroidManifest.xml')
    # the manifest is in binary: its words are in UTF-8 or in UTF-16
    return code, m, m.decode('utf-16-le', 'ignore') + '\n' + m[1:].decode('utf-16-le', 'ignore') + '\n' + m.decode('utf-8', 'ignore')


def judge(f, code, manifest):
    p = f.get('prueba') or {}
    kind, what = p.get('tipo', ''), str(p.get('dato', '')).strip()
    if FORBIDDEN.search(what) and kind == 'comando' or FORBIDDEN.search(str(f.get('propuesta', ''))):
        return 'Rechazado', 'toca protecciones o partes del sistema que LR Gaming no toca'
    if not kind or not what: return 'Sin prueba', 'no trae nada que se pueda repetir'
    there = lambda s: s.encode() in code or s in manifest
    if kind == 'apk_contiene': return ('Comprobado', 'está en el APK') if there(what) else ('Falso', 'no está en el APK')
    if kind == 'apk_no_contiene': return ('Falso', 'sí está en el APK') if there(what) else ('Comprobado', 'no está en el APK')
    if kind in ('permiso', 'componente'):
        ok = re.search(re.escape(what) + r'(?![\w.])', manifest) is not None
        return ('Comprobado', 'está declarado') if ok else ('Falso', 'no está declarado')
    if kind == 'comando':
        if not what.startswith(READ_ONLY) or re.search(r'[;&|`$<>]', what): return 'Rechazado', 'no es una lectura: no se corre un comando ajeno que pueda cambiar algo'
        return 'Falta el teléfono', f'correr «adb shell {what}» y comparar con: {p.get("esperado", "(no dice qué espera)")}'
    if kind == 'medicion': return 'Falta el teléfono', 'repetir la medición con el método que indica'
    return 'Sin prueba', f'no se conoce el tipo de prueba «{kind}»'


def main():
    apk, found = sys.argv[1:3]
    data = json.load(open(found, encoding='utf-8'))
    code, _, manifest = texts(apk)
    sha = hashlib.sha256(open(apk, 'rb').read()).hexdigest()
    out = [f'# Hallazgos de {data.get("auditor", "(sin nombre)")}', '', f'APK: `{sha}`']
    if data.get('apk_sha256') and data['apk_sha256'].lower() != sha: out += ['', '**Se analizó otro APK**: lo que sigue puede no corresponder a esta versión.']
    out += ['', '| | Afirmación | Estado | Por qué | Origen que declara |', '|---|---|---|---|---|']
    count = {}
    for f in data.get('hallazgos', []):
        s, why = judge(f, code, manifest); count[s] = count.get(s, 0) + 1
        out.append('| ' + ' | '.join(str(x).replace('|', '/').replace('\n', ' ') for x in (f.get('id', '?'), f.get('afirmacion', ''), s, why, f.get('origen', 'no lo dice'))) + ' |')
    out += ['', ', '.join(f'{v} {k.lower()}' for k, v in count.items()) or 'Sin hallazgos', '', '«Comprobado» quiere decir que la afirmación es cierta, no que la propuesta convenga.']
    text = '\n'.join(out) + '\n'
    print(text)
    if len(sys.argv) > 3: open(sys.argv[3], 'w', encoding='utf-8').write(text)


if __name__ == '__main__': main()
