# LR Gaming 3.0

Centro de control para jugar, horizontal, con el agujero negro de ABSOLUTE LR en rojo sobre negro. Módulo `apps/gaming`, app
`dev.absolutelr.gaming`. Hecho para un Xiaomi 12T Pro con HyperOS 3 y Android 15; anda en cualquier Android 13 o más nuevo.

**Regla de la casa:** nada dice «activo» sin haberlo comprobado, y todo lo que se cambia vuelve a como estaba.

## 1. Quién decide

| | Qué hace |
|---|---|
| **LR maneja todo** | Elige el modo de cada juego con lo que LR AI aprendió de él, lo ajusta mientras jugás, detecta los juegos aunque los abras desde otro lado y deshace lo que no sirve. Dice por qué eligió cada modo. Nunca elige Extreme |
| **Manejo todo yo** | Nada cambia sin que lo elijas. LR AI solo sugiere. Hay un modo general y uno por juego |

Lo que se fija en un juego se respeta con los dos.

## 2. Los cuatro modos

| | Balanced | Stable FPS | Max FPS | Extreme (experimental) |
|---|---|---|---|---|
| Tope de FPS | – | 60 | sin tope, y sin el de 60 de Android 15 | sin tope, y sin el de 60 de Android 15 |
| Resolución | la del juego | 90 % | la del juego | 80 % |
| Pantalla | la del sistema | máxima | máxima | máxima |
| Modo del juego | – | personalizado | rendimiento | personalizado |
| Modo rendimiento de HyperOS | – | – | sí | sí |
| Rendimiento sostenido | – | si Xiaomi lo incluye | – | – |
| Liberar memoria | si falta | las pesadas | todas las que esperan | también las que trabajan atrás, y se repasa |
| Frenar el segundo plano | – | sí | sí | sí |
| Wi-Fi de baja latencia | sí | sí | sí | sí |
| Sin búsqueda de redes | – | sí | sí | sí |
| Sin gestos de tres dedos | sí | sí | sí | sí |
| Con el calor | LR AI cuida tu objetivo | LR AI cuida tu objetivo | actúa desde 45 °C | solo en emergencia |

Extreme avisa y pide confirmación, en la app y en el panel. Android acepta un solo modo de juego a la vez: con tope o resolución se usa
el personalizado, y el de «rendimiento» del propio juego queda afuera. Las protecciones de temperatura y batería de Android y de Xiaomi no se tocan
en ningún modo: no hay código para eso.

Aparte están **Ahorro** y los perfiles propios. Cada juego puede tener ajustes encima de su modo (`Tweaks`): tope, Hz, resolución, memoria,
segundo plano, toques, Wi-Fi, Vivid, ANGLE, excepciones propias y preparación.

## 3. Memory Exceptions

- Lo protegido no se cierra, no se frena y no entra en ninguna limpieza, en ningún modo, tampoco al cambiar de modo en medio de una
  partida. Vive fuera de los perfiles. También hay excepciones que valen solo para un juego.
- Si protegés una app mientras jugás, queda libre en el momento.
- **Nunca se tocan**, protegidas o no: teclado, launcher, teléfono, mensajes, accesibilidad, la alarma que va a sonar, fondo animado,
  administradores, servicios de Google y de Xiaomi, Shizuku, las apps de LR y, con una VPN encendida, las apps que pueden llevarla.
- **Lo que está sonando** (música, llamada, navegación, descarga) no se frena ni se cierra en ningún modo.
- Cierra con las órdenes de Android (`am kill`, `am stop-app`), que no cancelan alarmas. Después mira qué procesos quedan: solo se dice «cerró» de lo que
  ya no está, y la memoria ganada se mide.
- Una app que vuelve sola una y otra vez se deja en paz: cerrarla gasta más.
- **Lo que LR no puede evitar:** con muy poca memoria, Android elige solo qué cerrar. Para eso hay que bloquearla también en Recientes
  de HyperOS; esas se leen y se ofrecen para proteger acá con un toque.

## 4. Vivid

