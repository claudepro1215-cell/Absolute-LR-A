# LR Optimizer — 1.1

El centro de control de Absolute LR: mira el teléfono, dice qué anda mal con pruebas, y cambia lo que Android permite. Sin root. Shizuku es opcional.
Reemplaza a LR Settings y a LR Center: tiene todo lo que hacían, en una sola app. Vive en la rama `optimizer-1`, que sale de `settings-1`.

Paquete: `dev.absolutelr.optimizer` (la de prueba, `dev.absolutelr.optimizer.prueba`, se instala al lado). Otras apps de LR la abren con la acción
`dev.absolutelr.optimizer.OPEN` y el extra `page` (`settings`, `ram`, `battery`, `diagnosis`…, o `app:<paquete>`).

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
| Diagnóstico (LR System Diagnostics) | `Doctor`: problema, evidencia, causa, gravedad, solución, si se corrige sola, y después si se corrigió |
| Antes y después | `Samples`, `Compare`: mediana y prueba de Mann‑Whitney; sin diferencia clara, lo dice |
| Archivos que quedaron | `Litter` (solo por nombre y lugar), `phone/Papers` (papelera de Android, 30 días) |

## LR Settings es una página, no una app

`ui/SettingsPage.kt`. Desde la 1.0 el catálogo de LR Settings estaba entero en `core/engine`, pero no había dónde encontrarlo: Pantalla y Sonido quedaban al fondo
del inicio, y a la mayoría de los accesos (idioma, notificaciones, accesibilidad…) solo se llegaba por el buscador. No se duplicó nada: la página usa los mismos
`PlacePage`, `ItemRow`, historial y motor.

| Se entra desde | Cómo |
|---|---|
| El inicio | Botón fijo abajo, al lado de *Buscar* (no se mueve al bajar), y una tarjeta con brillo, volumen y modo del momento |
| Cualquier otra página | El engranaje de la barra. Si LR Settings ya estaba abierta más atrás, se vuelve a ella: el camino de vuelta no se alarga (`Stage.open`) |
| El ícono, mantenido | `res/xml/shortcuts.xml`: LR Settings, Optimización, RAM y Diagnóstico |
| El panel de Android | `phone/SettingsTile`, `ACTIVE_TILE`: Android la llama solo cuando se toca. Se agrega desde la misma página |
| LR Launcher y LR System | La acción `OPEN` con `page=settings` |

Si la app LR Settings de antes sigue instalada, la página ofrece quitarla, con la pregunta de Android. Nada se quita solo.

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
  lo que pasó, también si no ganó. Si *Hacer lugar* no sirvió, espera cada vez más para insistir: 10 minutos, 30, 90, y nunca más de tres horas.
- **Lo que quedó de una app que ya no está se le pregunta a Android en el momento**, al buscarlo y al mandarlo a la papelera. Una archivada, o desinstalada sin borrar
  sus datos, cuenta como presente.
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
| Inicio | RAM disponible, estado general, perfil, motor, seis medidores en vivo, último cambio con *Deshacer*, automatizaciones encendidas, buscador. Acciones rápidas: poner o sacar MAX, hacer lugar, compactar (S), liberar cachés (S) |
| Optimización | MAX, Equilibrado, Ahorro, Gaming, Personalizado y LR Adaptativo. Muestra cada cambio antes de hacerlo y lo comprueba después |
| RAM | Reparto real, ZRAM y compresión, historia; quién la ocupa, compactar, cerrar lo que está en espera, pérdidas de memoria (S) |
| Procesos y ficha de cada app | En marcha con memoria y procesador (S), instaladas, uso de 24 h. Proteger; batería, segundo plano, inicio automático, desactivar, preparar, detener, medir apertura y cuadros (S) |
| Servicios | Qué trabaja de fondo (F) y qué arranca con el teléfono |
| CPU · GPU | Carga y velocidad por núcleo, tiempo en cada velocidad, carga media de los últimos días, quién la usa (S) · Adreno, Vulkan, OpenGL, HDR, cuadros |
| Fluidez | Interfaz rápida, equilibrada o fluida; cada escala, toque largo y desenfoque (F); hercios máximos (S) |
| Batería y temperatura | Vatios, autonomía medida, gasto por app (F), sensores (F), margen térmico, modos y antenas |
| Almacenamiento | Qué ocupa y qué creció; cachés (S); instaladores viejos, descargas a medias, carpetas de apps que ya no están e informes, con papelera de 30 días |
| Automatizaciones | Motor en vivo, hacer lugar, gaming al jugar, revisar al reiniciar, registros, diagnóstico diario, aviso de temperatura, y lo que gasta LR |
| Diagnóstico | 21 revisiones, también qué arranca solo sin que lo uses y qué ajustes no obedece este teléfono: problema, evidencia, causa, gravedad, solución, si se corrige sola y si quedó corregida |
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

