#!/bin/bash
# LR Optimizer: tests, APKs and screens. It only knows about LR Optimizer and touches nothing of the other apps.
#   optimizer.sh            everything
#   optimizer.sh compilar   only whether it compiles, with its tests: the quick look
# Two APKs come out, made the same way (R8, not debuggable): the trial one, with a debug key and a name of its own, that installs beside the final one; and
# the final one without a signature, because the key of LR is not here: it is not asked for, not read and not needed. See docs/OPTIMIZER.md.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
WHAT=${1:-todo}
OUT=${LR_OUT:-$PWD/ci-out}
NUMBER=${GITHUB_RUN_NUMBER:-0}
VERSION=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' apps/optimizer/build.gradle.kts | head -1)
NAME="LR-Optimizer-$VERSION-b$NUMBER"
mkdir -p "$OUT"
export ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$ANDROID_HOME" ] || { echo "falta ANDROID_HOME" >&2; exit 2; }
# whatever there is of the key of LR in this machine, this build does not see it
unset LR_KEYSTORE_PATH LR_KEYSTORE_B64 LR_KEYSTORE_PASSWORD LR_KEY_ALIAS LR_KEY_PASSWORD

# ---- a debug key, the usual one of Android. If it is kept between builds, each APK installs over the one before
# The machines of GitHub keep the settings of Android somewhere else (~/.config/.android): without saying where, Gradle made another key there each time
export ANDROID_USER_HOME="$HOME/.android"
K="$ANDROID_USER_HOME/debug.keystore"
if [ ! -f "$K" ]; then
  mkdir -p "$ANDROID_USER_HOME"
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

TESTS=":core:adaptive:test :core:link:testDebugUnitTest :core:settingsdata:testDebugUnitTest :core:capabilities:testDebugUnitTest :core:engine:testDebugUnitTest :core:sysinfo:testDebugUnitTest :apps:optimizer:testDebugUnitTest"
LOG="$OUT/$NAME-compilacion.log"; SUMMARY="$OUT/$NAME-resumen.txt"; STATUS=0
if [ "$WHAT" = compilar ]; then
  gradle --continue :apps:optimizer:compilePruebaKotlin $TESTS -Psnapshots :apps:optimizer:compileDebugUnitTestKotlin 2>&1 | tee "$LOG" | grep -vE "^> Task|^$" || STATUS=${PIPESTATUS[0]}
  exit "$STATUS"
fi
gradle --continue $TESTS :apps:optimizer:assemblePrueba :apps:optimizer:assembleRelease 2>&1 | tee "$LOG" || STATUS=$?
{
  echo "$NAME"
  echo "commit: $(git rev-parse HEAD) ($(git log -1 --format=%s))"
  grep -E "^BUILD|^e: |FAILED|What went wrong|Missing class|^ERROR" "$LOG" | head -80 || true
  find core/adaptive core/link core/settingsdata core/capabilities core/engine core/sysinfo apps/optimizer -name 'TEST-*.xml' -path '*test-results*' 2>/dev/null | sort | while read -r f; do grep -o '<testsuite name="[^"]*" tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' "$f" || true; done || true
} | tee "$SUMMARY"
[ "$STATUS" = 0 ] || { echo "la compilación o las pruebas fallaron: ver $(basename "$LOG")"; exit "$STATUS"; }

cp "$(find apps/optimizer/build/outputs/apk/prueba -name '*.apk' | head -1)" "$OUT/$NAME-prueba.apk"
cp "$(find apps/optimizer/build/outputs/apk/release -name '*.apk' | head -1)" "$OUT/$NAME-sin-firmar.apk"
# R8 shortens the names: without this, what a phone says about an error cannot be read
gzip -c apps/optimizer/build/outputs/mapping/release/mapping.txt > "$OUT/$NAME-nombres.txt.gz" || true
BT=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
{
  for A in "$OUT/$NAME-prueba.apk" "$OUT/$NAME-sin-firmar.apk"; do
    echo; echo "$(basename "$A"): $(du -k "$A" | cut -f1) KB"
    "$BT/aapt2" dump badging "$A" | grep -E "^package|sdkVersion|targetSdk|debuggable" || true
    "$BT/apksigner" verify --print-certs "$A" 2>&1 | grep -E "DN|SHA-256|DOES NOT VERIFY" | head -2 || true
    (cd "$OUT" && sha256sum "$(basename "$A")")
  done
  echo; "$BT/aapt2" dump permissions "$OUT/$NAME-sin-firmar.apk" || true
} | tee -a "$SUMMARY"
# with another key the trial would not install over the one that is on the phone, and whoever has to uninstall it loses its history
HAS=$("$BT/apksigner" verify --print-certs "$OUT/$NAME-prueba.apk" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
KEPT=$(keytool -exportcert -keystore "$K" -storepass android -alias androiddebugkey 2>/dev/null | sha256sum | cut -d' ' -f1)
if [ "$HAS" = "$KEPT" ]; then echo "clave de prueba: la que se guarda entre una compilación y otra"; else echo "clave de prueba: es otra ($HAS y no $KEPT), no se instalaría encima de la anterior"; exit 1; fi | tee -a "$SUMMARY"

# ---- the screens, drawn with example data. If they fail, the APKs are still good
if [ -z "${LR_SIN_CAPTURAS:-}" ]; then
  if gradle -Psnapshots --continue :apps:optimizer:recordPaparazziDebug > "$OUT/$NAME-capturas.log" 2>&1; then echo "capturas: bien"; else echo "capturas: con fallas, ver el registro"; grep -E "^e: |FAILED|Exception" "$OUT/$NAME-capturas.log" | head -20 || true; fi | tee -a "$SUMMARY"
  if [ -d apps/optimizer/src/test/snapshots/images ]; then (cd apps/optimizer/src/test/snapshots && zip -qr "$OUT/$NAME-capturas.zip" images); fi
fi
