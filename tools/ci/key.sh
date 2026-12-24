# The signature of LR System and LR Launcher. No key is ever made here: it is this one, or nothing. What is wrong is said by its name,
# never with its value. Sourced by build.sh and sign.sh.
# shellcheck shell=bash
stop() { echo "ERROR DE FIRMA: $1" >&2; echo "No se generó ninguna clave. Ver docs/CI.md, «Firma»." >&2; exit 4; }

# leaves the key in LR_KEYSTORE_PATH until the script ends, once it is known to be the one
take_key() {
  local v
  for v in LR_KEYSTORE_B64 LR_KEYSTORE_PASSWORD LR_KEY_ALIAS LR_KEY_PASSWORD; do
    if [ -z "${!v:-}" ]; then stop "falta el secreto $v."; fi
  done
  export LR_KEYSTORE_PASSWORD LR_KEY_ALIAS LR_KEY_PASSWORD
  LR_KEYSTORE_PATH=$(mktemp -u).p12
  export LR_KEYSTORE_PATH
  trap 'rm -f "${LR_KEYSTORE_PATH:?}"' EXIT
  (umask 077; printf %s "$LR_KEYSTORE_B64" | tr -d ' \r\n' | base64 -d > "$LR_KEYSTORE_PATH" 2>/dev/null) || stop "LR_KEYSTORE_B64 no se puede leer: está cortado o tiene algo de más."
  unset LR_KEYSTORE_B64 # nobody else needs it
  FOUND=$(keytool -exportcert -keystore "$LR_KEYSTORE_PATH" -storetype PKCS12 -storepass:env LR_KEYSTORE_PASSWORD -alias "$LR_KEY_ALIAS" 2>/dev/null | sha256sum | cut -d' ' -f1) || stop "la clave no se abre con esa contraseña y ese alias."
  [ "$FOUND" = "$LR_SIGNATURE" ] || stop "esta clave no es la de LR. Huella esperada ${LR_SIGNATURE:0:12}…, encontrada ${FOUND:0:12}…"
  echo "firma: la clave es la de LR (${FOUND:0:12}…)"
}

# the APK itself, and not only the key
signed_by() { "$APKSIGNER" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u; }
