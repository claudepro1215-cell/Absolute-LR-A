# Problemas, límites y próximos pasos

## Estado de verificación

- **Todo compila en CI** y se firma con la misma clave desde la compilación #5.
- **LR Camera 1.0:** probada en el laboratorio del motor (escenas simuladas) y en un emulador con cámara sintética.
  **Sin pruebas en el 12T Pro**: calidad real, velocidad, temperatura, 50 y 200 MP nativos y video a 60 están por
  comprobar. Qué se midió y qué no: [`CAMERA-QUALITY.md`](CAMERA-QUALITY.md).
- **LR Launcher 1.2:** pruebas unitarias y capturas de cada pantalla en CI. Sin mediciones de fluidez en el teléfono.
- **LR Center y LR Camera Probe 0.2:** compilan y pasan sus pruebas unitarias. Sin mediciones.

## Límites conocidos por componente

**LR Camera 1.0**
- 200 MP no está habilitado: hace falta una captura auténtica en el teléfono (*Diagnóstico → Explorar sensor*).
  «50 MP» combina 14 cuadros y no es una captura nativa.
- 4K a 60, 8K y HDR de video dependen de lo que HyperOS le ofrezca a una app común. La estabilización es la del sistema.
- El Retrato usa la extensión de Xiaomi mediante CameraX y no pasa por LR Fusion 2.
- Las Live Photos no llevan Ultra HDR, para no alterar la compatibilidad con WhatsApp.
- LRNet solo limpia ruido y desenfoque; en automático trabaja con poca luz.
- El ajuste de color y de piel se hizo sin fotos del HP1 real.

**LR Gaming 2.0**
- LR AI no se probó en el 12T Pro. Falta saber si HyperOS publica el sensor de carcasa, si deja leer la GPU por ADB y si aplica el
  límite de FPS en vivo (LR AI → Sensores lo dice). Los umbrales salen de una simulación: se ajustan con el informe del teléfono.
- Void ADB y LR AI ajustan lo mismo: no usarlos en la misma partida.
- Sin pruebas en el 12T Pro: fluidez del agujero, lectura de la GPU por ADB y respeto de los 120 Hz están por comprobar.
- FPS, uso de CPU y GPU, límite de FPS y resolución necesitan Shizuku, que sin root se inicia de nuevo tras cada reinicio.
- Los modos de juego solo funcionan en apps declaradas como juego.
- La tarjeta de LR Gaming en LR Launcher sigue con la marca anterior y no abre la app.

**LR Launcher 1.2**
- Recientes y la animación de volver al inicio dependen del launcher del sistema (`RESEARCH.md §4`). En HyperOS,
  elegirlo como inicio predeterminado desactiva los gestos de navegación.

**LR Center 0.2**
- Sin uso de CPU, frecuencia ni carga de GPU ni, probablemente, zonas térmicas: Android los bloquea a apps sin root.
  Se muestran como «No disponible» con el motivo.
- El signo y la unidad de la corriente de batería dependen del controlador: falta validarlos en diting.
- Historial solo en memoria (5 min).

**LR Camera Probe 0.2**
- Reemplazado por el explorador de LR Camera, que además prueba capturas reales.

**Firma**
- La clave de CI vive en la caché privada de GitHub Actions. Si el repo pasa 7 días sin compilar, se pierde y hay que
  desinstalar las apps una vez. Cómo pasar a una clave propia en GitHub Secrets: [`BUILD.md §3`](BUILD.md).

## Próximos pasos (en orden)

1. Instalar LR Camera 1.0 en el teléfono, correr *Explorar sensor* y *Medir todo* (con la prueba de resistencia) y
   compartir el diagnóstico, que ya los incluye.
2. Comparar con Xiaomi Camera las mismas escenas (*Galería → Comparar*) y, para las que salgan peor, repetir la foto
   con *Diagnóstico → Guardar muestras RAW*: con esos cuadros se ajusta el motor sobre datos reales del sensor.
3. Decidir 50 y 200 MP según el informe del explorador.
4. LR Center: apps activas por consumo (`UsageStatsManager`) y tiles de Ajustes rápidos.
5. LR Center: usar el enlace por ADB de LR Gaming para CPU, GPU y temperaturas, en lugar de un helper con root.
6. LR Gaming: tres sesiones de 15 minutos del mismo juego en el teléfono, crear el informe de LR AI y ajustar con esos datos.
7. Fase 1 del plan (flashear LineageOS 24.0) **solo con autorización explícita**.

## Mediciones

| Fecha | ROM | App | Métrica | Valor |
|---|---|---|---|---|
| — | — | — | — | (pendiente: informe de *Medir todo* en el teléfono) |
