# LR System — panel de ajustes rápidos y puente con el sistema

Auditoría completa y etapas: documento «ABSOLUTE LR — Project System» (23-dic-2026). Acá va lo que hace falta para tocar el código.

## Decisión

Este documento reemplaza la decisión anterior de `ARCHITECTURE.md` sobre LR Control (no hacer un panel flotante). El pedido
cambió: la prioridad es que el panel tenga la identidad LR, y sin root la única forma es dibujarlo encima. El de HyperOS queda
debajo, intacto y siempre accesible.

## Piezas (`apps/system`)

| Archivo | Qué hace |
|---|---|
| `panel/PanelService` | Servicio de accesibilidad sin eventos ni lectura de ventanas. Solo da lugar a las ventanas y las acciones globales |
| `panel/PanelWindow` | La franja del gesto, la ventana del panel, el desenfoque por cuadro y la prueba de fluidez |
| `panel/Motion` + `Stage` | El movimiento: física pura (con pruebas) y quien le da los cuadros de la pantalla |
| `panel/Fluency` | Cuadros tarde, mediana y percentil 95, según `FrameMetrics` de Android |
| `panel/Deck` | Qué hace cada botón. Tocar: la acción, o la pantalla de Android si no se puede. Mantener: siempre la pantalla |
| `phone/Phone` | Lee y cambia el teléfono. Escucha solo con el panel abierto |
| `phone/Modes` | Ahorro y rendimiento de Xiaomi: leer, cambiar y comprobar |
| `phone/Notices` + `ReplyActivity` | Página de notificaciones (opcional) y la ventana para responder |
| `link/Orders` + `LinkService` | Las 37 órdenes exactas (y las dos del grabador) que acepta el proceso con permisos de ADB (Shizuku). Se va a los 30 s |
| `panel/Health` + `Diary` | Estado real del servicio y por qué terminó la última vez |
| `phone/Audit` | Informe del teléfono |

## Movimiento (0.2)

Un valor manda: el dedo mientras toca, un resorte cuando suelta. Cada pieza está atada a ese valor por un resorte propio, más
flojo cuanto más lejos está de la esquina. Por eso llegan una detrás de otra, se demoran detrás del dedo y pueden darse vuelta a
mitad de camino sin saltos (posición y velocidad son siempre continuas). Cada paso es la solución exacta del resorte: el recorrido
es el mismo a 60 y a 120 Hz. Abrir: 98 % en ~560 ms (desde 0.2.6). Cerrar: 98 % en ~250 ms.

La ventana del panel es un `Dialog` de tipo accesibilidad porque solo una `Window` puede desenfocar lo de atrás en el mismo cuadro
que dibuja (`setBackgroundBlurRadius`). 0.1 lo hacía con un pedido al sistema por escalón: siete escalones, y se notaban. Si un
HyperOS no lo respeta, «Panel › Desenfoque» vuelve al método viejo.

## Agujero negro vivo (0.2)

`core/hole/HoleGlass`: el mismo motor del Launcher, pero solo la luz sobre transparencia, dentro de la interfaz. La imagen fija entra
con el panel y se funde con el vivo cuando está listo. Reglas para que no cueste fluidez:

- entrega cada cuadro ya terminado (espera su *fence* en su propio hilo): la interfaz nunca lo espera;
- mientras el panel se mueve baja a 30 cuadros por segundo, o se detiene si sus cuadros son caros para ese teléfono;
- a los 9 s sin tocar nada, 30; con el panel cerrado, ni hilo activo ni superficie, y a los 90 s suelta la memoria;
- con calor baja de calidad sin piso; con batería baja o ahorro, hasta calidad media a 30.

## Modos de batería de HyperOS (0.2)

HyperOS guarda sus modos en `Settings.System`: `POWER_SAVE_MODE_OPEN` (ahorro), `POWER_PERFORMANCE_MODE_OPEN` (rendimiento),
`POWER_BALANCED_MODE_OPEN` y `POWER_SUPERSAVE_MODE_OPEN` (extremo). Eso es lo que se lee y se observa, así que el botón y el panel
original siempre coinciden. 0.1 prendía solo el ahorro de Android (`cmd power set-mode`), que HyperOS no mira.

