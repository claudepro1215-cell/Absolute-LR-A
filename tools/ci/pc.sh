#!/bin/bash
# The Android SDK on a PC with Linux or WSL, for the jobs that GitHub Actions sends there (docs/CI.md, «En tu PC»). It asks for nothing,
# uses no administrator permissions, makes no key, and does nothing the second time.
set -euo pipefail
SDK=${ANDROID_HOME:-$HOME/android-sdk}
TOOLS=commandlinetools-linux-11076708_latest.zip
for p in curl unzip zip git sha256sum; do
  command -v "$p" >/dev/null || { echo "::error::Falta $p en la PC. Correr: sudo apt install -y curl unzip zip git"; exit 2; }
done
FREE=$(df -Pk "$HOME" | awk 'NR==2 { print int($4 / 1048576) }')
echo "PC: $(nproc) hilos, $(awk '/MemTotal/ { print int($2 / 1048576) }' /proc/meminfo) GB de memoria para Linux, $FREE GB libres"
[ "$FREE" -ge 8 ] || { echo "::error::Hacen falta 8 GB libres y hay $FREE."; exit 2; }
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  T=$(mktemp -d)
  trap 'rm -rf "${T:?}"' EXIT
  curl -fsSL --retry 3 -o "$T/tools.zip" "https://dl.google.com/android/repository/$TOOLS" || { echo "::error::No se pudo descargar el SDK de Google."; exit 3; }
  unzip -q "$T/tools.zip" -d "$T"
  mkdir -p "$SDK/cmdline-tools"
  mv "$T/cmdline-tools" "$SDK/cmdline-tools/latest"
fi
echo "SDK de Android: $SDK"
if [ -n "${GITHUB_ENV:-}" ]; then echo "ANDROID_HOME=$SDK" >> "$GITHUB_ENV"; fi
