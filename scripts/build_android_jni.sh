#!/bin/bash
set -e

# Configuration
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_LIBS_DIR="$PROJECT_ROOT/apps/android/app/src/main/jniLibs"
TARGETS=("arm64-v8a" "armeabi-v7a" "x86_64")
RUST_TARGETS=("aarch64-linux-android" "armv7-linux-androideabi" "x86_64-linux-android")

echo "Building Android JNI libraries..."

mkdir -p "$JNI_LIBS_DIR"

for i in "${!TARGETS[@]}"; do
    TARGET="${TARGETS[$i]}"
    RUST_TARGET="${RUST_TARGETS[$i]}"

    echo "--------------------------------------------------"
    echo "Building for $TARGET ($RUST_TARGET)..."
    echo "--------------------------------------------------"

    cargo ndk -t "$RUST_TARGET" build --release -p audiobool_jni

    mkdir -p "$JNI_LIBS_DIR/$TARGET"
    cp "$PROJECT_ROOT/target/$RUST_TARGET/release/libaudiobool_jni.so" "$JNI_LIBS_DIR/$TARGET/"

    echo "Done: $JNI_LIBS_DIR/$TARGET/libaudiobool_jni.so"
done

echo "--------------------------------------------------"
echo "All JNI libraries built and copied successfully."
