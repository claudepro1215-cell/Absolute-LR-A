# Compilar, instalar y medir

> LR System y LR Launcher ya no se compilan con GitHub Actions: ver [`CI.md`](CI.md).

## 1. Instalar en el teléfono (lo normal)

Cada push a `main` compila todo y publica los APK en **Releases → "Último build"** del
repo (desde el navegador del teléfono o la app de GitHub). Descargá el APK y abrilo;
la primera vez Android pide permitir "instalar apps de origen desconocido" para la app
desde la que lo abrís.

| APK | App |
|---|---|
| `LR-Launcher-ciN.apk` | LR Launcher |
| `LR-Camera-ciN.apk` | LR Camera |
| `LR-Center-ciN.apk` | LR Center |
| `LR-CameraProbe-ciN.apk` | LR Camera Probe |

`N` es el número de compilación y también el `versionCode`: cada APK nuevo se instala
**encima** del anterior, sin perder datos (apps fijadas, carpetas, ajustes).

## 2. Qué hace cada compilación (GitHub Actions)

Cada push a `main` corre `build` y `engine`. El emulador se corre a pedido, porque tarda cerca de una hora por versión de
Android y los minutos de un repositorio privado tienen un tope mensual.

| Trabajo | Qué hace | Dónde deja el resultado |
|---|---|---|
| `build` | Tests unitarios, APK de todas las apps, verificación de la firma con `apksigner` y dibujo de las pantallas | Pre-release «Último build» (solo desde `main`), resumen en la rama `ci-status`, pantallas en la pre-release `screens` |
| `engine` | Pruebas del motor de fotos, optimizado y con ASan + UBSan | Rama `ci-engine` |
| `emulator` | Instala la cámara en un emulador con cámara sintética y recorre todos los modos, la galería y los ajustes. Android 13 y Android 15 (las reglas actuales del sistema); las cámaras emuladas de los dos publican RAW | Pre-releases `emulator-33` y `emulator-35` |

Para correr uno solo: *Actions → build → Run workflow* y elegir `engine`, `emulator` o `build`. Con `emulator` se puede elegir
también la versión de Android, por ejemplo `["35"]`.

LR Camera y LR Launcher se publican en su versión **release** (optimizada con R8), firmadas con la misma clave de siempre.
La cámara necesita el NDK 30 y CMake 3.22 (el CI los instala solo); ncnn se descarga ya compilado desde su proyecto oficial,
en una versión fijada por su huella SHA-256.

## 3. Firma

LR System y LR Launcher usan una sola clave desde el 24-dic-2026. Ningún proceso de esta rama genera claves. Todo está en
[CI.md](CI.md), «Firma».

## 4. Compilar en tu PC (opcional)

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

## 5. Instalar por ADB (opcional)

```bash
adb install -r apps/launcher/build/outputs/apk/debug/launcher-debug.apk
adb install -r apps/center/build/outputs/apk/debug/center-debug.apk
adb install -r apps/cameraprobe/build/outputs/apk/debug/cameraprobe-debug.apk
```

**LR Launcher en HyperOS:** abrilo desde su ícono para probarlo sin hacerlo el inicio
predeterminado. Si lo elegís como inicio, HyperOS desactiva los gestos de navegación
con launchers de terceros y vuelve a 3 botones. Para volver, elegí de nuevo el launcher
del sistema en los ajustes de apps predeterminadas (o desinstalá LR Launcher).

## 6. Medir (antes de afirmar que algo es fluido)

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

## 7. Camera Probe → reporte

Abrí *LR Camera Probe → Analizar → Compartir* y mandame el JSON. Correlo dos veces:
ahora en HyperOS y después en LineageOS 24.0. La diferencia entre ambos es la
información que decide la arquitectura de LR Camera.
