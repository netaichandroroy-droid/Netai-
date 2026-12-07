#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

echo "=========================================="
echo "  Rafiqul Islam - APK Builder"
echo "=========================================="

if ! command -v java >/dev/null 2>&1; then
  echo "[ERROR] Java (JDK 17 or 21) was not found in PATH."
  echo "Please install JDK 17/21 or Android Studio, then run: bash build-apk.sh"
  exit 1
fi

if [ ! -f "debug.keystore" ] && [ -f "debug.keystore.base64" ]; then
  echo "Restoring debug.keystore from debug.keystore.base64..."
  if base64 -d debug.keystore.base64 > debug.keystore 2>/dev/null; then
    :
  else
    base64 -D -i debug.keystore.base64 -o debug.keystore
  fi
fi

if [ ! -f ".env" ]; then
  if [ -f ".env.example" ]; then
    cp ".env.example" ".env"
  else
    touch ".env"
  fi
fi

chmod +x ./gradlew 2>/dev/null || true

echo "Building Debug APK... Please wait (first run downloads Gradle/dependencies)."
sh ./gradlew assembleDebug --stacktrace

APK_SRC="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$APK_SRC" ]; then
  echo "[ERROR] Build finished, but $APK_SRC was not found."
  exit 1
fi

mkdir -p apk
cp "$APK_SRC" "apk/Rafiqul-Islam.apk"

echo ""
echo "=========================================="
echo "  SUCCESS! APK is ready:"
echo "  1) $SCRIPT_DIR/apk/Rafiqul-Islam.apk"
echo "  2) $SCRIPT_DIR/$APK_SRC"
echo "=========================================="
