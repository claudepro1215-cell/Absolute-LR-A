# PROJECT PHOTON — LR Camera 2.0 experimental

Rama `photon-1`, creada desde `tweak-1` (1.3.1). `main` (1.1) y las demás ramas no se tocaron.
La app se instala como **LR Photon** (`dev.absolutelr.camera.photon`), al lado de la LR Camera que ya tengas: no la reemplaza ni comparte sus ajustes.

> **Estado:** compilada y probada en laboratorio. **Nunca se probó en un Xiaomi 12T Pro** y no hay fotos ni RAW de ese teléfono en este proyecto.
> Nada de lo que sigue demuestra que supere a Xiaomi Camera.

## 1. Qué estaba mal

La auditoría se hizo con RAW reales (una ráfaga nocturna de 10 cuadros de un Nexus 6 y los RAW de 23 cámaras con el JPEG de cada fabricante), no con simulaciones. Encontró:

| Causa | Efecto que se ve | Prueba |
|---|---|---|
| El contraste se aplicaba a la luz y no al color | fotos **apagadas** | croma 0,69 de la que dan 20 cámaras reales |
| Curva de tono casi recta, sin negro ni hombro | lavadas | contraste 0,81 del de esas cámaras |
| El brillo copiaba al visor, que de noche es oscuro | noches subexpuestas | −8 puntos de L* |
| JPEG en Display P3 | lavadas en apps que ignoran el perfil de color | por norma: esas apps leen los números como sRGB |
| El limpiador suponía ruido fino e independiente | **manchas y «gusanos»** de noche | en la ráfaga real, las manchas gruesas tienen 5–8 veces más energía de la que suponía |
| Píxeles tibios que ningún cuadro solo delata | puntos de color | 1.268 encontrados; antes 0 |
| La red LRNet | no mejoraba el RAW real | ver §3 |

## 2. Arquitectura

```
ANTES   10 modos · 5 motores · 6 perfiles de color · 4 de procesamiento · red en GPU
        RAW → alinear → fusionar → vecinos parecidos o LRNet → nitidez → curva sobre la luz → perfil → P3
                                                                 └ mezcla con el JPEG del teléfono

AHORA   una foto automática (+ Live como interruptor, Pro, Video, Retrato; 200 MP solo si el teléfono demuestra que lo entrega)
        escena: luz · pulso · lo que se mueve · caras · luces quemadas · parpadeo de lámparas
          └ planificador → cuántos cuadros, de cuánto, a qué ISO, cuáles cortos
        RAW → píxeles defectuosos (sumando la ráfaga) → negro del sensor → alinear → exposición por franjas
            → fusión en dos mitades que no comparten cuadros
            → ruido: lo que difiere entre las mitades ES el ruido de esta foto; se separa por frecuencia (DCT 16×16, dos pasadas)
            → nitidez → exposición propia → curva y color aprendidos de cámaras reales → sRGB + Ultra HDR
        color: calibración de fábrica del sensor (DNG), interpolada por la temperatura de la luz
```

Sin red neuronal y sin nada generativo: cada valor de la foto es una medición del sensor, o menos.

### El modo automático (`capture/ShotPlanner.kt`)

| Situación | Qué hace |
|---|---|
| Luz de día | 5 cuadros de antes del toque: el instante exacto. Más no aporta (§3) |
| Interior | 7 a 12 cuadros |
| Contraluz | más cuadros normales, porque las sombras se levantan, y 1 o 2 cortos para las luces |
| Algo se mueve o la mano tiembla mucho | misma luz en menos tiempo con más ISO: 6 cuadros cortos |
| Penumbra | 0,7 a 1,2 s de luz, solo si nada se mueve |
| Noche a pulso | hasta 14 cuadros, 1,2 a 3,6 s según lo oscuro; cada exposición, lo que dejan el pulso y el movimiento |
| Noche apoyado | hasta 1 s por cuadro y 9 s en total, a ISO bajo |
| Personas | 1/8 s como mucho si se ve que están quietas, 1/20 s si no |

Las exposiciones largas duran ondas enteras de los 50 Hz. Lo que se mueve se mide 10 veces por segundo en copias chicas del visor (`preview/SubjectMotion.kt`), descontando la mano. En pantalla solo aparece «Noche · quieto N s».

### Qué se retiró y por qué

| Se retiró | Motivo |
|---|---|
| Modos Noche, HDR, Detalle, 50 MP multicuadro | los decide el automático |
| Motores Original, Realista, Máxima, Fusión, Libre | ahora hay una sola decisión, y la toma la app; el procesamiento del teléfono queda en *Comparar con Xiaomi* |
| Perfiles de color y de procesamiento, sus controles | quedan tres retoques de gusto: color, contraste, calidez |
| LRNet, ncnn y Vulkan | en RAW real perdía contra el método nuevo; el APK bajó de 16,3 a 4,4 MB |
| Fusión con el JPEG del teléfono | nunca se validó en el teléfono, y pedía dos capturas y las dos fotos en memoria |
| Barra sobre Xiaomi Camera | pedido de no interferir con otras cámaras; ya no se pide permiso para dibujar sobre otras apps |

