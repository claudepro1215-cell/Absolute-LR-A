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
datos (las cachés sí: las apps las vuelven a crear) ni que toque telefonía, conectividad, seguridad, cámara o al sistema.

## Decisiones

- **La RAM libre no es la meta.** Con lugar de sobra, LR propone y no elige nada, y lo que vuelve solo no se cierra más. *Compactar* solo se ofrece si a las apps
  les queda memoria suelta: Android 15 comprime solo las que esperan, y repetirlo no ganaba nada (entre −48 y +3 MB en cinco pruebas). Cada acción se mide y dice
  lo que pasó, también si no ganó.
- **Un perfil rápido pone techos, no valores.** Si ya tenías algo más rápido que MAX, queda como estaba.
- **Cada pieza de un perfil se midió por separado.** MAX acortaba también las animaciones de adentro de las apps: con eso abrían más lento, así que ya no.
- **Lo último que eligió la persona es lo que cuenta.** El motor y la revisión al reiniciar miran qué perfil hay cuando les toca, no cuando empezaron. Android 15
  avisa «encendí el teléfono» también al abrir una app cerrada a la fuerza: LR lo distingue contando los encendidos.
- **El motor mueve solo lo que cambia el momento.** No repasa el perfil entero cada vez: lo que la persona movió desde Ajustes queda, y el ahorro de batería lo
  prende y lo apaga quien corresponda, no el motor.
- **Lo que lee una página termina cuando la app deja de verse**, aunque el motor en vivo la mantenga despierta.
- **Todo lo que actúa solo viene apagado.** Encendido queda solo lo que mira: un registro cada 15 minutos (sin él no hay «antes») y revisar el perfil al reiniciar.
- **El motor en vivo es un servicio con aviso**, y solo existe si se enciende: Android no deja otra manera honesta. Con la pantalla apagada no hace nada.
- **Los juegos son de LR Gaming.** Con un juego en pantalla el motor se aparta.
- **Lo que no se pudo leer no es un cero**: dice «no lo informa», y el diagnóstico lo pone en «No pude mirar».
- **Sin permiso de internet.** Nada sale del teléfono, salvo que copies el informe.

## Qué hace, sección por sección

S: necesita Shizuku en marcha. F: necesita los permisos fijos. Sin nada, funciona.

| Sección | Funciones |
|---|---|
| Inicio | RAM disponible, estado general, perfil, motor, seis medidores en vivo, último cambio con *Deshacer*, automatizaciones encendidas, buscador |
| Optimización | MAX, Equilibrado, Ahorro, Gaming, Personalizado y LR Adaptativo. Muestra cada cambio antes de hacerlo y lo comprueba después |
| RAM | Reparto real, ZRAM y compresión, historia; quién la ocupa, compactar, cerrar lo que está en espera, pérdidas de memoria (S) |
| Procesos y ficha de cada app | En marcha con memoria y procesador (S), instaladas, uso de 24 h. Proteger; batería, segundo plano, inicio automático, desactivar, preparar, detener, medir apertura y cuadros (S) |
| Servicios | Qué trabaja de fondo (F) y qué arranca con el teléfono |
| CPU · GPU | Carga y velocidad por núcleo, tiempo en cada velocidad, carga media de los últimos días, quién la usa (S) · Adreno, Vulkan, OpenGL, HDR, cuadros |
| Fluidez | Interfaz rápida, equilibrada o fluida; cada escala, toque largo y desenfoque (F); hercios máximos (S) |
| Batería y temperatura | Vatios, autonomía medida, gasto por app (F), sensores (F), margen térmico, modos y antenas |
| Almacenamiento | Qué ocupa y qué creció; cachés (S); instaladores viejos, descargas a medias, carpetas de apps que ya no están e informes, con papelera de 30 días |
| Automatizaciones | Motor en vivo, hacer lugar, gaming al jugar, revisar al reiniciar, registros, diagnóstico diario, aviso de temperatura, y lo que gasta LR |
| Diagnóstico | 19 revisiones: problema, evidencia, causa, gravedad, solución, si se corrige sola y si quedó corregida |
| Antes y después | Dos perfiles comparados con los registros propios; sin diferencia clara, lo dice |
| Ajustes avanzados | Permisos fijos y Shizuku, qué se puede y qué no, restaurar todo |
| Historial | Cada cambio y cada suceso; se deshace uno, un perfil entero o todo |
| Pantalla, Sonido, Este teléfono | Lo que hacía LR Settings, qué obedeció el teléfono y un informe para copiar |

## Lo que Android no deja, y qué ofrece en su lugar

| No se puede sin root | Lo más cercano |
|---|---|
| Frecuencias, voltajes, gobernadores | Ahorro y modo rendimiento de HyperOS |
| Límites térmicos (y LR no intenta evitarlos) | 60 Hz y sin desenfoque mientras está caliente |
| Tamaño de la ZRAM | Compactar apps en espera, que usa la que hay |
| Apagar un servicio suelto: Android 15 se lo niega también a ADB | Restringir la app entera |
| Ver o cerrar otras apps sin Shizuku (Android 8 y 14) | Uso de 24 h y la ficha de cada app en Ajustes |
| Que Shizuku arranque solo | Los permisos fijos, que siguen después de reiniciar |
| Carga de la Adreno, si Xiaomi no la deja leer | Dice «reservada» |
| FPS de un juego: dibujan por su cuenta | LR Gaming, que sigue aparte |

## Instalar y encender lo avanzado

1. Instalar el APK. La de prueba convive con la definitiva y no comparten nada: antes de pasar de una a otra, *Restaurar todo* en la que se va.
2. En Opciones de desarrollador de HyperOS, «Depuración USB» y «Depuración USB (ajustes de seguridad)».
3. Con Shizuku en marcha, *Ajustes avanzados › Pedir permiso* y después *Darlos*. O con una computadora, una sola vez:

```
adb shell pm grant dev.absolutelr.optimizer android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant dev.absolutelr.optimizer android.permission.DUMP
adb shell pm grant dev.absolutelr.optimizer android.permission.PACKAGE_USAGE_STATS
```

4. En *Automatizaciones*, «Inicio automático» y «Batería sin restricciones», para que HyperOS no frene los registros.

## Compilar y probar

`tools/ci/optimizer.sh` prueba, compila los dos APK (de prueba y definitivo sin firmar) y dibuja las pantallas. `.github/workflows/optimizer.yml` lo corre con
cada empuje a `optimizer-*` y después usa la app en tres emuladores de Android 15: `tools/emulator/optimizer.py` toca la pantalla como una persona y comprueba
desde afuera, con ADB, lo que cada cosa hizo. Un commit con `[sin emulador]`, `[compilar]` o `[telefono N]` hace solo esa parte.

**Firma:** la clave de LR no está en el repositorio ni en el CI. El definitivo sale sin firmar, en un borrador, y se firma donde está la clave.
