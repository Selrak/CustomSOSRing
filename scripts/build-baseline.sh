#!/usr/bin/env bash
# Build the original F-Droid flavour (no proprietary backend secrets).
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -f gradlew || ! -f app/build.gradle.kts ]]; then
  echo "Run from a SOS Ring checkout." >&2; exit 1
fi
bash ./gradlew --no-daemon :app:testFdroidDebugUnitTest :app:assembleFdroidDebug
apk=app/build/outputs/apk/fdroid/debug/app-fdroid-debug.apk
test -f "$apk"
printf '\nAPK: %s/%s\n' "$PWD" "$apk"
