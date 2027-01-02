# WDDP — Web Distributed Discovery Protocol

[![Rust](https://img.shields.io/badge/rust-1.75%2B-orange.svg)](https://www.rust-lang.org/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Architecture: Discovery Only](https://img.shields.io/badge/architecture-discovery--only-green.svg)](#discovery-only-doctrine)

**WDDP** is a high-performance, self-hosted, multi-provider book and audiobook metadata discovery server written in Rust. It aggregates, ranks, and deduplicates listings across 13 public indexers and catalogues, exposing a clean, versioned REST + Server-Sent Events (SSE) protocol.

WDDP is the production Rust port and architectural evolution of the discovery core from RaveBSD.

---

## Table of Contents

- [Discovery-Only Doctrine](#discovery-only-doctrine)
- [Crate Architecture](#crate-architecture)
- [Supported Providers](#supported-providers)
- [Security & Network Doctrine](#security--network-doctrine)
- [Getting Started](#getting-started)
  - [Prerequisites](#prerequisites)
  - [Build and Run](#build-and-run)
  - [Running Tests](#running-tests)
- [Docker Deployment](#docker-deployment)
- [Android Integration](#android-integration)
- [API Quickstart](#api-quickstart)
  - [1. Server Capabilities](#1-server-capabilities)
  - [2. List Providers](#2-list-providers)
  - [3. Multi-Source Search](#3-multi-source-search)
  - [4. Live Search Stream (SSE)](#4-live-search-stream-sse)
  - [5. Magnet Discovery](#5-magnet-discovery)
  - [6. Saved Metadata Library](#6-saved-metadata-library)
- [Configuration](#configuration)

---

## Discovery-Only Doctrine

WDDP enforces a strict architectural boundary: **it is an index and discovery service, not a downloader**.

| Capability | WDDP Implementation |
|---|---|
| **Multi-source Search** | Aggregates 13 public ebook and audiobook indexers simultaneously. |
| **Ranking & Deduplication** | Diacritic-folded token scoring, Cyrillic filesize parsing, ISBN checksum validation. |
| **Magnet Discovery** | Extracts and returns public `magnet:` URIs (from providers that provide them). |
| **Direct File Downloads** | **Never implemented.** WDDP does not download or stream content. |
| **Torrent File Retrieval** | **Never implemented.** WDDP does not retrieve or host `.torrent` binaries. |
| **Download Clients** | **Zero integrations.** No qBittorrent, VPN managers, or download queues. |
| **Saved Library** | Saved metadata collection (bookmarks, reading status, notes) replacing disk shelves. |

---

## Crate Architecture

The workspace is organized into modular, purpose-specific crates:

```
wddp/
├── Cargo.toml                  # Workspace definition
├── WDDP_SPEC.md                # Formal protocol and architectural specification
├── PROVIDER_CHECKLIST.md       # Provider access policy, legality, and anti-evasion audit
├── openapi.yaml                # OpenAPI 3.1 contract specification
│
├── crates/
│   ├── wddp-protocol/          # Request/response DTOs, SSE event schemas, error types
│   ├── wddp-core/              # Search orchestrator, ranking, token scoring, deduplication
│   ├── wddp-network/           # NetGuard SSRF-safe HTTP client, traffic controller, SLUM tracker
│   ├── wddp-storage/           # SQLite (WAL mode) database, migrations, bookmarks, settings
│   ├── wddp-auth/              # Scrypt -> Argon2id password migration, HMAC sessions, API keys
│   ├── wddp-providers/         # 13 provider adapters (AudiobookBay, LibGen, Gutendex, etc.)
│   └── wddp-api/               # Axum REST routes, SSE handlers, CORS, authentication middleware
│
├── apps/
│   ├── server/                 # Standalone daemon with background SLUM poller (`wddp-server`)
│   └── android/
│       ├── jni/                # JNI bindings (`libwddp_android.so`)
│       └── app/                # Android foreground service, companion client, and UI
│
└── deploy/
    ├── Dockerfile              # Distroless / minimal Debian multi-stage non-root container
    └── docker-compose.yml      # Ready-to-run container orchestration
```

---

## Supported Providers

WDDP features 13 built-in provider adapters:

| Provider | Type | Protocol | Auth Required |
|---|---|---|---|
| **AudiobookBay** | Audiobook | HTML scraper + InfoHash magnet constructor | No |
| **LibriVox** | Audiobook | Official JSON API | No |
| **AudiobooksBee** | Audiobook | HTML scraper + WordPress post parser | No |
| **Project Gutenberg** | Ebook | Gutendex REST API | No |
| **Internet Archive** | Ebook + Audiobook | Advanced Search JSON API | No |
| **OpenStax** | Ebook / Textbook | Public JSON Catalogue API | No |
| **LibreTexts** | Ebook / OER | LibreCommons Search API | No |
| **LibGen** | Ebook | Multi-mirror HTML table parser | No |
| **Memory of the World** | Ebook | Public JSON catalogue API | No |
| **RoyalLib** | Ebook | Cyrillic search parser + CP1251 unit decoding | No |
| **Anna's Archive** | Ebook | Query parser with bot-challenge detection | No |
| **Z-Library** | Ebook | Optional configurable adapter | Configurable |
| **Mobilism** | Ebook + Audiobook | Optional forum scraper adapter | Configurable |

---

## Security & Network Doctrine

WDDP includes enterprise-grade network security and provider protection mechanisms:

1. **NetGuard SSRF Prevention**:
   - `SafeHttpClient` validates all outbound URLs against IPv4 and IPv6 private, loopback, link-local, and multicast ranges before establishing connections.
   - Redirects are intercepted and re-validated at every hop to prevent DNS rebinding attacks.
2. **Provider Traffic Controller**:
   - Strict per-host request spacing (`host_gap_ms`, minimum 1000–5000ms).
   - Global and per-provider concurrency gating to prevent outbound rate bursts.
3. **Circuit Breakers & Anti-Evasion**:
   - HTTP 429 responses trigger automatic cooldown respecting `Retry-After`.
   - Bot challenges (Cloudflare, CAPTCHAs) trigger immediate provider suspension with diagnostic events; **WDDP never bypasses or evades anti-bot measures**.
4. **SLUM Mirror Health**:
   - Scrapes `open-slum.org` to rank active LibGen mirrors by latency and availability.

---

## Getting Started

### Prerequisites

- [Rust](https://rustup.rs/) 1.75 or higher
- `libsqlite3` (or built-in bundled via `rusqlite`)
- `pkg-config` and OpenSSL headers (`libssl-dev` on Debian/Ubuntu)

### Build and Run

```bash
# Clone and enter the workspace
cd wddp

# Build standalone release binary
cargo build --release --bin wddp-server

# Run the server (default port: 8765, storage: ./wddp_data)
./target/release/wddp-server --port 8765 --data-dir ./wddp_data
```

### Running Tests

Run the full automated test suite across all crates:

```bash
cargo test --workspace
```

---

## Docker Deployment

Build and run using the lightweight multi-stage Docker setup:

```bash
cd wddp/deploy

# Launch using Docker Compose
docker compose up -d

# Check server logs
docker compose logs -f
```

The container runs as an unprivileged non-root user (`wddp:wddp`) with health checks on `/v1/capabilities`.

---

## Android Integration

WDDP can run as an embedded local daemon on Android:

- **JNI Native Library** (`libwddp_android.so`):
  - Builds via `cargo-ndk` targeting `arm64-v8a`, `armeabi-v7a`, and `x86_64`.
  - Tokio runtime clamped to 2 worker threads.
  - Binds strictly to `127.0.0.1:8765` for sandboxed inter-process communication.
- **Companion Service** (`org.wddp.server.WddpService`):
  - Android 14 compliant Foreground Service (`foregroundServiceType="dataSync"`).
  - Handles lifecycle notifications and device sleep policies.

---

## API Quickstart

### 1. Server Capabilities

```bash
curl -s http://127.0.0.1:8765/v1/capabilities | jq
```

```json
{
  "protocol": "WDDP/1.0",
  "version": "0.1.0",
  "capabilities": [
    "search:ebook",
    "search:audiobook",
    "search:live_sse",
    "metadata:ranking",
    "metadata:deduplication",
    "magnet:discovery",
    "library:saved_metadata"
  ]
}
```

### 2. List Providers

```bash
curl -s http://127.0.0.1:8765/v1/providers | jq
```

### 3. Multi-Source Search

Execute a search across all active providers:

```bash
curl -s -X POST http://127.0.0.1:8765/v1/search \
  -H "Content-Type: application/json" \
  -d '{
    "protocol": "WDDP/1.0",
    "query": {
      "text": "The Count of Monte Cristo",
      "media_type": "ebook"
    },
    "options": {
      "max_results": 20
    }
  }' | jq
```

### 4. Live Search Stream (SSE)

For progressive, real-time results as each provider finishes:

```bash
curl -N -H "Accept: text/event-stream" \
  http://127.0.0.1:8765/v1/search/<SEARCH_ID>/events
```

### 5. Magnet Discovery

Retrieve a public magnet URI (if available from the provider):

```bash
curl -s http://127.0.0.1:8765/v1/results/<RESULT_ID>/magnet | jq
```

```json
{
  "result_id": "abb_98765",
  "magnet_uri": "magnet:?xt=urn:btih:3fa85f64...",
  "trackers": [
    "udp://tracker.openbittorrent.com:80"
  ]
}
```

### 6. Saved Metadata Library

Save books to your personal metadata shelf:

```bash
# Save a book
curl -s -X POST http://127.0.0.1:8765/v1/library \
  -H "Content-Type: application/json" \
  -d '{
    "result_id": "abb_98765",
    "title": "The Count of Monte Cristo",
    "author": "Alexandre Dumas",
    "status": "reading",
    "rating": 5,
    "notes": "Chapter 12 reached"
  }' | jq

# List saved items
curl -s http://127.0.0.1:8765/v1/library | jq
```

---

## Configuration

The server accepts configuration via command-line arguments and environment variables:

| Parameter | Environment Variable | Default | Description |
|---|---|---|---|
| `--port` | `PORT` | `8765` | TCP listening port |
| `--data-dir` | `DATA_DIR` | `./wddp_data` | Directory for SQLite DB and cached covers |

---

## License

This project is licensed under the [MIT License](LICENSE).
