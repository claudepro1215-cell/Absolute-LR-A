# Problemas, límites y próximos pasos

## Estado de verificación (leer primero)

- **Lógica pura: compilada y probada localmente** con Kotlin 2.0.21 + JUnit 4.13.2:
  `AppSearch`, `Parsers`, `Reading`, `Optics`, `MotionPhoto`, `UltraResolution` (44 tests).
  Además hay tests de lógica de pins, del cajón y del historial de LR Center que corren
  en CI (dependen de clases Android).
- **Código Android/Compose: sin compilar todavía.** Mi entorno no tiene acceso al
  Android SDK ni a Maven/Google, así que la primera corrida de GitHub Actions es la
  verificación real. Revisé APIs e imports a mano, pero puede haber errores. Si falla,
  pasame el log de la corrida y lo corrijo.
- Ninguna medición de rendimiento todavía: no hay números hasta que corran en el
  teléfono (ver `BUILD.md §4`).

## Límites conocidos por componente

**LR Launcher v0.1**
- Sin widgets, carpetas ni gestos configurables (ver próximos pasos).
- Gesto hacia abajo en el inicio no abre las notificaciones (requiere API oculta).
- Recientes y animación de volver al inicio dependen del launcher del sistema
  (`RESEARCH.md §4`).
- En HyperOS, ponerlo como inicio predeterminado desactiva los gestos de navegación.
- Inicio: máximo 20 apps fijadas (5 × 4), una sola página.

**LR Center v0.1**
- Sin uso de CPU, frecuencia/carga de GPU ni, probablemente, zonas térmicas: Android
  los bloquea a apps sin root. Se muestran como "No disponible" con el motivo.
- El signo y la unidad de la corriente de batería dependen del driver: hay que
  validarlos en diting (cargando debería dar positivo).
- Historial solo en memoria (5 min).
- Sin lista de apps activas (requiere permiso de estadísticas de uso; viene en v0.2).

**LR Camera Probe v0.2**
- Lee capacidades, claves de vendor y códecs; no hace capturas ni compara calidad.
- `getprop` de `vendor.camera.aux.packagelist` puede salir "no legible" por SELinux.

## Próximos pasos (en orden)

1. Primera corrida de CI y corrección de errores de compilación.
2. Probar las tres apps en HyperOS, anotar mediciones base y mandarme el JSON del
   Camera Probe.
3. LR Launcher v0.2: carpetas, widgets (`AppWidgetHost`), ajustes de gestos y grilla.
4. LR Center v0.2: apps activas por consumo (`UsageStatsManager`), tiles de Ajustes
   rápidos (inicio de LR Control).
5. Decidir el **helper con root opcional** para LR Center/Gaming (lectura de GPU,
   zonas térmicas, frame times de SurfaceFlinger), con permisos mínimos y apagable.
6. LR Gaming v0.1 sobre `core/sysinfo` + helper.
7. Fase 1 del plan (flashear LineageOS 24.0) **solo con tu autorización explícita**.
8. LR Camera v0.1 según el JSON del Probe (ver `CAMERA.md §6`).

## Mediciones

| Fecha | ROM | App | Métrica | Valor |
|---|---|---|---|---|
| — | — | — | — | (pendiente) |
