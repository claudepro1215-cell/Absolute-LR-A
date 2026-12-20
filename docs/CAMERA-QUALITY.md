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

## v0.4: fotos oscuras

Causa principal: el ISP subexpone el sensor y suma ganancia digital después del RAW
(`CONTROL_POST_RAW_SENSITIVITY_BOOST`). La vista previa ya la incluye; el RAW no. LR Fusion ahora la toma en cuenta
al planificar la ráfaga, y además:

- **exposición automática en el revelado**: media logarítmica ponderada al centro → objetivo por modo
  (Auto 0,20 · HDR 0,19 · Detalle 0,19 · Noche 0,13), acotada para no llevar a gris las escenas oscuras ni quemar
  la parte brillante (percentil 97 ≤ 0,9);
- **fusión de tres exposiciones**: la principal define los medios tonos; una corta solo rescata luces y una larga
  solo levanta sombras;
- **punto negro** más suave en los perfiles y Vivid más intenso;
- **compensación de exposición** visible: deslizar arriba/abajo en el visor.

Prueba de regresión: una ráfaga 4× subexpuesta vuelve al brillo del original (0,423 vs 0,455) y una bien expuesta
no queda más oscura.

## Xiaomi Camera (APK analizado)

- El procesamiento pesado (MIVI: HDR, Super Night, super resolución, MFNR) **no está en el APK**: el APK trae
  JNI y efectos; los algoritmos viven en bibliotecas del sistema/vendor que la app carga con acceso privilegiado.
- Parámetros de la cámara que usa (nombres de vendor tags): `com.xiaomi.qcfa.supported`,
  `com.xiaomi.qcfa.customSizes`, `com.xiaomi.qcfa.expectSize`, `xiaomi.remosaic.enabled`,
  `xiaomi.superResolution.enabled`, `xiaomi.hdr.sr.enabled`, `xiaomi.supernight.*`, `com.xiaomi.mivi2.sessionId`.
  Los de QCFA/remosaico son la ruta de 50/200 MP (remosaico del Quad Bayer del HP1).
- No se copia código, bibliotecas ni modelos de Xiaomi a LR Camera (son propietarios). Se usa lo que el sistema
  expone a cualquier app: vendor tags leídos/escritos por la API pública de Camera2 y CameraX Extensions
  (procesado OEM de Noche/HDR/Retrato), que LR Camera lista en Ajustes → Sensor.

## 200 MP / máxima resolución

Para pasar de 12,5 MP sin inventar píxeles, Android tiene que anunciar `ULTRA_HIGH_RESOLUTION_SENSOR` y dar tamaños
en `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION` (`SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION`). LR Camera lo lee y lo
muestra en Ajustes → Sensor (diagnóstico). Si no está anunciado, el acceso a 50/200 MP queda dentro de la cámara de
Xiaomi (IDs y parámetros propietarios ligados al paquete del sistema).

v0.4 agrega **Ajustes → Sensor → Probar 50/200 MP**: lee los vendor tags QCFA del HAL, toma el tamaño más grande que
publiquen, intenta una captura real con `xiaomi.remosaic.enabled` y reporta las dimensiones del archivo obtenido
(lo guarda en la galería para revisar el detalle). Si el sistema la rechaza, lo dice.

**Ruta de sistema (ABSOLUTE LR Mobile):** con LR Camera como app privilegiada de la ROM se puede incluir su paquete en
`vendor.camera.aux.packagelist` (cámaras auxiliares/ocultas) y concederle los permisos de sistema de cámara. Así el
HAL le daría las mismas rutas que a Xiaomi Camera. Requiere la ROM: no se hace sobre HyperOS de stock.

## Video 4K 60 fps

La estabilización activada en v0.2 forzaba 30 fps en 4K. Ahora: 60 fps por defecto si la cámara lo anuncia,
estabilización opcional (apagada) y, si la combinación es rechazada, vuelve a 30 fps y lo avisa. El visor muestra
los FPS reales medidos con los timestamps del sensor.

## IA

Candidatas evaluadas para una etapa opcional y etiquetada: denoise neuronal tipo NAFNet (licencia MIT),
restauración/SR tipo SwinIR (Apache-2.0) y Real-ESRGAN (BSD-3; generativa: inventa textura → solo como opción marcada).
Decisión de v0.3 y v0.4: **sin IA**. La fusión RAW ya recupera detalle real; la IA se incorpora si las comparaciones con
fotos reales muestran un hueco que justifique el costo (y nunca presentada como dato del sensor).
