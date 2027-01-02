# PRODUCT.md — Shrovia & Kestrel

## Product Summary
**Shrovia** (`com.SHROVIA.player`) is a calm, ad-free, local-first audiobook ecosystem pairing a native **Android** player (Kotlin, Jetpack Compose, Media3) with a shared **Rust** core engine (`crates/`) and an optional lightweight **Kestrel** streaming server (`server/kestrel-audio`).

*Named from Sanskrit listening roots śrota (ear) & śravaṇa (hearing / listening).*

## Target Users
- Audiobook listeners who own their own `M4B`, `M4A`, `MP3`, or `Opus` files and want a polished modern player without subscriptions, accounts, or lock-in.
- Self-hosters running a homelab, NAS, Raspberry Pi, or Docker host over LAN or Tailscale who want fast streaming and offline sync in ~15 MB RAM.

## Core Principles
1. **Privacy by default:** No accounts, no telemetry, no analytics, no ads.
2. **Local-first & resilient:** Works 100% offline from device folders; streaming handles unreliable networks with adaptive buffering, silent-stall watchdog, and smart rewind.
3. **Minimal footprint:** Single stripped Rust server binary (~15 MB RSS idle) and zero-bloat repo layout.
4. **Secure public defaults:** Blank server endpoints in public Android builds; Kestrel enforces deny-by-default auth (`KESTREL_API_TOKEN` or explicit `KESTREL_ALLOW_UNAUTHENTICATED=true`) when bound beyond loopback.

## Platforms & Surfaces
- **Android app** (`apps/android`, primary): Onboarding, Home, Library (series-first, offline/favorites/sort), Player (chapters, bookmarks, sleep timer, fluid backdrop), History, Audio (EQ, enhancements, skip silence, offload), Themes (8+ curated palettes), Settings, M4B Repair, Backup/Restore, Widget.
- **Kestrel server** (`server/kestrel-audio`): HTTP `206` byte-range streaming, multi-track chapter sync, direct WDDP discovery (AudiobookBay, AudiobooksBee, LibriVox, Internet Archive + manual Mobilism browser handoff), offline WorkManager downloads, and in-app APK update feed (`/app-version.json`). Distributed as both a **Docker image** (`ghcr.io/manu2407/kestrel-audio:latest`) and a **portable Linux x86_64 CLI/systemd bundle**.
- **Landing website** (`site/index.html` → GitHub Pages): `https://manu2407.github.io/audiobool-player/`.
- **Companion clients** (`apps/ios`, `apps/desktop`): early skeletons / future surfaces.

## Non-Goals
- Cloud-hosted multi-tenant SaaS or user account systems.
- Bypassing anti-bot/CAPTCHA gates on third-party websites.
- Replacing user-owned storage or requiring a server for local playback.
