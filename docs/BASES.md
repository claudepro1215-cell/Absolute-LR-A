# Bases comparadas

Leído del código de cada proyecto en diciembre de 2026. Lo que no se comprobó en un aparato está dicho.

| Base | Qué ejecuta | A favor | En contra | Decisión |
|---|---|---|---|---|
| Fold Craft Launcher 1.3.5.4 (GPL-3.0) | El cliente original | Capa nativa al día: Java 8, 17, 21 y 25, LWJGL 3.3.3 y 3.4.1, SDL3, Vulkan del juego, Turnip y cinco renderizadores | Todo en un módulo; interfaz y juego en el mismo proceso | **Se usa su capa nativa** |
| Amethyst (LGPL-3.0) | El cliente original | Descendiente directo de PojavLauncher, licencia más permisiva | La última estable es de julio y no cubre las versiones más nuevas | Referencia |
| PojavLauncher (LGPL-3.0) | El cliente original | Origen de todo lo anterior | Su desarrollo siguió en Amethyst | Referencia histórica |
| Starling 0.9.3 | Una reimplementación en Rust, solo 26.3 | Sin máquina virtual de Java | No es Java Edition: ni mods de Fabric o Forge ni otras versiones | Alternativa aparte, no se mezcla |

## Riesgos que quedan

- **Actualizaciones de Minecraft.** Una versión nueva puede pedir otro Java, otro LWJGL u otra función de Vulkan. Depende de que FCL lo resuelva y de mover el commit de `upstream/fcl.lock`, o de resolverlo acá.
- **Drivers de Adreno.** El driver de Qualcomm cambia con cada actualización de HyperOS. Turnip viene incluido como segunda opción.
- **Memoria.** Con 8 GB, Java, el driver y Android compiten por la misma RAM. Un pack de shaders pesado puede hacer que Android cierre el juego.
- **Inicio de sesión.** Mojang aprueba una por una las aplicaciones que quieren usar sus servicios. Sin esa aprobación no hay cuenta, solo la demo.
- **Distribución.** El proyecto queda bajo GPL-3.0 por la capa de FCL: quien reciba el APK tiene derecho al código.

## Licencias de lo que va dentro del APK

| Pieza | Licencia |
|---|---|
| Capa nativa y puentes de FCL | GPL-3.0 |
| OpenJDK 8, 17, 21 y 25; Caciocavallo | GPL-2.0 con excepción de classpath |
| LWJGL | BSD-3-Clause |
| MobileGlues, OpenAL Soft | LGPL-2.1 |
| SimpleFPEWrapper | LGPL-3.0 |
| Mesa (Zink, Turnip), GL4ES, NG-GL4ES, ByteHook | MIT |
| SDL | Zlib |
| SPIRV-Cross, AndroidX, Kotlin | Apache-2.0 |

Salen de la lista que publica FCL y de cada proyecto. Minecraft no está en el APK: tiene su propia licencia y se baja de
los servidores de Mojang.
