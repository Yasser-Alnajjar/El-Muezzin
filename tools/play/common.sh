# Shared helpers for the Google Play release scripts. Sourced, not run.
# Holds no secrets: only the PUBLIC certificate fingerprint of the existing release key.

# SHA-256 of the certificate every GitHub release APK is signed with (CN=El Muezzin).
# Google Play's "App signing key certificate" must show this same value.
EXPECTED_CERT_SHA256="35f7d5839fc8c32e1573c7015be82ae24afd1ae23acce4e5b1759c1bec16cf1a"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

die() { echo "error: $*" >&2; exit 1; }

# Same rule as .github/workflows/build.yml and Changelog.codeFor: 1.0.x -> x, otherwise major*10000 + minor*100 + patch.
version_code() {
  [[ "$1" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]] || die "version must look like 1.2.3 (got '$1')"
  local maj=${BASH_REMATCH[1]} min=${BASH_REMATCH[2]} pat=${BASH_REMATCH[3]}
  if [ "$maj" = 1 ] && [ "$min" = 0 ]; then echo "$pat"; else echo $((maj * 10000 + min * 100 + pat)); fi
}

# The newest apksigner from the Android SDK build-tools.
find_apksigner() {
  local sdk dir
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Library/Android/sdk" /opt/homebrew/share/android-commandlinetools; do
    [ -n "$sdk" ] && [ -d "$sdk/build-tools" ] || continue
    dir=$(ls -1 "$sdk/build-tools" | sort -V | tail -1)
    [ -x "$sdk/build-tools/$dir/apksigner" ] && { echo "$sdk/build-tools/$dir/apksigner"; return; }
  done
  command -v apksigner || die "apksigner not found: install Android SDK build-tools or set ANDROID_HOME"
}

# Lower-case hex without colons.
normalize() { tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]'; }