Usa los controles reales del panel, no un filtro encima del juego: no oscurece, no cambia el brillo y no le cuesta nada a la GPU.

| Camino | Cuándo | Intensidad |
|---|---|---|
| Deslizadores de «Ajustes avanzados» de HyperOS (`expert_data`) | si el teléfono los tiene | sí, siempre desde lo que tenías |
| Esquema «Saturado» de HyperOS (`screen_optimize_mode`) | si no | no |
| Saturación del compositor de Android | solo con root | sí |

La saturación del compositor se probó primero: un Android 15 le contesta «Operation not permitted» a ADB, así que sin root no se ofrece. Los
valores originales se guardan antes de tocar nada y se borran recién cuando volvieron.

## 5. Medir y comparar

- **Monitor:** FPS, promedio, 1 % más lento, tiempo de cuadro, CPU, GPU, RAM, temperaturas, estado térmico, Hz, consumo y quién usa el
  teléfono. Cada número dice si está medido, estimado o sin dato. Al lado, qué lo perjudica y un botón para resolverlo.
- **Comparativa:** cinco pasadas iguales (sin LR Gaming y con cada modo). Cada una cierra el juego y lo abre de nuevo, espera que el
  teléfono se enfríe y termina sola. «Mejor» o «Peor» solo si la diferencia pasa el 3 % y no parece suerte (Mann–Whitney sobre bloques de 5 s).
  Stable FPS se juzga por el 1 % más lento. Dice qué no se pudo aplicar y por qué dos pasadas no son comparables.
- **Laboratorio:** carga fija de GPU o CPU, para ver cuánto se pierde con el calor.
- **Cómo se miden los FPS.** `SurfaceFlinger --latency` da el instante en que cada cuadro llegó a la pantalla. Se lee dos veces por
  segundo, porque Android guarda 128 y a 120 Hz eso es un segundo. Una imagen quieta son 0 cuadros nuevos: es una pausa y no una caída.

## 6. Permisos, y qué cambia con Shizuku

| Permiso | Para qué | Si falta |
|---|---|---|
| Mostrar sobre otras apps | HUD, panel, bloqueo, bordes, brillo, orientación, Hz | No hay nada encima del juego |
| Acceso al uso de apps | Saber cuándo entrás y salís; detectar juegos | La sesión se termina a mano o por imagen quieta |
| No molestar | Silenciar mientras jugás | Se omite |
| Notificaciones | El aviso de la sesión | La sesión anda igual |
| Shizuku (optativo) | Lo de la tabla de abajo | «Requiere Shizuku» en cada función |
| Wi-Fi, red, reinicio | Baja latencia; volver a detectar al reiniciar | Se dan solos al instalar |

Sin permiso de internet: nada sale del teléfono.

| Función | Sin root ni Shizuku | Con Shizuku (ADB) | Con root |
|---|---|---|---|
| Batería, consumo estimado, RAM, frecuencia de CPU, estado térmico, Hz | ✔ | ✔ | ✔ |
| HUD, panel, brillo, orientación, bloqueo de toques, bordes | ✔ | ✔ | ✔ |
| Frecuencia de pantalla | se pide | además, las claves del sistema | ✔ |
| Wi-Fi de baja latencia, No molestar | ✔ | ✔ | ✔ |
| Memory Exceptions, perfiles por juego, detección | se guardan y detectan | ✔ con efecto | ✔ |
| FPS, 1 % más lento, comparativa, uso de CPU, procesos | ✘ | ✔ | ✔ |
| Temperaturas de CPU, GPU y carcasa; uso de GPU | ✘ | si Xiaomi las publica | ✔ |
| Tope de FPS, resolución, modo del juego | ✘ | ✔ en apps declaradas como juego | ✔ |
| Sacar el tope de 60 de Android 15 | ✘ | ✔ | ✔ |
| Modo rendimiento de HyperOS, rendimiento sostenido | ✘ | ✔ / si lo incluye | ✔ |
| Liberar memoria, frenar el segundo plano | ✘ | ✔ | ✔ |
| Vivid | ✘ | ✔ | ✔ |
| Sin gestos de tres dedos, sin búsqueda de redes, ANGLE, preparar el juego | ✘ | ✔ | ✔ |
| Frecuencias, gobernadores, voltajes, límites térmicos | ✘ | ✘ | **no se intenta** |

