# Qué cambia Absolute LR frente a Starling 0.9.3

Base: `starling-client/starling` v0.9.3 (commit `256c8a8ee9` de esta rama, sin cambios). Todo lo de abajo está en commits separados y se puede quitar por partes.

Dónde se probó cada cosa:

- **GPU por software (lavapipe, Vulkan 1.4, x86):** los programas de cada pack se arman y dibujan de verdad. Sirve para saber si algo funciona, no cuántos FPS da un teléfono.
- **ARM64 (Neoverse N2, 4 núcleos, GitHub Actions):** tiempos de CPU.
- **Android 14 en un emulador que traduce ARM:** que el APK se instala, abre, muestra sus páginas y prepara el juego hasta donde se puede: baja y verifica los 5217 archivos de Mojang y Java. El Java para ARM64 se cierra dentro del traductor del emulador, así que ahí no se llega a un mundo.
- **Teléfono (Adreno 730):** nada todavía. Donde importa, está dicho.

## Problemas con causa confirmada

| Problema en 0.9.3 | Causa | Estado |
|---|---|---|
| Revelation cierra el juego en el primer cuadro | Un programa de cómputo lee, muestrea y escribe el mismo buffer; las dos lecturas usaban una sola copia y Vulkan no admite los dos usos a la vez | Corregido: dos copias. Dibuja con 47 programas |
| Cualquier pack que provoque un rechazo así cierra el juego, y lo vuelve a cerrar en cada inicio | Nadie escuchaba los errores de la GPU durante un cuadro, y wgpu termina el proceso | Corregido: el error completo queda en el registro, el pack se apaga y el juego lo dice |
| Programas de Revelation (12) y Spectrum (1) omitidos | Se exigía formato a imágenes de solo escritura, que GLSL permite declarar sin él | Corregido: toman el de su textura |
| Al elegir un perfil de un pack faltan sombras, luces o pasadas, o sobran pasadas | Los interruptores del perfil llegaban al código del shader pero no a `shaders.properties` | Corregido: 21 de 126 combinaciones de pack, perfil y dimensión estaban mal |
| Los packs tardan en cargar | Cada programa se traducía de a uno en un solo hilo | Hasta cuatro hilos, con el mismo resultado |
| Un pack que tira el controlador gráfico vuelve a hacerlo en cada inicio | El pack seguía elegido y nada recordaba la caída | Corregido: a la primera reintenta sin los pipelines guardados; a la segunda lo apaga y lo nombra |
| Los pipelines guardados dejan de guardarse para siempre | Pasados 64 MiB no se escribía más y quedaba el archivo viejo | Corregido: avisa y empieza de nuevo |

El efecto de los perfiles, por pack:

- **Photon ULTRA:** 7 programas fallaban y faltaban sombras y luces de colores. Ahora 0 fallas y 44 programas contra 38.
- **Super Duper Vanilla POTATO y LOW:** corrían 5 y 2 pasadas de pantalla completa de más. LOW es el que Auto elige en un teléfono de gama alta.
- **Complementary v4 EXTREME:** faltaba `composite3`.
- **Glimmer:** `potato` y `toaster` corrían una pasada de más; a `dgpu` le faltaba `shadowcomp`.

## Mediciones

Traducir 7 packs, mediana de 7 vueltas en ARM64:

| | Tiempo | Frente al original |
|---|---|---|
| Original, un hilo | 5289 ms | |
| Cuatro hilos | 1869 ms | −65 % |
| Cuatro hilos, compilado con LTO | 1680 ms | −68 % |

Memoria mientras traduce: entre 1 y 22 MB más (Photon 127 → 149, Complementary 224 → 231). El resultado es idéntico en 159 cargas de 12 packs. Compilar para Cortex-A78 no mejoró (1705 ms) y no se incorporó.

No hay medición de FPS, temperatura ni consumo: hace falta el teléfono.

## Packs

12 packs con los límites de un teléfono (30 valores entre etapas, 16 muestreadores), dibujados en la GPU por software con terreno vacío: prueba que cargan y corren, no que se vean igual que en Iris.

- **Cargan todos sus programas y dibujan:** Base-460C, Bliss, Complementary Reimagined, Complementary v4, Glimmer, MakeUp Ultra Fast, Octray, Photon, Spectrum, Starling Visuals, Super Duper Vanilla.
- **Revelation:** dibuja sin `deferred3` (reconstrucción de nubes). Es del pack: lee con `usampler2D` un buffer que declara `R8I`.

## Otros cambios

- **Half Precision** (Shaders, apagado): los colores del terreno o de todo el pack en 16 bits. El mecanismo ya estaba en Starling y nada lo pedía. Dibuja lo mismo en la GPU por software, que lo ignora; en Adreno no está medido.
- **Identidad:** nombre, símbolo, icono, tema negro con acento azul y launcher en español si el teléfono está en español. La tabla está en `crates/sunrise-client/src/launcher_language.rs`; un texto que no esté ahí sale en inglés.
- **Servicios de Starling y Sunrise:** no se usan su inicio de sesión, sus actualizaciones ni su telemetría, como pide la licencia. El inicio de sesión de Microsoft necesita un registro propio (`ABSOLUTE_MSA_CLIENT_ID`). Tampoco funcionan los mods nativos de la tienda, que se compilan en su servidor.

- **Launcher:** "Vulkan / GPU batching" y "Vulkan / compatibility" eran la misma configuración con dos nombres; queda una sola opción Vulkan. Shaders abre en Modrinth. El mensaje de una página ya no se arrastra a las demás.
- **Quitado a propósito:** el inicio con Ely.by (un servicio de cuentas que no comprueba la compra del juego) y la descarga de los botones táctiles de Bedrock. Los controles usan los dibujos propios que Starling ya traía.

## Causas por probar

- **Tirones al entrar a zonas nuevas con shaders:** Starling 0.9.3 arma los pipelines de a uno en Adreno 600 a 730 porque el compilador de Qualcomm se cae al hacerlo en paralelo (#1399, #1413, #1428). No se tocó: es estabilidad.
- **MakeUp carga como si no hubiera shader al primer intento** (#1505): no apareció acá.
- **Turnip:** Starling ya lo carga si se importa desde el launcher. Sin el teléfono no hay forma de decir si conviene al controlador de Qualcomm.

## Riesgos

- La protección ante caídas depende de lo que Android informe sobre el cierre anterior.
- Traducir en cuatro hilos usa más memoria por unos segundos.
- Es una versión de prueba: conviene instalarla junto a Starling, no en su lugar. Usa otra carpeta y no toca sus mundos.

## Pruebas

- `cargo test -p sunrise-shaders`: 386 unitarias y 147 de integración.
- `gfx::pack_post` sobre Vulkan: 207 pasan; 2 fallan y también fallan en el original (`the_renderers_macros_answer_per_buffer_blending` necesita una pantalla; `without_final_the_colortex0_copy_encodes_served_light`).
- Packs reales: `ABSOLUTE_PACKS=CARPETA cargo test -p sunrise-client-render --no-default-features --lib real_packs_draw -- --ignored --nocapture`.
- Traducción y perfiles: `cargo run --release -p sunrise-shaders --example pack_report -- PACK --profiles --varyings 30`.
