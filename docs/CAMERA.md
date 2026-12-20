# LR Camera — investigación, compatibilidad y arquitectura

Estado: arquitectura definida, **implementación bloqueada a propósito** hasta tener el
JSON de Camera Probe v0.2 de tu teléfono en HyperOS. La cámara de Xiaomi no se toca.

## 1. Hardware (fuentes de prensa y fabricante)

| Cámara | Sensor / datos públicos |
|---|---|
| Principal | Samsung ISOCELL HP1, 200 MP, 1/1.22", píxel 0,64 µm, f/1.69, OIS, ~23–24 mm eq. Binning 4×4 → 12,5 MP; 2×2 → 50 MP |
| Ultra gran angular | 8 MP, f/2.2, 120° |
| Macro | 2 MP, f/2.2 |
| Frontal | 20 MP, f/2.24, foco fijo |
| Video (app Xiaomi) | Hasta 8K, 4K60, HDR10+; cámara lenta "hasta 1920 fps" a resolución reducida |

La app de Xiaomi activa 200 MP desde *Más → Ultra HD → 200MP*; primero ofrece 50 MP.
"Zoom en sensor 2×", ProCut (recortes automáticos de la foto de 200 MP), ProFocus
(seguimiento de movimiento y ojos), Mega Nights y Ultra Night Video son funciones
anunciadas por Xiaomi para este modelo.

## 2. Cómo se llega a 200 MP desde una app independiente

Android 12 agregó un camino **público y legítimo** para sensores de ultra alta
resolución en Camera2:

- Capacidad `ULTRA_HIGH_RESOLUTION_SENSOR` y/o la clave de request `SENSOR_PIXEL_MODE`.
- Mapa de tamaños aparte, `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION`.
- Request con `SENSOR_PIXEL_MODE = MAXIMUM_RESOLUTION` → captura sin binning.
- Opcional: `REMOSAIC_REPROCESSING` (RAW completo que el HAL "remosaiquea").

Un cambio posterior del framework permite que un dispositivo **sin** esa capacidad
igual cambie de modo de píxel si publica `SENSOR_PIXEL_MODE` en sus claves de request.

**Riesgo conocido:** en muchos teléfonos con sensores de 50–200 MP, las apps de terceros
solo reciben la imagen agrupada (12,5 MP); la resolución completa queda para la app del
fabricante. Eso es exactamente lo que el Probe va a confirmar o descartar en tu unidad.

Camera Probe v0.2 calcula un **veredicto** por cámara (`core/media/UltraResolution`):

| Veredicto | Significa | Plan LR Camera |
|---|---|---|
| `DEFAULT_MAP_FULL_RES` | 200 MP ya en el modo normal | Captura directa |
| `PIXEL_MODE_PROCESSED` | JPEG/YUV 200 MP con modo de píxel máximo | **Camino ideal**: ZSL binned para preview, request de 200 MP al disparar |
| `REMOSAIC_REPROCESS` | RAW completo + remosaic del HAL | Captura RAW → reproceso → JPEG |
| `PIXEL_MODE_RAW_ONLY` | Solo RAW a 200 MP | Revelado propio en GPU/NEON (demosaico, ruido, color). Pesado, posible |
| `BINNED_ONLY` | Solo 12,5 MP para apps | Ver §4: claves de vendor; si no, la paridad 200 MP exige integración de sistema |

## 3. Matriz: app de Xiaomi vs LR Camera independiente (HyperOS, sin root)

Leyenda: ✔ posible con API pública · ◐ depende del Probe · ✘ no alcanzable sin
integración de sistema · ★ LR lo implementa por su cuenta.

