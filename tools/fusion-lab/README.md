# Laboratorio del motor de fotos

El motor de la cámara (`apps/camera/src/main/cpp/fusion`) no depende de Android: acá se prueba y se mide en una PC.

| Archivo | Para qué |
|---|---|
| `run.sh` | Compila y corre las 83 pruebas automáticas. `SAN=1` agrega ASan+UBSan, `TSAN=1` ThreadSanitizer |
| `simulate.py` | Convierte una foto en una ráfaga RAW con verdad conocida: lente, pulso, Bayer, 10 bits, ruido, exposiciones |
| `fusion_cli.cpp` | Revela una ráfaga simulada con cualquier ajuste |
| `replay.cpp` | Vuelve a revelar una ráfaga del teléfono (`.raw` + `.json`: el zip de *Guardar RAW y etapas del revelado*, descomprimido), con los mismos parámetros o cambiándolos |
| `compare.py` | Compara versiones del motor con las mismas ráfagas: MTF, textura, texto, halos, ruido, color, fantasmas, tiempo y memoria. `python3 compare.py CARPETA 1.0=binario 1.1=binario` |
| `chart.py` | La carta que usa `compare.py` |
| `score.py` | PSNR, SSIM, GMSD y detalle contra la verdad (alineando primero: el motor elige su cuadro de referencia) |
| `dng2burst.py`, `raw2burst.py` | RAW reales a ráfagas del laboratorio: una serie de DNG, o el RAW de una cámara con el JPEG que ella hizo |
| `real_check.cpp` | Mide un RAW real sin conocer la verdad: limpia una mitad de la ráfaga y la compara con la otra |
| `versus.py` | Color, tono y exposición contra el JPEG de cámaras reales |
| `learn_look.py` | De dónde salen la curva y la cantidad de color del motor |
| `scenes.py` | Fotos convertidas en ráfagas: PSNR de luz y color, SSIM y textura |
| `stages.py` | El RAW y cada etapa del revelado, lado a lado |

```sh
g++ -std=c++17 -O3 -march=native -ffast-math -DLRF_LAB -pthread fusion_cli.cpp ../../apps/camera/src/main/cpp/fusion/*.cpp -o fusion_cli
python3 simulate.py foto.jpg rafaga --w 768 --h 576 --frames 10x1 --S 0.0025 --O 3e-5 --bright 0.12
./fusion_cli rafaga salida.ppm hdr=0 regions=0
python3 score.py rafaga salida.ppm
```

`fusion_cli` también puede arruinar la ráfaga a propósito para ver cómo se defiende el motor: `noise=4` (ruido mal
declarado), `everr=0.05` (exposiciones inexactas), `flick=0.06` (lámparas que parpadean), `hot=300` (píxeles calientes), `black=1` (negro del sensor corrido; se puede medir si la
ráfaga tiene un cuadro corto: `--frames 11x1,1x0.25`).

Las fotos y los RAW no se incluyen: tienen sus propias licencias. La ráfaga nocturna real es del conjunto HDR+ de Google (CC BY-SA).
Un resultado simulado dice cuánto se acerca el motor a una verdad conocida; uno con el RAW de otro teléfono, que funciona con ruido de verdad.
Ninguno reemplaza a las fotos del teléfono para el que es.