Para cambiarlos, en orden, y cada intento se comprueba volviendo a leer el estado:

1. con Shizuku iniciado por root, el proveedor interno `com.miui.powercenter.powersaver` (su permiso es solo del sistema: ADB no puede);
2. rendimiento: tocar el botón original (`cmd statusbar click-tile …PerformanceModeTileService`), si la persona lo tiene en su panel.
   Si una vez no responde, no se vuelve a probar;
3. escribir el estado propio de HyperOS (`cmd settings put system …`), que su servicio de energía observa.

Si nada funciona se dice por qué y se abre la pantalla de Xiaomi. El ahorro extremo se muestra y nunca se cambia. No se escriben
frecuencias ni se tocan límites térmicos: `scaling_max_freq` solo se lee, para poder decir si el modo cambió algo de verdad.

Shizuku necesita, en Xiaomi, «Depuración USB (ajustes de seguridad)» para escribir ajustes.

## Notificaciones (0.2)

Rediseñar la cortina de HyperOS exige modificar SystemUI (root o ROM). Lo que una app sí puede es mostrar las mismas notificaciones:
página a la izquierda del panel, con acciones, respuesta, descarte y «Panel original». Es opcional (permiso aparte, `NoticeAccess`),
y las de HyperOS, sus avisos emergentes y la pantalla de bloqueo siguen igual. Android 15 oculta a las apps el contenido de las
notificaciones con códigos de verificación.

`tools/fakemiui` + `tools/emulator/system.py`: la app real en Android 15 junto a un centro de batería de Xiaomi de mentira, con las
mismas claves, permisos y nombres. Corre si el commit dice `[emulador]`.

## Persistencia del servicio en HyperOS (0.2.1)

**Causa.** Al sacar una app de recientes, HyperOS no hace lo que hace Android: llama a su propio limpiador (`ProcessSceneCleaner`,
«SwipeUpClean»), que cierra **todos** los procesos del paquete. Se salva una app con servicio de accesibilidad solo si está en su lista
dinámica (`ProcessPolicy.updateDynamicWhiteList`), que para una app instalada por la persona exige

- `(feedbackType & 7) != 0`: hablado (1), háptico (2) o audible (4); y
- al momento de limpiar, un servicio en primer plano o `adj <= 200` (`isProcessImportant`). Un servicio de accesibilidad conectado da 100.

Hasta 0.2.0 LR System declaraba `feedbackGeneric` (16), así que quedaba afuera. Cerrado el proceso, Android marca el servicio como
caído y pide reiniciarlo; HyperOS consulta «Inicio automático» (`AppOps 10008`, `canRestartServiceLocked`) y, sin ese permiso, lo rechaza.
Un servicio caído no se vuelve a conectar hasta que se apaga y se prende: eso es «No funciona correctamente».

Fuentes: código descompilado de MIUI 14 (`chrmhoffmann/miui-services`) y de HyperOS 1.0.4 / Android 14 (`raghavt20/miui-services`), SD Maid n.º 2892 (mismo síntoma; el cambio de tipo, probado en MIUI 14) y `SuzalShrestha/reelblock` PR 4 (registros en un Redmi con Android 15).
**HyperOS 3 no está publicado: que conserve esa regla se comprueba en el teléfono.**

**Qué se hizo.**

1. El tipo es `feedbackHaptic|feedbackGeneric`. Es lo que el panel hace (vibra bajo el dedo). Una prueba impide volver atrás.
2. `Health` separa permiso dado, servicio conectado y servicio con su franja puesta. Antes, el permiso solo ya se mostraba como listo.
3. `Diary` guarda cuándo se conectó y cómo terminó, y lee de `ApplicationExitInfo` por qué se cerró el proceso. No vigila nada.
4. Una excepción al preparar el panel ya no cierra la app; buscar la linterna ya no espera a las cámaras en el hilo principal al arrancar;
   cerrar la vista previa ya no deja sin novedades al panel.
