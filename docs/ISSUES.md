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

**LR Gaming 3.0** (lista para validar en el teléfono: [`GAMING.md`](GAMING.md) §13 y §14)
- Nada se midió en el 12T Pro: ni FPS, ni temperatura, ni consumo. La Comparativa existe para eso.
- Falta saber si el teléfono acepta por ADB los ajustes propios de HyperOS (modo rendimiento, colores, gestos). La app lo comprueba y lo dice.
- FPS, memoria y casi todos los cambios necesitan Shizuku, que sin root se inicia de nuevo tras cada reinicio.
- Los modos de juego solo funcionan en apps declaradas como juego.
- Void ADB y LR AI ajustan lo mismo: no usarlos en la misma partida.
- LR System abre solo la versión definitiva, que hay que firmar con la clave de LR.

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
6. LR Gaming: hacer la Comparativa en el teléfono con un juego pesado, crear el informe de LR AI y ajustar con esos datos.
7. Fase 1 del plan (flashear LineageOS 24.0) **solo con autorización explícita**.

## Mediciones

| Fecha | ROM | App | Métrica | Valor |
|---|---|---|---|---|
| — | — | — | — | (pendiente: informe de *Medir todo* en el teléfono) |
