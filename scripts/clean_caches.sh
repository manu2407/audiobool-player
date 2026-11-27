#!/bin/bash
set -euo pipefail

# Reclaim disk space by cleaning compiled Rust, Android Gradle, and Desktop build caches.
# Keeps source code, git history, prebuilt jniLibs/*.so, and release-beta.apk intact.

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$PROJECT_ROOT"

if [ -x "$PROJECT_ROOT/apps/android/gradlew" ]; then
    (cd "$PROJECT_ROOT/apps/android" && ./gradlew --stop) || true
fi

if command -v cargo >/dev/null 2>&1; then
    cargo clean || true
fi

rm -rf \
    "$PROJECT_ROOT/target" \
    "$PROJECT_ROOT/apps/desktop/src-tauri/target" \
    "$PROJECT_ROOT/apps/desktop/build" \
    "$PROJECT_ROOT/apps/android/.gradle" \
    "$PROJECT_ROOT/apps/android/build" \
    "$PROJECT_ROOT/apps/android/app/build" \
    "$PROJECT_ROOT/apps/android/benchmark/build"

echo "Caches cleaned. Current repository disk usage: $(du -sh "$PROJECT_ROOT" | cut -f1)"
