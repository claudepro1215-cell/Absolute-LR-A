# LR Camera 1.1 — arquitectura y decisiones

> **Escrito para la 1.x.** En la rama Photon cambiaron los modos, el ruido, el color y la exposición, y ya no hay red neuronal: manda [`PHOTON.md`](PHOTON.md). Lo que sigue vale para lo que ese documento no menciona.

Este documento explica cómo está hecha la cámara y por qué. Las mediciones están en
[CAMERA-QUALITY.md](CAMERA-QUALITY.md).

## 1. El recorrido de una foto

```
 sensor ──► ISP ──► visor (SurfaceView, sin copias)
   │          └───► codificador H.264 (solo en LIVE, sin copias)
   └─ RAW ──► anillo con los últimos 6 cuadros
                      │
      toque ──────────┤  elige los cuadros más cercanos al toque
                      │  y pide los que falten (exposiciones cortas, noche…)
                      ▼
              ráfaga en memoria nativa ──► copia de resguardo en disco
                      │                      (se borra al terminar)
      cámara libre ◄──┘
                      ▼
        cola de revelado (LR Fusion 2, en segundo plano)
   alinear → fusionar en Bayer → tono por zonas → detalle o LRNet → color → JPEG P3 + Ultra HDR
                      ▼
        DCIM/LR Camera  +  historial  +  «antes» de un solo cuadro
```

La foto se revela desde los RAW del sensor y no desde el JPEG del sistema, porque ese JPEG ya llega con
una reducción de ruido fuerte y sin fusión de cuadros cuando lo pide una app que no es la de Xiaomi.

## 2. Módulos

| Carpeta (`apps/camera/…/camera/`) | Responsabilidad | No sabe nada de |
|---|---|---|
| `capture/` | Sesión Camera2, anillo RAW, exposición, foco, disparo (`CameraEngine`, `ShotPlanner`, `RawRing`, `Lens`, `Learned`) | revelado, interfaz |
| `preview/` | Visor, mediciones sobre lo que se ve y seguimiento de lo que se tocó (`ViewfinderView`, `PreviewMeter`, `SubjectTracker`) | captura |
| `live/` | Movimiento de las Live Photos (`LiveEncoder`, `SampleRing`) | revelado |
| `process/` | Cola, copia de resguardo y puente con el motor nativo (`DevelopQueue`, `FusionNative`) | cámara |
| `ai/` | LRNet: medir CPU/GPU, cargar y liberar (`NeuralEngine`) | cámara, interfaz |
| `video/` | Grabación propia (`VideoEngine`, `VideoModes`); CameraX para Retrato y de reserva | fotos |
| `store/` | Ajustes, archivos e historial | todo lo demás |
| `diag/` | Explorador del sensor, autenticidad de la resolución, banco de pruebas | interfaz |
| `gallery/`, `compare/`, `ui/` | Pantallas | Camera2 |
| `CameraController` | Une la pantalla con la cámara | procesamiento |

`cpp/fusion/` es el motor en C++17 sin dependencias de Android: se compila y se prueba en cualquier PC.
`cpp/neural/` es la red sobre ncnn. `core/media` tiene, en Kotlin puro, Motion Photo, EXIF e historial.

## 3. Decisiones importantes

**Una sola sesión para todas las fotos.** Foto, Noche, HDR, Detalle, Live, 50 MP y Pro comparten sesión y flujos:
cambiar de modo no reinicia la cámara, solo cambia qué se pide y cómo se revela. Si el teléfono no acepta la
combinación completa, se baja por una escalera (Visor+RAW10+Live → Visor+RAW16+Live → Visor+RAW16 → JPEG del
sistema). También se comprueba que los RAW lleguen de verdad: algunos sistemas aceptan una combinación y después no
la entregan.

**Un mal momento no baja la calidad para siempre.** Una combinación que el sistema rechaza no se vuelve a probar; una
que solo falló se evita dos minutos y se abandona recién después de fallar en tres ocasiones distintas (`Learned`).
Una actualización del sistema o de la app empieza de cero. Lo mismo vale para el visor a 60 cuadros.

**Camera2 directo en lugar de CameraX.** Hacen falta el anillo de RAW, exposiciones por cuadro y la superficie
persistente del codificador, que CameraX no ofrece juntas. CameraX queda solo donde aporta: el Retrato de Xiaomi
(una extensión del sistema) y como reserva si la grabación propia no pudiera abrir.

**El disparo usa cuadros que ya existen.** El anillo guarda los últimos seis RAW. Al tocar se eligen por marca de
tiempo los más cercanos al toque (descontando lo que tardó Android en avisar) y se descartan los que tenían la
lente en movimiento. La animación nunca participa del disparo.

