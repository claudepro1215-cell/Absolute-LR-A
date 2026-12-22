"""What an Android app is made of and what it needs from the system, without decompiling it.

  python3 audit.py app.apk > informe.md        (needs: pip install pyaxmlparser lxml cryptography, and readelf)

It reads what the package declares: manifest, signer, native libraries and what they link to, and the table of names of the DEX files
(classes and texts). It does not read or copy the code of any method, and nothing of the app goes into the output but names.
"""
import collections, hashlib, io, os, re, struct, subprocess, sys, tempfile, zipfile, logging
logging.disable(logging.CRITICAL)
from lxml import etree
from pyaxmlparser import APK
A = '{http://schemas.android.com/apk/res/android}'
NDK = set('c m dl log z android EGL GLESv2 GLESv3 GLESv1_CM jnigraphics OpenSLES mediandk nativewindow stdc++ aaudio camera2ndk vulkan c++_shared c++'.split())
# permissions that Android only gives to apps signed by who built the system, or placed inside it
SYSTEM_ONLY = 'INTERACT_ACROSS_USERS WRITE_MEDIA_STORAGE WRITE_SECURE_SETTINGS DEVICE_POWER CONTROL_DISPLAY_BRIGHTNESS INJECT_EVENTS START_ACTIVITIES_FROM_BACKGROUND SYSTEM_CAMERA LOG_COMPAT_CHANGE READ_COMPAT_CHANGE_CONFIG CONTROL_DEVICE_STATE INTERACT_ACROSS_USERS_FULL'.split()
FUNCTIONS = [
    ('Noche multicuadro', r'supernight|super\.night|nightmotion'), ('Fusión de cuadros', r'mfnr|swmf|\.hht|multiframe|capturefusion'), ('HDR', r'\.hdr|hdrvideo|mfhdr|xdr|ae_bracket'),
    ('Alta resolución y remosaico', r'remosaic|quadra_cfa|qcfa|ultrapixel'), ('Superresolución y zoom', r'superresolution|\.sat\.|insensorzoom|extendedmaxzoom|fovcrop'),
    ('Reconocimiento de escena', r'\.asd|\.misd|ai\.add|\.scene'), ('Retrato', r'bokeh|portrait|depurple'), ('Belleza', r'beauty|softlight|faceanalyze'), ('Obturador inteligente', r'aishutter|motiondetection'),
    ('Procesador de fotos del sistema (MIVI)', r'mivi|algoup|snapshotalgo|parallel'), ('Video', r'video|hfr|movie')]

def signer(b):
    end = b.rfind(b'PK\x05\x06'); cd = struct.unpack('<I', b[end + 16:end + 20])[0]
    if b[cd - 16:cd] != b'APK Sig Block 42': return 'sin firma v2'
    from cryptography import x509
    lp = lambda x, o: (x[o + 4:o + 4 + struct.unpack('<I', x[o:o + 4])[0]], o + 4 + struct.unpack('<I', x[o:o + 4])[0])
    p = cd - struct.unpack('<Q', b[cd - 24:cd - 16])[0]
    while p < cd - 24:
        n, i = struct.unpack('<QI', b[p:p + 12]); v = b[p + 12:p + 8 + n]; p += 8 + n
        if i != 0x7109871a: continue
        s, _ = lp(lp(lp(v, 0)[0], 0)[0], 0); _, o = lp(s, 0); c, _ = lp(lp(s, o)[0], 0)
        import warnings; warnings.simplefilter('ignore')
        return f'{x509.load_der_x509_certificate(c).subject.rfc4514_string()} · SHA-256 {hashlib.sha256(c).hexdigest()}'

def dex_strings(d):
    n, off = struct.unpack('<II', d[56:64])
    for p in struct.unpack(f'<{n}I', d[off:off + 4 * n]):
        while d[p] & 0x80: p += 1
        p += 1; yield d[p:d.index(b'\0', p)].decode('utf-8', 'replace')

