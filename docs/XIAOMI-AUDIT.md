# Xiaomi Camera: auditoría y arquitectura elegida

Fuente: el APK que aportó el dueño del teléfono (`com.android.camera` 5.3.001580.0), leído con `tools/apk-audit/audit.py`: manifiesto,
firma, bibliotecas y tablas de nombres. **No se decompiló** y no hay código, modelos ni recursos de Xiaomi en este repositorio.
Listado completo: [lab/xiaomi-camera-5.3.md](lab/xiaomi-camera-5.3.md).

Cada afirmación dice de dónde sale: **[visto]** en el APK, **[deducido]** de nombres y dependencias, **[a medir]** en el 12T Pro.

## Quién hace el trabajo

| Capa | Qué hace | Evidencia |
|---|---|---|
| Aplicación (204 MB) | Interfaz, modos, marcas de agua, edición de video, documentos, órdenes a la cámara, guardado | [visto] sus bibliotecas grandes son de documentos, códigos QR, reproducción y voz; ninguna es de fusión nocturna, HDR ni remosaico |
| Bibliotecas de Xiaomi en el sistema | Procesamiento de la foto: `libcamera_algoup_jni.xiaomi`, `libcamera_ispinterface_jni.xiaomi`, `libmialgo_*` | [visto] la app las pide y **no las trae** |
| Procesador de fotos del sistema (MIVI) | Fusiona y revela ráfagas en segundo plano | [deducido] claves `com.xiaomi.mivi2.*`, `xiaomi.algoup.*`, servicio `MIVIParallelService` |
| HAL de cámara y ISP Spectra | RAW → YUV, 3A, MFNR, HDR del sensor | [deducido] claves `org.codeaurora.qcamera3.*`, `com.qti.*`, `xiaomi.mfnr.*` |
| DSP e IA de Qualcomm | Modelos | [visto] pide `libSNPE` y `libcdsprpc` al sistema |

**Consecuencia: el APK no es el motor.** Copiarlo o modificarlo no se lleva la calidad: se lleva los botones.

## Por qué no se puede usar el APK como base

1. **Firma.** Está firmado por Xiaomi. Cambiarle un byte obliga a firmarlo con otra clave: Android no deja instalarlo sobre el original [visto].
2. **Permisos.** 12 de sus permisos son solo para apps del sistema (entre ellos `SYSTEM_CAMERA`) y 14 son de MIUI [visto]. Con otra firma los pierde.
3. **Derechos.** Redistribuir una versión modificada no está autorizado por Xiaomi.
4. Reemplazarlo dentro del sistema exige root o flashear, y arriesga la cámara que funciona. No se hace sin autorización.

La interfaz original, por lo mismo, solo puede vivir en la app original. LR conserva la suya y abre la de Xiaomi cuando conviene.

## Función por función

| Función | Dónde vive | Qué puede hacer LR |
|---|---|---|
| Foto diurna, HDR, noche | Sistema (MIVI, ISP) | Pedir la foto ya procesada: JPEG del sistema, modos de escena y extensiones de Camera2 (públicos) |
| 200 MP | Sensor + remosaico del sistema (`quadra_cfa`, `com.xiaomi.qcfa.*`) | Explorador del sensor; si el sistema no se lo da a LR, abrir Xiaomi Camera |
| Superresolución y zoom | Sistema (`xiaomi.superResolution`, `.sat.`) | El JPEG del sistema puede traerla [a medir]; multicuadro propio |
| Retrato | Sistema | Extensión pública (ya estaba en LR) |
| Live | La app arma el archivo: JPEG + MP4 con metadatos Motion Photo, **los mismos que usa LR** [visto: `composeLiveShotPicture`, `GCamera:MicroVideo`] | Live de LR, ahora también con la foto procesada por el teléfono |
| Video 4K 60, estabilización | HAL y codificador | Camera2 + codificador por hardware (ya estaba) |
| Foto de apps de terceros | Hay una clave `com.xiaomi.mivi2.miui3rd` [visto] | Podría significar que MIVI también procesa las fotos de otras apps [a medir con *Comparar motores*] |

## Matriz de arquitecturas

De 1 (mal) a 5 (bien). Es un juicio técnico, no una medición.

| | A. Xiaomi extendida | B. Derivada del APK | C. Híbrida | D. Complementaria | **E. Motor híbrido** |
|---|---|---|---|---|---|
| Calidad posible | 5 | 2: pierde el acceso al sistema | 4 | 4 | **5: la mejor de las dos por modo** |
| Compatibilidad | 1: exige root | 1 | 4 | 5 | **4** |
| Conserva las funciones originales | 3 | 1 | 4 | 5 | **5: la original queda intacta** |
| Complejidad | 1 | 1 | 3 | 5 | **3** |
| Mantenimiento | 1 | 1 | 4 | 5 | **4** |
| Riesgo de regresiones | 1 | 1 | 4 | 5 | **4** |
| Evolución | 2 | 2 | 4 | 3 | **5** |

**Elegida: E, con la D como red.** LR elige por modo entre su motor y el del teléfono, y lo que solo sabe hacer Xiaomi Camera se hace ahí.
Qué motor gana en cada modo **no está decidido**: lo decide *Comparar motores* en el 12T Pro.

## Qué se agregó

| Función | Investigada | Implementada | Compilada | Emulador | Hardware real |
|---|---|---|---|---|---|
| Motor «Del teléfono» en Foto, HDR, Noche, Detalle y Live | sí | sí | sí | Foto sí; HDR, Noche, Detalle y Live no | no |
| Live con la foto procesada por el teléfono | sí | sí | sí | no | no |
| *Comparar motores* (LR, sistema, extensiones; fotos + medidas) | sí | sí | sí | sí (ese equipo no ofrece extensiones ni claves de fabricante) | no |
| Mapa de parámetros del fabricante que el teléfono muestra a LR | sí | sí | sí | sí (ese equipo no ofrece extensiones ni claves de fabricante) | no |
| Abrir Xiaomi Camera desde 200 MP y ver sus fotos al volver | sí | sí | sí | no se puede: el emulador no la tiene | no |
| Galería con las fotos de Xiaomi | sí | sí | sí | no se puede | no |
| `tools/apk-audit` | sí | sí | probada con este APK | – | – |

## Qué se conserva

Todo lo de LR 1.1 sigue igual con el motor LR, que es el que viene elegido. Xiaomi Camera no se toca: 200 MP, ultra gran angular, todos sus modos,
su galería y sus metadatos siguen como están.

## Límites encontrados

- No se puede agregar una función (por ejemplo, el Live de LR) **dentro** de Xiaomi Camera sin modificarla.
- Dos apps no pueden usar la cámara a la vez: LR no puede grabar el movimiento mientras Xiaomi Camera saca la foto.
- LR no se identifica como Xiaomi Camera para recibir su trato. Si el sistema reserva algo a su propia app, LR no lo tiene.
- Las extensiones de Camera2 dependen de que Xiaomi las haya publicado en este modelo [a medir].

## Instalar y volver atrás

- El APK experimental se instala encima de la 1.1, con la misma firma.
- Para volver al comportamiento anterior sin desinstalar: Motor → LR Fusion.
- Para volver a la 1.1: desinstalar e instalar `LR-Camera-ci56.apk`. Las fotos quedan; los ajustes no.
- Código: rama `rebirth-1`. `main` sigue en la 1.1 (`b5869b3`). El APK experimental sale en la publicación «Experimental» de GitHub.