**El visor es un `SurfaceView`.** La cámara escribe en los búferes que muestra la pantalla: no hay GPU, ni copias,
ni un cuadro extra de demora. Los controles se dibujan encima.

**El foco sigue a lo que tocaste.** Diez veces por segundo se compara una copia chica del visor (120×160): primero cómo
se movió toda la imagen, que es el movimiento del teléfono, y después dónde está el parche más parecido al tocado. Tocar
y reencuadrar no pierde el foco, y un sujeto que se mueve lo lleva consigo. Si el sujeto se pierde, se suelta y vuelve el
foco automático. Probado con recorridos simulados sobre 16 fotos reales: en 328 toques siguió bien 295, soltó 19 y se
equivocó 14 (láminas abstractas y luces repetidas); con sujetos que se mueven solos, 88 casos: siguió 68, soltó 20 y no
se equivocó en ninguno.

**La foto iguala el brillo del visor.** Al tocar se mide lo que se está viendo y el motor ajusta la exposición
hasta que el resultado final, con el perfil de color incluido, tenga ese mismo brillo. No hay un aumento fijo:
corregir la causa evita quemar las escenas claras.

**El revelado corre en CPU.** Se midió qué parte pesa: el 85 % es fusión y detalle por bloques, con mucha lógica
por píxel que NEON resuelve sin copias. Una versión en GPU agregaría copias entre memorias y una segunda
implementación para validar. La GPU se usa donde sí conviene medir: la red neuronal.

**La IA solo entra si gana.** LRNet (498 mil pesos) limpia la luz de la foto ya fusionada; el color sale siempre
de la etapa clásica. En la simulación gana de noche y pierde de día, así que en automático solo trabaja con poca
luz. No tiene parte generativa. CPU y GPU se cronometran en el teléfono con el mismo bloque: la GPU se usa
únicamente si da el mismo resultado y es más rápida, y si su controlador se cuelga queda descartada.

**Los datos de la cámara se comprueban.** El ruido, la exposición y el negro que declara el sistema se miden en la propia
ráfaga antes de usarlos, y si no coinciden vale lo medido. El historial de cada foto guarda la diferencia.

**Ninguna foto depende de que la app siga viva.** La ráfaga se copia a disco antes de revelar. Si Android cierra
la app, se termina en el próximo inicio, una sola vez, y recién cuando el visor ya está andando. Si el revelado falla, el
RAW queda y se puede reintentar.

**El calor no baja la calidad.** Con el teléfono caliente se usan menos núcleos y se deja de guardar RAW recientes:
las fotos tardan más y salen iguales. Un video en curso se cierra bien antes del corte del sistema.

**Lo que se muestra es lo que pasa.** La resolución, los cuadros por segundo y el progreso son los medidos. Un modo
que no se comprobó en el teléfono lo dice.

## 4. 50 y 200 MP

El ISOCELL HP1 agrupa 16 fotodiodos por píxel en su modo normal (12,5 MP) y necesita *remosaico* para dar 50 o
200 MP. Que una app lo consiga depende de lo que el sistema le ofrezca.

**Lo investigado**

- *API pública de Android 12+*: `ULTRA_HIGH_RESOLUTION_SENSOR`, `SENSOR_PIXEL_MODE` y el mapa de tamaños de máxima
  resolución.
- *Parámetros del fabricante*: el APK de Xiaomi Camera menciona `com.xiaomi.qcfa.supported`,
  `com.xiaomi.qcfa.customSizes`, `com.xiaomi.qcfa.expectSize`, `xiaomi.remosaic.enabled` y tipos de sesión propios.
  Los tamaños y las etiquetas que el sistema publica se pueden leer y probar con la API pública.
- *Cámaras ocultas*: identificadores que existen y no se listan.

**Lo que hace la app.** *Diagnóstico → Explorar sensor* recorre todo eso en el teléfono, intenta una captura real con
cada combinación prometedora y analiza el archivo. Primero mira cuánto mide de verdad lo que llegó, porque una cámara puede
aceptar un pedido de 200 MP y entregar su tamaño normal. Y no alcanza con que mida 200 MP: se mira el
espectro de la imagen y se compara con lo que daría una ampliación de 12,5 o 50 MP. Solo si aparece detalle que una
ampliación no puede tener, el modo queda habilitado, y solo para esa versión del sistema.

