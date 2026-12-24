#!/bin/bash
# Uses the app that build.sh has just made on an Android 15 emulator: emulator.sh system|launcher
# It needs a machine with KVM. LR_PRUEBAS chooses, for LR System: servicio, agujero, completo (the long one).
# shellcheck source=tools/ci/common.sh
source "$(dirname "$0")/common.sh"
APK="ci-emu/$WHAT.apk"
[ -f "$APK" ] || { echo "primero: tools/ci/build.sh $WHAT" >&2; exit 2; }
[ -e /dev/kvm ] || { echo "esta máquina no tiene /dev/kvm: el emulador no puede correr acá" | tee "$OUT/$NAME-emulador.txt"; exit 3; }
as_root chmod 666 /dev/kvm || true
python3 -c 'import PIL' 2>/dev/null || python3 -m pip install -q pillow || python3 -m pip install -q --break-system-packages pillow || as_root apt-get install -y -q python3-pil

R="$ROOT/ci-emu/resultado-$NUMBER"
mkdir -p "$R"
finish() {
  local s=$?
  set +e
  cp emulator.log "$R/" 2>/dev/null
  (cd "$ROOT/ci-emu" && zip -qr "$OUT/$NAME-emulador.zip" "resultado-$NUMBER")
  find "$R" -name resumen.txt -print -exec cat {} \; > "$OUT/$NAME-emulador.txt"
  "$ANDROID_HOME/platform-tools/adb" emu kill >/dev/null 2>&1
  exit $s
}
trap finish EXIT

# the tests write down what is wrong and end well: a problem is a line of theirs, and it has to be seen in the result too
judge() { if ! grep -qE '^0 problemas' "$1/resumen.txt" 2>/dev/null; then echo "con problemas o sin terminar: $1"; FAILED=1; fi; }

FAILED=0
if [ "$WHAT" = system ]; then
  LR_EMU_MEM=3584 LR_EMU_LCD=432x960 LR_EMU_DPI=168 LR_EMU_GPU=swangle_indirect timeout 900 tools/emulator/boot.sh 35
  for T in ${LR_PRUEBAS:-servicio agujero}; do
    case "$T" in
      servicio) timeout 1200 python3 tools/emulator/service.py "$APK" "$R/servicio" || true ;;
      agujero) timeout 1200 python3 tools/emulator/hole.py "$APK" "$R/agujero" || true ;;
      completo)
        # Shizuku's official release, a fixed version, only inside this throwaway emulator
        S=$(curl -fsSL https://api.github.com/repos/RikkaApps/Shizuku/releases/tags/v13.6.0 | python3 -c 'import json,sys; print([a["browser_download_url"] for a in json.load(sys.stdin)["assets"] if a["name"].endswith(".apk")][0])' || true)
        if [ -n "$S" ]; then curl -fsSL -o ci-emu/shizuku.apk "$S" || true; fi
        timeout 1900 python3 tools/emulator/system.py "$APK" ci-emu/fakemiui-debug.apk ci-emu/shizuku.apk "$R/completo" || true ;;
      *) echo "prueba desconocida: $T"; exit 2 ;;
    esac
    judge "$R/$T"
  done
else
  LR_EMU_MEM=4096 LR_EMU_LCD=480x1040 LR_EMU_DPI=200 timeout 900 tools/emulator/boot.sh 35
  timeout 1200 python3 tools/emulator/launcher.py "$APK" "$R/launcher" || true
  judge "$R/launcher"
fi
exit $FAILED
