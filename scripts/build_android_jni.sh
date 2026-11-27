#!/bin/bash
set -euo pipefail

# Build Android Rust JNI shared libraries into apps/android/app/src/main/jniLibs.
# Usage:
#   ./scripts/build_android_jni.sh              # Default: arm64-v8a (release) + x86_64 (emulator)
#   ./scripts/build_android_jni.sh --arm64-only # Release device ABI only
#   ./scripts/build_android_jni.sh --all-abis   # Include legacy armeabi-v7a as well

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    NDK_SEARCH_PATH="/home/manu/Development/Android/Sdk/ndk/28.2.13676358"
    if [ -d "$NDK_SEARCH_PATH" ]; then
        export ANDROID_NDK_HOME="$NDK_SEARCH_PATH"
        echo "Auto-detected NDK at $ANDROID_NDK_HOME"
    fi
fi

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_LIBS_DIR="$PROJECT_ROOT/apps/android/app/src/main/jniLibs"

case "${1:-}" in
    --arm64-only)
        TARGETS=("arm64-v8a")
        RUST_TARGETS=("aarch64-linux-android")
        ;;
    --all-abis)
        TARGETS=("arm64-v8a" "armeabi-v7a" "x86_64")
        RUST_TARGETS=("aarch64-linux-android" "armv7-linux-androideabi" "x86_64-linux-android")
        ;;
    "")
        TARGETS=("arm64-v8a" "x86_64")
        RUST_TARGETS=("aarch64-linux-android" "x86_64-linux-android")
        ;;
    *)
        echo "Unknown option: $1 (expected --arm64-only or --all-abis)" >&2
        exit 1
        ;;
esac

echo "Building Android JNI libraries: ${TARGETS[*]}..."
mkdir -p "$JNI_LIBS_DIR"

LLVM_STRIP="${ANDROID_NDK_HOME:-}/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"

for i in "${!TARGETS[@]}"; do
    TARGET="${TARGETS[$i]}"
    RUST_TARGET="${RUST_TARGETS[$i]}"

    echo "--------------------------------------------------"
    echo "Building for $TARGET ($RUST_TARGET)..."
    echo "--------------------------------------------------"

    cargo ndk -t "$RUST_TARGET" build --release -p audiobool_jni

    mkdir -p "$JNI_LIBS_DIR/$TARGET"
    cp "$PROJECT_ROOT/target/$RUST_TARGET/release/libaudiobool_jni.so" "$JNI_LIBS_DIR/$TARGET/"
    if [ -x "$LLVM_STRIP" ]; then
        "$LLVM_STRIP" --strip-all "$JNI_LIBS_DIR/$TARGET/libaudiobool_jni.so"
    fi

    echo "Done: $JNI_LIBS_DIR/$TARGET/libaudiobool_jni.so ($(du -h "$JNI_LIBS_DIR/$TARGET/libaudiobool_jni.so" | cut -f1))"
done

echo "--------------------------------------------------"
echo "All requested JNI libraries built and stripped."
