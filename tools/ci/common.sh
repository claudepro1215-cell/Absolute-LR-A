# Shared by build.sh and emulator.sh. It only needs bash, curl, a JDK 17 or newer and the Android SDK: the same on Bitrise, on
# CircleCI, on a PC with Linux or WSL. Nothing here knows how the apps work.
# shellcheck shell=bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
ROOT=$PWD
WHAT=${1:-}
case "$WHAT" in system) NAME=LR-System ;; launcher) NAME=LR-Launcher ;; *) echo "uso: $0 system|launcher" >&2; exit 2 ;; esac
# where the platform collects what can be downloaded
OUT=${LR_OUT:-${BITRISE_DEPLOY_DIR:-$ROOT/ci-out}}
mkdir -p "$OUT" "$ROOT/ci-emu"
# the certificate of LR System and LR Launcher since 24-dec-2026. It is public: it says which key signed, it does not let anybody sign
# shellcheck disable=SC2034
LR_SIGNATURE=c02f790bf307e4c503afaba41edb144c86662bdd1ac695823425d2771e4e58b4
NUMBER=${BITRISE_BUILD_NUMBER:-${CIRCLE_BUILD_NUM:-${GITHUB_RUN_NUMBER:-0}}}
VERSION=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' "apps/$WHAT/build.gradle.kts" | head -1)
export ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$ANDROID_HOME" ] || { echo "falta ANDROID_HOME" >&2; exit 2; }
as_root() { if [ "$(id -u)" = 0 ]; then "$@"; elif command -v sudo >/dev/null; then sudo "$@"; else "$@"; fi; }
sdkmanager_path() { local t; t=$(find "$ANDROID_HOME/cmdline-tools" -maxdepth 3 -path '*/bin/sdkmanager' 2>/dev/null | sort -V | tail -1); echo "${t:-sdkmanager}"; }
