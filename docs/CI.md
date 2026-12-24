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
`c02f790bf307e4c503afaba41edb144c86662bdd1ac695823425d2771e4e58b4`.

- Reemplaza a la clave anterior (`b2c01729…`), que se abandonó. Hay que desinstalar una vez las versiones firmadas con ella.
- La clave no está en el repositorio ni en GitHub. La tiene Agustín, en `lr-firma.p12` y su contraseña. **Si se pierde, hay que volver a
  desinstalar todo.**
- Ningún proceso genera claves. `tools/ci/build.sh` se detiene antes de compilar si falta un secreto, si la clave no se abre o si la huella
  no es esa. Al final revisa también el APK.
- `LR_SIN_FIRMA=1` compila y prueba sin clave. Sale un APK `…-SIN-FIRMA` que Android no instala; `tools/ci/sign.sh` lo firma donde esté la clave.

## CircleCI, si hace falta

app.circleci.com › entrar con GitHub › *Projects* › `Absolute-LR-M` › *Set Up* con el `.circleci/config.yml` de la rama. Los mismos cuatro
secretos van en *Project Settings › Environment Variables*. Para el emulador: *Trigger Pipeline*, parámetro `modo` = `emulador`.
Los APK quedan en la pestaña *Artifacts* del trabajo.

## GitHub Actions

`system.yml` y `launcher.yml` compilan sin clave con cada subida, si hay minutos. No publican nada: el resultado queda tres días como artifact.

### En tu PC (`[pc]`)

Un commit con `[pc]` en el mensaje se compila en la PC de Agustín, con un ejecutor propio de GitHub, sin gastar minutos. Solo para este
repositorio, que es privado: un ejecutor corre lo que diga el repositorio.

1. Ubuntu en WSL: `sudo apt update && sudo apt install -y curl unzip zip git`.
2. En GitHub, `Absolute-LR-A` › Settings › Actions › Runners › New self-hosted runner › Linux, x64. Correr esos comandos en Ubuntu.
   Cuando pregunte por etiquetas adicionales, escribir `lr-pc`.
3. Mientras `./run.sh` esté abierto, la PC toma los trabajos. Se cierra con Ctrl+C.

La primera vez descarga el SDK de Android en `~/android-sdk` (`tools/ci/pc.sh`). El APK sale sin firmar y queda en `~/lr-resultados`. La
clave no pasa por GitHub ni por el ejecutor: la usa después `tools/ci/firmar.sh`, a mano, en la misma PC. Busca el último LR System
compilado, pide la contraseña sin guardarla y rechaza cualquier otra clave.
