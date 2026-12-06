#!/usr/bin/env bash
# Runs the targeted unit tests for Quran audio and offline Tafsir (not the full suite).
#   tools/dev/test.sh                      audio + Tafsir unit tests
#   tools/dev/test.sh TafsirTest           one test class
# Optional real-data check: TAFSIR_DUMP=/path/tafsir-book-272.json.gz [TAFSIR_SHA=<sha256 from manifest>] tools/dev/test.sh TafsirTest
set -euo pipefail
cd "$(dirname "$0")/../.."
if [ $# -gt 0 ]; then args=(); for c in "$@"; do args+=(--tests "com.muezzin.app.$c"); done
else args=(--tests com.muezzin.app.QuranAudioTest --tests com.muezzin.app.TafsirTest); fi
./gradlew :app:testGithubDebugUnitTest --rerun "${args[@]}"
