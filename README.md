<div align="center">

<img src="audiobook_navy_logo.svg" width="120" alt="Audiobool logo"/>

# Audiobool Player

**A fast, local-first audiobook player for Android, iOS, macOS, Windows, and Linux.**

<br/>

![Platform](https://img.shields.io/badge/platform-Android%20%7C%20iOS%20%7C%20macOS%20%7C%20Windows%20%7C%20Linux-58E1FF?style=for-the-badge&labelColor=161616)
![Rust](https://img.shields.io/badge/Rust-000000?style=for-the-badge&logo=rust&logoColor=white)
![Flutter](https://img.shields.io/badge/Flutter-02569B?style=for-the-badge&logo=flutter&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-07405E?style=for-the-badge&logo=sqlite&logoColor=white)

![Stars](https://img.shields.io/github/stars/manu2407/audiobool-player?style=flat-square&color=58E1FF&labelColor=161616)
![Last commit](https://img.shields.io/github/last-commit/manu2407/audiobool-player?style=flat-square&color=58E1FF&labelColor=161616)
![No accounts](https://img.shields.io/badge/accounts-none-58E1FF?style=flat-square&labelColor=161616)
![No telemetry](https://img.shields.io/badge/telemetry-none-58E1FF?style=flat-square&labelColor=161616)

</div>

<br/>

## Contents

- [About](#about)
- [Screenshots](#screenshots)
- [Features](#features)
- [Download](#download)
- [iOS Sideloading](#ios-sideloading-free-no-apple-developer-account)
- [Tech Stack](#tech-stack)
- [Build](#build)

<br/>

## About

Audiobool is a personal audiobook app: point it at a folder of MP3, M4B, M4A, or Opus files and listen with an immersive player, embedded chapter navigation, reliable resume, bookmarks with notes, a sleep timer, and background playback with lock-screen controls.

> **Everything stays on your device** — no accounts, no telemetry, no developer-hosted cloud. Your library, your progress, your privacy.

<br/>

## Screenshots

<div align="center">

<table>
<tr>
<td align="center" width="25%"><img src="screenshots/screenshot-library.png" width="100%"/><br/><sub><b>Library</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-player.png" width="100%"/><br/><sub><b>Player</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-history.png" width="100%"/><br/><sub><b>Player Controls</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-player-expanded.png" width="100%"/><br/><sub><b>Player Expanded</b></sub></td>
</tr>
<tr>
<td align="center" width="25%"><img src="screenshots/screenshot-collections.png" width="100%"/><br/><sub><b>Collections</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-settings.png" width="100%"/><br/><sub><b>History</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-desktop.png" width="100%"/><br/><sub><b>Settings</b></sub></td>
<td align="center" width="25%"><img src="screenshots/screenshot-player-controls.png" width="100%"/><br/><sub><b>Settings Expanded</b></sub></td>
</tr>
</table>

</div>

<br/>

## Features

<table>
<tr>
<td valign="top" width="50%">

**Library**
- Local scan (MP3, M4B, M4A, Opus) with incremental re-scans
- BLAKE3 fingerprinting for reliable dedup/change detection
- Collections, history, search, sort, cached cover art

**Player**
- Immersive glassmorphism UI with ambient cover-art backdrop
- Chapter drawer + stat tiles (time left, chapters left, completion, ETA)
- Smart resume with configurable rewind, per-book playback speed

</td>
<td valign="top" width="50%">

**Playback**
- Background playback, lock-screen + notification controls
- Play/pause, ±30s seek, chapter skip
- Sleep timer (15 min / 30 min / end of chapter)
- Embedded chapter parsing (ID3 CHAP/CTOC, M4B chpl) with sidecar fallbacks

**Personalization**
- Timestamped bookmarks with notes
- Audio presets, theme presets, custom hero accent, changelog

</td>
</tr>
</table>

<br/>

## Download

| Platform | Source |
|---|---|
| **Android** (arm64) | Latest APK on the [Releases](https://github.com/manu2407/audiobool-player/releases) page |
| **iOS** | Unsigned IPA on the same [Releases](https://github.com/manu2407/audiobool-player/releases) page — no App Store listing yet, sideload it (steps below) |

<br/>

## iOS Sideloading (free, no Apple Developer account)

<details>
<summary><b>Expand step-by-step instructions</b></summary>
<br/>

The iOS build is unsigned, so you install it on your own iPhone with your Apple ID — no paid developer account needed.

1. Download `audiobool-unsigned.ipa` from the [Releases](https://github.com/manu2407/audiobool-player/releases) page.
2. On a Windows or macOS computer: install **iTunes** (provides the USB drivers) and **[Sideloadly](https://sideloadly.com)** or **AltStore**.
3. Plug your iPhone in via USB and trust the computer when prompted.
4. Open Sideloadly, drop the `.ipa` onto it, enter your Apple ID, and install.
5. On the iPhone: **Settings → General → VPN & Device Management**, tap your Apple ID, and tap **Trust**.
6. Launch Audiobool.

**Notes**
- Install **expires after 7 days** — re-sign with Sideloadly (~30s), or use AltStore to auto-refresh in the background.
- Requires iOS 13+ for the folder-picker and background playback.
- Local-first: no accounts, no servers — your audiobooks stay on your device.

</details>

<br/>

## Tech Stack

- **Flutter** UI with a **Rust** core via `flutter_rust_bridge`, **SQLite** storage
- `just_audio` + `audio_service` on Android/iOS/macOS
- `media_kit` on Windows/Linux

<br/>

## Build

**Prerequisites:** Flutter SDK, Rust toolchain, Java 17 JDK (for Android builds)

```bash
cd apps/flutter
flutter pub get
flutter test

# Rust checks
cargo fmt --all -- --check
cargo test --workspace
```

**Android release APK (arm64):**

```bash
cd apps/flutter
flutter build apk --release --target-platform android-arm64
```

Output: `apps/flutter/build/app/outputs/flutter-apk/app-release.apk`

<br/>

<div align="center">
<sub>Built local-first. No accounts. No telemetry. No cloud.</sub>
</div>