def main(f):
    raw = open(f, 'rb').read(); z = zipfile.ZipFile(io.BytesIO(raw)); a = APK(f)
    m = etree.fromstring(etree.tostring(a.xml['AndroidManifest.xml'])); app = m.find('application')
    print(f'# {a.package} {a.version_name}\n\n- Tamaño: {len(raw) / 1e6:.0f} MB · SHA-256 `{hashlib.sha256(raw).hexdigest()}`\n- Firma: {signer(raw)}')
    print(f'- Identidad compartida con el sistema: {m.get("sharedUserId") or m.get(A + "sharedUserId") or "no"}')
    per = sorted({p.get(A + 'name') for p in m.findall('uses-permission')}); mine = [p for p in per if p.split('.')[-1] in SYSTEM_ONLY]
    brand = [p for p in per if re.search('miui|xiaomi|hyperos', p, re.I)]
    print(f'\n## Permisos\n\n{len(per)} en total.\n\n- **Solo para apps del sistema ({len(mine)}):** {", ".join(p.split(".")[-1] for p in mine)}\n- **Propios del fabricante ({len(brand)}):** {", ".join(brand)}')
    print('\n## Puertas de entrada que otras apps pueden usar\n')
    for t in ('activity', 'activity-alias', 'service', 'provider', 'receiver'):
        for e in app.findall(t):
            if e.get(A + 'exported') != 'true': continue
            acts = [x.get(A + 'name') for q in e.findall('intent-filter') for x in q.findall('action')]
            print(f'- {t} `{e.get(A + "name").split(".")[-1]}`' + (f' (exige {e.get(A + "permission")})' if e.get(A + 'permission') else '') + (': ' + ', '.join(sorted(set(acts))[:4]) if acts else ''))
    libs = {i.filename.split('/')[-1]: i for i in z.infolist() if i.filename.endswith('.so')}
    print('\n## Bibliotecas nativas\n\n| Biblioteca | MB | Pide al sistema |\n|---|---|---|'); outside = set()
    for n, i in sorted(libs.items(), key=lambda x: -x[1].file_size):
        with tempfile.NamedTemporaryFile(suffix='.so') as t:
            t.write(z.read(i)); t.flush(); d = subprocess.run(['readelf', '-dW', t.name], capture_output=True, text=True).stdout
        need = [x for x in re.findall(r'NEEDED.*\[(.*?)\]', d) if x not in libs and x[3:-3] not in NDK]; outside |= set(need)
        print(f'| {n} | {i.file_size / 1e6:.2f} | {", ".join(need) or "–"} |')
    decl = sorted({l.get(A + 'name') for l in app.findall('uses-native-library')} | {l.get(A + 'name') for l in app.findall('uses-library')})
    print(f'\n**Bibliotecas que no trae y pide al teléfono:** {", ".join(sorted(outside | set(decl)))}')
    text = set()
    for n in z.namelist():
        if re.fullmatch(r'classes\d*\.dex', n): text |= set(dex_strings(z.read(n)))
    keys = sorted(s for s in text if re.fullmatch(r'(com\.)?(xiaomi|qti|mediatek)\.[A-Za-z0-9_.]+|org\.(codeaurora|quic)\.[A-Za-z0-9_.]+', s) and s.count('.') >= 2 and not re.search(r'\.(permission|action|intent)\.', s))
    by = collections.defaultdict(list)
    for k in keys:
        for n, r in FUNCTIONS:
            if re.search(r, k, re.I): by[n].append(k); break
        else: by['Otros'].append(k)
    print(f'\n## Parámetros privados de cámara que conoce\n\n| Función | Cantidad | Ejemplos |\n|---|---|---|')
    for n in [n for n, _ in FUNCTIONS] + ['Otros']:
        if by[n]: print(f'| {n} | {len(by[n])} | {", ".join(f"`{x}`" for x in by[n][:4])} |')
    pk = collections.Counter('.'.join(s[1:-1].replace('/', '.').split('.')[:3]) for s in text if re.fullmatch(r'L[a-z][\w/$]+;', s))
    print('\n## Clases por paquete\n\n' + ', '.join(f'{p} ({n})' for p, n in pk.most_common(25)))

if __name__ == '__main__': main(sys.argv[1])
