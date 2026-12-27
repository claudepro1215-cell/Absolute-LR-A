# Arquitectura de los componentes iniciales

## Módulos y dependencias

```
apps/launcher ──► core/designsystem
apps/center ────► core/designsystem, core/sysinfo
apps/optimizer ─► core/designsystem, core/adaptive, core/engine, core/link, core/sysinfo (OPTIMIZER.md)
apps/camera ────► core/designsystem, core/media, ncnn (nativo)
apps/cameraprobe ► core/designsystem, core/media
core/sysinfo ───► (nada: Android SDK puro)
core/media ─────► (nada: Kotlin/JVM puro, sin Android)
```

- **Apps separadas, no una app gigante.** Cada una se instala, falla y se actualiza
  sola. En la fase ROM pasan a `priv-app` sin cambiar código.
- **`core/sysinfo` no tiene UI** para que LR Center, LR Gaming y un futuro servicio de
  sistema lean lo mismo. Todo valor sale como `Reading<T>` con `Quality`
  (`MEASURED`, `ESTIMATED`, `UNAVAILABLE`) y un motivo; la UI no puede mostrar un número
  sin su procedencia.
- **Dependencias:** solo AndroidX core/activity/lifecycle, Compose foundation/ui y
  coroutines. Nada de Material, Hilt, Room ni librerías de imágenes: no aportan lo
  suficiente para su costo en tamaño y arranque en esta etapa.

## LR Launcher v0.1

| Pieza | Decisión |
|---|---|
| Lista de apps | `LauncherApps` (API oficial de launchers): perfiles de trabajo incluidos, sin `QUERY_ALL_PACKAGES`, cambios por callback, sin sondeo |
| Íconos | Decodificados en hilo IO, `prepareToDraw()` para subirlos a GPU antes de mostrarlos, caché LRU de 24 MB |
| Búsqueda | Claves normalizadas una vez (sin acentos, minúsculas). Ranking: exacta > prefijo > inicio de palabra > iniciales > contiene > subsecuencia. Probado en JVM |
| Cajón | `DrawerController`: posición 0–1 que sigue al dedo. Solo se lee en `graphicsLayer`, así que arrastrar no recompone ni re-mide nada |
| Scroll ↔ cajón | `NestedScrollConnection`: arrastrar hacia abajo en el tope de la grilla cierra el cajón |
| Abrir apps | `ActivityOptions.makeClipRevealAnimation` desde el ícono; la animación la hace el window manager |
| Persistencia | `SharedPreferences` (lista ordenada de claves). Sin base de datos |
| Fondo | Ventana transparente con `windowShowWallpaper`: el compositor dibuja el fondo, el launcher no |

**Límite conocido:** un launcher que no es el del sistema no controla Recientes ni la
animación de "volver al inicio". En la fase ROM, LR Launcher tiene que convertirse en
el proveedor de Recientes. El camino realista es portar la UI LR sobre
Launcher3/Quickstep de LineageOS, reutilizando `AppSearch`, `AppRepository`, el Design
System y el `DrawerController`. Ver `RESEARCH.md §4`.

## LR Center v0.1

- Muestrea cada 2 s **solo mientras está en pantalla** (`WhileSubscribed`): cuando no se
  ve, no consume nada.
- Historial de 5 min en memoria (corriente, temperatura de batería, margen térmico,
  frecuencia del núcleo principal). Persistirlo queda para cuando haya un servicio que
  justifique el costo.
- Lo que no se puede leer sin root se muestra como "No disponible" con el motivo:
  uso de CPU (`/proc/stat` restringido), GPU (`kgsl`), y probablemente zonas térmicas
  (depende de SELinux en cada build).

## LR Control: decisión

> Reemplazada el 23-dic-2026: ver [`SYSTEM.md`](SYSTEM.md).

Se descarta una app flotante que imite el panel de notificaciones: duplicaría la
SystemUI, necesitaría permisos de superposición o accesibilidad y nunca se integraría
bien. Plan en dos pasos:

1. **Ahora, sin root:** tiles de Ajustes rápidos propios (`TileService`) para lo que
   aporta LR: perfil de rendimiento y diagnóstico rápido. Conviven con la SystemUI
   existente.
2. **Fase ROM:** LR Control como rediseño de la SystemUI de LineageOS (Ajustes rápidos,
   brillo, volumen, conectividad), con el Design System portado a View/Compose dentro
   de SystemUI.

## LR Gaming: base preparada

`AppEntry.isGame` ya marca las apps con `android:appCategory="game"`, y `core/sysinfo`
da térmico, frecuencias y batería. Lo que falta para el panel de juego (FPS y frame
time de *otra* app) necesita leer SurfaceFlinger, que requiere root o ser app de
sistema. Por eso LR Gaming va después de decidir el helper con root (ver ISSUES).
FrameGen Lab se integra como módulo aparte y opcional; si falla, no arrastra al resto.

## LR Camera

Ver [`CAMERA.md`](CAMERA.md) (arquitectura, decisiones, 50 y 200 MP) y [`CAMERA-QUALITY.md`](CAMERA-QUALITY.md)
(mediciones). `apps/camera` depende de `core/designsystem` y `core/media`.
