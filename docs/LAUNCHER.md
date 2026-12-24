# LR Launcher 2.0

Rama `launcher-2`, a partir de `main` (1.2). `main` y `tweak-1` no se tocaron.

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

Es el motor de LR Gaming (`apps/gaming`, OpenGL ES 3) llevado a un módulo aparte, con tonos, pantalla vertical y una política de
consumo propia. LR Gaming sigue con su copia; cuando las ramas se junten puede usar este módulo.

El recorrido de la luz se calcula solo cuando cambia la composición y queda en texturas; cada cuadro es apenas leerlas. Se dibuja en su
propio hilo, en una superficie detrás de la interfaz, y el agrandado lo hace el hardware de la pantalla.

| Consumo | Cuadros por segundo | Resolución | Otros |
|---|---|---|---|
| Fluido | 60 | 60 % | polvo |
| Equilibrado (de fábrica) | 30 | 50 % | polvo |
| Bajo consumo | 12 | 34 % | sin polvo; tampoco se piden 120 Hz |
| Quieto | 0 | 50 % | se dibuja una vez |

- Baja solo a bajo consumo con el ahorro de batería, con 20 % o menos sin cargar, o si Android avisa que el teléfono está caliente.
- Con la caja de apps abierta baja a 12, para no competir con el desplazamiento de la lista.
- Fuera de vista no dibuja; al minuto y medio devuelve su memoria.
- Personalizar › Fondo muestra lo que de verdad está dibujando, medido.
- Si el teléfono no puede, queda una imagen fija. Si el Launcher se cerrara dos veces seguidas al arrancar, el agujero se apaga
  (`StartGuard`).

## LR Gaming y LR Center

`LrApp` tiene los paquetes: `dev.absolutelr.gaming` y `dev.absolutelr.center`. El nombre y el ícono son los que declara la app
instalada, así que no pueden quedar viejos. Android avisa cuando se instala, actualiza o quita una app: no hay consultas repetidas.

Estados: lista, desactivada, no instalada, o Android rechazó la apertura. Los tres últimos abren un panel con la explicación y la salida
real. El ícono de respaldo de LR Gaming (`lr_gaming_mark`, `lr_gaming_ground`) es el de `LR-Gaming-ci19.apk`; sus trazos se compararon con
los del APK.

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