Todo eso sigue en `tweak-1`. El «×4 megapíxeles» quedó como opción apagada, y solo actúa si dos mitades de la ráfaga coinciden en detalle que un cuadro no puede tener.

## 3. Resultados

Cada tabla dice de dónde sale. No se mezclan.

### 3.1 RAW reales de otros equipos

**Ráfaga nocturna (Nexus 6, 10 cuadros, 1/15 s, ISO 1143; HDR+ de Google, CC BY-SA).** Error contra cuadros que el filtro no vio: 1 = sin limpiar, menos es mejor, el piso ronda −0,15 (`real_check.cpp`). Es **una sola** ráfaga, y el valor cambia ±0,02 según las zonas que se tomen.

| | 1.3.1 | LRNet | Photon |
|---|---|---|---|
| Luz | 0,206 | −0,016 | **−0,076** |
| Rojo − verde | 0,083 | – | **0,076** |
| Azul − verde | 0,060 | – | **−0,013** |

**Color y tono contra el JPEG de 23 cámaras** (`versus.py`, medianas; quemado y negro, medias). Lo que hace una cámara es lo habitual, no la verdad.

| | cámaras | 1.3.1 | Photon |
|---|---|---|---|
| Brillo (ΔL*) | 0 | −8,2 | −1,9 |
| Contraste | 1 | 0,81 | 0,95 |
| Color (croma) | 1 | 0,69 | **1,01** |
| Desvío de tono | 0 | 4,9° | 3,6° |
| ΔE | 0 | 11,3 | **6,0** |
| Quemado | 0,36 % | 0,24 % | 0,56 % |

En la app, 1.3.1 además copiaba el brillo del visor, que acá no existe: con el brillo igualado su ΔE era 7,5 y su croma 0,82.

### 3.2 Sintéticos con verdad conocida

**Ocho fotos convertidas en ráfagas** (`scenes.py`, medias):

| | 1.3.1 | Photon |
|---|---|---|
| Luz, PSNR | 32,72 dB | 32,80 dB |
| Color, PSNR | 39,60 dB | **40,73 dB** |
| SSIM | 0,889 | 0,898 (calle de noche: 0,748 → **0,787**) |
| Textura conservada | **0,844** | 0,830 |

**Carta de laboratorio** (`compare.py`):

| | día | interior | noche | noche, 6 de 12 movidos |
|---|---|---|---|---|
| PSNR de luz | 34,5 → 34,4 | 33,1 → 32,9 | 30,7 → 30,3 | 29,7 → 29,1 |
| MTF50 | 0,49 → 0,49 | 0,45 → 0,44 | 0,41 → 0,39 | 0,34 → 0,33 |
| Textura | 0,92 → 0,92 | 0,88 → 0,87 | 0,80 → 0,76 | 0,71 → 0,68 |
| Texto de poco contraste | 0,98 → 0,97 | 0,94 → 0,93 | 0,81 → 0,77 | 0,77 → 0,72 |
| Halo, % | 2,96 → 3,04 | 3,21 → 3,49 | 7,09 → 4,65 | 1,02 → 2,48 |
| Ruido de luz | 0,15 → 0,17 | 0,31 → 0,34 | 1,02 → 0,82 | 1,13 → 0,82 |
| Ruido de color | 0,38 → 0,62 | 0,78 → 0,62 | 2,01 → 0,86 | 2,22 → 1,01 |
| ΔE | 0,09 → 0,08 | 0,30 → 0,29 | 0,82 → 0,76 | 0,96 → 1,02 |
| Fantasmas (algo que pasa), % | 2,50 → 2,63 | | | |

**Dónde empeoró.** En la carta nocturna simulada el motor viejo conserva más detalle de luz (hasta 0,6 dB y 5 puntos de textura): su método explota bordes simples repetidos y el ruido simulado, que es fino e independiente. En el RAW real ese mismo método dejaba las manchas. Se eligió por el RAW real; si las fotos del 12T Pro muestran lo contrario, se revisa.

**Cuántos cuadros hacen falta** (PSNR de luz):

| | 3 | 5 | 7 | 9 | 1 solo |
|---|---|---|---|---|---|
| Ciudad de día | 35,1 | 35,6 | 35,7 | 35,8 | 33,9 |
| Musgo de día | 37,6 | 38,5 | 38,6 | 38,9 | 35,1 |
| Calle de noche | 26,2 | 27,1 | 27,7 | 28,3 | 23,5 |

La ráfaga ganó al cuadro solo en las ocho escenas quietas. Donde algo se movió, cada zona usa solo los cuadros que coinciden.

### 3.3 Costo (PC de 2 núcleos, 13 MP; no predice el teléfono)

