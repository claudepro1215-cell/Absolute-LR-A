# LZ Launcher

Parte de Absolute LR. Launcher de Android que ejecuta el cliente original de Minecraft Java Edition. No incluye el juego: lo baja de los
servidores de Mojang.

El estado real de cada parte está en [`docs/STATUS.md`](docs/STATUS.md), con la prueba que lo respalda.

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): módulos, procesos y seguridad
- [`docs/BASES.md`](docs/BASES.md): comparación con FCL, Amethyst, PojavLauncher y Starling, riesgos y licencias
- [`docs/CONTROLS.md`](docs/CONTROLS.md): controles táctiles, perfiles e importación de Bedrock
- [`docs/DESIGN.md`](docs/DESIGN.md): identidad y sistema de diseño
- [`docs/PRUEBA-12T-PRO.md`](docs/PRUEBA-12T-PRO.md): qué probar en el Xiaomi 12T Pro
- [`docs/OPTIMIZATION.md`](docs/OPTIMIZATION.md): cómo se mide y qué resultado dio cada cambio

## Compilar

Hace falta JDK 17, el SDK de Android 35, NDK 27.0.12077973 y CMake 3.22.1.

```
upstream/sync.sh                                   # baja la capa nativa de FCL en el commit fijado
gradle :core:test                                  # pruebas del núcleo, sin Android
gradle :app:assembleRelease -Pabi=arm64-v8a        # APK del teléfono
gradle :app:assembleDebug -Pabi=x86_64             # APK del emulador
```

GitHub Actions hace lo mismo en cada cambio. Un commit con `[emulador]` en el mensaje además abre el juego en Android y
deja los registros y capturas en la rama `ci-minecraft`.

| Variable | Dónde | Para qué |
|---|---|---|
| `MS_CLIENT_ID` | Variables del repositorio | Inicio de sesión de Microsoft. Sin ella solo funciona la demo |
| `LR_KEYSTORE_B64`, `LR_KEYSTORE_PASSWORD`, `LR_KEY_ALIAS`, `LR_KEY_PASSWORD` | Secretos | Clave de firma estable. Sin ella se usa una de prueba |

## Licencia

GPL-3.0, por la capa nativa de Fold Craft Launcher. LZ Launcher no está asociado a Mojang ni a Microsoft.
