# Shrovia Release Checklist

This document defines the repeatable procedure for cutting and deploying a release of Shrovia.

## 1. Version & Identity

1. Update `[workspace.package] version` in `Cargo.toml`.
2. Increment `versionCode` (+1) and update `versionName` in `apps/android/app/build.gradle.kts`.
   - `ShroviaRelease` in `apps/android/app/src/main/kotlin/com/shrovia/player/ui/settings/AboutSecrets.kt` reads `BuildConfig.VERSION_CODE` and `BuildConfig.VERSION_NAME` automatically so Gradle and the in-app update checker cannot drift.
   - Keep `VERSION_CODENAME` and `VERSION_LABEL` aligned with `AboutSecretsTest`.
3. If any Rust code changed, rebuild all Android JNI ABIs:
   ```bash
   ./scripts/build_android_jni.sh --all-abis
   ```

## 2. Pre-Release Verification

Run the full Rust and Android validation suites locally before tagging or deploying:

```bash
cargo fmt --check
cargo clippy --workspace --all-targets -- -D warnings
cargo clippy -p shrovia_core --all-features --all-targets -- -D warnings
cargo test --workspace
cargo test -p shrovia_core --all-features

cd apps/android
./gradlew :app:lintDebug testDebugUnitTest assembleRelease
```

Verify artifact sizes:

```bash
ls -lh apps/android/app/build/outputs/apk/release/app-release.apk
unzip -l apps/android/app/build/outputs/apk/release/app-release.apk | grep -E 'classes.*\.dex|libshrovia_jni\.so'
```

## 3. Deploy to Kestrel Server

1. Copy the release APK to the repository root:
   ```bash
   cp apps/android/app/build/outputs/apk/release/app-release.apk release-beta.apk
   ```
2. Upload the APK to the Kestrel web root:
   ```bash
   scp -i ~/.ssh/ssd_vm_key release-beta.apk root@192.168.122.100:/usr/local/share/kestrel/web/BookPlayer.apk
   ```
3. Update `/usr/local/share/kestrel/web/app-version.json` with the matching `versionCode`, `versionName`, `publishedAt`, and prepend the new release notes at the top of `changelog` while preserving `kestrel:kestrel` ownership.
4. Confirm live endpoint health:
   ```bash
   curl -fsS http://192.168.122.100:8484/app-version.json
   ```
