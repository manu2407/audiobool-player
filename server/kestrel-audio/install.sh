#!/usr/bin/env bash
set -euo pipefail

# Kestrel All-in-One Installer
# Usage:
#   ./install.sh --local   # Build and run directly in this folder (no sudo needed)
#   sudo ./install.sh      # Install binary to /usr/local/bin + Web UI to /usr/local/share/kestrel/web + systemd

if ! command -v cargo >/dev/null 2>&1; then
  echo "Rust toolchain (cargo) not found. Install via https://rustup.rs or run: docker compose up -d"
  exit 1
fi

if [[ ! -d ../wddp-protocol ]]; then
  echo "The embedded wddp-protocol crate is required at ../wddp-protocol (run this from the kestrel-audio folder)."
  exit 1
fi

echo "==> Building Kestrel release binary (size & RAM optimized)..."
cargo build --release

if [[ "${1:-}" == "--local" ]]; then
  mkdir -p ./audiobooks ./data/incoming ./data/torrents
  echo "==> Starting Kestrel locally on http://0.0.0.0:8484 (Web UI + API)"
  echo "    Edit ./web/index.html, ./web/style.css, or ./web/app.js anytime and refresh your browser."
  exec ./target/release/kestrel-audio
fi

if [[ "$EUID" -ne 0 ]]; then
  echo "Run with sudo for system install, or run './install.sh --local' without sudo."
  exit 1
fi

install -Dm755 target/release/kestrel-audio /usr/local/bin/kestrel-audio
mkdir -p /usr/local/share/kestrel/web /srv/audiobooks \
         /var/lib/kestrel/incoming /var/lib/kestrel/torrents
cp -r web/* /usr/local/share/kestrel/web/

if ! id -u kestrel >/dev/null 2>&1; then
  if command -v useradd >/dev/null 2>&1; then
    useradd --system --home-dir /var/lib/kestrel --shell /usr/sbin/nologin kestrel
  else
    echo "WARNING: create a 'kestrel' system user before starting the service."
  fi
fi
if id -u kestrel >/dev/null 2>&1; then
  chown -R kestrel:kestrel /var/lib/kestrel
  # Imports need write access to the library root. Existing book files keep
  # their current ownership and remain readable.
  chown kestrel:kestrel /srv/audiobooks
fi

if [[ ! -f /etc/kestrel.env ]]; then
  cp profiles.env.example /etc/kestrel.env
fi

if command -v systemctl >/dev/null 2>&1; then
  install -Dm644 kestrel.service /etc/systemd/system/kestrel.service
  systemctl daemon-reload
  echo "==> Installed! Start Kestrel with:"
  echo "    sudo systemctl enable --now kestrel"
  echo "    Web UI: http://<your-lan-or-tailscale-ip>:8484"
  echo "    Edit Web UI live in: /usr/local/share/kestrel/web/"
else
  echo "==> Installed binary to /usr/local/bin/kestrel-audio and Web UI to /usr/local/share/kestrel/web"
fi
