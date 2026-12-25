#!/usr/bin/env bash
# What an APK is, and that it is this commit's, with nothing of Minecraft inside. Usage: check_apk.sh APK
set -euo pipefail
APK=$1; BT="$ANDROID_HOME/build-tools/35.0.0"
echo "archivo: $(basename "$APK")"
echo "firma: $LR_SIGNING"
"$BT/apksigner" verify --print-certs "$APK" | grep -E "SHA-256 digest" | head -1
"$BT/aapt2" dump badging "$APK" | grep -E "^package:|^sdkVersion|^targetSdk|native-code|^application-label:|debuggable" || true
echo "tamaño: $(stat -c %s "$APK") bytes"
echo "sha256: $(sha256sum "$APK" | cut -d' ' -f1)"
unzip -p "$APK" lib/arm64-v8a/libsunrise_android.so > /tmp/game.so
grep -aoq "$GITHUB_SHA" /tmp/game.so && echo "commit dentro del APK: $GITHUB_SHA" || { echo "EL APK NO CONTIENE EL COMMIT"; exit 1; }
# Accounts registered for other projects must not travel in a fork (docs/forking.md).
for id in f2719b6f-5617-4631-b2d7-a21defa191fc 00000000441cc96b; do
  if grep -aoq "$id" /tmp/game.so; then echo "HAY UN IDENTIFICADOR DE CUENTA AJENO: $id"; exit 1; fi
done
echo "sin identificadores de cuenta de otros proyectos"
unzip -l "$APK" | grep "lib/arm64-v8a/" | awk '{print $4, $1}'
if unzip -l "$APK" | grep -iE "\.jar$|assets/minecraft/|26\.3\.json"; then echo "HAY ARCHIVOS DE MINECRAFT EN EL APK"; exit 1; else echo "sin archivos de Minecraft"; fi
