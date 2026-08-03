# Audiobool Player

A fast, local-first audiobook player for Android, iOS, macOS, Windows, and Linux.

## About

Audiobool is a personal audiobook app: point it at a folder of MP3, M4B, M4A,
or Opus files and listen with an immersive player, embedded chapter
navigation, reliable resume, bookmarks with notes, a sleep timer, and
background playback with lock-screen controls.

Everything stays on your device — no accounts, no telemetry, no
developer-hosted cloud. Your library, your progress, your privacy.

## Screenshots

### Mobile

| Library | Player | Player Controls | Player Expanded |
|---------|--------|-----------------|-----------------|
| ![Library](screenshot-library.png) | ![Player](screenshot-player.png) | ![Player Controls](screenshot-history.png) | ![Player Expanded](screenshot-player-expanded.png) |

| Collections | History | Settings | Settings Expanded |
|-------------|---------|----------|-------------------|
| ![Collections](screenshot-collections.png) | ![History](screenshot-settings.png) | ![Settings](screenshot-desktop.png) | ![Settings Expanded](screenshot-player-controls.png) |

### Desktop

| Desktop (sidebar + player) |
|----------------------------|
| *(see Settings above — `screenshot-desktop.png` shows the Settings screen)* |

## Features

- Local library scan (MP3, M4B, M4A, Opus) with incremental re-scans and
  BLAKE3 fingerprinting
- Immersive glassmorphism player: ambient cover-art backdrop, chapter drawer,
  stat tiles (time left, chapters left, completion, estimated finish)
- Background playback with lock-screen and media-notification controls
  (play/pause, ±30s seek, chapter skip)
- Smart resume with configurable rewind; per-book playback speed
- Timestamped bookmarks with notes
- Sleep timer (15 min, 30 min, end of chapter)
- Embedded chapter parsing (ID3 CHAP/CTOC, M4B chpl) with sidecar fallbacks
- Collections, history, search, sort, cached cover art
- Settings hub: audio presets, theme presets, custom hero accent, changelog

## Download

- **Android (arm64):** latest APK from the
  [Releases](https://github.com/manu2407/audiobool-player/releases) page.

## Tech stack

- Flutter UI with a Rust core (`flutter_rust_bridge`) and SQLite storage
- `just_audio` + `audio_service` on Android/iOS/macOS; `media_kit` on
  Windows/Linux

## Build

Prerequisites: Flutter SDK, Rust toolchain, Java 17 JDK (Android builds).

```sh
cd apps/flutter
flutter pub get
flutter test

# Rust checks
cargo fmt --all -- --check
cargo test --workspace
```

Android release APK (arm64):

```sh
cd apps/flutter
flutter build apk --release --target-platform android-arm64
```

Output: `apps/flutter/build/app/outputs/flutter-apk/app-release.apk`