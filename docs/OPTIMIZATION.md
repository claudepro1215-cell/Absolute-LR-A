# Optimización

Regla del proyecto: una optimización entra como opción "En prueba" y pasa a ser la predeterminada solo si una comparación
antes/después la respalda. Si no mejora, o empeora algo importante, no entra.

## Cómo se mide

- **Cuadros:** marca de tiempo nativa por cuadro. FPS promedio, 1 % y 0,1 % más lento (promedio de los cuadros más lentos), p95, p99, tirones y variación entre cuadros.
- **Tirón:** cuadro que tarda más del doble que la mediana de su segundo y al menos 8 ms más.
- **Java:** registro propio de la JVM: cantidad de pausas, la peor y las completas.
- **Cada segundo:** CPU total y del hilo más cargado, temperatura de batería, estado térmico y margen térmico de Android, y frecuencia de CPU y GPU si el teléfono las deja leer. La memoria, cada 5 s.
- **Inicio:** hitos desde que nace el proceso: Java, primer cuadro, recursos cargados, entrada al mundo.
- Los primeros 20 s no entran en los FPS. Lo que el teléfono no deja leer figura como "sin dato".

## Cuándo una diferencia cuenta

Tres sesiones de cada lado como mínimo, con la misma versión, resolución, packs y teléfono, y con no más de 4 °C de diferencia al
empezar. Tiene que superar el 3 % y la variación normal entre sesiones iguales (`Comparison` en `core/Performance.kt`). Para arranques, tres no alcanzan: se usan ocho y la referencia va dos veces.

## Resultados

Medido en un emulador de Android 14 con 4 núcleos y sin GPU. Sirve para comparar arranques entre sí, no para saber
cuánto tarda el teléfono.

### Archivo de clases (CDS): descartado

Los Java de FCL vienen sin `classes.jsa`, así que cada arranque lee y verifica todas las clases. La idea era guardarlas ya
leídas.

**Clases de Java.** Minecraft 1.21.1, ocho rondas alternadas, con la misma configuración de referencia medida dos veces
para conocer el ruido (corrida 10).

| Configuración | Recursos cargados, mediana | Memoria, mediana |
|---|---|---|
| De referencia (a) | 17,52 s | 872 MB |
| Con archivo | 17,27 s | 773 MB |
| De referencia (b) | 17,69 s | 781 MB |

La mejora queda entre 1,4 % y 2,4 %, y dos series idénticas ya difieren 1 %. No llega al 3 % que pide la regla. En una
prueba anterior de tres rondas parecía de 4,2 %: tres rondas no alcanzan para arranques.

**Clases del juego.** No suma nada sobre lo anterior (16,97 s contra 16,99 s, tres rondas, corrida 9), ocupa 26 MB más y el
arranque que crea el archivo tarda 50 s en lugar de 18. El registro de Java explica por qué: Mojang firma su `.jar` y la JVM
deja afuera las clases firmadas. Sacarle la firma lo arreglaría, pero es quitar una comprobación de integridad.

### Reservar 1 GB de entrada para Java: descartado

Java empieza con poca memoria y la agranda mientras carga, limpiando en cada paso. La idea era evitar esas limpiezas con
`-Xms1024m`. Mismo método, ocho rondas (corrida 11).

| Configuración | Recursos cargados, mediana | Pausas de Java | Memoria, mediana |
|---|---|---|---|
| De referencia (a) | 13,79 s | 29, suman 446 ms | 840 MB |
| Arranca con 1 GB | 13,70 s | 20, suman 406 ms | 1196 MB |
| De referencia (b) | 13,93 s | 32, suman 472 ms | 831 MB |

Ahorra unos 50 ms de pausas en un arranque de 14 s y gasta 360 MB más, justo lo que falta cuando hay shaders.

### Controles e interfaz nuevos

Corrida 20, emulador, mientras se jugaba la 1.21.1 (10.184 eventos de toque).

| Qué | Valor |
|---|---|
| Del panel al juego | 0,9 ms de mediana, 1,4 ms en el p95, 24 ms el peor |
| Trabajo de los controles | 14 µs por evento |
| Launcher recién abierto | 26 MB; antes del rediseño, 25 MB |
| APK | 150,1 MB; antes, 150,0 MB |

No hay un "antes" para la demora porque la versión anterior no la medía. Falta lo que solo se ve en el teléfono: cuánto pasa desde el
toque hasta que cambia la imagen, y a cuántos cuadros va la interfaz.

### Agentes del motor: sin cambio por ahora

`MioLibPatcher` revisa cada clase que se carga. En una computadora, cargar 12.000 clases con él tardó entre 6 % menos y
43 % más según la ronda, con una diferencia típica de 0,3 s. Es demasiado ruido y poca ganancia para tocarlo.

## Candidatas

| Cambio | Por qué podría servir | Estado |
|---|---|---|
| Interfaz cerrada al jugar | FCL la mantiene viva en el proceso del juego | Hecho por estabilidad; la ganancia de memoria no está medida contra FCL |
| Runtimes bajo demanda | FCL desempaqueta los cuatro Java y los dos LWJGL la primera vez | Hecho; falta compararlo |
| Salida directa (`SurfaceView`) | FCL usa `TextureView`, que pasa cada cuadro por el dibujo de Android | En prueba, hay que medirla en el teléfono |
| ZGC generacional | Pausas mucho más cortas a cambio de CPU | En prueba, hay que medirla en el teléfono |
| Datos en almacenamiento interno | El compartido pasa por FUSE en cada lectura | Hecho; falta compararlo |

## Lo que no se copió

Las listas de argumentos de JVM que circulan para computadoras (G1 con regiones de 32 MB, `ParallelRefProcEnabled` y
similares) están pensadas para otros heaps y otra cantidad de núcleos. Ninguna entra sin su medición.
