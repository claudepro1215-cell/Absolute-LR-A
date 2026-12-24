#!/bin/bash
# Signs, with the key of LR, an APK that build.sh made without it: sign.sh IN.apk OUT.apk
# It needs the four secrets (docs/CI.md), a JDK, and apksigner and zipalign: the ones of the SDK or the ones of Ubuntu.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
LR_SIGNATURE=$(sed -n 's/^LR_SIGNATURE=//p' "$HERE/common.sh")
# shellcheck source=tools/ci/key.sh
source "$HERE/key.sh"
IN=${1:?falta el APK} OUT_APK=${2:?falta el destino}
APKSIGNER=${APKSIGNER:-$(command -v apksigner)}
take_key
T=$(mktemp -u).apk
trap 'rm -f "${LR_KEYSTORE_PATH:?}" "${T:?}"' EXIT
zipalign -p -f 4 "$IN" "$T"
"$APKSIGNER" sign --ks "$LR_KEYSTORE_PATH" --ks-type PKCS12 --ks-pass env:LR_KEYSTORE_PASSWORD --ks-key-alias "$LR_KEY_ALIAS" --key-pass env:LR_KEY_PASSWORD --out "$OUT_APK" "$T"
rm -f "$OUT_APK.idsig"
[ "$(signed_by "$OUT_APK")" = "$LR_SIGNATURE" ] || { rm -f "$OUT_APK"; stop "el APK no quedó con la firma de LR."; }
echo "firmado: $OUT_APK"
