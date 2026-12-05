#!/usr/bin/env bash
# Checks that an APK or AAB is signed with the existing release certificate.
# Usage: tools/play/verify-signing.sh <file.apk|file.aab> [expected-sha256]
set -euo pipefail
source "$(dirname "$0")/common.sh"

f="${1:-}"; [ -f "$f" ] || die "usage: $0 <file.apk|file.aab> [expected-sha256]"
expected=$(printf '%s' "${2:-$EXPECTED_CERT_SHA256}" | normalize)

case "$f" in
  *.apk) actual=$("$(find_apksigner)" verify --print-certs "$f" 2>/dev/null \
           | awk -F': ' '/^Signer #1 certificate SHA-256 digest/{print $2}' | normalize) ;;
  # An AAB carries a JAR signature; keytool reads its certificate
  *.aab) actual=$(keytool -printcert -jarfile "$f" 2>/dev/null \
           | awk '/SHA256:/{print $2; exit}' | normalize) ;;
  *) die "not an .apk or .aab: $f" ;;
esac

[ -n "$actual" ] || die "$f is not signed (or the signature could not be read)"
echo "file:     $f"
echo "expected: $expected"
echo "actual:   $actual"
if [ "$actual" = "$expected" ]; then echo "OK: signed with the existing release certificate"
else echo "MISMATCH: NOT signed with the existing release certificate" >&2; exit 1; fi
