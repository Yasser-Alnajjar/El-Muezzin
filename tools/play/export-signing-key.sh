#!/usr/bin/env bash
# Exports the EXISTING release key, encrypted, for Google Play App Signing ("Export and upload a key from Java keystore").
# It does not create or change any key: PEPK only reads the keystore.
#
# Usage: tools/play/export-signing-key.sh <pepk.jar> <encryption_public_key.pem> [output.zip]
#   pepk.jar and encryption_public_key.pem: download both from Play Console (App integrity → App signing →
#   "Export and upload a key from Java keystore"). The public key is specific to your developer account.
# Needs KEYSTORE_PATH and KEY_ALIAS in the environment. PEPK asks for the passwords itself.
# The output zip contains your private key encrypted for Google: upload it, then delete it. Never commit it.
set -euo pipefail
source "$(dirname "$0")/common.sh"

PEPK="${1:-}"; PEM="${2:-}"; OUT="${3:-$HOME/muezzin-play-signing/muezzin-pepk-output.zip}"
[ -f "$PEPK" ] && [ -f "$PEM" ] || die "usage: $0 <pepk.jar> <encryption_public_key.pem> [output.zip]"
: "${KEYSTORE_PATH:?set KEYSTORE_PATH to the existing release keystore (.jks)}"
: "${KEY_ALIAS:?set KEY_ALIAS to the key alias in that keystore}"
[ -f "$KEYSTORE_PATH" ] || die "keystore not found: $KEYSTORE_PATH"
mkdir -p "$(dirname "$OUT")"
case "$(cd "$(dirname "$OUT")" && pwd)/" in "$ROOT"/*) die "write the output outside the repository" ;; esac

# Refuse to export a different key by mistake: the keystore must hold the certificate the GitHub releases use.
echo "Checking the keystore's certificate (enter the keystore password)…"
actual=$(keytool -list -v -keystore "$KEYSTORE_PATH" -alias "$KEY_ALIAS" | awk '/SHA256:/{print $2; exit}' | normalize)
[ "$actual" = "$EXPECTED_CERT_SHA256" ] || die "this key's SHA-256 is $actual, not the release certificate $EXPECTED_CERT_SHA256"
echo "OK: it is the existing release key."

echo "Exporting with PEPK (it asks for the keystore and key passwords)…"
java -jar "$PEPK" \
  --keystore="$KEYSTORE_PATH" \
  --alias="$KEY_ALIAS" \
  --output="$OUT" \
  --include-cert \
  --rsa-aes-encryption \
  --encryption-key-path="$PEM"

chmod 600 "$OUT"
echo
echo "Done: $OUT"
echo "Upload it in Play Console, then delete it: rm -P \"$OUT\""
