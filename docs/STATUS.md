# Estado real

Cada fila dice qué la respalda. "Emulador" es Android 14 x86_64 sin GPU, en GitHub Actions: prueba que funciona, no qué
tan rápido va. **Nada de esto se probó todavía en un teléfono.** Registros y capturas en la rama `ci-minecraft`.

## Funciona, comprobado

| Qué | Prueba |
|---|---|
| APK arm64 firmado, con el commit adentro y sin archivos de Minecraft | Job `apk`, verificación automática en cada cambio |
| Se instala, abre y guarda la configuración | Emulador, corridas 5 a 13 |
| El camino entero con el dedo: crear, instalar, jugar, salir del juego y ver la medición | Emulador, corrida 13: 1.21.11 con Fabric, Java cerró con código 0 |
| Lo mismo con la compilación final, la que se instala, que pasa por el reductor de código | Emulador, corrida 15, en x86_64; el launcher ocupa 25 MB |
| Mientras se juega solo queda el proceso del juego; la interfaz vuelve al salir | Emulador, corrida 13 |
| Baja y verifica versiones desde Mojang | Emulador: 1.8.9 a 26.4.1 |
| Entra a un mundo y se camina y se mira con los controles táctiles | Emulador: 1.8.9, 1.12.2, 1.16.5, 1.21.1 y 26.1.2 |
| Entra a un mundo (controles sin probar en esa versión) | Emulador: 1.20.1 |
| Java 8, 17, 21 y 25; LWJGL 3.3.3 y 3.4.1 | Las versiones de arriba los recorren |
| Fabric, Sodium e Iris | Emulador: 1.21.11, dentro del mundo, con controles |
| Shaders dibujando de verdad, con sombras | Emulador: MakeUp Ultra Fast 9.6b en 1.21.11, dentro del mundo |
| Aviso cuando Iris apaga un pack | Emulador: pasó con Super Duper Vanilla; hay prueba con ese registro |
| Consulta de Vulkan | Emulador: anticipó `VK_EXT_vertex_attribute_divisor`, lo mismo que después reclamó el juego |
| Medidor de cuadros, memoria, CPU y pausas de Java | Emulador |
| Núcleo: descargas, versiones, argumentos, cuentas, estadísticas | 46 pruebas automáticas |

## Existe, sin comprobar

| Qué | Qué falta |
|---|---|
| Todo, en el Xiaomi 12T Pro | Instalar el APK y jugar |
| Vulkan del juego (26.2 en adelante) | Un teléfono: el driver del emulador no tiene lo que el juego pide |
| Zink, NG-GL4ES, Turnip | Un teléfono |
| Rendimiento de los shaders y packs pesados | Un teléfono |
| Inicio de sesión de Microsoft | Una aplicación registrada en Microsoft y aprobada por Mojang |
| Salida directa y ZGC | Medirlas en el teléfono |

## No funciona o no está

| Qué | Detalle |
|---|---|
| 26.2, 26.3 y 26.4.1 en el emulador | Abren y dibujan la carga; después el hilo de dibujo queda dentro del kernel del emulador y no vuelve. La 26.1.2 anda, y desde la 26.2 el juego cambió su motor gráfico. No se sabe si en el teléfono pasa |
| Super Duper Vanilla en el emulador | Iris no puede crear sus imágenes intermedias (estado 36054) y apaga el pack |
| Zink en el emulador | Mesa no encuentra la GPU |
| Forge, NeoForge y Quilt | No están hechos |
| Perfiles por pack de shaders y caché propia | No están hechos |
| Mando y teclado físico | El teclado está conectado sin probar; el mando no está hecho |
