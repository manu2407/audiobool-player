# Kestrel Server Suite (`server/`)

Self-hosted audiobook streaming & discovery backend for **Shrovia** (Android, iOS, Desktop).

## Layout

| Path | Description |
|---|---|
| `kestrel-audio/` | Rust streaming server binary (`kestrel-audio`), `Dockerfile`, `docker-compose.yml`, `install.sh`, systemd unit, bundled Web UI |
| `wddp/` | Embedded WDDP discovery protocol crates linked by `kestrel-audio` (`../wddp/crates/wddp-protocol`) |
| `kestrel/` | Deployment configs (`kestrel.service`, `kestrel.env.example`, `app-version.example.json`) and `/app` Android download portal assets |
| `codex-audio/` | Auxiliary web/Node app (uncleaned import; `node_modules/` and `dist/` are gitignored) |
| `kestrel-autostruct.py` | Library folder auto-structuring helper script |

> `server/kestrel-audio` and `server/wddp` are excluded from the root `Cargo.toml` workspace so their independent `Cargo.lock` and crate versions stay isolated from the Shrovia client crates.

## Mode 1: CLI / Bare-Metal Daemon (lowest overhead)

Runs as a single stripped Rust binary (~15 MB RSS idle) with zero container overhead:

```bash
cd server/kestrel-audio

# Local run (no sudo): builds release binary & listens on http://0.0.0.0:8484
./install.sh --local

# System daemon install (systemd): installs binary, Web UI, /etc/kestrel.env & kestrel.service
sudo ./install.sh
sudo systemctl enable --now kestrel
```

Edit tuning profiles in `/etc/kestrel.env` (see `kestrel-audio/profiles.env.example` or `kestrel/deploy/kestrel.env.example`).

## Mode 2: Docker (fast self-host setup)

Builds with Alpine + musl from `server/` context (links `./wddp` automatically) and enforces a 100 MB memory limit:

```bash
cd server/kestrel-audio

# Edit the audiobook volume mount in docker-compose.yml first:
#   /path/to/your/audiobooks:/audiobooks
docker compose up -d --build
```

Default endpoints once running:
- Web UI & API: `http://<host>:8484`
- Android update feed: `http://<host>:8484/app-version.json`
- Android APK download: `http://<host>:8484/BookPlayer.apk`

Set `KESTREL_API_TOKEN` in your env / `docker-compose.yml` whenever exposing beyond a trusted LAN or Tailscale tailnet.
