#!/bin/bash
# Signs, on the PC of the owner, the last LR System that was compiled there. It asks for the password and keeps it nowhere; it makes no
# key and accepts only the one of LR (key.sh). Usage: firmar.sh [lr-firma.p12] [IN.apk]
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
say_and_stop() { echo "$1" >&2; exit 2; }
newest() { find "$@" -type f -printf '%T@ %p\n' 2>/dev/null | sort -rn | head -1 | cut -d' ' -f2-; }

IN=${2:-$(newest "$HOME/lr-resultados" -name 'LR-System-*-SIN-FIRMA.apk')}
[ -f "$IN" ] || say_and_stop "No hay ningún LR System compilado en ~/lr-resultados."
KEY=${1:-}
if [ -z "$KEY" ]; then
  for f in "$HOME/lr-firma.p12" /mnt/c/Users/*/Downloads/lr-firma.p12 /mnt/c/Users/*/Desktop/lr-firma.p12 /mnt/c/Users/*/Documents/lr-firma.p12; do
    if [ -f "$f" ]; then KEY=$f; break; fi
  done
fi
[ -f "$KEY" ] || say_and_stop "No encuentro lr-firma.p12. Dejalo en Descargas de Windows, o pasá su ruta: firmar.sh /ruta/lr-firma.p12"

# the tools that compiling left on this PC
SDK=${ANDROID_HOME:-$HOME/android-sdk}
BT=$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -1)
[ -x "$BT/apksigner" ] || say_and_stop "Faltan las herramientas de Android: primero tiene que terminar una compilación en esta PC."
if ! command -v keytool >/dev/null; then
  K=$(find "$HOME" -path '*/bin/keytool' 2>/dev/null | sort -V | tail -1)
  [ -n "$K" ] || say_and_stop "Falta Java. Correr: sudo apt install -y openjdk-17-jre-headless"
  JAVA_HOME=$(dirname "$(dirname "$K")"); export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
fi
export PATH="$BT:$PATH"

echo "APK:   $(basename "$IN")"
echo "Clave: $KEY"
read -rsp "Contraseña de la clave (no se ve al escribir): " LR_KEYSTORE_PASSWORD; echo
LR_KEYSTORE_B64=$(base64 -w0 "$KEY")
LR_KEY_PASSWORD=$LR_KEYSTORE_PASSWORD
LR_KEY_ALIAS=lr
export LR_KEYSTORE_PASSWORD LR_KEYSTORE_B64 LR_KEY_PASSWORD LR_KEY_ALIAS
OUT_APK=${IN%-SIN-FIRMA.apk}.apk
"$HERE/sign.sh" "$IN" "$OUT_APK"
for d in /mnt/c/Users/*/Downloads; do if [ -f "$d/lr-firma.p12" ] && cp "$OUT_APK" "$d/"; then echo "copiado a Descargas de Windows"; fi; done
sha256sum "$OUT_APK"
