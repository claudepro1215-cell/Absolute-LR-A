# LR Launcher 2.0

## 3.1, escritorio libre y barra flotante (rama `launcher-9-escritorio`)

Sale de `launcher-8-final` (3.0.0 b31). **Sin tocar nada, el inicio es el mismo**: la distribución que se acomoda sola sigue siendo la de fábrica. La libre empieza cuando la persona guarda por
primera vez en el editor.

- **Por qué no cambiaban los íconos de la barra**: no era una falla al refrescar. `HomeLayout.floating` guardaba solo las claves de las apps y `AppIconImage` dibujaba siempre el ícono que cada app
  declara. No había dónde guardar otro, y Personalizar no tenía ningún control para el ícono, el orden ni los accesos: solo tamaño, lado y nombres.
- **Íconos** (`IconPicks`, dentro de `LauncherSettings`): por lugar (escritorio, barra flotante, barra inferior). El de otra app, un dibujo de la colección LR (`DeskIcons.Drawings`) o una imagen
  (`IconFiles` la copia, a 288 px, a la carpeta del Launcher; no se pide ningún permiso). Si la otra app se desinstala, vuelve el original. Las imágenes que ya nadie usa se borran solas.
- **Barra** (`BarEditor`): ordenar arrastrando, agregar, quitar, cambiar el ícono. «Restaurar» devuelve apps, orden, íconos y tamaño a como estaban antes del primer cambio.
- **Modelo** (`Desk`, sin Android, con pruebas): cada elemento es un `Spot` en dp de la pantalla donde se ordenó, medido desde el lado que tiene más cerca. Va adentro de `LauncherSettings`, así
  que se guarda, se copia, se restaura y viaja en el archivo de copia como cualquier otro ajuste.
- **Al abrir el editor nada salta** (`DeskMap`): el inicio de siempre anota dónde quedó cada elemento, y la distribución libre parte de ahí.
- **Otra resolución** (`Desk.settle`): si la pantalla mide menos dp, todo se achica lo justo y conserva sus proporciones; acostada, se reacomoda. Un texto que creció o un elemento nuevo va al lugar
  libre más cercano. Lo que la persona superpuso a propósito queda como lo dejó.
- **Editor** (`DeskEditor`, `DeskSurface`, `DeskTools`): arrastrar, mantener pulsado para elegir varios, esquina para el tamaño, guías, cuadrícula, márgenes, separación, bloqueo, deshacer. Lo que sigue
  al dedo se lee al dibujar o al ubicar: no se vuelve a componer nada hasta soltar. Cancelar deja también íconos, accesos y widgets como estaban.
- **Widgets**: «Agregar widget» dependía del selector de los Ajustes de Android, que en la prueba se cerraba sin ofrecer nada. Ahora el Launcher muestra su propia lista (`PickWidgetContent`) y Android
  solo pregunta si lo deja. Si el widget pide algo antes de mostrarse y se cancela, no queda un hueco vacío.
- **Nombres sobre la luz**: lo que se sube queda encima de la parte blanca del disco. Cada nombre lleva una penumbra suave detrás (`shade`), que sobre negro no se ve.
- **En reposo cuesta lo mismo**: es una sola medida y una sola ubicación. El motor del agujero no se tocó.
- **Abecedario**: en el inicio está donde se lo puso; en la caja va a su borde, porque ahí la lista le deja lugar.
- **Prueba en Android 15** (`[escritorio]`, `tools/emulator/escritorio.py`): cada elemento movido con el dedo, los íconos, el reinicio del Launcher y del teléfono comparados píxel por píxel, otra
  resolución y la apertura de LR Gaming, LR Optimizer y LR Settings.

## 3.0, Final Edition (rama `launcher-8-final`)

Junta `launcher-7-optimizer` (LR Optimizer) y `launcher-8-gaming` (LR Gaming 3 y su logo rojo). LR Gaming y LR Optimizer no se tocaron.

