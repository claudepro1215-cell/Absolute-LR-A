#!/bin/bash
# LR Settings: tests, trial APK and screens. It only knows about LR Settings and touches nothing of the other apps.
# The trial APK is made as the final one (R8, not debuggable) and signed with a debug key, which it makes if there is none: the key of LR is not asked
# for, not read and not needed. See docs/SETTINGS.md.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
OUT=${LR_OUT:-$PWD/ci-out}
NUMBER=${GITHUB_RUN_NUMBER:-0}
VERSION=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' apps/settings/build.gradle.kts | head -1)
NAME="LR-Settings-$VERSION-prueba-b$NUMBER"
mkdir -p "$OUT"
export ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$ANDROID_HOME" ] || { echo "falta ANDROID_HOME" >&2; exit 2; }
# whatever there is of the key of LR in this machine, this build does not see it
unset LR_KEYSTORE_PATH LR_KEYSTORE_B64 LR_KEYSTORE_PASSWORD LR_KEY_ALIAS LR_KEY_PASSWORD

# ---- a debug key, the usual one of Android. If it is kept between builds, each APK installs over the one before
K="$HOME/.android/debug.keystore"
if [ ! -f "$K" ]; then
  mkdir -p "$HOME/.android"
  keytool -genkeypair -noprompt -keystore "$K" -storetype PKCS12 -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10950 -dname "CN=Android Debug,O=Android,C=US" 2>/dev/null
  echo "clave de depuración nueva"
fi

# ---- the Gradle that gradle-wrapper.properties asks for, checked by its hash
URL=$(sed -n 's/^distributionUrl=//p' gradle/wrapper/gradle-wrapper.properties | tr -d '\\')
G=$(basename "$URL" -bin.zip); GRADLES=${LR_GRADLE_DIR:-$HOME/.lr-gradle}
if [ ! -x "$GRADLES/$G/bin/gradle" ]; then
  mkdir -p "$GRADLES"; ZIP=$(mktemp)
  curl -fsSL --retry 3 -o "$ZIP" "$URL"
  echo "$(curl -fsSL --retry 3 "$URL.sha256")  $ZIP" | sha256sum -c -
  unzip -qo "$ZIP" -d "$GRADLES"
fi
gradle() { "$GRADLES/$G/bin/gradle" --no-daemon --console=plain "$@"; }
T=$(find "$ANDROID_HOME/cmdline-tools" -maxdepth 3 -path '*/bin/sdkmanager' 2>/dev/null | sort -V | tail -1)
(yes 2>/dev/null || true) | "$T" --licenses >/dev/null 2>&1 || true
"$T" "platforms;android-35" "build-tools;35.0.0" >/dev/null || echo "aviso: el SDK no se pudo completar acá; Gradle lo intenta"

LOG="$OUT/$NAME-compilacion.log"; SUMMARY="$OUT/$NAME-resumen.txt"; STATUS=0
gradle --continue :core:settingsdata:testDebugUnitTest :core:capabilities:testDebugUnitTest :core:engine:testDebugUnitTest :core:sysinfo:testDebugUnitTest :apps:settings:testDebugUnitTest :apps:settings:assemblePrueba 2>&1 | tee "$LOG" || STATUS=$?
{
  echo "$NAME"
  echo "commit: $(git rev-parse HEAD) ($(git log -1 --format=%s))"
  echo "firma: depuración"
  grep -E "^BUILD|^e: |FAILED|What went wrong|Missing class|^ERROR" "$LOG" | head -80 || true
  find core/settingsdata core/capabilities core/engine core/sysinfo apps/settings -name 'TEST-*.xml' -path '*test-results*' 2>/dev/null | sort | while read -r f; do grep -o '<testsuite name="[^"]*" tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' "$f" || true; done || true
} | tee "$SUMMARY"
[ "$STATUS" = 0 ] || { echo "la compilación o las pruebas fallaron: ver $(basename "$LOG")"; exit "$STATUS"; }

APK=$(find apps/settings/build/outputs/apk/prueba -name '*.apk' | head -1)
cp "$APK" "$OUT/$NAME.apk"
BT=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
{
  echo "tamaño: $(du -k "$OUT/$NAME.apk" | cut -f1) KB"
  "$BT/apksigner" verify --print-certs "$OUT/$NAME.apk" | grep -E "DN|SHA-256" | head -2
  "$BT/aapt2" dump badging "$OUT/$NAME.apk" | grep -E "^package|sdkVersion|targetSdk|uses-permission|debuggable" || true
  (cd "$OUT" && sha256sum "$NAME.apk")
} | tee -a "$SUMMARY"

# ---- the screens, drawn with example data. If they fail, the APK is still good
if [ -z "${LR_SIN_CAPTURAS:-}" ]; then
  if gradle -Psnapshots --continue :apps:settings:recordPaparazziDebug > "$OUT/$NAME-capturas.log" 2>&1; then echo "capturas: bien"; else echo "capturas: con fallas, ver el registro"; grep -E "^e: |FAILED|Exception" "$OUT/$NAME-capturas.log" | head -20 || true; fi | tee -a "$SUMMARY"
  if [ -d apps/settings/src/test/snapshots/images ]; then (cd apps/settings/src/test/snapshots && zip -qr "$OUT/$NAME-capturas.zip" images); fi
fi
