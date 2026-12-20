# Investigación técnica — Fase 2 (20-dic-2026)

Etiquetas: **[confirmado]** visto en fuente primaria (código o anuncio oficial) ·
**[en el árbol]** el código lo incluye, pero nadie lo probó en tu teléfono todavía ·
**[sin verificar]** hipótesis o fuente secundaria.

## 1. LineageOS 24.0 vs 23.2 → 24.0

- **[confirmado]** LineageOS 24.0 (Android 17) se anunció el 11-oct-2026 en el
  Changelog 32. Según el equipo, llegó a paridad de funciones y estabilidad con 23.2.
- **[confirmado]** El repo oficial de diting tiene rama `lineage-24.0`. Su último commit
  (31-oct-2026, ArianK16a) actualiza blobs y firmware desde **OS3.0.7.0.VLFMIXM**,
  exactamente el firmware que ya tiene tu teléfono.
- **[confirmado]** En esa rama hay correcciones propias de diting posteriores al
  lanzamiento (p. ej. audio VoIP que sonaba por el auricular con el altavoz activo,
  26-oct-2026).
- **[sin verificar]** Una tabla de prensa lista SM8450 (kernel 5.10) como soportado
  hasta Android 17. Es coherente con que exista la rama 24.0 de diting y del kernel.
- Si usás GApps: hay que instalar un paquete de Android 17 antes del primer arranque.

**Decisión:** 24.0. 23.2 no aporta nada que 24.0 no tenga y va a dejar de recibir
cambios antes.

## 2. Qué incluye el árbol de diting (lineage-24.0)

diting hereda casi todo de `android_device_xiaomi_sm8450-common`. Revisado en `common.mk`:

| Área | Componente en el árbol | Estado |
|---|---|---|
| Power HAL | `android.hardware.power-service-qti` + `powerhint.xml` de *taro* | [en el árbol] |
| Thermal HAL | `android.hardware.thermal-service.qti` | [en el árbol] |
| Pantalla | Composer y allocator de QTI (display de sm8450) | [en el árbol] |
| Cámara | Permisos `camera.full` y `camera.raw`, overlay `ApertureResDiting` | [en el árbol] |
| Huella | `biometrics.fingerprint-service.xiaomi`, UDFPS | [en el árbol] |
| IR | `android.hardware.ir-service.lineage` + feature `consumerir` | [en el árbol] |
| NFC | `android.hardware.nfc-service.nxp` | [en el árbol] |
| IMS / VoLTE | `ims-ext-common`, feature `telephony.ims` | [en el árbol] · funcionamiento con tu operador [sin verificar] |
| USB | HAL USB y gadget de QTI | [en el árbol] |
| Carga | Lineage Health con control de carga, **sin** bypass | [en el árbol] |
| Vibración | `qti_vibrator` con librería de efectos de Xiaomi | [en el árbol] |
| Audio | Configuración propia de diting (mixer paths, resource manager) | [en el árbol] |

Nada de esto está **probado en tu unidad** todavía. Eso es la Fase 1 (flasheo), que
según tu instrucción no se hace en esta fase.

## 3. Qué se puede cambiar y desde qué capa

| Objetivo | App normal | Overlay (RRO) / módulo root | Parche a la ROM |
|---|---|---|---|
| Launcher propio | ✔ (hecho) | Ser proveedor de Recientes: módulo tipo QuickSwitch | ✔ integrado con Quickstep |
| Tiles de Ajustes rápidos | ✔ `TileService` | — | — |
| Rediseñar panel de notificaciones/QS | ✘ | parcial (colores, radios) | ✔ SystemUI |
| Páginas nuevas en Ajustes | ✘ (solo app aparte) | ✘ | ✔ Settings de Lineage |
| Colores/radios/fuentes de todo el sistema | ✘ | ✔ RRO de `framework-res` | ✔ |
| Sugerencias de rendimiento | ✔ ADPF, solo hilos propios | — | ✔ `powerhint.xml`, servicio LR |
| Perfiles globales CPU/GPU | ✘ | ✔ sysfs con root | ✔ Power HAL / init |
| LMKD / ZRAM | ✘ | ✔ props | ✔ |
| Frecuencia de refresco global | ✘ (solo la propia ventana) | vía adb/root | ✔ |
| FPS de otra app (LR Gaming) | ✘ | ✔ con root (SurfaceFlinger) | ✔ servicio de sistema |

## 4. Launcher: límites de ser una app de terceros

- **[confirmado, documentación de Lawnchair]** Android da privilegios especiales al
  launcher del sistema para las animaciones de inicio y Recientes; con un launcher de
  terceros esa integración es menos fiable.