| Cuadros | 1.3.1 | Photon |
|---|---|---|
| 1 | 4,2 s · 281 MB | 6,2 s · 198 MB |
| 5 | 7,6 s · 413 MB | 9,2 s · 312 MB |
| 7 | 9,3 s · 470 MB | 10,4 s · 368 MB |
| 10 | 11,7 s · 554 MB | 12,3 s · 451 MB |

Una foto de día usaba 7 cuadros y ahora 5: **9,3 s y 470 MB → 9,2 s y 312 MB**. Con un solo cuadro tarda más, porque el limpiador nuevo cuesta más que el viejo.
Cada hilo de trabajo suma unos 20 MB (antes 26 a 30). El teléfono usa de 6 a 8 hilos y esta PC, 2: en el teléfono el total será mayor en las dos versiones.

### 3.4 Emulador

Corrida 67 (Android 15), lanzada sobre el código final. **Al escribir esto no se había leído su resultado: no hay nada que informar.**
Lo último que se sabe del emulador es de 1.3.0, con 5 fallas en los motores y la barra que acá se retiraron.
El emulador dice si la app funciona y guarda archivos válidos; no dice nada de la calidad de las fotos.

### 3.5 Xiaomi 12T Pro

**Sin datos.** Ver §6.

### 3.6 Pruebas automáticas

| Prueba | Resultado |
|---|---|
| Motor, 83 pruebas | pasan |
| Motor con ASan + UBSan, 83 pruebas | pasan |
| Motor con ThreadSanitizer, 83 pruebas | **no terminaron** en el límite de 10 minutos: no cuentan como pasadas |
| ThreadSanitizer, tres revelados completos (noche, ×2, contraluz) | terminaron sin avisos |
| Kotlin en la PC, 76 pruebas | pasan |
| CI: compilación, firma y 211 pruebas | pasó la corrida 63, sobre una versión anterior de esta rama. La 67, sobre el código final, sin leer |

### No medido

- **LPIPS:** necesita los pesos de una red que este entorno no puede descargar.
- **Temperatura, batería y tiempo real en el teléfono:** solo con el teléfono (*Diagnóstico › Medir todo*).

## 4. Herramientas

| Dónde | Qué |
|---|---|
| App › *Diagnóstico › Guardar RAW y etapas del revelado* | cada foto deja en Descargas un zip con el RAW del centro de todos los cuadros y seis imágenes: un cuadro, fusión, sin ruido, nitidez, final, y la final con la matriz de color del procesador de Xiaomi |
| App › *Diagnóstico › Comparar con Xiaomi* | la misma escena por LR y por cada camino que el teléfono abre a otras apps |
| `stages.py` | las etapas lado a lado, en la PC |
| `real_check.cpp` | mide un RAW real sin conocer la verdad |
| `versus.py`, `learn_look.py` | contra cámaras reales; de dónde sale la curva |
| `scenes.py`, `compare.py` | escenas y carta con verdad conocida |

## 5. Límites conocidos

- La matriz de color de fábrica es la fuente principal; si Xiaomi publica una mala, el color saldrá mal. El historial de cada foto dice cuál se usó y cuánto color da la otra.
- El medidor de movimiento no ve nada en paredes lisas, y algo muy lento puede escaparse.
- Con ISO alto para congelar movimiento hay más grano: es la elección pedida (nítida antes que limpia).
- Live de noche usa las exposiciones del visor para no cortar el video: sale con más ruido que la foto fija.
- 50 y 200 MP nativos siguen sin comprobarse en este teléfono.

## 6. Prueba en el 12T Pro

1. Instalar el APK (queda junto a la versión anterior) y dar los permisos.
2. Las mismas escenas con LR Photon y con Xiaomi Camera, sin mover el teléfono: calle de noche, interior con lámparas, contraluz, vegetación de día, una persona, algo que se mueve.
3. *Diagnóstico › Guardar RAW y etapas*: una foto de noche y una de día. Son dos zip en Descargas › LR Camera.
4. *Diagnóstico › Medir todo* y *Compartir informe completo*.

Con eso se puede decir, con datos, qué mejoró y qué no.
Si algo falla, desinstalar LR Photon no toca la LR Camera anterior ni las fotos guardadas.

## 7. Fuentes

Ideas publicadas; el código es propio.

- Hasinoff y otros, *Burst photography for high dynamic range and low-light imaging* (HDR+), 2016; y su conjunto de datos, CC BY-SA.
- Liba y otros, *Handheld Mobile Photography in Very Low Light* (Night Sight), 2019: exposición según movimiento.
- Wronski y otros, *Handheld Multi-Frame Super-Resolution*, 2019: fusión por núcleos.
- Dabov y otros, *BM3D*, 2007: dos pasadas con filtro de Wiener en el dominio transformado.
- Mertens y otros, *Exposure Fusion*, 2007.
- Adobe, *Digital Negative Specification*, cap. 6: color a partir de la calibración.
