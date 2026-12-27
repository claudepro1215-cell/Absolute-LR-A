#!/bin/bash
# Signs a trial APK with the trial key of LR: trial.sh IN.apk OUT.apk [BEFORE.apk]
# There is one, for the trial versions of all the apps, and it is not the key of LR: it only signs what lives beside the real apps under another name. It is kept
# in a draft of this repository (optimizer-clave-de-prueba), which only the owner sees and which does not expire. Android installs an APK over another one only if
# both have the same signature: with any other key than this one it stops here, because whoever has the version before would have to uninstall it.
# BEFORE is the last one that was published: the new one has to be the same app, with the same signature and a higher number.
set -euo pipefail
TRIAL=e7406556dea818bee7ba7d5eeaca0f1bcba17aac88e8681b3f101b1d224bd83d
IN=${1:?falta el APK} OUT_APK=${2:?falta el destino} BEFORE=${3:-}
BT=${LR_BUILD_TOOLS:-$(find "${ANDROID_HOME:?falta ANDROID_HOME}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)}
stop() { echo "ERROR DE FIRMA: $1" >&2; rm -f "$OUT_APK"; exit 4; }
signed_by() { "$BT/apksigner" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u; }
field() { "$BT/aapt2" dump badging "$1" | sed -n "s/^package:.* $2='\([^']*\)'.*/\1/p" | head -1; }

D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
gh release download optimizer-clave-de-prueba -p debug.keystore -D "$D" || stop "no se pudo leer la clave de prueba guardada. No se hace otra."
"$BT/zipalign" -f -p 4 "$IN" "$D/a.apk"
"$BT/apksigner" sign --ks "$D/debug.keystore" --ks-pass pass:android --out "$OUT_APK" "$D/a.apk"; rm -f "$OUT_APK.idsig"
[ "$(signed_by "$OUT_APK")" = "$TRIAL" ] || stop "el APK no quedó con la clave de prueba de siempre."
echo "$(basename "$OUT_APK"): $(field "$OUT_APK" name) $(field "$OUT_APK" versionName) ($(field "$OUT_APK" versionCode)), clave de prueba ${TRIAL:0:12}…"
if [ -n "$BEFORE" ]; then
  [ "$(field "$BEFORE" name)" = "$(field "$OUT_APK" name)" ] || stop "cambió el nombre de la app: $(field "$BEFORE" name) y $(field "$OUT_APK" name)."
  [ "$(signed_by "$BEFORE")" = "$TRIAL" ] || stop "la anterior tiene otra clave."
  [ "$(field "$BEFORE" versionCode)" -lt "$(field "$OUT_APK" versionCode)" ] || stop "el número de versión no es mayor que el de la anterior."
  echo "se instala encima de $(basename "$BEFORE") ($(field "$BEFORE" versionCode))"
fi
