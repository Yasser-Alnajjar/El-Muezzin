#!/usr/bin/env bash
# Builds the GitHub debug app, installs it on the running emulator/device (keeping the app's data) and opens it.
#
# The installed app may have a higher versionCode than a local debug build (e.g. 10200 from a release), and Android
# refuses a downgrade. So the build uses the installed versionCode when it is higher: `adb install -r` is then a normal
# update and keeps settings, downloaded recitations and Tafsir. Nothing is ever uninstalled.
#
#   tools/dev/run.sh             build, install, open
#   tools/dev/run.sh --build     build only (no device needed)
set -euo pipefail
cd "$(dirname "$0")/../.."
PKG="io.github.yasseralnajjar.muezzin"
APK="app/build/outputs/apk/github/debug/app-github-debug.apk"
DEFAULT_CODE=28

device=""
if [ "${1:-}" != "--build" ] && adb get-state >/dev/null 2>&1; then device=1; fi

code="${VERSION_CODE:-}"
if [ -z "$code" ]; then
  code=$DEFAULT_CODE
  if [ -n "$device" ]; then
    installed=$(adb shell dumpsys package "$PKG" 2>/dev/null | grep -m1 -o 'versionCode=[0-9]*' | cut -d= -f2 || true)
    if [ -n "$installed" ] && [ "$installed" -gt "$code" ]; then code=$installed; fi
  fi
fi
echo "Building with versionCode $code"
VERSION_CODE=$code ./gradlew :app:assembleGithubDebug

if [ -z "$device" ]; then
  echo "Built: $APK"
  [ "${1:-}" = "--build" ] || echo "No emulator/device connected: start one with tools/dev/emulator.sh, then run this again."
  exit 0
fi
adb install -r "$APK"
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null
echo "Installed and opened $PKG"
