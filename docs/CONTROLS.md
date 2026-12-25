# Controles táctiles

## Camino de un toque

`Android → TouchControls → TouchEngine → CallbackBridge (motor de FCL) → GLFW o SDL → Minecraft`

El juego y los controles viven en el mismo proceso, `:game`. El launcher solo comparte con ellos un archivo:
`files/launcher/controls.json`, que se escribe entero o no se escribe. El juego lo vuelve a leer al pasar al frente y al elegir un perfil
desde un menú, así que se puede cambiar de perfil sin salir.

| Parte | Archivo | Conoce Android |
|---|---|---|
| Qué significa cada dedo | `core/controls/Engine.kt` | No |
| Perfiles, posiciones y pantallas | `core/controls/Layout.kt` | No |
| Guardado, migraciones y archivos para compartir | `core/controls/Book.kt` | No |
| Teclas del jugador, leídas de `options.txt` | `core/controls/Bindings.kt` | No |
| Importar de Bedrock | `core/controls/Bedrock.kt` | No |
| Dibujo | `app/controls/ControlPainter.kt` | Sí |
| Sobre el juego | `app/game/TouchControls.kt` | Sí |
| Editor | `app/controls/EditorView.kt`, `ControlsActivity.kt` | Sí |

## Decisiones

- **Nada queda apretado sin dueño.** Cada tecla cuenta quién la sostiene. Al abrir un menú, salir de la app, cambiar de perfil o recibir
  una cancelación, se suelta todo y los dedos que seguían apoyados no cuentan hasta levantarse.
- **Un toque más corto que un tick llega igual.** El juego mira las teclas 20 veces por segundo: lo que baja y sube en menos de 50 ms se
  sostiene hasta los 55.
- **Las posiciones son dp desde el borde más cercano**, no porcentajes: el pulgar llega a la misma distancia en cualquier pantalla. En
  las de menos de 340 dp de alto se achica todo por igual.
- **Las teclas son las del jugador.** Si cambió "adelante" dentro del juego, el control manda la nueva.
- **Sin basura ni trabajo de más.** El motor usa arreglos fijos. Los botones se redibujan solo cuando uno cambia y la perilla del joystick
  se mueve sin dibujar. Los eventos se piden sin agrupar (`requestUnbufferedDispatch`). La vibración va después de la tecla.
- **La demora se mide siempre**, desde que el panel informa el toque hasta que se lo entrega al juego, y queda en cada sesión.

## Qué se tomó del comportamiento de Bedrock

Tres esquemas (joystick y tocar, joystick y mira, flechas y tocar), diagonales que aparecen al avanzar, correr empujando a fondo, mirar
deslizando desde Atacar y Usar, soltar la pila manteniendo un espacio, y posición, tamaño y opacidad por botón. Código, dibujos e iconos
son propios. Fuente: las páginas "Controls" y "options.txt (Bedrock Edition)" de minecraft.wiki.

**Una diferencia que no depende de los controles:** en Bedrock se rompe el bloque que se toca. Java Edition siempre actúa donde apunta la
mira, y desde afuera del juego no hay forma de decirle otra cosa. Hace falta un mod; existe TouchController y no está integrado.

## Importar de Bedrock

No hay una API ni una función de exportar. La distribución está en texto dentro de `options.txt`, en
`Android/data/com.mojang.minecraftpe/files/games/com.mojang/minecraftpe`. Desde Android 11 una app común no puede leer esa carpeta de otra y
el selector de carpetas del sistema tampoco la ofrece, así que hay que copiar el archivo afuera y elegirlo a mano.

Se leen `ctrl_interactionModel`, `ctrl_sensitivity_touch`, `ctrl_sprintonmovement`, `ctrl_staticJoystick`, los dos `gfx_show…Button`,
`gfx_thumbstickopacity`, y `X`, `Y`, `Scale` y `Opacity` de `gfx_moveStick`, `gfx_touchDpad`, `gfx_touchButton1` a `5` y `gfx_classicButton1` a `3`.

El archivo dice dónde está el botón 1, no qué hace. La correspondencia de `Bedrock.kt` es una deducción por las posiciones de fábrica; por
eso lo importado se abre en el editor y la app avisa que hay que revisarlo. Mojang puede cambiar el formato cuando quiera.

## Cambiar el formato del archivo

Subir `Book.VERSION` y agregar el paso en `Migrations.steps`. El paso 0 a 1 ya existe: toma la opacidad y la sensibilidad de antes de los
perfiles. Un archivo ilegible se copia a `controls.json.dañado` y se empieza con los perfiles de fábrica.
