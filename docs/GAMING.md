# LR Gaming (Project Event Horizon)

> **2.0** suma [LR AI](LR-AI.md), el motor térmico y de rendimiento adaptativo (Project Void), y el material para que lo
> audite otra herramienta ([`void/`](void/README.md)).

Centro de control gaming, horizontal, con el agujero negro de ABSOLUTE LR en ultramar. Módulo `apps/gaming`, app
independiente `dev.absolutelr.gaming`. No depende de las otras apps ni las modifica. Frame Generation queda afuera.

## 1. Qué se reutilizó y qué es nuevo

| Pieza | Origen |
|---|---|
| Geometría de la marca (agujero negro) | `tools/brand/absolute_mark.svg`, la misma de LR Launcher, iluminada en ultramar |
| `core/designsystem` | Base de texto, íconos y presión. La paleta y los componentes de Gaming viven en el módulo: nada compartido cambió |
| `core/sysinfo` | Batería, memoria, frecuencias de CPU, y la idea de `Reading` (medido, estimado, no disponible) |
| Clave de firma y CI | Los mismos. `gaming.yml` compila solo esta app y no toca las publicaciones de las demás |
| Todo lo demás | Nuevo |

La marca anterior de LR Gaming (escudo naranja) sigue en la tarjeta de LR Launcher: cambiarla es tocar una app estable y
queda para cuando se decida.

## 2. Arquitectura

```
Hub (un estado, órdenes) ──► ui/        Compose. Una sola escena: cambiar de sección mueve la cámara
   │                         hole/      OpenGL ES 3 en su propio hilo
   ├─► profile/ Engine       aplica, comprueba y deshace; anota en disco lo que cambia
   ├─► session/ Service      vive solo durante una partida: mide, graba la sesión, dibuja el HUD
   │      └─► overlay/       HUD, acceso lateral, panel, bloqueo, bordes: una ventana cada uno, solo mientras se usa
   ├─► link/                 proceso con permisos de ADB o root que presta Shizuku, solo mientras alguien lo necesita
   ├─► capture/              captura y grabación
   ├─► lab/                  prueba sostenida de GPU y CPU
   ├─► ai/                   LR AI: pronóstico del calor, diagnóstico, pruebas antes y después, memoria por juego ([detalle](LR-AI.md))
   └─► perf/                 Kotlin puro, sin Android: cuadros, caídas, cuellos de botella, comparación. Probado en JVM
```

## 3. El agujero negro

- **Física:** cada píxel lanza un fotón y sigue su camino en la métrica de Schwarzschild. De ahí salen la sombra, el anillo de
  fotones, el disco visto por arriba y por abajo, y las estrellas deformadas. No hay ninguna imagen.
- **Costo:** el camino de la luz solo depende de dónde está la cámara, así que se calcula una vez y se guarda en texturas. En
  cada cuadro solo se mueve la materia. Cuando la cámara viaja se recalcula con una muestra por píxel; al detenerse se refina
  por franjas, en diez cuadros, para que ninguno pague todo.
- **Por qué OpenGL y no Vulkan ni AGSL:** es un triángulo por pasada, Vulkan no ahorra nada acá. AGSL no puede guardar los
  caminos entre cuadros ni dibujar a menor resolución que la interfaz.
- **Presupuesto:** se dibuja entre el 26 % y el 55 % de la resolución; agrandar lo hace el hardware de pantalla. `Governor`
  baja de nivel si se pierden cuadros (12 seguidos, o más del 12 % en 90), con el estado térmico o con el ahorro de batería, y
  sube solo tras 540 cuadros en hora. Sin tocar la pantalla baja a 30 cuadros por segundo a los 15 s y a 20 al minuto y medio.
- **Fuera de la app:** el hilo termina y se liberan contexto y texturas. Durante un juego no usa nada.
- **Estados:** reposo, listo, sesión, laboratorio, caída por el horizonte al iniciar, y corrimiento al rojo cuando cae el
  rendimiento. El azul es luz que se acerca; el rojo, luz que se aleja: en toda la app solo se usa para lo que se pierde.

## 4. Qué es real y qué necesita

| Función | Sin nada | Mostrar sobre apps | Enlace (Shizuku por ADB) | Root |
|---|---|---|---|---|
| Batería, consumo estimado, RAM, frecuencia de CPU, estado térmico, Hz | ✔ | | | |
| FPS, tiempo de cuadro, 1 % más lento, estabilidad, caídas | ✘ | | ✔ | ✔ |
| Uso de CPU | ✘ (cerrado desde Android 8) | | ✔ | ✔ |
| Temperaturas de CPU, GPU y carcasa | ✘ | | ✔ si el fabricante las publica | ✔ |
| Uso y frecuencia de GPU | se prueba | | se prueba; depende de la versión de HyperOS | ✔ |
| HUD, panel, bloqueo de toques, bordes | | ✔ | | |
| Brillo, orientación y frecuencia de pantalla durante el juego | | ✔ | además ajusta las claves del sistema | |
| No molestar | permiso propio de Android | | | |
| Límite de FPS, resolución, modo de juego | ✘ | | ✔ solo en apps declaradas como juego, y si el fabricante no lo apagó | ✔ |
| Hilos del juego, su RAM, tamaño real de la imagen | ✘ | | ✔ | ✔ |
| Margen térmico de Android | ✔ (estimado por Android) | | ✔ | ✔ |
| Cerrar apps en caché | ✘ (Android 14 lo cerró) | | ✔ | ✔ |
| Ahorro de batería, filtros de color | ✘ | | ✔ con «Depuración USB (ajustes de seguridad)» | ✔ |
| Rendimiento fijo | ✘ | | ✔ si Xiaomi lo incluye | ✔ |
| Captura | con diálogo de Android | | ✔ inmediata | |
| Grabación con sonido del juego | con diálogo de Android; el juego puede prohibir el sonido | | | |
| Frecuencias, gobernadores, voltajes, límites térmicos | ✘ | ✘ | ✘ | kernel; **no se intenta** |

