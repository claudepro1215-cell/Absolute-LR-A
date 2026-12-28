# ABSOLUTE LR Mobile — apps y base del sistema

Código de las primeras piezas de ABSOLUTE LR para el Xiaomi 12T Pro (`diting`).
Todo corre como apps normales: **no hace falta root ni flashear nada** para probarlas.

**Instalar:** Releases → "Último build" (ver [`docs/BUILD.md`](docs/BUILD.md)).

| Módulo | Qué es | Estado |
|---|---|---|
| `apps/camera` | **LR Camera**: motor RAW propio (LR Fusion 2), Live Photos, video hasta lo que dé la cámara, galería y diagnóstico | 1.1, falta validar en el teléfono ([auditoría](docs/CAMERA-AUDIT.md)) |
| `apps/launcher` | LR Launcher: inicio, cajón, widgets, personalización, accesos a Center y Gaming | 1.2 |
| `apps/gaming` | **LR Gaming**: cuatro modos, Memory Exceptions, Vivid, perfiles por juego, monitor, comparativa, HUD y panel, con **LR AI** (motor térmico adaptativo) o todo a mano | 3.0, falta validar en el teléfono ([documento](docs/GAMING.md)) |
| `apps/center` | LR Center: estado general, tendencias, térmico, batería, memoria | 0.2 |
| `apps/cameraprobe` | LR Camera Probe: inventario de lo que publican las cámaras | 0.2; reemplazado por el explorador de LR Camera |
| `core/designsystem` | LR Design System: tokens, tipografía, movimiento, componentes Compose | en uso |
| `core/media` | JVM puro: Motion Photo, EXIF, historial dentro del JPEG | en uso, probado |
| `core/sysinfo` | Métricas del sistema con su procedencia (medido / estimado / no disponible) | en uso |
| `tools/fusion-lab` | Laboratorio del motor de fotos: simulador, pruebas, entrenamiento de LRNet | en cada CI |
| `tools/emulator` | Usa la cámara real en un emulador, como una persona | a pedido |

- Cómo compilar e instalar: [`docs/BUILD.md`](docs/BUILD.md)
- Arquitectura y decisiones: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Sistema de diseño: [`docs/DESIGN.md`](docs/DESIGN.md)
- Investigación técnica y fuentes: [`docs/RESEARCH.md`](docs/RESEARCH.md)
- LR Camera, arquitectura y decisiones: [`docs/CAMERA.md`](docs/CAMERA.md)
- LR Camera, calidad: causas y mediciones: [`docs/CAMERA-QUALITY.md`](docs/CAMERA-QUALITY.md)
- LR Gaming, arquitectura, qué es real y qué necesita: [`docs/GAMING.md`](docs/GAMING.md)
- LR AI, cómo piensa y qué se comprobó: [`docs/LR-AI.md`](docs/LR-AI.md). Auditoría externa: [`docs/void/`](docs/void/README.md)
- Problemas, límites y próximos pasos: [`docs/ISSUES.md`](docs/ISSUES.md)

Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 33, JDK 17, NDK 30, CMake 3.22
(mismas versiones base que FrameGen Lab).
