# LR Camera — calidad fotográfica (LR Fusion)

## Dónde se perdía calidad (v0.2)

| Modo | Qué guardaba | Problema |
|---|---|---|
| Foto | JPEG que el HAL de Xiaomi entrega a apps de terceros | Procesado "genérico" del sistema: reducción de ruido fuerte, sin la fusión multicuadro ni el color de Xiaomi Camera. Tono neutro → se ve pálido. |
| Noche / HDR | Cuadros YUV del flujo de análisis (calidad de vista previa) | Esos cuadros ya pasaron por el ISP en modo vista previa: menos detalle que una captura. |
| Detalle | Máxima resolución del JPEG del sistema | Misma limitación que Foto. |

La resolución útil del sensor para apps es la del modo agrupado (16 → 1) del HP1: ~12,5 MP. El RAW de ese modo
es Bayer real a esa resolución.

## Qué hace LR Fusion (v0.3)

Foto, Noche, HDR y Detalle se revelan desde **ráfagas RAW_SENSOR** (Camera2 directo; Live, Pro y Video siguen en CameraX):

1. **Exposición planificada** desde la AE de la vista previa: Foto −0,7 EV, HDR −1,7 EV (protege luces),
   Noche con exposiciones más largas (hasta 1/8 s) e ISO más bajo, Detalle con exposiciones cortas (≤ 1/60 s).
2. **Alineación** jerárquica por bloques (4 niveles) sobre gris de media resolución; desplazamientos en cuadros CFA completos.
3. **Fusión robusta en Bayer** con el modelo de ruido del sensor (`SENSOR_NOISE_PROFILE`): lo estático se promedia,
   lo que se movió queda del cuadro de referencia (sin fantasmas). Ventanas solapadas (sin costuras).
4. **Sombreado de lente** (`LENS_SHADING_CORRECTION_MAP`) y **balance de blancos** del propio cuadro.
5. **Demosaico propio**: verde direccional con pesos por gradiente, R/B por diferencias de color, mediana de croma contra color falso.
6. **Ruido**: filtro guiado en luma con épsilon según el ruido residual; croma solo donde el residuo se explica por ruido (Wiener).
7. **Color**: matriz de la cámara → Display P3 lineal (gama amplia); reconstrucción de luces quemadas hacia neutro.
8. **Tono**: fusión de dos exposiciones sintéticas en pirámide laplaciana (luces y sombras sin halos).
9. **Perfiles** en Oklab: Natural, **Vivid (predeterminado)**, Dynamic y Custom — vibrance, ajustes por tono
   (rojos, verdes, cian, azules), protección de piel, cielo más profundo, punto negro, curva S,
   mapeo de gama sin recortar colores.
10. **Enfoque** de radio chico con umbral de ruido y límite de halos; claridad local guiada (sin halos).
11. **Salida** JPEG Display P3 con EXIF real (ISO, obturación, número de cuadros, perfil, "sin IA").

## Resultados medidos (sintéticos, `tools/raw-tests`)

Ráfagas RAW generadas desde fotos reales (verdad conocida): viñeteo, matriz de color, ruido Poisson-Gauss,
temblor de mano con desplazamientos sub-píxel y un objeto en movimiento. Corren en cada CI con ASan + UBSan.

| Prueba | Revelado básico | LR Fusion |
|---|---|---|
| Sin ruido (demosaico + color) | 35,6 dB | **39,3 dB** |
| Día, 8 cuadros | 31,6 dB | **37,9 dB** (1 cuadro: 35,2) |
| Noche, 12 cuadros (SSIM) | 0,13 | **0,66** |
| Objeto en movimiento | — | sin fantasmas (36 dB en la zona) |
| Piel en Vivid | — | tono 56,0° → 55,3°, croma ×1,11 |

Esto valida el motor; **no** es la comparación con Xiaomi Camera, que requiere fotos del teléfono
(comparador en la app: Galería → Comparar; o `tools/compare/compare.py lr.jpg xiaomi.jpg salida/`).

## 200 MP / máxima resolución

Para pasar de 12,5 MP sin inventar píxeles, Android tiene que anunciar `ULTRA_HIGH_RESOLUTION_SENSOR` y dar tamaños
en `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION` (`SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION`). LR Camera lo lee y lo
muestra en Ajustes → Sensor (diagnóstico). Si no está anunciado, el acceso a 50/200 MP queda dentro de la cámara de
Xiaomi (IDs y parámetros propietarios ligados al paquete del sistema): no hay ruta para una app sin modificar el sistema.

## IA

Candidatas evaluadas para una etapa opcional y etiquetada: denoise neuronal tipo NAFNet (licencia MIT),
restauración/SR tipo SwinIR (Apache-2.0) y Real-ESRGAN (BSD-3; generativa: inventa textura → solo como opción marcada).
Decisión de esta versión: **sin IA**. La fusión RAW ya recupera detalle real; la IA se incorpora si las comparaciones con
fotos reales muestran un hueco que justifique el costo (y nunca presentada como dato del sensor).