**El agujero es el del vídeo, dibujado en vivo.** El vídeo original (2160 × 3840, 60 cuadros) es un clip de 6 s repetido cuatro veces, con un salto en cada vuelta, y corta la mitad
de arriba del agujero. Para girar más rápido, sumar planetas y no repetirse no alcanzaba con reproducirlo. El motor ya calculaba un agujero negro: puesto en la cámara del vídeo y mirando el disco
desde abajo (`Pose.under`) da la misma figura. De ahí salieron la luz quemada, los surcos, el polvo en trazos y el cuerpo oscuro. No se reproduce ningún vídeo: no hay vuelta que se note, el giro
cambia de velocidad sin perder cuadros, y cuesta cerca de un 20 % más por cuadro que el dibujo de la 2.4 (medido con Mesa a 1220 × 2712).

- **Ubicación** (`poseFor`, Película): el encuadre del vídeo, entero a lo ancho y desde arriba. Núcleo en x = 66,6 %, y = 7,9 %, radio = 17,9 % del alto. El reloj y las apps van abajo
  (`FavoritesAlign.BOTTOM`), con una penumbra detrás de la hora (`dusk`). La de antes sigue en Personalizar › Fondo › Ubicación › Lateral, y «Ubicación del contenido» la acompaña.
- **Velocidad de giro**: de 0,1× a 6×, primera en Personalizar › Fondo.
- **Visitantes** (`Visitors.kt`): planeta, planeta con anillos, planeta con luna, uno que pasa por detrás y se deforma, cometa que cae, sonda y las letras LR. Entre 60 y 180 s de pantalla vista uno de
  otro («De vez en cuando»), o entre 12 y 35 («Seguido»). El que pasa por detrás usa la misma tabla de luz que el disco: el arco no está pintado.
- **Bloqueo e inicio** (`HoleWallpaper`): fondo animado de Android con el mismo motor. Si está detrás del inicio, el Launcher no dibuja otro: deja pasar ese. `Sky` guarda el giro y los visitantes, y
  aunque el sistema use dos superficies, una sigue desde el cuadro que dejó la otra. No pide permisos. Que HyperOS lo acepte en el bloqueo se comprueba en el teléfono.
- **Quien viene de la 2.x** pasa a Plata una sola vez (`toV4`), con una copia, «Antes de la Final Edition».
- **Tarjetas de LR Gaming y LR Optimizer**: conservan sus colores (`CardColors`). El ícono es el que declara cada app instalada.
- **Prueba en Android 15** (`[fondo]`, `tools/emulator/fondo.py`): posición, bloqueo, desbloqueo cuadro por cuadro, pantalla apagada, otra app adelante y 30 bloqueos seguidos.

## Qué cambió y por qué

| Antes (1.2) | Ahora | Motivo |
|---|---|---|
| Ícono a la derecha, contenido abajo | Ícono a la izquierda, nombre al lado, contenido arriba | Las capturas de Niagara: filas de 57 dp, íconos de 39 dp, texto de 17 sp |
| Las letras abrían una ventanita | Las letras llevan la lista a esa letra, siempre a la misma altura | Así funciona la referencia |
| Buscador arriba | Buscador abajo, los resultados crecen desde el teclado | Una sola mano |
| Tarjetas de Gaming y Center decorativas | Abren las apps | Pedido |
| Escudo naranja de LR Gaming | El ícono de la app instalada | El escudo quedó obsoleto: se borró del Launcher y de `core/designsystem` |

Se conservan carpetas, categorías, secciones propias, apps ocultas, barra inferior, columna flotante, widgets, gestos y copias. Al
actualizar desde 1.2 se guarda una copia, «Antes de la 2.0», para poder volver.

## El agujero negro (`core/hole`)

Nació del motor de LR Gaming (OpenGL ES 3) y desde la 2.2 tiene el suyo. LR Gaming sigue con su copia.

Todo se dibuja en una sola pasada, directo a la pantalla y a su resolución. El recorrido de la luz no se calcula por píxel: alrededor de un agujero
que no gira depende de dos números, así que `Lens.kt` los calcula todos una vez, en una tabla de 512 × 256, y cada píxel busca el suyo. El borde de la
sombra es un círculo y la línea de luz que lo rodea tiene fórmula: cada píxel recibe su promedio exacto, sin escalones. El resplandor se calcula a un
octavo del tamaño. No hay texturas del tamaño de la pantalla, y moverse o acercarse cuesta lo mismo que estar quieto.

