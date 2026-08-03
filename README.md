# Audiobook Project Docs

This folder contains the working documents for the version-one audiobook app.

## Files

- `AGENT.md` — how the coding agent should behave
- `UI_AGENT.md` — Principal Product Designer & Flutter UI Architect guidelines
- `DESIGN_TOKENS.md` — single source of truth for visual tokens, spacing, colors, typography, and motion
- `ARCHITECTURE.md` — pinned stack, module boundaries, backend choices, and system shape
- `BENCHMARKS.md` — performance budgets and measurement rules
- `PROGRAM.md` — product scope and version-one feature set
- `CODING_STANDARDS.md` — coding rules and dependency boundaries
- `docs/CONTINUITY_MANIFEST.md` — short read order for the next coding model
- `docs/CONTINUITY_HANDOFF.md` — dated technical handoff and next work queue
- `docs/decisions/` — architecture decision records:

  - `ADR-001-player-backend-boundary.md` — `just_audio`/`media_kit` playback boundary
  - `ADR-002-rust-database-and-bridge-foundation.md` — Rust core, SQLite, `flutter_rust_bridge`
  - `ADR-003-playback-memory-and-smart-resume.md` — playback memory and resume behavior
  - `ADR-004-m4b-chapter-resolution-and-player-layout.md` — chapter resolution precedence and player layout

## Version-one stack

The docs assume the following exact choices unless the user approves a redesign:
- Flutter UI
- Rust core
- `flutter_rust_bridge`
- SQLite
- `just_audio` + `audio_service` on Android/iOS/macOS
- `media_kit` on Windows/Linux

## Current implementation

The Flutter app lives in `apps/flutter/` and includes:

- a Material 3 app shell with Library, Player, History, Collections, and
  Settings destinations
- an immersive glassmorphism player with ambient cover-art backdrop, animated
  playing indicator, circular glow artwork, stat tiles (time left, chapters
  left, completed %, estimated finish), and full transport controls
  (play/pause, ±30s, chapter previous/next)
- background playback on Android/iOS/macOS through `audio_service`: media
  session, lock-screen controls, and a branded media notification with the
  accent color, cover artwork, and play/pause, ±30s seek, and chapter buttons
- `just_audio` and `media_kit` playback backends behind one controller boundary
- a Rust workspace with SQLite database, playback memory, and bridge-facing library models
- per-book playback speed and timestamped bookmarks with notes, backed by SQLite
- a key/value settings store for global preferences (rewind duration, default
  speed, theme, accent, audio preset) persisted from the Settings hub
- Settings sections for audio presets, theme presets, custom hero accent,
  playback preferences, an in-app version changelog ("What's New"), and an
  About card (version, privacy statement)
- embedded chapter parsing (MP3 ID3 `CHAP`/`CTOC`, M4B `chpl`) with sidecar fallbacks
- lazy sliver library lists, cached cover-art thumbnails, and palette-consistent
  theming across sheets, dialogs, and the mobile/desktop shells

The Flutter platform runners have been generated for Android, iOS, macOS,
Windows, and Linux. A Flutter SDK is required for dependency resolution,
testing, and platform builds.

## Flutter quick start

From the repository root, after installing Flutter:

```sh
cd apps/flutter
flutter pub get
flutter test

# Rust checks
cargo fmt --all -- --check
cargo test --workspace
```

## Android release build

Release builds need the Java 17 JDK and the project's pinned Rust toolchain on
`PATH`:

```sh
cd apps/flutter
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export PATH="$HOME/.rustup/toolchains/stable-x86_64-unknown-linux-gnu/bin:$PATH"
flutter build apk --release
```

Output: `apps/flutter/build/app/outputs/flutter-apk/app-release.apk`
(≈92 MB; the media_kit/libmpv native libs for all four ABIs dominate the size —
arm64-only or split-ABI builds shrink it further).

Notes:
- Flutter's Gradle plugin enables R8 resource shrinking for release builds by
  default; `shrink=false` is set in `android/gradle.properties` so notification
  icons referenced only at runtime are kept in the APK.
- The first build downloads the `media_kit_libs_android_audio` v1.1.8 jars from
  GitHub; if that download times out, fetch them into
  `build/media_kit_libs_android_audio/v1.1.8/` manually and verify the MD5s
  listed in `media_kit_libs_android_audio-1.3.8/android/build.gradle`.

## Local library only

There is no bundled demo content. The app scans a user-selected audiobook
folder into its SQLite library; playback, chapters, covers, and resume state
all come from that local library. The app requires Android's "All files access"
permission to scan folders outside app storage.