| Función Xiaomi | Qué necesita | LR en HyperOS sin root | Notas |
|---|---|---|---|
| Foto 12,5 MP | Camera2 estándar | ✔ | |
| 50 MP | Modo 2×2 expuesto o recorte de 200 MP | ◐ | Si hay 200 MP, 50 MP = reducción propia |
| **200 MP** | Modo de píxel máximo o vendor tags | ◐ | Veredicto del Probe |
| Zoom en sensor 2× | Recorte central de lectura completa | ◐ | Ligado a 200 MP |
| Ultra gran angular | Que la cámara sea visible a apps | ◐ | Lista `vendor.camera.aux.packagelist` o cámara lógica con zoom < 1× |
| Macro 2 MP | Igual que UW | ◐ | |
| Frontal 20 MP | Camera2 | ✔ (resolución ◐) | |
| RAW (DNG) | Capacidad `RAW` | ◐ → ✔ si está | `DngCreator` |
| Manual (ISO, obturador, foco, WB) | `MANUAL_SENSOR` | ◐ → ✔ si está | |
| HDR foto | Extensión HDR del OEM o multi-cuadro propio | ◐ / ★ | Si no hay extensión: ráfaga + alineado + fusión propios |
| Noche (Mega Nights) | Extensión NIGHT o pipeline propio | ◐ / ★ | Calidad igual a Xiaomi **no garantizada** |
| Retrato / bokeh | Extensión BOKEH o segmentación propia | ◐ / ★ | Sin cámara de profundidad |
| ProFocus (seguimiento) | Detección de caras + regiones AF | ★ parcial | Seguimiento de ojos: algoritmo propio |
| ProCut | Recortes sobre 200 MP | ★ | En LR Gallery, si hay 200 MP |
| Motion Photo | Buffer circular de video + formato 1.0 | ★ | `core/media/MotionPhoto` ya hecho y probado |
| Video 4K60 | Tamaños + códec | ◐ | Probe v0.2 revisa códecs |
| Video 8K | Tamaño 7680×4320 en mapa + encoder | ◐ | |
| HDR10+ video | Perfil 10-bit HDR10+ en cámara y HEVC | ◐ | Probe v0.2 revisa ambos |
| Estabilización | `VIDEO_STABILIZATION` ON/PREVIEW + OIS | ◐ | |
| Cámara lenta 960/1920 fps | Sesión de alta velocidad | ◐ (hasta lo que publique el HAL) | 1920 fps de Xiaomi probablemente interpolado: ✘ igual |
| Ultra Night Video | Algoritmo propietario | ✘ / ★ muy a largo plazo | |
| Escena IA, belleza, marcas de agua | Algoritmos propios | ★ | Opcionales |
| Documentos, panorama | Algoritmos propios | ★ | |

## 4. Alternativas legítimas más allá de Camera2 básico

1. **Claves de vendor por API pública.** Desde Android 10, `CaptureRequest.Key(nombre, tipo)`
   y `CameraCharacteristics.Key(nombre, tipo)` son constructores públicos: una app puede
   leer y fijar claves propias del fabricante si el HAL las publica en sus claves de
   request. El Probe v0.2 lista todas (`vendorRequestKeys` en el JSON). Si Xiaomi expone
   ahí el modo de 200 MP o su HDR, es la vía para la paridad sin root.
2. **Extensiones Camera2/CameraX del OEM** (Night, HDR, Bokeh, Auto, Face Retouch): las
   implementa el fabricante en una librería que cualquier app puede usar. Solo cubren
   preview y foto, no video. El Probe ya consulta cuáles existen.
3. **Camera NDK** (`ACameraManager`): mismas capacidades que Camera2, menos overhead
   para el pipeline de procesamiento en C++.
4. **Delegar en la app de Xiaomi** (`ACTION_IMAGE_CAPTURE`): devuelve una foto, pero sin
   control de resolución ni modo. Solo como último recurso para una función puntual.
5. **Con root (futuro, con tu autorización):** agregar LR Camera a la lista de cámaras
   auxiliares. Cambia una propiedad de sistema: queda fuera de esta fase.
6. **Fase ROM:** LR Camera como app de sistema accede a cámaras marcadas `SYSTEM_CAMERA`;
   y existen ports de la app de Xiaomi para ROMs AOSP en otros modelos (para diting,
   sin verificar).

## 5. Arquitectura

