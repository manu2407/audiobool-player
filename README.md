<div align="center">

# Shrovia

**A local-first & self-hosted audiobook ecosystem**  
*Named from Sanskrit listening roots śrota (ear) & śravaṇa (hearing / listening).*

[![Latest Release](https://img.shields.io/github/v/release/manu2407/audiobool-player?label=release&color=3e7bfa)](https://github.com/manu2407/audiobool-player/releases/latest)
[![Shrovia CI](https://github.com/manu2407/audiobool-player/actions/workflows/ci.yml/badge.svg)](https://github.com/manu2407/audiobool-player/actions/workflows/ci.yml)
[![Kestrel Server](https://github.com/manu2407/audiobool-player/actions/workflows/kestrel-server.yml/badge.svg)](https://github.com/manu2407/audiobool-player/actions/workflows/kestrel-server.yml)
[![Platform](https://img.shields.io/badge/platform-Android%20%7C%20Linux%20%7C%20Docker-0f1115)](#quick-start)

Listen straight from on-device folders (`M4B`, `MP3`, `M4A`, `Opus`) or stream and sync from your own **Kestrel** server over LAN or Tailscale — powered by one shared Rust engine.  
**No accounts. No telemetry. No ads.**

</div>

---

## Screenshots

| Onboarding | Library | Themes |
| :---: | :---: | :---: |
| <img src="assets/screenshots/onboarding.png" alt="Shrovia onboarding screen" width="230" /> | <img src="assets/screenshots/library.png" alt="Shrovia library screen" width="230" /> | <img src="assets/screenshots/themes.png" alt="Shrovia theme gallery" width="230" /> |

| Player | Audio | Settings |
| :---: | :---: | :---: |
| <img src="assets/screenshots/player.png" alt="Shrovia player screen" width="230" /> | <img src="assets/screenshots/audio.png" alt="Shrovia audio settings screen" width="230" /> | <img src="assets/screenshots/settings.png" alt="Shrovia settings hub" width="230" /> |

---

## Quick Start

### Android App
Download the latest APK (`Shrovia-v*.apk`) from [**GitHub Releases**](https://github.com/manu2407/audiobool-player/releases/latest), install it, and either:
- **Local mode:** pick a folder containing your audiobooks.
- **Kestrel mode:** enter your self-hosted Kestrel server URL in **Settings → Kestrel Server**.

### Kestrel Server (Docker — fastest)
```sh
docker run -d --name kestrel-audio --restart unless-stopped \
  -p 8484:8484 \
  -v /path/to/audiobooks:/audiobooks \
  -v kestrel_data:/data \
  ghcr.io/manu2407/kestrel-audio:latest
```

### Kestrel Server (Prebuilt CLI / systemd — lowest overhead)
Download `kestrel-audio-linux-x86_64.tar.gz` from the latest [**Release**](https://github.com/manu2407/audiobool-player/releases/latest) or [**Actions**](https://github.com/manu2407/audiobool-player/actions/workflows/kestrel-server.yml) run, extract it, and run `./kestrel-audio` (or install `kestrel.service` + `profiles.env.example` as a hardened systemd daemon). See [`server/README.md`](server/README.md) for tuning profiles and environment options.

> **Security:** Set `KESTREL_API_TOKEN` whenever exposing Kestrel outside a trusted LAN or Tailscale tailnet.

---

## Features

- **Dual-Mode Playback:** Local folder library with BLAKE3 identity deduplication + Kestrel HTTP `206` byte-range streaming with multi-track chapter sync.
- **Built for Unreliable Networks:** Adaptive Media3 buffering, connectivity-change recovery, silent-stall watchdog, reconnect rewind, and pause smart-rewind.
- **Offline Downloads:** Resumable foreground `WorkManager` downloads with an in-app **Offline Storage** manager and self-hosted APK update checker.
- **Audio & Themes:** Equalizer, loudness/bass enhancements, skip silence, hardware audio offload, sleep timer, and 8+ curated themes (dark, OLED, parchment, funky).
- **Direct WDDP Discovery:** Built-in Kestrel search across **AudiobookBay**, **AudiobooksBee**, **LibriVox**, and **Internet Archive** — zero external RaveBSD container required — plus manual browser handoff links for Mobilism.
- **Local Backup & Restore:** Export/import playback positions, bookmarks, and settings anytime.

---

## Repository Layout

```text
audiobool-player/
├── Cargo.toml                  # Shared Rust workspace (client crates only)
├── apps/
│   ├── android/                # Shrovia Android client (Kotlin, Compose, Media3 — com.SHROVIA.player)
│   ├── ios/                    # Shrovia iOS SwiftPM / xtool client skeleton
│   └── desktop/                # Desktop client (SvelteKit + Tauri)
├── crates/
│   ├── core/                   # LibraryStore, resume math, scan/watch/waveform, discovery
│   ├── db/                     # SQLite WAL persistence (books, chapters, bookmarks, downloads)
│   ├── fingerprinting/         # BLAKE3 file identity
│   ├── jni/                    # Android JNI bridge -> libshrovia_jni.so
│   ├── library/                # Incremental folder scanner & file watcher
│   └── metadata/               # Embedded tag, chapter, cover, waveform & duration parsers
├── server/
│   ├── kestrel-audio/          # Rust streaming server (CLI/systemd + Dockerfile + Web UI)
│   ├── wddp-protocol/          # Minimal WDDP discovery schema crate used by kestrel-audio
│   └── kestrel/                # Deployment templates & /app download portal assets
├── assets/screenshots/         # README gallery captures
└── scripts/                    # JNI build, Android release, and cache-cleanup scripts
```

---

## Build from Source

```sh
# Rust workspace checks & tests
cargo fmt --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace

# Rebuild & strip Android JNI libraries (arm64-v8a + x86_64)
./scripts/build_android_jni.sh

# Android lint, unit tests & release APK
cd apps/android && ./gradlew :app:lintDebug testDebugUnitTest assembleRelease

# Kestrel server (local CLI build, no sudo)
cd server/kestrel-audio && ./install.sh --local
```
