#!/bin/bash
set -euo pipefail

# Build, test, package, and deploy BookPlayer Android release APK to kestrel-server.
# Prerequisite: bump versionCode + versionName in apps/android/app/build.gradle.kts
# and BookPlayerRelease.VERSION_CODE in AboutSecrets.kt, and update
# /usr/local/share/kestrel/web/app-version.json on kestrel-server.

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
KESTREL_HOST="${KESTREL_HOST:-root@192.168.122.100}"
SSH_KEY="${KESTREL_SSH_KEY:-$HOME/.ssh/ssd_vm_key}"
REMOTE_APK="/usr/local/share/kestrel/web/BookPlayer.apk"

echo "==> Running Android unit tests & assembling release APK..."
(
    cd "$PROJECT_ROOT/apps/android"
    ./gradlew testDebugUnitTest assembleRelease
)

APK_OUT="$PROJECT_ROOT/apps/android/app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$APK_OUT" ]; then
    echo "ERROR: Expected APK not found at $APK_OUT" >&2
    exit 1
fi

cp "$APK_OUT" "$PROJECT_ROOT/release-beta.apk"
echo "==> Copied $APK_OUT -> release-beta.apk ($(du -h "$PROJECT_ROOT/release-beta.apk" | cut -f1))"

if [ "${1:-}" = "--no-deploy" ]; then
    echo "==> Skipping upload (--no-deploy)."
    exit 0
fi

echo "==> Uploading BookPlayer.apk to $KESTREL_HOST:$REMOTE_APK..."
scp -i "$SSH_KEY" "$APK_OUT" "$KESTREL_HOST:$REMOTE_APK"
ssh -i "$SSH_KEY" "$KESTREL_HOST" "chown kestrel:kestrel '$REMOTE_APK' && ls -lh '$REMOTE_APK'"

echo "==> Reminder: ensure $KESTREL_HOST:/usr/local/share/kestrel/web/app-version.json matches versionCode/versionName/changelog."
