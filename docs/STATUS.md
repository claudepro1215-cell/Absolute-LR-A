# Estado real

Cada fila dice qué la respalda. "Emulador" es Android 14 x86_64 sin GPU, en GitHub Actions: prueba que funciona, no qué
tan rápido va. **Nada de esto se probó todavía en un teléfono.** Registros y capturas en la rama `ci-minecraft`.

La 0.1.7 no se pudo instalar en el Xiaomi: "el paquete no es válido". El APK en sí se instala (job `arm64`). La causa más
probable es el ZIP en que lo entregaba GitHub, sin comprimir y con los tamaños al final: el descompresor de Java lo rechaza. Desde la 0.2.17 se baja el `.apk` directo.

## Funciona, comprobado

| Qué | Prueba |
|---|---|
| APK arm64 firmado, con el commit adentro y sin archivos de Minecraft | Job `apk`, verificación automática en cada cambio |
| El APK arm64 que se descarga se instala y abre | Job `arm64`, corridas 19 y 20: Android 14 que traduce ARM |
| Interfaz completa con el dedo, en la compilación final: crear, instalar, mods, shaders, ajustes, controles, jugar, salir, medición y diagnósticos | Emulador, corrida 20, con la pantalla del 12T Pro (1220 × 2712, 440 dpi) |
| La misma interfaz en 720 × 1280, 720 × 1600, 1536 × 2048 y horizontal 1280 × 720 | Emulador, corrida 20 |
| Adelante, saltar y atacar a la vez mientras se mira, con cuatro dedos, en dos perfiles; el bloque se rompe y se junta | Emulador, corrida 20: 1.21.1 dentro del mundo |
| Nada queda apretado al levantar los dedos ni al salir de la app con ellos apoyados | Emulador, corrida 20; además, 40.000 eventos al azar en las pruebas del núcleo |
| Editor: arrastrar, probar, guardar; el perfil de fábrica no cambia | Emulador, corrida 20 |
| Los controles siguen después de cerrar la app y de reiniciar Android | Emulador, corrida 20 |
| Importar el `options.txt` de Bedrock con el selector de archivos | Emulador, corrida 20, con un archivo armado para la prueba |
| Mientras se juega solo queda el proceso del juego; la interfaz vuelve al salir | Emulador, corridas 13 a 20 |
| Baja y verifica versiones desde Mojang | Emulador: 1.8.9 a 26.4.1 |
| Entra a un mundo y se camina y se mira con los controles táctiles | Emulador: 1.8.9, 1.12.2, 1.16.5, 1.21.1 y 26.1.2 |
| Entra a un mundo (controles sin probar en esa versión) | Emulador: 1.20.1 |
| Java 8, 17, 21 y 25; LWJGL 3.3.3 y 3.4.1 | Las versiones de arriba los recorren |
| Fabric, Sodium e Iris | Emulador: 1.21.11, dentro del mundo, con controles |
| Shaders dibujando de verdad, con sombras | Emulador: MakeUp Ultra Fast 9.6b en 1.21.11, dentro del mundo |
| Aviso cuando Iris apaga un pack | Emulador: pasó con Super Duper Vanilla; hay prueba con ese registro |
| Consulta de Vulkan | Emulador: anticipó `VK_EXT_vertex_attribute_divisor`, lo mismo que después reclamó el juego |
| Medidor de cuadros, memoria, CPU y pausas de Java | Emulador |
| Núcleo: descargas, versiones, argumentos, cuentas, estadísticas, controles y perfiles | 74 pruebas automáticas |

## Existe, sin comprobar

| Qué | Qué falta |
|---|---|
| Todo, en el Xiaomi 12T Pro | Instalar el APK y jugar |
| Vulkan del juego (26.2 en adelante) | Un teléfono: el driver del emulador no tiene lo que el juego pide |
| Zink, NG-GL4ES, Turnip | Un teléfono |
| Rendimiento de los shaders y packs pesados | Un teléfono |
| Inicio de sesión de Microsoft | Una aplicación registrada en Microsoft y aprobada por Mojang |
| Salida directa y ZGC | Medirlas en el teléfono |
| Tamaño con dos dedos y joystick libre | Están en las pruebas del núcleo o en el código; falta usarlos en una pantalla real |
| Importar un `options.txt` real de Bedrock | Uno del teléfono: qué hace cada botón numerado es una deducción |

## No funciona o no está

| Qué | Detalle |
|---|---|
| 26.2, 26.3 y 26.4.1 en el emulador | Abren y dibujan la carga; después el hilo de dibujo queda dentro del kernel del emulador y no vuelve. La 26.1.2 anda, y desde la 26.2 el juego cambió su motor gráfico. No se sabe si en el teléfono pasa |
| Super Duper Vanilla en el emulador | Iris no puede crear sus imágenes intermedias (estado 36054) y apaga el pack |
| Zink en el emulador | Mesa no encuentra la GPU |
| Forge, NeoForge y Quilt | No están hechos |
| Perfiles por pack de shaders y caché propia | No están hechos |
| Tocar un bloque para romper ese bloque, como en Bedrock | Java actúa donde apunta la mira; necesita un mod dentro del juego |
| Mando y teclado físico | El teclado está conectado sin probar; el mando no está hecho |
| Notificaciones | La app no manda ninguna; el símbolo monocromo ya está en los recursos |