En HyperOS, además de Shizuku hace falta «Depuración USB (ajustes de seguridad)»: sin eso Xiaomi le quita a ADB el permiso de escribir ajustes.

## 7. Estados

Settings › Funciones muestra las 19 funciones, cada una con su estado: Disponible, Activa, No compatible, Requiere permisos, Requiere
Shizuku, Experimental o Error. «No compatible» y «Error» salen de lo que el teléfono contestó la última vez que se pidió, con el motivo.

## 8. Arquitectura

```
Hub (un estado, órdenes) ──► ui/        Compose. Una sola escena: cambiar de sección mueve la cámara
   │                         hole/      OpenGL ES 3 en su propio hilo; durante un juego no existe
   ├─► profile/ Engine       aplica, comprueba y deshace; anota en disco lo que cambia. Un cambio por vez
   ├─► auto/                 quién decide y con qué modo
   ├─► memory/               qué hay abierto (Roster, sin Android) y quién se puede cerrar (Keeper)
   ├─► vivid/                los colores del panel
   ├─► check/                qué perjudica al rendimiento, con su prueba
   ├─► bench/                la comparación de los modos
   ├─► feature/              las funciones y su estado
   ├─► session/ Service      mide, graba la sesión, dibuja el HUD; espera juegos si se lo pedís
   │      └─► overlay/       HUD, panel, bloqueo, bordes
   ├─► link/                 proceso con permisos de ADB que presta Shizuku, solo mientras alguien lo necesita
   ├─► ai/                   LR AI ([detalle](LR-AI.md))
   └─► perf/                 Kotlin puro: cuadros, caídas, comparación
```

**Sumar una optimización:** un valor en `Change`, su paso en `Plan.of`, su rama en `Engine.put` (que anota antes de cambiar), cómo se
deshace en `Engine.undo` y su fila en `Feature`. Si falta la rama que la aplica, no compila.

**Seguridad.** El proceso con permisos solo ejecuta órdenes con la forma exacta de `link/Orders.kt`, comprobada de ese lado: sin shell, sin
ajustes sueltos, sin límites térmicos, sin datos de otras apps. Lo que se anota para reponer no viaja en las copias a otro teléfono.

**Deshacer.** Brillo, orientación y Hz se piden con una ventana de un píxel: si la app muere, Android los suelta. El resto se anota en
disco antes de cambiarlo y se repone al terminar; si la app se cierra de golpe, cuando Android la reinicia o al abrirla; si Shizuku se
cortó, apenas vuelve. Mientras quede algo pendiente, Settings lo dice.

## 9. El agujero negro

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
- **Estados:** reposo, listo, sesión, laboratorio, caída por el horizonte al iniciar. Cuando cae el rendimiento, el disco se apaga
  hasta quedar en brasa: con todo en rojo, el aviso es la falta de luz. Los problemas van en ámbar, que no se usa para nada más.
- **Color:** centro negro absoluto, anillos rojos y resplandor mínimo sobre negro. Los tonos medios se bajaron a propósito para que
  queden los anillos y no una mancha roja.

**Logo:** el anillo cortado por una hoja de luz (`tools/brand/gaming_mark.svg`). Es el de arriba a la izquierda, el del ícono, el del
ajuste rápido, el del widget y el de la tarjeta de LR Launcher.

## 10. Integración con Absolute LR

- **LR Launcher 2.4.1** (rama `launcher-8-gaming`): la tarjeta abre LR Gaming, definitiva o de prueba, con el logo nuevo; al mantenerla
  aparecen Exceptions, Monitor y Comparativa.
- **LR Optimizer y LR System** se abren desde Settings.
- **LR System 1.0** (rama `system-8-final`) abre solo el paquete definitivo, `dev.absolutelr.gaming`. No se modificó.
- **Puerta para las otras apps:** `dev.absolutelr.gaming.OPEN` con el texto `page`: `games`, `performance`, `ai`, `compare`,
  `exceptions`, `display`, `monitor`, `sessions`, `settings`. Un nombre desconocido abre el Dashboard.

