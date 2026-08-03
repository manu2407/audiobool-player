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
| ![Library](screenshots/screenshot-library.png) | ![Player](screenshots/screenshot-player.png) | ![Player Controls](screenshots/screenshot-history.png) | ![Player Expanded](screenshots/screenshot-player-expanded.png) |

| Collections | History | Settings | Settings Expanded |
|-------------|---------|----------|-------------------|
| ![Collections](screenshots/screenshot-collections.png) | ![History](screenshots/screenshot-settings.png) | ![Settings](screenshots/screenshot-desktop.png) | ![Settings Expanded](screenshots/screenshot-player-controls.png) |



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
- **iOS:** unsigned IPA from the same Releases page. No App Store listing
  yet — sideload it with a free Apple ID (steps below).

### iOS sideloading (free, no Apple Developer account)

The iOS build is unsigned, so you install it on your own iPhone with your
Apple ID — no paid developer account needed.

1. Download `audiobool-unsigned.ipa` from the
   [Releases](https://github.com/manu2407/audiobool-player/releases) page.
2. On a Windows or macOS computer: install **iTunes** (provides the USB
   drivers) and **Sideloadly** (https://sideloadly.com) or **AltStore**.
3. Plug your iPhone in via USB and trust the computer when prompted.
4. Open Sideloadly, drop the `.ipa` onto it, enter your Apple ID, and install.
5. On the iPhone: **Settings → General → VPN & Device Management**, tap your
   Apple ID, and tap **Trust**.
6. Launch Audiobool.

Notes:
- The install **expires after 7 days**; re-install/re-sign with Sideloadly
  (takes ~30 seconds), or use AltStore to auto-refresh it in the background.
- You need at least iOS 13 for the folder-picker and background playback.
- The app is local-first: no accounts, no servers, your audiobooks stay on
  your device.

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