5. Red de seguridad: si Android registra un cierre por recientes con el servicio conectado, la app deja de dejar su tarjeta
   (`finishAndRemoveTask` al salir). En un teléfono donde el punto 1 alcanza, no cambia nada.

**Qué no se hace.** Ni servicio en primer plano, ni alarmas, ni reinicios propios, ni proceso aparte (HyperOS cierra el paquete entero), ni
volver a prender el permiso. Si HyperOS cierra el proceso, la app no puede avisar hasta que se la abre: no hay nada corriendo.

`tools/emulator/service.py` recorre los siete casos en Android 15 (commit con `[servicio]`). Android puro no tiene el limpiador de Xiaomi:
ahí se comprueba que se cumplen las dos condiciones que su código mira.

## Cierre del agujero, giro y brillo (0.2.2)

- **Cierre.** `ui/Collapse` es un shader sobre la imagen que ya está: la luz se enrosca, cae al centro y termina en un punto. Va atado al
  panel (`Motion.fallen`) y no a un reloj: acompaña al dedo, se puede arrepentir a mitad de camino y termina antes que la última pieza.
- **Giro.** El motor se rendía al tercer tropiezo gráfico *de toda la vida del proceso*, y si el panel se reabría con la misma superficie
  nadie volvía a avisar que había imagen viva. No se notaba porque HyperOS cerraba la app seguido; con el servicio persistente quedaba
  quieto. Ahora cada apertura empieza de cero y, si a los 3,5 s no hay cuadros nuevos, el motor arranca otra vez (una vez por apertura).
- **Brillo.** El mínimo es 1 y no el que declara el teléfono. La pantalla tiene su propio piso y Android no baja de ahí. 0 no se usa: es apagada.
- **Desbloqueo.** Con `USER_PRESENT` la franja vuelve aunque el bloqueo todavía conteste que está, también si con la huella ese aviso llega
  antes que el de pantalla encendida (`Unlocked`, con pruebas).

Sin compilar en GitHub todavía. Probado: física del cierre, shader (Skia) y motor con Android simulado. `tools/emulator/hole.py` corre con `[agujero]`.

## Notificaciones por app y grabador de Xiaomi (0.2.3)

- **Descartar y desactivar son dos cosas.** Mantener apretada una notificación muestra las dos: «Descartar» la quita, y «Avisos de esta app»
  abre el interruptor de Android para esa app y nada más. Ninguna app común puede cambiar ese interruptor por su cuenta: Android lo reserva
  para la persona. «Elegir qué apps avisan» lleva a la lista completa, para volver a activar una que ya no manda nada.
- **Lo descartado no vuelve.** Android tarda en sacarla, y si se leía la lista en el medio, reaparecía un instante (`Leaving`). Y al irse la
  última de un grupo quedaba sola su cabecera: ahora se va con ella (`withHeads`).
- **Grabador.** Faltaba porque LR nunca tuvo ese botón; no era una incompatibilidad. Se busca `com.miui.screenrecorder` y se usa el botón que
  *ese* teléfono declara. Con Shizuku se toca ese mismo botón (`cmd statusbar click-tile`), igual que el modo rendimiento. Sin Shizuku, o si
  no lo acepta, abre su pantalla o el panel de Xiaomi. No hay grabador propio. Android contesta «bien» a esa orden aunque el panel no la
  atienda: que de verdad empiece a grabar **se comprueba en el 12T Pro**. Teléfono › Copiar informe dice qué se encontró.

### Correcciones antes de compilarla

- **«Sin notificaciones» solo si es cierto** (`Door`). Con el permiso dado pero sin conexión, algo que HyperOS puede dejar así al cerrar la app, la
  página quedaba vacía o mostraba la lista vieja. Ahora pide la conexión dos veces como mucho, solo con el panel abierto; si no llega, lo
  dice y abre el permiso. Teléfono › Copiar informe dice si está conectada.
- **El botón tocado es el que se aprieta** (`stillThere`). Iba por posición: si la app cambiaba sus botones en ese instante, podía apretar otro.
  Se busca en la notificación como está ahora; si ya no está, se avisa. Las respuestas también usan la última versión, no la del momento
  en que se cerró el panel.
