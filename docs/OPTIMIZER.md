# LR Optimizer — 1.0

El centro de control de Absolute LR: mira el teléfono, dice qué anda mal con pruebas, y cambia lo que Android permite. Sin root. Shizuku es opcional.
Reemplaza a LR Settings y a LR Center: tiene todo lo que hacían, en una sola app. Vive en la rama `optimizer-1`, que sale de `settings-1`.

Paquete: `dev.absolutelr.optimizer` (la de prueba, `dev.absolutelr.optimizer.prueba`, se instala al lado). Otras apps de LR la abren con la acción
`dev.absolutelr.optimizer.OPEN` y el extra `page` (`ram`, `battery`, `diagnosis`…, o `app:<paquete>`).

## Piezas

```
apps/optimizer ─► core/designsystem (space/)      colores, letra, agujero, controles
      │ ui/      páginas; no llaman a Android      │
      │ phone/   lo que lee el teléfono            │
      │ work/    lo que trabaja solo               │
      ├────────► core/adaptive    JVM puro: entender y decidir. Aquí está el LR Adaptive Optimization Engine
      ├────────► core/engine ─► core/capabilities  permisos, y qué obedeció este teléfono
      │                └──────► core/settingsdata  historial y valores originales
      ├────────► core/link        el puente con Shizuku: una lista cerrada de órdenes
      └────────► core/sysinfo     lecturas del núcleo y de la batería
```

| Qué | Dónde |
|---|---|
| Memoria, procesos, pérdidas de memoria, cierres | `Memory`, `Census`, `Trend`, `Exits` |
| Qué se puede cerrar y qué no | `Closing` (regla por regla, con pruebas), `Orders.vital` del lado de ADB |
| Perfiles, y volver a como estaba | `Profiles`, `Plan`, `Board`; los aplica `work/Runner` |
| Estados del teléfono (calor, batería, juego, carga, multitarea, uso prolongado) | `Mind`: entra después de un rato y sale con otro límite, para no ir y venir |
| Diagnóstico | `Doctor`: problema, evidencia, causa, gravedad, solución, si se corrige sola, y después si se corrigió |
| Antes y después | `Samples`, `Compare`: mediana y prueba de Mann‑Whitney; sin diferencia clara, lo dice |
| Archivos que quedaron | `Litter` (solo por nombre y lugar), `phone/Papers` (papelera de Android, 30 días) |

## Qué cambia algo y cómo se comprueba

Todo cambio pasa por `core/engine`: se lee el valor, se guarda el original **antes** de tocarlo, se pide el cambio, se vuelve a leer hasta que Android dice el
valor nuevo, y se anota. Si no lo dice, el control vuelve atrás y explica por qué. Un perfil es un grupo: se deshace entero o de a uno. *Restaurar todo*
devuelve cada ajuste al valor que tenía antes de LR. Si la app se cierra a mitad de un perfil, al volver lo termina.

## Quién permite cada cosa

| Nivel | Cómo se da | Qué suma |
|---|---|---|
| **A. API públicas** | Las pantallas de permisos de Android | Brillo, sonido, giro, letra. RAM, CPU, temperatura, batería, almacenamiento, uso y datos de cada app, diagnóstico, registros, archivos que quedaron |
| **B. Permisos fijos (ADB, una vez)** | Shizuku o una computadora; siguen después de reiniciar | Animaciones, toque largo, desenfoque, ahorro, batería adaptable, espera de apps, búsqueda por Bluetooth, datos siempre listos. Servicios, por qué se cerró cada app, gasto por app, sensores |
| **C. Shizuku en marcha** | Se inicia después de cada reinicio | Memoria y procesador por app, cerrar, compactar, detener, restringir, inicio automático, desactivar, preparar, medir aperturas y cuadros, cachés, hercios, modos de HyperOS, búsqueda de Wi‑Fi |
| **D. Root** | No se usa | Frecuencias, voltajes, gobernadores, límites térmicos, tamaño de la ZRAM, apagar un servicio suelto |

El proceso con permisos de ADB acepta solo las órdenes de `Orders`, las revisa de su lado, y se va a los 30 segundos de no usarse. No hay ninguna orden que borre
datos ni que toque telefonía, conectividad, seguridad, cámara o al sistema.

## Decisiones

- **La RAM libre no es la meta.** Con lugar de sobra, LR propone y no elige nada. Cerrar 4 apps en espera dio +24 MB en la sonda y dos volvieron en un minuto;
  compactarlas dio +72 MB con las cuatro vivas. Por eso *Compactar* está primero, y lo que vuelve solo no se cierra más.
- **Todo lo que actúa solo viene apagado.** Encendido queda solo lo que mira: un registro cada 15 minutos (sin él no hay «antes») y revisar el perfil al reiniciar.
- **El motor en vivo es un servicio con aviso**, y solo existe si se enciende: Android no deja otra manera honesta. Con la pantalla apagada no hace nada.
- **Los juegos son de LR Gaming.** Con un juego en pantalla el motor se aparta.
- **Lo que no se pudo leer no es un cero**: dice «no lo informa», y el diagnóstico lo pone en «No pude mirar».
- **Sin permiso de internet.** Nada sale del teléfono, salvo que copies el informe.

## Compilar y probar

`tools/ci/optimizer.sh` prueba, compila los dos APK (de prueba y definitivo sin firmar) y dibuja las pantallas. `.github/workflows/optimizer.yml` lo corre con
cada empuje a `optimizer-*` y después usa la app en tres emuladores de Android 15: `tools/emulator/optimizer.py` toca la pantalla como una persona y comprueba
desde afuera, con ADB, lo que cada cosa hizo. Un commit con `[sin emulador]`, `[compilar]` o `[telefono N]` hace solo esa parte.

**Firma:** la clave de LR no está en el repositorio ni en el CI. El definitivo sale sin firmar, en un borrador, y se firma donde está la clave.