## 11. Firma

La clave de LR (huella `ad27f83e…be316f`) la tiene solo el dueño: no está en el repositorio ni en GitHub, y nada de esto genera claves.
Por eso cada compilación deja dos APK iguales por dentro:

| | Nombre | Firma |
|---|---|---|
| `…-prueba.apk` | `dev.absolutelr.gaming.prueba` | la de las versiones de prueba. Se instala ya, al lado de la definitiva |
| `…-sin-firmar.apk` | `dev.absolutelr.gaming` | ninguna: Android no la instala hasta firmarla |

Para firmar la definitiva en la PC, con `lr-firma-nueva.p12`:

```
apksigner sign --ks lr-firma-nueva.p12 --ks-key-alias lr --out LR-Gaming-3.0.0.apk LR-Gaming-3.0.0-…-sin-firmar.apk
apksigner verify --print-certs LR-Gaming-3.0.0.apk     # SHA-256: ad27f83e…be316f
```

La LR Gaming 2.0 se firmó con otra clave: hay que desinstalarla una vez.

**Instalar en el teléfono:** desinstalar la LR Gaming 2.0, instalar `…-prueba.apk` y abrirla. En Settings, dar los permisos de la lista. Para el resto
de las funciones, instalar Shizuku, iniciarlo por depuración inalámbrica y activar «Depuración USB (ajustes de seguridad)». Antes de jugar,
elegir en Exceptions qué apps no se tocan.

## 12. Investigación

