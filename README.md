# Absolute LR

Juego y launcher para Android compatible con Minecraft: Java Edition 26.3, basado en [Starling](https://github.com/starling-client/starling) 0.9.3 y en [Sunrise](https://github.com/sunrise-org/sunrise).
Pensado primero para el Xiaomi 12T Pro (Snapdragon 8+ Gen 1, Adreno 730).

> No es un producto oficial de Minecraft ni está aprobado o asociado con Mojang o Microsoft. No incluye código ni archivos de Minecraft: cada persona usa su propia copia legal.

No es el Minecraft de Mojang corriendo en Android: es el juego reescrito en Rust por Sunrise, que lee los mismos mundos y sigue las mismas reglas. No corre mods de Fabric, Forge ni NeoForge.

- Qué cambia frente a Starling, con sus mediciones: [docs/absolute/CAMBIOS.md](docs/absolute/CAMBIOS.md)
- Lo que dice el proyecto original: [README-STARLING.md](README-STARLING.md)

## Compilar

GitHub Actions compila cada push a `starling-1` (`.github/workflows/absolute.yml`). En una computadora con el SDK de Android: `python packaging/android/build_apk.py --profile fast`.

## Licencia

La de Starling 0.9.3: [PolyForm Shield 1.0.0 con los términos adicionales de Sunrise](LICENSE), bajo la que también se ofrecen estos cambios. El código completo de cada versión es público y gratuito, sin publicidad ni partes pagas. Las dependencias conservan las suyas ([THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
Esta versión no usa el inicio de sesión, las actualizaciones ni la telemetría de Starling o Sunrise.
