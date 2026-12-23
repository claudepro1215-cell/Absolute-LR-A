# Expediente técnico de LR Gaming 2.0

Lo que la app dice de sí misma, para que una auditoría pueda contradecirla.

## Identidad

- Paquete `dev.absolutelr.gaming`, minSdk 33, targetSdk 35. Kotlin, Compose (foundation) y OpenGL ES 3. Sin código nativo propio.
- Sin permiso de Internet: no puede mandar nada afuera.
- Certificado (SHA-256): `b2c0172963a6de0d9fcfac12447b8c2d0a9afe6aa9c99bc5d30a092bc287d34a`, el mismo de las otras apps de LR.

## Procesos

| Proceso | Usuario | Cuándo existe |
|---|---|---|
| `dev.absolutelr.gaming` | el de la app | con la app abierta o una sesión en curso |
| `dev.absolutelr.gaming:link` | 2000 (ADB) o 0 (root) | solo mientras la app a la vista o una sesión lo necesitan; lo inicia Shizuku |

## Componentes

| Componente | Exportado | Para qué |
|---|---|---|
| `MainActivity` | sí | La app. Acepta `dev.absolutelr.gaming.START` con el paquete de un juego |
| `session.SessionService` | no | Primer plano (`specialUse`): mide, dibuja el HUD, corre LR AI |
| `capture.CaptureActivity`, `capture.CaptureService` | no | Captura y grabación, con el permiso que pide Android cada vez |
| `entry.GamingTile` | sí, protegido por el sistema | Botón de ajustes rápidos |
| `entry.HoleWidget` | no | Widget |
| `rikka.shizuku.ShizukuProvider` | sí, protegido por `INTERACT_ACROSS_USERS_FULL` | Entrega de la conexión de Shizuku |

## Permisos

`SYSTEM_ALERT_WINDOW` (HUD, panel, brillo, orientación, frecuencia de pantalla) · `PACKAGE_USAGE_STATS` (qué app está al frente) ·
`ACCESS_NOTIFICATION_POLICY` (No molestar) · `POST_NOTIFICATIONS` · `FOREGROUND_SERVICE`, `_SPECIAL_USE`, `_MEDIA_PROJECTION` ·
`RECORD_AUDIO` (sonido del juego en las grabaciones; el micrófono no se usa).

## Lo único que corre con permisos de ADB (`link/LinkService.kt`)

- Volcados: `SurfaceFlinger`, `thermalservice`.
- Archivos: `/sys/…` y `/proc/stat`, solo lectura; estadísticas de los hilos de un proceso; zonas térmicas.
- Programas: `settings`, `cmd`, `am`, `input`, `pidof`, `dumpsys`, `getprop`. Cualquier otro se rechaza de ese lado.

| Orden | Cuándo | Cómo se deshace |
|---|---|---|
| `cmd game set --downscale X --fps N PKG` y `cmd game mode M PKG` | Perfil o LR AI | Se quitan los límites y se restaura el modo anterior, comprobado |
| `settings put system peak_refresh_rate` / `min_refresh_rate` (y las de Xiaomi si existen) | Perfil que fija la pantalla | Valor anterior |
| `settings put global low_power 1` | Perfil de ahorro | Valor anterior |
| `cmd power set-fixed-performance-mode-enabled` | Perfil con «rendimiento fijo» | `false` |
| `settings put secure accessibility_display_daltonizer…` | Filtro de color del panel | Valor anterior |
| `am kill-all` | Perfil o botón «Cerrar apps» | No aplica |
| `input keyevent 120` | Captura desde el panel | No aplica |

Cada valor anterior se escribe en `shared_prefs/lr-restore.xml` **antes** del cambio.

## Cada cuánto, durante un juego

| Qué | Frecuencia |
|---|---|
| `SurfaceFlinger --latency <capa>` | 2 por segundo (Android guarda 128 cuadros) |
| `thermalservice`, `/proc/stat`, batería, memoria, frecuencias, GPU | 1 por segundo |
| Hilos del juego | cada 3 s |
| Margen térmico de Android | cada 5 s, alternando ahora y dentro de 60 s |
| Decisiones de LR AI | cada 5 s |
| Comprobar que nadie más cambió el límite | cada 60 s, solo con un límite de LR AI puesto |
| Volcado completo de `SurfaceFlinger` | 3 por sesión |

## Datos

`files/sessions/*.lrs` (binario, una fila por segundo), `files/ai/*.json` (lo aprendido), preferencias. Todo dentro de la app. El
informe se escribe en Descargas solo cuando la persona lo pide.

## Lo que no hace

Frecuencias, gobernadores, voltajes, límites térmicos, `override-status`, `inject-temperature`, `service call`, generación de cuadros,
lectura del contenido de otras apps.
