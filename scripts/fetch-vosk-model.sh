#!/bin/bash
# Fetch the offline Turkish speech model used by the assistant (about 35 MB).
# Pass a path to an already downloaded zip to skip the download.
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
TARGET="$SCRIPT_DIR/../flutter_app/android/app/src/main/assets/vosk-tr"
TMP_DIR=$(mktemp -d)
trap 'rm -rf "$TMP_DIR"' EXIT
ZIP="${1:-$TMP_DIR/model.zip}"
[ -f "$ZIP" ] || curl -fsSL https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip -o "$ZIP"
unzip -q "$ZIP" -d "$TMP_DIR/x"
mkdir -p "$TARGET"
cp -r "$TMP_DIR"/x/*/. "$TARGET/"
echo "Model ready: $TARGET"
