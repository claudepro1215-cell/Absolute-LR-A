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

Tres sesiones de cada lado, con la misma versión, resolución, packs y teléfono, y con no más de 4 °C de diferencia al
empezar. Tiene que superar el 3 % y la variación normal entre sesiones iguales (`Comparison` en `core/Performance.kt`).

## Candidatas

| Cambio | Por qué podría servir | Estado |
|---|---|---|
| Interfaz cerrada al jugar | FCL la mantiene viva en el proceso del juego | Hecho; ver mediciones |
| Runtimes bajo demanda | FCL desempaqueta los cuatro Java y los dos LWJGL la primera vez | Hecho |
| Archivo de clases (CDS) | Los Java de FCL vienen sin `classes.jsa`: cada arranque lee y verifica todas las clases | En prueba |
| Salida directa (`SurfaceView`) | FCL usa `TextureView`, que pasa cada cuadro por el dibujo de Android | En prueba, hay que medirla en el teléfono |
| ZGC generacional | Pausas mucho más cortas a cambio de CPU | En prueba, hay que medirla en el teléfono |
| Datos en almacenamiento interno | El compartido pasa por FUSE en cada lectura | Hecho; falta compararlo |

## Lo que no se copió

Las listas de argumentos de JVM que circulan para computadoras (G1 con regiones de 32 MB, `ParallelRefProcEnabled` y
similares) están pensadas para otros heaps y otra cantidad de núcleos. Ninguna entra sin su medición.
