# ADR-008: Unify Shrovia internal namespace and derive release metadata from Gradle

## Status

Accepted

## Date

2026-11-27

## Context

Although the product had rebranded from Audiobool / BookPlayer to Shrovia, internal Rust crate names (`audiobool-*`), Android source packages (`com.book.player`), SQLite filename (`bookplayer.sqlite`), and version constants remained fragmented. Meanwhile, `AboutSecrets.kt` duplicated `versionCode` and `versionName` literals separately from Gradle.

## Decision

- Rename Rust workspace crates to `shrovia-db`, `shrovia-fingerprinting`, `shrovia-library`, `shrovia-metadata`, `shrovia_core`, and `shrovia_jni` (`libshrovia_jni.so`), updating JNI symbols accordingly.
- Migrate Android source packages from `com.book.player` to `com.shrovia.player` and rename database files to `shrovia.sqlite`, adding one-time startup migration (`ShroviaApp.migrateLegacyDatabaseIfNeeded`) for existing `bookplayer.sqlite*` files.
- Keep `applicationId = "com.SHROVIA.player"` unchanged so installed app identity and updates remain continuous, and keep `dev.m4btool.M4bTool` (`libm4b_tool_jni.so`) unchanged to preserve its prebuilt JNI symbol bindings.
- Enable `buildConfig = true` in Gradle and derive `ShroviaRelease.VERSION_CODE` and `VERSION_NAME` directly from `BuildConfig`.

## Consequences

- Internal package paths, crate names, and compiled native libraries match the Shrovia product identity cleanly.
- Existing installs upgrade seamlessly without losing database history, and in-app version labels cannot drift from APK metadata.