| Consumo | Cuadros por segundo | Resolución | Otros |
|---|---|---|---|
| Fluido (de fábrica) | los de la pantalla, hasta 120 | 100 % | polvo |
| Equilibrado | 60 | 100 % | polvo |
| Bajo consumo | 30 | 75 % | sin polvo; tampoco se piden 120 Hz |
| Quieto | 0 | 100 % | se dibuja una vez |

- **Ritmo** (`Pacer`): cada cuadro dura siempre la misma cantidad de refrescos. Android dice cuándo se va a ver, la materia se dibuja donde tiene que
  estar en ese momento, y el cuadro se entrega con esa hora.
- Con el ahorro de batería, con 20 % o menos sin cargar, o tibio, baja a 60. Si Android avisa que está muy caliente, a 30. **Nunca baja la
  definición por eso**: hasta la 2.1 pasaba a 12 cuadros y al 34 %, y de ahí salían los tirones y el pixelado. Solo si los cuadros no llegan a tiempo
  pierde algo de resolución, y vuelve a intentar enseguida; cada vez que no lo logra espera el doble.
- Con la caja de apps abierta va a 60.
- Fuera de vista no dibuja; al minuto y medio devuelve su memoria.
- Personalizar › Fondo muestra lo que de verdad está dibujando, medido.
- Si el teléfono no puede, queda una imagen fija. Si el Launcher se cerrara dos veces seguidas al arrancar, el agujero se apaga
  (`StartGuard`).

## LR Gaming y LR Optimizer

`LrApp` tiene los paquetes: `dev.absolutelr.gaming` y `dev.absolutelr.optimizer`. El nombre y el ícono son los que declara la app
instalada, así que no pueden quedar viejos. Android avisa cuando se instala, actualiza o quita una app: no hay consultas repetidas.

Estados: lista, desactivada, no instalada, o Android rechazó la apertura. Los tres últimos abren un panel con la explicación y la salida
real. Los íconos de respaldo (`lr_gaming_mark`, `lr_gaming_ground`, `lr_optimizer_mark`, `lr_optimizer_ground`) son los de cada app.

Desde la 2.3, **LR Optimizer ocupa el lugar de LR Center**, que quedó absorbido por ella:

- La tarjeta del Inicio abre `dev.absolutelr.optimizer`. Si solo está la versión de prueba (`dev.absolutelr.optimizer.prueba`), abre esa;
  cuando están las dos, cuenta la definitiva y no aparece dos veces.
- Donde LR Center estaba fijada (favoritos, carpeta, dock, columna flotante, sección, categoría), queda LR Optimizer en el mismo lugar
  (`HomeLayout.replace`, `Organization.replace`). Se hace recién cuando LR Optimizer está instalada, una sola vez, y sin repetirla si
  ya estaba fijada. Lo mismo cuando se instala la definitiva y la que estaba fijada era la de prueba.
- LR Center no se desinstala ni se esconde: si sigue instalada, aparece en la caja como cualquier otra app.
- La distribución y el estilo de las tarjetas no cambiaron.

Desde la 2.4.1, **LR Gaming también tiene nombre de prueba** (`dev.absolutelr.gaming.prueba`) y sigue la misma regla: la tarjeta abre la
de prueba solo si la definitiva no está, y el lugar donde estaba fijada pasa a la definitiva cuando se instala. Al mantener la tarjeta
aparecen las páginas que LR Gaming 3 declara (Exceptions, Monitor, Comparativa): el Launcher no tiene una lista propia.

## Límites de Android

- **Notificaciones en la lista**, como Niagara: necesitan un permiso especial. No se incluyó.
- **Abrir el panel de notificaciones con un gesto**: usa una función no pública; si HyperOS la bloquea, el Launcher lo dice.
- **Accesos directos de las apps** (mantener presionado): solo si es el launcher predeterminado.
- **Desenfoque**: solo sobre el fondo del teléfono y si el sistema lo permite.
- **Más usadas** y **Recientes** cuentan lo que se abre desde el Launcher, no todo el uso del teléfono.

