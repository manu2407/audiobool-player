# Kestrel Operations & Architecture Guide

## 1. One Process, One Bundle

Everything ships together: the Rust server, the embedded WDDP discovery
crates, the native download engine, and the editable web UI. There is no
Python sidecar, Node build step, Nginx, or external database.

- **Server**: a single `kestrel-audio` binary (Axum + Tokio + SQLite WAL).
- **Database**: `KESTREL_DATA_DIR/kestrel.db` holds books, tracks, chapters,
  wishlist entries, and download jobs.
- **Web UI**: `web/` is served from disk at `/`. Edit any of its three files
  and refresh; no rebuild is needed.
- **Source tree**: the build links WDDP crates from `../wddp`, so the Docker
  build context is the repository root and `install.sh` expects that folder.

## 2. Streaming Philosophy

Kestrel never transcodes. `.m4b`, `.m4a`, `.mp3`, and `.opus` bytes are served
directly from disk with HTTP `206 Partial Content`, so seeking is an O(1) file
seek and CPU/RAM stay flat. Playback positions live in the browser only.

A library folder is one audiobook. Every supported audio file in it is an
ordered track (`book_files`). The browser calls
`GET /api/v1/books/{id}/tracks` once, then streams
`GET /api/v1/books/{id}/stream?track=N` for the current track. Track boundaries
advance automatically, and resume positions are translated to a global book
offset.

## 3. Discovery and Source Resolution

- **LibexDB** is the catalog. `GET /api/v1/discover/*` searches it and powers
  the Discover and Wishlist tabs.
- **WDDP** is embedded. The Discover **Find Source** button calls
  `GET /api/v1/sources/search`, which searches AudiobookBay (by default),
  LibriVox, or AudiobooksBee through the same orchestrator used by WDDP.
- Listing searches never fetch detail pages. Magnet resolution happens only
  when a user clicks **Download**, via `POST /api/v1/sources/resolve`.
  Resolution currently accepts AudiobookBay hosts only.
- For LibriVox results, the provider exposes a direct zip URL in
  `links.direct_url`, which the download engine can consume directly.

## 4. Native Download Engine

Two engines share one job queue and one SQLite table:

1. **librqbit** for magnets/torrents. It resolves metadata in a `resolving`
   state, writes to the job's staging directory, and reports bytes/speed/ETA.
   The session is created lazily on the first torrent and stopped after
   `KESTREL_DOWNLOAD_IDLE_STOP_SECS` of inactivity.
2. **Segmented HTTP** for direct URLs. A one-byte range probe determines the
   total size and whether ranges are honored; large files are downloaded with
   `KESTREL_DOWNLOAD_CONNECTIONS` parallel ranged requests, small ones in a
   single stream. Redirects are followed manually so every hop passes the
   public-URL SSRF guard.

Job statuses: `queued`, `resolving`, `downloading`, `paused`, `importing`,
`imported`, `failed`, `cancelled`. `GET /api/v1/downloads` drives the Downloads
tab, which polls every 2.5 seconds.

### Import

When bytes finish, the job moves to `importing`:

- Zip archives are extracted with traversal and expansion limits.
- All supported audio files are collected, naturally sorted, and moved into
  `KESTREL_LIBRARY_DIR/Author - Title/` (extra folders are created for
  multi-track books).
- The folder is scanned into a book with its ordered tracks and embedded cover.
- A LibexDB cover is downloaded when one is attached to the source job.
- If the job carries an ASIN, the book is enriched from LibexDB with title,
  author, narrator, description, cover, and chapters.
- The staging directory is removed and the job becomes `imported`.

Interrupted jobs are recovered at startup: in-flight jobs are requeued (the
torrent engine verifies existing pieces), interrupted imports are marked failed
and can be retried.

## 5. Configuration

Copy the matching block from `profiles.env.example` into `/etc/kestrel.env`.

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `KESTREL_MAX_DOWNLOADS` | `1` | Concurrent jobs (1–4) |
| `KESTREL_DOWNLOAD_CONNECTIONS` | `4` | HTTP segments (1–16) |
| `KESTREL_DOWNLOAD_PEERS` | `50` | Torrent peer limit (10–200) |
| `KESTREL_DOWNLOAD_IDLE_STOP_SECS` | `600` | Idle torrent session teardown |
| `KESTREL_MAX_DOWNLOAD_BYTES` | `21474836480` | Per-download cap (20 GiB) |
| `KESTREL_INCOMING_DIR` | `./data/incoming` | Download staging |
| `KESTREL_TORRENT_STATE_DIR` | `./data/torrents` | fastresume state |

The library directory must be writable by the service/Docker user because
imports create book folders there.

## 6. Hardware Profiles

| Tier | Workers | Chunk | SQLite cache | Downloads | Connections | Expected RSS |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Low-end / SBC | 1 | 32 KB | 2 MB | 1 | 2 | 10–20 MB idle, 25–35 MB active |
| Balanced (default) | 2 | 64 KB | 4 MB | 1 | 4 | 14–30 MB idle, 35–50 MB active |
| High-end PC | 4 | 256 KB | 16 MB | 2 | 8 | 35–75 MB idle, 60–90 MB active |

The idle reaper and the configurable peer limit keep an active session under
the 100 MB budget. Both `kestrel.service` and `docker-compose.yml` enforce a
100 MB memory ceiling.

## 7. API Surface

### Library
- `GET /api/v1/books`, `GET /api/v1/books/{id}`
- `GET /api/v1/books/{id}/tracks`
- `GET /api/v1/books/{id}/chapters`
- `GET /api/v1/books/{id}/cover`
- `GET|HEAD /api/v1/books/{id}/stream?track=N`
- `POST /api/v1/books/rescan`, `POST /api/v1/books/upload`
- `PATCH|DELETE /api/v1/books/{id}`
- `POST /api/v1/books/{id}/match-libex`

### Discovery
- `GET /api/v1/discover/search`, `/new-releases`, `/book/{asin}`, `/series/{asin}`
- `GET /api/v1/sources/search`
- `POST /api/v1/sources/resolve`
- `POST /api/v1/acquire`

### Downloads
- `GET /api/v1/downloads`, `GET|DELETE /api/v1/downloads/{id}`
- `POST /api/v1/downloads/{id}/pause|resume|retry`

### Wishlist / Server
- `GET|POST /api/v1/wishlist`, `PATCH|DELETE /api/v1/wishlist/{asin}`
- `GET /api/v1/health`

## 8. Smoke Test

`tests/smoke.sh` is a self-contained integration check. It picks a free port,
starts the release binary (or `KESTREL_BIN`), indexes a two-track fixture
library, and verifies health, multi-track streaming, 206 ranges, discovery
input validation, download-job validation, and the wishlist lifecycle. Set
`KESTREL_SMOKE_NETWORK=1` to also run a live WDDP search. The server and all
temporary files are removed on exit. Run it with:

```bash
./tests/smoke.sh
```

## 9. Networking & Auth

- **LAN + Tailscale (default)**: `KESTREL_BIND=0.0.0.0 KESTREL_PORT=8484`
- **Tailscale-only**: `KESTREL_BIND=$(tailscale ip -4)`
- **Private HTTPS**: `tailscale serve --bg 8484`
- Set `KESTREL_API_TOKEN` for a Bearer token. Native `<audio>` elements use
  `?token=...` because they cannot send custom headers.
- All external download URLs are checked against private/loopback/Link-Local
  addresses before each request and each redirect.