- **Lo que Android no quitó vuelve a verse** a los 2,6 s de descartarlo. Antes quedaba oculto hasta la siguiente novedad.
- **Wi‑Fi**: al reabrir el panel sin red ya no muestra la banda de la conexión anterior.
- **Sonido, No molestar y linterna**: un rechazo de HyperOS se avisa y no cierra la app, que se llevaba el servicio con ella.
- **Franja**: si Android no da la ventana del panel, el movimiento no queda esperando al dedo (gastaba batería sin mostrar nada).

## Agujero fuera de lugar (0.2.4)

Desde la segunda apertura, el agujero aparecía a la mitad de tamaño, abajo a la izquierda y cortado en el centro. `TextureView`, al ocultarse y
volver, rehace su capa y devuelve el lienzo al tamaño de la vista sin avisar; LR seguía dibujando a la escala de su calidad (0,5) y llenaba
un cuarto. La posición (`Beside`) siempre estuvo bien. Ahora el último paso cubre el lienzo que haya, medido en cada cuadro, y la vista
vuelve a pedir el suyo. `tools/emulator/place.py` lo comprueba al reabrir, al girar y al cambiar el tamaño de la pantalla.

## El botón de grabar no hacía nada (0.2.5)

`cmd statusbar click-tile` solo le llega al botón de otra app si Android lo tiene conectado: con el panel del sistema abierto y hasta medio minuto
después. Si no, guarda el toque y contesta «bien» igual. LR cerraba su panel, tocaba con el de Xiaomi también cerrado y, como la respuesta era
«bien», nunca pasaba a la alternativa. Ahora (`phone/Recorder`, `press`):

1. abre el panel del sistema, espera a que el botón quede conectado, lo toca una vez y vuelve a cerrar. Si no se conecta no lo toca: ese toque
   guardado podría arrancar una grabación más tarde;
2. mira si el grabador reaccionó: sus servicios en marcha y sus ventanas, antes y después (`link/Awake`, solo lectura);
3. si no reaccionó, abre la pantalla del grabador, y desde ahí se graba con su botón rojo. Lo recuerda: la próxima vez la abre directo, hasta
   que el grabador se actualice o su botón entre o salga del panel de Xiaomi.

Sin Shizuku abre la pantalla del grabador, no la de sus ajustes; esa queda para mantener apretado. `tools/emulator/record.py` lo comprueba con un
grabador falso y el Shizuku real, también contra la 0.2.4 (commit con `[grabador]`). **Si el centro de control de HyperOS 3 entrega ese toque se
sabe solo en el teléfono**; si no lo hace, queda el paso 3. Teléfono › Copiar informe dice cómo terminó y qué puertas declara el grabador.

## La isla de HyperOS no se podía tocar (0.2.6)

**Causa.** No era HyperOS: era la franja de LR. Es una ventana de accesibilidad de lado a lado de la barra de estado, y Android pone ese tipo de
ventana por encima de todas las del sistema, también de la isla. Consumía todos los toques, y el gesto hacia abajo abría el panel de LR. No es
propagación de eventos (Android elige **una** ventana cuando el dedo baja, y no pasa el toque a la de abajo) ni un gesto reservado.

**Qué se hizo.** La franja sigue siendo una sola, pero con `AttachedSurfaceControl.setTouchableRegion` (API pública, Android 13) se le dice a
Android que un tramo del centro no es de ella. Ahí decide la ventana de abajo, como si LR no estuviera: toque, toque largo, costados y bajar.

- **Dónde** (`IslandSigns.place`): alrededor de la cámara, 40 % del ancho. En la captura del 12T Pro, la isla de música ocupa el 28 %. Se ajusta en
  Panel › Isla de HyperOS.
- **Cuándo** (`phone/Island`): HyperOS no avisa a nadie que mostró la isla, así que se mira lo que la hace aparecer: algo sonando o recién pausado
  (10 min), una llamada o una notificación con `miui.focus.*`. Ante la duda se deja libre. Si había una isla sin anunciar, el primer toque se
  pierde y desde el segundo es de ella, por un minuto.
