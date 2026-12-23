# LR Camera 1.0 — calidad fotográfica: qué se perdía, qué se cambió y qué está medido

> **Escrito para la 1.x.** En la rama Photon cambiaron los modos, el ruido, el color y la exposición, y ya no hay red neuronal: manda [`PHOTON.md`](PHOTON.md). Lo que sigue vale para lo que ese documento no menciona.

> Esto describe la versión 1.0. Lo que cambió en la 1.1 y lo que se midió está en [CAMERA-AUDIT.md](CAMERA-AUDIT.md).

La arquitectura está en [CAMERA.md](CAMERA.md). Acá van las causas y los números.

**Cómo leer los números.** Todo lo que está en decibeles sale de un laboratorio en PC (`tools/fusion-lab`): se
toma una foto de alta resolución, se simula con ella una ráfaga RAW como la del sensor (pulso de mano, lente, ruido
Poisson-Gauss con el perfil del HP1, 10 bits, objetos que se mueven) y se compara lo revelado con el original. Sirve
para saber si un cambio del motor mejora o empeora. **No es una medición del Xiaomi 12T Pro ni una comparación con
Xiaomi Camera**: eso solo lo pueden decir fotos hechas con el teléfono.

## 1. Dónde se perdía calidad

| # | Causa | Cómo se comprobó | Qué se hizo |
|---|---|---|---|
| 1 | El motor anterior alineaba los cuadros de a 2 píxeles enteros. Con el pulso de la mano, la fusión promediaba detalles corridos hasta 0,9 px | Se midió el error contra el movimiento real de la simulación: la fusión conservaba 67-84 % del detalle fino, menos que un solo cuadro | Alineación nueva por debajo del píxel, con obturador rodante: error mediano entre 0,02 y 0,06 px |
| 2 | Algunas fotos salían del JPEG que HyperOS entrega a apps ajenas: reducción de ruido fuerte y sin fusión | Revisión de la ruta de cada modo | Todos los modos de foto se revelan desde RAW. Si el teléfono no lo permite, la pantalla dice «Procesado por el sistema» |
| 3 | El ISP subexpone y suma ganancia después del RAW; el RAW no la trae | Lectura de `CONTROL_POST_RAW_SENSITIVITY_BOOST` | Se tiene en cuenta al planificar la ráfaga y al revelar |
| 4 | El brillo final se elegía por objetivos fijos, sin mirar el visor | Comparación entre la clave del visor y la de la foto | Se mide el visor en el momento del toque y la foto termina con ese mismo brillo (prueba automática: diferencia menor al 7 %) |
| 5 | Reducción de ruido y nitidez iguales para toda la imagen | Mapas por zona | Fuerza según el ruido que realmente queda en cada punto y según la zona: cielo, follaje, piel |
| 6 | En zonas quemadas, el ruido hacía que un píxel sí y otro no contaran como saturados: grano gris en cielos blancos | Lo encontró el emulador; reproducido en el laboratorio | Límite gradual, y cuando todos los cuadros saturan gana el más corto |
| 7 | La foto era de después del toque (se pedía la ráfaga al tocar) | Marcas de tiempo del sensor | Se usan los RAW que ya estaban en el anillo, los más cercanos al toque |
| 8 | Con un solo color quemado (una pared verde al sol), los cuadros cortos se alineaban mal y las formas salían dentadas | Lo encontró el emulador; se reprodujo con esa misma ráfaga | Cada muestra se recorta donde satura el cuadro más largo antes de comparar |
| 9 | El motor le creía al teléfono su nivel de ruido. Si está mal declarado, la foto pierde detalle o queda con grano | Simulado con declaraciones ×0,25 y ×4: hasta 5,6 dB menos de noche | El ruido se mide en la propia ráfaga y se usa el medido si no coincide |
| 10 | Si se quemaba un solo color (un atardecer, una flor, una pared al sol), la zona entera salía blanca, aunque el visor mostrara el color | Lo encontró el emulador; medido en ocho escenas con exceso de luz contra un sensor sin límite: error de color ΔE 13,9 en esas zonas | Cada color se trata por separado: lo que el sensor vio no se toca y lo quemado se completa a partir de los otros dos. ΔE 5,5 |
| 11 | Las tomas cortas, que rescatan las luces, se pedían al final de la ráfaga: si la captura se cortaba, eran las que faltaban | Lo encontró el emulador | Se piden primero, y además quedan más cerca del toque |
| 12 | El motor le creía al teléfono el negro del sensor, lo que lee sin luz. De noche toda la escena está unas pocas unidades por encima: un error de 1 en 1023 tiñe las sombras de violeta o de verde | Simulado con errores de −3 a +2 unidades: 1 unidad cuesta entre 1,7 y 4,7 dB | Con poca luz se suma un cuadro más corto. La luz se divide por la diferencia de exposición y el error del negro no, así que comparándolos se lo mide y se lo quita |

