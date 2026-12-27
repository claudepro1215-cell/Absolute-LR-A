# ABSOLUTE LR Mobile — apps y base del sistema

Código de las primeras piezas de ABSOLUTE LR para el Xiaomi 12T Pro (`diting`).
Todo corre como apps normales: **no hace falta root ni flashear nada** para probarlas.

**Instalar:** Releases → "Último build" (ver [`docs/BUILD.md`](docs/BUILD.md)).

| Módulo | Qué es | Estado |
|---|---|---|
| `apps/camera` | **LR Camera**: motor RAW propio (LR Fusion 2), Live Photos, video hasta lo que dé la cámara, galería y diagnóstico | 1.1, falta validar en el teléfono ([auditoría](docs/CAMERA-AUDIT.md)) |
| `apps/launcher` | LR Launcher: inicio y caja de apps, agujero negro vivo, abre LR Gaming y LR Center ([detalle](docs/LAUNCHER.md)) | 2.0, falta validar en el teléfono |
| `apps/system` | LR System: panel de ajustes rápidos propio sobre HyperOS, sin root, e informe del teléfono ([detalle](docs/SYSTEM.md)) | 0.2: movimiento nuevo, agujero vivo, modos nativos de Xiaomi; falta medir en el teléfono |
| `apps/optimizer` | **LR Optimizer**: monitoreo, RAM, procesos, perfiles, motor adaptativo, diagnóstico y ajustes, sin root y con Shizuku opcional. Es lo que eran LR Settings y LR Center ([detalle](docs/OPTIMIZER.md)) | 1.0.0, probada en Android 15 (emulador); falta validar en el teléfono |
| `apps/center` | LR Center: estado general, tendencias, térmico, batería, memoria | 0.2; reemplazada por LR Optimizer, que tiene todo lo que hacía |
| `apps/cameraprobe` | LR Camera Probe: inventario de lo que publican las cámaras | 0.2; reemplazado por el explorador de LR Camera |
| `core/designsystem` | LR Design System: tokens, tipografía, movimiento, componentes Compose | en uso |
| `core/hole` | El agujero negro en tiempo real, con niveles de consumo | en uso en el Launcher |
| `core/adaptive` | JVM puro: lo que LR Optimizer entiende y decide (memoria, procesos, perfiles, motor, diagnóstico) | en uso, probado |
| `core/engine`, `core/settingsdata`, `core/capabilities` | El motor de ajustes: leer, cambiar, comprobar, anotar y deshacer | en uso, probado |
| `core/link` | El puente con Shizuku: una lista cerrada de órdenes | en uso, probado |
| `core/media` | JVM puro: Motion Photo, EXIF, historial dentro del JPEG | en uso, probado |
| `core/sysinfo` | Métricas del sistema con su procedencia (medido / estimado / no disponible) | en uso |
| `tools/fusion-lab` | Laboratorio del motor de fotos: simulador, pruebas, entrenamiento de LRNet | en cada CI |
| `tools/emulator` | Usa la cámara real en un emulador, como una persona | a pedido |

- Cómo compilar e instalar: [`docs/BUILD.md`](docs/BUILD.md)
- Arquitectura y decisiones: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Sistema de diseño: [`docs/DESIGN.md`](docs/DESIGN.md)
- Investigación técnica y fuentes: [`docs/RESEARCH.md`](docs/RESEARCH.md)
- LR Optimizer: [`docs/OPTIMIZER.md`](docs/OPTIMIZER.md)
- LR Camera, arquitectura y decisiones: [`docs/CAMERA.md`](docs/CAMERA.md)
- LR Camera, calidad: causas y mediciones: [`docs/CAMERA-QUALITY.md`](docs/CAMERA-QUALITY.md)
- Problemas, límites y próximos pasos: [`docs/ISSUES.md`](docs/ISSUES.md)

Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 33, JDK 17, NDK 30, CMake 3.22
(mismas versiones base que FrameGen Lab).