- **Sin permisos nuevos.** Leer las ventanas (`canRetrieveWindowContent`) diría el tamaño exacto, a cambio de poder ver toda la pantalla. No se pide.
- Volver a mandar el toque con `dispatchGesture` se descartó: otro permiso, demora, y ni el toque largo ni el arrastre salen igual.

**Límite.** Si la isla está agrandada, sus esquinas de arriba, a la altura de la barra de estado y fuera de ese tramo, siguen siendo de LR.

`tools/fakeisland` + `tools/emulator/island.py` lo reproducen en Android 15 con una isla falsa debajo de la franja, primero contra la 0.2.5 (commit con
`[isla]`). **Que la isla de Xiaomi reciba esos toques se comprueba solo en el teléfono.**

## Avisos del sistema, iconos y apertura (0.2.6)

- **Avisos del sistema** (`Backstage`). HyperOS no muestra en su panel la mayoría de los «… se está ejecutando», pero se los entrega a quien lee las
  notificaciones. Los que no se pueden quitar, no tienen botones y no muestran nada en curso quedan plegados al final. No se pierde ninguno, y
  manteniendo apretado uno se lo cambia de lugar. «Mostrar sobre otras apps» lo causa el punto de 1 × 1 de la propia LR.
- **Iconos.** `getApplicationIcon` en HyperOS pasa por el tema: si el tema no tiene dibujo para una app, achica su icono y lo pone sobre una placa.
  Ahora se carga el de la propia app, y mide 26 dp en vez de 20. Los de la barra de estado los dibuja HyperOS y LR no los puede cambiar.
- **Apertura.** 98 % en ~560 ms (antes ~370), la mitad de velocidad máxima, y un tirón rápido ya no la hace aparecer de golpe. El agujero nace de un
  punto de luz y se despliega: es la caída del cierre al revés (`Motion.unborn`). Va atado al panel, así que acompaña al dedo.

## Lo que no es obvio

- **Una ventana por encima de la barra de estado no recibe sus *insets*.** Android solo se los da a las que están debajo. Por eso
  los márgenes y la visibilidad se piden a `currentWindowMetrics`, y un punto transparente de 1 × 1 debajo de la barra avisa cuando
  una app la oculta (permiso «Mostrar sobre otras apps»). Sin ese permiso, se pierde el primer toque arriba a la derecha.
- **`targetSdk 34` a propósito:** desde 35, el No molestar que activa una app es una regla propia y no puede apagar el que prendió la persona.
- **Cerrado, el panel no tiene superficie** (`GONE`) y su ciclo de vida baja a `CREATED`: el reloj de Compose se detiene.
- **Un cambio por Shizuku se da por hecho solo cuando Android lo confirma** (se vuelve a leer el estado, hasta 3 s).
- En horizontal no hay franja: responde HyperOS. Con el teléfono bloqueado sí, desde 1.0, si «Panel › Pantalla de bloqueo» está prendido.

## Sin comprobar en el 12T Pro

Si el modo cambia los límites del procesador, qué camino acepta su HyperOS para rendimiento, si respeta el desenfoque por cuadro, el
costo del agujero en su GPU y la fluidez. Todo eso lo contesta la app: Teléfono › Medir y después Copiar informe.

## LR Optimizer y LR Settings en el panel (0.2.7)

Dos botones nuevos en el lugar de LR Center (`Tile.optimizer`): LR Optimizer abre la app y LR Settings abre esa página (`dev.absolutelr.optimizer.OPEN`, `page=settings`).
A quien viene de 0.2.6 le aparecen una sola vez y el resto queda en su orden; si los saca, no vuelven. Cuenta la definitiva o, si no está, la de prueba. Sin LR Optimizer
instalada no se dibujan, igual que el de LR Center sin LR Center. `[ecosistema]` lo prueba en Android 15 abriendo el panel con el dedo (`tools/emulator/ecosistema.py`).

## 1.0

### El panel no abría a la primera