## 2. Cuánto mejoró (simulación, nueve escenas)

PSNR de luma en dB (más es mejor). «Un cuadro» es el motor nuevo con una sola toma.

| Escena | Motor anterior | Un cuadro | LR Fusion 2 | Con LRNet |
|---|---|---|---|---|
| Musgo, día | 35,4 | 35,4 | **39,3** | 39,1 |
| Ciudad, día | 33,1 | 34,4 | 35,4 | **35,6** |
| Hojas, día | 27,4 | 29,6 | 32,8 | **32,9** |
| Barco, día | 34,6 | 37,0 | 39,5 | **39,7** |
| Flores, interior | 34,7 | 33,4 | **38,4** | 38,2 |
| Puerto, interior | 26,3 | 27,7 | 30,4 | **30,6** |
| Calle, noche | 26,4 | 23,5 | 28,0 | **28,9** |
| Puerta, noche | 25,5 | 22,4 | 28,1 | **28,7** |
| Callejón, HDR | — | — | 19,0 | **19,1** |

- Promedio de las ocho escenas comparables, eligiendo como elige la app (red solo de noche): luma 30,4 → 34,2 dB,
  SSIM 0,861 → 0,927, detalle fino conservado 77 → 87 %.
- **La red gana claro solo de noche** (+0,6 a +0,9 dB, y saca los «gusanos» de lo oscuro). De día empata y a veces
  pierde textura: por eso en automático trabaja únicamente con poca luz.
- «Un cuadro» puede marcar más del 100 % de detalle: ese exceso es ruido, no información.

**Error de alineación** (píxeles del RAW, mediana / percentil 95): musgo 0,02 / 0,05 · ciudad 0,02 / 0,09 ·
hojas 0,02 / 0,07 · barco 0,03 / 0,08 · flores 0,03 / 0,06 · puerto 0,03 / 0,07 · calle 0,04 / 0,10 ·
puerta 0,06 / 0,16 · callejón 0,02 / 0,07.

**Doble resolución multicuadro** (modo «50 MP» y zoom desde 1,7×): +1,0 a +1,4 dB contra agrandar la misma foto.
El detalle extra es real, porque la mano mueve el sensor menos de un píxel entre cuadros, pero no equivale a una
captura nativa de 50 MP y la app lo dice.

**Memoria del motor** para una foto de 12,5 MP: 448 MB con 8 cuadros (antes de optimizar, 678) y 656 MB para 50 MP
con 14 cuadros (antes, 879), con el mismo resultado.

**Defensas contra lo que un teléfono real hace distinto de la teoría.** Se simuló cada problema y se comparó con la
misma escena sin él:

| Problema | Sin corregir | Corregido |
|---|---|---|
| Ruido declarado 4 veces menor que el real, noche | 23,8 dB (calle), 21,9 dB (puerta) | 27,5 y 27,4 dB: igual que con el dato correcto |
| Ruido declarado 4 veces mayor, noche | 26,4 dB en las dos | 27,4 dB en las dos |
| Lámparas que parpadean: bandas de ±6 % que cambian en cada cuadro | bandas de 2,7 % (musgo) y 3,2 % (barco) en la foto | 0,3 % y 0,5 %, y +1,2 a +1,5 dB |
| Negro del sensor mal declarado en 1 unidad de 1023, noche (dB con color incluido) | 22,6 a 24,2 dB (calle), 25,3 a 25,5 dB (puerta) | 27,3 dB en las dos: igual que con el dato correcto. Queda un error mediano de 0,04 unidades y 0,12 en el peor de 60 casos (0,44 si las lámparas parpadean ±50 % en el cuadro corto) |
| 300 píxeles defectuosos por millón | hasta −1,9 dB y puntos de color | menos de 0,1 dB de pérdida, sin falsos positivos |
| Diferencia de 3 % entre los dos verdes del sensor | sin efecto medible después de la fusión | no hizo falta corregir |

## 3. Qué hace LR Fusion 2, en orden

