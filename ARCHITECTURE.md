# ARCHITECTURE.md

## 1. System shape

The project is a cross-platform, local-first audiobook application.

Version 1 is a personal listening app, not a community platform.

Core priorities:
- Fast local playback
- Reliable resume state
- Library management
- Device continuity
- User-owned backup
- Clean modular code

---

## 2. Pinned implementation stack for version 1

These are the exact implementation choices for the first release.

### UI layer
- **Flutter**
- Flutter owns screens, widgets, routing, presentation, and platform integration.

### Core engine
- **Rust**
- Rust owns library indexing, metadata parsing, sync policy, resume policy, backup policy, search indexing, and playback state.

### Bridge layer
- **flutter_rust_bridge**
- This is the only approved bridge between Flutter and Rust for version 1.

### Local storage
- **SQLite**
- Use a local database for library metadata, playback state, bookmarks, notes, collections, scan state, and sync state.

### Rust-side foundational crates
Use these exact crates unless the user approves a redesign:
- `flutter_rust_bridge`
- `rusqlite`
- `serde`
- `serde_json`
- `tokio`
- `walkdir`
- `notify`
- `blake3`
- `lofty`
- `symphonia`
- `axum`
- `reqwest`
- `rustls`
- `mdns-sd`
- `anyhow`
- `thiserror`

If a crate is not yet needed, do not add it early just because it sounds nice.

---

## 3. Media and playback backend

Playback is native, not Rust.

### Mobile and Apple platforms
Use these Flutter packages:
- `just_audio`
- `audio_service`

Platform mapping:
- **Android** → ExoPlayer through `just_audio`
- **iOS** → AVPlayer through `just_audio`
- **macOS** → AVPlayer through `just_audio`

Why:
- background playback
- lock-screen controls
- Bluetooth controls
- interruption handling
- native media-session integration without rewriting OS playback behavior in Rust

Implementation status (2026-08-03): the `audio_service` integration is live on
Android — media session, lock-screen controls, and a branded media notification
(accent-colored icon, cover art, play/pause, ±30s seek, chapter buttons). The
same `AudioServiceBackend` path serves iOS/macOS; release builds set
`shrink=false` (Flutter's Gradle plugin enables R8 resource shrinking by
default, which strips runtime-referenced notification icons from the APK).

### Desktop platforms
Use:
- `media_kit`

Platform mapping:
- **Windows** → `media_kit` backed by libmpv/FFmpeg
- **Linux** → `media_kit` backed by libmpv/FFmpeg

Why:
- robust desktop audio playback
- wide format coverage
- proper desktop integration
- practical support for MP3, M4B, Opus, and other FFmpeg-decodable formats

### Playback ownership rule
Rust owns:
- playback state logic
- resume policy
- book progress
- chapter progress
- per-book playback preferences
- bookmark-linked playback state

Flutter/native playback owns:
- raw audio decode
- audio output
- platform media controls
- background playback plumbing

Do not move raw playback decode into Rust for version 1.

---

## 4. Supported audio and file handling

Expected formats:
- MP3
- M4B
- M4A
- MP4 audio
- Opus
- other standard audio formats where practical

Format handling principle:
- Support locally when the platform already does it well.
- Add conversion or import fallback when a platform cannot reliably play a format.
- If Opus import is unreliable on a platform, budget a transcode-on-import fallback instead of inventing a fragile player-side hack.

Rust should own:
- tag parsing
- chapter parsing
- file discovery
- content fingerprinting
- conversion orchestration
- chapter-source normalization

Expected chapter and sidecar sources:
- embedded chapters
- `cue`
- `openbook.json`
- `libby.txt`
- subtitle sidecars such as `.srt` where relevant to the import pipeline

---

## 5. Sync and transfer model

The sync system should use a LocalSend-style protocol shape over the local network.

It should support:
- lightweight metadata sync
- local-network audiobook transfer
- device discovery on the same Wi-Fi network
- direct device-to-device communication

Transport rules:
- discovery over the local network
- direct transfer between devices
- no developer-hosted relay server
- no developer-owned cloud storage for audiobook files

This transport is for:
- personal device continuity
- moving a library to a new device
- syncing playback state across owned devices

---

## 6. Device model

The app supports a simple companion-device model.

Core idea:
- one user can move between their own devices
- the app should help transfer the current audiobook when it is not present on the second device
- the app should sync only the data the user chooses

Sync candidates:
- current book
- resume position
- bookmarks
- notes
- collections
- playback speed
- sleep timer state
- simple listening state

---

## 7. Licensing and backup rules

Use platform billing only.
- Android: Google Play Billing
- iOS: Apple In-App Purchase

No custom account server.
No user database on developer infrastructure.
No entitlement server.

The product should not depend on a developer-hosted backend for basic use.

Backup should be user-owned and user-initiated:
- local backup
- optional backup to the user’s own cloud account where the platform supports it

---

## 8. Logical modules

The codebase should be split into one-responsibility modules such as:

### Rust core modules
- playback engine
- library scanner
- metadata parser
- bookmark manager
- resume manager
- sync manager
- backup manager
- settings manager
- converter helper
- search index
- chapter resolver
- fingerprinting service

### Flutter feature modules
- player screen
- library screen
- book detail screen
- bookmarks screen
- settings screen
- device sync screen
- import screen
- backup screen

Do not create a single giant app file.

---

## 9. Data model

The high-level local database should hold:
- books
- book files
- chapters
- playback state
- bookmarks
- notes
- collections
- collection items
- settings
- device profiles
- sync history
- library scan state

Important file and state fields include:
- book identifier
- file path
- content hash or fingerprint
- title
- author
- narrator
- duration
- last position
- last played timestamp
- playback speed
- bookmark timestamp
- sync flags
- user-selected folder

---

## 10. File structure guidance

Use a structure where engine concerns and UI concerns are separated from the start.

Suggested top-level layout:
- `apps/flutter/`
- `crates/core/`
- `crates/db/`
- `crates/metadata/`
- `crates/library/`
- `crates/playback/`
- `crates/sync/`
- `crates/backup/`
- `crates/conversion/`
- `docs/`

Do not put engine logic inside Flutter widgets.

Do not put UI logic inside Rust crates.

---

## 11. Performance and battery posture

Architecture decisions should support:
- instant-feeling startup after the first scan
- incremental background updates
- cached metadata
- no continuous rescans
- quiet sync in the background
- responsive browsing while audio continues to play

Never design a solution that depends on rescanning everything every launch.

---

## 12. Version-one boundaries

Do not include:
- community chat
- community ratings
- social feed
- public reviews
- public content hosting
- server-hosted audiobook storage
- moderation-heavy social systems

Those are explicitly out of scope for version one.
