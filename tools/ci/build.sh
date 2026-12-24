#!/bin/bash
# Tests, APK and screens of one app: build.sh system|launcher
# shellcheck source=tools/ci/common.sh
source "$(dirname "$0")/common.sh"
APK_NAME="$NAME-$VERSION-b$NUMBER"

# ---- JDK 17, if the machine has it
J=$(find /usr/lib/jvm -maxdepth 1 -name '*17*' 2>/dev/null | head -1 || true)
if [ -n "$J" ] && [ -x "$J/bin/javac" ]; then export JAVA_HOME=$J PATH=$J/bin:$PATH; fi
java -version 2>&1 | head -1

# ---- the Gradle that gradle-wrapper.properties asks for (the wrapper itself, a binary, is not in the repo), checked by its hash
URL=$(sed -n 's/^distributionUrl=//p' gradle/wrapper/gradle-wrapper.properties | tr -d '\\')
VERSION_G=$(basename "$URL" -bin.zip)
GRADLES=${LR_GRADLE_DIR:-$HOME/.lr-gradle}
if [ ! -x "$GRADLES/$VERSION_G/bin/gradle" ]; then
  mkdir -p "$GRADLES"
  ZIP=$(mktemp)
  curl -fsSL --retry 3 -o "$ZIP" "$URL"
  echo "$(curl -fsSL --retry 3 "$URL.sha256")  $ZIP" | sha256sum -c -
  unzip -qo "$ZIP" -d "$GRADLES"
fi
gradle() { "$GRADLES/$VERSION_G/bin/gradle" --no-daemon --console=plain "$@"; }

SDKMANAGER=$(sdkmanager_path)
(yes 2>/dev/null || true) | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
"$SDKMANAGER" "platforms;android-35" "build-tools;35.0.0" >/dev/null || echo "aviso: el SDK no se pudo completar acá; Gradle lo intenta"

# ---- the key. It is never in the repo nor in the log. Without it the APK says so in its name: it does not install over the others
LR_KEYSTORE_PATH=$(mktemp -u).p12
export LR_KEYSTORE_PATH
trap 'rm -f "${LR_KEYSTORE_PATH:?}"' EXIT
if [ -n "${LR_KEYSTORE_B64:-}" ]; then
  (umask 077; printf %s "$LR_KEYSTORE_B64" | tr -d ' \r\n' | base64 -d > "$LR_KEYSTORE_PATH")
  export LR_KEYSTORE_PASSWORD="${LR_KEYSTORE_PASSWORD:?falta este secreto}" LR_KEY_ALIAS="${LR_KEY_ALIAS:-lr}"
  export LR_KEY_PASSWORD="${LR_KEY_PASSWORD:-$LR_KEYSTORE_PASSWORD}"
  SIGNING=clave-del-proyecto
else
  export LR_KEYSTORE_PASSWORD=throwaway LR_KEY_ALIAS=tmp LR_KEY_PASSWORD=throwaway
  keytool -genkeypair -noprompt -keystore "$LR_KEYSTORE_PATH" -storetype PKCS12 -storepass throwaway -alias tmp -keyalg RSA -keysize 2048 -validity 30 -dname "CN=throwaway" 2>/dev/null
  SIGNING=CLAVE-TEMPORAL
  APK_NAME="$APK_NAME-CLAVE-TEMPORAL"
fi

# the root build file reads this to number the version by the clock; it is not used for anything else
export GITHUB_RUN_NUMBER=${GITHUB_RUN_NUMBER:-$NUMBER}
FAKE=()
if [ "$WHAT" = system ] && [ -n "${LR_FAKEMIUI:-}" ]; then FAKE=(:tools:fakemiui:assembleDebug); else unset LR_FAKEMIUI; fi

LOG="$OUT/$NAME-compilacion.log"
SUMMARY="$OUT/$NAME-resumen.txt"
STATUS=0
gradle --continue ":core:hole:testDebugUnitTest" ":apps:$WHAT:testDebugUnitTest" ":apps:$WHAT:assembleRelease" ${FAKE[@]+"${FAKE[@]}"} 2>&1 | tee "$LOG" || STATUS=$?

{
  echo "$APK_NAME"
  echo "commit: $(git rev-parse HEAD) ($(git log -1 --format=%s))"
  echo "firma: $SIGNING"
  grep -E "^BUILD|^e: |FAILED|What went wrong|Missing class" "$LOG" | head -80 || true
  find "apps/$WHAT/build/test-results" core/hole/build/test-results -name 'TEST-*.xml' 2>/dev/null | while read -r f; do
    grep -o '<testsuite name="[^"]*" tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*" errors="[0-9]*"' "$f" || true
  done || true
} | tee "$SUMMARY"
if [ "$STATUS" != 0 ]; then echo "la compilación o las pruebas fallaron: ver $(basename "$LOG")"; exit "$STATUS"; fi

APK="apps/$WHAT/build/outputs/apk/release/$WHAT-release.apk"
cp "$APK" "$OUT/$APK_NAME.apk"
cp "$APK" "ci-emu/$WHAT.apk"
if [ ${#FAKE[@]} -gt 0 ]; then cp tools/fakemiui/build/outputs/apk/debug/fakemiui-debug.apk ci-emu/; fi
BT=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
{
  "$BT/apksigner" verify --print-certs "$APK" | grep "SHA-256 digest" | sort -u
  "$BT/aapt2" dump badging "$APK" | grep -E "^package|sdkVersion"
  (cd "$OUT" && sha256sum "$APK_NAME.apk")
} | tee -a "$SUMMARY"

# ---- the screens, drawn with example data. If they fail, the APK is still good
if [ -z "${LR_SIN_CAPTURAS:-}" ]; then
  if gradle -Psnapshots --continue ":apps:$WHAT:recordPaparazziDebug" > "$OUT/$NAME-capturas.log" 2>&1; then echo "capturas: bien"; else echo "capturas: con fallas, ver el registro"; fi | tee -a "$SUMMARY"
  for D in "apps/$WHAT/src/test/snapshots" "apps/$WHAT/build/reports/paparazzi/debug"; do
    if [ -d "$D/images" ]; then (cd "$D" && zip -qr "$OUT/$NAME-capturas.zip" images); break; fi
  done
fi