- **[fuente secundaria]** Xiaomi desactiva los gestos de navegación si usás un launcher
  de terceros. Afecta las pruebas en HyperOS, no en LineageOS.
- **[confirmado, repo QuickSwitch]** Existe un módulo Magisk que permite que otro
  launcher acceda a las APIs de Recientes (Quickstep). Es la vía intermedia si
  quisiéramos LR Launcher como proveedor de Recientes antes de tener ROM propia.

**Conclusión:** la UI, la búsqueda y la gestión de apps se construyen ahora como app.
La integración de Recientes y del gesto de inicio se hace en la ROM, sobre Quickstep.

## 5. Cámara: cámaras auxiliares ocultas

- **[confirmado, commits CAF/LineageOS]** En builds Qualcomm, la propiedad
  `vendor.camera.aux.packagelist` decide qué apps ven las cámaras "auxiliares"
  (gran angular, macro). Las demás apps solo ven la principal y la frontal. En
  LineageOS, si la lista está vacía, todas las apps las ven.
- **[confirmado, wiki LineageOS]** LineageOS tiene una página de *quirks* para cámaras
  auxiliares en dispositivos donde sus builds no las soportan.
- **[en el árbol]** diting incluye un overlay de configuración para Aperture
  (`ApertureResDiting`).
- **[sin verificar]** Qué ve una app de terceros en diting (HyperOS y Lineage): lo
  responde **LR Camera Probe**. Por eso el prototipo de cámara espera a ese reporte.

## 6. Rendimiento: método

Cadena de un fotograma: VSync → hilo UI (input, animación, layout) → RenderThread
(HWUI arma comandos GPU) → BufferQueue → SurfaceFlinger → HWC → panel. A 120 Hz el
presupuesto es 8,33 ms por etapa. Fuentes típicas de tirones: trabajo en el hilo UI
que supera el presupuesto, subida de frecuencia de CPU lenta tras estar en reposo,
esperas de GPU en RenderThread, fotogramas que SurfaceFlinger no compone a tiempo, y
throttling térmico.

Palancas que usaremos, en orden: (1) que nuestras apps no generen trabajo innecesario
(ya aplicado en el launcher: el arrastre solo toca la fase de dibujo); (2) ADPF en
hilos propios; (3) en la ROM, *boosts* del Power HAL y política de refresco; (4) ajustes
de kernel solo si las trazas muestran el cuello de botella. Todo se valida con Perfetto
(FrameTimeline) antes y después.

## Fuentes consultadas

- [LineageOS 24 launches based on Android 17 (9to5Google)](https://9to5google.com/2026/10/12/lineageos-24-launches-based-on-android-17-with-app-redesigns-and-simple-flash-tool/)
- [LineageOS 24.0 ready for initial rollout (Android Authority)](https://androidauthority.com/lineageos-24-android-17-3721683)
- [LineageOS 24.0 + kernels por SoC (AndroidSage)](https://www.androidsage.com/2026/10/12/lineageos-24-released-based-on-android-17-in-browser-webusb-flashing-canvas-photo-editor-and-kernel-overhauls/)
- [LineageOS 24 Android 17 released — GApps (thecustomrom.com)](https://thecustomrom.com/news/lineageos-24-android-17-released)
- [android_device_xiaomi_diting, rama lineage-24.0](https://github.com/LineageOS/android_device_xiaomi_diting/tree/lineage-24.0)
- [Commit: blobs y firmware desde OS3.0.7.0.VLFMIXM](https://github.com/LineageOS/android_device_xiaomi_diting/commit/df3359b06b4163d2ebf9013c6f0927a5251c4087)
- [Commit: audio VoIP en diting](https://github.com/LineageOS/android_device_xiaomi_diting/commit/2916c847dec12f7fe53c07e701a1c38a78cc2f15)
- [android_device_xiaomi_sm8450-common, rama lineage-24.0](https://github.com/LineageOS/android_device_xiaomi_sm8450-common/tree/lineage-24.0)
- [Lawnchair: gesture navigation issues](https://docs.lawnchair.app/troubleshooting/gesture-navigation-issues)
- [Android Police vía Yahoo: launchers de terceros y Xiaomi](https://tech.yahoo.com/phones/articles/third-party-android-launcher-developers-114916525.html)
- [QuickSwitch (módulo Magisk)](https://github.com/furopi/QuickSwitch)
- [Commit CAF/LineageOS: exponer cámaras aux por lista de paquetes](https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/364462f9631d767f07f665073596778c65987855)
- [LineageOS issue: aux cameras y vendor.camera.aux.packagelist](https://gitlab.com/LineageOS/issues/android/-/issues/3849)
- [LineageOS wiki: Quirks — cámaras auxiliares](https://wiki.lineageos.org/quirks/aux_cameras)
