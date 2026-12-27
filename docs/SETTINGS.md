> **Reemplazada por LR Optimizer** ([`OPTIMIZER.md`](OPTIMIZER.md)). Todo lo que hacía está ahí, con el mismo motor de ajustes. Este documento queda por las
> decisiones que explica; el código de aquella app, su CI y sus pruebas están en la rama `settings-1`.

# LR Settings — etapa 1 (0.1)

Ajustes propios de Absolute LR sobre HyperOS, como app común: sin root, sin Shizuku, sin ADB y sin tocar los Ajustes de Xiaomi. Vive en la rama
`settings-1`, separada del resto: **no está fusionada** y ninguna otra app cambió.

Esta etapa cambia Pantalla y Sonido. Lo demás abre la pantalla original del teléfono, y así se muestra.

## Piezas

```
apps/settings ─► core/designsystem (space/)     colores, letra, agujero, controles
      │
      └───────► core/engine ─► core/capabilities   qué permiso falta, qué respondió este teléfono
                     ├───────► core/settingsdata   historial
                     └───────► core/sysinfo        lecturas (ya existía)
```

| Módulo | Qué tiene |
|---|---|
| `core/engine` | `Item`: el catálogo. `Engine`: leer, cambiar, comprobar, anotar y deshacer. `Finder`: la búsqueda. Sin Android y con pruebas. Lo que toca el teléfono está aparte, en `engine.phone` |
| `core/capabilities` | `Permit`: cada permiso, para qué sirve y qué no hace. `Proofs`: qué obedeció este teléfono; se olvida cuando se actualiza el sistema |
| `core/settingsdata` | `Journal`: los últimos 200 cambios, en un archivo que nunca queda a medio escribir |
| `core/designsystem`, paquete `space` | Agregado al Design System sin modificar nada de lo que ya había |
| `apps/settings` | Pantallas y navegación. No llama a Android para cambiar nada: se lo pide al motor |

## Por qué no puede haber un control falso

Hay tres clases de elementos, y la clase decide qué se dibuja: `Setting` (se cambia), `Door` (abre una pantalla del teléfono) y `Fact` (solo se lee).
Un `Setting` no compila sin decir cómo se lee, cómo se cambia y cómo se compara el resultado.

1. El control responde en el momento y queda «comprobando».
2. El motor pide el cambio y vuelve a leer hasta que Android dice el valor nuevo, 1,5 s como mucho.
3. Si lo dice, se anota con el valor anterior. Si no, el control vuelve atrás y explica por qué.
4. A los 0,7 s mira otra vez, por si el teléfono volvió atrás solo.

**Este teléfono** muestra, ajuste por ajuste, si funcionó acá, si no respondió o si todavía no se probó. *Probar este teléfono* mueve un paso los que
no se notan y los deja como estaban.

## Permisos

| Permiso | Para qué | Cómo se da |
|---|---|---|
| `WRITE_SETTINGS` (Modificar ajustes del sistema) | Brillo, brillo automático, apagar la pantalla, girar, tamaño de letra, tonos, sonidos al tocar | La persona, en una pantalla de Android. Se pide al usar uno de esos ajustes |
| `ACCESS_NOTIFICATION_POLICY` (Acceso a No molestar) | No molestar, y entrar o salir de Silencio | Igual |
| `MODIFY_AUDIO_SETTINGS` | Volúmenes | Android lo da al instalar |

No pide internet, ubicación, archivos, accesibilidad, notificaciones ni superposición. No usa Shizuku: cuando llegue, en la etapa 2, va a ser opcional.

## Qué cambia y con qué

| Ajuste | Interfaz de Android |
|---|---|
| Brillo, automático, apagar la pantalla, girar, tamaño de letra, sonidos al tocar | `Settings.System`, claves públicas |
| Multimedia, llamadas, notificaciones, alarmas, en llamada | `AudioManager.setStreamVolume` |
| Sonido, Vibrar, Silencio | `AudioManager.setRingerMode` |
| No molestar | `NotificationManager.setInterruptionFilter` |
| Tonos | `RingtoneManager.setActualDefaultRingtoneUri` |

Todas son públicas. No se usa ninguna función privada ni clave propia de Xiaomi.

**Solo se muestran o abren la pantalla original:** modo oscuro, frecuencia de actualización, luz nocturna, efectos de sonido, vibración, y todo Conectividad,
Batería, Aplicaciones, Privacidad y Sistema. Android no deja que una app los cambie sin un permiso mayor.

## Límites en HyperOS 3

- **No reemplaza a los Ajustes de Xiaomi en todo el teléfono.** El engranaje del panel y las demás apps siguen abriendo los originales: los del sistema tienen
  prioridad y una app común no puede pedirla.
- **Silencio prende No molestar.** Es lo que hace Android cuando el pedido viene de una app. Al volver a Sonido se apaga.
- **Notificaciones no tiene volumen propio en Vibrar o Silencio.** Es una regla de Android: ahí figura «Sin sonido».
- **Tonos propios:** la lista es la del teléfono. Leer los de la persona exige acceso a sus archivos; «Otro sonido» abre la pantalla original.
- **`targetSdk 34`**, igual que LR System: desde 35, una app ya no puede apagar el No molestar que prendió la persona.
- **Permisos en HyperOS:** si dice «Ajuste restringido», Información de la app › ⋮ › Permitir ajustes restringidos.