| Tema | Qué se encontró | Qué se hizo |
|---|---|---|
| Tope de 60 FPS de Android 15 | Android 15 puede limitar los juegos a 60 Hz; hay un interruptor para desarrolladores ([Android](https://developer.android.com/games/optimize/display-refresh-rate-change), [Android Authority](https://www.androidauthority.com/android-15-override-game-fps-3429655/)) | Se usa ese interruptor durante la partida |
| Performance Hint API (ADPF) | Solo acepta hilos de la propia app | No se usa: sería un placebo |
| Game Turbo | No tiene una puerta pública para otras apps | No se simula. Lo que hace por debajo y se puede pedir está en los modos |
| Gesto de tres dedos | Xiaomi reconoce que puede cortar los toques en juegos ([Xiaomi](https://www.mi.com/global/support/faq/details/KA-673391/)) | Se apaga mientras jugás |
| Wi-Fi de baja latencia | Vale con la app en primer plano y la pantalla encendida ([Android](https://source.android.com/docs/core/connect/wifi-low-latency)) | Se pide y se comprueba. La orden que lo fuerza es solo para root |
| ANGLE | Android puede dibujar OpenGL sobre Vulkan, app por app. Según el juego ayuda o empeora | Experimental, por juego, apagado |
| Compilar el juego por adelantado | `cmd package compile`. Sirve a juegos en Java o Kotlin; poco a los que traen su motor nativo | «Preparar el juego», con esa aclaración |
| Limpiadores de RAM | Cerrar todo sin mirar gasta más: las apps vuelven | Solo lo que espera, con excepciones, y se mide |

## 13. Qué se probó

**Nada de esto se midió en un Xiaomi 12T Pro.** Son pruebas de que cada cosa hace lo que dice y vuelve a como estaba. No dicen cuánto gana
el teléfono: esa máquina no tiene GPU ni HyperOS, así que los ajustes propios de HyperOS se simularon con sus mismos nombres.

| Prueba | Resultado |
|---|---|
| Lógica (JVM) | 100 pruebas, sin fallas |
| Pantallas | 70 capturas de todas las secciones y sus estados; las principales, también en otros cinco tamaños |
| APK definitivo y de prueba | Compilados con R8; los dos se instalan y abren en Android 15 (el definitivo, firmado ahí con una clave descartable) |

La app real en un Android 15 (emulador), con Shizuku 13.6, un juego de ritmo conocido y nueve apps abiertas atrás:

| Qué se comprobó | Resultado |
|---|---|
| Los cuatro modos | Cada uno puso lo suyo, preguntado a Android: tope de 60 y 90 % en Stable FPS, 80 % en Extreme, tope de Android 15 afuera en Max y Extreme |
| Memory Exceptions | En los cuatro modos la app protegida siguió con el mismo proceso y sin freno; también al cambiar de modo en medio de la partida |
| Una app que está sonando | No se cerró ni se frenó en ningún modo |
| Sin proteger | En Max cerró 22 apps y ganó 44 MB, medidos; en Extreme, 6 y 44 MB. Se gana poco porque ahí sobra memoria. Con memoria de sobra, Balanced y Stable no cierran nada y lo dicen |
| Proteger en medio de la partida | Queda libre en el momento |
| Al terminar | Ajustes del sistema, modo de juego, segundo plano, No molestar y colores como estaban, comparados uno por uno; ningún servicio vivo |
| La app muere en medio de una partida | Android la reinicia y repone todo |
| Shizuku se corta | La app avisa que quedó algo pendiente y lo repone apenas vuelve |
| Wi-Fi de baja latencia | Android la registra activa durante la partida |
| Detección | Empieza sola al abrir el juego desde otro lado y sigue esperando al terminar; esperando, 0 % de CPU |
| Comparativa | Dos pasadas reales: cierra el juego, lo abre con su resolución y termina sola. La misma pasada repetida da «Sin diferencia clara» |
| Vivid | Mueve los deslizadores, prueba 6 segundos y vuelve |
| Costo durante el juego | 1,6 a 2,0 % de un núcleo de esa máquina para la app, hasta 0,6 % para el enlace, y 31 a 36 MB. El agujero no existe |
| Uso al azar (1.200 toques) | Ningún cierre |
| LR AI de punta a punta | Ver [LR-AI.md](LR-AI.md) §8 |
| LR Launcher 2.4.1 con LR Gaming 3 | 0 problemas: abre la de prueba y la definitiva, los atajos, LR Optimizer y LR Settings como antes |

**Revisiones.** La primera encontró que frenar el segundo plano podía callar la música, que cerrar la app de una VPN dejaba al juego sin red y que algo podía
darse por cerrado sin mirar. La segunda, independiente, encontró 14 problemas y 8 detalles; los más serios: un cambio de modo podía aplicarse
después de terminar la partida, las excepciones de un solo juego no valían fuera del panel, la comparativa medía resoluciones que no se habían aplicado y
Vivid podía olvidar los colores originales. Todo eso está corregido, y casi todo tiene su prueba.

## 14. Qué hay que validar en el 12T Pro

1. **Settings › Funciones** después de una partida en Max FPS: dice qué aceptó el teléfono y qué no.
2. **Vivid › Probar 6 segundos**, a ojo.
3. **Comparativa** con un juego pesado, 10 minutos por pasada, sin cargador: es la única respuesta sobre FPS, 1 % más lento, calor y consumo.
4. Que los 120 Hz se mantengan en cada juego: HyperOS puede bajarlos.
5. Una partida larga en Extreme, mirando la temperatura.
6. LR AI › Sensores › **Crear informe**: con eso se ajustan los umbrales.

## 15. Límites reales

- Shizuku sin root se inicia de nuevo después de cada reinicio, y la primera vez pide Wi-Fi.
- Ninguna app puede cambiar los gráficos internos de otro juego, sus archivos ni sus shaders. Se cambia desde afuera: resolución, tope, Hz.
- El tope de FPS y la resolución solo valen en apps declaradas como juego. Con el tope, Android solo sostiene parejo lo que divide justo a la pantalla.
- Si el juego trae anticheat, los cambios se hacen con funciones públicas de Android y no tocan el juego; aun así, cada juego pone sus reglas.
- HyperOS puede cerrar la detección en segundo plano si no se le sacan las restricciones de batería.
- No se frenan las apps que vienen con el teléfono: no hay forma de saber cuáles necesita.

