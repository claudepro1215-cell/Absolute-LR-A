# Arquitectura

Absolute LR ejecuta el cliente original de Minecraft Java Edition en Android. No contiene código ni archivos del juego:
los baja de los servidores de Mojang en el teléfono.

## Decisión principal: opción C, modular

Se comparó hacer un fork de Fold Craft Launcher (A), usarlo de backend con interfaz propia (B) o armar módulos propios
que reutilicen piezas (C).

| | Fork de FCL | Módulos propios sobre su capa nativa |
|---|---|---|
| Qué se hereda | 9 MB de fuentes Java y Kotlin: interfaz, núcleo de HMCL, controles, multijugador | La capa nativa, LWJGL adaptado, los Java y 45 archivos de puente |
| Proceso del juego | El mismo que la interfaz (`JVMActivity` no declara `android:process`) | Propio (`:game`) |
| Seguir a FCL | Fusionar cambios en archivos que tocamos | Cambiar un commit en `upstream/fcl.lock` y revisar tres parches |
| Probar sin teléfono | Casi nada está separado de Android | `:core` es Kotlin puro y corre en cualquier computadora |

En FCL 1.3.5.4 todo vive en un solo módulo de Gradle, y la interfaz y el arranque se importan entre sí. Por eso B y C
terminan siendo lo mismo: para usarlo de backend hay que cortar justo por donde corta C.

## Módulos

```
:app      interfaz (Compose), GameActivity en :game, controles, cuenta cifrada, diagnóstico
  └ :engine   Android + NDK: Java dentro del proceso, runtimes, medidor, tareas aisladas en :tools
      ├ :core     Kotlin puro: versiones, descargas, argumentos, política de JVM, cuentas, estadísticas, causas de fallos
      └ upstream/  FCL 1.3.5.4 por commit + parches propios; se baja al compilar, no se copia al repositorio
```

| Tema pedido | Dónde está |
|---|---|
| Autenticación | `core/Auth.kt` (flujo oficial), `app/App.kt` `AccountStore` (AES-GCM con Android Keystore) |
| Descarga e instalación | `core/Downloader.kt`, `core/Installer.kt` |
| Instancias y configuración | `core/Store.kt` |
| JVM | `core/JvmPolicy.kt` decide, `engine/GameLauncher.kt` ejecuta |
| Bibliotecas nativas y renderizadores | `upstream/`, `engine/Runtimes.kt`, `core/Launch.kt` |
| Mods y shaders | `core/Installer.kt` (`Fabric`, `Modrinth`), importación en `app/ui/Launcher.kt` |
| Medición local | `engine/PerfRecorder.kt`, `core/Performance.kt`; nada sale del teléfono |
| Diagnóstico | `core/Doctor.kt`, `DiagnosticsProvider` |

## Procesos

- **Principal:** la interfaz. Se cierra mientras se juega y Android la reconstruye al volver.
- **`:game`:** Java, el juego y el driver. Un cierre nativo no se lleva la interfaz, que después le pregunta a Android por qué terminó.
- **`:tools`:** trabajos que terminan el proceso, como crear el archivo de clases o preguntarle al driver qué soporta.

## Camino de un cuadro

`Minecraft → Java (en el proceso) → LWJGL adaptado → API gráfica → driver → superficie`

| Renderizador | Traducciones | Versiones |
|---|---|---|
| Vulkan del juego | Ninguna | 26.2 en adelante |
| MobileGlues | OpenGL → OpenGL ES | Todas, con una capa para el modo antiguo |
| Zink | OpenGL → Vulkan | Hasta la 26.2 |
| NG-GL4ES, GL4ES | OpenGL → OpenGL ES | Hasta la 26.2 y la 1.21.4 |

VirGL queda afuera: dibuja en un servidor aparte, y FCL lo retiró de la app y lo dejó como complemento.

## Lo que se agregó al motor

1. `0001-frame-trace`: una marca de tiempo por cuadro presentado. FCL solo tiene un contador que se lee una vez por segundo, y con eso no hay 1 % ni 0,1 % más lento.
2. `0002-report-every-exit`: avisa también cuando el juego se cierra bien, para terminar la medición y volver al launcher.
3. `0003-sdl-dialog-without-material`: los avisos de SDL usan los diálogos de Android y evitan sumar una biblioteca de interfaz al proceso del juego.

## Seguridad

- Solo HTTPS. Todo archivo se compara con el SHA-1 publicado y aparece por renombrado: nunca queda uno a medias.
- Las rutas que vienen de la red no pueden salir de su carpeta (`safeChild`).
- La app nunca pide ni ve la contraseña. El token no se escribe en los registros ni en el diagnóstico.
- Sin cuenta verificada solo se abre la demo que Mojang incluye en el juego. `LaunchPlanner` se niega a armar otro arranque.
- La automatización por adb existe únicamente en la compilación de depuración.
