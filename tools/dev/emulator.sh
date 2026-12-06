#!/usr/bin/env bash
# Starts the Pixel_10_Pro emulator with sound. Keeps running while the emulator is open: run it in its own terminal tab.
# Do not add -no-audio: that is what muted the emulator before.
set -euo pipefail
SDK="${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}"
AVD="${AVD:-Pixel_10_Pro}"
exec "$SDK/emulator/emulator" -avd "$AVD" -gpu host -feature -Vulkan -no-snapshot-load "$@"