**Mientras tanto.** «50 MP» combina 14 cuadros con el movimiento natural de la mano (superresolución multicuadro ×2).
Cada punto sale de información captada, pero no es una captura nativa: lo dicen la pantalla, el EXIF y el historial.
«200 MP» no dispara hasta que el explorador lo demuestre.

**Lo que falta saber.** Si HyperOS entrega esos modos a una app común en tu 12T Pro. Lo decide el informe del
explorador. Si no los entrega, el camino que queda es LR Camera como app de sistema dentro de la ROM propia, que
necesita tu autorización y no se toca en esta etapa.

No se decompiló el APK de Xiaomi ni se copió código, bibliotecas o modelos suyos.

## 5. Live Photos

Igual que la versión que WhatsApp ya reconocía: JPEG + MP4 al final, metadatos Motion Photo 1.0 y MicroVideo, nombre
terminado en `MP.jpg`, H.264. Lo que cambió es de dónde salen los cuadros: la cámara escribe directo en el codificador
y los últimos segundos quedan comprimidos en memoria. La foto se revela con el motor completo. No lleva Ultra HDR,
porque el segundo mapa dentro del archivo podría alterar esa compatibilidad. Las pruebas automáticas fijan el formato.

## 6. Video

`VideoEngine` graba con Camera2 y el codificador del teléfono (el diagnóstico dice cuál es y si Android lo declara por
hardware) a través de una superficie que vive tanto como la sesión: empezar y terminar no reconstruye nada y la
exposición no salta. `VideoModes` ofrece un tamaño solo si la cámara
publica ese flujo a esa velocidad **y** un codificador lo admite, así que 8K aparece únicamente si el sistema se lo da a
la app. HEVC por defecto, HLG de 10 bits si la cámara lo publica, AAC estéreo a 48 kHz. Si pide 60 cuadros y llegan
menos, la pantalla muestra los que llegan. *Medir todo* abre cada tamaño y velocidad y anota los cuadros que la cámara
entrega de verdad.

## 7. Memoria

- RAW10 cuando no pierde nada (20 % menos de memoria y de tráfico que RAW16).
- El revelado va por bloques de 256 píxeles y escribe el JPEG por franjas: la imagen completa nunca existe en memoria.
- La galería lee de los archivos grandes solo la parte visible: 12 o 200 MP cuestan lo mismo.
- La cola tiene un tope según la memoria libre. Si no entra otra foto, lo avisa en lugar de arriesgar un cierre.
- Quedarse sin memoria en el motor es un error recuperable, no un cierre.

## 8. Pruebas

| Dónde | Qué | Cuándo |
|---|---|---|
| `tools/fusion-lab/run.sh` | 78 pruebas del motor con escenas de verdad conocida; también con ASan+UBSan y TSan | en cada CI |
| `testDebugUnitTest` | Planificación de la captura, anillo, Live, EXIF, historial, autenticidad, ajustes | en cada CI |
| `tools/emulator/` | La app real en un emulador con cámara sintética: todos los modos, galería, ajustes, diagnóstico, cierre en medio de un revelado, interrupciones y toques al azar | a pedido, antes de cada versión |
| Paparazzi | Dibujo de cada pantalla para revisión visual | en cada CI |
| *Diagnóstico → Medir todo* | Apertura, cambio de modo, cuadros por segundo del visor y de cada modo de video, enfoque, disparo, revelado, IA, memoria y temperatura. Con la prueba de resistencia, además, 20 fotos seguidas: cuánto tarda la última, cuánto se calienta y cuánta batería gasta | en el teléfono |

*Diagnóstico → Guardar muestras RAW* deja en Descargas, por cada foto, un zip de unos 20 MB con el centro de todos sus
cuadros tal como salieron del sensor, los parámetros y el historial. `tools/fusion-lab/replay.cpp` lo vuelve a revelar en
una PC. Sirve para estudiar con datos reales una foto que salió mal. No incluye la ubicación: la app no la pide.

Las tres primeras no dicen nada sobre la calidad ni la velocidad en el 12T Pro: para eso están el banco de pruebas
del teléfono y las fotos reales.

## 9. Dependencias y licencias

| Pieza | Licencia | Uso |
|---|---|---|
| ncnn (Tencent) | BSD-3-Clause | ejecutar LRNet en CPU o GPU |
| glslang / SPIR-V (dentro de ncnn) | BSD-3-Clause y otras permisivas | sombreadores de Vulkan |
| AndroidX, CameraX, Compose, Kotlin, coroutines | Apache-2.0 | interfaz, Retrato |
| LRNet | propia | entrenada con fotos CC0 y láminas sintéticas (`tools/fusion-lab/lrnet`) |

La app no tiene permiso de internet.
