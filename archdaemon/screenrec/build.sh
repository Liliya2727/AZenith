#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ASSETS_DIR="$SCRIPT_DIR/out"
SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk}"
NDK_SYSROOT="$SDK_DIR/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/sysroot"
ANDROID_JAR="$SDK_DIR/platforms/android-36/android.jar"
D8_JAR="$SDK_DIR/build-tools/36.0.0/lib/d8.jar"
BUILD_TMP="$SCRIPT_DIR/target/dex-build"

mkdir -p "$ASSETS_DIR" "$BUILD_TMP"

echo "[1/3] Building libazenith_screenrec_arm64.so (aarch64-linux-android)..."
(
    cd "$SCRIPT_DIR"
    cargo build --release
)
cp "$SCRIPT_DIR/target/release/libazenith_screenrec.so" "$ASSETS_DIR/libazenith_screenrec_arm64.so"

echo "[2/3] Building libazenith_screenrec_arm32.so (armv7-linux-androideabi)..."
ARM32_WRAPPER="$BUILD_TMP/cc-arm32.sh"
cat > "$ARM32_WRAPPER" <<EOF
#!/usr/bin/env bash
exec clang --target=armv7a-linux-androideabi26 --sysroot="$NDK_SYSROOT" -fuse-ld=lld "\$@"
EOF
chmod +x "$ARM32_WRAPPER"
if (
    cd "$SCRIPT_DIR"
    CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$ARM32_WRAPPER" \
        cargo build --release --target armv7-linux-androideabi 2>/dev/null
); then
    cp "$SCRIPT_DIR/target/armv7-linux-androideabi/release/libazenith_screenrec.so" \
       "$ASSETS_DIR/libazenith_screenrec_arm32.so"
else
    echo "    (skipped arm32: armv7-linux-androideabi rlibs not installed on this host)"
fi

echo "[3/3] Building azenith_screenrec.dex..."
javac --release 11 -cp "$ANDROID_JAR" -d "$BUILD_TMP" \
    "$SCRIPT_DIR/java/zx/azenith/screenrec/ScreenRecMain.java"
java -cp "$D8_JAR" com.android.tools.r8.D8 --min-api 26 --output "$BUILD_TMP" \
    "$BUILD_TMP/zx/azenith/screenrec/"*.class
cp "$BUILD_TMP/classes.dex" "$ASSETS_DIR/azenith_screenrec.dex"

rm -f "$ASSETS_DIR/libazenith_screenrec.so"
ls -lh "$ASSETS_DIR/"*