**Sin comprobar en el 12T Pro.** Android 15 puro no tiene los cambios de Xiaomi. Falta ver en el teléfono:

- si el tamaño de letra y los sonidos al tocar se notan, además de guardarse: HyperOS tiene su propia manera de manejarlos;
- si su brillo usa la misma escala; si no, el porcentaje no coincide con el de Xiaomi;
- si separa el volumen de llamadas del de notificaciones;
- qué pantallas de la lista de accesos existen;
- la fluidez a 120 Hz, el calor y la batería.

*Este teléfono › Copiar informe* junta esas respuestas. No sale del teléfono si no se pega en algún lado.

## Qué está comprobado

En cada compilación, un Android 15 puro (emulador) usa la app como una persona, y el resultado se lee desde afuera, preguntándole a Android y no a LR. En la
compilación 5 (`9323e91`) no hubo problemas:

- los 16 controles: 5 de Pantalla y 11 de Sonido, cada uno con el valor que quedó en Android;
- los dos permisos: se explican antes, sin ellos no cambia nada, y si se retiran con la app abierta tampoco se cierra;
- deshacer desde el historial y desde el inicio, y el historial después de forzar el cierre;
- buscar con una palabra, con dos y con un error, y usar el control desde el resultado;
- volver con el gesto, en horizontal, y entrar y salir rápido doce veces;
- quieto: 0 cuadros en 6 s. Fuera de la vista: sin servicios, alarmas ni tareas. Memoria: 33 MB.

**La fluidez no está comprobada.** El emulador dibuja sin placa de video, así que no representa al teléfono. Ahí la app prepara cada cuadro en menos de 1 ms,
pero dibujarlo cuesta más que en los Ajustes de Android (unos 86 ms contra 35): la que decide es la placa del 12T Pro, y se mide en *Este teléfono*.

## El agujero

`space/HoleArt` es un solo sombreador (AGSL) con física real: cada píxel busca en una tabla de caminos de la luz de dónde viene lo que ve. La tabla se calcula una
vez, al abrir. Es la idea de `core/hole` de `launcher-6-fluido`, en chico y dentro de la interfaz; cuando esa rama se una, conviene que compartan la tabla.

- **Es un instrumento:** la parte encendida del aro es la batería y la luz del disco, lo que el teléfono gasta.
- **Al bajar o al entrar a una página**, la cámara baja al plano del disco y todo cae en una línea: el horizonte, que queda en toda la app.
- **Quieto no dibuja.** Gira cuando algo pasa y se detiene solo.

Si el teléfono no puede dibujarlo queda un aro simple. Con las animaciones de Android apagadas, nada se mueve.

## Fluidez

- Entrar, volver y volver con el dedo son el mismo movimiento, con un resorte: se puede interrumpir a mitad de camino.
- Los movimientos solo cambian capas ya dibujadas; arrastrar un control no recompone la página.
- Leer y escribir ajustes ocurre fuera del hilo principal. Mientras el dedo arrastra, lo que el teléfono no llega a hacer se saltea.
- No hay servicios, alarmas ni tareas. Con la app fuera de la vista no se escucha nada.

*Este teléfono › Fluidez de esta sesión* dice cuántos cuadros llegaron tarde, según Android.

## Compilar y firma

`.github/workflows/settings.yml` corre con cada subida a `settings-*`: pruebas, APK, capturas y uso real en Android 15. Todo queda 90 días como artifact, y en
un borrador de *Releases* que solo ve el dueño y no vence.

El APK de prueba (`prueba`) se hace igual que el definitivo —optimizado, no depurable— para que su velocidad sea la real, pero lleva **firma de depuración** y el
nombre `dev.absolutelr.settings.prueba`. La clave de LR no se pide ni se usa. La clave de depuración se guarda en la caché de GitHub para que cada APK
se instale sobre el anterior; si GitHub la borra (7 días sin compilar), hay que desinstalar una vez. El definitivo se va a instalar al lado, no encima.

## Preparado para LR Core

LR Core todavía no existe en el repositorio. Lo que ya queda listo para cuando exista:

- `core/engine`, `core/capabilities` y `core/settingsdata` no dependen de la app ni tienen interfaz: otra app puede usarlos tal como están.
- Los `id` del catálogo (`screen.brightness`, `sound.mode`…) son fijos: sirven para favoritos, perfiles y pedidos entre apps.
- `Engine` recibe de afuera el catálogo, los permisos y el historial. Sumar una vía nueva, como Shizuku, es agregar otra forma de leer y escribir, no otro motor.
- La acción `dev.absolutelr.settings.OPEN`, con `page` = `screen`, `sound`, `history`, `phone` o `search`, abre una página. Es la puerta para LR Launcher y LR System.

Repetido a propósito, hasta que se autorice unirlo: la curva de brillo (LR System), el orden de la búsqueda (LR Launcher), la paleta y la letra (las tres apps).
