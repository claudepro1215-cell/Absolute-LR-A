# Problemas, límites y próximos pasos

## Estado de verificación

- **Todo compila en CI** desde la compilación #2; la #5 en adelante firma con la clave
  de CI estable. 77 tests unitarios aprobados.
- **Sin mediciones en el dispositivo todavía.** Nada está declarado optimizado. Los
  comandos de medición están en `BUILD.md §6`.
- Historial de compilaciones: #1 falló solo la verificación de firma (patrón de
  `apksigner`); #3 falló por un import (`animateColorAsState`); #2, #4 y #5 verdes.
  #2 y #4 usaron claves descartables: sus APK no actualizan a los nuevos.

## Límites conocidos por componente

**LR Launcher v0.2**
- Hecho: dock (4), carpetas (crear, renombrar, sacar, desarmar), cajón A–Z con índice
  lateral y vibración por letra, búsqueda sin acentos, forma de ícono LR o del sistema,
  columnas 4/5, nombres on/off, próxima alarma, deslizar hacia abajo para buscar,
  menú de inicio (personalizar, fondo, LR Center, ajustes).
- Falta: reordenar arrastrando, widgets, varias páginas, desenfoque del fondo.
- Gesto hacia abajo no abre notificaciones (requiere API oculta): por eso abre la búsqueda.
- Recientes y la animación de volver al inicio dependen del launcher del sistema
  (`RESEARCH.md §4`). En HyperOS, ponerlo como inicio predeterminado desactiva los
  gestos de navegación.

**LR Center v0.2**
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
