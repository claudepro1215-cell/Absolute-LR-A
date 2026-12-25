# Identidad y sistema de diseño

**Símbolo.** Una L que funciona como escuadra y, en su esquina, el trazo que completa la Z. Todo en 45 y 90 grados. La versión
completa tiene un pliegue que le da luz propia a la diagonal; la simplificada es de un color. Archivos en `brand/`; en la app sale
de `design/Glyphs.kt` y de `res/drawable/ic_launcher_foreground.xml` e `ic_mark_mono.xml`, que tienen las mismas coordenadas.

| Dónde vive | Qué define |
|---|---|
| `design/Hues.kt` | Los colores, una sola vez. Los usan la interfaz y lo que se dibuja sobre el juego |
| `design/Glyphs.kt` | Los iconos y el símbolo, en una grilla de 24 y de 96 |
| `ui/Theme.kt` | Tipografía, distancias, duraciones y la forma con esquina cortada |
| `ui/Components.kt` | Botones, líneas, interruptores, deslizadores, paneles |
| `ui/MainActivity.kt` | Navegación (`Route`, `Nav`), barra y mensajes |
| `ui/Home.kt`, `Library.kt`, `InstanceScreen.kt`, `ControlsScreen.kt`, `Measure.kt`, `SettingsScreen.kt` | Una pantalla o un grupo por archivo |

**Reglas.** Fondo negro puro, porque un panel AMOLED lo apaga. Azul ultramar: lo que se puede hacer o está encendido. Cobre: lo que
se está editando. Verde, amarillo y rojo: solo estados. La esquina cortada es del botón principal y de los controles del juego.
Las listas son líneas, no cajas. Ninguna animación dura más de 150 ms y el dedo nunca espera a que termine una.

**Tipografía.** Archivo (licencia OFL, en `brand/`), en cuatro cortes de 41 KB: ancho para lo que se lee de lejos, normal para el resto.
