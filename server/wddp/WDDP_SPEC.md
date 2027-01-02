# WDDP: Web Distributed Discovery Protocol
## Architectural Specification, Protocol Definition & Rust Port Plan
**Version:** 1.0.0-draft  
**Reference Baseline:** RaveBSD (Node.js Reference Implementation)  
**Target Runtimes:** Standalone Linux/Docker (x86_64/arm64) & Embedded Android Service (JNI)

---

## 1. Executive Summary & Core Identity

**WDDP** (Web Distributed Discovery Protocol) is a lightweight, self-hosted, multi-provider book and audiobook discovery server written in Rust. It exposes a versioned REST + Server-Sent Events (SSE) API to client applications, aggregates metadata from diverse public repositories and indexers, normalizes and ranks results, and optionally resolves public magnet URIs.

### The Fundamental Distinction: Discovery Only
WDDP enforces a strict architectural boundary regarding content handling:
- **Permitted:**
  - Querying provider catalogs and search pages.
  - Extracting and normalizing publication metadata (title, author, narrator, year, format, size, language, ISBN).
  - Returning the provider's canonical public listing page URL.
  - Extracting and returning public `magnet:` URIs when provided by peer-to-peer indexers (e.g., AudiobookBay).
  - Caching and safely proxying book cover images via SSRF-hardened gateways.
- **Strictly Prohibited & Omitted:**
  - Direct file-host download links (e.g., rapidgator, uploadgig, filefactory, zippyshare).
  - Fetching, storing, or serving `.torrent` or ebook/audiobook binary files.
  - Built-in BitTorrent or HTTP download engines (no libtorrent, no qBittorrent, no Ghost Downloader).
  - Download queues, filesystem shelf managers, unzipping, or disk quotas.
  - Automated CAPTCHA solving, IP hopping to circumvent blocks, or fraudulent browser impersonation.

The consuming client (e.g., a native mobile reader, desktop app, or web dashboard) is solely responsible for how it utilizes returned public links or magnet URIs.

---

## 2. Capability Preservation Matrix

WDDP ports the search intelligence, ranking engine, source health monitoring, and access controls of RaveBSD while discarding all download and storage manager bloat.

| RaveBSD Capability | WDDP Decision | Rust Subsystem / Notes |
| :--- | :--- | :--- |
| Multi-source ebook search | **Keep** | `wddp-providers::ebook` |
| Multi-source audiobook search | **Keep** | `wddp-providers::audiobook` |
| Search all providers simultaneously | **Keep** | `wddp-core::orchestrator` (Tokio concurrent tasks) |
| Search individual providers | **Keep** | Direct query via provider filter in `/v1/search` |
| Advanced filters (year, format, lang) | **Keep** | `wddp-protocol::SearchFilters` |
| Result merging and ranking | **Keep** | `wddp-core::ranking` (token coverage + relevance bands) |
| Duplicate detection & interleaving | **Keep** | `wddp-core::deduplication` (canonical grouping) |
| Title-only fallback search | **Keep** | `wddp-core::query::title_fallback` |
| Mirror health & SLUM monitoring | **Keep** | `wddp-network::mirror_health` (open-slum.org parser) |
| Audiobook metadata and narrators | **Keep** | `NormalizedMetadata` (narrator, abridged, bitrate) |
| Magnet URI discovery | **Keep** | Detail-page info-hash + tracker assembly |
| Safe cover retrieval & caching | **Keep** | `wddp-network::safe_fetch` (SSRF/NetGuard filter) |
| Configurable provider availability | **Keep** | `wddp-storage::settings` |
| Provider credentials (Z-Lib, Mobilism)| **Keep** | Encrypted/write-only credential store in SQLite |
| Access modes (Private, Family, Public)| **Keep** | `wddp-auth::permissions` |
| Accounts and API keys | **Keep** | Argon2id + Scrypt legacy auth, SHA-256 API keys |
| Live search progress (SSE) | **Keep** | `wddp-api::sse` (`/v1/search/{id}/events`) |
| Source health diagnostics | **Keep** | `/v1/status` endpoint |
| Settings backup and restoration | **Keep** | JSON export/import with version schema |
| Search caching and coalescing | **Keep (Redesign)** | 10-minute in-memory LRU with pending flight deduplication |
| Link-out search providers | **Keep** | Curated catalog of direct search link templates |
| Human verification workflow | **Adapt** | Returns `challenge_required` status; client opens URL |
| Download to server | **Remove** | Omitted by design |
| Local shelf and filesystem storage | **Remove** | Replaced by `Saved Metadata Library` |
| qBittorrent / GHD integration | **Remove** | Omitted by design |
| VPN switching / Gluetun control | **Remove** | Optional outbound proxy config supported in network client |
| Direct file link resolution | **Remove** | Omitted by design |
| Torrent-file retrieval (.torrent) | **Remove** | Omitted by design |
| ZIP extraction & packing | **Remove** | Omitted by design |
| Download queues and retries | **Remove** | Omitted by design |
| Disk space & quota management | **Remove** | Omitted by design |

