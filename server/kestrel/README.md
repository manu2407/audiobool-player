# Kestrel Streaming Server (`server/kestrel`)

First-class self-hosted audiobook streaming & discovery backend for **Shrovia** (Android & Desktop).

- **`deploy/kestrel.service`**: Hardened systemd unit (100 MB RAM budget, binds `0.0.0.0:8484` for Tailscale & LAN streaming).
- **`deploy/kestrel.env.example`**: Hardware tuning profiles (Ultra-low 64 MB SBC, Balanced Home Server, High-End Workstation).
- **`deploy/app-version.example.json`**: In-app update feed served at `/app-version.json`.
- **`web/`**: Built-in Kestrel Web UI and `/app` Android client download portal.

> Note: `/usr/local/bin/kestrel-audio` on the VM hosts the compiled Rust server binary (`15 MB` RSS).