```
apps/camera (UI Compose, LR Design System)
   │
camera-engine (Android lib)
   ├─ CapabilityModel   ← mismo código que el Probe; decide modos disponibles
   ├─ SessionController  Camera2: preview + ZSL + captura; un hilo de cámara dedicado
   ├─ Modes              Foto · Ultra Res (200 MP) · RAW · Noche/HDR · Video · Motion Photo
   ├─ Processing         Fusión multi-cuadro y revelado RAW en GPU (Vulkan/GLES compute) o C++ NEON
   ├─ VideoRecorder      MediaCodec + MediaMuxer (10-bit/HDR cuando el Probe lo confirme)
   ├─ MotionBuffer       Encoder de video continuo + buffer circular (~1,5 s antes / después)
   └─ Writer             MediaStore con IS_PENDING, EXIF, Motion Photo (core/media)
core/media (JVM puro, probado)
   ├─ MotionPhoto        escritura y lectura del formato 1.0  ✔ hecho
   └─ UltraResolution    veredicto de 200 MP                    ✔ hecho
```

Reglas de diseño:

- **La foto normal no se degrada nunca** por Motion Photo, 200 MP o HDR: cada modo es
  opcional y medido (latencia de obturador, memoria, temperatura).
- **200 MP es un modo explícito**, como en Xiaomi: ocupa ~40–60 MB por JPEG y varios
  cientos de MB de memoria al procesar. Se bloquea con estado térmico ≥ severo.
- **Sin dependencias pesadas** hasta que un modo las justifique (p. ej. segmentación
  para retrato).

## 6. Qué decide el JSON del Probe

1. Veredicto de resolución completa de la cámara principal → camino de 200 MP.
2. Cámaras visibles (públicas, físicas, ocultas que responden) → UW/macro sí o no.
3. Extensiones disponibles → HDR/Noche del OEM o propios.
4. `vendorRequestKeys` → si hay claves de Xiaomi útiles (modo de resolución, HDR, IA).
5. RAW / MANUAL_SENSOR / 10-bit / tamaños de video / códecs → alcance de RAW, manual y video.

Con eso arranca `apps/camera` v0.1: preview, foto, cambio de cámara, RAW si existe, y
el modo de máxima resolución por el camino que indique el veredicto.

## Fuentes consultadas

- [Xiaomi 12T Pro review (GSMArena)](https://m.gsmarena.com/xiaomi_12t_pro-review-2484.php)
- [Xiaomi 12T Pro: cámaras y video (Yahoo/Engadget)](https://news.yahoo.com/xiaomi-12t-pro-200mp-camera-pricing-availability-130236719.html)
- [Xiaomi 12T Pro review (Amateur Photographer)](https://amateurphotographer.com/review/xiaomi-12t-pro-review-200mp-too-far/)
- [Xiaomi: Master AI Photography (12T series)](https://www.mi.com/sg/product/xiaomi-12t-series-master-ai-photography/)
- [Camera2 API diff 31: ULTRA_HIGH_RESOLUTION_SENSOR, SENSOR_PIXEL_MODE](https://developer.android.com/sdk/api_diff/31/changes/android.hardware.camera2.CameraMetadata)
- [cameraserver: soporte "Reduced Quad Bayer" sin la capacidad UHR](https://gerrit.omnirom.org/plugins/gitiles/android_frameworks_av/+/dbd1efb0b2f17408f2cad75327acd8cc45684fcb%5E%21)
- [CaptureRequest.Key: constructor público (API 29)](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest.Key.html)
- [Camera extensions (Android Developers)](https://developer.android.com/media/camera/camera-extensions)
- [Camera extensions: librería del OEM (AOSP)](https://source.android.com/docs/core/camera/camerax-vendor-extensions)
- [Motion Photo format 1.0](https://developer.android.com/media/platform/motion-photo-format)
- [Open Camera: apps de terceros y binning en sensores de 200 MP](https://www.sourceforge.net/p/opencamera/discussion/features/thread/3b800f7556/?page=1)
- [/e/OS: Xiaomi 12 limitado a 12,5 MP en apps de terceros](https://community.e.foundation/t/low-resolution-in-camera-app/76510)