**Cómo se miden los FPS.** `SurfaceFlinger --latency` da el instante en que cada cuadro llegó a la pantalla. Se lee dos veces
por segundo, porque Android guarda 128 y a 120 Hz eso es un segundo; las ventanas se superponen y cada cuadro cuenta una vez.
Una imagen quieta son 0 cuadros nuevos: se marca como pausa y no como caída.

**Definiciones.** *Caída*: dos segundos o más por debajo del 80 % de lo habitual en los 30 s de alrededor. *1 % más lento*: FPS
del 1 % de cuadros más lentos. *Estabilidad*: parte del tiempo en cuadros que duran hasta una vez y media la mediana. *Sin
diferencia clara*: menos del 3 %.

**Deshacer.** Brillo, orientación y frecuencia se piden con una ventana de un píxel: si la app muere, Android los suelta solo.
Lo que sí queda en el sistema (modo de juego, claves de pantalla, ahorro) se anota antes de cambiarlo y se repone al terminar
la sesión o, si algo salió mal, la próxima vez que se abre la app con el enlace activo.

## 5. Límites del Xiaomi 12T Pro con HyperOS

- **Shizuku sin root** hay que iniciarlo después de cada reinicio, y la primera vez pide Wi-Fi para la depuración inalámbrica.
- **«Depuración USB (ajustes de seguridad)»**: sin ese interruptor, Xiaomi le quita a ADB el permiso de escribir ajustes.
- **«Abrir ventanas en segundo plano»**: permiso de HyperOS sin API pública; hace falta para capturar o grabar desde el panel.
- **Frecuencia de pantalla:** HyperOS decide por juego. Se pide, se mide y se dice cuál quedó.
- **Gesto de volver:** «Bordes» se queda con los toques de los costados y le pide a Android que no lea gestos ahí. Los gestos
  de HyperOS los maneja su launcher y puede ignorarlo.
- **Opacidad del HUD:** con los toques pasando al juego, Android permite hasta 80 %.

## 6. Pruebas

- `gradle :apps:gaming:testDebugUnitTest`: lógica de medición, análisis, perfiles, archivos de sesión y animación.
- `-Psnapshots :apps:gaming:recordPaparazziDebug`: todas las pantallas en seis tamaños. OpenGL no existe ahí: el fondo es una
  imagen hecha con los mismos shaders.
- `[emulador]` en el mensaje del commit: `tools/emulator/gaming.py` usa la app en Android 15 con un juego falso de ritmo
  conocido (`tools/testgame`), con Shizuku, y compara lo medido con lo dibujado.

- `[motor]`: `tools/emulator/motor.py` prueba LR AI de punta a punta en una pantalla chica, donde un límite de FPS se nota.
- `[sonda]`: `tools/emulator/probe.py` le pregunta a Android qué le deja hacer a ADB. Con `[solo sonda]` no se compila la app.

Los resultados de LR AI están en [`LR-AI.md`](LR-AI.md#8-lo-que-contestó-un-android-15-real-emulador).

### Resultado de la compilación 8, versión 1.0 (23-dic-2026)

48 pruebas unitarias y de pantallas, sin fallas. En el emulador (Android 15, sin GPU, enlace por ADB con Shizuku 13.6), sin problemas:

| Comprobación | Resultado |
|---|---|
| FPS medidos contra dibujados | mediana 5,9 contra 6; se ve la caída del juego falso. El emulador es lento: falta comprobarlo a 60 y 120 |
| «Máxima estabilidad» | Android registró `Scaling:0.85, Fps:60` en modo personalizado |
| Al terminar | modo de juego, No molestar y frecuencia de pantalla como estaban; ningún servicio vivo |
| Agujero fuera de la app | su hilo termina |
| Memoria (PSS, sin contar la gráfica) | 29 MB con la app a la vista, 32 MB durante el juego |
| CPU durante el juego | 6 % de un núcleo de ese emulador |

**Sin probar:** nada se midió en el 12T Pro. La captura, la grabación, el botón de ajustes rápidos y el widget compilan, pero
nadie los usó todavía. En una corrida anterior, con el emulador saturado, Android marcó una vez la app como sin respuesta al
cambiar de sección; no se repitió.