Eran varias causas distintas, y todas terminaban igual: el primer gesto no servía y el segundo sí. Con la 0.2.7 en Android 15 se reprodujeron tres: el gesto
corto (0 de 5), al salir de una app en pantalla completa sin el permiso de mostrar sobre otras apps (0 de 6) y en el instante de desbloquear (0 de 6). El resto
sale de leer el código. Cuál de todas pasaba en el 12T Pro lo dice el teléfono.

- **Franja apartada de más** (`PanelWindow.listen`). Al ocultarse la barra (video, juego) la franja se aparta. Para volver se miraba una sola vez, y Android avisa
  por un camino y contesta por otro: si todavía decía «oculta», quedaba apartada hasta la próxima novedad. Sin el permiso de mostrar sobre otras apps, además,
  volvía hasta 2,5 s tarde. Ahora vuelve a mirar varias veces y, mientras está apartada, no deja de hacerlo.
- **Franja quitada y puesta con cada novedad** (`arrange`): al desbloquear, al girar, al cambiar el tema. Un gesto en el medio no encontraba a nadie. Ahora la que
  está se queda y solo se ajusta. Con el panel en el bloqueo tampoco tiene que volver al desbloquear: ya está.
- **Gesto corto** (`Pull`). Había que bajar casi un décimo de la pantalla, o ir a 500 dp/s; si no, se cerraba. Ahora alcanza con la mitad, y si el sistema se lleva
  el dedo cuenta lo que ya había hecho.
- **Página sin cargar** (`Notices`). La lista se pedía con la página ya abriéndose, y «Sin notificaciones» aparecía antes de haberla leído. Ahora se lee al apoyar el
  dedo, dice «Cargando» hasta saberlo, una notificación que no se puede leer no se lleva a las demás, y un fallo se reintenta. La conexión se revisa al encender la
  pantalla. `requestRebind` solo no hace nada si Android cree que nunca la soltó: antes va `requestUnbind` (Android 14).
- **Centro de la barra**: el lugar de la isla baja de 40 % a 34 % del ancho (la de música mide 28 %). Ahí, con una isla posible, sigue abriendo HyperOS.

Teléfono › Copiar informe termina con los últimos movimientos de la franja y del panel, con su hora: si vuelve a pasar, dice cuál fue.

### Pantalla de bloqueo

El panel es una ventana de accesibilidad, y Android las pone por encima del bloqueo. No lo abre ni lo esquiva.

- `Veil`: las notificaciones siguen lo que la persona eligió en Android (y por app). Ante la duda, sin contenido. Lo oculto no llega a la interfaz: se reemplaza al leer.
  Al apagar la pantalla se borra lo leído, y una lectura que había empezado antes no cuenta (`epoch`).
- `Lock` + `UnlockActivity`: lo que abre una pantalla cierra el panel, pide el bloqueo de Android y recién entonces se hace. Si HyperOS no deja mostrar esa pantalla
  (permiso «Mostrar en pantalla de bloqueo»), se hace cuando la persona desbloquea. Vence a los 45 s o al apagar la pantalla.
- Wi‑Fi, datos, Bluetooth, ubicación, avión y NFC piden desbloquear: quien encuentre el teléfono no tiene que poder dejarlo sin red. Linterna, brillo, volumen,
  música y no molestar no.

### Fondo animado (`core/wall`)

El motor de LR Launcher (rama `launcher-7-optimizer`) como `WallpaperService`, con la luz de la imagen del Design System. En un módulo aparte para no tocar el agujero del
panel, que usa otra versión. Siempre a la resolución de la pantalla y a 60; a 30 con ahorro, calor o si no llega. Solo dibuja mientras se ve.

Dónde va (bloqueo, inicio o los dos) lo pregunta Android; ninguna app puede elegirlo sola. **Hay informes de que HyperOS no muestra en el bloqueo fondos animados de otras
apps**, así que también está el video. `tools/wall/film.c` lo filma con los mismos shaders: el bucle cierra exacto porque todo lo que se repite entra un número
entero de veces (`LOOP`).

`tools/emulator/bloqueo.py` (commit con `[bloqueo]`) prueba todo lo anterior en Android 15, y los gestos también contra la 0.2.7.
