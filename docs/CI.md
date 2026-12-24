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
2. *New project › Configure Bitrise CI*, repositorio `Absolute-LR-M`, **privado**, rama principal `system-bitrise`.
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

Si el nombre termina en `CLAVE-TEMPORAL`, faltaban los secretos: sirve para probar, pero **no se instala encima** de otra versión.

## Firma

La clave anterior (`b2c0172963a6…`) vivía solo en la caché de GitHub Actions, y no se puede sacar sin correr Actions. La nueva es un archivo
que guarda su dueño, y nunca está en el repo. Android no instala una app encima de otra con distinta firma: al pasar a la clave nueva hay
que desinstalar cada app **una vez**. Después se actualizan normalmente, en cualquier servicio.

## CircleCI, si hace falta

app.circleci.com › entrar con GitHub › *Projects* › `Absolute-LR-M` › *Set Up* con el `.circleci/config.yml` de la rama. Los mismos cuatro
secretos van en *Project Settings › Environment Variables*. Para el emulador: *Trigger Pipeline*, parámetro `modo` = `emulador`.
Los APK quedan en la pestaña *Artifacts* del trabajo.

## GitHub Actions

`.github/workflows/system.yml` y `launcher.yml` siguen en su lugar, pero en estas ramas solo arrancan a mano.
