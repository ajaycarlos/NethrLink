#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

DIST_DIR="${ROOT_DIR}/dist/android"
mkdir -p "$DIST_DIR"

SDK_PATH="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
if [ ! -d "$SDK_PATH" ]; then
    echo "Android SDK not found at $SDK_PATH" >&2
    exit 1
fi
printf "sdk.dir=%s\n" "$SDK_PATH" > android/local.properties

echo "==> Running Android unit tests and building Release APK + Play Store AAB..."
(
    cd android
    ./gradlew testDebugUnitTest assembleRelease bundleRelease --no-daemon
)

rm -f "${DIST_DIR}/"*.apk "${DIST_DIR}/"*.aab
cp android/app/build/outputs/apk/release/app-release.apk "${DIST_DIR}/NethrLink-v11.2.7.apk"
cp android/app/build/outputs/bundle/release/app-release.aab "${DIST_DIR}/app-release.aab"

echo "==> Android build complete:"
ls -lh "$DIST_DIR"
