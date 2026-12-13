#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ASSETS_DIR="$SCRIPT_DIR/../assets/screenrec"
SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk}"
ANDROID_JAR="$SDK_DIR/platforms/android-36/android.jar"
D8_JAR="$SDK_DIR/build-tools/36.0.0/lib/d8.jar"
BUILD_TMP="$SCRIPT_DIR/target/dex-build"

mkdir -p "$ASSETS_DIR" "$BUILD_TMP"

echo "[1/2] Building libazenith_screenrec.so..."
(
    cd "$SCRIPT_DIR"
    cargo build --release
)
cp "$SCRIPT_DIR/target/release/libazenith_screenrec.so" "$ASSETS_DIR/libazenith_screenrec.so"

echo "[2/2] Building azenith_screenrec.dex..."
javac --release 11 -cp "$ANDROID_JAR" -d "$BUILD_TMP" \
    "$SCRIPT_DIR/java/zx/azenith/screenrec/ScreenRecMain.java"
java -cp "$D8_JAR" com.android.tools.r8.D8 --min-api 26 --output "$BUILD_TMP" \
    "$BUILD_TMP/zx/azenith/screenrec/"*.class
cp "$BUILD_TMP/classes.dex" "$ASSETS_DIR/azenith_screenrec.dex"

ls -lh "$ASSETS_DIR/libazenith_screenrec.so" "$ASSETS_DIR/azenith_screenrec.dex"
