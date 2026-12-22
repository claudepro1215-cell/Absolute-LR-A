# LR Camera 1.1: auditoría del recorrido de una foto

Qué se pierde en cada paso, medido apagando ese paso en el laboratorio (`tools/fusion-lab/compare.py`, carta simulada con verdad
conocida). **Todo lo que sigue es simulación, salvo donde se dice otra cosa. Nada de esto prueba cómo salen las fotos del 12T Pro.**

## Dónde se pierde la información

| Paso | Qué se encontró | Qué se hizo |
|---|---|---|
| Sensor → RAW | Sin pérdida propia. De noche, la exposición larga mueve a las personas | Con caras o selfie: cuadros de 1/8 s (Noche) o 1/20 s (Auto) como máximo, y más cuadros |
| Selección de cuadros | **La mayor pérdida.** Cada cuadro pesaba por ruido y movimiento, no por nitidez. Con 6 de 12 movidos la textura caía de 0,79 a 0,51 | Peso por zona de 32 px según el contraste fino que conservó cada cuadro (`quality.cpp`) |
| Alineación | Error mediano 0,03 px (0,08 con obturador rodante). No es un límite | Sin cambios |
| Fusión y demosaico | Con mucha luz, 8 cuadros daban menos textura que uno (0,915 contra 0,976) | Núcleo más corto a lo largo de los bordes. Mejora parte; queda diferencia |
| Ruido | De noche borra textura de bajo contraste (0,61 → 0,36). La fuerza se decidía por bloque entero | Fuerza por píxel, según la textura que muestran todos los cuadros juntos |
| Nitidez | Halo de 9,6 % en bordes fuertes | Límite solo en bordes aislados; las líneas finas y la textura lo conservan. Halo: 3 % |
| Exposición y tono | La foto iguala el brillo del visor con menos de 7 % de error | Natural abre menos las sombras; a una cara a contraluz se le da hasta 0,6 EV, solo ahí |
| Color | Natural era un Vivid más flojo: empujaba rojos, verdes y azules | Natural no empuja ningún tono. Auto va de uno a otro según la escena |
| JPEG | 96 %, 4:4:4, Display P3 y mapa Ultra HDR. No es un límite | Sin cambios |

## Qué se probó y se descartó

- **Segunda pasada en frecuencia (DCT + Wiener)** para el ruido: igual que bajar la fuerza, con más costo.
- **Núcleo de fusión más angosto** (0,32 y 0,27 px): más nítido en la carta, pero hasta 0,9 dB peor en fotos.
- **Más peso al cuadro de referencia con mucha luz**: +0,2 dB en la carta, pero entre −0,12 y +0,09 en fotos. No es una mejora segura.
- **Doble resolución (50 MP y zoom)**: seis combinaciones de núcleo y nitidez, ninguna mejor que la actual en todas las escenas. Queda igual que en la 1.0.
- **Motor completo en la GPU (Vulkan/OpenCL)**: no se hizo. La red ya elige entre CPU y GPU midiendo. Pasar el resto solo se
  justifica con los tiempos reales del teléfono, que todavía no hay.
- **Reescribir el grabador con MediaCodec**: MediaRecorder ya usa el codificador por hardware; no resuelve una falta de cuadros de la cámara.

## 1.1 contra 1.0

Tabla completa: [lab/1.1-contra-1.0.md](lab/1.1-contra-1.0.md).

- **Mejoró:** ráfagas con cuadros movidos (+2 a +4,5 dB; textura 0,74 → 0,97 de día y 0,51 → 0,71 de noche), halos, texturas de bajo contraste con poca luz, ruido de color en interior.
- **Empeoró:** tiempo de revelado, cerca de 9 % más; nitidez de bordes de muy bajo contraste de noche (0,33 → 0,29); en fotos simuladas, −0,14 dB en una escena de flores (las otras siete, entre −0,04 y +0,16).
- **Igual:** memoria, fidelidad de color, fantasmas, texto, dientes en ráfagas limpias.
- **No se pudo comprobar:** fotos, video a 60 fps, temperatura, tiempos y cámara frontal en el Xiaomi 12T Pro; ráfagas RAW de un teléfono real.

## Video a 4K 60

La app no puede hacer que el sensor dé más cuadros de los que da, pero puede no estorbar y pedirlos bien:

- mide los cuadros reales a los 3 s y, si no llega al 95 %, prueba otra forma de pedirlos (propósito de cada flujo, visor en 720p). Se queda con la mejor y la recuerda;
- 97 Mbit/s en lugar de 81: cada cuadro recibe casi lo mismo que a 30 fps (el teléfono puede recortarlo a su máximo);
- mientras graba, el revelado de fotos usa solo dos núcleos;
- al terminar cuenta los cuadros del archivo. Si faltan, lo dice.

## Los cuatro niveles de prueba

1. **Sintéticas:** `compare.py` y las 78 pruebas del motor.
2. **RAW reales:** `compare.py --real CARPETA --replay …`. Hace falta una muestra del teléfono (Diagnóstico → Guardar muestras RAW).
3. **Emulador:** `tools/emulator/smoke.py`. Comprueba que funcione, no la calidad.
4. **Xiaomi 12T Pro:** Diagnóstico → Medir todo → Compartir informe completo.
