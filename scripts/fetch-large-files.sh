#!/bin/bash
# Takes the large files that are not in git out of a released APK, so the project can be built.
#   scripts/fetch-large-files.sh sorix-aag.apk
# Still needed after this: sherpa-onnx-2.0.4.jar, see docs/development.md.
set -euo pipefail
APK="$(realpath "$1")"
MAIN="$(cd "$(dirname "$0")" && pwd)/../flutter_app/android/app/src/main"
TMP_DIR=$(mktemp -d)
trap 'rm -rf "$TMP_DIR"' EXIT
unzip -q "$APK" 'assets/seda/*' 'assets/fettah/*' 'assets/vosk-tr/*' \
  lib/arm64-v8a/libmantik.so lib/arm64-v8a/libsherpa-onnx-jni.so -d "$TMP_DIR"
mkdir -p "$MAIN/assets" "$MAIN/jniLibs/arm64-v8a"
cp -r "$TMP_DIR"/assets/. "$MAIN/assets/"
cp "$TMP_DIR"/lib/arm64-v8a/*.so "$MAIN/jniLibs/arm64-v8a/"
echo "Ready: $MAIN"