### The Saved Metadata Library
Instead of a physical disk shelf (`data/shelf.json`), WDDP implements a lightweight metadata library in SQLite. Users can bookmark discovered items, tag them with reading status (`want_to_read`, `reading`, `completed`, `dropped`), store custom notes, and export reading lists. At no point does the library claim that a local file exists.

---

## 3. WDDP Protocol Specification (API v1)

All communication uses standard HTTP/1.1 or HTTP/2 with JSON payloads. Live search streams utilize Server-Sent Events (`text/event-stream`).

### 3.1 Endpoint Summary

| Method | Endpoint | Description | Auth Required |
| :--- | :--- | :--- | :--- |
| `GET` | `/v1/capabilities` | Negotiate protocol, feature flags, version | None |
| `GET` | `/v1/providers` | List configured providers and live status | Public / Visitor |
| `POST` | `/v1/search` | Initiate synchronous or asynchronous search | Public / Visitor |
| `GET` | `/v1/search/{id}` | Retrieve current snapshot of search results | Public / Visitor |
| `GET` | `/v1/search/{id}/events`| Stream live search progress via SSE | Public / Visitor |
| `GET` | `/v1/results/{id}` | Fetch full metadata for a specific result | Public / Visitor |
| `GET` | `/v1/results/{id}/magnet`| Fetch resolved magnet URI (if available) | Public / Visitor |
| `GET` | `/v1/covers/{id}` | Fetch SSRF-safe cached cover image | Public / Visitor |
| `GET` | `/v1/library` | Retrieve saved metadata bookmarks | User / Admin |
| `POST` | `/v1/library` | Add or update metadata bookmark | User / Admin |
| `DELETE`| `/v1/library/{id}` | Remove saved metadata bookmark | User / Admin |
| `GET` | `/v1/status` | Server runtime, traffic, and provider health | User / Admin |
| `GET` | `/v1/settings` | Read public or administrative configuration | Depends on mode |
| `PATCH`| `/v1/settings` | Update configuration | Admin only |
| `POST` | `/v1/auth/login` | Authenticate account and receive session | None |
| `POST` | `/v1/auth/logout` | Invalidate current session | None |
| `GET` | `/v1/auth/session` | Inspect active session or visitor ID | None |

---

### 3.2 Data Schemas

#### Search Request (`POST /v1/search`)
```json
{
  "protocol": "WDDP/1.0",
  "query": {
    "text": "The Way of Kings",
    "media_type": "all",
    "title": "The Way of Kings",
    "author": "Brandon Sanderson",
    "language": ["en", "eng", "english"]
  },
  "filters": {
    "sources": ["libgen", "audiobookbay"],
    "formats": ["epub", "m4b", "mp3"],
    "year_from": 2010,
    "year_to": 2026,
    "abridged": false
  },
  "options": {
    "max_results": 50,
    "live": false,
    "resolve_magnets": true,
    "timeout_ms": 15000
  }
}
```

