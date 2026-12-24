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
| `link/Orders` + `LinkService` | Las 35 órdenes exactas que acepta el proceso con permisos de ADB (Shizuku). Se va a los 30 s |
| `phone/Audit` | Informe del teléfono |

## Movimiento (0.2)

Un valor manda: el dedo mientras toca, un resorte cuando suelta. Cada pieza está atada a ese valor por un resorte propio, más
flojo cuanto más lejos está de la esquina. Por eso llegan una detrás de otra, se demoran detrás del dedo y pueden darse vuelta a
mitad de camino sin saltos (posición y velocidad son siempre continuas). Cada paso es la solución exacta del resorte: el recorrido
es el mismo a 60 y a 120 Hz. Abrir: 98 % en ~370 ms, con lo primero en su lugar a los 150. Cerrar: 98 % en ~250 ms.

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

## Lo que no es obvio

- **Una ventana por encima de la barra de estado no recibe sus *insets*.** Android solo se los da a las que están debajo. Por eso
  los márgenes y la visibilidad se piden a `currentWindowMetrics`, y un punto transparente de 1 × 1 debajo de la barra avisa cuando
  una app la oculta (permiso «Mostrar sobre otras apps»). Sin ese permiso, se pierde el primer toque arriba a la derecha.
- **`targetSdk 34` a propósito:** desde 35, el No molestar que activa una app es una regla propia y no puede apagar el que prendió la persona.
- **Cerrado, el panel no tiene superficie** (`GONE`) y su ciclo de vida baja a `CREATED`: el reloj de Compose se detiene.
- **Un cambio por Shizuku se da por hecho solo cuando Android lo confirma** (se vuelve a leer el estado, hasta 3 s).
- Con el teléfono bloqueado o en horizontal no hay franja: responde HyperOS.

## Sin comprobar en el 12T Pro

Si el modo cambia los límites del procesador, qué camino acepta su HyperOS para rendimiento, si respeta el desenfoque por cuadro, el
costo del agujero en su GPU y la fluidez. Todo eso lo contesta la app: Teléfono › Medir y después Copiar informe.
