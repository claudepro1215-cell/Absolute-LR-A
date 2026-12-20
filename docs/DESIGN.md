# LR Design System v0.1

Código: `core/designsystem`. Compose `foundation` + `ui` solamente: los componentes LR
se dibujan desde cero, no son widgets Material con otro color.

## Color

| Token | Valor | Uso |
|---|---|---|
| `background` | Grafito `#080B10` | Fondo de toda app LR |
| `surface` | Titanio `#18212B` | Tarjetas, paneles |
| `surfaceRaised` | `#202B37` | Campos, botones secundarios, pistas de barras |
| `outline` | Blanco frío 12 % | Bordes de 1 dp |
| `accent` | Cian `#56CFE1` | Foco, estado activo, dato estimado, botón primario |
| `accentContainer` | Azul profundo `#173B57` | Reservado para estados seleccionados grandes |
| `textPrimary/Secondary/Tertiary` | Blanco frío 100 / 70 / 45 % | Jerarquía de texto |
| `positive / warning / critical` | `#7BD3A7` / `#E8B65A` / `#F07167` | Solo estados (térmico, alertas) |

Regla: el cian nunca es un relleno grande. Si una pantalla tiene más de dos elementos
cian a la vez, sobra alguno.

## Tipografía

Fuente del sistema (Roboto en LineageOS) hasta elegir y licenciar una propia; se cambia
en un solo lugar (`Typography.kt`). Escala: display 64 · title 24 · headline 17 ·
body 15 · label 13 · caption 12. Las cifras usan dígitos tabulares (`tnum`) para que los
valores que cambian (MHz, °C, mA) no hagan saltar la fila.

## Espaciado y forma

Grilla de 4 dp (`xxs 2 … xxxl 48`). Radios: 10 / 16 / 24 dp y pastilla.

## Motion

- Paneles (cajón, hojas): resorte con amortiguación 0,92, rigidez 520. Sigue al dedo 1:1
  y se asienta sin rebote visible.
- Cambios chicos (presión, tags): amortiguación crítica, rigidez 1400.
- Presión: escala 0,96 en vez de ripple (una sola propiedad de capa, más barato) +
  vibración corta en pulsación larga.

Los valores son punto de partida: se ajustan con trazas Perfetto en el teléfono.

## Componentes v0.1

`LrText`, `LrCard`, `LrSectionHeader`, `LrButton` (Primary / Secondary / Quiet), `LrTag`
con tonos, `LrMetricRow`, `LrProgressBar`, `LrSparkline`, `LrSearchField`, `LrIcon` +
`LrIcons` (búsqueda, cerrar), modificador `lrPressable`.

## Íconos de las apps

Marca común: anillo sobre grafito. Launcher = anillo cian + punto; Center = indicador;
Camera = anillo + lente cian. Íconos adaptativos con versión monocromática (íconos
temáticos de Android 13+).

## Fondo de pantalla

El launcher deja ver el fondo del sistema y solo agrega un degradé grafito suave arriba
y abajo para que el texto se lea. **Pendiente:** no tengo en esta sesión el fondo que
definimos antes. Si me lo pasás, ajusto el degradé y los tonos al fondo real y lo
agrego como recurso del sistema de diseño.