#### Normalized Search Result
```json
{
  "id": "wddp_res_01j7x4v8m9q2z8",
  "protocol": "WDDP/1.0",
  "metadata": {
    "title": "The Way of Kings",
    "author": "Brandon Sanderson",
    "narrator": "Michael Kramer, Kate Reading",
    "series": "The Stormlight Archive",
    "series_number": 1.0,
    "year": 2010,
    "format": "m4b",
    "filesize_bytes": 1048576000,
    "filesize_display": "1000 MB",
    "language": "English",
    "isbn": "9780765326355",
    "publisher": "Tor Books",
    "edition": "Unabridged",
    "abridged": false,
    "bitrate": "64 kbps"
  },
  "provider": {
    "id": "audiobookbay",
    "name": "AudiobookBay",
    "media_type": "audiobook"
  },
  "links": {
    "source_page": "https://audiobookbay.lu/audio-books/the-way-of-kings-brandon-sanderson/",
    "cover_url": "/v1/covers/wddp_cov_01j7x4v8m9q2z8",
    "magnet_uri": "magnet:?xt=urn:btih:4a12b...&dn=The+Way+of+Kings&tr=udp%3A%2F%2Ftracker..."
  },
  "availability": {
    "source_page": true,
    "magnet": true
  },
  "score": {
    "relevance_band": 5,
    "confidence_score": 98.5
  }
}
```

#### SSE Live Event Stream (`GET /v1/search/{id}/events`)
```text
event: provider_start
data: {"search_id":"wddp_srch_01","provider":"audiobookbay"}

event: provider_batch
data: {"search_id":"wddp_srch_01","provider":"audiobookbay","count":12,"results":[...]}

event: provider_complete
data: {"search_id":"wddp_srch_01","provider":"audiobookbay","duration_ms":1240,"status":"ok"}

event: search_complete
data: {"search_id":"wddp_srch_01","total_results":34,"completed_providers":6,"failed_providers":0}
```

---

## 4. WDDP Provider Traffic Controller

The Traffic Controller protects remote providers from aggressive querying, enforces circuit breakers, and isolates network calls through an SSRF-safe client.

### 4.1 Request Pipeline Architecture

```
[Inbound Client Request]
          │
          ▼
┌────────────────────────────────────────┐
│ 1. In-Flight Coalescing & Query Cache   │ (10-min LRU; identical searches share 1 job)
└────────────────────────────────────────┘
          │
          ▼
┌────────────────────────────────────────┐
│ 2. Provider Policy & Access Check      │ (Verify provider is enabled & credentials present)
└────────────────────────────────────────┘
          │
          ▼
┌────────────────────────────────────────┐
│ 3. Global Concurrency Gate             │ (Max 4 concurrent external requests)
└────────────────────────────────────────┘
          │
          ▼
┌────────────────────────────────────────┐
│ 4. Per-Host Leaky Bucket Limiter       │ (e.g., ABB: 1500ms; Annas: 1000ms; LibGen: 300ms)
└────────────────────────────────────────┘
          │
          ▼
┌────────────────────────────────────────┐
│ 5. SafeFetch SSRF Protection           │ (DNS pre-check, private IP filter, safe redirects)
└────────────────────────────────────────┘
          │
          ▼
┌────────────────────────────────────────┐
│ 6. Response Classifier & Breaker       │ (Track 429 Retry-After, 403 cooldowns, 5xx backoff)
└────────────────────────────────────────┘
```

### 4.2 Standard Engineering Limits
| Parameter | Default (Server/Docker) | Low-Memory (Android) |
| :--- | :--- | :--- |
| Global Concurrent Requests | 4 | 2 |
| Per-Provider Concurrency | 1 | 1 |
| Default Min Host Gap | 500 ms (or provider specific) | 1000 ms |
| Search Timeout | 20 seconds | 15 seconds |
| Provider Search Cache TTL | 10 minutes | 5 minutes |
| Max Cache Memory Footprint | 64 MB | 16 MB |
| Host Cooldown on 3 Failures | 5 minutes | 5 minutes |
| Cooldown on 403 / Challenge | 10 minutes (no retry) | 10 minutes (no retry) |

### 4.3 Response Classification Rules
- **HTTP 200**: Parse response, cache results, record latency for mirror ranking.
- **HTTP 304**: Re-use cached representation.
- **HTTP 429**: Respect `Retry-After` header. If absent, apply a minimum 60-second cooldown. Never retry immediately.
- **HTTP 403 / Challenge / Cloudflare / DDoS-Guard**: Immediately mark provider as `VerificationRequired` or `Blocked`. Stop all requests to this host. Never loop or switch mirrors to bypass bot barriers.
- **HTTP 5xx**: Increment failure counter for host; failover to secondary mirror if available.
- **Timeout / Network Error**: Note failure; after 3 consecutive failures, mark host cool for 5 minutes.

