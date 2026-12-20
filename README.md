# ABSOLUTE LR Mobile — apps y base del sistema

Código de las primeras piezas de ABSOLUTE LR para el Xiaomi 12T Pro (`diting`).
Todo corre como apps normales: **no hace falta root ni flashear nada** para probarlas.

**Instalar:** Releases → "Último build" (ver [`docs/BUILD.md`](docs/BUILD.md)).

| Módulo | Qué es | Estado |
|---|---|---|
| `core/designsystem` | LR Design System: tokens, tipografía, motion, componentes Compose | v0.1 |
| `core/sysinfo` | Lectura de métricas del sistema con su procedencia (medido / estimado / no disponible) | v0.1 |
| `core/media` | JVM puro: formato Motion Photo y veredicto de 200 MP | v0.1, probado |
| `apps/launcher` | LR Launcher: inicio con dock y carpetas, cajón A–Z con índice, búsqueda, íconos LR, personalización | v0.2 |
| `apps/center` | LR Center: estado general, indicadores, tendencias, térmico, batería, CPU/GPU, memoria, pantalla | v0.2 |
| `apps/cameraprobe` | LR Camera Probe: cámaras, modos de resolución, claves de vendor y códecs | v0.2, herramienta |

- Cómo compilar e instalar: [`docs/BUILD.md`](docs/BUILD.md)
- Arquitectura y decisiones: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Sistema de diseño: [`docs/DESIGN.md`](docs/DESIGN.md)
- Investigación técnica y fuentes: [`docs/RESEARCH.md`](docs/RESEARCH.md)
- LR Camera (matriz de compatibilidad y arquitectura): [`docs/CAMERA.md`](docs/CAMERA.md)
- Problemas, límites y próximos pasos: [`docs/ISSUES.md`](docs/ISSUES.md)

Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 33, JDK 17
(mismas versiones base que FrameGen Lab).
