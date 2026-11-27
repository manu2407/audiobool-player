# ADR-009: Adopt Android SDK 36 target floor, lifecycle-aware collection, and strict release checks

## Status

Accepted

## Date

2026-11-27

## Context

The Android build targeted SDK 34 with Java 8 bytecode settings, collected UI `StateFlow` streams via raw `collectAsState()`, carried broad `-keep` ProGuard wildcard rules, and lacked a CI lint/clippy/formatting enforcement gate.

## Decision

- Upgrade `compileSdk` and `targetSdk` to `36` and bytecode targets to Java 17 across `app`, `benchmark`, and `baselineprofile`, paired with `enableEdgeToEdge()`, `android:enableOnBackInvokedCallback="true"`, and explicit `data_extraction_rules.xml` / `backup_rules.xml` excluding SQLite files.
- Migrate Compose state observers across the app from `collectAsState()` to `collectAsStateWithLifecycle()` so backgrounded flows stop collecting.
- Tighten `proguard-rules.pro` to explicit JNI/worker/serialization entry points and add a release lint baseline + `-printusage` / `-printseeds` diagnostics, reducing release `classes.dex` and APK size.
- Require `cargo fmt --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, and `./gradlew :app:lintDebug testDebugUnitTest assembleRelease` in CI.

## Consequences

- Android builds target the current API level cleanly with lifecycle-safe reactive UI collection and reproducible size-checked release APKs.
- Regressions in formatting, Rust lints, or Android lint/build health fail fast in CI.
