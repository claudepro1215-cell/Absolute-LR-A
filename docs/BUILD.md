# Compilar, instalar y medir

## 1. GitHub Actions (recomendado)

Repo privado: cada push a `main` corre `.github/workflows/build.yml`:

1. Tests unitarios de todos los módulos.
2. `assembleDebug` de las tres apps.
3. Verifica la firma de cada APK con `apksigner`.
4. Publica un artefacto por app (`lr-launcher-debug-N`, `lr-center-debug-N`,
   `lr-cameraprobe-debug-N`) y uno con el log y los reportes de tests.
5. Escribe un resumen en texto en la rama `ci-status` (`last-run.md`). Así puedo leer
   el resultado sin acceso a Actions. Solo contiene salida del build.

`versionCode` = número de corrida, así cada APK se instala encima del anterior.

### Firma: clave de pruebas del proyecto (una vez, en tu PC)

Ninguna clave ni contraseña vive en el repo. La clave queda en tu PC (como respaldo) y
en GitHub Secrets (para CI). Sin ella, cada corrida firma con una clave descartable y
Android no deja actualizar encima: habría que desinstalar, y el launcher perdería las
apps fijadas.

```bash
keytool -genkeypair -v -keystore lr-test.keystore -alias lrtest \
  -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=ABSOLUTE LR Test"
```

`keytool` viene con Android Studio (`<Android Studio>/jbr/bin/keytool`). Te pide una
contraseña: usá una nueva, larga, que no uses en otro lado.

Codificá el archivo en base64:

- PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("lr-test.keystore")) | Set-Clipboard`
- Linux/WSL: `base64 -w0 lr-test.keystore`

En GitHub: *repo → Settings → Secrets and variables → Actions → New repository secret*:

| Secret | Valor |
|---|---|
| `LR_KEYSTORE_B64` | el base64 del archivo |
| `LR_KEYSTORE_PASSWORD` | la contraseña del keystore |
| `LR_KEY_ALIAS` | `lrtest` |
| `LR_KEY_PASSWORD` | la misma contraseña (keytool usa la misma para la clave) |

Guardá `lr-test.keystore` y la contraseña en un lugar seguro (gestor de contraseñas).
Si se pierden, no se rompe nada: cambiás la clave y desinstalás las apps una vez.

**Importante:** si instalaste APKs firmados con otra clave, la primera instalación con
la clave nueva requiere desinstalar esa app una vez.

El resumen de `ci-status` dice `signing: project-key` cuando la clave se usó.

## 2. Local (opcional)

Con 16 GB alcanza de sobra para estas apps (no es la ROM). Requiere JDK 17 y Android SDK
(Android Studio lo instala). En Windows funciona directo; en WSL2/Linux también.

```bash
./gradlew testDebugUnitTest assembleDebug     # Windows: gradlew.bat (o usá Android Studio)
```

La primera vez descarga Gradle 8.9 y dependencias (~1–2 GB en `~/.gradle`).
El repo no incluye `gradle-wrapper.jar` (binario): Android Studio no lo necesita, y
desde terminal se genera una vez con `gradle wrapper --gradle-version 8.9`.

Para firmar localmente con la clave del proyecto, definí las mismas variables
(`LR_KEYSTORE_PATH` apuntando al archivo, más las tres de contraseña y alias) antes
de compilar.

## 3. Instalar en el teléfono (sin root)

```bash
adb install -r apps/launcher/build/outputs/apk/debug/launcher-debug.apk
adb install -r apps/center/build/outputs/apk/debug/center-debug.apk
adb install -r apps/cameraprobe/build/outputs/apk/debug/cameraprobe-debug.apk
```

**LR Launcher en HyperOS:** abrilo desde su ícono para probarlo sin hacerlo el inicio
predeterminado. Si lo elegís como inicio, HyperOS desactiva los gestos de navegación
con launchers de terceros y vuelve a 3 botones. Para volver, elegí de nuevo el launcher
del sistema en los ajustes de apps predeterminadas (o desinstalá LR Launcher).

## 4. Medir (antes de afirmar que algo es fluido)

Arranque en frío:

```bash
adb shell am force-stop dev.absolutelr.center
adb shell am start -W -n dev.absolutelr.center/.CenterActivity   # mirar TotalTime
```

Fotogramas del launcher (abrir y cerrar el cajón ~20 veces entre los dos comandos):

```bash
adb shell dumpsys gfxinfo dev.absolutelr.launcher reset
adb shell dumpsys gfxinfo dev.absolutelr.launcher   # Janky frames, percentiles 50/90/95/99
```

Memoria:

```bash
adb shell dumpsys meminfo dev.absolutelr.launcher   # TOTAL PSS
```

Traza completa (scheduler, frecuencias, frames):

```bash
adb shell perfetto -o /data/misc/perfetto-traces/lr.pftrace -t 10s \
  sched freq idle am wm gfx view input
adb pull /data/misc/perfetto-traces/lr.pftrace
```

Abrila en https://ui.perfetto.dev y mirá la pista *Expected/Actual Timeline* de la app.

Guardá los números en `docs/ISSUES.md` (sección Mediciones) con fecha y ROM. Son la
línea base contra la que se compara cada cambio.

## 5. Camera Probe → reporte

Abrí *LR Camera Probe → Analizar → Compartir* y mandame el JSON. Correlo dos veces:
ahora en HyperOS y después en LineageOS 24.0. La diferencia entre ambos es la
información que decide la arquitectura de LR Camera.