## Qué se probó, y qué dio

Compilación 32. Los emuladores tienen Android 15 real (la imagen de Google) y ninguna placa de video: los tiempos valen uno contra otro, no como tiempo del teléfono.
**En el 12T Pro todavía no se probó nada.**

| Prueba | Resultado |
|---|---|
| Unitarias | 157, sin fallas |
| Emulador 1: sin permisos, archivos que quedaron, permisos fijos, y cada automatización con lo que la dispara (un juego, la memoria llena, batería baja) | 111 comprobaciones, 0 problemas |
| Emulador 2: con Shizuku. Cerrar, compactar, restringir, desactivar, preparar, medir | 67 comprobaciones, 0 problemas |
| Emulador 3: el motor solo, 15 minutos de uso, actualizar encima, reiniciar, restaurar | 34 comprobaciones, 0 problemas |
| Emulador 4: todo lo de LR Settings, y cada manera de deshacer | 70 comprobaciones, 0 problemas |
| LR Launcher anterior con LR Center fijada → el nuevo, con LR Gaming y LR Optimizer (`launcher-14`) | 32 comprobaciones, 0 problemas |

**Lo que hace MAX.** 25 vueltas en orden mezclado, mediana, hasta que la app está a la vista y quieta: Reloj 622 → 547 ms, Ajustes 705 → 643, Calendario 811 → 749
(p < 0,03 en los tres). Pasar de una pantalla a otra: 522–550 → 274–296 ms, 24 veces de cada lado en ocho corridas. La RAM disponible no cambia por poner un perfil.
Hasta esa medición MAX también ponía `animator_duration_scale` en 0,75, y Calendario abría en 740 ms en vez de 630 (17 vueltas, p = 0,001): por eso ya no lo toca.

**Lo que hace cada acción de memoria**, en RAM disponible según el núcleo, de 3,3 GB: compactar una app recién dejada, entre +26 y +96 MB sin cerrarla (seis corridas);
compactar dos o tres en espera, entre nada y +65 (seis); compactar todo desde el inicio, unos +20 y +43 (dos, con 30 y 27 apps); cerrar tres o cuatro en espera, entre +10 y +81 (ocho);
detener Maps, entre +41 y +96 (siete). Preparar Maps o Fotos no cambió su apertura.

**Lo que gasta LR.** Motor en vivo con la app cerrada: entre 0,011 y 0,028 % de un núcleo, y de 35 a 38 MB (nueve corridas). Con la pantalla apagada: 10 ms o menos en dos minutos.
Fuera de la vista y sin motor: 0 ms en 20 s, ningún servicio. Quince minutos abriéndola 23 veces: 2,1 a 2,8 % de un núcleo, y entre 1 y 7 MB más al final. Cada registro: 0,01 a 0,05 s.

**Falta comprobar en el 12T Pro:** 120 Hz y 60 Hz con los perfiles, los modos de HyperOS, «Inicio automático», CPU sin Shizuku y Adreno con él, los registros durante una
noche, el gasto real, qué apps arrancan solas sin que se usen (hacen falta 14 días de historia, que un emulador no tiene), y dos días de cada lado en *Antes y después*.

## Compilar y probar

`tools/ci/optimizer.sh` prueba, compila los dos APK (de prueba y definitivo sin firmar) y dibuja las pantallas. `.github/workflows/optimizer.yml` lo corre con
cada empuje a `optimizer-*` y después usa la app en cuatro emuladores de Android 15: `tools/emulator/optimizer.py` toca la pantalla como una persona y comprueba
desde afuera, con ADB, lo que cada cosa hizo. Un commit con `[sin emulador]`, `[compilar]` o `[telefono N]` hace solo esa parte.

**Firma:** la clave de LR no está en el repositorio ni en el CI. El definitivo sale sin firmar, en un borrador, y se firma donde está la clave.
La versión de prueba lleva una clave de depuración propia, siempre la misma, para que cada una se instale encima de la anterior: GitHub la guarda entre compilaciones, y hay
una copia en el borrador `optimizer-clave-de-prueba`. La compilación comprueba que sea esa.
