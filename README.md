# Shrovia (`shrovia-audiobook`)

> Named from Sanskrit listening roots *śrota* (ear) & *śravaṇa* (hearing/listening).

A **local-first and server-first** audiobook ecosystem: listen directly from on-device folders (`M4B`, `MP3`, `M4A`, `Opus`) or stream/sync from your self-hosted **Kestrel** server over Tailscale or LAN, all powered by one shared Rust engine (`crates/`).

## Repository Layout

```text
shrovia-audiobook/
├── Cargo.toml                  # Shared Rust workspace
├── apps/
│   ├── android/                # Shrovia Android client (Kotlin + Jetpack Compose + Media3, com.SHROVIA.player)
│   └── desktop/                # Future Tauri desktop client (SvelteKit + Rust backend)
├── crates/
│   ├── core/                   # LibraryStore, resume math, discovery ranking
│   ├── db/                     # SQLite WAL persistence (books, chapters, bookmarks, downloads)
│   ├── fingerprinting/         # BLAKE3 file identity
│   ├── jni/                    # Android JNI bridge -> libaudiobool_jni.so
│   ├── library/                # Incremental folder scanner & file watcher
│   └── metadata/               # Embedded tag, chapter, cover & duration parsers
├── server/
│   └── kestrel/                # Kestrel streaming server web portal (/app) & systemd/env deployment configs
├── scripts/
│   ├── build_android_jni.sh    # Cross-compile & strip Android Rust JNI .so libraries
│   ├── release_android.sh      # Test, assemble arm64 APK, copy release-beta.apk, deploy to Kestrel
│   └── clean_caches.sh         # Clean target/, Android Gradle/build, and desktop target caches
└── docs/
    ├── architecture/           # Architecture specs, coding standards, benchmarks
    ├── decisions/              # Architecture Decision Records (ADRs)
    ├── design/                 # Design tokens, specs, SVG logo
    ├── plans/                  # Release & feature implementation plans
    └── reports/                # Audits, performance reports, issue logs
```

## Core Capabilities

- **Dual-Mode Playback**: Local-first folder library with BLAKE3 deduplication + first-class Kestrel HTTP `206` byte-range streaming (`Tailscale` / LAN) and multi-track chapter sync.
- **Resilient Streaming**: `30s–120s` Media3 buffer, `ConnectivityManager` loss/return recovery, `15s` silent-stall watchdog, `4s` reconnect rewind / `15s` pause smart rewind.
- **Offline Downloads**: Foreground `WorkManager` downloader (`BookDownloadWorker`) resilient across process kill + Settings **Offline Storage** manager + 1-tap `FileProvider` in-app APK updater.

## Build & Release Commands

```sh
# 1. Rust workspace tests
cargo test --workspace

# 2. Rebuild & strip Android JNI shared libraries (arm64-v8a + x86_64)
./scripts/build_android_jni.sh

# 3. Android unit tests & release APK (v0.1.0, com.SHROVIA.player)
cd apps/android && ./gradlew testDebugUnitTest assembleRelease

# 4. Deploy release APK to kestrel-server
./scripts/release_android.sh

# 5. Reclaim disk space from build intermediates
./scripts/clean_caches.sh
```