## Pruebas

En cada compilación (`.github/workflows/launcher.yml`): pruebas unitarias (que todos los ajustes se guarden, el paso desde 1.2, orden,
filtros, búsqueda, abecedario, presupuesto del agujero) y capturas de las pantallas reales. No hubo emulador, a pedido. **Falta comprobar en el
12T Pro**: apertura de las dos apps, fluidez, temperatura y batería.

## 2.1.1 (rama `launcher-4`, a partir de 2.1.0)

- **Borrar mantenido**: hay teclados que mandan cada borrado como una tecla suelta, sin avisar que vienen de la pantalla. Compose las toma
  por un teclado físico y reinicia el del teléfono, que suelta la tecla. Ahora esas teclas se marcan antes de llegar al campo
  (`looseDelete`). Hipótesis a partir del código de Compose 1.7: falta confirmarla en el 12T Pro con su teclado.
- **Caja**: si se le pide volver a mitad de camino, frena y gira con la velocidad que traía. Antes se detenía en seco un cuadro.
- **Primera apertura**: los íconos de la caja se precargan cuando la lista ya se conoce. Antes podía empezar con la lista vacía.
- **Encendido del teléfono**: si Android contesta que no hay apps, se vuelve a preguntar tres veces y se conserva la lista anterior. Un
  perfil que no se puede leer ya no cierra el Launcher.
- **Pruebas**: `DrawerMotionTest`; en el emulador, borrar mantenido con el teclado en pantalla y reinicio completo del teléfono.

## 2.4.0 (rama `launcher-7-optimizer`)

- **La versión de prueba cambió de nombre: `dev.absolutelr.launcher.beta`.** La 2.2.0 de prueba (`….prueba`) se firmó en su momento con una clave descartable que no se
  guardó. Android compara la firma antes que la versión, así que ninguna compilación posterior podía instalarse encima: `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, que en
  HyperOS se lee «conflicto con un paquete». El nombre nuevo tiene una sola clave, siempre la misma (`docs/CI.md`, «Versión de prueba»).
- **Quitar la anterior**: mientras `….prueba` siga instalada, el menú del Inicio lo ofrece, con la pregunta de Android. Sus datos no se pueden leer desde otra app.
- **Copia en un archivo** (`data/Backup.kt`, Personalizar › Copias): configuración, favoritos, carpetas, secciones, apps ocultas, usos y copias. Traerla se puede deshacer.
  Los widgets quedan afuera: Android los ata a cada instalación.
- **LR Settings** en el menú del Inicio: abre esa página de LR Optimizer (`dev.absolutelr.optimizer.OPEN`, `page=settings`). Mantener presionada una tarjeta de LR abre el
  mismo menú que cualquier app, con sus atajos primero (LR Settings, Optimización, RAM, Diagnóstico).
- **Prueba en Android 15** (`[integracion]`): el conflicto reproducido, la beta al lado, la siguiente encima con los favoritos en su lugar, cada acceso a LR Optimizer, la
  copia guardada y traída a una instalación vacía, y la definitiva sobre la 2.2.0.

## 2.4.1 (rama `launcher-8-gaming`)

- **LR Gaming 3**: ícono de respaldo nuevo (el anillo rojo cortado por una hoja de luz; antes, el azul de la 2.0) y su nombre de prueba, con la misma regla que LR
  Optimizer. Sin esto, la tarjeta diría «No instalada» con la de prueba puesta.
- **Fijadas**: `isPast` vale para todas las apps de LR, no solo para LR Optimizer. LR Center sigue pasándole su lugar solo a LR Optimizer.
- El acceso a LR Optimizer, a LR Settings y a LR System no cambió.
- Si en el teléfono sigue la LR Gaming 2.0 (`dev.absolutelr.gaming`), la tarjeta abre esa: hay que desinstalarla para que abra la de prueba.