0. **Revisar los datos de la cámara**: repara píxeles calientes y muertos, comprueba el ruido declarado, mide el negro
   real del sensor con un cuadro más corto y la exposición real de cada cuadro, banda por banda, para quitar el parpadeo de
   las lámparas.
1. **Alinear**: búsqueda en una pirámide de 5 niveles, un punto cada 32 px del RAW, refinamiento Lucas-Kanade por
   debajo del píxel y un modelo del pulso de la mano. Cada punto pesa según lo que sabe: un borde recto informa en una
   sola dirección, y las zonas lisas o quemadas toman el movimiento del conjunto.
2. **Fusionar en Bayer**: cada cuadro aporta donde coincide con la referencia dentro del ruido esperado. Lo que se
   movió queda de un solo cuadro. Los núcleos se estiran a lo largo de los bordes, así no los ablandan.
3. **Luces**: las tomas cortas completan lo que la exposición normal quemó. Si en todos los cuadros se quemó un solo
   color, se completa con los otros dos y la zona conserva su tono. Donde se quemaron los tres, se ve blanco, como en el
   visor, y no gris ni magenta.
4. **Tono por zonas** (HDR local) con base suave, sin halos, y brillo final igual al del visor.
5. **Ruido y nitidez**: la luz la limpia LRNet (noche) o la etapa clásica (día); el color siempre la clásica. La
   nitidez deshace el desenfoque de la lente, limitada por el ruido que queda.
6. **Color**: matriz del propio sensor → Display P3, y perfil (Natural por defecto, Vivid, Auto, Pro, Dinámico o A medida) aplicado
   con un cubo 3D calculado en un espacio perceptual, que protege la piel y no recorta tonos.
7. **JPEG** P3 con mapa de ganancia Ultra HDR, EXIF real e historial de lo que se hizo.

## 4. Qué cambia en cada modo

| Modo | Captura | Revelado |
|---|---|---|
| Foto | Decide sola: cuadros del anillo con buena luz; más y más largos si falta, con uno corto para medir el negro; tomas cortas si algo se quema | HDR según la escena |
| Noche | Exposiciones largas según cuánto se mueve el teléfono, medido con el giroscopio, y de una cantidad entera de ondas de las lámparas (10 ms) para que no dejen bandas | Red activada, menos nitidez |
| HDR | Tomas cortas para las luces | Más apertura de sombras |
| Detalle | Más cuadros, exposición corta | Más nitidez, menos reducción de ruido |
| Live | Como Foto, más el movimiento | Igual que Foto |
| 50 MP | 14 cuadros, o captura nativa si el explorador la comprobó | Doble resolución |
| 200 MP | Solo captura nativa comprobada | La del sistema |
| Pro | ISO, tiempo, foco y blanco a mano, DNG del cuadro de referencia | Neutro en decisiones automáticas |

## 5. IA

LRNet es una red propia de 498 mil pesos (1 MB en precisión media) que recibe la foto ya fusionada con el mapa de ruido de cada punto y
devuelve la luz limpia. Se entrenó con fotos de dominio público (CC0) y láminas sintéticas, con el mismo simulador
pero escenas distintas de las que se usan para medir. No es generativa: reduce ruido y desenfoque, no agrega
contenido. El historial de cada foto dice si se usó.

Se probaron también FFDNet (menos detalle que la etapa clásica a igual ruido) y una versión de LRNet que decidía
también el color (peor en colores saturados), y se descartaron. Las redes generativas (Real-ESRGAN y similares)
quedan afuera: inventan textura.

En el teléfono se cronometran CPU y GPU (Vulkan) con el mismo bloque. La GPU se usa solo si da el mismo resultado y
es más rápida. NNAPI no se usa: Android la marcó como obsoleta desde la versión 15 y ncnn no la necesita.

## 6. Lo que falta validar con el teléfono

- Fotos reales de LR Camera y de Xiaomi Camera en las mismas escenas (*Galería → Comparar*). Hasta entonces no hay
  ninguna afirmación sobre cuál es mejor.
- Tiempos de revelado, cuadros por segundo del visor y de cada modo de video, temperatura, memoria y consumo
  (*Diagnóstico → Medir todo*).
- Si HyperOS entrega 50 o 200 MP nativos a una app común (*Diagnóstico → Explorar sensor*).
- El ajuste fino de color y piel con la luz real de cada escena.

Para las fotos que salgan peor que las de Xiaomi: *Diagnóstico → Guardar muestras RAW*, repetir la foto y mandar el zip
que queda en Descargas › LR Camera. Trae los cuadros reales del sensor, y con ellos se ajusta el motor en la PC.
