# Kestrel — Unified Rust Audiobook Server & Bundled Web UI

One process, one SQLite database, one port. Kestrel combines the library,
LibexDB discovery, WDDP source search, a native download engine, auto-import,
and bit-perfect streaming behind `http://<host>:8484`.

No Node.js, no Nginx, no Python sidecar, no external database.

## What Is Inside

- **Streaming engine (`src/`)**: Axum + Tokio + SQLite WAL + `lofty`, with
  RFC 9110 `206 Partial Content` for `.m4b`, `.m4a`, `.mp3`, and `.opus`.
  Multi-track books are grouped into one library entry and streamed per track.
- **Embedded WDDP discovery**: the `wddp-protocol`, `wddp-core`,
  `wddp-network`, and `wddp-providers` crates are linked directly. The WDDP
  HTTP server, auth stack, dashboard, and storage layer are not shipped.
- **Native downloads**: `librqbit` handles magnets/torrents; a segmented
  multi-connection HTTP downloader handles direct URLs (for example LibriVox
  zip archives). Finished downloads are extracted, imported, scanned, and
  enriched automatically.
- **Bundled editable UI (`web/`)**: served from disk. Edit `index.html`,
  `style.css`, or `app.js` and refresh — no rebuild.

## Run It

### Docker

The Docker build context is the repository root because the server links the
WDDP crates at `../wddp`.

```bash
cd kestrel-audio
docker compose up -d
# Open http://localhost:8484
```

Set your library path in `docker-compose.yml`. The mount must be read-write:
imports create new book folders inside it.

### Native Rust

Run from `kestrel-audio/`; the `wddp/` tree must sit next to it.

```bash
chmod +x install.sh
./install.sh --local     # builds and runs on port 8484
# OR: sudo ./install.sh  # installs systemd service + Web UI
```

## First Use

1. **Library** scans `KESTREL_LIBRARY_DIR`. A folder is one audiobook; all
   supported audio files inside it become ordered tracks.
2. **Discover (LibexDB)** searches the LibexDB catalog. Click **Find Source**
   on a row to search AudiobookBay.
3. Choose a result and click **Download**. Kestrel resolves the detail page to
   a magnet only at that moment, creates a download job, and starts librqbit.
4. **Downloads** shows progress, speed, ETA, pause/resume/retry/cancel. When
   complete, Kestrel imports the files into
   `KESTREL_LIBRARY_DIR/Author - Title/`, scans them, and the book appears in
   the library. If the source came from a LibexDB row, it is enriched with the
   LibexDB cover, description, chapters, and ASIN.

## Configuration

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `KESTREL_BIND` | `0.0.0.0` | Listen address |
| `KESTREL_PORT` | `8484` | HTTP port |
| `KESTREL_LIBRARY_DIR` | `./audiobooks` | Library root (writable for imports) |
| `KESTREL_DATA_DIR` | `./data` | SQLite DB, covers, incoming, torrent state |
| `KESTREL_INCOMING_DIR` | `./data/incoming` | Active download staging area |
| `KESTREL_TORRENT_STATE_DIR` | `./data/torrents` | librqbit fastresume state |
| `KESTREL_MAX_DOWNLOADS` | `1` | Concurrent download jobs (1–4) |
| `KESTREL_DOWNLOAD_CONNECTIONS` | `4` | Segmented HTTP connections (1–16) |
| `KESTREL_DOWNLOAD_PEERS` | `50` | librqbit peer limit (10–200) |
| `KESTREL_DOWNLOAD_IDLE_STOP_SECS` | `600` | Stop the idle torrent session |
| `KESTREL_MAX_DOWNLOAD_BYTES` | `21474836480` | Per-download size cap (20 GiB) |
| `KESTREL_API_TOKEN` | empty | Optional Bearer token; empty = trusted LAN |
| `KESTREL_WORKERS` | `2` | Tokio worker threads |
| `KESTREL_CHUNK_KB` | `64` | Streaming buffer per connection |

See `profiles.env.example` for low-end, balanced, and high-end presets.

## API Additions

- `GET /api/v1/sources/search?q=...&provider=audiobookbay`
- `POST /api/v1/sources/resolve` — resolve one AudiobookBay page to a magnet
- `POST /api/v1/acquire` — start a magnet or direct-URL download job
- `GET /api/v1/downloads` — list jobs
- `POST /api/v1/downloads/{id}/pause|resume|retry`
- `DELETE /api/v1/downloads/{id}` — cancel and remove the job
- `GET /api/v1/books/{id}/tracks` — ordered track list
- `GET /api/v1/books/{id}/stream?track=N` — stream one track

## Smoke Test

A self-contained integration check starts a throwaway server on a free port,
indexes two synthetic tracks, and exercises health, multi-track streaming,
HTTP ranges, discovery validation, download-job validation, and the wishlist:

```bash
./tests/smoke.sh                       # uses release binary if present
KESTREL_SMOKE_NETWORK=1 ./tests/smoke.sh  # also performs a live WDDP search
KESTREL_BIN=/path/to/kestrel-audio ./tests/smoke.sh
```

No network access is required by default. The script cleans up its server and
temporary library when it exits.

## Memory

Idle RSS is roughly 14–30 MB depending on profile. An active librqbit session
adds roughly 15–25 MB in release builds; the idle reaper stops the torrent
session after `KESTREL_DOWNLOAD_IDLE_STOP_SECS` so the process returns to its
idle footprint. The systemd unit and Docker compose file enforce a 100 MB cap.

## Editing the Web UI

Open `web/style.css`, `web/index.html`, or `web/app.js` in any editor, save,
and reload `http://<host>:8484`. Changes apply immediately without restarting
or recompiling Rust.
