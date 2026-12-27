# Compilar LR System y LR Launcher sin GitHub Actions

Desde el 24-dic-2026. GitHub sigue siendo el repositorio principal, con todo su historial. Bitrise compila; CircleCI queda preparado como
respaldo. Los dos corren los mismos scripts (`tools/ci`), así que cambiar de uno a otro no toca las apps.

| | Bitrise (Hobby) | CircleCI (Free) |
|---|---|---|
| Por mes | 500 minutos | 30.000 créditos |
| Tarjeta | No para las primeras 6 compilaciones; después pide verificar una (0 USD) | No la pide |
| Cobros | Ninguno mientras *Pay-As-You-Go* siga apagado (viene apagado) | El plan gratis no vende créditos extra |
| Proyectos privados | 1: alcanza, las dos apps están en este repo | Sin ese límite |
| Tope por compilación | 90 minutos | — |

Límites leídos el 24-dic-2026 en bitrise.io/pricing y circleci.com/pricing. Pueden cambiar: mirarlos si algo deja de arrancar.
**No activar Pay-As-You-Go ni ningún plan pago.**

## Qué hay

| Workflow | Arranca | Hace |
|---|---|---|
| `lr-system` | con cada subida a una rama `system-*`, o a mano | pruebas, APK y capturas |
| `lr-launcher` | con cada subida a una rama `launcher-*`, o a mano | pruebas, APK y capturas |
| `lr-system-emulador` | a mano | APK y uso real en Android 15 |
| `lr-launcher-emulador` | a mano | APK y uso real en Android 15 |

`[skip ci]` en el mensaje del commit evita que se gaste una compilación. La configuración se lee de la rama que se compila: una rama sin
`bitrise.yml` no se puede compilar. Las ramas viejas no se tocaron; para compilar una, crear una nueva desde ella y traer
`bitrise.yml`, `.circleci/`, `tools/ci/` y `tools/emulator/boot.sh`.

## Conectar Bitrise (una sola vez)

1. Entrar a bitrise.io con la cuenta de GitHub y crear el espacio de trabajo gratuito.
2. *New project › Configure Bitrise CI*, repositorio `Absolute-LR-M`, **privado**, rama principal `system-3`.
3. Si propone una configuración propia, elegir la que está en el repositorio (*Configuration YAML › Store in repository*, `bitrise.yml`).
4. Aceptar el *webhook*, para que compile con cada subida.
5. En *Workflows › Secrets*, cargar los cuatro secretos de la firma: `LR_KEYSTORE_B64`, `LR_KEYSTORE_PASSWORD`, `LR_KEY_ALIAS`,
   `LR_KEY_PASSWORD`. No exponerlos a *pull requests*.

## Compilar a mano

Bitrise › proyecto › **Start build** › elegir la rama (`system-…` o `launcher-…`) y el workflow › **Start**.

Para elegir las pruebas del emulador de LR System, agregar la variable `LR_PRUEBAS` con `servicio`, `agujero` o `completo` (se pueden
combinar con espacios). Sin ella corren las dos primeras.

## Bajar el APK

Bitrise › la compilación › pestaña **Artifacts** › `LR-System-…apk` o `LR-Launcher-…apk`. Al lado quedan:

- `…-resumen.txt`: commit, pruebas, firma y huella del archivo;
- `…-compilacion.log`: el registro completo, para cuando falla;
- `…-capturas.zip` y, con emulador, `…-emulador.txt` y `…-emulador.zip`.

## Firma

Desde el 24-dic-2026, LR System y LR Launcher comparten **una sola clave**: alias `lr`, RSA de 4096 bits, válida hasta 2066. Su huella SHA-256 es
`ad27f83e854870ee8093ae860414feb9524f3bf7fcd818a56325bde046be316f`.

- Reemplaza a la clave anterior (`b2c01729…`), que se abandonó. Hay que desinstalar una vez las versiones firmadas con ella.
- La clave no está en el repositorio ni en GitHub. La tiene el dueño, en `lr-firma-nueva.p12` y su contraseña. Reemplaza a `c02f790b…`, que nunca firmó ninguna app. **Si se pierde, hay que volver a
  desinstalar todo.**
- Ningún proceso genera claves. `tools/ci/build.sh` se detiene antes de compilar si falta un secreto, si la clave no se abre o si la huella
  no es esa. Al final revisa también el APK.
- `LR_SIN_FIRMA=1` compila y prueba sin clave. Sale un APK `…-SIN-FIRMA` que Android no instala; `tools/ci/sign.sh` lo firma donde esté la clave.

## Versión de prueba

Las versiones de prueba (`dev.absolutelr.launcher.beta`, `dev.absolutelr.optimizer.prueba`) viven al lado de las definitivas, con otro nombre, y llevan **otra clave, también
única**: huella `e7406556dea818bee7ba7d5eeaca0f1bcba17aac88e8681b3f101b1d224bd83d`. Está en el borrador `optimizer-clave-de-prueba` de GitHub, que solo ve el dueño y no vence.

- `tools/ci/trial.sh` firma la beta en cada compilación y se detiene si la clave no es esa, si cambió el nombre de la app o si el número de versión no es mayor que el
  de la beta anterior: lo que sale se instala encima de lo que hay.
- Nunca hace una clave nueva. **No borrar ese borrador**: sin él, habría que desinstalar la beta una vez.

## CircleCI, si hace falta

app.circleci.com › entrar con GitHub › *Projects* › `Absolute-LR-M` › *Set Up* con el `.circleci/config.yml` de la rama. Los mismos cuatro
secretos van en *Project Settings › Environment Variables*. Para el emulador: *Trigger Pipeline*, parámetro `modo` = `emulador`.
Los APK quedan en la pestaña *Artifacts* del trabajo.

## GitHub Actions

`system.yml` y `launcher.yml` compilan sin clave con cada subida, si hay minutos. No publican nada: el resultado queda tres días como artifact.
