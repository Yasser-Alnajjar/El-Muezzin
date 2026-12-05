#!/usr/bin/env bash
# Builds the Google Play AAB (and the matching GitHub APK) signed with the existing release keystore, then verifies both.
# Usage: tools/play/build-play-release.sh <version, e.g. 1.2.0>
#
# Needs KEYSTORE_PATH and KEY_ALIAS in the environment; asks for the two passwords if they aren't set.
# Nothing is written to disk except the build outputs; passwords live only in this process's environment.
set -euo pipefail
source "$(dirname "$0")/common.sh"

VERSION_NAME="${1:-}"; [ -n "$VERSION_NAME" ] || die "usage: $0 <version, e.g. 1.2.0>"
VERSION_CODE=$(version_code "$VERSION_NAME")
export VERSION_NAME VERSION_CODE

: "${KEYSTORE_PATH:?set KEYSTORE_PATH to the existing release keystore (.jks)}"
: "${KEY_ALIAS:?set KEY_ALIAS to the key alias in that keystore}"
[ -f "$KEYSTORE_PATH" ] || die "keystore not found: $KEYSTORE_PATH"
case "$(cd "$(dirname "$KEYSTORE_PATH")" && pwd)/" in "$ROOT"/*) die "keep the keystore outside the repository" ;; esac
if [ -z "${KEYSTORE_PASSWORD:-}" ]; then read -rsp "Keystore password: " KEYSTORE_PASSWORD; echo; fi
if [ -z "${KEY_PASSWORD:-}" ]; then read -rsp "Key password (Enter = same as keystore): " KEY_PASSWORD; echo; fi
KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
export KEYSTORE_PATH KEY_ALIAS KEYSTORE_PASSWORD KEY_PASSWORD

echo "Building $VERSION_NAME (versionCode $VERSION_CODE)…"
cd "$ROOT"
./gradlew clean bundlePlayRelease assembleGithubRelease --no-daemon

AAB="$ROOT/app/build/outputs/bundle/playRelease/app-play-release.aab"
APK="$ROOT/app/build/outputs/apk/github/release/app-github-release.apk"
echo; "$ROOT/tools/play/verify-signing.sh" "$AAB"
echo; "$ROOT/tools/play/verify-signing.sh" "$APK"

# R8 mapping for Play's crash deobfuscation: AGP puts it inside the AAB, so nothing extra to upload
if unzip -l "$AAB" | grep -q "proguard.map"; then echo; echo "R8 mapping is included in the AAB."; fi

echo
echo "Upload to Play Console: $AAB"
echo "GitHub APK (same certificate): $APK"