### 4.4 SSRF & Network Security (SafeFetch / NetGuard Doctrine)
To prevent malicious cover URLs or redirect exploits against local network hosts:
1. Target URLs must strictly use `http` or `https`.
2. DNS resolution is performed prior to connection:
   - Denied IPv4: `0.0.0.0/8`, `10.0.0.0/8`, `100.64.0.0/10` (CGNAT/Tailscale), `127.0.0.0/8`, `169.254.0.0/16`, `172.16.0.0/12`, `192.168.0.0/16`, `198.18.0.0/15`, `224.0.0.0/4`.
   - Denied IPv6: `::1`, `fc00::/7`, `fe80::/10`, IPv4-mapped `::ffff:0:0/96`, NAT64 `64:ff9b::/96`, 6to4 `2002::/16`, Teredo `2001::/32`.
3. Redirects are manually handled (up to 5 hops), validating the IP address at every single hop.

---

## 5. Storage, Authentication & Configuration

### 5.1 Storage Engine (SQLite)
WDDP uses a single, robust SQLite database (or in-memory for testing):
- `wddp_settings`: Key-value configuration entries with JSON payloads.
- `wddp_users`: Accounts, password hashes, roles (`admin`, `user`), and credentials.
- `wddp_api_keys`: SHA-256 hashed keys, owner ID, labels, creation dates.
- `wddp_library`: Saved metadata records, reading states, notes, timestamps.
- `wddp_cache`: Persistent cover or metadata cache index.

### 5.2 Password & Auth Migration
RaveBSD accounts used `scrypt` hashes with 16-byte hex salts and 32-byte outputs. WDDP maintains full backwards compatibility:
1. If stored hash format is legacy scrypt (`salt:hash`), verify password using scrypt parameters ($N=16384, r=8, p=1$).
2. Upon successful authentication, transparently upgrade the hash to **Argon2id** (`argon2id` crate) using recommended memory/time parameters.
3. Sessions: Cryptographically signed HMAC-SHA256 session tokens formatted as `user_id.version.expiry.hmac`.
4. API Keys: Clients submit `X-API-Key`. Stored as `SHA256(key)`. Verified in constant time to prevent timing attacks.

---

## 6. Runtime Targets & Deployment

### 6.1 Docker Runtime
- Single standalone static binary compiled with `musl` or minimal glibc.
- Runs as non-root user `wddp` (UID 10001).
- Mounts `/data` for SQLite database and cached assets.
- Read-only root filesystem.
- Exposed port: `8765`.

### 6.2 Android Embedded Runtime
- Built as native shared library (`libwddp.so`) compiled via `cargo-ndk`.
- JNI entrypoints: `Java_org_wddp_server_WddpService_startServer(dataDir, port)` and `stopServer()`.
- Runs inside an Android `ForegroundService` with notification to satisfy Android 12+ background limits.
- Default listening address: `127.0.0.1:8765` (loopback only, preventing rogue LAN access). Optional LAN toggle with user confirmation.
- Memory budget capped at 32 MB RSS. Worker threads clamped to 2.

---

## 7. Acceptance Criteria & Parity Audit

1. **Safety Boundary**: Zero routes exist for initiating, managing, or serving file downloads.
2. **Provider Compatibility**: All 13 RaveBSD providers are accounted for with explicit policy classifications.
3. **Magnet Discovery**: AudiobookBay correctly constructs valid `magnet:` URIs with BTIH and tracker lists without initiating downloads.
4. **Ranking Equivalence**: Passes pure test suites matching RaveBSD's token coverage, ISBN-10/13 validation, Cyrillic filesize conversion, and relevance bands.
5. **SSRF Guard**: SafeFetch blocks internal IPs (127.0.0.1, 10.0.0.0/8, 192.168.0.0/16, 169.254.169.254, ::1, fc00::) on all external calls.
6. **Rate Limiting**: Burst searches do not exceed per-host limits; 429/403 triggers appropriate cooldowns without retry loops.
7. **Cross-Compilation**: Crate workspace compiles cleanly with zero warnings under standard Cargo.
