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
| `panel/PanelWindow` | La franja del gesto, el panel, el resorte, el desenfoque y la medición de cada apertura |
| `panel/Deck` | Qué hace cada botón. Tocar: la acción, o la pantalla de Android si no se puede. Mantener: siempre la pantalla |
| `phone/Phone` | Lee y cambia el teléfono. Escucha solo con el panel abierto |
| `link/Orders` + `LinkService` | Las 24 órdenes exactas que acepta el proceso con permisos de ADB (Shizuku). Se va a los 30 s |
| `phone/Audit` | Informe del teléfono |

## Lo que no es obvio

- **Una ventana por encima de la barra de estado no recibe sus *insets*.** Android solo se los da a las que están debajo. Por eso
  los márgenes y la visibilidad se piden a `currentWindowMetrics`, y un punto transparente de 1 × 1 debajo de la barra avisa cuando
  una app la oculta (permiso «Mostrar sobre otras apps»). Sin ese permiso, se pierde el primer toque arriba a la derecha.
- **`targetSdk 34` a propósito:** desde 35, el No molestar que activa una app es una regla propia y no puede apagar el que prendió la persona.
- **Cerrado, el panel no tiene superficie** (`GONE`) y su ciclo de vida baja a `CREATED`: el reloj de Compose se detiene.
- **Un cambio por Shizuku se da por hecho solo cuando Android lo confirma** (se vuelve a leer el estado, hasta 3 s).
- Con el teléfono bloqueado o en horizontal no hay franja: responde HyperOS.

## Sin comprobar en el 12T Pro

Que HyperOS entregue el gesto a la franja, el desenfoque entre ventanas, los nombres de las órdenes en su versión de Android, el
rango real del brillo y la fluidez. El informe de la app (Teléfono › Copiar informe) responde casi todo.
