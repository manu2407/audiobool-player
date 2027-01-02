<div align="center">

<img src="server/kestrel/web/assets/shrovia-logo.png" alt="Shrovia logo" width="112" />

# Shrovia

### Your audiobooks. Your device. Your server.

**A calm, ad-free audiobook player and self-hosted streaming server — built for listeners who own their library.**

[![Latest Release](https://img.shields.io/github/v/release/manu2407/audiobool-player?label=Download%20APK&color=3e7bfa&style=for-the-badge)](https://github.com/manu2407/audiobool-player/releases/latest)
[![Docker Image](https://img.shields.io/badge/Docker-ghcr.io%2Fkestrel--audio-2496ED?style=for-the-badge&logo=docker&logoColor=white)](https://ghcr.io/manu2407/kestrel-audio)

[![Shrovia CI](https://img.shields.io/github/actions/workflow/status/manu2407/audiobool-player/ci.yml?branch=main&label=CI)](https://github.com/manu2407/audiobool-player/actions/workflows/ci.yml)
[![Kestrel Server](https://img.shields.io/github/actions/workflow/status/manu2407/audiobool-player/kestrel-server.yml?branch=main&label=Kestrel%20Server)](https://github.com/manu2407/audiobool-player/actions/workflows/kestrel-server.yml)
[![No Telemetry](https://img.shields.io/badge/privacy-no%20accounts%20%C2%B7%20no%20telemetry-22c55e)](#why-shrovia)

*Named from the Sanskrit listening roots **śrota** (ear) & **śravaṇa** (hearing / listening).*

</div>

---

## See Shrovia in Action

<div align="center">

| Home | Library | Series Detail |
| :---: | :---: | :---: |
| <img src="assets/screenshots/home.png" alt="Shrovia Home screen" width="230" /> | <img src="assets/screenshots/library.png" alt="Shrovia library screen showing 200 books" width="230" /> | <img src="assets/screenshots/series.png" alt="Shrovia series detail screen" width="230" /> |
| *Up Next, recent series &amp; stats.* | *200 books synced · series-first.* | *Full series queue &amp; one-tap play.* |

| 8+ Handcrafted Themes | Tuned for Narration | Zero-Clutter Settings |
| :---: | :---: | :---: |
| <img src="assets/screenshots/themes.png" alt="Shrovia theme gallery" width="230" /> | <img src="assets/screenshots/audio.png" alt="Shrovia audio settings screen" width="230" /> | <img src="assets/screenshots/settings.png" alt="Shrovia settings hub" width="230" /> |
| *Moonlit, Obsidian, Parchment &amp; more.* | *EQ, loudness, skip silence &amp; offload.* | *No accounts. No trackers. All yours.* |

### Kestrel Self-Hosted Web Console

<img src="assets/screenshots/kestrel-web.png" alt="Kestrel Web UI showing discovery, moods, and 200 library books" width="100%" />

*Built-in web console running in ~15 MB RAM — discovery, library browsing, rankings &amp; downloads.*

</div>

---

## Why Shrovia?

Most audiobook apps make you choose between clunky file players and locked-down subscriptions. **Shrovia gives you a polished modern player that respects your files and your privacy.**

- **Own every byte.** No cloud lock-in, no account sign-up, no analytics, no ads.
- **Built for real listening.** Smart rewind after pauses, reconnect rewind after signal drops, silent-stall recovery, sleep timer, and hardware audio offload for long battery life.
- **Tuned for voices, not just music.** Per-book playback speed, EQ presets, loudness/bass enhancements, and skip silence.
- **Beautiful out of the box.** Crisp serif typography, frosted glass navigation, and curated dark, OLED, warm parchment, and playful themes.
- **One server, tiny footprint.** Optional **Kestrel** streaming backend runs in ~15 MB RAM as a single Linux binary or Docker container.
- **Backed up on your terms.** Export and restore your positions, bookmarks, and settings anytime as a single local file.

---

## Measured Benchmarks (`v0.6.5`, 200 Books / 146.8 GB)

| Metric | Measured Result |
| :--- | ---: |
| **Android release APK** (`arm64-v8a`, R8 + Rust + M4B repair) | **7.03 MB** |
| **Kestrel live RSS RAM** (1 worker, 200 books loaded) | **12.6 MB** *(13.2 MB under 20× load)* |
| **Catalog API (`GET /api/v1/books`, 200 books)** | **2.44 ms** p50 *(3.60 ms p95)* |
| **HTTP `206` byte-range seek** (`64 KB`) | **0.84 ms** p50 |
| **Sustained streaming throughput** (`20 MB` range) | **188.8 MB/s** |
| **20 parallel catalog requests** | **51.9 ms** wall · **0 errors** |

## Shrovia vs. Popular Audiobook Players

| Feature | **Shrovia + Kestrel** | **Audiobookshelf** | **Smart AudioBook** | **Voice (FOSS)** | **Listen** |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **Price** | **Free / OSS** | Free / OSS | Trial + 1× unlock | Free (GPLv3) | Paid (~$2) |
| **Android APK size** | **7.03 MB** | ~27–29 MB | ~5–6 MB | ~7.2 MB | ~6 MB |
| **Server RAM (idle / typical)** | **12.6–19.3 MB** | ~48–65 MB / 150–300 MB | — | — | — |
| **Local-first playback** | ✅ | Server-first | ✅ | ✅ | ✅ |
| **Self-hosted streaming** | ✅ | ✅ | ❌ | ❌ | ❌ |
| **Built-in M4B repair** | **✅** | Server ffmpeg | ❌ | ❌ | ❌ |
| **EQ / Loudness / Offload** | **✅** | Basic | ✅ *(no offload)* | Speed only | ✅ |
| **Direct discovery (no sidecar)** | **✅** | ❌ | ❌ | ❌ | ❌ |
| **Multi-user / podcasts** | Single-owner | **✅** | ❌ | ❌ | ❌ |
| **Chromecast / Android Auto** | Planned | **✅** | **✅** | Limited | **✅** |

*Shrovia & Kestrel numbers measured live on 2027-01-02 (`bb4b64e`). Competitor figures from public store listings & published container footprints.*

## Local Mode vs. Kestrel Server

Use Shrovia completely standalone — or pair it with **Kestrel** when you want streaming, offline downloads, and discovery.

| Feature | Local Folders | Kestrel Server (Self-Hosted) |
| :--- | :---: | :---: |
| **Account or cloud required** | No | No |
| **Formats** (`M4B`, `MP3`, `M4A`, `Opus`) | ✅ | ✅ |
| **Embedded chapters, covers & speed** | ✅ | ✅ |
| **Bookmarks, favorites & sleep timer** | ✅ | ✅ |
| **Works 100% offline** | ✅ | ✅ *(with offline downloads)* |
| **Instant HTTP 206 streaming (LAN / Tailscale)** | — | ✅ |
| **Multi-source discovery (no RaveBSD needed)** | — | ✅ |
| **In-app APK update checker** | — | ✅ |
| **Authentication (Bearer token)** | N/A | ✅ *(deny-by-default)* |

---

## Get Started in 2 Minutes

### 1. Install the Android App
Download **`Shrovia-v*.apk`** from [**GitHub Releases**](https://github.com/manu2407/audiobool-player/releases/latest).

- Open Shrovia and pick **Local Phone Folders**, **Stream from Kestrel**, or **Both (Hybrid)**.
- Want to stay purely local? Point it at your audiobooks folder and press play.

### 2. *(Optional)* Launch Your Kestrel Server

<details open>
<summary><b>Option A — Docker (Fastest)</b></summary>

```sh
docker run -d --name kestrel-audio --restart unless-stopped \
  -p 8484:8484 \
  -e KESTREL_API_TOKEN=replace-with-a-long-random-secret \
  -v /path/to/audiobooks:/audiobooks \
  -v kestrel_data:/data \
  ghcr.io/manu2407/kestrel-audio:latest
```

> On a private trusted LAN or Tailscale tailnet, you can explicitly pass `-e KESTREL_ALLOW_UNAUTHENTICATED=true` instead of a token — otherwise Kestrel refuses to bind beyond `127.0.0.1` without authentication.

</details>

<details>
<summary><b>Option B — Prebuilt Linux Binary / systemd Daemon (Lowest RAM)</b></summary>

1. Download **`kestrel-audio-linux-x86_64.tar.gz`** (+ `.sha256`) from [**GitHub Releases**](https://github.com/manu2407/audiobool-player/releases/latest).
2. Extract and run directly:
   ```sh
   tar -xzf kestrel-audio-linux-x86_64.tar.gz
   cd kestrel-audio-linux-x86_64
   KESTREL_API_TOKEN=replace-with-a-long-random-secret ./kestrel-audio
   ```
3. Or install `kestrel.service` + `profiles.env.example` as a hardened systemd daemon. See [`server/README.md`](server/README.md) for tuning profiles.

</details>

Then open **Settings → Kestrel Server** in Shrovia, enter `http://<your-server-ip>:8484` (and your token if set), and tap **Test & Sync**.

---

## FAQ

<details>
<summary><b>Do I need a server to use Shrovia?</b></summary>

No. Shrovia works 100% locally with audio files already on your phone. Kestrel is completely optional for streaming, discovery, and cross-network access.
</details>

<details>
<summary><b>Does Shrovia collect any data or require a login?</b></summary>

Never. There are no accounts, no analytics, no crash trackers, and no third-party ads. Your library, positions, and bookmarks stay on your device (and your own server if you run Kestrel).
</details>

<details>
<summary><b>What audiobook formats are supported?</b></summary>

`M4B`, `M4A`, `MP3`, and `Opus` — including embedded chapters, cover art, and multi-track audiobooks.
</details>

<details>
<summary><b>Do I still need RaveBSD for Kestrel discovery?</b></summary>

No. RaveBSD has been removed. Kestrel queries **AudiobookBay**, **AudiobooksBee**, **LibriVox**, and **Internet Archive** directly, and provides a one-click browser handoff link for Mobilism.
</details>

<details>
<summary><b>Why does Kestrel refuse to start without <code>KESTREL_API_TOKEN</code>?</b></summary>

By design (deny-by-default security). Whenever Kestrel is bound beyond `127.0.0.1`, it requires either `KESTREL_API_TOKEN` or an explicit `KESTREL_ALLOW_UNAUTHENTICATED=true` opt-in for isolated trusted networks.
</details>

<details>
<summary><b>Can I build Shrovia from source?</b></summary>

Yes:
```sh
# Rust engine checks & tests
cargo fmt --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace

# Rebuild Android JNI libraries (arm64-v8a + x86_64)
./scripts/build_android_jni.sh

# Android lint, unit tests & release APK
cd apps/android && ./gradlew :app:lintDebug testDebugUnitTest assembleRelease

# Kestrel server (local CLI build, no sudo)
cd server/kestrel-audio && ./install.sh --local
```
</details>

---

<div align="center">

<sub>Built with Kotlin, Jetpack Compose, Media3, and Rust · Shrovia (`com.SHROVIA.player`) & Kestrel Audio Server</sub>

</div>
